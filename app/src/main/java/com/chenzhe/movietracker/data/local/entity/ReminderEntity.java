package com.chenzhe.movietracker.data.local.entity;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 上映提醒表：一行 = 用户对一部影视的提醒设置。
 * <p>
 * 单独建表而不是在 movies 表加字段：提醒是「用户行为状态」，
 * 生命周期与影视缓存不同（关掉提醒也应保留提醒时间供回显），
 * 与 watchlist / ratings 的拆表思路一致。
 * <p>
 * remind_at 是业务规则算出的「应提醒时刻」（见 ReminderRules），落库存储而不是每次现算，
 * 好处：任务运行时只需一条「到点且未通知」的查询，规则改动不影响历史记录。
 * notified 是去重标记：通知发出后置 1，周期任务再跑也不会重复弹窗。
 */
@Entity(
        tableName = "reminders",
        foreignKeys = @ForeignKey(
                entity = MovieEntity.class,
                parentColumns = "id",
                childColumns = "movie_id",
                onDelete = ForeignKey.CASCADE),
        indices = {@Index("movie_id")})
public class ReminderEntity {

    @PrimaryKey
    @ColumnInfo(name = "movie_id")
    private int movieId;

    /** 上映日期原文（TMDb 格式 yyyy-MM-dd），冗余存储，规则重算与文案生成都要用。 */
    @ColumnInfo(name = "release_date")
    private String releaseDate;

    /** 应提醒时刻（系统时区epoch毫秒）。 */
    @ColumnInfo(name = "remind_at")
    private long remindAt;

    /** 提醒开关：关闭后任务不再扫描，但记录保留，重开时重置提醒时刻。 */
    @ColumnInfo(name = "enabled")
    private boolean enabled;

    /** 去重标记：本次提醒已发出为 true；重新开启提醒会复位成 false。 */
    @ColumnInfo(name = "notified")
    private boolean notified;

    @ColumnInfo(name = "created_at")
    private long createdAt;

    @ColumnInfo(name = "updated_at")
    private long updatedAt;

    public ReminderEntity(int movieId, String releaseDate, long remindAt, boolean enabled,
                          boolean notified, long createdAt, long updatedAt) {
        this.movieId = movieId;
        this.releaseDate = releaseDate;
        this.remindAt = remindAt;
        this.enabled = enabled;
        this.notified = notified;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public int getMovieId() {
        return movieId;
    }

    public void setMovieId(int movieId) {
        this.movieId = movieId;
    }

    public String getReleaseDate() {
        return releaseDate;
    }

    public void setReleaseDate(String releaseDate) {
        this.releaseDate = releaseDate;
    }

    public long getRemindAt() {
        return remindAt;
    }

    public void setRemindAt(long remindAt) {
        this.remindAt = remindAt;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isNotified() {
        return notified;
    }

    public void setNotified(boolean notified) {
        this.notified = notified;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }
}
