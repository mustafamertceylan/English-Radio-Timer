package com.example.radio_timer;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** Günlük hatırlatma için saf hesaplar (docs/tur3-kararlar.md §3.2). */
public final class ReminderMath {
    private ReminderMath() {}

    /**
     * {@code nowMillis}'ten SONRAKİ ilk "minuteOfDay" anı (tz'de duvar saati). Saat bugün geçmişse
     * (veya tam şimdiyse) ertesi gün. Her gün için alanlar yeniden kurulduğundan DST geçişinde de
     * duvar saati korunur; ileri sarmada olmayan saat (ör. 02:30) lenient takvimle bir saat ileri kayar.
     */
    public static long nextTriggerMillis(long nowMillis, int minuteOfDay, TimeZone tz) {
        int minute = Math.max(0, Math.min(1439, minuteOfDay));
        GregorianCalendar now = new GregorianCalendar(tz, Locale.US);
        now.setTimeInMillis(nowMillis);
        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH);
        int day = now.get(Calendar.DAY_OF_MONTH);
        long candidate = atWallClock(tz, year, month, day, minute);
        if (candidate <= nowMillis) {
            // Ertesi günün tarihini UTC aritmetiğiyle bul (DST'den etkilenmez), sonra duvar saatini kur.
            GregorianCalendar d = new GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US);
            d.clear();
            d.set(year, month, day);
            d.add(Calendar.DAY_OF_MONTH, 1);
            candidate = atWallClock(tz, d.get(Calendar.YEAR), d.get(Calendar.MONTH),
                    d.get(Calendar.DAY_OF_MONTH), minute);
        }
        return candidate;
    }

    private static long atWallClock(TimeZone tz, int year, int month0, int day, int minuteOfDay) {
        GregorianCalendar c = new GregorianCalendar(tz, Locale.US);
        c.clear();
        c.set(year, month0, day, minuteOfDay / 60, minuteOfDay % 60, 0);
        return c.getTimeInMillis();
    }

    /** V4: iki an tz'de aynı takvim gününde mi (gecikmiş/dünden kalma alarmı elemek için). */
    public static boolean isSameDay(long triggerAtMillis, long nowMillis, TimeZone tz) {
        GregorianCalendar a = new GregorianCalendar(tz, Locale.US);
        a.setTimeInMillis(triggerAtMillis);
        GregorianCalendar b = new GregorianCalendar(tz, Locale.US);
        b.setTimeInMillis(nowMillis);
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** enabled && !reachedFlag && played < goal && !isPlaying && bugün henüz hatırlatılmadı. */
    public static boolean shouldNotify(boolean enabled, long playedMillis, long goalMillis,
                                       boolean reachedFlag, boolean isPlaying,
                                       String lastReminderDate, String todayKey) {
        return enabled
                && !reachedFlag
                && playedMillis < goalMillis
                && !isPlaying
                && todayKey != null
                && !todayKey.equals(lastReminderDate);
    }
}
