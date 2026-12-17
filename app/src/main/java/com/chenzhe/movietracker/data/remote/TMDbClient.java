package com.chenzhe.movietracker.data.remote;

import android.content.Context;

import com.chenzhe.movietracker.BuildConfig;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Cache;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Retrofit / OkHttp 单例构建器。
 * <p>
 * OkHttp 自带线程池：{@code call.enqueue()} 的回调在后台线程执行，
 * UI 层不需要自己起线程也不会阻塞主线程。
 * <p>
 * 离线能力（stale-if-error）：所有成功的 GET 响应强制写入磁盘缓存（TTL 5 分钟，
 * 兼顾「秒开」与数据新鲜度）；一旦网络请求失败，自动降级为「只读缓存、允许任意过期」
 * 的第二次尝试——命中就把上次的响应原样返回（打上 {@code X-MT-Offline} 标记供 UI 提示），
 * 没命中则抛出原始网络异常，走错误页。
 */
public final class TMDbClient {

    /** 在线缓存有效期：5 分钟内重复进首页直接吃缓存，不再打网络。 */
    private static final int FRESH_MAX_AGE_SECONDS = 300;

    /** 断网时允许回看的最大过期时长：30 天内的缓存都能兜底展示。 */
    private static final int OFFLINE_MAX_STALE_SECONDS = 30 * 24 * 60 * 60;

    /** 响应缓存体积：影视 JSON 每页几十 KB，8MB 足够存几百个请求。 */
    private static final int HTTP_CACHE_BYTES = 8 * 1024 * 1024;

    private static volatile TMDbApi api;
    private static volatile Context appContext;

    private TMDbClient() {
    }

    /** 在 Application#onCreate 里调用；未调用时退化为无缓存直连（单测环境）。 */
    public static void init(Context context) {
        appContext = context.getApplicationContext();
    }

    public static TMDbApi api() {
        TMDbApi local = api;
        if (local == null) {
            synchronized (TMDbClient.class) {
                local = api;
                if (local == null) {
                    local = create();
                    api = local;
                }
            }
        }
        return local;
    }

    /** 网络层拦截器：改写响应头，让 TMDb 的响应（原本 no-cache）可被缓存。 */
    private static final Interceptor FORCE_CACHEABLE = chain -> {
        Response response = chain.proceed(chain.request());
        if (response.isSuccessful() && "GET".equals(response.request().method())) {
            return response.newBuilder()
                    .removeHeader("Pragma")
                    .removeHeader("Cache-Control")
                    .header("Cache-Control", "public, max-age=" + FRESH_MAX_AGE_SECONDS)
                    .build();
        }
        return response;
    };

    /** 应用层拦截器：请求失败时降级为「只读缓存」重试，实现断网可看。 */
    private static final Interceptor STALE_IF_ERROR = chain -> {
        Request request = chain.request();
        IOException networkFailure;
        try {
            return chain.proceed(request);
        } catch (IOException e) {
            networkFailure = e;
        }
        // 主动取消（页面销毁）不做缓存兜底，避免把结果投给已死的回调链
        if (chain.call().isCanceled()) {
            throw networkFailure;
        }
        Response cached = chain.proceed(request.newBuilder()
                .header("Cache-Control", "only-if-cached, max-stale=" + OFFLINE_MAX_STALE_SECONDS)
                .build());
        if (cached.code() == 504) {
            // 504 = 缓存里没有这条请求，原始网络错误才是真相
            cached.close();
            throw networkFailure;
        }
        return cached.newBuilder().header("X-MT-Offline", "1").build();
    };

    private static TMDbApi create() {
        HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
        // 只打印请求行与响应码，避免日志里出现完整 Key
        logging.setLevel(BuildConfig.DEBUG
                ? HttpLoggingInterceptor.Level.BASIC
                : HttpLoggingInterceptor.Level.NONE);

        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(STALE_IF_ERROR)
                .addNetworkInterceptor(FORCE_CACHEABLE)
                .addInterceptor(logging);

        Context context = appContext;
        if (context != null) {
            builder.cache(new Cache(new File(context.getCacheDir(), "tmdb-http"),
                    HTTP_CACHE_BYTES));
        }

        return new Retrofit.Builder()
                .baseUrl(ApiConfig.BASE_URL)
                .client(builder.build())
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(TMDbApi.class);
    }
}
