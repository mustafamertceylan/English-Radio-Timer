package com.example.radio_timer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GoalRulesTest {
    private static final long WEEKDAY = 4 * 3_600_000L;
    private static final long WEEKEND = 2 * 3_600_000L;

    @Test
    public void weekendDisabled_alwaysWeekdayGoal() {
        assertEquals(WEEKDAY, GoalRules.goalFor("2026-11-28", WEEKDAY, WEEKEND, false)); // Cmt
        assertEquals(WEEKDAY, GoalRules.goalFor("2026-11-26", WEEKDAY, WEEKEND, false)); // Per
    }

    @Test
    public void weekendEnabled_weekendDayUsesWeekendGoal() {
        assertEquals(WEEKEND, GoalRules.goalFor("2026-11-28", WEEKDAY, WEEKEND, true)); // Cmt
        assertEquals(WEEKEND, GoalRules.goalFor("2026-11-29", WEEKDAY, WEEKEND, true)); // Paz
    }

    @Test
    public void weekendEnabled_weekdayUsesWeekdayGoal() {
        assertEquals(WEEKDAY, GoalRules.goalFor("2026-11-27", WEEKDAY, WEEKEND, true)); // Cuma
        assertEquals(WEEKDAY, GoalRules.goalFor("2026-11-30", WEEKDAY, WEEKEND, true)); // Pzt
    }
}
