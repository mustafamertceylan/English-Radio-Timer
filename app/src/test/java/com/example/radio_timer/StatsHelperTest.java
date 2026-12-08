package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class StatsHelperTest {

    @Test
    public void progressPercent_goalZeroOrNegative() {
        assertEquals(0, StatsHelper.progressPercent(1000, 0));
        assertEquals(0, StatsHelper.progressPercent(1000, -1));
    }

    @Test
    public void progressPercent_bounds() {
        assertEquals(0, StatsHelper.progressPercent(0, 1000));
        assertEquals(50, StatsHelper.progressPercent(500, 1000));
        assertEquals(100, StatsHelper.progressPercent(1000, 1000));
        assertEquals(100, StatsHelper.progressPercent(5000, 1000));
    }

    @Test
    public void progressPercent_largeValuesNoOverflow() {
        assertEquals(100, StatsHelper.progressPercent(86_400_000L * 10, 86_400_000L));
    }

    @Test
    public void computeStreak_empty() {
        assertEquals(0, StatsHelper.computeStreak(Collections.<String>emptyList(), "2026-03-10"));
        assertEquals(0, StatsHelper.computeStreak(null, "2026-03-10"));
    }

    @Test
    public void computeStreak_includesToday() {
        assertEquals(3, StatsHelper.computeStreak(
                Arrays.asList("2026-03-10", "2026-03-09", "2026-03-08"), "2026-03-10"));
    }

    @Test
    public void computeStreak_onlyFromYesterday() {
        assertEquals(2, StatsHelper.computeStreak(
                Arrays.asList("2026-03-09", "2026-03-08"), "2026-03-10"));
    }

    @Test
    public void computeStreak_gapStopsCount() {
        assertEquals(2, StatsHelper.computeStreak(
                Arrays.asList("2026-03-10", "2026-03-09", "2026-03-07", "2026-03-06"), "2026-03-10"));
    }

    @Test
    public void computeStreak_lastReachedTwoDaysAgo() {
        assertEquals(0, StatsHelper.computeStreak(
                Collections.singletonList("2026-03-08"), "2026-03-10"));
    }

    @Test
    public void computeStreak_acrossMonthBoundary() {
        assertEquals(3, StatsHelper.computeStreak(
                Arrays.asList("2026-03-01", "2026-02-28", "2026-02-27"), "2026-03-01"));
    }

    // ---- weekSummary

    private static final long MIN = 60_000L;

    private static ListeningLog log(String date, long millis, boolean reached) {
        return new ListeningLog(date, millis, reached);
    }

    @Test
    public void weekSummary_empty() {
        StatsHelper.WeekSummary w = StatsHelper.weekSummary(Collections.<ListeningLog>emptyList(), "2026-11-26");
        assertTrue(w.isEmpty());
        assertEquals(0L, w.total);
        assertEquals(0L, w.avgPerDay);
        assertEquals(0, w.reachedCount);
        assertEquals(0L, w.prevTotal);
        assertNull(w.changePct);
        assertEquals(7, w.dayKeys.length);
        assertEquals("2026-11-20", w.dayKeys[0]);
        assertEquals("2026-11-26", w.dayKeys[6]);

        StatsHelper.WeekSummary n = StatsHelper.weekSummary(null, "2026-11-26");
        assertTrue(n.isEmpty());
    }

    @Test
    public void weekSummary_prevZero_changePctNull() {
        List<ListeningLog> logs = Arrays.asList(log("2026-11-26", 70 * MIN, true));
        StatsHelper.WeekSummary w = StatsHelper.weekSummary(logs, "2026-11-26");
        assertFalse(w.isEmpty());
        assertEquals(70 * MIN, w.total);
        assertEquals(10 * MIN, w.avgPerDay);
        assertEquals(0L, w.prevTotal);
        assertNull(w.changePct);
    }

    @Test
    public void weekSummary_missingDays_zeroAndUnreached() {
        List<ListeningLog> logs = Arrays.asList(
                log("2026-11-22", 30 * MIN, false),
                log("2026-11-20", 60 * MIN, true));
        StatsHelper.WeekSummary w = StatsHelper.weekSummary(logs, "2026-11-26");
        assertEquals(60 * MIN, w.dayMillis[0]);
        assertTrue(w.dayReached[0]);
        assertEquals(0L, w.dayMillis[1]);
        assertFalse(w.dayReached[1]);
        assertEquals(30 * MIN, w.dayMillis[2]);
        assertFalse(w.dayReached[2]);
        assertEquals(0L, w.dayMillis[6]);
        assertEquals(1, w.reachedCount);
        assertEquals(90 * MIN, w.total);
    }

    @Test
    public void weekSummary_yearBoundary_andWindowSplit() {
        // Bugün 2027-01-03: pencere 2026-12-28..2027-01-03, önceki 2026-12-21..2026-12-27.
        List<ListeningLog> logs = Arrays.asList(
                log("2027-01-03", 10 * MIN, false),
                log("2026-12-31", 20 * MIN, true),
                log("2026-12-28", 30 * MIN, true),
                log("2026-12-27", 40 * MIN, true),  // önceki pencere
                log("2026-12-21", 60 * MIN, false), // önceki pencere
                log("2026-12-20", 999 * MIN, true)); // aralık dışı: yok sayılır
        StatsHelper.WeekSummary w = StatsHelper.weekSummary(logs, "2027-01-03");
        assertEquals("2026-12-28", w.dayKeys[0]);
        assertEquals("2026-12-31", w.dayKeys[3]);
        assertEquals("2027-01-01", w.dayKeys[4]);
        assertEquals(60 * MIN, w.total);
        assertEquals(2, w.reachedCount);
        assertEquals(100 * MIN, w.prevTotal);
        assertEquals(Integer.valueOf(-40), w.changePct);
    }

    @Test
    public void weekSummary_positiveChange_rounded() {
        // total 118, prev 100 ⇒ +18; total 1, prev 3 ⇒ -66.67 ⇒ -67
        StatsHelper.WeekSummary up = StatsHelper.weekSummary(Arrays.asList(
                log("2026-11-26", 118 * MIN, false),
                log("2026-11-19", 100 * MIN, false)), "2026-11-26");
        assertEquals(Integer.valueOf(18), up.changePct);

        StatsHelper.WeekSummary down = StatsHelper.weekSummary(Arrays.asList(
                log("2026-11-25", 1 * MIN, false),
                log("2026-11-13", 3 * MIN, false)), "2026-11-26");
        assertEquals(Integer.valueOf(-67), down.changePct);
    }

    @Test
    public void weekSummary_onlyPreviousWeek_isEmptyWithMinus100() {
        StatsHelper.WeekSummary w = StatsHelper.weekSummary(Arrays.asList(
                log("2026-11-18", 50 * MIN, true)), "2026-11-26");
        assertTrue(w.isEmpty());
        assertEquals(Integer.valueOf(-100), w.changePct);
    }
}
