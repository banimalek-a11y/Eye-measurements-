package com.example.vision

import android.graphics.Bitmap
import com.example.calibration.CalibrationTargetSpec
import com.example.metrology.Point2D
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

data class AutoBoundingBoxResult(
    val widthMm: Double,
    val heightMm: Double,
    val cornersMm: List<Point2D>
)

data class DetectedCircleFeature(
    val centerMm: Point2D,
    val diameterMm: Double
)

object FeatureExtractor {

    /**
     * Estimates the largest part's oriented bounding box inside the central workspace
     * (excluding the outer ArUco marker margins).
     */
    fun estimateCentralPartBoundingBox(
        rectifiedBitmap: Bitmap,
        pixelsPerMm: Double
    ): AutoBoundingBoxResult? {
        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()
        val closed = Mat()
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()

        val marginPx = ((CalibrationTargetSpec.MARKER_SIZE_MM + 4.0) * pixelsPerMm).toInt()
        val roiW = rectifiedBitmap.width - 2 * marginPx
        val roiH = rectifiedBitmap.height - 2 * marginPx
        if (roiW < 20 || roiH < 20) return null

        val roiRect = Rect(marginPx, marginPx, roiW, roiH)
        var roiGray: Mat? = null
        var kernel: Mat? = null

        return try {
            Utils.bitmapToMat(rectifiedBitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            roiGray = Mat(gray, roiRect)

            Imgproc.GaussianBlur(roiGray, blurred, Size(5.0, 5.0), 1.2)
            Imgproc.Canny(blurred, edges, 45.0, 130.0)

            kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
            Imgproc.morphologyEx(edges, closed, Imgproc.MORPH_CLOSE, kernel)

            Imgproc.findContours(
                closed,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            val bestContour = contours
                .filter { Imgproc.contourArea(it) > (15.0 * pixelsPerMm * pixelsPerMm) }
                .maxByOrNull { Imgproc.contourArea(it) }
                ?: return null

            val pts2f = MatOfPoint2f(*bestContour.toArray())
            try {
                val minRect = Imgproc.minAreaRect(pts2f)
                val boxPts = Array(4) { Point() }
                minRect.points(boxPts)

                val wMm = minRect.size.width / pixelsPerMm
                val hMm = minRect.size.height / pixelsPerMm

                AutoBoundingBoxResult(
                    widthMm = min(wMm, hMm),
                    heightMm = max(wMm, hMm),
                    cornersMm = boxPts.map { pt ->
                        Point2D(
                            (pt.x + marginPx) / pixelsPerMm,
                            (pt.y + marginPx) / pixelsPerMm
                        )
                    }
                )
            } finally {
                pts2f.release()
            }
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            closed.release()
            edges.release()
            blurred.release()
            kernel?.release()
            roiGray?.release()
            gray.release()
            rgba.release()
        }
    }

    /**
     * Detects circular holes / cylinders inside the central calibrated workspace
     * using OpenCV's high-precision HOUGH_GRADIENT_ALT detector.
     */
    fun detectCirclesInWorkspace(
        rectifiedBitmap: Bitmap,
        pixelsPerMm: Double
    ): List<DetectedCircleFeature> {
        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val circles = Mat()

        val marginPx = ((CalibrationTargetSpec.MARKER_SIZE_MM + 4.0) * pixelsPerMm).toInt()
        val roiW = rectifiedBitmap.width - 2 * marginPx
        val roiH = rectifiedBitmap.height - 2 * marginPx
        if (roiW < 20 || roiH < 20) return emptyList()

        val roiRect = Rect(marginPx, marginPx, roiW, roiH)
        var roiGray: Mat? = null

        return try {
            Utils.bitmapToMat(rectifiedBitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            roiGray = Mat(gray, roiRect)
            Imgproc.GaussianBlur(roiGray, blurred, Size(5.0, 5.0), 1.0)

            val minDistPx = 10.0 * pixelsPerMm
            val minRadiusPx = (2.5 * pixelsPerMm).toInt().coerceAtLeast(5)
            val maxRadiusPx = (55.0 * pixelsPerMm).toInt()

            Imgproc.HoughCircles(
                blurred,
                circles,
                Imgproc.HOUGH_GRADIENT_ALT,
                1.5,
                minDistPx,
                160.0,
                0.85,
                minRadiusPx,
                maxRadiusPx
            )

            buildList {
                for (i in 0 until circles.cols()) {
                    val data = circles.get(0, i) ?: continue
                    val cxMm = (data[0] + marginPx) / pixelsPerMm
                    val cyMm = (data[1] + marginPx) / pixelsPerMm
                    val diameterMm = (data[2] * 2.0) / pixelsPerMm
                    add(DetectedCircleFeature(Point2D(cxMm, cyMm), diameterMm))
                }
            }
        } finally {
            circles.release()
            blurred.release()
            roiGray?.release()
            gray.release()
            rgba.release()
        }
    }
}
