package com.chenzhe.movietracker.reminder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * 提醒调度规则单元测试（纯 JVM，无 Android 依赖）。
 * 覆盖：日期解析容错、三条提醒时刻规则的命中与边界、场景判定的全部分支。
 */
public class ReminderRulesTest {

    /** 用系统默认时区把本地时刻换算成 epoch 毫秒（与被测代码同一时区口径）。 */
    private static long epoch(String localDateTime) {
        return LocalDateTime.parse(localDateTime)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static long epochOf(LocalDate date, int hour) {
        return date.atTime(LocalTime.of(hour, 0))
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    // ------------------------------------------------------------ 日期解析

    @Test
    public void parseReleaseDateAcceptsValidDate() {
        assertEquals(LocalDate.of(2026, 5, 1), ReminderRules.parseReleaseDate("2026-05-01"));
    }

    @Test
    public void parseReleaseDateTrimsSurroundingSpace() {
        assertEquals(LocalDate.of(2026, 5, 1), ReminderRules.parseReleaseDate("  2026-05-01  "));
    }

    @Test
    public void parseReleaseDateRejectsBadInput() {
        assertNull(ReminderRules.parseReleaseDate(null));
        assertNull(ReminderRules.parseReleaseDate(""));
        assertNull(ReminderRules.parseReleaseDate("   "));
        assertNull(ReminderRules.parseReleaseDate("2026/05/01"));
        assertNull(ReminderRules.parseReleaseDate("not-a-date"));
    }

    // ------------------------------------------------------------ 提醒时刻三条规则

    @Test
    public void invalidDateYieldsInvalidRemindAt() {
        assertEquals(ReminderRules.INVALID, ReminderRules.computeRemindAt(null, epoch("2026-05-01T00:00")));
        assertEquals(ReminderRules.INVALID, ReminderRules.computeRemindAt("bad", epoch("2026-05-01T00:00")));
    }

    /** 规则 1：距上映还早 → 上映前一天 9 点。 */
    @Test
    public void farFutureReleaseRemindsDayBeforeAtNine() {
        long now = epoch("2026-05-01T00:00");
        assertEquals(epoch("2026-05-09T09:00"), ReminderRules.computeRemindAt("2026-05-10", now));
    }

    /** 规则 2：前一天 9 点已过、上映日 9 点未到 → 落到上映当天 9 点。 */
    @Test
    public void missedDayBeforeFallsBackToReleaseMorning() {
        long now = epoch("2026-05-09T10:00");
        assertEquals(epoch("2026-05-10T09:00"), ReminderRules.computeRemindAt("2026-05-10", now));
    }

    /** 边界：恰好等于前一天 9 点（不算「还没到」）→ 走规则 2。 */
    @Test
    public void exactlyAtDayBeforeNineFallsToRuleTwo() {
        long now = epoch("2026-05-09T09:00");
        assertEquals(epoch("2026-05-10T09:00"), ReminderRules.computeRemindAt("2026-05-10", now));
    }

    /** 规则 3：上映日 9 点也过了 → 立即补发（返回 now）。 */
    @Test
    public void pastReleaseRemindsImmediately() {
        long now = epoch("2026-05-10T12:00");
        assertEquals(now, ReminderRules.computeRemindAt("2026-05-10", now));
        assertEquals(now, ReminderRules.computeRemindAt("2026-01-01", now));
    }

    // ------------------------------------------------------------ 场景判定

    @Test
    public void describeInvalidInputs() {
        long now = epoch("2026-05-10T12:00");
        assertEquals(ReminderRules.Scenario.INVALID, ReminderRules.describe(null, now, now));
        assertEquals(ReminderRules.Scenario.INVALID, ReminderRules.describe("2026-05-10", ReminderRules.INVALID, now));
    }

    /** 用相对「真实今天」的日期构造分支（describe 内部依赖 LocalDate.now()）。 */
    @Test
    public void describeUpcomingWhenRemindTimeNotReached() {
        LocalDate release = LocalDate.now().plusDays(5);
        long remindAt = epochOf(release, 9);
        long now = epochOf(LocalDate.now(), 0);
        assertEquals(ReminderRules.Scenario.UPCOMING, ReminderRules.describe(release.toString(), remindAt, now));
    }

    @Test
    public void describeAdvanceWhenDueButNotReleasedYet() {
        LocalDate release = LocalDate.now().plusDays(2);
        long remindAt = epochOf(release, 8);
        long now = epochOf(release, 9);
        assertEquals(ReminderRules.Scenario.ADVANCE, ReminderRules.describe(release.toString(), remindAt, now));
    }

    @Test
    public void describeTodayWhenReleaseIsToday() {
        LocalDate release = LocalDate.now();
        long remindAt = epochOf(release, 8);
        long now = epochOf(release, 9);
        assertEquals(ReminderRules.Scenario.TODAY, ReminderRules.describe(release.toString(), remindAt, now));
    }

    @Test
    public void describeReleasedWhenDateInThePast() {
        LocalDate release = LocalDate.now().minusDays(1);
        long remindAt = epochOf(release, 9);
        long now = epochOf(LocalDate.now(), 9);
        assertEquals(ReminderRules.Scenario.RELEASED, ReminderRules.describe(release.toString(), remindAt, now));
    }
}
