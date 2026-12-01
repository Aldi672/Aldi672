package id.autoscroll.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Pengaturan pengguna: interval dan jarak scroll. */
public class SettingsStore {
    private static final String PREFS = "auto_scroll_prefs";
    private static final String KEY_INTERVAL_MS = "interval_ms";
    private static final String KEY_DISTANCE_PX = "distance_px";

    /** Interval default: 3 detik. */
    public static final int DEFAULT_INTERVAL_MS = 3000;
    /** Jarak default: 500 piksel. */
    public static final int DEFAULT_DISTANCE_PX = 500;

    private final SharedPreferences prefs;

    public SettingsStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int getIntervalMs() {
        return prefs.getInt(KEY_INTERVAL_MS, DEFAULT_INTERVAL_MS);
    }

    public void setIntervalMs(int value) {
        prefs.edit().putInt(KEY_INTERVAL_MS, value).apply();
    }

    public int getDistancePx() {
        return prefs.getInt(KEY_DISTANCE_PX, DEFAULT_DISTANCE_PX);
    }

    public void setDistancePx(int value) {
        prefs.edit().putInt(KEY_DISTANCE_PX, value).apply();
    }
}
