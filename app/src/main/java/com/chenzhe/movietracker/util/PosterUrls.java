package com.chenzhe.movietracker.util;

/**
 * TMDb 图片地址拼装。
 * <p>
 * 接口只返回 {@code poster_path}（形如 "/abc.jpg"），需要拼上固定域名与尺寸前缀。
 */
public final class PosterUrls {

    private static final String IMAGE_BASE = "https://image.tmdb.org/t/p/";

    /** 列表页海报宽度 342px，足够 2 列网格显示。 */
    private static final String POSTER_SIZE = "w342";

    /** 看单列表行内小图，342px 在高分屏上有点糊，这里用 w185 控制流量。 */
    private static final String POSTER_THUMB_SIZE = "w185";

    /** 详情页大图宽度 780px。 */
    private static final String BACKDROP_SIZE = "w780";

    private PosterUrls() {
    }

    /** 列表页海报（w342）。 */
    public static String poster(String posterPath) {
        return isEmpty(posterPath) ? null : IMAGE_BASE + POSTER_SIZE + posterPath;
    }

    /** 小尺寸海报（w185），用于看单行内缩略图。 */
    public static String posterThumb(String posterPath) {
        return isEmpty(posterPath) ? null : IMAGE_BASE + POSTER_THUMB_SIZE + posterPath;
    }

    /** 任意尺寸海报，需传入 TMDb 支持的尺寸名（w92/w154/w185/w342/w500/w780/original）。 */
    public static String poster(String posterPath, String size) {
        if (isEmpty(posterPath) || isEmpty(size)) {
            return null;
        }
        return IMAGE_BASE + size + posterPath;
    }

    public static String backdrop(String backdropPath) {
        return isEmpty(backdropPath) ? null : IMAGE_BASE + BACKDROP_SIZE + backdropPath;
    }

    private static boolean isEmpty(String path) {
        return path == null || path.trim().isEmpty();
    }
}
