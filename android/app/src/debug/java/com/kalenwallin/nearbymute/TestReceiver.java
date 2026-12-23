package com.kalenwallin.nearbymute;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** adb shell am broadcast -n com.kalenwallin.nearbymute/.TestReceiver [--ez enabled true|false] */
public final class TestReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent.hasExtra("enabled")) {
            Store.prefs(context).edit().putBoolean(Store.ENABLED, intent.getBooleanExtra("enabled", true)).apply();
            return;
        }
        context.getSystemService(NotificationManager.class).notify((int) (System.currentTimeMillis() / 1000),
                new Notification.Builder(context, MuteService.TEST_CHANNEL)
                        .setSmallIcon(android.R.drawable.stat_notify_chat)
                        .setContentTitle("Test alert").setAutoCancel(true).build());
    }
}
