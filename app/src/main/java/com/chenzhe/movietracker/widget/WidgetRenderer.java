package com.chenzhe.movietracker.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import androidx.activity.result.IntentSenderRequest;
import androidx.core.app.TaskStackBuilder;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.FutureTarget;
import com.chenzhe.movietracker.MainActivity;
import com.chenzhe.movietracker.R;
import com.chenzhe.movietracker.data.local.AppDatabase;
import com.chenzhe.movietracker.data.local.dao.RatingDao;
import com.chenzhe.movietracker.data.local.dao.ReminderDao;
import com.chenzhe.movietracker.ui.detail.MovieDetailActivity;
import com.chenzhe.movietracker.ui.watchlist.WatchlistActivity;
import com.chenzhe.movietracker.util.PosterUrls;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 小组件渲染器：在独立单线程里读 Room（禁止主线程查询），
 * 海报用 Glide 仅取缓存（断网也能显示已缓存海报；缓存 miss 回退占位图，不发网络请求），
 * 按每个实例在配置页里的分区开关组装 RemoteViews，再逐个推送。
 * 主 App 数据变化（加看单 / 打分 / 设提醒 / 提醒发送成功）后调用 {@link #scheduleRefresh}。
 */
public final class WidgetRenderer {

    private static final String TAG = "WidgetRenderer";
    private static final int MAX_REMINDER_ROWS = 3;
    /** 外层等待略大于 Glide 自身 2s 超时，避免占住单线程太久；超时后 cancel 释放。 */
    private static final long LOAD_TIMEOUT_MS = 2500;

    /** 命名线程：排查 ANR / 死锁时 dump 里能一眼认出是谁的池子。 */
    private static final ExecutorService EXECUTOR =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "widget-render"));
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static volatile Context pendingApp;
    private static final Runnable PENDING_REFRESH = () -> {
        Context app = pendingApp;
        if (app != null) EXECUTOR.execute(() -> render(app));
    };

    private static final int[] ROW_IDS = {
            R.id.widget_reminder_row_1, R.id.widget_reminder_row_2, R.id.widget_reminder_row_3};
    private static final int[] POSTER_IDS = {
            R.id.widget_reminder_poster_1, R.id.widget_reminder_poster_2, R.id.widget_reminder_poster_3};
    private static final int[] TITLE_IDS = {
            R.id.widget_reminder_title_1, R.id.widget_reminder_title_2, R.id.widget_reminder_title_3};
    private static final int[] CHIP_IDS = {
            R.id.widget_reminder_chip_1, R.id.widget_reminder_chip_2, R.id.widget_reminder_chip_3};

    private WidgetRenderer() {}

    /** 卡片右上角手动刷新按钮的广播 action（显式发给 provider，不走 intent-filter）。 */
    public static final String ACTION_REFRESH = "com.chenzhe.movietracker.action.WIDGET_REFRESH";

    /** 防抖：写库后合并连续刷新请求，400ms 后执行。 */
    public static void scheduleRefresh(Context context) {
        pendingApp = context.getApplicationContext();
        MAIN_HANDLER.removeCallbacks(PENDING_REFRESH);
        MAIN_HANDLER.postDelayed(PENDING_REFRESH, 400);
    }

    /** provider 各回调入口（已在后台线程渲染，可重复调用）。 */
    public static void refreshNow(Context context) {
        EXECUTOR.execute(() -> render(context.getApplicationContext()));
    }

    /**
     * 广播回调专用：带 goAsync 的 PendingResult。
     * 冷启动（如 force-stop 后系统触发 onUpdate）时进程是缓存态，
     * 没有挂起广播的话会被后台冻结器冻住，渲染线程永远轮不上——
     * 小组件就会一直停在占位图。PendingResult.finish() 前进程保持活跃。
     */
    public static void refreshNow(Context context,
            @androidx.annotation.Nullable AppWidgetProvider.PendingResult pendingResult) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                render(app);
            } finally {
                if (pendingResult != null) {
                    MAIN_HANDLER.post(pendingResult::finish);
                }
            }
        });
    }

    private static void render(Context context) {
        // 先确认有实例再读库：没有小组件时不做任何无谓的查询与取图
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] widgetIds = manager.getAppWidgetIds(
                new ComponentName(context, MovieWidgetProvider.class));
        if (widgetIds.length == 0) return;

        AppDatabase db = AppDatabase.get(context);
        int count;
        List<ReminderDao.UpcomingReminder> reminders;
        RatingDao.LatestRating latest;
        try {
            count = db.watchlistDao().countSync();
            reminders = db.reminderDao().fetchUpcoming(MAX_REMINDER_ROWS);
            latest = db.ratingDao().fetchLatestWithMovie();
        } catch (Exception e) {
            Log.w(TAG, "读取小组件数据失败", e);
            return;
        }

        // 同一次渲染内共享取图结果（多实例同海报不重复读缓存），null 也记为已查
        Map<String, Bitmap> posterCache = new HashMap<>();
        for (int widgetId : widgetIds) {
            try {
                RemoteViews views = buildViews(context, widgetId, count, reminders, latest,
                        WidgetPrefs.showReminders(context, widgetId),
                        WidgetPrefs.showRating(context, widgetId),
                        posterCache);
                manager.updateAppWidget(widgetId, views);
            } catch (Exception e) {
                // 实例可能已被移除，跳过即可
                Log.w(TAG, "更新小组件失败 id=" + widgetId, e);
            }
        }
    }

    private static RemoteViews buildViews(Context context, int widgetId, int watchlistCount,
                                          List<ReminderDao.UpcomingReminder> reminders,
                                          RatingDao.LatestRating latest,
                                          boolean showReminders, boolean showRating,
                                          Map<String, Bitmap> posterCache) {
        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_movie_tracker);

        views.setTextViewText(R.id.widget_updated,
                context.getString(R.string.widget_updated_at,
                        new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date())));

        // 看单数量区（始终显示）
        views.setTextViewText(R.id.widget_watchlist_count, String.valueOf(watchlistCount));
        views.setTextViewText(R.id.widget_watchlist_hint, context.getString(
                watchlistCount > 0 ? R.string.widget_watchlist_hint : R.string.widget_watchlist_empty_hint));
        views.setOnClickPendingIntent(R.id.widget_watchlist_row,
                stackIntent(context, WatchlistActivity.createIntent(context), 1000 + widgetId));

        // 提醒区（配置页可关）
        boolean hasReminders = showReminders && !reminders.isEmpty();
        views.setViewVisibility(R.id.widget_divider_reminders, showReminders ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_reminders_header, showReminders ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_reminders_empty, hasReminders ? View.GONE
                : (showReminders ? View.VISIBLE : View.GONE));
        for (int i = 0; i < MAX_REMINDER_ROWS; i++) {
            if (!showReminders || i >= reminders.size()) {
                views.setViewVisibility(ROW_IDS[i], View.GONE);
                continue;
            }
            ReminderDao.UpcomingReminder item = reminders.get(i);
            views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            views.setTextViewText(TITLE_IDS[i], item.title);
            views.setTextViewText(CHIP_IDS[i], reminderChipText(context, item));
            // 已提醒项视觉弱化：灰底灰字，与琥珀色「N 天后 / 今天」区分
            views.setInt(CHIP_IDS[i], "setBackgroundResource",
                    item.notified ? R.drawable.widget_chip_neutral_bg : R.drawable.widget_chip_bg);
            views.setTextColor(CHIP_IDS[i], context.getColor(
                    item.notified ? R.color.widget_chip_text_muted : R.color.score_accent));
            setPoster(context, views, item.posterPath, POSTER_IDS[i], posterCache);
            views.setOnClickPendingIntent(ROW_IDS[i], stackIntent(context,
                    MovieDetailActivity.createIntent(context, item.movieId, item.title),
                    reminderRequestCode(widgetId, i)));
        }

        // 最近评分区（配置页可关）
        views.setViewVisibility(R.id.widget_divider_rating, showRating ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_rating_row, showRating ? View.VISIBLE : View.GONE);
        if (showRating) {
            if (latest != null) {
                views.setTextViewText(R.id.widget_rating_title, latest.title);
                views.setTextViewText(R.id.widget_rating_score,
                        context.getString(R.string.widget_rating_score, latest.score));
                views.setTextViewTextSize(R.id.widget_rating_title, TypedValue.COMPLEX_UNIT_SP, 12);
                views.setOnClickPendingIntent(R.id.widget_rating_row, stackIntent(context,
                        MovieDetailActivity.createIntent(context, latest.movieId, latest.title),
                        30000 + widgetId));
            } else {
                views.setTextViewText(R.id.widget_rating_title,
                        context.getString(R.string.widget_rating_empty));
                views.setTextViewTextSize(R.id.widget_rating_title, TypedValue.COMPLEX_UNIT_SP, 11);
                views.setOnClickPendingIntent(R.id.widget_rating_row,
                        stackIntent(context, WatchlistActivity.createIntent(context),
                                30000 + widgetId));
            }
        }

        // 整卡点击 → 首页（复用已有任务栈，不在首页上再叠一层首页）
        views.setOnClickPendingIntent(R.id.widget_root,
                activityIntent(context, new Intent(context, MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        40000 + widgetId));
        // 手动刷新按钮 → 广播回 provider 重渲染
        views.setOnClickPendingIntent(R.id.widget_refresh,
                PendingIntent.getBroadcast(context, 50000 + widgetId,
                        new Intent(ACTION_REFRESH)
                                .setComponent(new ComponentName(context, MovieWidgetProvider.class)),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    /**
     * 提醒行 requestCode 按「类型 × 100000 + 实例 × 10 + 行号」分域，
     * 与评分 / 整卡等其它区的号段彻底隔离，避免整数碰撞后 FLAG_UPDATE_CURRENT 互相覆盖。
     */
    private static int reminderRequestCode(int widgetId, int rowIndex) {
        return 200000 + widgetId * 10 + rowIndex;
    }

    /** 提醒行日期胶囊：已提醒 / 待发送 / N 天后 / 今天 / 待映。 */
    private static String reminderChipText(Context context, ReminderDao.UpcomingReminder item) {
        if (item.notified) return context.getString(R.string.widget_remind_notified);
        long now = System.currentTimeMillis();
        if (item.remindAt <= now) return context.getString(R.string.widget_remind_pending);
        String release = item.releaseDate;
        if (release == null || release.isEmpty()) return context.getString(R.string.widget_date_unknown);
        try {
            Date date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(release);
            if (date == null) return context.getString(R.string.widget_date_unknown);
            long days = (date.getTime() - now) / (24 * 3600 * 1000L);
            if (days <= 0) return context.getString(R.string.widget_remind_today);
            if (days > 30) return new SimpleDateFormat("MM-dd", Locale.getDefault()).format(date);
            return context.getString(R.string.widget_remind_in, (int) days);
        } catch (java.text.ParseException e) {
            return context.getString(R.string.widget_date_unknown);
        }
    }

    /** 海报：只从磁盘缓存取（断网可显示），同一次渲染内按路径缓存结果，取不到回退占位背景。 */
    private static void setPoster(Context context, RemoteViews views, String posterPath,
                                  int viewId, Map<String, Bitmap> posterCache) {
        if (posterPath == null || posterPath.isEmpty()) {
            views.setImageViewResource(viewId, R.drawable.widget_poster_bg);
            return;
        }
        if (posterCache.containsKey(posterPath)) {
            Bitmap cached = posterCache.get(posterPath);
            if (cached != null) {
                views.setImageViewBitmap(viewId, cached);
            } else {
                views.setImageViewResource(viewId, R.drawable.widget_poster_bg);
            }
            return;
        }
        FutureTarget<Bitmap> future = null;
        try {
            future = Glide.with(context)
                    .asBitmap()
                    .load(PosterUrls.posterThumb(posterPath))
                    .onlyRetrieveFromCache(true)
                    .timeout(2000)
                    .submit(60, 90);
            Bitmap bitmap = future.get(LOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            posterCache.put(posterPath, bitmap);
            views.setImageViewBitmap(viewId, bitmap);
        } catch (Exception e) {
            posterCache.put(posterPath, null);
            views.setImageViewResource(viewId, R.drawable.widget_poster_bg);
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true); // 超时后释放，避免占住 widget 单线程
            }
        }
    }

    /**
     * 从桌面/通知直达内页时按 manifest 的 parentActivityName 补全返回栈：
     * 详情 ← 首页，看单 ← 首页。否则从小组件进详情后按返回会直接退回桌面。
     */
    private static PendingIntent stackIntent(Context context, Intent inner, int requestCode) {
        TaskStackBuilder stack = TaskStackBuilder.create(context);
        stack.addNextIntentWithParentStack(inner);
        return stack.getPendingIntent(requestCode,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent activityIntent(Context context, Intent inner, int requestCode) {
        // 显式不可变：Android 12+ 强制要求，低版本兼容
        return PendingIntent.getActivity(context, requestCode, inner,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
