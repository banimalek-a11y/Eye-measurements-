package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.metrology.MeasurementKind
import com.example.metrology.MeasurementResult
import com.example.metrology.Point2D
import com.example.metrology.QualityStatus
import com.example.metrology.UncertaintyEstimator
import com.example.ui.MeasureTool
import com.example.ui.OpenMeasureUiState
import com.example.ui.components.MetricStatTile
import com.example.ui.components.PrecisionStatusBanner
import com.example.ui.components.QualityBadgePill
import com.example.ui.theme.MonoMetricFontFamily
import com.example.ui.theme.ReticleAmber
import com.example.ui.theme.ReticleCyan
import com.example.ui.theme.ReticleEmerald
import com.example.ui.theme.ReticleOutline
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusRejected
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeasureScreen(
    state: OpenMeasureUiState,
    onSelectTool: (MeasureTool) -> Unit,
    onToggleSnap: (Boolean) -> Unit,
    onTapPointMm: (Point2D) -> Unit,
    onUndoPoint: () -> Unit,
    onDeleteMeasurement: (String) -> Unit,
    onDetectCircles: () -> Unit,
    onExportDxf: () -> Unit,
    onGoToTarget: () -> Unit
) {
    var zoomScale by remember(state.rectifiedBitmap) { mutableFloatStateOf(1f) }
    var panOffset by remember(state.rectifiedBitmap) { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isProcessing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (!state.printVerification.isVerified) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                ) {
                    Column(
                        Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "مقياس الطباعة غير موثّق بعد؛ سيتم رفض القياس حتى التحقق من مقطع 100 مم.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Button(
                            onClick = onGoToTarget,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("go_to_verify_button")
                        ) {
                            Text("الذهاب للتحقق من الورقة")
                        }
                    }
                }
            }

            // Quality Telemetry Card
            state.activeQuality?.let { q ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "تقرير الجودة الهندسية",
                                style = MaterialTheme.typography.titleMedium
                            )
                            QualityBadgePill(status = q.status)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricStatTile(
                                label = "RMSE",
                                value = if (q.homographyRmseMm.isFinite()) "${"%.2f".format(q.homographyRmseMm)} mm" else "—",
                                modifier = Modifier.weight(1f),
                                accent = if (q.homographyRmseMm <= 0.35) StatusPass else if (q.homographyRmseMm <= 0.75) StatusWarning else StatusRejected
                            )
                            MetricStatTile(
                                label = "الحدة",
                                value = "${"%.0f".format(q.blurLaplacianVariance)}",
                                modifier = Modifier.weight(1f),
                                accent = if (q.blurLaplacianVariance >= 110.0) StatusPass else StatusWarning
                            )
                            MetricStatTile(
                                label = "العلامات",
                                value = "${q.detectedMarkerIds.size}/4",
                                modifier = Modifier.weight(0.85f),
                                accent = if (q.detectedMarkerIds.size == 4) StatusPass else StatusRejected
                            )
                            MetricStatTile(
                                label = "اللمعان",
                                value = "${"%.1f".format(q.glareRatio * 100)}%",
                                modifier = Modifier.weight(0.85f),
                                accent = if (q.glareRatio <= 0.03) StatusPass else if (q.glareRatio <= 0.08) StatusWarning else StatusRejected
                            )
                        }

                        q.failedChecks.forEach {
                            Text("• مرفوض: $it", color = StatusRejected, style = MaterialTheme.typography.bodySmall)
                        }
                        q.warnings.forEach {
                            Text("• تنبيه: $it", color = StatusWarning, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Tool Bar & Sub-Pixel Snap Toggle
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = state.activeTool == MeasureTool.DISTANCE_2PT,
                    onClick = { onSelectTool(MeasureTool.DISTANCE_2PT) },
                    leadingIcon = {
                        Icon(Icons.Default.LinearScale, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text("مسافة (نقطتان)") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tool_distance_chip")
                )
                FilterChip(
                    selected = state.activeTool == MeasureTool.CIRCLE_3PT,
                    onClick = { onSelectTool(MeasureTool.CIRCLE_3PT) },
                    leadingIcon = {
                        Icon(Icons.Default.RadioButtonUnchecked, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text("دائرة (3 نقاط)") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tool_circle_chip")
                )
                if (state.pendingPointsMm.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onUndoPoint,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("undo_point_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تراجع (${state.pendingPointsMm.size})")
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.Adjust,
                            contentDescription = null,
                            tint = if (state.isSnapToEdgeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                "التقاط الحواف الدقيق (Sub-Pixel)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "يحسّن الدقة من ±1.2 px إلى ±0.45 px تلقائياً",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = state.isSnapToEdgeEnabled,
                        onCheckedChange = onToggleSnap,
                        modifier = Modifier.testTag("subpixel_snap_switch")
                    )
                }
            }

            // Rectified Interactive Measurement Canvas (with pinch-zoom + pan)
            val rectified = state.rectifiedBitmap
            if (rectified != null) {
                val aspectRatio = rectified.width.toFloat() / rectified.height.toFloat().coerceAtLeast(1f)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.activeTool == MeasureTool.DISTANCE_2PT) {
                                "انقر نقطتين على الحافتين (يمكن التكبير بإصبعين)"
                            } else {
                                "انقر 3 نقاط على محيط الدائرة (يمكن التكبير بإصبعين)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (zoomScale > 1.01f) {
                            IconButton(
                                onClick = {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                },
                                modifier = Modifier.testTag("reset_zoom_button")
                            ) {
                                Icon(
                                    Icons.Default.RestartAlt,
                                    contentDescription = "إعادة ضبط التكبير",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspectRatio)
                            .clip(MaterialTheme.shapes.medium)
                            .clipToBounds()
                            .background(Color.Black)
                            .onSizeChanged { canvasSize = it }
                            .pointerInput(rectified) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (zoomScale * zoom).coerceIn(1f, 5f)
                                    val maxOffsetX = (canvasSize.width * (newScale - 1f)) / 2f
                                    val maxOffsetY = (canvasSize.height * (newScale - 1f)) / 2f
                                    zoomScale = newScale
                                    panOffset = if (newScale > 1f) {
                                        Offset(
                                            (panOffset.x + pan.x).coerceIn(-maxOffsetX, maxOffsetX),
                                            (panOffset.y + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                        )
                                    } else {
                                        Offset.Zero
                                    }
                                }
                            }
                            .pointerInput(rectified, state.pixelsPerMm, state.activeTool, zoomScale, panOffset) {
                                detectTapGestures { tapOffset ->
                                    if (size.width == 0 || size.height == 0) return@detectTapGestures
                                    // Map screen tap back through graphicsLayer transform (centered pivot)
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val unscaledX = (tapOffset.x - panOffset.x - cx) / zoomScale + cx
                                    val unscaledY = (tapOffset.y - panOffset.y - cy) / zoomScale + cy
                                    val normX = (unscaledX / size.width.toFloat()).coerceIn(0f, 1f)
                                    val normY = (unscaledY / size.height.toFloat()).coerceIn(0f, 1f)
                                    onTapPointMm(
                                        Point2D(
                                            x = (normX * rectified.width) / state.pixelsPerMm,
                                            y = (normY * rectified.height) / state.pixelsPerMm
                                        )
                                    )
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                        ) {
                            Image(
                                bitmap = rectified.asImageBitmap(),
                                contentDescription = "الصورة المصححة هندسياً",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.FillBounds
                            )
                            MeasurementOverlayCanvas(
                                rectifiedWidth = rectified.width,
                                rectifiedHeight = rectified.height,
                                pixelsPerMm = state.pixelsPerMm,
                                measurements = state.measurements,
                                pendingPointsMm = state.pendingPointsMm,
                                strokeScale = 1f / zoomScale
                            )
                        }
                    }

                    // M4 Actions: Detect Circles + Export DXF
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDetectCircles,
                            enabled = !state.isProcessing && state.activeQuality?.status != QualityStatus.REJECTED,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("detect_circles_button")
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("كشف الدوائر")
                        }

                        Button(
                            onClick = onExportDxf,
                            enabled = !state.isProcessing && state.measurements.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_dxf_button")
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تصدير DXF")
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_calibration_guide_1797757598597),
                            contentDescription = "دليل وضع القطعة فوق ورقة المعايرة",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium),
                            contentScale = ContentScale.Crop
                        )
                        Icon(
                            imageVector = Icons.Default.Straighten,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            "لا توجد صورة معايرة نشطة حالياً",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "التقط صورة لقطعة مسطحة فوق ورقة OM-A4-V2 من تبويب (التقاط) أو افتح مشروعاً محفوظاً من (السجل).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Measurement Readouts List
            if (state.measurements.isNotEmpty()) {
                Text(
                    "القياسات المعتمدة (${state.measurements.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                state.measurements.forEach { m ->
                    MeasurementResultCard(
                        result = m,
                        onDelete = { onDeleteMeasurement(m.id) }
                    )
                }
            }

            PrecisionStatusBanner(
                status = state.statusMessage,
                isBusy = state.isProcessing
            )
        }
    }
}

@Composable
private fun MeasurementOverlayCanvas(
    rectifiedWidth: Int,
    rectifiedHeight: Int,
    pixelsPerMm: Double,
    measurements: List<MeasurementResult>,
    pendingPointsMm: List<Point2D>,
    strokeScale: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val scaleX = size.width / rectifiedWidth.toFloat()
        val scaleY = size.height / rectifiedHeight.toFloat()

        fun Point2D.toCanvas(): Offset = Offset(
            (x * pixelsPerMm).toFloat() * scaleX,
            (y * pixelsPerMm).toFloat() * scaleY
        )

        // Auto Bounding Box Outline
        val drawnBboxKeys = HashSet<String>()
        measurements.filter {
            (it.kind == MeasurementKind.AUTO_BBOX_WIDTH || it.kind == MeasurementKind.AUTO_BBOX_HEIGHT) &&
                it.imagePointsMm.size == 4
        }.forEach { m ->
            val key = m.imagePointsMm.joinToString { "%.1f,%.1f".format(it.x, it.y) }
            if (drawnBboxKeys.add(key)) {
                val path = Path().apply {
                    val pts = m.imagePointsMm.map { it.toCanvas() }
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                drawPath(
                    path = path,
                    color = ReticleOutline.copy(alpha = 0.85f),
                    style = Stroke(
                        width = 3f * strokeScale,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f * strokeScale, 8f * strokeScale), 0f)
                    )
                )
            }
        }

        // 2-Point Distances
        measurements.filter {
            it.kind == MeasurementKind.DISTANCE_2PT && it.imagePointsMm.size == 2
        }.forEach { m ->
            val p1 = m.imagePointsMm[0].toCanvas()
            val p2 = m.imagePointsMm[1].toCanvas()
            drawLine(color = ReticleCyan, start = p1, end = p2, strokeWidth = 4f * strokeScale)
            drawCircle(color = ReticleCyan, radius = 8f * strokeScale, center = p1)
            drawCircle(color = ReticleCyan, radius = 8f * strokeScale, center = p2)
            drawCircle(color = Color.Black, radius = 3f * strokeScale, center = p1)
            drawCircle(color = Color.Black, radius = 3f * strokeScale, center = p2)
        }

        // Circles (3-point manual & 1-point auto Hough)
        measurements.filter { it.kind == MeasurementKind.CIRCLE_DIAMETER_3PT }.forEach { m ->
            if (m.imagePointsMm.size == 3) {
                val fit = UncertaintyEstimator.fitCircleFrom3Points(
                    m.imagePointsMm[0],
                    m.imagePointsMm[1],
                    m.imagePointsMm[2]
                )
                if (fit != null) {
                    val c = fit.center.toCanvas()
                    val rPx = (fit.radiusMm * pixelsPerMm).toFloat() * scaleX
                    drawCircle(
                        color = ReticleEmerald,
                        radius = rPx,
                        center = c,
                        style = Stroke(width = 4f * strokeScale)
                    )
                    drawCircle(color = ReticleEmerald, radius = 5f * strokeScale, center = c)
                }
                m.imagePointsMm.forEach { pt ->
                    drawCircle(color = ReticleEmerald, radius = 6f * strokeScale, center = pt.toCanvas())
                }
            } else if (m.imagePointsMm.size == 1) {
                val c = m.imagePointsMm[0].toCanvas()
                val rPx = ((m.nominalValueMm / 2.0) * pixelsPerMm).toFloat() * scaleX
                drawCircle(
                    color = ReticleEmerald,
                    radius = rPx,
                    center = c,
                    style = Stroke(width = 3.5f * strokeScale)
                )
                val cross = 8f * strokeScale
                drawLine(ReticleEmerald, Offset(c.x - cross, c.y), Offset(c.x + cross, c.y), strokeWidth = 2.5f * strokeScale)
                drawLine(ReticleEmerald, Offset(c.x, c.y - cross), Offset(c.x, c.y + cross), strokeWidth = 2.5f * strokeScale)
            }
        }

        // Pending Taps
        if (pendingPointsMm.size >= 2) {
            for (i in 0 until pendingPointsMm.size - 1) {
                drawLine(
                    color = ReticleAmber,
                    start = pendingPointsMm[i].toCanvas(),
                    end = pendingPointsMm[i + 1].toCanvas(),
                    strokeWidth = 3f * strokeScale,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * strokeScale, 6f * strokeScale), 0f)
                )
            }
        }
        pendingPointsMm.forEach { pt ->
            val p = pt.toCanvas()
            drawCircle(color = ReticleAmber, radius = 10f * strokeScale, center = p)
            drawCircle(color = Color.Black, radius = 4f * strokeScale, center = p)
        }
    }
}

@Composable
private fun MeasurementResultCard(
    result: MeasurementResult,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(result.label, style = MaterialTheme.typography.titleSmall)
                    if (result.snappedToEdge) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Default.FilterCenterFocus,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    "Sub-Px",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "${"%.2f".format(result.nominalValueMm)} ± ${"%.2f".format(result.expandedUncertaintyMm)} ${result.unit}",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = MonoMetricFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${result.confidenceLevel} • ${result.targetId} • مقياس ${"%.2f".format(result.verifiedScaleMm)} mm",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_measurement_${result.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "حذف القياس",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
