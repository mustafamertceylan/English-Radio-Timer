package com.example.radio_timer;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Tur 6: Gemini ücretsiz katmanının günlük kotası gece yarısı Pasifik saatinde sıfırlanır (TR'de 10:00/11:00).
 * Saf yardımcılar: Pasifik gün anahtarı ve bir sonraki sıfırlanma anı.
 */
public final class AiQuota {
    static final TimeZone PACIFIC = TimeZone.getTimeZone("America/Los_Angeles");
    /** Ücretsiz Flash katmanı için tahmini günlük istek (AI Studio'da proje başına değişebilir). */
    public static final int ESTIMATED_DAILY_REQUESTS = 20;

    private AiQuota() {}

    public static String pacificDay(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(PACIFIC);
        return f.format(new Date(millis));
    }

    /** {@code now}'dan sonraki ilk Pasifik gece yarısı (epoch ms). */
    public static long nextResetMillis(long now) {
        GregorianCalendar c = new GregorianCalendar(PACIFIC, Locale.US);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }
}
