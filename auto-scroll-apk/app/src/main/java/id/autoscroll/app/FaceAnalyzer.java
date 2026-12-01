package id.autoscroll.app;

import android.media.Image;
import android.util.Log;

import org.opencv.core.Mat;
import org.opencv.core.MatOfRect;
import org.opencv.core.Rect;
import org.opencv.core.Size;
import org.opencv.objdetect.CascadeClassifier;

import java.nio.ByteBuffer;

/**
 * Deteksi wajah + mata dari frame kamera (YUV_420_888).
 * Memakai plane Y sebagai gambar grayscale langsung — tanpa konversi warna.
 * Dibatasi ~5 fps agar hemat baterai. Selalu menutup Image yang diterima.
 */
public class FaceAnalyzer {
    private static final String TAG = "FaceAnalyzer";
    /** Interval minimum antar analisis (ms). */
    private static final long MIN_INTERVAL_MS = 200;

    public interface ResultListener {
        void onResult(boolean faceDetected, boolean eyesDetected);
    }

    private final CascadeClassifier faceCascade;
    private final CascadeClassifier eyeCascade;
    private final ResultListener listener;
    private long lastRunMs = 0;

    public FaceAnalyzer(CascadeClassifier faceCascade, CascadeClassifier eyeCascade,
                        ResultListener listener) {
        this.faceCascade = faceCascade;
        this.eyeCascade = eyeCascade;
        this.listener = listener;
    }

    public void analyze(Image image) {
        try {
            long now = System.currentTimeMillis();
            if (now - lastRunMs < MIN_INTERVAL_MS) {
                return;
            }
            lastRunMs = now;

            Mat gray = yuvToGrayMat(image);
            if (gray == null) {
                return;
            }
            MatOfRect faces = new MatOfRect();
            faceCascade.detectMultiScale(gray, faces, 1.1, 4, 0,
                    new Size(80, 80), new Size());
            Rect[] faceList = faces.toArray();

            boolean eyesFound = false;
            if (faceList.length > 0) {
                Rect face = faceList[0];
                Mat faceMat = new Mat(gray, face);
                MatOfRect eyes = new MatOfRect();
                eyeCascade.detectMultiScale(faceMat, eyes, 1.1, 3, 0,
                        new Size(20, 20), new Size());
                eyesFound = eyes.toArray().length > 0;
                eyes.release();
                faceMat.release();
            }

            listener.onResult(faceList.length > 0, eyesFound);
            faces.release();
            gray.release();
        } catch (Exception e) {
            Log.w(TAG, "analyze error", e);
        } finally {
            image.close();
        }
    }

    /** Ambil plane Y (luminance) dari frame YUV dan bungkus sebagai Mat grayscale. */
    private Mat yuvToGrayMat(Image image) {
        if (image.getFormat() != android.graphics.ImageFormat.YUV_420_888) {
            return null;
        }
        Image.Plane yPlane = image.getPlanes()[0];
        ByteBuffer buffer = yPlane.getBuffer();
        int width = image.getWidth();
        int height = image.getHeight();
        int rowStride = yPlane.getRowStride();

        byte[] yBytes;
        if (rowStride == width) {
            yBytes = new byte[buffer.remaining()];
            buffer.get(yBytes);
        } else {
            yBytes = new byte[width * height];
            byte[] row = new byte[rowStride];
            for (int y = 0; y < height; y++) {
                buffer.get(row, 0, rowStride);
                System.arraycopy(row, 0, yBytes, y * width, width);
            }
        }
        Mat mat = new Mat(height, width, org.opencv.core.CvType.CV_8UC1);
        mat.put(0, 0, yBytes);
        return mat;
    }
}
