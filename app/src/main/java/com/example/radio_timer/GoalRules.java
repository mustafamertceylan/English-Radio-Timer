package com.example.radio_timer;

/** Hangi gün hangi hedefin geçerli olduğunu belirleyen saf kurallar (docs/tur3-kararlar.md §3.1). */
public final class GoalRules {
    private GoalRules() {}

    /** Hafta sonu hedefi açıksa Cmt/Paz için weekendGoal, aksi halde weekdayGoal. */
    public static long goalFor(String dateKey, long weekdayGoal, long weekendGoal, boolean weekendEnabled) {
        if (weekendEnabled && dateKey != null && DateKeys.isWeekend(dateKey)) {
            return weekendGoal;
        }
        return weekdayGoal;
    }
}
