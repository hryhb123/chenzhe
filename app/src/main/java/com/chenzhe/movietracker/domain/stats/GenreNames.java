package com.chenzhe.movietracker.domain.stats;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * TMDb 类型 id → 中文名映射。
 * <p>
 * TMDb 的 genre id 是全局固定表（不会新增改动），列表接口只回 id 不回名称，
 * 所以本地存 id、展示时在这里翻译；未识别的 id 直接跳过，不参与统计。
 */
public final class GenreNames {

    private static final Map<Integer, String> NAMES;

    static {
        Map<Integer, String> m = new HashMap<>();
        m.put(28, "动作");
        m.put(12, "冒险");
        m.put(16, "动画");
        m.put(35, "喜剧");
        m.put(80, "犯罪");
        m.put(99, "纪录片");
        m.put(18, "剧情");
        m.put(10751, "家庭");
        m.put(14, "奇幻");
        m.put(36, "历史");
        m.put(27, "恐怖");
        m.put(10400, "音乐");
        m.put(96, "悬疑");
        m.put(10749, "爱情");
        m.put(878, "科幻");
        m.put(10770, "电视电影");
        m.put(53, "惊悚");
        m.put(10752, "战争");
        m.put(37, "西部");
        NAMES = Collections.unmodifiableMap(m);
    }

    private GenreNames() {
    }

    /** 未知 id 返回 null（调用方自行跳过）。 */
    public static String nameOf(int genreId) {
        return NAMES.get(genreId);
    }
}
