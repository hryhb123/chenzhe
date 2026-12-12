package com.chenzhe.movietracker.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.ColumnInfo;
import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Upsert;

import com.chenzhe.movietracker.data.local.entity.ReminderEntity;

import java.util.List;

/**
 * 上映提醒 DAO。
 * <p>
 * fetchDue 是给 WorkManager 任务用的同步查询（任务本身就跑在后台线程）；
 * observeByMovieId 给详情页做状态回显，开关一变化面自动刷新。
 */
@Dao
public interface ReminderDao {

    @Upsert
    void upsert(ReminderEntity entity);

    @Query("SELECT * FROM reminders WHERE movie_id = :movieId LIMIT 1")
    LiveData<ReminderEntity> observeByMovieId(int movieId);

    @Query("SELECT * FROM reminders WHERE movie_id = :movieId LIMIT 1")
    ReminderEntity findByMovieId(int movieId);

    /** 到期待发通知的行：开启着、没提醒过、提醒时刻已到。联表带出标题海报拼通知。 */
    @Query("SELECT r.movie_id AS movieId, m.title AS title, m.poster_path AS posterPath,"
            + " r.release_date AS releaseDate, r.remind_at AS remindAt"
            + " FROM reminders r INNER JOIN movies m ON m.id = r.movie_id"
            + " WHERE r.enabled = 1 AND r.notified = 0 AND r.remind_at <= :now"
            + " ORDER BY r.remind_at ASC")
    List<DueReminder> fetchDue(long now);

    /** 发出通知后调用；只更新标记位，不动其他列。 */
    @Query("UPDATE reminders SET notified = 1, updated_at = :now WHERE movie_id = :movieId")
    void markNotified(int movieId, long now);

    /** 提醒开启且尚未成功发送的条数（详情页提示「N 条提醒待发送」用）。 */
    @Query("SELECT COUNT(*) FROM reminders WHERE enabled = 1 AND notified = 0")
    LiveData<Integer> observePendingCount();

    /** 小组件用：最近 :limit 条开启中的提醒，按提醒时刻升序（已到点的也展示，靠 notified 标文案）。 */
    @Query("SELECT r.movie_id AS movieId, m.title AS title, m.poster_path AS posterPath,"
            + " r.release_date AS releaseDate, r.remind_at AS remindAt, r.notified AS notified"
            + " FROM reminders r INNER JOIN movies m ON m.id = r.movie_id"
            + " WHERE r.enabled = 1"
            + " ORDER BY r.remind_at ASC LIMIT :limit")
    List<UpcomingReminder> fetchUpcoming(int limit);

    /** fetchUpcoming 的返回行：在 DueReminder 基础上多一个 notified，供区分「将至 / 已提醒」。 */
    class UpcomingReminder {
        @ColumnInfo(name = "movieId")
        public int movieId;

        @ColumnInfo(name = "title")
        public String title;

        @ColumnInfo(name = "posterPath")
        public String posterPath;

        @ColumnInfo(name = "releaseDate")
        public String releaseDate;

        @ColumnInfo(name = "remindAt")
        public long remindAt;

        @ColumnInfo(name = "notified")
        public boolean notified;
    }

    /** fetchDue 的返回行（影视展示字段 + 提醒时间）。 */
    class DueReminder {
        @ColumnInfo(name = "movieId")
        public int movieId;

        @ColumnInfo(name = "title")
        public String title;

        @ColumnInfo(name = "posterPath")
        public String posterPath;

        @ColumnInfo(name = "releaseDate")
        public String releaseDate;

        @ColumnInfo(name = "remindAt")
        public long remindAt;
    }
}
