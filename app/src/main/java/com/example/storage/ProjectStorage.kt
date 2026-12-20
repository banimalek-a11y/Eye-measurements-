package com.example.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Environment
import com.example.calibration.CameraCalibrationProfile
import com.example.calibration.CalibrationTargetSpec
import com.example.metrology.CalibrationQuality
import com.example.metrology.MeasurementResult
import com.example.metrology.QualityStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

data class ProjectSessionSummary(
    val projectId: String,
    val createdAtEpochMs: Long,
    val originalImagePath: String,
    val rectifiedImagePath: String?,
    val qualityStatus: QualityStatus?,
    val homographyRmseMm: Double?,
    val pixelsPerMm: Double,
    val measurements: List<MeasurementResult>
)

class ProjectStorage(private val context: Context) {

    private val prefs = context.getSharedPreferences("openmeasure_calibration", Context.MODE_PRIVATE)
    private val projectsRoot = File(context.filesDir, "projects").apply { mkdirs() }
    private val calibrationRoot = File(context.filesDir, "calibration").apply { mkdirs() }
    private val intrinsicFile = File(calibrationRoot, "camera_intrinsics.json")

    fun getVerifiedSegmentMm(targetId: String): Double? {
        val raw = prefs.getString("verified_mm_$targetId", null) ?: return null
        return raw.toDoubleOrNull()
    }

    fun saveVerifiedSegmentMm(targetId: String, measuredMm: Double) {
        prefs.edit().putString("verified_mm_$targetId", measuredMm.toString()).apply()
    }

    fun calibrationPdfFile(targetId: String): File =
        File(calibrationRoot, "$targetId.pdf")

    fun saveIntrinsicProfile(profile: CameraCalibrationProfile) {
        intrinsicFile.writeText(profile.toJson().toString(2))
    }

    fun loadIntrinsicProfile(): CameraCalibrationProfile? {
        if (!intrinsicFile.exists()) return null
        return runCatching {
            CameraCalibrationProfile.fromJson(JSONObject(intrinsicFile.readText()))
        }.getOrNull()
    }

    fun clearIntrinsicProfile() {
        if (intrinsicFile.exists()) intrinsicFile.delete()
    }

    fun createProjectFromBitmap(rawBitmap: Bitmap): ProjectPaths {
        val projectId = "OM_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            .format(System.currentTimeMillis()) + "_" + UUID.randomUUID().toString().take(4)
        val dir = File(projectsRoot, projectId).apply { mkdirs() }
        val originalFile = File(dir, "original.jpg")
        FileOutputStream(originalFile).use { out ->
            rawBitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
        }
        return projectPathsFor(dir)
    }

    fun projectPathsById(projectId: String): ProjectPaths =
        projectPathsFor(File(projectsRoot, projectId))

    private fun projectPathsFor(dir: File): ProjectPaths = ProjectPaths(
        projectId = dir.name,
        projectDir = dir,
        originalImageFile = File(dir, "original.jpg"),
        rectifiedImageFile = File(dir, "rectified.png"),
        qualityFile = File(dir, "quality.json"),
        reportFile = File(dir, "measurements.json")
    )

    fun saveRectifiedBitmap(paths: ProjectPaths, rectified: Bitmap) {
        FileOutputStream(paths.rectifiedImageFile).use { out ->
            rectified.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    fun saveQuality(paths: ProjectPaths, quality: CalibrationQuality, pixelsPerMm: Double) {
        val obj = JSONObject().apply {
            put("status", quality.status.name)
            put("detectedMarkerIds", JSONArray(quality.detectedMarkerIds))
            put(
                "homographyRmseMm",
                if (quality.homographyRmseMm.isFinite()) quality.homographyRmseMm else JSONObject.NULL
            )
            put("blurLaplacianVariance", quality.blurLaplacianVariance)
            put("glareRatio", quality.glareRatio)
            put("perspectiveRatio", quality.perspectiveRatio)
            put("lensUndistorted", quality.lensUndistorted)
            put("pixelsPerMm", pixelsPerMm)
            put("warnings", JSONArray(quality.warnings))
            put("failedChecks", JSONArray(quality.failedChecks))
        }
        paths.qualityFile.writeText(obj.toString(2))
    }

    fun loadQuality(paths: ProjectPaths): Pair<CalibrationQuality, Double>? {
        if (!paths.qualityFile.exists()) return null
        return runCatching {
            val obj = JSONObject(paths.qualityFile.readText())
            val markerArr = obj.getJSONArray("detectedMarkerIds")
            val warnArr = obj.getJSONArray("warnings")
            val failArr = obj.getJSONArray("failedChecks")
            val rmse = if (obj.isNull("homographyRmseMm")) {
                Double.POSITIVE_INFINITY
            } else {
                obj.getDouble("homographyRmseMm")
            }
            val quality = CalibrationQuality(
                status = QualityStatus.valueOf(obj.getString("status")),
                detectedMarkerIds = List(markerArr.length()) { markerArr.getInt(it) },
                homographyRmseMm = rmse,
                blurLaplacianVariance = obj.optDouble("blurLaplacianVariance", 0.0),
                glareRatio = obj.optDouble("glareRatio", 0.0),
                perspectiveRatio = obj.optDouble("perspectiveRatio", 1.0),
                lensUndistorted = obj.optBoolean("lensUndistorted", false),
                warnings = List(warnArr.length()) { warnArr.getString(it) },
                failedChecks = List(failArr.length()) { failArr.getString(it) }
            )
            val pxPerMm = obj.optDouble("pixelsPerMm", CalibrationTargetSpec.RECTIFIED_PX_PER_MM)
            quality to pxPerMm
        }.getOrNull()
    }

    fun saveMeasurements(paths: ProjectPaths, results: List<MeasurementResult>) {
        val root = JSONObject().apply {
            put("projectId", paths.projectId)
            put("updatedAtEpochMs", System.currentTimeMillis())
            put("measurements", JSONArray().apply {
                results.forEach { put(it.toJson()) }
            })
        }
        paths.reportFile.writeText(root.toString(2))
    }

    fun loadMeasurements(paths: ProjectPaths): List<MeasurementResult> {
        if (!paths.reportFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONObject(paths.reportFile.readText()).getJSONArray("measurements")
            buildList {
                for (i in 0 until arr.length()) {
                    add(MeasurementResult.fromJson(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun loadRectifiedBitmap(paths: ProjectPaths): Bitmap? {
        if (!paths.rectifiedImageFile.exists()) return null
        return BitmapFactory.decodeFile(paths.rectifiedImageFile.absolutePath)
    }

    fun dxfExportFile(paths: ProjectPaths): File =
        File(paths.projectDir, "${paths.projectId}.dxf")

    fun deleteProject(projectId: String): Boolean {
        val dir = File(projectsRoot, projectId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    fun listProjects(): List<ProjectSessionSummary> {
        val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val paths = projectPathsFor(dir)
            if (!paths.originalImageFile.exists()) return@mapNotNull null
            val qualityPair = loadQuality(paths)
            ProjectSessionSummary(
                projectId = dir.name,
                createdAtEpochMs = paths.originalImageFile.lastModified(),
                originalImagePath = paths.originalImageFile.absolutePath,
                rectifiedImagePath = paths.rectifiedImageFile.takeIf { it.exists() }?.absolutePath,
                qualityStatus = qualityPair?.first?.status,
                homographyRmseMm = qualityPair?.first?.homographyRmseMm?.takeIf { it.isFinite() },
                pixelsPerMm = qualityPair?.second ?: CalibrationTargetSpec.RECTIFIED_PX_PER_MM,
                measurements = loadMeasurements(paths)
            )
        }.sortedByDescending { it.createdAtEpochMs }
    }

    fun legacyCaptureFile(fileName: String): File {
        val picturesDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "OpenMeasureAI"
        )
        return if (picturesDir.exists() || picturesDir.mkdirs()) {
            File(picturesDir, fileName)
        } else {
            File(File(context.cacheDir, "captures").apply { mkdirs() }, fileName)
        }
    }

    fun notifyMediaScanner(file: File) {
        MediaScannerConnection.scanFile(
            context,
            arrayOf(file.absolutePath),
            arrayOf("image/jpeg"),
            null
        )
    }

    data class ProjectPaths(
        val projectId: String,
        val projectDir: File,
        val originalImageFile: File,
        val rectifiedImageFile: File,
        val qualityFile: File,
        val reportFile: File
    )
}
