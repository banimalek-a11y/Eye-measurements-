package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.metrology.QualityStatus
import com.example.ui.theme.MonoMetricFontFamily
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusPassContainerDark
import com.example.ui.theme.StatusPassContainerLight
import com.example.ui.theme.StatusPassLight
import com.example.ui.theme.StatusRejected
import com.example.ui.theme.StatusRejectedContainerDark
import com.example.ui.theme.StatusRejectedContainerLight
import com.example.ui.theme.StatusRejectedLight
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainerDark
import com.example.ui.theme.StatusWarningContainerLight
import com.example.ui.theme.StatusWarningLight
import java.io.File

@Composable
fun QualityBadgePill(
    status: QualityStatus,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val (bg, fg, icon, label) = when (status) {
        QualityStatus.PASS -> Quad(
            if (isDark) StatusPassContainerDark else StatusPassContainerLight,
            if (isDark) StatusPass else StatusPassLight,
            Icons.Default.CheckCircle,
            "مقبول • PASS"
        )
        QualityStatus.WARNING -> Quad(
            if (isDark) StatusWarningContainerDark else StatusWarningContainerLight,
            if (isDark) StatusWarning else StatusWarningLight,
            Icons.Default.Warning,
            "تحذير • WARN"
        )
        QualityStatus.REJECTED -> Quad(
            if (isDark) StatusRejectedContainerDark else StatusRejectedContainerLight,
            if (isDark) StatusRejected else StatusRejectedLight,
            Icons.Default.Error,
            "مرفوض • REJECT"
        )
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun MetricStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontFamily = MonoMetricFontFamily,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun PrecisionStatusBanner(
    status: String,
    isBusy: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isBusy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stringResource(R.string.privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun openPdfOffline(context: Context, pdfFile: File, onError: (String) -> Unit) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        pdfFile
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "فتح أو طباعة ورقة المعايرة"))
    }.onFailure {
        onError("لا يوجد تطبيق مثبت لعرض ملفات PDF. الملف محفوظ داخل التطبيق باسم ${pdfFile.name}.")
    }
}

fun shareDxfOffline(context: Context, dxfFile: File, onError: (String) -> Unit) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        dxfFile
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/dxf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "مشاركة أو فتح ملف DXF"))
    }.onFailure {
        onError("تعذر فتح نافذة مشاركة ملف DXF.")
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
