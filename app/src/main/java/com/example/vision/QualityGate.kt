package com.example.vision

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.imgproc.Imgproc
import kotlin.math.max

object QualityGate {

    private const val MAX_PROCESSING_DIMENSION_PX = 2560

    fun laplacianVariance(grayMat: Mat): Double {
        val laplacian = Mat()
        val mean = MatOfDouble()
        val stddev = MatOfDouble()
        return try {
            Imgproc.Laplacian(grayMat, laplacian, CvType.CV_64F)
            Core.meanStdDev(laplacian, mean, stddev)
            val s = stddev.get(0, 0)[0]
            s * s
        } finally {
            laplacian.release()
            mean.release()
            stddev.release()
        }
    }

    fun glareRatio(grayMat: Mat): Double {
        val mask = Mat()
        return try {
            Imgproc.threshold(grayMat, mask, 250.0, 255.0, Imgproc.THRESH_BINARY)
            val saturated = Core.countNonZero(mask).toDouble()
            val total = (grayMat.rows() * grayMat.cols()).toDouble().coerceAtLeast(1.0)
            saturated / total
        } finally {
            mask.release()
        }
    }

    /**
     * Decodes a bounded bitmap (<= 2560 px max dimension) respecting EXIF orientation.
     */
    fun decodeBoundedBitmap(resolver: ContentResolver, uri: Uri): Bitmap {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: error("تعذر قراءة الصورة من المسار: $uri")

        val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (maxSide / sampleSize > MAX_PROCESSING_DIMENSION_PX) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("تعذر فك ترميز الصورة: $uri")

        val orientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return decoded

        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            .also { if (it !== decoded) decoded.recycle() }
    }
}
