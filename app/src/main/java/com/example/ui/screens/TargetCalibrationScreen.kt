package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraEnhance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.calibration.IntrinsicCalibrator
import com.example.metrology.UncertaintyEstimator
import com.example.ui.OpenMeasureUiState
import com.example.ui.components.MetricStatTile
import com.example.ui.components.PrecisionStatusBanner
import com.example.ui.theme.MonoMetricFontFamily
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusWarning

@Composable
fun TargetCalibrationScreen(
    state: OpenMeasureUiState,
    onGeneratePdf: () -> Unit,
    onVerifyScale: (Double?) -> Unit,
    onAddCalibrationSample: () -> Unit,
    onSolveIntrinsics: () -> Unit,
    onClearIntrinsics: () -> Unit
) {
    var inputMm by remember(state.printVerification.measuredSegmentMm) {
        mutableStateOf(state.printVerification.measuredSegmentMm?.toString() ?: "100.0")
    }
    val parsedInput = inputMm.toDoubleOrNull()
    val inTolerance = parsedInput != null &&
        parsedInput >= UncertaintyEstimator.MIN_VALID_SEGMENT_MM &&
        parsedInput <= UncertaintyEstimator.MAX_VALID_SEGMENT_MM

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Blueprint Visual Header
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_calibration_guide_1797757598597),
                        contentDescription = "رسم توضيحي لورقة المعايرة",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp)
                            .clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop
                    )
                    Text(
                        "ورقة المعايرة ${state.printVerification.targetId}",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        "تحتوي على 4 علامات ArUco، شبكة شطرنج 9×4 لمعايرة العدسة، ومقطع تحقق بطول 100.0 مم.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Step 1: Generate A4 PDF
            StepCard(
                stepNumber = "1",
                title = "إنشاء وطباعة ورقة A4",
                subtitle = "اطبع الملف بنسبة 100% (Actual Size) ولا تستخدم خيار Fit to Page."
            ) {
                Button(
                    onClick = onGeneratePdf,
                    enabled = !state.isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("generate_pdf_button")
                ) {
                    Icon(Icons.Default.Print, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("إنشاء وفتح ملف المعايرة (PDF)")
                }
            }

            // Step 2: Physical 100 mm Print Verification
            StepCard(
                stepNumber = "2",
                title = "التحقق الفيزيائي من مقياس الطباعة",
                subtitle = "قس مقطع التحقق (100.0 mm) أعلى الورقة بمسطرة أو قدمة (Caliper) وأدخل القيمة:"
            ) {
                OutlinedTextField(
                    value = inputMm,
                    onValueChange = { inputMm = it },
                    label = { Text("الطول المقاس بالمليمتر (مم)") },
                    supportingText = {
                        Text(
                            if (inTolerance) "ضمن الحدود المسموحة (97.0 – 103.0 مم)"
                            else "يجب أن يكون بين 97.0 و 103.0 مم",
                            color = if (inTolerance) StatusPass else StatusWarning
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("verify_scale_input")
                )
                Button(
                    onClick = { onVerifyScale(parsedInput) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("verify_scale_button")
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("اعتماد مقياس الطباعة")
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = if (state.printVerification.isVerified) {
                        StatusPass.copy(alpha = 0.14f)
                    } else {
                        StatusWarning.copy(alpha = 0.14f)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (state.printVerification.isVerified) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (state.printVerification.isVerified) StatusPass else StatusWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (state.printVerification.isVerified) {
                                "موثّق — معامل التصحيح: ${"%.4f".format(state.printVerification.scaleFactor)}"
                            } else {
                                state.printVerification.failureReason ?: "غير موثّق بعد"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // Step 3: M3 Intrinsic Camera Calibration
            StepCard(
                stepNumber = "3",
                title = "معايرة تشوه العدسة (اختياري • دقة أعلى)",
                subtitle = "أضف ${IntrinsicCalibrator.MIN_REQUIRED_VIEWS} لقطات أو أكثر لرقعة الشطرنج (9×4) من زوايا ميل مختلفة لحساب مصفوفة الكاميرا محلياً."
            ) {
                val sampleCount = state.calibrationSamples.size
                val progress = (sampleCount.toFloat() / IntrinsicCalibrator.MIN_REQUIRED_VIEWS.toFloat()).coerceIn(0f, 1f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "اللقطات المقبولة",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "$sampleCount / ${IntrinsicCalibrator.MIN_REQUIRED_VIEWS}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoMetricFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )

                if (state.calibrationSamples.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(state.calibrationSamples) { idx, obs ->
                            Box(
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(MaterialTheme.shapes.small)
                            ) {
                                Image(
                                    bitmap = obs.previewBitmap.asImageBitmap(),
                                    contentDescription = "عينة معايرة #${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp),
                                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        "#${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAddCalibrationSample,
                        enabled = !state.isProcessing,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("add_calibration_sample_button")
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إضافة لقطة")
                    }
                    Button(
                        onClick = onSolveIntrinsics,
                        enabled = !state.isProcessing && sampleCount >= IntrinsicCalibrator.MIN_REQUIRED_VIEWS,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("solve_intrinsics_button")
                    ) {
                        Icon(Icons.Default.CameraEnhance, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حساب وحفظ")
                    }
                }

                state.intrinsicProfile?.let { profile ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = StatusPass.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, StatusPass.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "ملف معايرة العدسة النشط (${profile.deviceModel})",
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusPass
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricStatTile(
                                    label = "خطأ الإسقاط",
                                    value = "${"%.2f".format(profile.reprojectionErrorPx)} px",
                                    modifier = Modifier.weight(1f),
                                    accent = StatusPass
                                )
                                MetricStatTile(
                                    label = "العينات",
                                    value = "${profile.sampleCount}",
                                    modifier = Modifier.weight(0.7f),
                                    accent = MaterialTheme.colorScheme.primary
                                )
                                MetricStatTile(
                                    label = "fx / fy",
                                    value = "${"%.0f".format(profile.cameraMatrix3x3[0])}",
                                    modifier = Modifier.weight(1f),
                                    accent = MaterialTheme.colorScheme.primary
                                )
                            }
                            OutlinedButton(
                                onClick = onClearIntrinsics,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("clear_intrinsics_button")
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("مسح ملف المعايرة")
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
private fun StepCard(
    stepNumber: String,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stepNumber,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}
