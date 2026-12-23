package com.kalenwallin.nearbymute;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Status, live signal, threshold and decision log. */
public final class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int MIN = -95, MAX = -35;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView signal, thresholdLabel, log;
    private Button access;
    private boolean visible, measuring;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);

        Switch enabled = new Switch(this);
        enabled.setText("Mute T3 Code near my Mac");
        enabled.setTextSize(18);
        enabled.setChecked(Store.enabled(this));
        enabled.setOnCheckedChangeListener((v, on) -> Store.prefs(this).edit().putBoolean(Store.ENABLED, on).apply());
        box.addView(enabled);

        access = button(box, "Allow notification access",
                v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        signal = text(box, 24);
        signal.setText("Looking for the Mac…");
        thresholdLabel = text(box, 16);
        SeekBar bar = new SeekBar(this);
        bar.setMax(MAX - MIN);
        bar.setProgress(Store.threshold(this) - MIN);
        bar.setContentDescription("Near threshold");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int value, boolean user) {
                if (user) Store.prefs(MainActivity.this).edit().putInt(Store.THRESHOLD, value + MIN).apply();
                showThreshold();
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        box.addView(bar);
        showThreshold();
        button(box, "Send test alert in 5 seconds", v -> sendTest());
        log = text(box, 13);

        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                MuteService.TEST_CHANNEL, "Test alerts", NotificationManager.IMPORTANCE_HIGH));
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] {
                    Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private TextView text(LinearLayout box, int size) {
        TextView view = new TextView(this);
        view.setTextSize(size);
        view.setPadding(0, view.getLineHeight() / 2, 0, view.getLineHeight() / 2);
        box.addView(view);
        return view;
    }

    private Button button(LinearLayout box, String label, View.OnClickListener action) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setOnClickListener(action);
        box.addView(view);
        return view;
    }

    private void showThreshold() {
        thresholdLabel.setText("Near means " + Store.threshold(this) + " dBm or stronger. Slide left to widen the area.");
    }

    private void sendTest() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        main.postDelayed(() -> manager.notify((int) (System.currentTimeMillis() / 1000),
                new Notification.Builder(this, MuteService.TEST_CHANNEL)
                        .setSmallIcon(android.R.drawable.stat_notify_chat)
                        .setContentTitle("Test alert")
                        .setContentText("You're away from your Mac, so this got through.")
                        .setAutoCancel(true).build()), 5000);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        ComponentName service = new ComponentName(this, MuteService.class);
        access.setVisibility(getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(service) ? View.GONE : View.VISIBLE);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(this);
        log.setText(Store.prefs(this).getString(Store.LOG, ""));
        measure();
    }

    @Override protected void onPause() {
        visible = false;
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (Store.LOG.equals(key)) log.setText(prefs.getString(Store.LOG, ""));
    }

    private void measure() {
        if (!visible || measuring) return;
        measuring = true;
        Probe.run(this, (rssi, samples) -> {
            measuring = false;
            signal.setText(samples == 0 ? "Away: no beacon"
                    : (rssi >= Store.threshold(this) ? "Near: " : "Away: ") + rssi + " dBm");
            android.util.Log.d("NearbyMute", "live " + rssi + " n=" + samples);
            // Android blocks apps that start more than 5 scans in 30 seconds.
            main.postDelayed(this::measure, 7000);
        });
    }
}
