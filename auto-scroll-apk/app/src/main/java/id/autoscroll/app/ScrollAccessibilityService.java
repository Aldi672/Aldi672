package id.autoscroll.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Path;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Layanan aksesibilitas yang melakukan swipe ke atas di aplikasi mana pun
 * saat menerima broadcast ACTION_SCROLL dari FaceDetectionService.
 * Gestur memakai dispatchGesture() — tanpa root.
 */
public class ScrollAccessibilityService extends AccessibilityService {
    private static final String TAG = "ScrollService";
    /** Durasi satu swipe (ms). */
    private static final long GESTURE_DURATION_MS = 280;

    private final BroadcastReceiver scrollReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ScrollControl.ACTION_SCROLL.equals(intent.getAction())) {
                int distancePx = intent.getIntExtra(
                        ScrollControl.EXTRA_DISTANCE_PX,
                        SettingsStore.DEFAULT_DISTANCE_PX);
                performScroll(distancePx);
            }
        }
    };

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        IntentFilter filter = new IntentFilter(ScrollControl.ACTION_SCROLL);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(scrollReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(scrollReceiver, filter);
        }
        Log.i(TAG, "Layanan scroll terhubung");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Tidak perlu bereaksi ke event; scroll hanya dipicu broadcast.
    }

    @Override
    public void onInterrupt() {
        Log.i(TAG, "Layanan scroll diinterupsi");
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(scrollReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    /** Swipe ke atas: mulai di 72% tinggi layar, naik sejauh distancePx. */
    private void performScroll(int distancePx) {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            return;
        }
        DisplayMetrics metrics = new DisplayMetrics();
        wm.getDefaultDisplay().getMetrics(metrics);
        int width = metrics.widthPixels;
        int height = metrics.heightPixels;

        float startX = width * 0.5f;
        float startY = height * 0.72f;
        float endY = Math.max(height * 0.05f, startY - distancePx);

        Path path = new Path();
        path.moveTo(startX, startY);
        path.lineTo(startX, endY);

        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, GESTURE_DURATION_MS);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();

        dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                Log.d(TAG, "Scroll selesai");
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.d(TAG, "Scroll dibatalkan");
            }
        }, null);
    }
}
