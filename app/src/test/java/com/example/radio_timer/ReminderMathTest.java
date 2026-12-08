package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

public class ReminderMathTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final TimeZone BERLIN = TimeZone.getTimeZone("Europe/Berlin");
    private static final TimeZone ISTANBUL = TimeZone.getTimeZone("Europe/Istanbul");
    private static final long HOUR = 3_600_000L;

    /** Verilen saat dilimindeki duvar saatinin epoch ms karşılığı. */
    private static long at(TimeZone tz, int y, int m, int d, int h, int min) {
        GregorianCalendar c = new GregorianCalendar(tz, Locale.US);
        c.clear();
        c.set(y, m - 1, d, h, min, 0);
        return c.getTimeInMillis();
    }

    private static long utc(int y, int m, int d, int h, int min) {
        return at(UTC, y, m, d, h, min);
    }

    @Test
    public void laterToday_sameDay() {
        long now = at(ISTANBUL, 2026, 11, 26, 10, 0);
        assertEquals(at(ISTANBUL, 2026, 11, 26, 19, 0),
                ReminderMath.nextTriggerMillis(now, 19 * 60, ISTANBUL));
    }

    @Test
    public void alreadyPassed_nextDay() {
        long now = at(ISTANBUL, 2026, 11, 26, 20, 0);
        assertEquals(at(ISTANBUL, 2026, 11, 27, 19, 0),
                ReminderMath.nextTriggerMillis(now, 19 * 60, ISTANBUL));
    }

    @Test
    public void exactlyNow_nextDay() {
        long now = at(ISTANBUL, 2026, 11, 26, 19, 0);
        assertEquals(at(ISTANBUL, 2026, 11, 27, 19, 0),
                ReminderMath.nextTriggerMillis(now, 19 * 60, ISTANBUL));
    }

    @Test
    public void lastMinuteOfDay_1439() {
        long now = utc(2026, 12, 31, 23, 58);
        assertEquals(utc(2026, 12, 31, 23, 59), ReminderMath.nextTriggerMillis(now, 1439, UTC));
        long after = utc(2026, 12, 31, 23, 59) + 30_000L;
        assertEquals(utc(2027, 1, 1, 23, 59), ReminderMath.nextTriggerMillis(after, 1439, UTC));
    }

    @Test
    public void midnight_minuteZero() {
        long now = utc(2026, 2, 28, 12, 0);
        assertEquals(utc(2026, 3, 1, 0, 0), ReminderMath.nextTriggerMillis(now, 0, UTC));
    }

    @Test
    public void outOfRangeMinute_isClamped() {
        long now = utc(2026, 11, 26, 0, 30);
        assertEquals(utc(2026, 11, 26, 23, 59), ReminderMath.nextTriggerMillis(now, 5000, UTC));
        assertEquals(utc(2026, 11, 27, 0, 0), ReminderMath.nextTriggerMillis(now, -5, UTC));
    }

    @Test
    public void dst_springForward_berlin_keepsWallClock() {
        // 2026-03-29 02:00 CET -> 03:00 CEST. 19:00 duvar saati korunur, aralık 23 saat.
        long base = at(BERLIN, 2026, 3, 28, 19, 0);
        long next = ReminderMath.nextTriggerMillis(base + 1, 19 * 60, BERLIN);
        assertEquals(utc(2026, 3, 29, 17, 0), next); // 19:00 CEST = 17:00Z
        assertEquals(23 * HOUR, next - base);
    }

    @Test
    public void dst_springForward_berlin_nonexistentTime() {
        // 02:30 o gün yok: ileri kayar (03:30 CEST = 01:30Z) ve şimdiden sonradır.
        long now = at(BERLIN, 2026, 3, 29, 0, 0);
        long next = ReminderMath.nextTriggerMillis(now, 2 * 60 + 30, BERLIN);
        assertTrue(next > now);
        assertEquals(utc(2026, 3, 29, 1, 30), next);
    }

    @Test
    public void dst_fallBack_berlin_keepsWallClock() {
        // 2026-10-25 03:00 CEST -> 02:00 CET. 19:00 duvar saati korunur, aralık 25 saat.
        long base = at(BERLIN, 2026, 10, 24, 19, 0);
        long next = ReminderMath.nextTriggerMillis(base + 1, 19 * 60, BERLIN);
        assertEquals(utc(2026, 10, 25, 18, 0), next); // 19:00 CET = 18:00Z
        assertEquals(25 * HOUR, next - base);
    }

    @Test
    public void dst_fallBack_berlin_sameDayBeforeChange() {
        long now = at(BERLIN, 2026, 10, 25, 0, 0);
        long next = ReminderMath.nextTriggerMillis(now, 19 * 60, BERLIN);
        GregorianCalendar c = new GregorianCalendar(BERLIN, Locale.US);
        c.setTimeInMillis(next);
        assertEquals(25, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(19, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, c.get(Calendar.MINUTE));
    }

    // ---- isSameDay (V4)

    @Test
    public void isSameDay_sameDayLater() {
        long t = at(ISTANBUL, 2026, 11, 26, 19, 0);
        assertTrue(ReminderMath.isSameDay(t, t, ISTANBUL));
        assertTrue(ReminderMath.isSameDay(t, at(ISTANBUL, 2026, 11, 26, 23, 59), ISTANBUL));
    }

    @Test
    public void isSameDay_delayedToNextDay() {
        long t = at(ISTANBUL, 2026, 11, 26, 19, 0);
        assertFalse(ReminderMath.isSameDay(t, at(ISTANBUL, 2026, 11, 27, 8, 0), ISTANBUL));
    }

    @Test
    public void isSameDay_yearBoundary_sameDayOfYearDifferentYear() {
        long t = utc(2026, 12, 31, 12, 0);
        assertFalse(ReminderMath.isSameDay(t, utc(2027, 1, 1, 0, 0), UTC));
        assertFalse(ReminderMath.isSameDay(utc(2026, 3, 1, 12, 0), utc(2027, 3, 1, 12, 0), UTC));
    }

    @Test
    public void isSameDay_dependsOnTimeZone() {
        long t = utc(2026, 11, 26, 22, 30); // İstanbul'da 27 Kasım 01:30
        long now = utc(2026, 11, 26, 20, 0); // İstanbul'da 26 Kasım 23:00
        assertTrue(ReminderMath.isSameDay(t, now, UTC));
        assertFalse(ReminderMath.isSameDay(t, now, ISTANBUL));
    }

    @Test
    public void backupAlarmPastMidnight_isFilteredByDayCheck() {
        // R2: hatırlatma 23:50, yedek t + 20 dk = ertesi gün 00:10. Yedek t'yi taşır, gün farklı ⇒ bildirim yok.
        long now = at(ISTANBUL, 2026, 11, 26, 12, 0);
        long t = ReminderMath.nextTriggerMillis(now, 23 * 60 + 50, ISTANBUL);
        assertEquals(at(ISTANBUL, 2026, 11, 26, 23, 50), t);
        long backupFire = t + ReminderScheduler.BACKUP_DELAY_MS;
        assertEquals(at(ISTANBUL, 2026, 11, 27, 0, 10), backupFire);
        assertFalse(ReminderMath.isSameDay(t, backupFire, ISTANBUL));
        // Birincil pencerenin sonu (23:50 + 10 dk = 00:00) de ertesi gündür; pencere başı aynı gün.
        assertTrue(ReminderMath.isSameDay(t, t + ReminderScheduler.PRIMARY_WINDOW_MS - 1, ISTANBUL));
    }

    @Test
    public void backupAlarmSameEvening_passesDayCheck() {
        long t = at(ISTANBUL, 2026, 11, 26, 19, 0);
        assertTrue(ReminderMath.isSameDay(t, t + ReminderScheduler.BACKUP_DELAY_MS, ISTANBUL));
    }

    // ---- shouldNotify

    private static final long GOAL = 4 * HOUR;
    private static final String TODAY = "2026-11-26";

    @Test
    public void shouldNotify_allConditionsMet() {
        assertTrue(ReminderMath.shouldNotify(true, 0L, GOAL, false, false, null, TODAY));
        assertTrue(ReminderMath.shouldNotify(true, HOUR, GOAL, false, false, "2026-11-25", TODAY));
    }

    @Test
    public void shouldNotify_disabled() {
        assertFalse(ReminderMath.shouldNotify(false, 0L, GOAL, false, false, null, TODAY));
    }

    @Test
    public void shouldNotify_reachedFlag() {
        assertFalse(ReminderMath.shouldNotify(true, 0L, GOAL, true, false, null, TODAY));
    }

    @Test
    public void shouldNotify_playedAtLeastGoal() {
        assertFalse(ReminderMath.shouldNotify(true, GOAL, GOAL, false, false, null, TODAY));
        assertFalse(ReminderMath.shouldNotify(true, GOAL + 1, GOAL, false, false, null, TODAY));
    }

    @Test
    public void shouldNotify_isPlaying() {
        assertFalse(ReminderMath.shouldNotify(true, 0L, GOAL, false, true, null, TODAY));
    }

    @Test
    public void shouldNotify_alreadyRemindedToday() {
        assertFalse(ReminderMath.shouldNotify(true, 0L, GOAL, false, false, TODAY, TODAY));
    }
}
