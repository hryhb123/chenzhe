package com.chenzhe.movietracker.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 详情页用到的两个 TMDb 枚举值中文映射：原语言代码与制作状态。
 * 未识别的值原样返回，保证界面永远有内容可显示。
 */
public final class DetailLabels {

    private static final Map<String, String> LANGUAGES;
    private static final Map<String, String> STATUSES;

    static {
        Map<String, String> lang = new HashMap<>();
        lang.put("en", "英语");
        lang.put("zh", "中文");
        lang.put("ja", "日语");
        lang.put("ko", "韩语");
        lang.put("fr", "法语");
        lang.put("de", "德语");
        lang.put("es", "西班牙语");
        lang.put("it", "意大利语");
        lang.put("pt", "葡萄牙语");
        lang.put("ru", "俄语");
        lang.put("tr", "土耳其语");
        lang.put("hi", "印地语");
        lang.put("th", "泰语");
        lang.put("id", "印尼语");
        lang.put("sv", "瑞典语");
        lang.put("da", "丹麦语");
        lang.put("nl", "荷兰语");
        lang.put("cs", "捷克语");
        lang.put("pl", "波兰语");
        lang.put("no", "挪威语");
        lang.put("ar", "阿拉伯语");
        LANGUAGES = Collections.unmodifiableMap(lang);

        Map<String, String> status = new HashMap<>();
        status.put("Released", "已上映");
        status.put("PostProduction", "后期制作");
        status.put("InProduction", "拍摄中");
        status.put("Planned", "计划中");
        status.put("Rumored", "传闻中");
        status.put("Canceled", "已取消");
        STATUSES = Collections.unmodifiableMap(status);
    }

    private DetailLabels() {
    }

    /** 语言代码（可能为 null 或大小写混排）→ 中文名；未知返回原值。 */
    public static String language(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        String name = LANGUAGES.get(code.toLowerCase(java.util.Locale.US));
        return name == null ? code.toUpperCase(java.util.Locale.US) : name;
    }

    /** 制作状态 → 中文名；未知返回原值。 */
    public static String status(String status) {
        if (status == null || status.isEmpty()) {
            return null;
        }
        String name = STATUSES.get(status);
        return name == null ? status : name;
    }
}
