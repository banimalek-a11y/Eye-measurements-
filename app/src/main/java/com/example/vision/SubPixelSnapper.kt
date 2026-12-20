package com.example.vision

import android.graphics.Bitmap
import com.example.metrology.Point2D
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

data class SnapResult(
    val pointMm: Point2D,
    val snappedToEdge: Boolean,
    val gradientStrength: Double
)

object SubPixelSnapper {

    private const val SEARCH_RADIUS_MM = 2.5
    private const val MIN_GRADIENT_MAG = 35.0

    /**
     * Searches within a 2.5 mm neighborhood on the rectified image for the strongest edge,
     * then refines the peak to sub-pixel precision via 1D parabolic interpolation along the gradient axis.
     */
    fun snapToNearestEdge(
        rectifiedBitmap: Bitmap,
        tapPointMm: Point2D,
        pixelsPerMm: Double
    ): SnapResult {
        val cx = (tapPointMm.x * pixelsPerMm).roundToInt()
        val cy = (tapPointMm.y * pixelsPerMm).roundToInt()
        val radiusPx = (SEARCH_RADIUS_MM * pixelsPerMm).roundToInt().coerceAtLeast(8)

        val left = (cx - radiusPx).coerceAtLeast(1)
        val top = (cy - radiusPx).coerceAtLeast(1)
        val right = (cx + radiusPx).coerceAtMost(rectifiedBitmap.width - 2)
        val bottom = (cy + radiusPx).coerceAtMost(rectifiedBitmap.height - 2)

        if (right - left < 5 || bottom - top < 5) {
            return SnapResult(tapPointMm, snappedToEdge = false, gradientStrength = 0.0)
        }

        val rgba = Mat()
        val gray = Mat()
        val gx = Mat()
        val gy = Mat()
        var patchGray: Mat? = null

        return try {
            Utils.bitmapToMat(rectifiedBitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            patchGray = Mat(gray, Rect(left - 1, top - 1, (right - left) + 2, (bottom - top) + 2))

            Imgproc.Sobel(patchGray, gx, CvType.CV_64F, 1, 0, 3)
            Imgproc.Sobel(patchGray, gy, CvType.CV_64F, 0, 1, 3)

            var bestScore = -1.0
            var bestMag = 0.0
            var bestPxX = 0
            var bestPxY = 0
            var bestGx = 0.0
            var bestGy = 0.0

            val rows = patchGray.rows()
            val cols = patchGray.cols()
            for (y in 1 until rows - 1) {
                for (x in 1 until cols - 1) {
                    val vx = gx.get(y, x)[0]
                    val vy = gy.get(y, x)[0]
                    val mag = hypot(vx, vy)
                    if (mag < MIN_GRADIENT_MAG) continue

                    val globalX = (left - 1) + x
                    val globalY = (top - 1) + y
                    val distPx = hypot((globalX - cx).toDouble(), (globalY - cy).toDouble())
                    val score = mag / (1.0 + 0.15 * distPx)
                    if (score > bestScore) {
                        bestScore = score
                        bestMag = mag
                        bestPxX = x
                        bestPxY = y
                        bestGx = vx
                        bestGy = vy
                    }
                }
            }

            if (bestScore < 0.0) {
                return SnapResult(tapPointMm, snappedToEdge = false, gradientStrength = 0.0)
            }

            val magNorm = bestMag.coerceAtLeast(1e-6)
            val ux = bestGx / magNorm
            val uy = bestGy / magNorm

            val mMinus = sampleGradientMag(gx, gy, bestPxX - ux, bestPxY - uy)
            val mPlus = sampleGradientMag(gx, gy, bestPxX + ux, bestPxY + uy)
            val denom = 2.0 * (mMinus - 2.0 * bestMag + mPlus)
            val delta = if (abs(denom) > 1e-6) {
                ((mMinus - mPlus) / denom).coerceIn(-0.5, 0.5)
            } else {
                0.0
            }

            val refinedGlobalX = (left - 1) + bestPxX + delta * ux
            val refinedGlobalY = (top - 1) + bestPxY + delta * uy

            SnapResult(
                pointMm = Point2D(refinedGlobalX / pixelsPerMm, refinedGlobalY / pixelsPerMm),
                snappedToEdge = true,
                gradientStrength = bestMag
            )
        } finally {
            patchGray?.release()
            gx.release()
            gy.release()
            gray.release()
            rgba.release()
        }
    }

    private fun sampleGradientMag(gx: Mat, gy: Mat, fx: Double, fy: Double): Double {
        val ix = fx.roundToInt().coerceIn(0, gx.cols() - 1)
        val iy = fy.roundToInt().coerceIn(0, gx.rows() - 1)
        return hypot(gx.get(iy, ix)[0], gy.get(iy, ix)[0])
    }
}
