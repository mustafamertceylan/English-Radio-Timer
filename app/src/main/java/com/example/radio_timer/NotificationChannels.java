package com.example.radio_timer;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

/** Bildirim kanalları: servis ve receiver ortak kullanır. API 26 altında no-op. */
public final class NotificationChannels {
    public static final String PLAYBACK = "radio_playback";
    public static final String GOAL = "goal_events";
    public static final String REMINDER = "daily_reminder";

    private NotificationChannels() {}

    /** İdempotent: mevcut kanallar yeniden oluşturulunca yalnız ad/açıklama güncellenir. */
    public static void ensure(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        Context app = context.getApplicationContext();
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel playback = new NotificationChannel(PLAYBACK,
                app.getString(R.string.notif_channel_playback), NotificationManager.IMPORTANCE_LOW);
        playback.setShowBadge(false);
        NotificationChannel goal = new NotificationChannel(GOAL,
                app.getString(R.string.notif_channel_goal), NotificationManager.IMPORTANCE_DEFAULT);
        NotificationChannel reminder = new NotificationChannel(REMINDER,
                app.getString(R.string.channel_reminder_name), NotificationManager.IMPORTANCE_DEFAULT);
        reminder.setDescription(app.getString(R.string.channel_reminder_desc));

        nm.createNotificationChannel(playback);
        nm.createNotificationChannel(goal);
        nm.createNotificationChannel(reminder);
    }
}
