package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.OpenMeasureApplication
import com.example.cad.DxfExporter
import com.example.calibration.CalibrationSheetPdfGenerator
import com.example.calibration.CalibrationTargetSpec
import com.example.calibration.CameraCalibrationProfile
import com.example.calibration.CheckerboardObservation
import com.example.calibration.IntrinsicCalibrator
import com.example.calibration.IntrinsicSolveResult
import com.example.calibration.TargetDetector
import com.example.metrology.CalibrationQuality
import com.example.metrology.CameraMetadata
import com.example.metrology.MeasurementKind
import com.example.metrology.MeasurementResult
import com.example.metrology.Point2D
import com.example.metrology.PrintScaleVerification
import com.example.metrology.QualityStatus
import com.example.metrology.UncertaintyEstimator
import com.example.storage.ProjectSessionSummary
import com.example.storage.ProjectStorage
import com.example.vision.FeatureExtractor
import com.example.vision.QualityGate
import com.example.vision.SnapResult
import com.example.vision.SubPixelSnapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class MeasureTool {
    DISTANCE_2PT,
    CIRCLE_3PT
}

data class OpenMeasureUiState(
    val openCvReady: Boolean = OpenMeasureApplication.isOpenCvReady,
    val statusMessage: String = "ضع القطعة داخل إطار ورقة المعايرة ثم التقط صورة عمودية.",
    val isCapturing: Boolean = false,
    val isProcessing: Boolean = false,
    val printVerification: PrintScaleVerification = PrintScaleVerification(
        targetId = CalibrationTargetSpec.TARGET_ID,
        measuredSegmentMm = null,
        scaleFactor = 1.0,
        isVerified = false
    ),
    val intrinsicProfile: CameraCalibrationProfile? = null,
    val calibrationSamples: List<CheckerboardObservation> = emptyList(),
    val isSnapToEdgeEnabled: Boolean = true,
    val activeProjectPaths: ProjectStorage.ProjectPaths? = null,
    val activeQuality: CalibrationQuality? = null,
    val rectifiedBitmap: Bitmap? = null,
    val pixelsPerMm: Double = CalibrationTargetSpec.RECTIFIED_PX_PER_MM,
    val activeTool: MeasureTool = MeasureTool.DISTANCE_2PT,
    val pendingPointsMm: List<Point2D> = emptyList(),
    val lastSnapWasEdge: Boolean? = null,
    val measurements: List<MeasurementResult> = emptyList(),
    val savedProjects: List<ProjectSessionSummary> = emptyList(),
    val generatedPdfFile: File? = null
)

class OpenMeasureViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = ProjectStorage(application)
    private val _uiState = MutableStateFlow(OpenMeasureUiState())
    val uiState: StateFlow<OpenMeasureUiState> = _uiState.asStateFlow()

    private var processingJob: Job? = null

    init {
        val verified = storage.getVerifiedSegmentMm(CalibrationTargetSpec.TARGET_ID)
        val verification = UncertaintyEstimator.evaluatePrintVerification(
            targetId = CalibrationTargetSpec.TARGET_ID,
            measuredSegmentMm = verified
        )
        _uiState.update {
            it.copy(
                printVerification = verification,
                intrinsicProfile = storage.loadIntrinsicProfile(),
                savedProjects = storage.listProjects()
            )
        }
    }

    fun setCapturing(capturing: Boolean) {
        _uiState.update { it.copy(isCapturing = capturing) }
    }

    fun updateStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun toggleSnapToEdge(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isSnapToEdgeEnabled = enabled,
                statusMessage = if (enabled) {
                    "تم تفعيل التقاط الحواف الدقيق (Sub-Pixel)."
                } else {
                    "تم تعطيل التقاط الحواف الدقيق (الاعتماد على موضع النقر اليدوي)."
                }
            )
        }
    }

    fun verifyPrintedScale(measuredSegmentMm: Double?) {
        val verification = UncertaintyEstimator.evaluatePrintVerification(
            targetId = CalibrationTargetSpec.TARGET_ID,
            measuredSegmentMm = measuredSegmentMm
        )
        if (verification.isVerified && measuredSegmentMm != null) {
            storage.saveVerifiedSegmentMm(CalibrationTargetSpec.TARGET_ID, measuredSegmentMm)
        }
        _uiState.update {
            it.copy(
                printVerification = verification,
                statusMessage = if (verification.isVerified) {
                    "تم اعتماد مقياس الطباعة (${"%.2f".format(measuredSegmentMm)} مم | معامل = ${"%.4f".format(verification.scaleFactor)})."
                } else {
                    verification.failureReason ?: "فشل التحقق من مقياس الطباعة."
                }
            )
        }
    }

    fun generateCalibrationPdf(onReady: (File) -> Unit) {
        if (!_uiState.value.openCvReady) {
            updateStatus("مكتبة OpenCV غير مهيأة على هذا الجهاز.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "جارٍ إنشاء ورقة المعايرة A4...") }
            try {
                val pdfFile = withContext(Dispatchers.Default) {
                    CalibrationSheetPdfGenerator.generateA4TargetPdf(
                        storage.calibrationPdfFile(CalibrationTargetSpec.TARGET_ID)
                    )
                }
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        generatedPdfFile = pdfFile,
                        statusMessage = "تم إنشاء ملف المعايرة ${pdfFile.name}. اطبعه بنسبة 100% دون تحجيم."
                    )
                }
                onReady(pdfFile)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "تعذر إنشاء ملف PDF: ${t.message}"
                    )
                }
            }
        }
    }

    fun addCalibrationSampleFromUri(uri: Uri) {
        if (!_uiState.value.openCvReady) {
            updateStatus("مكتبة OpenCV غير مهيأة على هذا الجهاز.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "جارٍ فحص رقعة الشطرنج (9×4)...") }
            try {
                val obs = withContext(Dispatchers.Default) {
                    val bmp = QualityGate.decodeBoundedBitmap(getApplication<Application>().contentResolver, uri)
                    try {
                        IntrinsicCalibrator.detectCheckerboard(bmp)
                    } finally {
                        bmp.recycle()
                    }
                }
                if (obs == null) {
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            statusMessage = "لم يتم اكتشاف شبكة الشطرنج (8×3 زوايا داخلية). قرّب الكاميرا أو حسّن الإضاءة."
                        )
                    }
                    return@launch
                }
                val updated = _uiState.value.calibrationSamples + obs
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        calibrationSamples = updated,
                        statusMessage = "تمت إضافة لقطة معايرة (${updated.size}/${IntrinsicCalibrator.MIN_REQUIRED_VIEWS})."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "تعذر قراءة صورة المعايرة: ${t.message}"
                    )
                }
            }
        }
    }

    fun solveAndSaveIntrinsics() {
        val samples = _uiState.value.calibrationSamples
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "جارٍ حساب مصفوفة الكاميرا ومعاملات التشوه...") }
            val result = withContext(Dispatchers.Default) {
                IntrinsicCalibrator.solveIntrinsics(samples, "${Build.MANUFACTURER} ${Build.MODEL}")
            }
            when (result) {
                is IntrinsicSolveResult.Success -> {
                    storage.saveIntrinsicProfile(result.profile)
                    samples.forEach { it.previewBitmap.recycle() }
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            intrinsicProfile = result.profile,
                            calibrationSamples = emptyList(),
                            statusMessage = "تمت معايرة العدسة بنجاح (خطأ إعادة الإسقاط = ${"%.2f".format(result.profile.reprojectionErrorPx)} بكسل)."
                        )
                    }
                }

                is IntrinsicSolveResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            statusMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    fun clearIntrinsics() {
        storage.clearIntrinsicProfile()
        _uiState.value.calibrationSamples.forEach { it.previewBitmap.recycle() }
        _uiState.update {
            it.copy(
                intrinsicProfile = null,
                calibrationSamples = emptyList(),
                statusMessage = "تم مسح ملف معايرة العدسة."
            )
        }
    }

    fun processImageUri(uri: Uri) {
        if (!_uiState.value.openCvReady) {
            updateStatus("مكتبة OpenCV غير مهيأة.")
            return
        }
        processingJob?.cancel()
        processingJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCapturing = false,
                    isProcessing = true,
                    pendingPointsMm = emptyList(),
                    lastSnapWasEdge = null,
                    statusMessage = "جارٍ كشف علامات ArUco وتصحيح المنظور..."
                )
            }
            try {
                val result = withContext(Dispatchers.Default) {
                    val resolver = getApplication<Application>().contentResolver
                    val bounded = QualityGate.decodeBoundedBitmap(resolver, uri)
                    val paths = storage.createProjectFromBitmap(bounded)
                    val verification = _uiState.value.printVerification
                    val intrinsicProfile = _uiState.value.intrinsicProfile
                    val rectifiedResult = try {
                        TargetDetector.detectAndRectify(
                            sourceBitmap = bounded,
                            printVerification = verification,
                            intrinsicProfile = intrinsicProfile
                        )
                    } finally {
                        bounded.recycle()
                    }

                    storage.saveQuality(paths, rectifiedResult.quality, rectifiedResult.effectivePixelsPerMm)

                    val autoMeasurements = mutableListOf<MeasurementResult>()
                    val rectifiedBmp = rectifiedResult.rectifiedBitmap
                    if (rectifiedBmp != null) {
                        storage.saveRectifiedBitmap(paths, rectifiedBmp)
                        if (rectifiedResult.quality.status != QualityStatus.REJECTED) {
                            FeatureExtractor.estimateCentralPartBoundingBox(
                                rectifiedBmp,
                                rectifiedResult.effectivePixelsPerMm
                            )?.let { bbox ->
                                val camMeta = CameraMetadata(
                                    deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                                    imageWidthPx = rectifiedBmp.width,
                                    imageHeightPx = rectifiedBmp.height,
                                    pixelsPerMmRectified = rectifiedResult.effectivePixelsPerMm,
                                    lensUndistorted = rectifiedResult.quality.lensUndistorted
                                )
                                autoMeasurements += buildMeasurement(
                                    kind = MeasurementKind.AUTO_BBOX_WIDTH,
                                    label = "عرض تلقائي (تقريبي)",
                                    nominalMm = bbox.widthMm,
                                    pointsMm = bbox.cornersMm,
                                    quality = rectifiedResult.quality,
                                    verification = verification,
                                    camMeta = camMeta,
                                    projectId = paths.projectId,
                                    snappedToEdge = false,
                                    pickSigmaPx = 1.4,
                                    extraWarning = "قياس تلقائي أولي — يفضّل التحقق بالمسافة اليدوية."
                                )
                                autoMeasurements += buildMeasurement(
                                    kind = MeasurementKind.AUTO_BBOX_HEIGHT,
                                    label = "طول تلقائي (تقريبي)",
                                    nominalMm = bbox.heightMm,
                                    pointsMm = bbox.cornersMm,
                                    quality = rectifiedResult.quality,
                                    verification = verification,
                                    camMeta = camMeta,
                                    projectId = paths.projectId,
                                    snappedToEdge = false,
                                    pickSigmaPx = 1.4,
                                    extraWarning = "قياس تلقائي أولي — يفضّل التحقق بالمسافة اليدوية."
                                )
                            }
                        }
                    }
                    storage.saveMeasurements(paths, autoMeasurements)
                    Triple(paths, rectifiedResult, autoMeasurements)
                }

                val (paths, rectifiedResult, autoMeasurements) = result
                val q = rectifiedResult.quality
                val statusMsg = when (q.status) {
                    QualityStatus.PASS -> "تمت المعايرة بنجاح (RMSE = ${"%.2f".format(q.homographyRmseMm)} مم). انقر على الصورة للقياس."
                    QualityStatus.WARNING -> "معايرة مقبولة مع تنبيهات: ${q.warnings.joinToString(" | ")}"
                    QualityStatus.REJECTED -> "تم رفض القياس: ${q.failedChecks.joinToString(" | ")}"
                }

                _uiState.update { prev ->
                    prev.rectifiedBitmap?.let { if (it !== rectifiedResult.rectifiedBitmap) it.recycle() }
                    prev.copy(
                        isProcessing = false,
                        activeProjectPaths = paths,
                        activeQuality = q,
                        rectifiedBitmap = rectifiedResult.rectifiedBitmap,
                        pixelsPerMm = rectifiedResult.effectivePixelsPerMm,
                        measurements = autoMeasurements,
                        savedProjects = storage.listProjects(),
                        statusMessage = statusMsg
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "تعذر تحليل الصورة: ${t.message}"
                    )
                }
            }
        }
    }

    fun selectTool(tool: MeasureTool) {
        _uiState.update { it.copy(activeTool = tool, pendingPointsMm = emptyList()) }
    }

    fun undoLastPendingPoint() {
        _uiState.update { state ->
            if (state.pendingPointsMm.isEmpty()) state
            else state.copy(pendingPointsMm = state.pendingPointsMm.dropLast(1))
        }
    }

    fun addTapPointMm(ptMm: Point2D) {
        val state = _uiState.value
        val quality = state.activeQuality ?: return
        val rectified = state.rectifiedBitmap ?: return
        val paths = state.activeProjectPaths ?: return

        if (quality.status == QualityStatus.REJECTED) {
            updateStatus("لا يمكن اعتماد قياسات على صورة مرفوضة الجودة. أعد التصوير أو تحقق من المطبوعة.")
            return
        }

        viewModelScope.launch {
            val snapped = if (state.isSnapToEdgeEnabled) {
                withContext(Dispatchers.Default) {
                    SubPixelSnapper.snapToNearestEdge(rectified, ptMm, state.pixelsPerMm)
                }
            } else {
                SnapResult(ptMm, snappedToEdge = false, gradientStrength = 0.0)
            }

            val updatedPts = state.pendingPointsMm + snapped.pointMm
            val needed = if (state.activeTool == MeasureTool.DISTANCE_2PT) 2 else 3
            if (updatedPts.size < needed) {
                _uiState.update {
                    it.copy(
                        pendingPointsMm = updatedPts,
                        lastSnapWasEdge = snapped.snappedToEdge,
                        statusMessage = if (snapped.snappedToEdge) {
                            "تم التقاط النقطة على الحافة (${updatedPts.size}/$needed)."
                        } else {
                            "تم تحديد النقطة يدوياً (${updatedPts.size}/$needed)."
                        }
                    )
                }
                return@launch
            }

            val camMeta = CameraMetadata(
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                imageWidthPx = rectified.width,
                imageHeightPx = rectified.height,
                pixelsPerMmRectified = state.pixelsPerMm,
                lensUndistorted = quality.lensUndistorted
            )
            val pickSigmaPx = if (snapped.snappedToEdge) 0.45 else 1.2

            val newMeasurement = if (state.activeTool == MeasureTool.DISTANCE_2PT) {
                val d = UncertaintyEstimator.distanceMm(updatedPts[0], updatedPts[1])
                buildMeasurement(
                    kind = MeasurementKind.DISTANCE_2PT,
                    label = "مسافة نقطتين #${state.measurements.size + 1}",
                    nominalMm = d,
                    pointsMm = updatedPts,
                    quality = quality,
                    verification = state.printVerification,
                    camMeta = camMeta,
                    projectId = paths.projectId,
                    snappedToEdge = snapped.snappedToEdge,
                    pickSigmaPx = pickSigmaPx
                )
            } else {
                val circle = UncertaintyEstimator.fitCircleFrom3Points(updatedPts[0], updatedPts[1], updatedPts[2])
                if (circle == null) {
                    _uiState.update {
                        it.copy(
                            pendingPointsMm = emptyList(),
                            lastSnapWasEdge = null,
                            statusMessage = "النقاط الثلاث على استقامة واحدة؛ اختر 3 نقاط على محيط الدائرة."
                        )
                    }
                    return@launch
                }
                buildMeasurement(
                    kind = MeasurementKind.CIRCLE_DIAMETER_3PT,
                    label = "قطر دائرة #${state.measurements.size + 1}",
                    nominalMm = circle.diameterMm,
                    pointsMm = updatedPts,
                    quality = quality,
                    verification = state.printVerification,
                    camMeta = camMeta,
                    projectId = paths.projectId,
                    snappedToEdge = snapped.snappedToEdge,
                    pickSigmaPx = pickSigmaPx
                )
            }

            val allMeasurements = state.measurements + newMeasurement
            withContext(Dispatchers.IO) {
                storage.saveMeasurements(paths, allMeasurements)
            }
            _uiState.update {
                it.copy(
                    pendingPointsMm = emptyList(),
                    lastSnapWasEdge = snapped.snappedToEdge,
                    measurements = allMeasurements,
                    savedProjects = storage.listProjects(),
                    statusMessage = "${newMeasurement.label}: ${"%.2f".format(newMeasurement.nominalValueMm)} ± ${"%.2f".format(newMeasurement.expandedUncertaintyMm)} مم"
                )
            }
        }
    }

    fun deleteMeasurement(id: String) {
        val state = _uiState.value
        val paths = state.activeProjectPaths ?: return
        val updated = state.measurements.filterNot { it.id == id }
        viewModelScope.launch(Dispatchers.IO) {
            storage.saveMeasurements(paths, updated)
        }
        _uiState.update {
            it.copy(
                measurements = updated,
                savedProjects = storage.listProjects(),
                statusMessage = "تم حذف القياس."
            )
        }
    }

    fun detectCirclesAutomatically() {
        val state = _uiState.value
        val rectified = state.rectifiedBitmap ?: return
        val quality = state.activeQuality ?: return
        val paths = state.activeProjectPaths ?: return
        if (quality.status == QualityStatus.REJECTED) {
            updateStatus("لا يمكن كشف الدوائر على صورة مرفوضة الجودة.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "جارٍ البحث عن الدوائر والثقوب...") }
            val detected = withContext(Dispatchers.Default) {
                FeatureExtractor.detectCirclesInWorkspace(rectified, state.pixelsPerMm)
            }
            val camMeta = CameraMetadata(
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                imageWidthPx = rectified.width,
                imageHeightPx = rectified.height,
                pixelsPerMmRectified = state.pixelsPerMm,
                lensUndistorted = quality.lensUndistorted
            )
            val newResults = detected.mapIndexed { idx, circle ->
                buildMeasurement(
                    kind = MeasurementKind.CIRCLE_DIAMETER_3PT,
                    label = "ثقب/دائرة تلقائية #${idx + 1}",
                    nominalMm = circle.diameterMm,
                    pointsMm = listOf(circle.centerMm),
                    quality = quality,
                    verification = state.printVerification,
                    camMeta = camMeta,
                    projectId = paths.projectId,
                    snappedToEdge = true,
                    pickSigmaPx = 0.65
                )
            }
            val all = state.measurements + newResults
            withContext(Dispatchers.IO) { storage.saveMeasurements(paths, all) }
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    measurements = all,
                    savedProjects = storage.listProjects(),
                    statusMessage = if (detected.isEmpty()) {
                        "لم يتم العثور على دوائر واضحة تلقائياً؛ استخدم أداة 3 نقاط."
                    } else {
                        "تم اكتشاف ${detected.size} دائرة بنجاح."
                    }
                )
            }
        }
    }

    fun exportActiveProjectDxf(onReady: (File) -> Unit) {
        val state = _uiState.value
        val paths = state.activeProjectPaths ?: return
        if (state.measurements.isEmpty()) {
            updateStatus("لا توجد قياسات لتصديرها إلى DXF.")
            return
        }
        viewModelScope.launch {
            val dxf = withContext(Dispatchers.IO) {
                DxfExporter.exportMeasurementsToDxf(
                    outputFile = storage.dxfExportFile(paths),
                    measurements = state.measurements
                )
            }
            updateStatus("تم تصدير ملف CAD بصيغة DXF: ${dxf.name}")
            onReady(dxf)
        }
    }

    fun exportProjectDxfById(projectId: String, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val paths = storage.projectPathsById(projectId)
            val measurements = withContext(Dispatchers.IO) { storage.loadMeasurements(paths) }
            if (measurements.isEmpty()) {
                updateStatus("لا توجد قياسات في المشروع $projectId للتصدير.")
                return@launch
            }
            val dxf = withContext(Dispatchers.IO) {
                DxfExporter.exportMeasurementsToDxf(
                    outputFile = storage.dxfExportFile(paths),
                    measurements = measurements
                )
            }
            updateStatus("تم تصدير ملف DXF: ${dxf.name}")
            onReady(dxf)
        }
    }

    fun openSavedProject(projectId: String, onOpened: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "جارٍ فتح المشروع...") }
            val loaded = withContext(Dispatchers.IO) {
                val paths = storage.projectPathsById(projectId)
                val rectified = storage.loadRectifiedBitmap(paths)
                val qualityPair = storage.loadQuality(paths)
                val measurements = storage.loadMeasurements(paths)
                Triple(paths, rectified, Pair(qualityPair, measurements))
            }
            val (paths, rectified, pair) = loaded
            val (qualityPair, measurements) = pair
            _uiState.update { prev ->
                prev.rectifiedBitmap?.let { if (it !== rectified) it.recycle() }
                prev.copy(
                    isProcessing = false,
                    activeProjectPaths = paths,
                    rectifiedBitmap = rectified,
                    activeQuality = qualityPair?.first,
                    pixelsPerMm = qualityPair?.second ?: CalibrationTargetSpec.RECTIFIED_PX_PER_MM,
                    measurements = measurements,
                    pendingPointsMm = emptyList(),
                    statusMessage = "تم فتح المشروع ${paths.projectId} (${measurements.size} قياس)."
                )
            }
            onOpened()
        }
    }

    fun deleteSavedProject(projectId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { storage.deleteProject(projectId) }
            _uiState.update { prev ->
                val isClearingActive = prev.activeProjectPaths?.projectId == projectId
                if (isClearingActive) prev.rectifiedBitmap?.recycle()
                prev.copy(
                    activeProjectPaths = if (isClearingActive) null else prev.activeProjectPaths,
                    activeQuality = if (isClearingActive) null else prev.activeQuality,
                    rectifiedBitmap = if (isClearingActive) null else prev.rectifiedBitmap,
                    measurements = if (isClearingActive) emptyList() else prev.measurements,
                    pendingPointsMm = if (isClearingActive) emptyList() else prev.pendingPointsMm,
                    savedProjects = storage.listProjects(),
                    statusMessage = "تم حذف المشروع $projectId."
                )
            }
        }
    }

    private fun buildMeasurement(
        kind: MeasurementKind,
        label: String,
        nominalMm: Double,
        pointsMm: List<Point2D>,
        quality: CalibrationQuality,
        verification: PrintScaleVerification,
        camMeta: CameraMetadata,
        projectId: String,
        snappedToEdge: Boolean,
        pickSigmaPx: Double,
        extraWarning: String? = null
    ): MeasurementResult {
        val uncertainty = UncertaintyEstimator.estimateExpandedUncertaintyMm(
            nominalLengthMm = nominalMm,
            pixelsPerMm = camMeta.pixelsPerMmRectified,
            homographyRmseMm = quality.homographyRmseMm,
            endpointPickSigmaPx = pickSigmaPx
        )
        val warnings = if (extraWarning != null) quality.warnings + extraWarning else quality.warnings
        return MeasurementResult(
            id = UUID.randomUUID().toString().take(8),
            kind = kind,
            label = label,
            nominalValueMm = nominalMm,
            expandedUncertaintyMm = uncertainty,
            qualityStatus = quality.status,
            targetId = verification.targetId,
            verifiedScaleMm = verification.measuredSegmentMm ?: 100.0,
            cameraMetadata = camMeta,
            imageIds = listOf(projectId),
            snappedToEdge = snappedToEdge,
            warnings = warnings,
            failedChecks = quality.failedChecks,
            imagePointsMm = pointsMm,
            createdAtEpochMs = System.currentTimeMillis()
        )
    }

    override fun onCleared() {
        processingJob?.cancel()
        _uiState.value.calibrationSamples.forEach { it.previewBitmap.recycle() }
        _uiState.value.rectifiedBitmap?.recycle()
        super.onCleared()
    }
}
