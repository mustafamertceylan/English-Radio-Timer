package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

public class AiQuotaTest {

    private static long utc(int y, int m, int d, int h, int min) {
        GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d, h, min);
        return c.getTimeInMillis();
    }

    @Test
    public void pacificDayLagsUtc() {
        // 9 Ara 2026 07:00 UTC = 8 Ara 23:00 PST
        assertEquals("2026-12-08", AiQuota.pacificDay(utc(2026, 12, 9, 7, 0)));
        assertEquals("2026-12-09", AiQuota.pacificDay(utc(2026, 12, 9, 8, 0)));
    }

    @Test
    public void nextResetIsPacificMidnight() {
        long now = utc(2026, 12, 9, 12, 0); // 04:00 PST
        long reset = AiQuota.nextResetMillis(now);
        assertEquals(utc(2026, 12, 10, 8, 0), reset); // 00:00 PST = 08:00 UTC
        assertTrue(reset > now);
    }

    @Test
    public void nextResetInSummerTime() {
        long now = utc(2026, 7, 1, 12, 0); // PDT (UTC-7)
        assertEquals(utc(2026, 7, 2, 7, 0), AiQuota.nextResetMillis(now));
    }

    @Test
    public void exactlyAtMidnightGoesToNextDay() {
        long midnight = utc(2026, 12, 10, 8, 0);
        GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(AiQuota.nextResetMillis(midnight));
        assertEquals(11, c.get(Calendar.DAY_OF_MONTH));
    }
}
