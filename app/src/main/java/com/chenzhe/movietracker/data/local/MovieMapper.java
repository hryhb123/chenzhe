package com.chenzhe.movietracker.data.local;

import com.chenzhe.movietracker.data.local.entity.MovieEntity;
import com.chenzhe.movietracker.data.model.Genre;
import com.chenzhe.movietracker.data.model.Movie;
import com.chenzhe.movietracker.data.model.MovieDetail;

import java.util.ArrayList;
import java.util.List;

/**
 * 网络模型（Movie / MovieDetail）与本地实体（MovieEntity）之间的转换。
 * 放在一处，避免 UI 层直接接触实体或网络 DTO。
 * <p>
 * 类型 id 列表在实体里以逗号分隔字符串存储（SQLite 没有数组类型），
 * 解析失败的分段直接跳过，不让脏数据把整个列表带崩。
 */
public final class MovieMapper {

    private MovieMapper() {
    }

    public static MovieEntity toEntity(Movie movie) {
        if (movie == null) {
            return null;
        }
        return new MovieEntity(movie.getId(), movie.getTitle(), movie.getPosterPath(),
                movie.getReleaseDate(), movie.getVoteAverage(), movie.getOverview(),
                joinIds(movie.getGenreIds()));
    }

    public static MovieEntity toEntity(MovieDetail detail) {
        if (detail == null) {
            return null;
        }
        List<Integer> ids = new ArrayList<>();
        if (detail.getGenres() != null) {
            for (Genre genre : detail.getGenres()) {
                if (genre != null && genre.getId() > 0) {
                    ids.add(genre.getId());
                }
            }
        }
        return new MovieEntity(detail.getId(), detail.getTitle(), detail.getPosterPath(),
                detail.getReleaseDate(), detail.getVoteAverage(), detail.getOverview(),
                joinIds(ids));
    }

    /** 实体 → 列表用模型，看单 / 评分页点击卡片时可直接复用详情页的跳转逻辑。 */
    public static Movie toMovie(MovieEntity entity) {
        if (entity == null) {
            return null;
        }
        Movie movie = new Movie(entity.getId(), entity.getTitle(),
                entity.getPosterPath(), entity.getReleaseDate(),
                entity.getVoteAverage(), entity.getOverview());
        movie.setGenreIds(parseIds(entity.getGenreIds()));
        return movie;
    }

    /**
     * 实体 → 详情模型：断网且 HTTP 缓存里也没有详情时的兜底。
     * 片长 / 票房等只存在于接口的字段留空，类型用内置 id→中文名映射还原。
     */
    public static MovieDetail toDetail(MovieEntity entity) {
        if (entity == null) {
            return null;
        }
        List<Genre> genres = new ArrayList<>();
        for (int id : parseIds(entity.getGenreIds())) {
            genres.add(new Genre(com.chenzhe.movietracker.domain.stats.GenreNames.nameOf(id)));
        }
        return new MovieDetail(entity.getId(), entity.getTitle(), entity.getPosterPath(),
                null, entity.getReleaseDate(), 0, entity.getVoteAverage(), 0,
                null, entity.getOverview(), genres);
    }

    /** [28, 12] → "28,12"；空列表返回 null（列值保持 NULL，而不是空串）。 */
    private static String joinIds(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (Integer id : ids) {
            if (id == null || id <= 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** "28,12" → [28, 12]；null / 空串 / 非法分段安全跳过。 */
    private static List<Integer> parseIds(String csv) {
        List<Integer> ids = new ArrayList<>();
        if (csv == null || csv.trim().isEmpty()) {
            return ids;
        }
        for (String part : csv.split(",")) {
            try {
                int id = Integer.parseInt(part.trim());
                if (id > 0) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                // 脏分段直接丢弃
            }
        }
        return ids;
    }
}
