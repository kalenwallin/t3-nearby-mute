package com.kalenwallin.nearbymute;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Holds the alert channels silent. Each new alert triggers one beacon scan: near the Mac it is
 * dismissed, otherwise the channel is made loud and the alert is snoozed briefly so that Android
 * posts it again, with sound, as the original app's own notification.
 */
public final class MuteService extends NotificationListenerService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final String TEST_CHANNEL = "test-alerts";
    private static final Map<String, String> TARGETS = Map.of(
            "com.t3tools.t3code", "agent-alerts",
            "com.kalenwallin.nearbymute", TEST_CHANNEL);
    private static final long SNOOZE_MS = 300, LOUD_MS = 6000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> pending = new LinkedHashSet<>();
    private final Map<String, Long> released = new HashMap<>();
    private final Runnable quietAgain = this::applyChannels;
    private PowerManager.WakeLock wakeLock;
    private boolean probing;

    @Override public void onCreate() {
        super.onCreate();
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NearbyMute:probe");
        wakeLock.setReferenceCounted(false);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(this);
    }

    @Override public void onDestroy() {
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        main.removeCallbacksAndMessages(null);
        if (wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    @Override public void onListenerConnected() { applyChannels(); }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (Store.ENABLED.equals(key)) applyChannels();
    }

    private void applyChannels() {
        for (String pkg : TARGETS.keySet()) setQuiet(pkg, Store.enabled(this));
    }

    /** Needs a companion-device association; without one alerts stay loud and are dismissed late. */
    private void setQuiet(String pkg, boolean quiet) {
        UserHandle user = Process.myUserHandle();
        String saved = "importance:" + pkg;
        try {
            for (NotificationChannel channel : getNotificationChannels(pkg, user)) {
                if (!channel.getId().equals(TARGETS.get(pkg))) continue;
                SharedPreferences prefs = Store.prefs(this);
                int now = channel.getImportance();
                if (now == NotificationManager.IMPORTANCE_NONE) return; // Blocked by hand; respect it.
                if (quiet && now > NotificationManager.IMPORTANCE_LOW) prefs.edit().putInt(saved, now).apply();
                int want = quiet ? NotificationManager.IMPORTANCE_LOW
                        : prefs.getInt(saved, Math.max(now, NotificationManager.IMPORTANCE_DEFAULT));
                if (now == want) return;
                channel.setImportance(want);
                updateNotificationChannel(pkg, user, channel);
            }
        } catch (RuntimeException e) {
            Store.log(this, "Can't change " + pkg + " channel: " + e.getMessage());
        }
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        // Android adds its own summary when alerts pile up. Dismissing it would dismiss every
        // alert under it, including ones already delivered while away.
        if ((sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        String channel = TARGETS.get(sbn.getPackageName());
        if (channel == null || !Store.enabled(this) || sbn.isOngoing()
                || !channel.equals(sbn.getNotification().getChannelId())
                || !sbn.getUser().equals(Process.myUserHandle())) return;
        Long until = released.get(sbn.getKey());
        if (until != null && SystemClock.elapsedRealtime() < until) return; // Our own re-delivery.
        released.remove(sbn.getKey());
        pending.add(sbn.getKey());
        if (probing) return;
        probing = true;
        wakeLock.acquire(20_000);
        long started = SystemClock.elapsedRealtime();
        Probe.run(this, (rssi, samples) -> decide(rssi, samples, SystemClock.elapsedRealtime() - started));
    }

    private void decide(int rssi, int samples, long tookMs) {
        probing = false;
        boolean near = rssi >= Store.threshold(this);
        String signal = samples == 0 ? "no beacon" : rssi + " dBm";
        Store.log(this, (near ? "Near" : "Away") + " (" + signal + ", " + tookMs + " ms): "
                + (near ? "dismissed " : "alerted ") + pending.size());
        if (near) {
            for (String key : pending) cancelNotification(key);
        } else {
            main.removeCallbacks(quietAgain);
            for (String pkg : TARGETS.keySet()) setQuiet(pkg, false);
            long until = SystemClock.elapsedRealtime() + LOUD_MS;
            released.values().removeIf(t -> t < SystemClock.elapsedRealtime());
            for (String key : pending) {
                released.put(key, until);
                snoozeNotification(key, SNOOZE_MS);
            }
            main.postDelayed(quietAgain, LOUD_MS);
        }
        pending.clear();
    }
}
