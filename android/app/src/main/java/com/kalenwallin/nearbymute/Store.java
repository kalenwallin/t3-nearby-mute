package com.kalenwallin.nearbymute;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Settings and the recent decision log. */
final class Store {
    static final String ENABLED = "enabled", THRESHOLD = "threshold", LOG = "log";
    static final int DEFAULT_THRESHOLD = -65;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("nearby", Context.MODE_PRIVATE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean(ENABLED, true); }
    static int threshold(Context c) { return prefs(c).getInt(THRESHOLD, DEFAULT_THRESHOLD); }

    static void log(Context c, String line) {
        Log.i("NearbyMute", line);
        String[] old = prefs(c).getString(LOG, "").split("\n");
        StringBuilder next = new StringBuilder(new SimpleDateFormat("MMM d HH:mm:ss", Locale.US).format(new Date()))
                .append("  ").append(line);
        for (int i = 0; i < Math.min(old.length, 29); i++) next.append('\n').append(old[i]);
        prefs(c).edit().putString(LOG, next.toString()).apply();
    }
}
