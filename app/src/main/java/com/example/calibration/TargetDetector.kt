package com.example.calibration

import android.graphics.Bitmap
import com.example.metrology.CalibrationQuality
import com.example.metrology.Point2D
import com.example.metrology.PrintScaleVerification
import com.example.metrology.QualityStatus
import com.example.vision.QualityGate
import org.opencv.android.Utils
import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.Objdetect
import kotlin.math.hypot
import kotlin.math.sqrt

data class RectifiedTargetResult(
    val quality: CalibrationQuality,
    val rectifiedBitmap: Bitmap?,
    val effectivePixelsPerMm: Double
)

object TargetDetector {

    private const val MIN_LAPLACIAN_VARIANCE = 60.0
    private const val MAX_GLARE_RATIO = 0.08
    private const val MAX_REPROJECTION_RMSE_MM = 0.75

    fun detectAndRectify(
        sourceBitmap: Bitmap,
        printVerification: PrintScaleVerification,
        intrinsicProfile: CameraCalibrationProfile? = null
    ): RectifiedTargetResult {
        val warnings = mutableListOf<String>()
        val failedChecks = mutableListOf<String>()
        var undistortedTemp: Bitmap? = null

        val workingBitmap = if (intrinsicProfile != null) {
            undistortedTemp = IntrinsicCalibrator.undistortBitmap(sourceBitmap, intrinsicProfile)
            undistortedTemp
        } else {
            warnings += "لم يتم تفعيل معايرة تشوه العدسة بعد (يفضّل إتمامها في تبويب المعايرة)."
            sourceBitmap
        }

        if (!printVerification.isVerified) {
            failedChecks += printVerification.failureReason
                ?: "لم يتم التحقق من طول مقطع المعايرة (100 مم) على الورقة المطبوعة."
        }

        val rgba = Mat()
        val gray = Mat()
        val ids = Mat()
        val corners = ArrayList<Mat>()

        try {
            Utils.bitmapToMat(workingBitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

            val blurVar = QualityGate.laplacianVariance(gray)
            val glareRatio = QualityGate.glareRatio(gray)

            if (blurVar < MIN_LAPLACIAN_VARIANCE) {
                failedChecks += "الصورة غير واضحة بما يكفي (تشوش/اهتزاز: ${"%.1f".format(blurVar)})."
            } else if (blurVar < 110.0) {
                warnings += "حدة الصورة متوسطة؛ يفضّل التثبيت أو تحسين الإضاءة."
            }

            if (glareRatio > MAX_GLARE_RATIO) {
                failedChecks += "يوجد انعكاس ضوئي قوي يغطي ${"%.1f".format(glareRatio * 100)}% من الصورة."
            } else if (glareRatio > 0.03) {
                warnings += "يوجد بعض اللمعان على سطح الورقة أو القطعة."
            }

            val dictionary = Objdetect.getPredefinedDictionary(CalibrationTargetSpec.ARUCO_DICTIONARY_ID)
            val detector = ArucoDetector(dictionary)
            detector.detectMarkers(gray, corners, ids)

            val detectedById = mutableMapOf<Int, List<Point>>()
            if (!ids.empty()) {
                val idArray = IntArray(ids.rows())
                ids.get(0, 0, idArray)
                for (i in idArray.indices) {
                    val id = idArray[i]
                    if (id in CalibrationTargetSpec.REQUIRED_MARKER_IDS) {
                        val markerMat = corners[i]
                        val pts = FloatArray(8)
                        markerMat.get(0, 0, pts)
                        detectedById[id] = listOf(
                            Point(pts[0].toDouble(), pts[1].toDouble()),
                            Point(pts[2].toDouble(), pts[3].toDouble()),
                            Point(pts[4].toDouble(), pts[5].toDouble()),
                            Point(pts[6].toDouble(), pts[7].toDouble())
                        )
                    }
                }
            }

            val missingIds = CalibrationTargetSpec.REQUIRED_MARKER_IDS.filter { it !in detectedById }
            if (missingIds.isNotEmpty()) {
                failedChecks += "لم يتم العثور على جميع علامات المعايرة الأربعة (المفقود: $missingIds)."
                return RectifiedTargetResult(
                    quality = CalibrationQuality(
                        status = QualityStatus.REJECTED,
                        detectedMarkerIds = detectedById.keys.sorted(),
                        homographyRmseMm = Double.POSITIVE_INFINITY,
                        blurLaplacianVariance = blurVar,
                        glareRatio = glareRatio,
                        lensUndistorted = intrinsicProfile != null,
                        warnings = warnings,
                        failedChecks = failedChecks
                    ),
                    rectifiedBitmap = null,
                    effectivePixelsPerMm = CalibrationTargetSpec.RECTIFIED_PX_PER_MM
                )
            }

            val srcImagePts = ArrayList<Point>(16)
            val dstRectifiedPxPts = ArrayList<Point>(16)
            val scale = printVerification.scaleFactor
            val pxPerMm = CalibrationTargetSpec.RECTIFIED_PX_PER_MM

            for (id in CalibrationTargetSpec.REQUIRED_MARKER_IDS) {
                val imgCorners = detectedById.getValue(id)
                val mmCorners = CalibrationTargetSpec.markerCornersWorkspaceMm(id)
                for (cIdx in 0..3) {
                    val mmPt = Point2D(mmCorners[cIdx].x * scale, mmCorners[cIdx].y * scale)
                    srcImagePts.add(imgCorners[cIdx])
                    dstRectifiedPxPts.add(Point(mmPt.x * pxPerMm, mmPt.y * pxPerMm))
                }
            }

            val srcMat = MatOfPoint2f(*srcImagePts.toTypedArray())
            val dstMat = MatOfPoint2f(*dstRectifiedPxPts.toTypedArray())
            val projectedMat = MatOfPoint2f()
            var homography: Mat? = null
            val rectifiedMat = Mat()

            try {
                homography = Calib3d.findHomography(srcMat, dstMat, Calib3d.RANSAC, 3.0)
                if (homography.empty()) {
                    failedChecks += "تعذر حساب تحويل المنظور (Homography) من العلامات المكتشفة."
                    return RectifiedTargetResult(
                        quality = CalibrationQuality(
                            status = QualityStatus.REJECTED,
                            detectedMarkerIds = detectedById.keys.sorted(),
                            homographyRmseMm = Double.POSITIVE_INFINITY,
                            blurLaplacianVariance = blurVar,
                            glareRatio = glareRatio,
                            lensUndistorted = intrinsicProfile != null,
                            warnings = warnings,
                            failedChecks = failedChecks
                        ),
                        rectifiedBitmap = null,
                        effectivePixelsPerMm = pxPerMm
                    )
                }

                Core.perspectiveTransform(srcMat, projectedMat, homography)
                val projected = projectedMat.toArray()
                var sqErrSumMm = 0.0
                for (i in projected.indices) {
                    val dxMm = (projected[i].x - dstRectifiedPxPts[i].x) / pxPerMm
                    val dyMm = (projected[i].y - dstRectifiedPxPts[i].y) / pxPerMm
                    sqErrSumMm += dxMm * dxMm + dyMm * dyMm
                }
                val rmseMm = sqrt(sqErrSumMm / projected.size)

                if (rmseMm > MAX_REPROJECTION_RMSE_MM) {
                    failedChecks += "خطأ التصحيح الهندسي مرتفع (${"%.2f".format(rmseMm)} مم)؛ تأكد أن الورقة مسطحة تماماً."
                } else if (rmseMm > 0.35) {
                    warnings += "انحراف طفيف في استواء الورقة (${"%.2f".format(rmseMm)} مم)."
                }

                val topEdgePx = hypot(
                    detectedById.getValue(1)[0].x - detectedById.getValue(0)[0].x,
                    detectedById.getValue(1)[0].y - detectedById.getValue(0)[0].y
                )
                val bottomEdgePx = hypot(
                    detectedById.getValue(2)[3].x - detectedById.getValue(3)[3].x,
                    detectedById.getValue(2)[3].y - detectedById.getValue(3)[3].y
                )
                val ratio = minOf(topEdgePx, bottomEdgePx) / maxOf(topEdgePx, bottomEdgePx).coerceAtLeast(1.0)
                if (ratio < 0.72) {
                    failedChecks += "زاوية التصوير مائلة جداً؛ التقط الصورة بشكل عمودي قدر الإمكان."
                } else if (ratio < 0.85) {
                    warnings += "ميل متوسط في الكاميرا؛ يفضّل الاقتراب من الوضع العمودي."
                }

                val status = when {
                    failedChecks.isNotEmpty() -> QualityStatus.REJECTED
                    warnings.isNotEmpty() -> QualityStatus.WARNING
                    else -> QualityStatus.PASS
                }

                val outWidth = (CalibrationTargetSpec.WORKSPACE_WIDTH_MM * scale * pxPerMm)
                    .toInt()
                    .coerceIn(100, 4096)
                val outHeight = (CalibrationTargetSpec.WORKSPACE_HEIGHT_MM * scale * pxPerMm)
                    .toInt()
                    .coerceIn(100, 4096)

                Imgproc.warpPerspective(
                    rgba,
                    rectifiedMat,
                    homography,
                    Size(outWidth.toDouble(), outHeight.toDouble()),
                    Imgproc.INTER_CUBIC
                )

                val outBmp = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(rectifiedMat, outBmp)

                return RectifiedTargetResult(
                    quality = CalibrationQuality(
                        status = status,
                        detectedMarkerIds = detectedById.keys.sorted(),
                        homographyRmseMm = rmseMm,
                        blurLaplacianVariance = blurVar,
                        glareRatio = glareRatio,
                        perspectiveRatio = ratio,
                        lensUndistorted = intrinsicProfile != null,
                        warnings = warnings,
                        failedChecks = failedChecks
                    ),
                    rectifiedBitmap = outBmp,
                    effectivePixelsPerMm = pxPerMm
                )
            } finally {
                srcMat.release()
                dstMat.release()
                projectedMat.release()
                homography?.release()
                rectifiedMat.release()
            }
        } finally {
            corners.forEach { it.release() }
            ids.release()
            gray.release()
            rgba.release()
            undistortedTemp?.recycle()
        }
    }
}
