package com.chenzhe.movietracker.domain.stats;

import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.repository.WatchlistRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 看单统计计算器：已看数量、平均分、类型分布。
 * <p>
 * 刻意写成无 Android 依赖的纯静态函数（输入就是看单页已有的 Entry 列表），
 * 所以能直接跑 JVM 单元测试（见 app/src/test/…/MovieStatsCalculatorTest）。
 * 调用方保证在数据库回调线程之外数据已就绪；计算本身是 O(n) 小循环，
 * n 为看单条数（课设量级 &lt; 千），主线程执行也无压力。
 */
public final class MovieStatsCalculator {

    private MovieStatsCalculator() {
    }

    public static WatchlistStats compute(List<WatchlistRepository.Entry> entries) {
        if (entries == null || entries.isEmpty()) {
            return WatchlistStats.EMPTY;
        }

        int ratedCount = 0;
        int scoreSum = 0;
        Map<String, Integer> genres = new HashMap<>();

        for (WatchlistRepository.Entry entry : entries) {
            if (entry == null) {
                continue;
            }
            // 平均分：只统计打过分的项目（myScore 为 null 表示没打分）
            if (entry.myScore != null) {
                ratedCount++;
                scoreSum += entry.myScore;
            }
            // 类型分布：一部片多个类型时每个类型各计一次；未知 id 跳过
            Movie movie = entry.movie;
            if (movie != null && movie.getGenreIds() != null) {
                for (Integer id : movie.getGenreIds()) {
                    String name = id == null ? null : GenreNames.nameOf(id);
                    if (name != null) {
                        Integer prev = genres.get(name);
                        genres.put(name, prev == null ? 1 : prev + 1);
                    }
                }
            }
        }

        double average = ratedCount == 0
                ? 0d
                : Math.round((double) scoreSum / ratedCount * 10d) / 10d;

        List<WatchlistStats.GenreCount> sorted = new ArrayList<>(genres.size());
        for (Map.Entry<String, Integer> e : genres.entrySet()) {
            sorted.add(new WatchlistStats.GenreCount(e.getKey(), e.getValue()));
        }
        // 次数降序；同次数按名称字典序，保证结果稳定可断言
        Collections.sort(sorted, new Comparator<WatchlistStats.GenreCount>() {
            @Override
            public int compare(WatchlistStats.GenreCount a, WatchlistStats.GenreCount b) {
                if (a.count != b.count) {
                    return b.count - a.count;
                }
                return a.name.compareTo(b.name);
            }
        });

        return new WatchlistStats(entries.size(), ratedCount, average, sorted);
    }
}
