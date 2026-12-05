package com.example.radio_timer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import androidx.annotation.WorkerThread;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.util.TimeZone;

/**
 * Günlük hatırlatma alarmının hedefi (exported=false). Bugünün hedefi tamamlanmadıysa ve çalma
 * oturumu yoksa bildirim gösterir; her durumda ertesi günün alarmını kurar. Servis başlatmaz.
 */
public class ReminderReceiver extends BroadcastReceiver {
    private static final String TAG = "ReminderReceiver";

    /** Hatırlatma bildiriminin ID'si; MainActivity (auto-play) ve RadioService (çalma başlayınca) iptal eder. */
    public static final int NOTIFICATION_ID = 3;
    private static final int REQUEST_CODE_OPEN = 10;
    private static final int REQUEST_CODE_LISTEN = 11;
    /** Bunun altındaki dinleme "hiç dinlemedin" metniyle gösterilir ("0 dk dinledin" görünmesin). */
    private static final long MIN_PARTIAL_MILLIS = 60_000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final long triggerAt = intent != null
                ? intent.getLongExtra(ReminderScheduler.EXTRA_TRIGGER_AT, 0L) : 0L;
        final PendingResult result = goAsync();
        AppExecutors.diskIO().execute(() -> {
            try {
                // V4: planlanan an bugün değilse (ör. gecikmiş alarm, gece yarısını geçen yedek) bildirim yok.
                if (triggerAt <= 0L || ReminderMath.isSameDay(triggerAt,
                        System.currentTimeMillis(), TimeZone.getDefault())) {
                    handle(app);
                }
            } catch (RuntimeException e) {
                Log.e(TAG, "Hatırlatma işlenemedi", e);
            } finally {
                try {
                    ReminderScheduler.sync(app);
                } catch (RuntimeException e) {
                    Log.e(TAG, "Alarm yeniden kurulamadı", e);
                }
                result.finish();
            }
        });
    }

    @WorkerThread
    private static void handle(Context app) {
        PreferenceHelper prefs = new PreferenceHelper(app);
        String today = DateKeys.today();
        ListeningLog log = AppDatabase.getInstance(app).listeningDao().getLogByDate(today);
        long played = log != null ? log.durationMillis : 0L;
        boolean reached = log != null && log.isGoalReached;
        long goal = prefs.getGoalFor(today);

        if (!ReminderMath.shouldNotify(prefs.isReminderEnabled(), played, goal, reached,
                RadioService.sessionActive, prefs.getLastReminderDate(), today)) {
            return;
        }
        if (!canNotify(app)) return;

        int streak = StatsHelper.loadStreak(app);
        if (post(app, played, goal, streak)) {
            prefs.setLastReminderDate(today);
        }
    }

    private static boolean canNotify(Context app) {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return false;
        NotificationChannels.ensure(app);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            NotificationChannel channel = nm.getNotificationChannel(NotificationChannels.REMINDER);
            return channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        }
        return true;
    }

    private static boolean post(Context app, long played, long goal, int streak) {
        String title;
        String text;
        if (played < MIN_PARTIAL_MILLIS) {
            title = app.getString(R.string.reminder_title_none);
            text = app.getString(R.string.reminder_text_none, TimeFormatter.formatGoal(goal));
        } else {
            title = app.getString(R.string.reminder_title_partial,
                    TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(goal - played)));
            text = app.getString(R.string.reminder_text_partial, TimeFormatter.formatGoal(played));
        }

        NotificationCompat.Builder b = new NotificationCompat.Builder(app, NotificationChannels.REMINDER)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(activityIntent(app, REQUEST_CODE_OPEN, false))
                .addAction(android.R.drawable.ic_media_play,
                        app.getString(R.string.reminder_action_listen),
                        activityIntent(app, REQUEST_CODE_LISTEN, true))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        if (streak >= 2) {
            b.setSubText(app.getString(R.string.reminder_streak_risk, streak));
        }
        Notification n = b.build();

        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;
        try {
            nm.notify(NOTIFICATION_ID, n);
            return true;
        } catch (SecurityException e) {
            Log.w(TAG, "Hatırlatma bildirimi gösterilemedi", e);
            return false;
        }
    }

    private static PendingIntent activityIntent(Context app, int requestCode, boolean autoPlay) {
        Intent open = new Intent(app, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (autoPlay) {
            open.putExtra(ReminderScheduler.EXTRA_AUTO_PLAY, true);
            // Faz B1 S10: "Dinlemeye başla" oynatıcı sayfasını açık getirir; bildirim gövdesi açmaz.
            open.putExtra(MainActivity.EXTRA_OPEN_PLAYER, true);
        }
        return PendingIntent.getActivity(app, requestCode, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
