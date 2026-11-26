package com.example.radio_timer;

import java.util.Locale;

/** Süre biçimlendirme. Birim kısaltmaları Türkçe ve sınıf içinde sabittir. */
public final class TimeFormatter {
    private static final String UNIT_HOUR = "sa";
    private static final String UNIT_MINUTE = "dk";
    private static final String UNIT_SECOND = "sn";

    private TimeFormatter() {}

    /** "2 sa 5 dk 9 sn" | "5 dk 9 sn" | "9 sn"; 0 ⇒ "0 sn". */
    public static String formatShort(long millis) {
        long totalSec = Math.max(0, millis) / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) {
            sb.append(h).append(' ').append(UNIT_HOUR).append(' ')
              .append(m).append(' ').append(UNIT_MINUTE).append(' ');
        } else if (m > 0) {
            sb.append(m).append(' ').append(UNIT_MINUTE).append(' ');
        }
        sb.append(s).append(' ').append(UNIT_SECOND);
        return sb.toString();
    }

    /** Saniyesiz: "4 sa" | "2 sa 30 dk" | "45 dk" | 1 dk altı ⇒ "0 dk". */
    public static String formatGoal(long millis) {
        long totalMin = Math.max(0, millis) / 60_000L;
        long h = totalMin / 60;
        long m = totalMin % 60;
        if (h == 0) return m + " " + UNIT_MINUTE;
        if (m == 0) return h + " " + UNIT_HOUR;
        return h + " " + UNIT_HOUR + " " + m + " " + UNIT_MINUTE;
    }

    /** Geri sayımlar için yukarı yuvarlar (14 dk 59 sn ⇒ 15 dk); negatif ⇒ 0. */
    public static long roundUpToMinute(long millis) {
        return ((Math.max(0L, millis) + 59_999L) / 60_000L) * 60_000L;
    }

    /** Oynatıcı konumu: "6:42" | "1:02:03"; negatif ⇒ "0:00". */
    public static String formatMinSec(long millis) {
        long totalSec = Math.max(0, millis) / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    /** Hız etiketi (Türkçe ondalık virgül): 1 ⇒ "1×", 0.75 ⇒ "0,75×", 1.25 ⇒ "1,25×", 0.9 ⇒ "0,9×". */
    public static String formatSpeed(float speed) {
        long hundredths = Math.round(speed * 100.0);
        long whole = hundredths / 100;
        long frac = hundredths % 100;
        if (frac == 0) return whole + "×";
        String f = frac % 10 == 0 ? String.valueOf(frac / 10) : String.format(Locale.US, "%02d", frac);
        return whole + "," + f + "×";
    }

    /** "02:05:09" (Locale.US). */
    public static String formatClock(long millis) {
        long totalSec = Math.max(0, millis) / 1000;
        return String.format(Locale.US, "%02d:%02d:%02d",
                totalSec / 3600, (totalSec % 3600) / 60, totalSec % 60);
    }
}
