package com.chenzhe.movietracker.widget;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 小组件实例级设置（由 {@link WidgetConfigureActivity} 写入，渲染时读取）。
 * <p>
 * 按 appWidgetId 分键存储，多个小组件实例可以各自配置互不影响；
 * 实例删除时（onDeleted）清掉对应键，避免 SharedPreferences 残留。
 */
public final class WidgetPrefs {

    private static final String FILE = "widget_prefs";
    private static final String KEY_SHOW_REMINDERS = "show_reminders_";
    private static final String KEY_SHOW_RATING = "show_rating_";

    private WidgetPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean showReminders(Context context, int widgetId) {
        return prefs(context).getBoolean(KEY_SHOW_REMINDERS + widgetId, true);
    }

    public static boolean showRating(Context context, int widgetId) {
        return prefs(context).getBoolean(KEY_SHOW_RATING + widgetId, true);
    }

    public static void setSections(Context context, int widgetId,
                                   boolean reminders, boolean rating) {
        prefs(context).edit()
                .putBoolean(KEY_SHOW_REMINDERS + widgetId, reminders)
                .putBoolean(KEY_SHOW_RATING + widgetId, rating)
                .apply();
    }

    /** 实例被移除时清掉它的配置。 */
    public static void clear(Context context, int widgetId) {
        prefs(context).edit()
                .remove(KEY_SHOW_REMINDERS + widgetId)
                .remove(KEY_SHOW_RATING + widgetId)
                .apply();
    }
}
