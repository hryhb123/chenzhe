package com.chenzhe.movietracker.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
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

import com.bumptech.glide.Glide;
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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 小组件渲染器：在独立单线程里读 Room（禁止主线程查询），
 * 海报用 Glide 仅取缓存（断网也能显示已缓存海报；缓存 miss 回退占位图，不发网络请求），
 * 组装 RemoteViews 后整体推送给本应用的所有小组件实例。
 * 主 App 数据变化（加看单 / 打分 / 设提醒 / 提醒发送成功）后调用 {@link #scheduleRefresh}。
 */
public final class WidgetRenderer {

    private static final String TAG = "WidgetRenderer";
    private static final int MAX_REMINDER_ROWS = 3;
    private static final long LOAD_TIMEOUT_MS = 5000;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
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

    private static void render(Context context) {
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

        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] widgetIds = manager.getAppWidgetIds(new ComponentName(context, MovieWidgetProvider.class));
        if (widgetIds.length == 0) return;
        for (int widgetId : widgetIds) {
            try {
                manager.updateAppWidget(widgetId, buildViews(context, widgetId, count, reminders, latest));
            } catch (Exception e) {
                // 实例可能已被移除，跳过即可
                Log.w(TAG, "更新小组件失败 id=" + widgetId, e);
            }
        }
    }

    private static RemoteViews buildViews(Context context, int widgetId, int watchlistCount,
                                          List<ReminderDao.UpcomingReminder> reminders,
                                          RatingDao.LatestRating latest) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_movie_tracker);

        views.setTextViewText(R.id.widget_updated,
                context.getString(R.string.widget_updated_at,
                        new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date())));

        // 看单数量区
        views.setTextViewText(R.id.widget_watchlist_count, String.valueOf(watchlistCount));
        views.setTextViewText(R.id.widget_watchlist_hint, context.getString(
                watchlistCount > 0 ? R.string.widget_watchlist_hint : R.string.widget_watchlist_empty_hint));
        views.setOnClickPendingIntent(R.id.widget_watchlist_row,
                activityIntent(context, WatchlistActivity.createIntent(context), 1000 + widgetId));

        // 提醒区
        boolean hasReminders = !reminders.isEmpty();
        views.setViewVisibility(R.id.widget_reminders_empty, hasReminders ? View.GONE : View.VISIBLE);
        for (int i = 0; i < MAX_REMINDER_ROWS; i++) {
            if (i >= reminders.size()) {
                views.setViewVisibility(ROW_IDS[i], View.GONE);
                continue;
            }
            ReminderDao.UpcomingReminder item = reminders.get(i);
            views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            views.setTextViewText(TITLE_IDS[i], item.title);
            views.setTextViewText(CHIP_IDS[i], reminderChipText(context, item));
            setPoster(context, views, item.posterPath, POSTER_IDS[i]);
            PendingIntent open = activityIntent(context,
                    MovieDetailActivity.createIntent(context, item.movieId, item.title),
                    2000 + widgetId * 31 + i);
            views.setOnClickPendingIntent(ROW_IDS[i], open);
        }

        // 最近评分区
        if (latest != null) {
            views.setTextViewText(R.id.widget_rating_title, latest.title);
            views.setTextViewText(R.id.widget_rating_score,
                    context.getString(R.string.widget_rating_score, latest.score));
            views.setTextViewTextSize(R.id.widget_rating_title, TypedValue.COMPLEX_UNIT_SP, 12);
            views.setOnClickPendingIntent(R.id.widget_rating_row, activityIntent(context,
                    MovieDetailActivity.createIntent(context, latest.movieId, latest.title),
                    3000 + widgetId * 7));
        } else {
            views.setTextViewText(R.id.widget_rating_title,
                    context.getString(R.string.widget_rating_empty));
            views.setTextViewTextSize(R.id.widget_rating_title, TypedValue.COMPLEX_UNIT_SP, 11);
            views.setOnClickPendingIntent(R.id.widget_rating_row, activityIntent(context,
                    WatchlistActivity.createIntent(context), 3000 + widgetId * 7));
        }

        // 整卡点击 → 首页（内层各行的 PendingIntent 优先响应）
        views.setOnClickPendingIntent(R.id.widget_root,
                activityIntent(context, new Intent(context, MainActivity.class), 4000 + widgetId));
        // 手动刷新按钮 → 广播回 provider 重渲染
        views.setOnClickPendingIntent(R.id.widget_refresh,
                PendingIntent.getBroadcast(context, 5000 + widgetId,
                        new Intent(ACTION_REFRESH)
                                .setComponent(new ComponentName(context, MovieWidgetProvider.class)),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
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

    /** 海报：只从磁盘缓存取（断网可显示），取不到回退占位背景。 */
    private static void setPoster(Context context, RemoteViews views, String posterPath, int viewId) {
        if (posterPath == null || posterPath.isEmpty()) {
            views.setImageViewResource(viewId, R.drawable.widget_poster_bg);
            return;
        }
        try {
            Future<Bitmap> future = Glide.with(context)
                    .asBitmap()
                    .load(PosterUrls.posterThumb(posterPath))
                    .onlyRetrieveFromCache(true)
                    .timeout(2000)
                    .submit(60, 90);
            Bitmap bitmap = future.get(LOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            views.setImageViewBitmap(viewId, bitmap);
        } catch (Exception e) {
            views.setImageViewResource(viewId, R.drawable.widget_poster_bg);
        }
    }

    private static PendingIntent activityIntent(Context context, Intent inner, int requestCode) {
        // 显式不可变：Android 12+ 强制要求，低版本兼容
        return PendingIntent.getActivity(context, requestCode, inner,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
