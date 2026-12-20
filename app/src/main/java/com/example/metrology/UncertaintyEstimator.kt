package com.example.metrology

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

object UncertaintyEstimator {

    private const val COVERAGE_FACTOR_K = 2.0
    private const val PRINT_VERIFICATION_SIGMA_MM = 0.25 / 1.7320508 // rectangular ±0.25 mm ruler read
    const val MIN_VALID_SEGMENT_MM = 97.0
    const val MAX_VALID_SEGMENT_MM = 103.0

    fun evaluatePrintVerification(
        targetId: String,
        measuredSegmentMm: Double?
    ): PrintScaleVerification {
        if (measuredSegmentMm == null || measuredSegmentMm.isNaN() || !measuredSegmentMm.isFinite()) {
            return PrintScaleVerification(
                targetId = targetId,
                measuredSegmentMm = null,
                scaleFactor = 1.0,
                isVerified = false,
                failureReason = "يجب قياس مقطع التحقق (100 مم) على الورقة المطبوعة بالمسطرة أولاً."
            )
        }
        if (measuredSegmentMm < MIN_VALID_SEGMENT_MM || measuredSegmentMm > MAX_VALID_SEGMENT_MM) {
            return PrintScaleVerification(
                targetId = targetId,
                measuredSegmentMm = measuredSegmentMm,
                scaleFactor = 1.0,
                isVerified = false,
                failureReason = "مقياس الطباعة خارج الحدود المسموحة (97–103 مم). أعد الطباعة بنسبة 100% دون تحجيم."
            )
        }
        return PrintScaleVerification(
            targetId = targetId,
            measuredSegmentMm = measuredSegmentMm,
            scaleFactor = measuredSegmentMm / 100.0,
            isVerified = true
        )
    }

    /**
     * Propagates pixel picking quantization, homography residual RMSE, and print-scale uncertainty.
     */
    fun estimateExpandedUncertaintyMm(
        nominalLengthMm: Double,
        pixelsPerMm: Double,
        homographyRmseMm: Double,
        endpointPickSigmaPx: Double = 1.2
    ): Double {
        val safeRmse = if (homographyRmseMm.isFinite()) homographyRmseMm else 1.5
        val uPickEndpointMm = endpointPickSigmaPx / pixelsPerMm.coerceAtLeast(1.0)
        // Two endpoints contribute sqrt(2) * uPick
        val uPickTotalMm = sqrt(2.0) * uPickEndpointMm
        val uScaleMm = (nominalLengthMm / 100.0) * PRINT_VERIFICATION_SIGMA_MM
        val uCombined = sqrt(
            uPickTotalMm * uPickTotalMm +
                safeRmse * safeRmse +
                uScaleMm * uScaleMm
        )
        return COVERAGE_FACTOR_K * uCombined
    }

    fun distanceMm(a: Point2D, b: Point2D): Double = hypot(b.x - a.x, b.y - a.y)

    /**
     * Fits a circle through 3 non-collinear points in mm; returns null if nearly collinear.
     */
    fun fitCircleFrom3Points(p1: Point2D, p2: Point2D, p3: Point2D): CircleFit? {
        val temp = p2.x * p2.x + p2.y * p2.y
        val bc = (p1.x * p1.x + p1.y * p1.y - temp) / 2.0
        val cd = (temp - p3.x * p3.x - p3.y * p3.y) / 2.0
        val det = (p1.x - p2.x) * (p2.y - p3.y) - (p2.x - p3.x) * (p1.y - p2.y)
        if (abs(det) < 1e-6) return null

        val cx = (bc * (p2.y - p3.y) - cd * (p1.y - p2.y)) / det
        val cy = ((p1.x - p2.x) * cd - (p2.x - p3.x) * bc) / det
        val radius = hypot(cx - p1.x, cy - p1.y)
        return CircleFit(center = Point2D(cx, cy), radiusMm = radius)
    }

    data class CircleFit(val center: Point2D, val radiusMm: Double) {
        val diameterMm: Double get() = radiusMm * 2.0
    }
}
