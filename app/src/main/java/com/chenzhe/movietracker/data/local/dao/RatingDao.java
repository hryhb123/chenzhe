package com.chenzhe.movietracker.data.local.dao;

import androidx.annotation.WorkerThread;
import androidx.lifecycle.LiveData;
import androidx.room.ColumnInfo;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.chenzhe.movietracker.data.local.entity.RatingEntity;

/**
 * 评分 DAO：同一部影视只保留一条评分，重复打分直接覆盖。
 */
@Dao
public interface RatingDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(RatingEntity entity);

    @Query("DELETE FROM ratings WHERE movie_id = :movieId")
    void deleteByMovieId(int movieId);

    @Query("SELECT * FROM ratings WHERE movie_id = :movieId LIMIT 1")
    LiveData<RatingEntity> observeByMovieId(int movieId);

    @WorkerThread
    @Query("SELECT * FROM ratings WHERE movie_id = :movieId LIMIT 1")
    RatingEntity findByMovieId(int movieId);

    /** 小组件用：最近一次打分的影视 + 分数（按打分时间倒序取第一条）。 */
    @WorkerThread
    @Query("SELECT r.movie_id AS movieId, m.title AS title, m.poster_path AS posterPath,"
            + " r.score AS score FROM ratings r INNER JOIN movies m ON m.id = r.movie_id"
            + " ORDER BY r.updated_at DESC LIMIT 1")
    LatestRating fetchLatestWithMovie();

    /** fetchLatestWithMovie 的返回行。 */
    class LatestRating {
        @ColumnInfo(name = "movieId")
        public int movieId;

        @ColumnInfo(name = "title")
        public String title;

        @ColumnInfo(name = "posterPath")
        public String posterPath;

        @ColumnInfo(name = "score")
        public int score;
    }
}