package com.chenzhe.movietracker.widget;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.chenzhe.movietracker.R;
import com.chenzhe.movietracker.util.InsetsHelper;

/**
 * 小组件配置页：添加小组件时由启动器拉起（widget_movie_tracker_info.xml 的
 * android:configure 指向这里），按实例选择要展示的分区。
 * <p>
 * 系统约定必须遵守：
 * <ul>
 *   <li>onCreate 先 setResult(RESULT_CANCELED)——用户中途返回视为放弃添加；</li>
 *   <li>保存后带 EXTRA_APPWIDGET_ID 回 RESULT_OK，启动器才会真正放置实例；</li>
 *   <li>widgetId 非法（-1，比如被直接启动）时立即结束，不能拿 -1 去存配置。</li>
 * </ul>
 * 配置按 appWidgetId 存进 {@link WidgetPrefs}，多实例互不影响。
 */
public class WidgetConfigureActivity extends AppCompatActivity {

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private SwitchCompat switchReminders;
    private SwitchCompat switchRating;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(RESULT_CANCELED);

        Intent incoming = getIntent();
        if (incoming != null) {
            widgetId = incoming.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }

        setContentView(R.layout.activity_widget_configure);
        InsetsHelper.applySystemBarInsets(findViewById(R.id.root_widget_configure));

        switchReminders = findViewById(R.id.switch_configure_reminders);
        switchRating = findViewById(R.id.switch_configure_rating);
        switchReminders.setChecked(WidgetPrefs.showReminders(this, widgetId));
        switchRating.setChecked(WidgetPrefs.showRating(this, widgetId));

        findViewById(R.id.button_configure_save).setOnClickListener(v -> save());
    }

    /** 保存选择 → 回 RESULT_OK → 立刻按新配置刷一次该实例。 */
    private void save() {
        WidgetPrefs.setSections(this, widgetId,
                switchReminders.isChecked(), switchRating.isChecked());
        WidgetRenderer.refreshNow(this);

        Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        setResult(RESULT_OK, result);
        finish();
    }
}
