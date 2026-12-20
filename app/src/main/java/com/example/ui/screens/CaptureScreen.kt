package com.example.ui.screens

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.capture.CameraCaptureManager
import com.example.storage.ProjectStorage
import com.example.ui.OpenMeasureUiState
import com.example.ui.components.PrecisionStatusBanner
import com.example.ui.theme.ReticleAmber
import com.example.ui.theme.ReticleCyan
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusRejected

@Composable
fun CaptureScreen(
    state: OpenMeasureUiState,
    hasCamera: Boolean,
    storage: ProjectStorage,
    onRequestCamera: () -> Unit,
    onPickImage: () -> Unit,
    onGoToTarget: () -> Unit,
    onCaptureStarted: () -> Unit,
    onCaptured: (android.net.Uri) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    var capture by remember { mutableStateOf<ImageCapture?>(null) }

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
                .widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Engine & Calibration Readiness Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusIndicatorChip(
                    icon = Icons.Default.Memory,
                    label = if (state.openCvReady) "OpenCV جاهز" else "OpenCV غير مهيأ",
                    color = if (state.openCvReady) StatusPass else StatusRejected,
                    modifier = Modifier.weight(1f)
                )
                StatusIndicatorChip(
                    icon = if (state.printVerification.isVerified) Icons.Default.CheckCircle else Icons.Default.Warning,
                    label = if (state.printVerification.isVerified) {
                        "المقياس موثّق (${"%.1f".format(state.printVerification.measuredSegmentMm)} مم)"
                    } else {
                        "يتطلب توثيق 100 مم"
                    },
                    color = if (state.printVerification.isVerified) StatusPass else ReticleAmber,
                    modifier = Modifier.weight(1.3f),
                    onClick = if (!state.printVerification.isVerified) onGoToTarget else null
                )
            }

            // Camera Viewfinder with Precision Corner Reticle Overlay
            if (hasCamera) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(390.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(Color.Black)
                ) {
                    CameraPanel(
                        onReady = { capture = it },
                        onError = onError,
                        modifier = Modifier.fillMaxSize()
                    )
                    CalibrationReticleOverlay(
                        isVerified = state.printVerification.isVerified,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Subtle top instruction pill over camera feed
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "أبقِ الهاتف عمودياً وأظهر العلامات الأربع داخل الإطار",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    // Lens profile badge inside bottom of viewfinder
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (state.intrinsicProfile != null) {
                                "تصحيح العدسة: مفعّل (${"%.2f".format(state.intrinsicProfile.reprojectionErrorPx)} px)"
                            } else {
                                "تصحيح العدسة: غير معاير"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.intrinsicProfile != null) StatusPass else ReticleAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        modifier = Modifier
                            .weight(1.35f)
                            .heightIn(min = 52.dp)
                            .testTag("capture_calibrate_button"),
                        enabled = capture != null && !state.isCapturing && !state.isProcessing,
                        onClick = {
                            val imageCapture = capture ?: return@Button
                            onCaptureStarted()
                            CameraCaptureManager.capturePhoto(
                                context = context,
                                imageCapture = imageCapture,
                                storage = storage,
                                onCaptured = onCaptured,
                                onError = onError
                            )
                        }
                    ) {
                        if (state.isCapturing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("جارٍ الالتقاط...")
                        } else {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("التقاط ومعايرة", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("pick_gallery_button"),
                        onClick = onPickImage,
                        enabled = !state.isProcessing
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("صورة محفوظة")
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "يلزم إذن الكاميرا لالتقاط صور المعايرة",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "يمكنك منح إذن الكاميرا أو اختيار صورة محفوظة مباشرة من الجهاز دون أي أذونات تخزين.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = onRequestCamera,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("request_camera_button")
                            ) {
                                Text("السماح بالكاميرا")
                            }
                            OutlinedButton(
                                onClick = onPickImage,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("pick_gallery_fallback_button")
                            ) {
                                Text("اختيار صورة")
                            }
                        }
                    }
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
private fun StatusIndicatorChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.small,
            color = color.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
            content = content
        )
    } else {
        Surface(
            modifier = modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.small,
            color = color.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
            content = content
        )
    }
}

@Composable
private fun CalibrationReticleOverlay(
    isVerified: Boolean,
    modifier: Modifier = Modifier
) {
    val bracketColor = if (isVerified) ReticleCyan else ReticleAmber
    Canvas(modifier = modifier) {
        val marginX = size.width * 0.10f
        val marginY = size.height * 0.13f
        val left = marginX
        val top = marginY
        val right = size.width - marginX
        val bottom = size.height - marginY
        val cornerLen = size.minDimension * 0.085f
        val stroke = 4.5f

        // Subtle outer dashed frame
        drawRect(
            color = bracketColor.copy(alpha = 0.32f),
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            )
        )

        // 4 crisp corner alignment brackets matching ArUco corners
        val corners = listOf(
            Triple(Offset(left, top), Offset(left + cornerLen, top), Offset(left, top + cornerLen)),
            Triple(Offset(right, top), Offset(right - cornerLen, top), Offset(right, top + cornerLen)),
            Triple(Offset(right, bottom), Offset(right - cornerLen, bottom), Offset(right, bottom - cornerLen)),
            Triple(Offset(left, bottom), Offset(left + cornerLen, bottom), Offset(left, bottom - cornerLen))
        )
        corners.forEach { (origin, hEnd, vEnd) ->
            drawLine(bracketColor, origin, hEnd, strokeWidth = stroke)
            drawLine(bracketColor, origin, vEnd, strokeWidth = stroke)
        }

        // Center crosshair
        val cx = size.width / 2f
        val cy = size.height / 2f
        val ch = 16f
        drawLine(bracketColor.copy(alpha = 0.65f), Offset(cx - ch, cy), Offset(cx + ch, cy), strokeWidth = 2f)
        drawLine(bracketColor.copy(alpha = 0.65f), Offset(cx, cy - ch), Offset(cx, cy + ch), strokeWidth = 2f)
        drawCircle(bracketColor.copy(alpha = 0.5f), radius = 5f, center = Offset(cx, cy))
    }
}

@Composable
private fun CameraPanel(
    onReady: (ImageCapture) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                try {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageCapture
                    )
                    onReady(imageCapture)
                } catch (e: Exception) {
                    onError("تعذر تشغيل الكاميرا: ${e.message}")
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}
