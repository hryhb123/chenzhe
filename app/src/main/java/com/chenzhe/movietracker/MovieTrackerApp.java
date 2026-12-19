package com.chenzhe.movietracker;

import android.app.Application;

import com.chenzhe.movietracker.data.remote.OfflineCacheSeeder;
import com.chenzhe.movietracker.data.remote.TMDbClient;
import com.chenzhe.movietracker.reminder.ReminderNotifier;
import com.chenzhe.movietracker.reminder.ReminderScheduler;

/**
 * 应用入口：进程一起来就把「上映提醒」的基础设施备好——
 * 通知渠道（Android 8+ 必需，发通知前也要有）与周期任务（WorkManager 持久化，重启后依旧运行）。
 * 之后用户在详情页开提醒只是写库，任务本身不用重复注册。
 * 同时初始化网络层的磁盘缓存目录（断网时可回看最近一次数据），
 * 并在首次安装时注入内置离线缓存种子（从没联过网的设备也能离线展示）。
 */
public class MovieTrackerApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        OfflineCacheSeeder.seedIfNeeded(this);
        TMDbClient.init(this);
        ReminderNotifier.ensureChannel(this);
        ReminderScheduler.ensureScheduled(this);
    }
}
