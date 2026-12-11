package com.chenzhe.movietracker.reminder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

/**
 * 提醒调度规则（纯逻辑，无 Android 依赖，方便讲解与单测）。
 * <p>
 * 设置提醒时按以下优先级计算「应提醒时刻」remind_at（一次只命中一条）：
 * <ol>
 *   <li><b>提前一天</b>：上映前一天上午 {@value #REMIND_HOUR} 点（本地时区）；</li>
 *   <li><b>当天补早</b>：若「前一天 {@value #REMIND_HOUR} 点」已过但上映当天
 *       {@value #REMIND_HOUR} 点还没到 → 提醒时刻 = 上映当天 {@value #REMIND_HOUR} 点；</li>
 *   <li><b>逾期补发</b>：上映日已过 → 提醒时刻 = 设置当下，周期任务下一轮
 *       （≤{@value #CHECK_INTERVAL_MIN} 分钟）补发一条「已上映」。</li>
 * </ol>
 * 周期任务每 {@value #CHECK_INTERVAL_MIN} 分钟扫一遍「enabled 且 notified=0 且 remind_at ≤ now」；
 * 通知发送成功才置 notified=1——去重靠这个标记；重新开启提醒会复位，允许再提醒一次。
 */
public final class ReminderRules {

    /** 提醒当天的几点（本地时区）。 */
    public static final int REMIND_HOUR = 9;

    /** WorkManager 周期任务的检查间隔（分钟），15 是系统下限。 */
    public static final int CHECK_INTERVAL_MIN = 15;

    /** 上映日期无效（解析失败 / 缺失）时的提醒时刻取值。 */
    public static final long INVALID = -1L;

    private ReminderRules() {
    }

    /** 解析 TMDb 日期（yyyy-MM-dd）；空串 / 格式异常返回 null，调用方按「无法提醒」处理。 */
    @Nullable
    public static LocalDate parseReleaseDate(@Nullable String releaseDate) {
        if (releaseDate == null || releaseDate.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(releaseDate.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * 按规则计算提醒时刻。
     *
     * @param releaseDate 上映日期（yyyy-MM-dd）
     * @param now         当前时刻（epoch 毫秒）
     * @return 提醒时刻（epoch 毫秒）；上映日期无效时返回 {@link #INVALID}
     */
    public static long computeRemindAt(@Nullable String releaseDate, long now) {
        LocalDate release = parseReleaseDate(releaseDate);
        if (release == null) {
            return INVALID;
        }
        ZoneId zone = ZoneId.systemDefault();
        // 规则 1：上映前一天 REMIND_HOUR:00
        long oneDayBefore =
                release.minusDays(1).atTime(LocalTime.of(REMIND_HOUR, 0)).atZone(zone)
                        .toInstant().toEpochMilli();
        if (oneDayBefore > now) {
            return oneDayBefore;
        }
        // 规则 2：前一天已过、上映当天还没到点 → 当天 REMIND_HOUR:00
        long dayOf =
                release.atTime(LocalTime.of(REMIND_HOUR, 0)).atZone(zone).toInstant()
                        .toEpochMilli();
        if (dayOf > now) {
            return dayOf;
        }
        // 规则 3：已上映 → 立即补发
        return now;
    }

    /** 场景判定：决定通知正文与界面提示怎么说。 */
    @NonNull
    public static Scenario describe(@Nullable String releaseDate, long remindAt, long now) {
        LocalDate release = parseReleaseDate(releaseDate);
        if (release == null || remindAt == INVALID) {
            return Scenario.INVALID;
        }
        if (remindAt > now) {
            return Scenario.UPCOMING;   // 还没到点：界面显示「将于 x 提醒」
        }
        LocalDate today = LocalDate.now();
        if (release.isAfter(today)) {
            return Scenario.ADVANCE;    // 到点且还没到上映日：提前提醒
        }
        if (release.equals(today)) {
            return Scenario.TODAY;      // 今天上映
        }
        return Scenario.RELEASED;       // 已上映：补发
    }

    /** 提醒场景。 */
    public enum Scenario {
        /** 提醒时刻未到（界面展示用）。 */
        UPCOMING,
        /** 提前一天 / 即将上映。 */
        ADVANCE,
        /** 上映当天。 */
        TODAY,
        /** 已上映补发。 */
        RELEASED,
        /** 上映日期无效。 */
        INVALID;
    }
}
