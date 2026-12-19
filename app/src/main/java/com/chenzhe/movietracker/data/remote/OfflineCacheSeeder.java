package com.chenzhe.movietracker.data.remote;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 内置离线缓存种子。
 * <p>
 * APK 的 assets/offline-cache 里原样打包了一份真实联网跑出来的磁盘缓存
 * （OkHttp 的 tmdb-http 目录 + Coil 的 image_cache 目录，格式与运行时完全一致）。
 * 首次安装（或缓存目录被清空）时把它恢复到 getCacheDir()，之后所有请求照走
 * {@link TMDbClient} 的 stale-if-error 链路——设备哪怕从没联过网，
 * 首页列表、一部完整详情与海报也能立刻离线展示，业务层零感知。
 * <p>
 * 已有缓存目录时绝不覆盖，用户真实联网数据永远优先。
 */
public final class OfflineCacheSeeder {

    private static final String TAG = "OfflineCacheSeeder";
    private static final String ASSET_ROOT = "offline-cache";

    private OfflineCacheSeeder() {
    }

    /**
     * 在 TMDbClient.init 之后、任何网络/图片请求之前调用（Application#onCreate）。
     * 仅首次安装触发，约几十毫秒；失败只记日志，App 退化为纯在线模式，不影响启动。
     */
    public static void seedIfNeeded(Context context) {
        File cacheRoot = context.getCacheDir();
        File marker = new File(cacheRoot, "tmdb-http");
        if (marker.exists()) {
            return;
        }
        try {
            copyTree(context, ASSET_ROOT, cacheRoot);
            Log.i(TAG, "offline cache seeded into " + cacheRoot);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "seed failed, falling back to online-only", e);
            deleteQuietly(marker);
            deleteQuietly(new File(cacheRoot, "image_cache"));
        }
    }

    /** assets.list 对文件返回空数组、对目录返回子项，以此区分两种拷贝路径。 */
    private static void copyTree(Context context, String assetPath, File dest) throws IOException {
        String[] children = context.getAssets().list(assetPath);
        if (children != null && children.length > 0) {
            if (!dest.exists() && !dest.mkdirs()) {
                throw new IOException("cannot create " + dest);
            }
            for (String child : children) {
                copyTree(context, assetPath + "/" + child, new File(dest, child));
            }
            return;
        }
        try (InputStream in = context.getAssets().open(assetPath);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
        }
    }

    private static void deleteQuietly(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteQuietly(child);
            }
        }
        // 删不掉也无妨：DiskLruCache 打开损坏目录时会自行重建
        if (!file.delete()) {
            Log.w(TAG, "cannot delete partial seed " + file);
        }
    }
}
