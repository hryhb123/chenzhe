package com.chenzhe.movietracker.util;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.chenzhe.movietracker.R;

/**
 * 全应用统一的图片加载入口：列表页、详情页、看单页都只调用这里，不再各处零散使用 Glide。
 * <p>
 * 几个关键约定：
 * <ul>
 *     <li><b>生命周期绑定</b>：{@code Glide.with(imageView)} 会沿 View 找到所属的 Activity，
 *         页面销毁时自动取消未完成的请求；ViewHolder 被复用时同一个 ImageView 的旧请求
 *         也会被新请求取消，不会把图片回填到错误的位置，也不会泄漏 Activity。</li>
 *     <li><b>占位图 / 错误图</b>：加载中显示浅灰占位，失败显示带破图标记的错误图，
 *         列表滚动时不会出现空白闪烁；断网且未缓存时同样落到错误图，不会崩溃。</li>
 *     <li><b>地址为空不发请求</b>：直接显示占位图（例如未配置 Key 时的示例数据）。</li>
 *     <li><b>页面已销毁时跳过</b>：避免向已经结束的页面提交图片任务。</li>
 * </ul>
 */
public final class ImageLoader {

    /** 占位图：浅灰底，加载中或没有图片地址时显示。 */
    @DrawableRes
    public static final int PLACEHOLDER = R.drawable.bg_poster_placeholder;

    /** 错误图：浅灰底 + 居中破图图标，加载失败 / 断网且未缓存时显示。 */
    @DrawableRes
    public static final int ERROR_HOLDER = R.drawable.bg_poster_error;

    private ImageLoader() {
    }

    /** 加载海报，不需要回调时用它。 */
    public static void load(@Nullable ImageView imageView, @Nullable String url) {
        load(imageView, url, null);
    }

    /**
     * 加载海报（等比裁切填满）。
     *
     * @param url      完整图片地址；为 null / 空串时只显示占位图，不发网络请求
     * @param callback 可选回调：图片成功或失败后触发，用于同步叠加在图片上的辅助视图；可为 null
     */
    public static void load(@Nullable ImageView imageView, @Nullable String url,
                            @Nullable LoadCallback callback) {
        if (imageView == null) {
            return;
        }
        RequestManager manager = managerFor(imageView);
        if (isBlank(url)) {
            // 没有图片地址：清掉可能残留的旧请求，直接显示占位图
            if (manager != null) {
                manager.clear(imageView);
            }
            imageView.setImageResource(PLACEHOLDER);
            notifyFinished(callback);
            return;
        }
        if (manager == null) {
            // 页面已销毁或不在窗口上：不发请求，保持占位图，避免回调打到失效的 View
            imageView.setImageResource(PLACEHOLDER);
            notifyFinished(callback);
            return;
        }
        manager.load(url)
                .placeholder(PLACEHOLDER)
                .error(ERROR_HOLDER)
                .centerCrop()
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, @Nullable Object model,
                                                @NonNull Target<Drawable> target,
                                                boolean isFirstResource) {
                        notifyFinished(callback);
                        // 返回 false：继续走 Glide 设置的 error 图
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model,
                                                   Target<Drawable> target,
                                                   @NonNull DataSource dataSource,
                                                   boolean isFirstResource) {
                        notifyFinished(callback);
                        // 返回 false：交给 Glide 自己把图片设置到 ImageView 上
                        return false;
                    }
                })
                .into(imageView);
    }

    /**
     * 取消这个 ImageView 上尚未完成 / 正在显示的 Glide 请求，并释放它持有的 Bitmap 引用。
     * <p>
     * ViewHolder 被回收、页面退出时调用，避免列表快速滚动时把内存占满。
     */
    public static void clear(@Nullable ImageView imageView) {
        if (imageView == null) {
            return;
        }
        Context context = imageView.getContext();
        if (context == null) {
            return;
        }
        Glide.with(context.getApplicationContext()).clear(imageView);
    }

    private static void notifyFinished(@Nullable LoadCallback callback) {
        if (callback != null) {
            callback.onFinished();
        }
    }

    /**
     * 取得与生命周期绑定的 RequestManager。
     * 宿主 Activity 已销毁 / 正在结束时返回 null，调用方跳过本次加载。
     */
    @Nullable
    private static RequestManager managerFor(ImageView imageView) {
        if (findHostActivity(imageView.getContext()) == null) {
            return null;
        }
        return Glide.with(imageView);
    }

    @Nullable
    private static Activity findHostActivity(Context context) {
        Context current = context;
        int guard = 0;
        while (current instanceof ContextWrapper && guard++ < 10) {
            if (current instanceof Activity) {
                Activity activity = (Activity) current;
                return activity.isFinishing() ? null : activity;
            }
            current = ((ContextWrapper) current).getBaseContext();
        }
        if (context instanceof Activity) {
            Activity activity = (Activity) context;
            return activity.isFinishing() ? null : activity;
        }
        return null;
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }

    /** 图片加载结束（成功或失败）后的回调。 */
    public interface LoadCallback {
        void onFinished();
    }

    /**
     * 判断宿主 Activity 是否还活着；供 Adapter 在绑定前做一次快速判断。
     * 这里保留 AppCompatActivity 引用是为了让调用方明确「宿主都是 AppCompatActivity」。
     */
    static boolean isHostAlive(@Nullable AppCompatActivity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }
}