package com.example.radio_timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Açılış, uygulama güncellemesi ve saat/saat dilimi değişiminde hatırlatma alarmını yeniden kurar.
 * Servis başlatmaz.
 */
public class SystemEventsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            ReminderScheduler.sync(context);
        }
    }
}
