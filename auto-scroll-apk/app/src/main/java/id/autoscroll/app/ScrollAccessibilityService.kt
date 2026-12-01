package id.autoscroll.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

/**
 * Layanan Aksesibilitas yang menggeser layar di semua aplikasi.
 * Menerima perintah scroll dari FaceDetectionService lewat broadcast
 * internal (hanya di dalam aplikasi ini).
 */
class ScrollAccessibilityService : AccessibilityService() {

    private val scrollReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ScrollControl.ACTION_SCROLL) return
            val distance = intent.getIntExtra(ScrollControl.EXTRA_DISTANCE_PX, 500)
            dispatchScroll(distance)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ContextCompat.registerReceiver(
            this, scrollReceiver,
            IntentFilter(ScrollControl.ACTION_SCROLL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        Log.i(TAG, "ScrollAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Tidak dipakai: layanan ini hanya mengirim gesture.
    }

    override fun onInterrupt() {
        // Tidak dipakai.
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(scrollReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    /** Satu gerakan swipe ke atas (konten bergeser ke bawah). */
    private fun dispatchScroll(distancePx: Int) {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val x = width * 0.5f
        val startY = height * 0.72f
        val endY = (startY - distancePx).coerceAtLeast(height * 0.1f)
        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 280))
            .build()
        val ok = dispatchGesture(gesture, object : GestureDescription.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                Log.d(TAG, "scroll ok")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                Log.w(TAG, "scroll cancelled")
            }
        }, null)
        Log.d(TAG, "dispatchGesture -> $ok")
    }

    companion object {
        private const val TAG = "ScrollService"
    }
}
