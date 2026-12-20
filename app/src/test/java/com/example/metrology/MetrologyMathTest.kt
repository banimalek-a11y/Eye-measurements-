package com.example.metrology

import com.example.calibration.CalibrationTargetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetrologyMathTest {

    @Test
    fun rejectMissingOrOutOfTolerancePrintVerification() {
        val unverified = UncertaintyEstimator.evaluatePrintVerification(
            CalibrationTargetSpec.TARGET_ID,
            null
        )
        assertFalse(unverified.isVerified)

        val tooSmall = UncertaintyEstimator.evaluatePrintVerification(
            CalibrationTargetSpec.TARGET_ID,
            95.5
        )
        assertFalse(tooSmall.isVerified)

        val tooLarge = UncertaintyEstimator.evaluatePrintVerification(
            CalibrationTargetSpec.TARGET_ID,
            104.2
        )
        assertFalse(tooLarge.isVerified)

        val valid = UncertaintyEstimator.evaluatePrintVerification(
            CalibrationTargetSpec.TARGET_ID,
            99.8
        )
        assertTrue(valid.isVerified)
        assertEquals(0.998, valid.scaleFactor, 1e-6)
    }

    @Test
    fun fitCircleFrom3PointsRecoversDiameterAndCenter() {
        val fit = UncertaintyEstimator.fitCircleFrom3Points(
            Point2D(65.0, 60.0),
            Point2D(50.0, 75.0),
            Point2D(35.0, 60.0)
        )
        assertNotNull(fit)
        assertEquals(50.0, fit!!.center.x, 1e-6)
        assertEquals(60.0, fit.center.y, 1e-6)
        assertEquals(30.0, fit.diameterMm, 1e-6)
    }

    @Test
    fun collinearPointsReturnNullCircle() {
        val fit = UncertaintyEstimator.fitCircleFrom3Points(
            Point2D(0.0, 0.0),
            Point2D(10.0, 0.0),
            Point2D(20.0, 0.0)
        )
        assertNull(fit)
    }

    @Test
    fun expandedUncertaintyIncreasesWithRmseAndImprovesWithSubPixelSnap() {
        val uLow = UncertaintyEstimator.estimateExpandedUncertaintyMm(
            nominalLengthMm = 50.0,
            pixelsPerMm = 10.0,
            homographyRmseMm = 0.10,
            endpointPickSigmaPx = 1.2
        )
        val uHigh = UncertaintyEstimator.estimateExpandedUncertaintyMm(
            nominalLengthMm = 50.0,
            pixelsPerMm = 10.0,
            homographyRmseMm = 0.60,
            endpointPickSigmaPx = 1.2
        )
        val uSnapped = UncertaintyEstimator.estimateExpandedUncertaintyMm(
            nominalLengthMm = 50.0,
            pixelsPerMm = 10.0,
            homographyRmseMm = 0.10,
            endpointPickSigmaPx = 0.45
        )
        assertTrue(uHigh > uLow)
        assertTrue(uSnapped < uLow)
    }

    @Test
    fun distanceBetweenPointsMatchesPythagoras() {
        val d = UncertaintyEstimator.distanceMm(Point2D(10.0, 20.0), Point2D(13.0, 24.0))
        assertEquals(5.0, d, 1e-9)
    }
}
