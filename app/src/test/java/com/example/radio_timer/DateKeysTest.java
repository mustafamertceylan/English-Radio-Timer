package com.example.radio_timer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DateKeysTest {

    @Test
    public void previousDay_sameMonth() {
        assertEquals("2026-03-14", DateKeys.previousDay("2026-03-15"));
    }

    @Test
    public void previousDay_monthBoundary() {
        assertEquals("2026-02-28", DateKeys.previousDay("2026-03-01"));
        assertEquals("2026-04-30", DateKeys.previousDay("2026-05-01"));
    }

    @Test
    public void previousDay_leapYear() {
        assertEquals("2024-02-29", DateKeys.previousDay("2024-03-01"));
    }

    @Test
    public void previousDay_yearBoundary() {
        assertEquals("2025-12-31", DateKeys.previousDay("2026-01-01"));
    }

    @Test
    public void of_padsWithZeros() {
        assertEquals("2026-03-05", DateKeys.of(2026, 3, 5));
        assertEquals("2026-03", DateKeys.monthKey(2026, 3));
    }

    @Test
    public void ofParse_roundTrip() {
        int[] parts = DateKeys.parse(DateKeys.of(2026, 11, 25));
        assertArrayEquals(new int[]{2026, 11, 25}, parts);
        assertEquals("2024-02-29", DateKeys.of(parts[0] - 2, 2, 29));
    }

    @Test(expected = IllegalArgumentException.class)
    public void parse_invalid() {
        DateKeys.parse("2026-03");
    }

    @Test
    public void today_and_currentMonth_format() {
        assertTrue(DateKeys.today().matches("\\d{4}-\\d{2}-\\d{2}"));
        assertTrue(DateKeys.currentMonth().matches("\\d{4}-\\d{2}"));
        assertTrue(DateKeys.today().startsWith(DateKeys.currentMonth()));
    }

    @Test
    public void addDays_yearBoundaryForward() {
        assertEquals("2027-01-01", DateKeys.addDays("2026-12-31", 1));
    }

    @Test
    public void addDays_leapYear() {
        assertEquals("2024-02-29", DateKeys.addDays("2024-02-28", 1));
        assertEquals("2025-03-01", DateKeys.addDays("2025-02-28", 1));
    }

    @Test
    public void addDays_yearBoundaryBackward() {
        assertEquals("2024-12-31", DateKeys.addDays("2025-01-01", -1));
    }

    @Test
    public void addDays_zeroAndLargeDelta() {
        assertEquals("2026-11-26", DateKeys.addDays("2026-11-26", 0));
        assertEquals("2026-11-13", DateKeys.addDays("2026-11-26", -13));
        assertEquals("2026-03-29", DateKeys.addDays("2026-03-28", 1)); // DST günü etkisiz
    }

    @Test
    public void dayOfWeekIso_knownDates() {
        assertEquals(4, DateKeys.dayOfWeekIso("2026-11-26")); // Perşembe
        assertEquals(1, DateKeys.dayOfWeekIso("2026-11-23")); // Pazartesi
        assertEquals(6, DateKeys.dayOfWeekIso("2026-11-28")); // Cumartesi
        assertEquals(7, DateKeys.dayOfWeekIso("2026-11-29")); // Pazar
    }

    @Test
    public void isWeekend() {
        assertFalse(DateKeys.isWeekend("2026-11-27")); // Cuma
        assertTrue(DateKeys.isWeekend("2026-11-28"));  // Cumartesi
        assertTrue(DateKeys.isWeekend("2026-11-29"));  // Pazar
        assertFalse(DateKeys.isWeekend("2026-11-30")); // Pazartesi
    }
}
