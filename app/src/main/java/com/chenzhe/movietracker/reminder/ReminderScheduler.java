package com.chenzhe.movietracker.reminder;

import android.content.Context;

import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/**
 * 任务注册入口：保证「上映提醒」周期任务全局唯一。
 * <p>
 * 用 enqueueUniquePeriodicWork + KEEP：应用启动（MovieTrackerApp）和每次打开提醒时都会调用，
 * 已存在同名任务就保持不动，不会叠加；WorkManager 自带持久化，
 * 设备重启 / 应用被杀后依旧按周期恢复运行，无需自启广播。
 */
public final class ReminderScheduler {

    public static final String WORK_NAME = "release-reminder-check";

    private ReminderScheduler() {
    }

    public static void ensureScheduled(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                        ReminderWorker.class,
                        ReminderRules.CHECK_INTERVAL_MIN, TimeUnit.MINUTES)
                .build();
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
    }
}
