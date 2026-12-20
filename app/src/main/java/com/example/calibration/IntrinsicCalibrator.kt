package com.example.calibration

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import org.opencv.android.Utils
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.UUID

data class CameraCalibrationProfile(
    val profileId: String,
    val deviceModel: String,
    val calibrationWidthPx: Int,
    val calibrationHeightPx: Int,
    val cameraMatrix3x3: List<Double>,
    val distCoeffs5: List<Double>,
    val reprojectionErrorPx: Double,
    val sampleCount: Int,
    val createdAtEpochMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("profileId", profileId)
        put("deviceModel", deviceModel)
        put("calibrationWidthPx", calibrationWidthPx)
        put("calibrationHeightPx", calibrationHeightPx)
        put("cameraMatrix3x3", JSONArray(cameraMatrix3x3))
        put("distCoeffs5", JSONArray(distCoeffs5))
        put("reprojectionErrorPx", reprojectionErrorPx)
        put("sampleCount", sampleCount)
        put("createdAtEpochMs", createdAtEpochMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): CameraCalibrationProfile {
            val kArr = obj.getJSONArray("cameraMatrix3x3")
            val dArr = obj.getJSONArray("distCoeffs5")
            return CameraCalibrationProfile(
                profileId = obj.getString("profileId"),
                deviceModel = obj.getString("deviceModel"),
                calibrationWidthPx = obj.getInt("calibrationWidthPx"),
                calibrationHeightPx = obj.getInt("calibrationHeightPx"),
                cameraMatrix3x3 = List(kArr.length()) { kArr.getDouble(it) },
                distCoeffs5 = List(dArr.length()) { dArr.getDouble(it) },
                reprojectionErrorPx = obj.getDouble("reprojectionErrorPx"),
                sampleCount = obj.getInt("sampleCount"),
                createdAtEpochMs = obj.getLong("createdAtEpochMs")
            )
        }
    }
}

data class CheckerboardObservation(
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    val corners: List<Point>,
    val previewBitmap: Bitmap
)

sealed interface IntrinsicSolveResult {
    data class Success(val profile: CameraCalibrationProfile) : IntrinsicSolveResult
    data class Failure(val reason: String) : IntrinsicSolveResult
}

object IntrinsicCalibrator {

    const val MIN_REQUIRED_VIEWS = 5
    private const val MAX_ACCEPTABLE_REPROJ_PX = 1.5

    fun detectCheckerboard(sourceBitmap: Bitmap): CheckerboardObservation? {
        val rgba = Mat()
        val bgr = Mat()
        val gray = Mat()
        val corners = MatOfPoint2f()
        val patternSize = Size(
            CalibrationTargetSpec.CHECKERBOARD_INNER_COLS.toDouble(),
            CalibrationTargetSpec.CHECKERBOARD_INNER_ROWS.toDouble()
        )

        return try {
            Utils.bitmapToMat(sourceBitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

            val found = Calib3d.findChessboardCornersSB(gray, patternSize, corners)
            val expectedCount = CalibrationTargetSpec.CHECKERBOARD_INNER_COLS *
                CalibrationTargetSpec.CHECKERBOARD_INNER_ROWS
            if (!found || corners.rows() != expectedCount) {
                return null
            }

            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Calib3d.drawChessboardCorners(bgr, patternSize, corners, true)
            Imgproc.cvtColor(bgr, rgba, Imgproc.COLOR_BGR2RGBA)

            val preview = Bitmap.createBitmap(rgba.cols(), rgba.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(rgba, preview)

            CheckerboardObservation(
                imageWidthPx = sourceBitmap.width,
                imageHeightPx = sourceBitmap.height,
                corners = corners.toList(),
                previewBitmap = preview
            )
        } finally {
            corners.release()
            gray.release()
            bgr.release()
            rgba.release()
        }
    }

    fun solveIntrinsics(
        observations: List<CheckerboardObservation>,
        deviceModel: String
    ): IntrinsicSolveResult {
        if (observations.size < MIN_REQUIRED_VIEWS) {
            return IntrinsicSolveResult.Failure(
                "يلزم جمع $MIN_REQUIRED_VIEWS لقطات على الأقل بزوايا مختلفة (الحالي: ${observations.size})."
            )
        }

        val refW = observations.first().imageWidthPx
        val refH = observations.first().imageHeightPx
        val consistent = observations.filter { it.imageWidthPx == refW && it.imageHeightPx == refH }
        if (consistent.size < MIN_REQUIRED_VIEWS) {
            return IntrinsicSolveResult.Failure(
                "يجب أن تكون جميع صور المعايرة بنفس الدقة والاتجاه."
            )
        }

        val objPtsList = ArrayList<Mat>(consistent.size)
        val imgPtsList = ArrayList<Mat>(consistent.size)
        val rvecs = ArrayList<Mat>()
        val tvecs = ArrayList<Mat>()
        val cameraMatrix = Mat.eye(3, 3, CvType.CV_64FC1)
        val distCoeffs = Mat.zeros(5, 1, CvType.CV_64FC1)

        return try {
            val sq = CalibrationTargetSpec.CHECKERBOARD_SQUARE_MM
            val boardObjPts = buildList {
                for (r in 0 until CalibrationTargetSpec.CHECKERBOARD_INNER_ROWS) {
                    for (c in 0 until CalibrationTargetSpec.CHECKERBOARD_INNER_COLS) {
                        add(Point3(c * sq, r * sq, 0.0))
                    }
                }
            }

            for (obs in consistent) {
                objPtsList.add(MatOfPoint3f(*boardObjPts.toTypedArray()))
                imgPtsList.add(MatOfPoint2f(*obs.corners.toTypedArray()))
            }

            val rmsError = Calib3d.calibrateCamera(
                objPtsList,
                imgPtsList,
                Size(refW.toDouble(), refH.toDouble()),
                cameraMatrix,
                distCoeffs,
                rvecs,
                tvecs
            )

            if (!rmsError.isFinite() || rmsError > MAX_ACCEPTABLE_REPROJ_PX) {
                return IntrinsicSolveResult.Failure(
                    "خطأ المعايرة مرتفع (${"%.2f".format(rmsError)} بكسل). التقط صوراً أوضح ومن زوايا أكثر تنوعاً."
                )
            }

            val kData = DoubleArray(9)
            cameraMatrix.get(0, 0, kData)
            val dData = DoubleArray(5)
            distCoeffs.get(0, 0, dData)

            if (kData[0] <= 0.0 || kData[4] <= 0.0) {
                return IntrinsicSolveResult.Failure("قيم البعد البؤري الناتجة غير صالحة.")
            }

            IntrinsicSolveResult.Success(
                CameraCalibrationProfile(
                    profileId = UUID.randomUUID().toString().take(8),
                    deviceModel = deviceModel,
                    calibrationWidthPx = refW,
                    calibrationHeightPx = refH,
                    cameraMatrix3x3 = kData.toList(),
                    distCoeffs5 = dData.toList(),
                    reprojectionErrorPx = rmsError,
                    sampleCount = consistent.size,
                    createdAtEpochMs = System.currentTimeMillis()
                )
            )
        } finally {
            objPtsList.forEach { it.release() }
            imgPtsList.forEach { it.release() }
            rvecs.forEach { it.release() }
            tvecs.forEach { it.release() }
            cameraMatrix.release()
            distCoeffs.release()
        }
    }

    /**
     * Undistorts [sourceBitmap] using [profile], rescaling K if dimensions changed proportionally.
     */
    fun undistortBitmap(
        sourceBitmap: Bitmap,
        profile: CameraCalibrationProfile
    ): Bitmap {
        val srcMat = Mat()
        val dstMat = Mat()
        val cameraMatrix = Mat(3, 3, CvType.CV_64FC1)
        val distCoeffs = Mat(5, 1, CvType.CV_64FC1)

        return try {
            val sx = sourceBitmap.width.toDouble() / profile.calibrationWidthPx.toDouble()
            val sy = sourceBitmap.height.toDouble() / profile.calibrationHeightPx.toDouble()
            val k = profile.cameraMatrix3x3.toDoubleArray()
            k[0] *= sx // fx
            k[2] *= sx // cx
            k[4] *= sy // fy
            k[5] *= sy // cy

            cameraMatrix.put(0, 0, *k)
            distCoeffs.put(0, 0, *profile.distCoeffs5.toDoubleArray())

            Utils.bitmapToMat(sourceBitmap, srcMat)
            Calib3d.undistort(srcMat, dstMat, cameraMatrix, distCoeffs)

            Bitmap.createBitmap(dstMat.cols(), dstMat.rows(), Bitmap.Config.ARGB_8888).also { out ->
                Utils.matToBitmap(dstMat, out)
            }
        } finally {
            srcMat.release()
            dstMat.release()
            cameraMatrix.release()
            distCoeffs.release()
        }
    }
}
