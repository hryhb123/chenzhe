package com.chenzhe.movietracker.reminder;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.chenzhe.movietracker.data.local.AppDatabase;
import com.chenzhe.movietracker.data.local.dao.ReminderDao;

import java.util.List;

/**
 * 周期提醒任务：每 {@link ReminderRules#CHECK_INTERVAL_MIN} 分钟被系统调度一次。
 * <p>
 * doWork 流程（全程在 WorkManager 的后台线程，可安全做同步查询）：
 * <ol>
 *   <li>查「enabled 且未通知且 remind_at ≤ now」的到期提醒；</li>
 *   <li>逐条发通知，发送成功才 markNotified —— 没有通知权限时 canPost=false，
 *       本条不置已提醒，用户之后开权限下一轮自动补发，不重复弹；</li>
 *   <li>单条异常只跳过该条，不影响其余，任务本身总是 success（失败重试交给下一轮周期）。</li>
 * </ol>
 */
public class ReminderWorker extends Worker {

    private static final String TAG = "ReminderWorker";

    public ReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appContext = getApplicationContext();
        ReminderDao dao = AppDatabase.get(appContext).reminderDao();

        List<ReminderDao.DueReminder> due = dao.fetchDue(System.currentTimeMillis());
        if (due.isEmpty()) {
            return Result.success();
        }
        if (!ReminderNotifier.canPost(appContext)) {
            // 权限没开：不发、不标记，等用户授权后下一轮补发（界面上已有明确提示）
            Log.i(TAG, "notifications disabled by user, " + due.size() + " reminder(s) deferred");
            return Result.success();
        }

        int sent = 0;
        for (ReminderDao.DueReminder item : due) {
            if (isStopped()) {
                // 系统要求终止（被取消/超期）：不再发剩余通知，未标记的下一轮自动补发
                Log.i(TAG, "worker stopped, abort remaining items");
                break;
            }
            try {
                if (ReminderNotifier.notifyDue(appContext, item)) {
                    dao.markNotified(item.movieId, System.currentTimeMillis());
                    sent++;
                }
            } catch (Exception e) {
                Log.w(TAG, "failed to notify movie " + item.movieId, e);
            }
        }
        Log.i(TAG, "reminder pass done: " + sent + "/" + due.size() + " posted");
        if (sent > 0) {
            // 已提醒状态变了，小组件胶囊要跟着刷
            com.chenzhe.movietracker.widget.WidgetRenderer.scheduleRefresh(appContext);
        }
        return Result.success();
    }
}
