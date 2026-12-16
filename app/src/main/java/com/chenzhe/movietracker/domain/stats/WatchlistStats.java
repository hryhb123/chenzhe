package com.chenzhe.movietracker.domain.stats;

import java.util.Collections;
import java.util.List;

/**
 * 看单统计结果（不可变值对象）：已看数量、平均分、类型分布。
 * <p>
 * 纯数据，不含任何 Android / UI 依赖，格式化在展示层做。
 */
public final class WatchlistStats {

    /** 空看单的统一实例。 */
    public static final WatchlistStats EMPTY =
            new WatchlistStats(0, 0, 0d, Collections.emptyList());

    /** 看单总数。 */
    public final int totalCount;
    /** 已打分（即已看）的数量。 */
    public final int ratedCount;
    /** 已打分影片的平均分，保留一位小数；没有评分时为 0。 */
    public final double averageScore;
    /** 类型分布，按出现次数降序（次数相同按名称字典序），已剔除未知类型。 */
    public final List<GenreCount> genreCounts;

    public WatchlistStats(int totalCount, int ratedCount, double averageScore,
                          List<GenreCount> genreCounts) {
        this.totalCount = totalCount;
        this.ratedCount = ratedCount;
        this.averageScore = averageScore;
        this.genreCounts = genreCounts;
    }

    /** 是否有可展示的数据（空看单时 UI 隐藏统计卡）。 */
    public boolean isEmpty() {
        return totalCount == 0;
    }

    /** 单个类型的出现次数。一部影片有多个类型时，每个类型各计一次。 */
    public static final class GenreCount {
        public final String name;
        public final int count;

        public GenreCount(String name, int count) {
            this.name = name;
            this.count = count;
        }

        @Override
        public String toString() {
            return name + "×" + count;
        }
    }
}
