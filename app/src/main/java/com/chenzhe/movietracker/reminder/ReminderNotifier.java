package com.chenzhe.movietracker.reminder;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.chenzhe.movietracker.R;
import com.chenzhe.movietracker.data.local.dao.ReminderDao;
import com.chenzhe.movietracker.ui.detail.MovieDetailActivity;
import com.chenzhe.movietracker.util.PosterUrls;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 通知拼装与发送。
 * <p>
 * ensureChannel：Android 8+ 必需，应用启动与每次发送前都会兜底调用（幂等）。
 * notifyDue：一条到期的提醒 → 系统通知。海报小图从 Glide 磁盘缓存同步取（Worker 在后台线程），
 * 取不到就只发文字，不阻塞任务。发送成功返回 true，Worker 据此才把记录标记为已提醒（去重）。
 */
public final class ReminderNotifier {

    private static final String TAG = "ReminderNotifier";
    public static final String CHANNEL_ID = "release_reminders";
    private static final int POSTER_TIMEOUT_SEC = 3;

    private ReminderNotifier() {
    }

    /** 创建「上映提醒」通知渠道（重复调用安全）。 */
    public static void ensureChannel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(context.getString(R.string.reminder_channel_desc));
        manager.createNotificationChannel(channel);
    }

    /**
     * 系统是否允许本应用发通知。
     * <p>
     * 两个独立开关都要查：Android 13+ 的 POST_NOTIFICATIONS 运行时权限，
     * 以及设置页/渠道的应用级通知开关（areNotificationsEnabled 不覆盖前者——
     * 权限被拒时它仍返回 true，只查它会误发通知并误标已提醒）。
     */
    public static boolean canPost(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    /**
     * 发送一条上映提醒。notification id 用 movieId，同一部影视天然互斥替换。
     *
     * @return true 表示已真正交给系统
     */
    public static boolean notifyDue(Context context, ReminderDao.DueReminder due) {
        ensureChannel(context);
        String releaseDate = due.releaseDate;
        LocalDate release = ReminderRules.parseReleaseDate(releaseDate);
        ReminderRules.Scenario scenario =
                ReminderRules.describe(releaseDate, due.remindAt, System.currentTimeMillis());

        String contentText;
        DateTimeFormatter dayFormat = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA);
        switch (scenario) {
            case TODAY:
                contentText = context.getString(R.string.reminder_text_today);
                break;
            case RELEASED:
                contentText = release == null
                        ? context.getString(R.string.reminder_text_released)
                        : context.getString(R.string.reminder_text_released_on,
                                release.format(dayFormat));
                break;
            case ADVANCE:
            default:
                contentText = release == null
                        ? context.getString(R.string.reminder_text_advance)
                        : context.getString(R.string.reminder_text_advance_on,
                                release.format(dayFormat));
                break;
        }

        // 点击跳转详情页：按 parentActivityName 补全返回栈（详情 ← 首页），
        // 否则从通知进详情后按返回会直接退出 App；详情页自己会拉数据，离线时它有自己的错误态
        Intent intent = MovieDetailActivity.createIntent(context, due.movieId, due.title);
        PendingIntent pendingIntent = androidx.core.app.TaskStackBuilder.create(context)
                .addNextIntentWithParentStack(intent)
                .getPendingIntent(due.movieId,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_bell)
                        .setContentTitle(context.getString(R.string.reminder_notify_title,
                                due.title))
                        .setContentText(contentText)
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(contentText))
                        .setContentIntent(pendingIntent)
                        .setAutoCancel(true)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        Bitmap poster = loadPosterQuietly(context, due.posterPath);
        if (poster != null) {
            builder.setLargeIcon(poster);
        }

        try {
            NotificationManagerCompat.from(context).notify(due.movieId, builder.build());
            return true;
        } catch (SecurityException e) {
            // 权限在检查后被收回的极端情况：按发送失败处理，下轮重试
            Log.w(TAG, "post notification denied", e);
            return false;
        }
    }

    /**
     * 只从 Glide 磁盘缓存同步取海报缩略图当 largeIcon；取不到返回 null 只发文字。
     * onlyRetrieveFromCache：绝不在 WorkManager 任务里发网络请求（弱网下每条都拖满超时）；
     * 外层 get 超时略大于 Glide 的 2s，且超时后 cancel，不占住工作线程。
     */
    private static Bitmap loadPosterQuietly(Context context, String posterPath) {
        String url = PosterUrls.posterThumb(posterPath);
        if (url == null) {
            return null;
        }
        com.bumptech.glide.request.FutureTarget<Bitmap> future = null;
        try {
            future = Glide.with(context.getApplicationContext())
                    .asBitmap()
                    .load(url)
                    .onlyRetrieveFromCache(true)
                    .timeout(2000)
                    .submit();
            return future.get(POSTER_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.d(TAG, "poster unavailable for reminder icon: " + e.getMessage());
            return null;
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
        }
    }
}
