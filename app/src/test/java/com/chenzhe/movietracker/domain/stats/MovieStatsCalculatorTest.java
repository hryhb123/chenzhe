package com.chenzhe.movietracker.domain.stats;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.repository.WatchlistRepository;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 统计模块纯逻辑单元测试（JVM 直接跑，无 Android 依赖）。
 * 覆盖：空输入、未评分过滤、平均分四舍五入、类型多值计数、未知 id 跳过、排序稳定性。
 */
public class MovieStatsCalculatorTest {

    private static WatchlistRepository.Entry entry(String title, List<Integer> genreIds,
                                                   Integer score) {
        Movie movie = new Movie(1, title, null, "2024-01-01", 7.0, null);
        movie.setGenreIds(genreIds);
        return new WatchlistRepository.Entry(movie, score);
    }

    @Test
    public void emptyAndNullInputYieldEmptyStats() {
        assertTrue(MovieStatsCalculator.compute(null).isEmpty());
        assertTrue(MovieStatsCalculator.compute(Collections.emptyList()).isEmpty());
    }

    @Test
    public void averageCountsOnlyRatedEntries() {
        List<WatchlistRepository.Entry> entries = Arrays.asList(
                entry("A", Collections.singletonList(28), 8),
                entry("B", Collections.singletonList(878), null),   // 未评分：不进平均
                entry("C", Collections.singletonList(878), 7));
        WatchlistStats stats = MovieStatsCalculator.compute(entries);

        assertEquals(3, stats.totalCount);
        assertEquals(2, stats.ratedCount);
        assertEquals(7.5d, stats.averageScore, 0.0001d);
    }

    @Test
    public void averageRoundsToOneDecimal() {
        List<WatchlistRepository.Entry> entries = Arrays.asList(
                entry("A", null, 10), entry("B", null, 10), entry("C", null, 9));
        // 29 / 3 = 9.666… → 9.7
        assertEquals(9.7d, MovieStatsCalculator.compute(entries).averageScore, 0.0001d);
    }

    @Test
    public void genreDistributionCountsEachTagAndSkipsUnknownIds() {
        List<WatchlistRepository.Entry> entries = Arrays.asList(
                entry("A", Arrays.asList(878, 12), 9),      // 科幻 + 冒险
                entry("B", Arrays.asList(878, 99999), 8),   // 科幻 + 未知 id（跳过）
                entry("C", Collections.singletonList(96), 7)); // 悬疑
        WatchlistStats stats = MovieStatsCalculator.compute(entries);

        assertEquals(3, stats.genreCounts.size());
        // 次数降序：科幻 2；同次数按名称字典序：冒险 < 悬疑
        assertEquals("科幻", stats.genreCounts.get(0).name);
        assertEquals(2, stats.genreCounts.get(0).count);
        assertEquals("冒险", stats.genreCounts.get(1).name);
        assertEquals(1, stats.genreCounts.get(1).count);
        assertEquals("悬疑", stats.genreCounts.get(2).name); // 96 → 悬疑
    }

    @Test
    public void allUnratedStillReportsTotal() {
        WatchlistStats stats = MovieStatsCalculator.compute(
                Collections.singletonList(entry("A", null, null)));
        assertEquals(1, stats.totalCount);
        assertEquals(0, stats.ratedCount);
        assertEquals(0d, stats.averageScore, 0.0001d);
        assertTrue(stats.genreCounts.isEmpty());
    }
}
