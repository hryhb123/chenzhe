package com.chenzhe.movietracker.data.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.chenzhe.movietracker.data.local.AppDatabase;
import com.chenzhe.movietracker.data.local.MovieMapper;
import com.chenzhe.movietracker.data.local.dao.MovieDao;
import com.chenzhe.movietracker.data.local.dao.ReminderDao;
import com.chenzhe.movietracker.data.local.entity.MovieEntity;
import com.chenzhe.movietracker.data.local.entity.ReminderEntity;
import com.chenzhe.movietracker.data.model.MovieDetail;
import com.chenzhe.movietracker.reminder.ReminderRules;
import com.chenzhe.movietracker.reminder.ReminderScheduler;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 提醒数据仓库：reminders 表的唯一写入口（与 WatchlistRepository 同一套线程模式）。
 * <p>
 * 开关语义：
 * <ul>
 *   <li>开启——按 {@link ReminderRules} 现算 remind_at，notified 复位 false（允许再次提醒）；
 *       同时确保 movies 父表有记录（外键约束），并注册周期任务；</li>
 *   <li>关闭——只置 enabled=false，保留 remind_at / notified 供界面回显历史。</li>
 * </ul>
 * 上映日期无效（缺失/格式异常）时拒绝开启，错误经 lastError 推到界面提示，不写脏数据。
 */
public class ReminderRepository {

    private static volatile ReminderRepository instance;

    private final MovieDao movieDao;
    private final ReminderDao reminderDao;
    private final ExecutorService writeExecutor = Executors.newSingleThreadExecutor(
            (ThreadFactory) r -> new Thread(r, "reminder-write"));
    private final MutableLiveData<String> lastError = new MutableLiveData<>();

    private ReminderRepository(Context context) {
        AppDatabase db = AppDatabase.get(context);
        this.movieDao = db.movieDao();
        this.reminderDao = db.reminderDao();
    }

    public static ReminderRepository get(Context context) {
        ReminderRepository local = instance;
        if (local == null) {
            synchronized (ReminderRepository.class) {
                local = instance;
                if (local == null) {
                    local = new ReminderRepository(context.getApplicationContext());
                    instance = local;
                }
            }
        }
        return local;
    }

    /** 设置 / 关闭某部影视的上映提醒。 */
    public void setReminder(@NonNull Context context,
                            @Nullable MovieDetail detail, boolean enable) {
        if (detail == null || detail.getId() <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (enable) {
            long remindAt = ReminderRules.computeRemindAt(detail.getReleaseDate(), now);
            if (remindAt == ReminderRules.INVALID) {
                lastError.postValue(context.getString(
                        com.chenzhe.movietracker.R.string.reminder_error_no_date));
                return;
            }
            MovieEntity movieEntity = MovieMapper.toEntity(detail);
            ReminderEntity entity = new ReminderEntity(detail.getId(),
                    detail.getReleaseDate(), remindAt, true, false, now, now);
            writeExecutor.execute(() -> {
                try {
                    movieDao.upsert(movieEntity);   // 外键父表兜底（同 addToWatchlist 模式）
                    reminderDao.upsert(entity);
                    com.chenzhe.movietracker.widget.WidgetRenderer.scheduleRefresh(
                            context.getApplicationContext());
                } catch (Exception e) {
                    lastError.postValue(context.getString(
                            com.chenzhe.movietracker.R.string.reminder_error_save, e.getMessage()));
                }
            });
            // 任务注册不依赖写库结果，WorkManager 自己会排队
            ReminderScheduler.ensureScheduled(context.getApplicationContext());
        } else {
            writeExecutor.execute(() -> {
                try {
                    ReminderEntity existing = reminderDao.findByMovieId(detail.getId());
                    if (existing == null) {
                        return;
                    }
                    existing.setEnabled(false);
                    existing.setUpdatedAt(System.currentTimeMillis());
                    reminderDao.upsert(existing);
                    com.chenzhe.movietracker.widget.WidgetRenderer.scheduleRefresh(
                            context.getApplicationContext());
                } catch (Exception e) {
                    lastError.postValue(context.getString(
                            com.chenzhe.movietracker.R.string.reminder_error_disable, e.getMessage()));
                }
            });
        }
    }

    /** 详情页回显：该行提醒设置（没设置过为 null）。 */
    public LiveData<ReminderEntity> observeReminder(int movieId) {
        return reminderDao.observeByMovieId(movieId);
    }

    /** 全局待提醒条数（可选角标用）。 */
    public LiveData<Integer> observePendingCount() {
        return reminderDao.observePendingCount();
    }

    public LiveData<String> getLastError() {
        return lastError;
    }

    /** 页面进入时清掉上一条已展示的错误，避免重进详情页重弹旧 Toast。 */
    public void clearError() {
        lastError.setValue(null);
    }
}
