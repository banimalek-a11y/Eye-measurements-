package com.example.metrology

import org.json.JSONArray
import org.json.JSONObject

enum class QualityStatus {
    PASS,
    WARNING,
    REJECTED
}

enum class MeasurementKind {
    DISTANCE_2PT,
    CIRCLE_DIAMETER_3PT,
    AUTO_BBOX_WIDTH,
    AUTO_BBOX_HEIGHT
}

data class Point2D(val x: Double, val y: Double)

data class CameraMetadata(
    val deviceModel: String,
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    val pixelsPerMmRectified: Double,
    val lensUndistorted: Boolean = false
)

data class PrintScaleVerification(
    val targetId: String,
    val nominalSegmentMm: Double = 100.0,
    val measuredSegmentMm: Double?,
    val scaleFactor: Double,
    val isVerified: Boolean,
    val failureReason: String? = null
)

data class CalibrationQuality(
    val status: QualityStatus,
    val detectedMarkerIds: List<Int>,
    val homographyRmseMm: Double,
    val blurLaplacianVariance: Double,
    val glareRatio: Double,
    val perspectiveRatio: Double = 1.0,
    val lensUndistorted: Boolean = false,
    val warnings: List<String>,
    val failedChecks: List<String>
)

data class MeasurementResult(
    val id: String,
    val kind: MeasurementKind,
    val label: String,
    val nominalValueMm: Double,
    val unit: String = "mm",
    val expandedUncertaintyMm: Double,
    val confidenceLevel: String = "95% (k=2)",
    val qualityStatus: QualityStatus,
    val targetId: String,
    val verifiedScaleMm: Double,
    val cameraMetadata: CameraMetadata,
    val imageIds: List<String>,
    val algorithmVersion: String = ALGORITHM_VERSION,
    val snappedToEdge: Boolean = false,
    val warnings: List<String>,
    val failedChecks: List<String>,
    val imagePointsMm: List<Point2D>,
    val createdAtEpochMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind.name)
        put("label", label)
        put("nominalValueMm", nominalValueMm)
        put("unit", unit)
        put("expandedUncertaintyMm", expandedUncertaintyMm)
        put("confidenceLevel", confidenceLevel)
        put("qualityStatus", qualityStatus.name)
        put("targetId", targetId)
        put("verifiedScaleMm", verifiedScaleMm)
        put("algorithmVersion", algorithmVersion)
        put("snappedToEdge", snappedToEdge)
        put("createdAtEpochMs", createdAtEpochMs)
        put("cameraMetadata", JSONObject().apply {
            put("deviceModel", cameraMetadata.deviceModel)
            put("imageWidthPx", cameraMetadata.imageWidthPx)
            put("imageHeightPx", cameraMetadata.imageHeightPx)
            put("pixelsPerMmRectified", cameraMetadata.pixelsPerMmRectified)
            put("lensUndistorted", cameraMetadata.lensUndistorted)
        })
        put("imageIds", JSONArray(imageIds))
        put("warnings", JSONArray(warnings))
        put("failedChecks", JSONArray(failedChecks))
        put("pointsMm", JSONArray().apply {
            imagePointsMm.forEach { p ->
                put(JSONObject().apply {
                    put("x", p.x)
                    put("y", p.y)
                })
            }
        })
    }

    companion object {
        const val ALGORITHM_VERSION = "om-planar-2d-v0.4.0"

        fun fromJson(obj: JSONObject): MeasurementResult {
            val camObj = obj.getJSONObject("cameraMetadata")
            val ptsArr = obj.getJSONArray("pointsMm")
            val pts = buildList {
                for (i in 0 until ptsArr.length()) {
                    val p = ptsArr.getJSONObject(i)
                    add(Point2D(p.getDouble("x"), p.getDouble("y")))
                }
            }
            return MeasurementResult(
                id = obj.getString("id"),
                kind = MeasurementKind.valueOf(obj.getString("kind")),
                label = obj.getString("label"),
                nominalValueMm = obj.getDouble("nominalValueMm"),
                unit = obj.optString("unit", "mm"),
                expandedUncertaintyMm = obj.getDouble("expandedUncertaintyMm"),
                confidenceLevel = obj.optString("confidenceLevel", "95% (k=2)"),
                qualityStatus = QualityStatus.valueOf(obj.getString("qualityStatus")),
                targetId = obj.getString("targetId"),
                verifiedScaleMm = obj.getDouble("verifiedScaleMm"),
                cameraMetadata = CameraMetadata(
                    deviceModel = camObj.getString("deviceModel"),
                    imageWidthPx = camObj.getInt("imageWidthPx"),
                    imageHeightPx = camObj.getInt("imageHeightPx"),
                    pixelsPerMmRectified = camObj.getDouble("pixelsPerMmRectified"),
                    lensUndistorted = camObj.optBoolean("lensUndistorted", false)
                ),
                imageIds = obj.getJSONArray("imageIds").toStringList(),
                algorithmVersion = obj.optString("algorithmVersion", ALGORITHM_VERSION),
                snappedToEdge = obj.optBoolean("snappedToEdge", false),
                warnings = obj.getJSONArray("warnings").toStringList(),
                failedChecks = obj.getJSONArray("failedChecks").toStringList(),
                imagePointsMm = pts,
                createdAtEpochMs = obj.getLong("createdAtEpochMs")
            )
        }

        private fun JSONArray.toStringList(): List<String> = buildList {
            for (i in 0 until length()) add(getString(i))
        }
    }
}
