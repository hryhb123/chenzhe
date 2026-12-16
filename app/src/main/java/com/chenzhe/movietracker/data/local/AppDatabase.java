package com.chenzhe.movietracker.data.local;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.migration.Migration;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.chenzhe.movietracker.data.local.dao.MovieDao;
import com.chenzhe.movietracker.data.local.dao.RatingDao;
import com.chenzhe.movietracker.data.local.dao.ReminderDao;
import com.chenzhe.movietracker.data.local.dao.WatchlistDao;
import com.chenzhe.movietracker.data.local.entity.MovieEntity;
import com.chenzhe.movietracker.data.local.entity.RatingEntity;
import com.chenzhe.movietracker.data.local.entity.ReminderEntity;
import com.chenzhe.movietracker.data.local.entity.WatchlistEntity;

/**
 * Room 数据库入口（四张表：影视基础信息 / 看单 / 评分 / 上映提醒）。
 * <p>
 * 单例 + 懒加载：第一次访问才真正打开数据库文件；
 * 数据库操作由 Room 内部的 IO 线程池执行，不会占用主线程。
 * schema 通过 room.schemaLocation 导出到 app/schemas（已入库），
 * 每次升版本都要把旧版 JSON 一起提交，迁移 SQL 以两份 JSON 的差异为准。
 */
@Database(
        entities = {MovieEntity.class, WatchlistEntity.class, RatingEntity.class,
                ReminderEntity.class},
        version = 3,
        exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {

    private static final String DB_NAME = "movie_tracker.db";

    /**
     * 1 → 2：新增上映提醒表。
     * <p>
     * 纯增量变更（建新表 + 索引），不动既有三张表，所以写显式 Migration 保住用户数据；
     * DDL 与导出的 schemas/…&#47;2.json 中 reminders 的 createSql 完全一致。
     */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `reminders` ("
                    + "`movie_id` INTEGER NOT NULL, "
                    + "`release_date` TEXT, "
                    + "`remind_at` INTEGER NOT NULL, "
                    + "`enabled` INTEGER NOT NULL, "
                    + "`notified` INTEGER NOT NULL, "
                    + "`created_at` INTEGER NOT NULL, "
                    + "`updated_at` INTEGER NOT NULL, "
                    + "PRIMARY KEY(`movie_id`), "
                    + "FOREIGN KEY(`movie_id`) REFERENCES `movies`(`id`) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_movie_id` "
                    + "ON `reminders` (`movie_id`)");
        }
    };

    /**
     * 2 → 3：movies 表加 genre_ids 列（统计模块的类型分布来源）。
     * <p>
     * ALTER ADD COLUMN 即可，旧行该列为 NULL，统计时按「未知类型」跳过，不回填。
     */
    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `movies` ADD COLUMN `genre_ids` TEXT");
        }
    };

    private static volatile AppDatabase instance;

    public abstract MovieDao movieDao();

    public abstract WatchlistDao watchlistDao();

    public abstract RatingDao ratingDao();

    public abstract ReminderDao reminderDao();

    public static AppDatabase get(Context context) {
        AppDatabase local = instance;
        if (local == null) {
            synchronized (AppDatabase.class) {
                local = instance;
                if (local == null) {
                    local = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    DB_NAME)
                            // 已发生的升级（1→2、2→3）用显式 Migration 保住数据；
                            // fallbackToDestructiveMigration 只作为未来版本漏写迁移时的兜底，
                            // 宁可在开发期发现「表结构不匹配」也不让线上升级崩溃——正式项目应移除兜底。
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                            .fallbackToDestructiveMigration(true)
                            .build();
                    instance = local;
                }
            }
        }
        return local;
    }
}