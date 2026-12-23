package com.kalenwallin.nearbymute;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One short scan for the Mac's beacon. Any failure reports no signal, which counts as away. */
final class Probe extends ScanCallback {
    static final int NO_SIGNAL = -127;
    private static final ParcelUuid SERVICE = ParcelUuid.fromString("54334E4D-0000-1000-8000-00805F9B34FB");
    private static final long TIMEOUT_MS = 5000;
    private static final int ENOUGH_SAMPLES = 5;

    interface Listener { void onResult(int rssi, int samples); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Integer> samples = new ArrayList<>();
    private final Listener listener;
    private BluetoothLeScanner scanner;
    private boolean done;

    private Probe(Listener listener) { this.listener = listener; }

    @SuppressLint("MissingPermission")
    static void run(Context context, Listener listener) {
        Probe probe = new Probe(listener);
        probe.main.postDelayed(probe::finish, TIMEOUT_MS);
        try {
            probe.scanner = context.getSystemService(BluetoothManager.class).getAdapter().getBluetoothLeScanner();
            probe.scanner.startScan(
                    List.of(new ScanFilter.Builder().setServiceUuid(SERVICE).build()),
                    new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                    probe);
        } catch (RuntimeException e) { // Bluetooth off or permission missing.
            probe.main.post(probe::finish);
        }
    }

    @Override public void onScanResult(int type, ScanResult result) {
        if (done || result.getRssi() >= 0) return; // Positive values mean "unknown".
        samples.add(result.getRssi());
        if (samples.size() >= ENOUGH_SAMPLES) finish();
    }

    @Override public void onScanFailed(int error) { finish(); }

    @SuppressLint("MissingPermission")
    private void finish() {
        if (done) return;
        done = true;
        main.removeCallbacksAndMessages(null);
        try {
            if (scanner != null) scanner.stopScan(this);
        } catch (RuntimeException ignored) { }
        Collections.sort(samples);
        listener.onResult(samples.isEmpty() ? NO_SIGNAL : samples.get(samples.size() / 2), samples.size());
    }
}
