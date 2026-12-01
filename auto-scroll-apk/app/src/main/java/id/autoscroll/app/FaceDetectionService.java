package id.autoscroll.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.graphics.ImageFormat;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import org.opencv.android.OpenCVLoader;
import org.opencv.objdetect.CascadeClassifier;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

/**
 * Foreground service: kamera depan (Camera2) + deteksi wajah OpenCV.
 * Wajah terdeteksi = kirim broadcast ACTION_SCROLL setiap interval.
 * Tidak ada wajah = jeda. Semua pemrosesan di perangkat; tidak ada
 * video yang dikirim ke mana pun.
 */
public class FaceDetectionService extends Service {
    private static final String TAG = "FaceService";
    private static final String CHANNEL_ID = "auto_scroll_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final int CAMERA_WIDTH = 640;
    private static final int CAMERA_HEIGHT = 480;

    private SettingsStore settings;
    private FaceAnalyzer analyzer;
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private ImageReader imageReader;

    private WindowManager windowManager;
    private View overlayView;
    private TextView statusText;
    private boolean paused = false;
    private long lastScrollMs = 0;

    private final BroadcastReceiver stopReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ScrollControl.ACTION_STOP_SERVICE.equals(intent.getAction())) {
                stopSelf();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        settings = new SettingsStore(this);

        IntentFilter filter = new IntentFilter(ScrollControl.ACTION_STOP_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stopReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(stopReceiver, filter);
        }

        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification("Memulai kamera…"));

        if (!OpenCVLoader.initLocal()) {
            Log.e(TAG, "OpenCV gagal dimuat");
            stopSelf();
            return;
        }
        CascadeClassifier faceCascade = loadCascade(
                R.raw.haarcascade_frontalface_default, "haarcascade_frontalface_default.xml");
        CascadeClassifier eyeCascade = loadCascade(
                R.raw.haarcascade_eye, "haarcascade_eye.xml");
        if (faceCascade == null || faceCascade.empty()
                || eyeCascade == null || eyeCascade.empty()) {
            Log.e(TAG, "Cascade gagal dimuat");
            stopSelf();
            return;
        }
        analyzer = new FaceAnalyzer(faceCascade, eyeCascade, this::onFaceResult);

        cameraThread = new HandlerThread("CameraBackground");
        cameraThread.start();
        cameraHandler = new Handler(cameraThread.getLooper());

        showOverlay();
        startCamera();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(stopReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        closeCamera();
        if (cameraThread != null) {
            cameraThread.quitSafely();
            cameraThread = null;
        }
        hideOverlay();
        stopForeground(true);
    }

    // ---------- Hasil deteksi ----------

    private void onFaceResult(boolean faceDetected, boolean eyesDetected) {
        if (paused) {
            return;
        }
        long now = System.currentTimeMillis();
        if (faceDetected) {
            updateStatus(getString(R.string.overlay_face_found));
            if (now - lastScrollMs >= settings.getIntervalMs()) {
                lastScrollMs = now;
                Intent intent = new Intent(ScrollControl.ACTION_SCROLL);
                intent.putExtra(ScrollControl.EXTRA_DISTANCE_PX, settings.getDistancePx());
                intent.setPackage(getPackageName());
                sendBroadcast(intent);
            }
        } else {
            updateStatus(getString(R.string.overlay_face_missing));
        }
    }

    private void updateStatus(final String text) {
        new Handler(getMainLooper()).post(() -> {
            if (statusText != null) {
                statusText.setText(text);
            }
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_ID, buildNotification(text));
            }
        });
    }

    // ---------- Kamera (Camera2) ----------

    private void startCamera() {
        CameraManager manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        if (manager == null) {
            Log.e(TAG, "CameraManager tidak tersedia");
            stopSelf();
            return;
        }
        try {
            String frontId = null;
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    frontId = id;
                    break;
                }
            }
            if (frontId == null) {
                Log.e(TAG, "Kamera depan tidak ditemukan");
                stopSelf();
                return;
            }
            manager.openCamera(frontId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    cameraDevice = camera;
                    createCaptureSession();
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    camera.close();
                    cameraDevice = null;
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    Log.e(TAG, "Error kamera: " + error);
                    camera.close();
                    cameraDevice = null;
                }
            }, cameraHandler);
        } catch (CameraAccessException | SecurityException e) {
            Log.e(TAG, "Gagal membuka kamera", e);
            stopSelf();
        }
    }

    private void createCaptureSession() {
        imageReader = ImageReader.newInstance(
                CAMERA_WIDTH, CAMERA_HEIGHT, ImageFormat.YUV_420_888, 2);
        imageReader.setOnImageAvailableListener(reader -> {
            android.media.Image image = reader.acquireLatestImage();
            if (image != null && analyzer != null) {
                analyzer.analyze(image);
            } else if (image != null) {
                image.close();
            }
        }, cameraHandler);

        try {
            cameraDevice.createCaptureSession(
                    Collections.singletonList(imageReader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession session) {
                            captureSession = session;
                            try {
                                CaptureRequest.Builder builder = cameraDevice.createCaptureRequest(
                                        CameraDevice.TEMPLATE_PREVIEW);
                                builder.addTarget(imageReader.getSurface());
                                builder.set(CaptureRequest.CONTROL_MODE,
                                        CaptureRequest.CONTROL_MODE_AUTO);
                                captureSession.setRepeatingRequest(
                                        builder.build(), null, cameraHandler);
                            } catch (CameraAccessException e) {
                                Log.e(TAG, "Gagal memulai preview", e);
                            }
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession session) {
                            Log.e(TAG, "Konfigurasi sesi kamera gagal");
                        }
                    }, cameraHandler);
        } catch (CameraAccessException e) {
            Log.e(TAG, "Gagal membuat sesi kamera", e);
        }
    }

    private void closeCamera() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
        if (imageReader != null) {
            imageReader.close();
            imageReader = null;
        }
    }

    // ---------- Cascade ----------

    private CascadeClassifier loadCascade(int rawResId, String fileName) {
        try {
            File cascadeDir = new File(getDir("cascade", Context.MODE_PRIVATE), fileName);
            if (!cascadeDir.exists()) {
                try (InputStream is = getResources().openRawResource(rawResId);
                     FileOutputStream os = new FileOutputStream(cascadeDir)) {
                    byte[] buffer = new byte[4096];
                    int bytesRead;
                    while ((bytesRead = is.read(buffer)) != -1) {
                        os.write(buffer, 0, bytesRead);
                    }
                }
            }
            CascadeClassifier classifier = new CascadeClassifier(cascadeDir.getAbsolutePath());
            if (classifier.empty()) {
                Log.e(TAG, "Cascade kosong: " + fileName);
                return null;
            }
            return classifier;
        } catch (Resources.NotFoundException | IOException e) {
            Log.e(TAG, "Gagal memuat cascade " + fileName, e);
            return null;
        }
    }

    // ---------- Overlay ----------

    private void showOverlay() {
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) {
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        overlayView = inflater.inflate(R.layout.overlay_button, null);
        statusText = overlayView.findViewById(R.id.overlay_status);
        Button pauseButton = overlayView.findViewById(R.id.overlay_toggle);
        Button stopButton = overlayView.findViewById(R.id.overlay_stop);

        pauseButton.setOnClickListener(v -> {
            paused = !paused;
            pauseButton.setText(paused
                    ? getString(R.string.overlay_resume)
                    : getString(R.string.overlay_pause));
            if (paused) {
                updateStatus(getString(R.string.overlay_paused));
            }
        });
        stopButton.setOnClickListener(v -> stopSelf());

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 200;
        windowManager.addView(overlayView, params);
    }

    private void hideOverlay() {
        if (windowManager != null && overlayView != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (IllegalArgumentException ignored) {
            }
            overlayView = null;
        }
    }

    // ---------- Notifikasi ----------

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Auto Scroll",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Status Auto Scroll");
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String text) {
        Intent stopIntent = new Intent(ScrollControl.ACTION_STOP_SERVICE);
        stopIntent.setPackage(getPackageName());
        PendingIntent stopPending = PendingIntent.getBroadcast(
                this, 0, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        return builder
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .addAction(new Notification.Action.Builder(
                        null, getString(R.string.notif_stop), stopPending).build())
                .build();
    }
}
