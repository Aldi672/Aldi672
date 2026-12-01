package id.autoscroll.app

import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfRect
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.objdetect.CascadeClassifier

/**
 * Menganalisis frame kamera depan (hanya kanal Y / grayscale) dengan
 * Haar cascade OpenCV. Wajah terdeteksi -> scroll jalan; tidak ada wajah
 * -> jeda. Deteksi mata dipakai sebagai sinyal tambahan (dicatat saja).
 */
class FaceAnalyzer(
    private val faceCascade: CascadeClassifier,
    private val eyeCascade: CascadeClassifier,
    private val onResult: (faceDetected: Boolean, eyesDetected: Boolean) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastRunMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastRunMs < 200) return // maks ~5 fps
            lastRunMs = now

            val gray = yuvToGrayMat(image) ?: return
            val faces = MatOfRect()
            faceCascade.detectMultiScale(gray, faces, 1.1, 4, 0, Size(80.0, 80.0), Size())
            val faceList = faces.toArray()
            var eyesFound = false
            if (faceList.isNotEmpty()) {
                val face = faceList[0]
                val roi = Rect(face.x, face.y, face.width, face.height)
                val faceMat = Mat(gray, roi)
                val eyes = MatOfRect()
                eyeCascade.detectMultiScale(faceMat, eyes, 1.1, 3, 0, Size(20.0, 20.0), Size())
                eyesFound = eyes.toArray().isNotEmpty()
                eyes.release()
                faceMat.release()
            }
            onResult(faceList.isNotEmpty(), eyesFound)
            faces.release()
            gray.release()
        } catch (e: Exception) {
            Log.w(TAG, "analyze error", e)
        } finally {
            image.close()
        }
    }

    /** Ambil kanal Y dari frame YUV_420_888 sebagai Mat grayscale. */
    private fun yuvToGrayMat(image: ImageProxy): Mat? {
        val yPlane = image.planes[0]
        val buffer = yPlane.buffer
        val width = image.width
        val height = image.height
        val rowStride = yPlane.rowStride
        return if (rowStride == width) {
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            Mat(height, width, CvType.CV_8UC1).apply { put(0, 0, bytes) }
        } else {
            val bytes = ByteArray(width * height)
            val row = ByteArray(rowStride)
            buffer.rewind()
            for (y in 0 until height) {
                buffer.get(row, 0, rowStride)
                System.arraycopy(row, 0, bytes, y * width, width)
            }
            Mat(height, width, CvType.CV_8UC1).apply { put(0, 0, bytes) }
        }
    }

    companion object {
        private const val TAG = "FaceAnalyzer"
    }
}
