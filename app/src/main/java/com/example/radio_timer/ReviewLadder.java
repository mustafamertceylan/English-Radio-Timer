package com.example.radio_timer;

/**
 * Tur 6: saf tekrar merdiveni (1 – 3 – 7 – 16 – 35 gün). Basamak {@code step}, kartın şu anki aralığıdır.
 * Bilemedim başa döndürür (yarın); Zorlandım aynı aralığı tekrarlar; Bildim bir basamak çıkar. 35 günlük
 * basamakta Bildim denen kart "öğrenildi" sayılır.
 */
public final class ReviewLadder {
    public static final int[] DAYS = {1, 3, 7, 16, 35};

    public static final int AGAIN = 0;
    public static final int HARD = 1;
    public static final int GOOD = 2;

    /** Bir notlamanın sonucu: yeni basamak ve kaç gün sonra (öğrenildiyse -1). */
    public static final class Result {
        public final int step;
        public final int days;
        public final boolean learned;

        Result(int step, int days, boolean learned) {
            this.step = step;
            this.days = days;
            this.learned = learned;
        }
    }

    private ReviewLadder() {}

    static int clampStep(int step) {
        return Math.max(0, Math.min(DAYS.length - 1, step));
    }

    public static Result grade(int step, int grade) {
        int s = clampStep(step);
        switch (grade) {
            case AGAIN:
                return new Result(0, DAYS[0], false);
            case HARD:
                return new Result(s, DAYS[s], false);
            default:
                if (s >= DAYS.length - 1) return new Result(s, -1, true);
                return new Result(s + 1, DAYS[s + 1], false);
        }
    }

    /** Düğmenin altındaki gün sayısı; öğrenilecekse -1. */
    public static int daysFor(int step, int grade) {
        return grade(step, grade).days;
    }
}
