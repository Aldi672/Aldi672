package id.autoscroll.app;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Layar pertama: panduan setup 3 langkah + pengaturan scroll + mulai/berhenti.
 * Tombol "Mulai" aktif hanya kalau ketiga izin sudah beres.
 */
public class MainActivity extends Activity {
    private static final int REQUEST_CAMERA = 100;
    private static final int REQUEST_NOTIFICATION = 101;

    private SettingsStore settings;
    private Button startButton;
    private TextView statusAccessibility;
    private TextView statusOverlay;
    private TextView statusCamera;
    private TextView labelInterval;
    private TextView labelDistance;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        settings = new SettingsStore(this);

        Button btnAccessibility = findViewById(R.id.btn_accessibility);
        Button btnOverlay = findViewById(R.id.btn_overlay);
        Button btnCamera = findViewById(R.id.btn_camera);
        startButton = findViewById(R.id.btn_start);
        Button stopButton = findViewById(R.id.btn_stop);
        statusAccessibility = findViewById(R.id.status_accessibility);
        statusOverlay = findViewById(R.id.status_overlay);
        statusCamera = findViewById(R.id.status_camera);
        labelInterval = findViewById(R.id.label_interval);
        labelDistance = findViewById(R.id.label_distance);
        SeekBar seekInterval = findViewById(R.id.seek_interval);
        SeekBar seekDistance = findViewById(R.id.seek_distance);

        btnAccessibility.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        btnOverlay.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });

        btnCamera.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(
                        new String[]{Manifest.permission.CAMERA,
                                Manifest.permission.POST_NOTIFICATIONS},
                        REQUEST_NOTIFICATION);
            } else {
                requestPermissions(
                        new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
            }
        });

        // Interval: 1–10 detik (progress 0–9).
        seekInterval.setMax(9);
        seekInterval.setProgress(settings.getIntervalMs() / 1000 - 1);
        seekInterval.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int seconds = progress + 1;
                settings.setIntervalMs(seconds * 1000);
                updateIntervalLabel(seconds);
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // Jarak: 200–1000 px (progress 0–800).
        seekDistance.setMax(800);
        seekDistance.setProgress(settings.getDistancePx() - 200);
        seekDistance.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int px = 200 + progress;
                settings.setDistancePx(px);
                updateDistanceLabel(px);
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        updateIntervalLabel(settings.getIntervalMs() / 1000);
        updateDistanceLabel(settings.getDistancePx());

        startButton.setOnClickListener(v -> {
            if (!isAccessibilityEnabled()) {
                Toast.makeText(this, R.string.toast_enable_accessibility,
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (!isCameraGranted()) {
                Toast.makeText(this, R.string.toast_camera_needed,
                        Toast.LENGTH_LONG).show();
                return;
            }
            Intent intent = new Intent(this, FaceDetectionService.class);
            startForegroundService(intent);
            Toast.makeText(this, R.string.toast_started, Toast.LENGTH_SHORT).show();
        });

        stopButton.setOnClickListener(v -> {
            Intent intent = new Intent(ScrollControl.ACTION_STOP_SERVICE);
            intent.setPackage(getPackageName());
            sendBroadcast(intent);
            stopService(new Intent(this, FaceDetectionService.class));
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatuses();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshStatuses();
    }

    private void refreshStatuses() {
        boolean a11y = isAccessibilityEnabled();
        boolean overlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(this);
        boolean camera = isCameraGranted();

        statusAccessibility.setText(a11y
                ? getString(R.string.status_active)
                : getString(R.string.status_inactive));
        statusOverlay.setText(overlay
                ? getString(R.string.status_allowed)
                : getString(R.string.status_not_allowed));
        statusCamera.setText(camera
                ? getString(R.string.status_allowed)
                : getString(R.string.status_not_allowed));

        startButton.setEnabled(a11y && overlay && camera);
    }

    private boolean isAccessibilityEnabled() {
        AccessibilityManager am =
                (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (am == null) {
            return false;
        }
        List<AccessibilityServiceInfo> enabled =
                am.getEnabledAccessibilityServiceList(
                        AccessibilityServiceInfo.FEEDBACK_GENERIC);
        ComponentName target = new ComponentName(this, ScrollAccessibilityService.class);
        for (AccessibilityServiceInfo info : enabled) {
            if (target.equals(new ComponentName(info.getResolveInfo().serviceInfo.packageName,
                    info.getResolveInfo().serviceInfo.name))) {
                return true;
            }
        }
        return false;
    }

    private boolean isCameraGranted() {
        return checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void updateIntervalLabel(int seconds) {
        labelInterval.setText(getString(R.string.interval_label, seconds));
    }

    private void updateDistanceLabel(int px) {
        labelDistance.setText(getString(R.string.distance_label, px));
    }
}
