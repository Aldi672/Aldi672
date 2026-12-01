package id.autoscroll.app

import android.content.Context
import android.content.SharedPreferences

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("autoscroll", Context.MODE_PRIVATE)

    var intervalMs: Long
        get() = prefs.getLong(KEY_INTERVAL_MS, 3000L)
        set(v) = prefs.edit().putLong(KEY_INTERVAL_MS, v).apply()

    var distancePx: Int
        get() = prefs.getInt(KEY_DISTANCE_PX, 500)
        set(v) = prefs.edit().putInt(KEY_DISTANCE_PX, v).apply()

    companion object {
        private const val KEY_INTERVAL_MS = "interval_ms"
        private const val KEY_DISTANCE_PX = "distance_px"
    }
}
