package com.chenzhe.movietracker;

import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.load.engine.cache.MemorySizeCalculator;
import com.bumptech.glide.module.AppGlideModule;

/**
 * Glide 全局配置（AppGlideModule 会在应用启动时被 Glide 自动发现一次）。
 * <p>
 * 这里做两件事：
 * <ol>
 *     <li><b>磁盘缓存</b>：解码后的海报原文件落在应用私有缓存目录
 *         {@code cacheDir/image_cache}，上限 250MB。断网时 Glide 先查内存、再查磁盘，
 *         命中就直接显示，不再发起网络请求；未命中的才会走到错误图。</li>
 *     <li><b>内存缓存</b>：按可用内存重新计算上限（默认约为可用内存的 20%），
 *         列表快速滚动时命中率更高、更不容易反复解码。</li>
 * </ol>
 * 选内部缓存目录而不是外部缓存目录：外部缓存可能被系统清理或用户手动删除，
 * 内部缓存随应用数据一起管理，卸载时一并清除。
 */
@GlideModule
public final class MovieTrackerGlideModule extends AppGlideModule {

    /** 磁盘缓存上限：250MB，足够缓存上千张 w342 海报。 */
    private static final long DISK_CACHE_SIZE_BYTES = 250L * 1024 * 1024;

    /** 缓存子目录名，与其它模块的临时缓存隔离。 */
    private static final String DISK_CACHE_DIR_NAME = "image_cache";

    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        builder.setDiskCache(
                new InternalCacheDiskCacheFactory(context, DISK_CACHE_DIR_NAME, DISK_CACHE_SIZE_BYTES));

        MemorySizeCalculator calculator = new MemorySizeCalculator.Builder(context).build();
        builder.setMemoryCache(new LruResourceCache(calculator.getMemoryCacheSize()));
    }
}