package com.example.radio_timer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.TimeZone;

/**
 * Günlük hatırlatma alarmlarını kurar/iptal eder (R2). Tek seferlik iki alarm:
 * birincil {@code setWindow(t, 10 dk)} ve Doze için yedek {@code setAndAllowWhileIdle(t + 20 dk)}.
 * İkisi de asıl hatırlatma anı t'yi {@link #EXTRA_TRIGGER_AT} ile taşır; aynı gün ikinci bildirimi
 * {@code lastReminderDate}, gece yarısını geçen yedeği V4 gün kontrolü engeller.
 * ReminderReceiver her tetiklemede ertesi günü kurar.
 */
public final class ReminderScheduler {
    /** boolean: MainActivity bu extra ile açılırsa son istasyonu çalmaya başlar. */
    public static final String EXTRA_AUTO_PLAY = "com.example.radio_timer.extra.AUTO_PLAY";
    /** long: asıl hatırlatma anı (epoch ms); V4 gün kontrolü için. */
    public static final String EXTRA_TRIGGER_AT = "com.example.radio_timer.extra.TRIGGER_AT";

    static final long PRIMARY_WINDOW_MS = 10 * 60_000L;
    static final long BACKUP_DELAY_MS = 20 * 60_000L;

    private static final int REQUEST_CODE_PRIMARY = 100;
    private static final int REQUEST_CODE_BACKUP = 101;

    private ReminderScheduler() {}

    /** Ayar açıksa bir sonraki hatırlatma için iki alarm kurar, kapalıysa ikisini de iptal eder. İdempotent. */
    public static void sync(Context context) {
        Context app = context.getApplicationContext();
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PreferenceHelper prefs = new PreferenceHelper(app);
        if (!prefs.isReminderEnabled()) {
            am.cancel(alarmIntent(app, REQUEST_CODE_PRIMARY, 0L));
            am.cancel(alarmIntent(app, REQUEST_CODE_BACKUP, 0L));
            return;
        }
        long t = ReminderMath.nextTriggerMillis(System.currentTimeMillis(),
                prefs.getReminderMinuteOfDay(), TimeZone.getDefault());
        // Kesin olmayan alarmlar: SCHEDULE_EXACT_ALARM izni gerekmez.
        am.setWindow(AlarmManager.RTC_WAKEUP, t, PRIMARY_WINDOW_MS,
                alarmIntent(app, REQUEST_CODE_PRIMARY, t));
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t + BACKUP_DELAY_MS,
                alarmIntent(app, REQUEST_CODE_BACKUP, t));
    }

    private static PendingIntent alarmIntent(Context app, int requestCode, long triggerAt) {
        Intent intent = new Intent(app, ReminderReceiver.class)
                .putExtra(EXTRA_TRIGGER_AT, triggerAt);
        return PendingIntent.getBroadcast(app, requestCode, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
