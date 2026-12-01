package id.autoscroll.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.opencv.android.OpenCVLoader
import org.opencv.objdetect.CascadeClassifier
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Foreground service: kamera depan + deteksi wajah OpenCV + tombol overlay.
 * Semua pemrosesan kamera terjadi di perangkat; tidak ada video yang
 * dikirim ke mana pun. Wajah terdeteksi -> kirim perintah scroll;
 * wajah tidak ada -> jeda.
 */
class FaceDetectionService : Service() {

    private lateinit var settings: SettingsStore
    private var cameraExecutor: ExecutorService? = null
    private var lifecycleOwner: ServiceLifecycleOwner? = null
    private var faceCascade: CascadeClassifier? = null
    private var eyeCascade: CascadeClassifier? = null
    private var lastScrollMs = 0L

    @Volatile
    private var scrollingEnabled = true

    @Volatile
    private var faceDetected = false

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var statusText: TextView? = null
    private var toggleButton: Button? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        initOpenCv()
        addOverlay()
        startCamera()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ScrollControl.ACTION_STOP_SERVICE) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            overlayView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        overlayView = null
        cameraExecutor?.shutdown()
        cameraExecutor = null
        lifecycleOwner?.markDestroyed()
        lifecycleOwner = null
        super.onDestroy()
    }

    // ---------- OpenCV ----------

    private fun initOpenCv() {
        if (!OpenCVLoader.initLocal()) {
            Log.e(TAG, "OpenCV init gagal")
            return
        }
        faceCascade = loadCascade(R.raw.haarcascade_frontalface_default, "face.xml")
        eyeCascade = loadCascade(R.raw.haarcascade_eye, "eye.xml")
        Log.i(TAG, "OpenCV siap: face=${faceCascade != null} eye=${eyeCascade != null}")
    }

    private fun loadCascade(resId: Int, name: String): CascadeClassifier? {
        return try {
            val dir = getDir("cascade", Context.MODE_PRIVATE)
            val file = File(dir, name)
            resources.openRawResource(resId).use { input ->
                FileOutputStream(file).use { output -> input.copyTo(output) }
            }
            CascadeClassifier(file.absolutePath).also {
                if (it.empty()) Log.e(TAG, "Cascade kosong: $name")
            }
        } catch (e: Exception) {
            Log.e(TAG, "loadCascade gagal: $name", e)
            null
        }
    }

    // ---------- Kamera ----------

    private fun startCamera() {
        val face = faceCascade
        val eye = eyeCascade
        if (face == null || eye == null) {
            Log.e(TAG, "Cascade belum siap, kamera tidak dijalankan")
            return
        }
        cameraExecutor = Executors.newSingleThreadExecutor()
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val owner = ServiceLifecycleOwner().also {
                    lifecycleOwner = it
                    it.markStarted()
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                val analyzer = FaceAnalyzer(face, eye) { faceFound, eyesFound ->
                    faceDetected = faceFound
                    mainHandler.post { updateOverlayStatus(faceFound, eyesFound) }
                    maybeScroll()
                }
                analysis.setAnalyzer(cameraExecutor!!, analyzer)
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                Log.i(TAG, "Kamera depan terikat")
            } catch (e: Exception) {
                Log.e(TAG, "Kamera gagal dijalankan", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /** Kirim perintah scroll kalau wajah terlihat, sesuai jeda yang diatur. */
    private fun maybeScroll() {
        if (!scrollingEnabled || !faceDetected) return
        val now = System.currentTimeMillis()
        if (now - lastScrollMs < settings.intervalMs) return
        lastScrollMs = now
        val intent = Intent(ScrollControl.ACTION_SCROLL).apply {
            putExtra(ScrollControl.EXTRA_DISTANCE_PX, settings.distancePx)
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    // ---------- Overlay ----------

    private fun addOverlay() {
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            val inflater = LayoutInflater.from(this)
            overlayView = inflater.inflate(R.layout.overlay_button, null)
            statusText = overlayView?.findViewById(R.id.overlay_status)
            toggleButton = overlayView?.findViewById(R.id.overlay_toggle)
            toggleButton?.setOnClickListener {
                scrollingEnabled = !scrollingEnabled
                updateOverlay()
            }
            overlayView?.findViewById<Button>(R.id.overlay_stop)?.setOnClickListener {
                stopSelf()
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 16
                y = 200
            }
            windowManager?.addView(overlayView, params)
            updateOverlay()
        } catch (e: Exception) {
            Log.e(TAG, "Overlay gagal ditampilkan", e)
        }
    }

    private fun updateOverlay() {
        val toggle = toggleButton ?: return
        toggle.text = if (scrollingEnabled) getString(R.string.overlay_pause) else getString(R.string.overlay_resume)
        updateOverlayStatus(faceDetected, false)
    }

    private fun updateOverlayStatus(faceFound: Boolean, eyesFound: Boolean) {
        val status = statusText ?: return
        status.text = when {
            !scrollingEnabled -> getString(R.string.overlay_paused)
            faceFound -> getString(R.string.overlay_face_found) + if (eyesFound) " • mata ✓" else ""
            else -> getString(R.string.overlay_face_missing)
        }
    }

    // ---------- Notifikasi ----------

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Auto Scroll",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, FaceDetectionService::class.java).apply {
            action = ScrollControl.ACTION_STOP_SERVICE
        }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setSmallIcon(R.drawable.ic_stat_scroll)
            .addAction(R.drawable.ic_stat_scroll, getString(R.string.notif_stop), stopPending)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "FaceService"
        private const val CHANNEL_ID = "autoscroll_channel"
        private const val NOTIFICATION_ID = 1
    }
}
