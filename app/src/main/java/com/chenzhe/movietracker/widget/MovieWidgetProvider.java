package com.chenzhe.movietracker.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 桌面小组件入口。所有渲染都在 {@link WidgetRenderer} 的后台线程完成
 * （onUpdate 跑在主线程，绝不能在里面查库）。
 */
public class MovieWidgetProvider extends AppWidgetProvider {

    private static final String TAG = "MovieWidgetProvider";

    @Override
    public void onReceive(Context context, Intent intent) {
        // 手动刷新按钮的显式广播：action 不是 APPWIDGET_* 系列，必须自己拦下来
        if (WidgetRenderer.ACTION_REFRESH.equals(intent.getAction())) {
            Log.d(TAG, "manual refresh");
            WidgetRenderer.refreshNow(context);
            return;
        }
        super.onReceive(context, intent);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        Log.d(TAG, "onUpdate: " + appWidgetIds.length + " 个实例");
        WidgetRenderer.refreshNow(context);
    }

    @Override
    public void onEnabled(Context context) {
        // 首个实例被添加
        Log.d(TAG, "onEnabled");
        WidgetRenderer.refreshNow(context);
    }

    @Override
    public void onDisabled(Context context) {
        // 最后一个实例被移除
        Log.d(TAG, "onDisabled");
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        Log.d(TAG, "onDeleted: " + appWidgetIds.length + " 个实例");
    }
}
