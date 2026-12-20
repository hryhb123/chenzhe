package com.chenzhe.movietracker.data.repository;

import androidx.annotation.NonNull;

import com.chenzhe.movietracker.data.mock.MockMovies;
import com.chenzhe.movietracker.data.mock.MockScenario;
import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.model.MovieDetail;
import com.chenzhe.movietracker.data.model.MovieListResponse;
import com.chenzhe.movietracker.data.remote.ApiConfig;
import com.chenzhe.movietracker.data.remote.TMDbClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import retrofit2.Call;
import retrofit2.Response;

/**
 * 数据仓库：MVVM 中的唯一数据出口（UI → ViewModel → Repository → 网络/本地）。
 * <p>
 * 两条数据通路：
 * <ul>
 *     <li>已配置 TMDb Key → Retrofit 走真实接口；</li>
 *     <li>未配置 Key → 本地示例数据（可切换 空 / 错误 场景，用于演示 UI 状态）。</li>
 * </ul>
 * 回调统一回到调用方（ViewModel），由它 postValue 到 LiveData；
 * 返回 {@link Handle} 便于在 ViewModel 销毁时取消请求，避免回调持有已回收的页面。
 */
public final class MovieRepository {

    /** 数据回调，成功或失败只会回调其中之一。 */
    public interface ResultCallback<T> {
        void onSuccess(T data);

        /** 断网降级：数据来自本地磁盘缓存（上次联网时的响应），UI 可据此提示离线态。 */
        default void onOfflineSuccess(T data) {
            onSuccess(data);
        }

        void onError(String message);
    }

    /** 取消句柄：Retrofit 的 Call 与本地线程任务都能被取消。 */
    public interface Handle {
        void cancel();
    }

    private static final MovieRepository INSTANCE = new MovieRepository();

    /** 热门列表一次连取的页数（合并去重后约 60 部，够首页网格刷三屏）。 */
    private static final int POPULAR_PAGES = 3;

    /** 本地示例数据的执行线程，避免在主线程 sleep 或读取数据。 */
    private final ExecutorService mockExecutor = Executors.newCachedThreadPool();

    /** 多页串行同步请求的执行线程（Retrofit execute() 不能在主线程跑）。 */
    private final ExecutorService ioExecutor = Executors.newCachedThreadPool();

    /**
     * 把结果贴回主线程（与 enqueue 行为一致）。JVM 单测里没有 Android 主循环，
     * 此时退化为直接回调，保证纯逻辑测试可跑。
     */
    private void postToMain(Runnable action) {
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(action);
        } catch (RuntimeException | Error e) {
            action.run();
        }
    }

    private MovieRepository() {
    }

    public static MovieRepository get() {
        return INSTANCE;
    }

    /**
     * 拉取热门影视列表：连取 {@value #POPULAR_PAGES} 页并按 id 去重合并，
     * 让首页网格一次就有约 40 部可刷；第 2 页失败不影响第 1 页展示。
     *
     * @return 可用于取消本次请求的句柄
     */
    public Handle loadPopularMovies(ResultCallback<List<Movie>> callback) {
        if (!ApiConfig.hasApiKey()) {
            return loadMockPopular(callback);
        }
        return enqueuePaged(withMockFallback(callback, MockMovies::popular),
                page -> TMDbClient.api().getPopularMovies(ApiConfig.API_KEY, ApiConfig.LANGUAGE, page),
                POPULAR_PAGES);
        // 说明:错误兜底在 enqueuePaged 内部通过 withMockFallback 包装完成
    }

    /**
     * 正在热映（首页「最近热映」横滑区）。失败只影响这一个小区块，
     * 调用方拿到 onError 时直接隐藏该区即可。
     */
    public Handle loadNowPlaying(ResultCallback<List<Movie>> callback) {
        if (!ApiConfig.hasApiKey()) {
            Future<?> future = mockExecutor.submit(() -> {
                sleepQuietly(400L);
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                if (MockScenario.current() == MockScenario.Mode.ERROR) {
                    callback.onError("模拟网络异常：无法连接 TMDb（当前为示例数据模式）");
                } else {
                    callback.onSuccess(new ArrayList<>(MockMovies.nowPlaying()));
                }
            });
            return () -> future.cancel(true);
        }
        return enqueueListCall(TMDbClient.api()
                .getNowPlaying(ApiConfig.API_KEY, ApiConfig.LANGUAGE, 1),
                withMockFallback(callback, MockMovies::nowPlaying));
    }

    /** 相似电影（详情页推荐区）。mock 模式返回片单里除自己之外的前 6 部。 */
    public Handle loadSimilarMovies(int movieId, ResultCallback<List<Movie>> callback) {
        if (!ApiConfig.hasApiKey()) {
            Future<?> future = mockExecutor.submit(() -> {
                sleepQuietly(350L);
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                if (MockScenario.current() == MockScenario.Mode.ERROR) {
                    callback.onError("模拟网络异常：无法连接 TMDb（当前为示例数据模式）");
                    return;
                }
                callback.onSuccess(new ArrayList<>(MockMovies.similar(movieId)));
            });
            return () -> future.cancel(true);
        }
        return enqueueListCall(TMDbClient.api()
                .getSimilarMovies(movieId, ApiConfig.API_KEY, ApiConfig.LANGUAGE, 1),
                withMockFallback(callback, () -> MockMovies.similar(movieId)));
    }

    /**
     * 多页合并执行器：串行请求 page 1..pages，按 id 去重拼接。
     * 用同步 execute() 而不是两次 enqueue 回调套娃，取消与错误翻译都集中在这里。
     */
    private Handle enqueuePaged(ResultCallback<List<Movie>> callback,
                                java.util.function.IntFunction<Call<MovieListResponse>> pageFactory,
                                int pages) {
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        List<Call<MovieListResponse>> inflight = Collections.synchronizedList(new ArrayList<>());
        Future<?> future = ioExecutor.submit(() -> {
            List<Movie> merged = new ArrayList<>();
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            boolean offline = false;
            String error = null;
            try {
                for (int page = 1; page <= pages; page++) {
                    Call<MovieListResponse> call = pageFactory.apply(page);
                    inflight.add(call);
                    try {
                        Response<MovieListResponse> response = call.execute();
                        MovieListResponse body = response.body();
                        if (!response.isSuccessful() || body == null) {
                            if (page == 1) {
                                error = "服务器返回异常（HTTP " + response.code() + "）";
                            }
                            break; // 后续页失败：保住已合并的部分
                        }
                        offline |= isOffline(response);
                        List<Movie> results = body.getResults();
                        if (results != null) {
                            for (Movie movie : results) {
                                if (movie != null && seen.add(movie.getId())) {
                                    merged.add(movie);
                                }
                            }
                        }
                    } catch (IOException e) {
                        if (call.isCanceled() || cancelled.get()) {
                            return;
                        }
                        if (page == 1) {
                            error = friendlyMessage(e);
                        }
                        break;
                    } finally {
                        inflight.remove(call);
                    }
                }
            } catch (RuntimeException e) {
                // submit() 里的异常会被 Future 静默吞掉：不接住的话回调永远不来，UI 卡在加载圈
                try {
                    android.util.Log.e("MovieRepository", "paged load failed", e);
                } catch (RuntimeException | Error ignored) {
                    // JVM 单测无 Android 运行时，日志失败不影响降级
                }
                error = friendlyMessage(e);
            }
            if (cancelled.get()) {
                return;
            }
            final List<Movie> data = merged;
            final boolean fromOffline = offline;
            final String failure = error;
            postToMain(() -> {
                if (failure != null) {
                    callback.onError(failure);
                } else if (fromOffline) {
                    callback.onOfflineSuccess(data);
                } else {
                    callback.onSuccess(data);
                }
            });
        });
        return () -> {
            cancelled.set(true);
            synchronized (inflight) {
                for (Call<MovieListResponse> call : inflight) {
                    call.cancel();
                }
            }
            future.cancel(true);
        };
    }

    /**
     * 按关键词搜索影视（{@code GET /search/movie}，取第一页）。
     * 未配置 Key 时在内置示例数据里做标题子串匹配，mock 演示同样可用。
     *
     * @return 可用于取消本次请求的句柄
     */
    public Handle loadSearchResults(String keyword, ResultCallback<List<Movie>> callback) {
        if (keyword == null || keyword.trim().isEmpty()) {
            callback.onSuccess(Collections.emptyList());
            return () -> { };
        }
        if (!ApiConfig.hasApiKey()) {
            return loadMockSearch(keyword.trim(), callback);
        }
        return enqueueListCall(TMDbClient.api()
                .searchMovies(ApiConfig.API_KEY, ApiConfig.LANGUAGE, keyword.trim(), 1),
                withMockFallback(callback, () -> mockSearchList(keyword.trim())));
    }

    /**
     * 真实接口失败时的虚拟片单兜底：错误不再直接甩给 UI，
     * 而是把内置片单按「离线数据」通道回给调用方（列表区永远有东西可看）。
     * 虚拟片单为空时才如实报错。
     */
    private ResultCallback<List<Movie>> withMockFallback(
            ResultCallback<List<Movie>> target,
            java.util.function.Supplier<List<Movie>> fallback) {
        return new ResultCallback<List<Movie>>() {
            @Override
            public void onSuccess(List<Movie> data) {
                target.onSuccess(data);
            }

            @Override
            public void onOfflineSuccess(List<Movie> data) {
                target.onOfflineSuccess(data);
            }

            @Override
            public void onError(String message) {
                List<Movie> mock = fallback.get();
                if (mock == null || mock.isEmpty()) {
                    target.onError(message);
                } else {
                    target.onOfflineSuccess(mock);
                }
            }
        };
    }

    /** 关键词在内置片单里做不区分大小写的标题匹配（在线搜索失败时也复用）。 */
    private static List<Movie> mockSearchList(String keyword) {
        String lower = keyword.toLowerCase(Locale.ROOT);
        List<Movie> hits = new ArrayList<>();
        for (Movie movie : MockMovies.popular()) {
            String title = movie.getTitle();
            if (title != null && title.toLowerCase(Locale.ROOT).contains(lower)) {
                hits.add(movie);
            }
        }
        return hits;
    }

    /** 列表类接口（热门 / 搜索）共用的入队与错误翻译，两者响应结构完全一致。 */
    private Handle enqueueListCall(Call<MovieListResponse> call,
                                   ResultCallback<List<Movie>> callback) {
        call.enqueue(new retrofit2.Callback<MovieListResponse>() {
            @Override
            public void onResponse(@NonNull Call<MovieListResponse> call,
                                   @NonNull Response<MovieListResponse> response) {
                MovieListResponse body = response.body();
                if (response.isSuccessful() && body != null) {
                    if (isOffline(response)) {
                        callback.onOfflineSuccess(body.getResults());
                    } else {
                        callback.onSuccess(body.getResults());
                    }
                } else {
                    callback.onError("服务器返回异常（HTTP " + response.code() + "）");
                }
            }

            @Override
            public void onFailure(@NonNull Call<MovieListResponse> call, @NonNull Throwable t) {
                callback.onError(friendlyMessage(t));
            }
        });
        return call::cancel;
    }

    /**
     * 拉取影视详情。
     *
     * @return 可用于取消本次请求的句柄
     */
    public Handle loadMovieDetail(int movieId, ResultCallback<MovieDetail> callback) {
        if (!ApiConfig.hasApiKey()) {
            return loadMockDetail(movieId, callback);
        }
        Call<MovieDetail> call = TMDbClient.api()
                .getMovieDetail(movieId, ApiConfig.API_KEY, ApiConfig.LANGUAGE);
        call.enqueue(new retrofit2.Callback<MovieDetail>() {
            @Override
            public void onResponse(@NonNull Call<MovieDetail> call,
                                   @NonNull Response<MovieDetail> response) {
                MovieDetail body = response.body();
                if (response.isSuccessful() && body != null) {
                    if (isOffline(response)) {
                        callback.onOfflineSuccess(body);
                    } else {
                        callback.onSuccess(body);
                    }
                } else {
                    callback.onError("服务器返回异常（HTTP " + response.code() + "）");
                }
            }

            @Override
            public void onFailure(@NonNull Call<MovieDetail> call, @NonNull Throwable t) {
                callback.onError(friendlyMessage(t));
            }
        });
        return call::cancel;
    }

    private Handle loadMockPopular(ResultCallback<List<Movie>> callback) {
        Future<?> future = mockExecutor.submit(() -> {
            // 模拟网络耗时，方便观察加载态
            sleepQuietly(500L);
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            switch (MockScenario.current()) {
                case EMPTY:
                    callback.onSuccess(Collections.emptyList());
                    break;
                case ERROR:
                    callback.onError("模拟网络异常：无法连接 TMDb（当前为示例数据模式）");
                    break;
                case SUCCESS:
                default:
                    callback.onSuccess(MockMovies.popular());
                    break;
            }
        });
        return () -> future.cancel(true);
    }

    /** mock 搜索：与热门相同的场景开关，成功时在示例片单里做不区分大小写的标题匹配。 */
    private Handle loadMockSearch(String keyword, ResultCallback<List<Movie>> callback) {
        Future<?> future = mockExecutor.submit(() -> {
            sleepQuietly(350L);
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            switch (MockScenario.current()) {
                case EMPTY:
                    callback.onSuccess(Collections.emptyList());
                    break;
                case ERROR:
                    callback.onError("模拟网络异常：无法连接 TMDb（当前为示例数据模式）");
                    break;
                case SUCCESS:
                default:
                    callback.onSuccess(mockSearchList(keyword));
                    break;
            }
        });
        return () -> future.cancel(true);
    }

    private Handle loadMockDetail(int movieId, ResultCallback<MovieDetail> callback) {
        Future<?> future = mockExecutor.submit(() -> {
            sleepQuietly(400L);
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            if (MockScenario.current() == MockScenario.Mode.ERROR) {
                callback.onError("模拟网络异常：无法连接 TMDb（当前为示例数据模式）");
            } else {
                callback.onSuccess(MockMovies.detail(movieId));
            }
        });
        return () -> future.cancel(true);
    }

    /** 网络层降级标记：缓存响应（STALE_IF_ERROR 兜底头 或 OkHttp 断网直返过期缓存）。 */
    private static boolean isOffline(retrofit2.Response<?> response) {
        okhttp3.Response raw = response.raw();
        if ("1".equals(raw.header("X-MT-Offline"))) {
            return true;
        }
        // OkHttp 内置缓存在「条目过期 + 重连失败」时直接返回旧响应，不经过
        // STALE_IF_ERROR 兜底路径（没有标记头），用响应年龄补认：超过新鲜期
        // 还只有 cacheResponse 没有 networkResponse 的，就是断网降级。
        return raw.networkResponse() == null
                && raw.cacheResponse() != null
                && System.currentTimeMillis() - raw.receivedResponseAtMillis()
                        > com.chenzhe.movietracker.data.remote.TMDbClient.FRESH_MAX_AGE_SECONDS * 1000L;
    }

    /** 把底层异常翻译成用户能看懂的提示，避免把堆栈直接甩给用户。包内可见以便单测。 */
    static String friendlyMessage(Throwable t) {
        if (t instanceof IOException) {
            return "网络连接失败，请检查网络或代理设置后重试";
        }
        String message = t.getMessage();
        return message == null || message.trim().isEmpty() ? "请求失败，请稍后重试" : message;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
