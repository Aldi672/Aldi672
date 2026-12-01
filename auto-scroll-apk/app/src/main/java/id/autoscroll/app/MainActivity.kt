package id.autoscroll.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Layar pertama: memandu setup 3 izin (Aksesibilitas, overlay, kamera)
 * lalu pengaturan jeda dan jarak scroll, dan tombol mulai/berhenti.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsStore

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(this, getString(R.string.toast_camera_needed), Toast.LENGTH_LONG).show()
        }
        refreshStatus()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = SettingsStore(this)

        findViewById<Button>(R.id.btn_accessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, getString(R.string.toast_enable_accessibility), Toast.LENGTH_LONG).show()
        }
        findViewById<Button>(R.id.btn_overlay).setOnClickListener {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
        findViewById<Button>(R.id.btn_camera).setOnClickListener {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        findViewById<Button>(R.id.btn_start).setOnClickListener { startScrolling() }
        findViewById<Button>(R.id.btn_stop).setOnClickListener { stopScrolling() }

        val intervalSeek = findViewById<SeekBar>(R.id.seek_interval)
        val intervalLabel = findViewById<TextView>(R.id.label_interval)
        intervalSeek.max = 9 // 1..10 detik
        intervalSeek.progress = ((settings.intervalMs / 1000) - 1).toInt().coerceIn(0, 9)
        intervalLabel.text = getString(R.string.interval_label, settings.intervalMs / 1000)
        intervalSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val seconds = progress + 1
                settings.intervalMs = seconds * 1000L
                intervalLabel.text = getString(R.string.interval_label, seconds)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val distanceSeek = findViewById<SeekBar>(R.id.seek_distance)
        val distanceLabel = findViewById<TextView>(R.id.label_distance)
        distanceSeek.max = 8 // 200..1000 px, langkah 100
        distanceSeek.progress = ((settings.distancePx - 200) / 100).coerceIn(0, 8)
        distanceLabel.text = getString(R.string.distance_label, settings.distancePx)
        distanceSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val px = 200 + progress * 100
                settings.distancePx = px
                distanceLabel.text = getString(R.string.distance_label, px)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val accOk = isAccessibilityEnabled()
        val overlayOk = Settings.canDrawOverlays(this)
        val camOk = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        findViewById<TextView>(R.id.status_accessibility).text =
            if (accOk) getString(R.string.status_active) else getString(R.string.status_inactive)
        findViewById<TextView>(R.id.status_overlay).text =
            if (overlayOk) getString(R.string.status_allowed) else getString(R.string.status_not_allowed)
        findViewById<TextView>(R.id.status_camera).text =
            if (camOk) getString(R.string.status_allowed) else getString(R.string.status_not_allowed)
        findViewById<Button>(R.id.btn_start).isEnabled = accOk && overlayOk && camOk
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
        return enabled.any {
            val si = it.resolveInfo.serviceInfo
            si.packageName == packageName &&
                si.name == ScrollAccessibilityService::class.java.name
        }
    }

    private fun startScrolling() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val intent = Intent(this, FaceDetectionService::class.java)
        ContextCompat.startForegroundService(this, intent)
        Toast.makeText(this, getString(R.string.toast_started), Toast.LENGTH_LONG).show()
    }

    private fun stopScrolling() {
        val intent = Intent(this, FaceDetectionService::class.java).apply {
            action = ScrollControl.ACTION_STOP_SERVICE
        }
        startService(intent)
    }
}
