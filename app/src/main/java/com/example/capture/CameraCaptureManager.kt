package com.example.capture

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.core.content.ContextCompat
import com.example.storage.ProjectStorage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object CameraCaptureManager {

    fun capturePhoto(
        context: Context,
        imageCapture: ImageCapture,
        storage: ProjectStorage,
        onCaptured: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val fileName = "OpenMeasure_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis()) + ".jpg"

        var legacyFile: File? = null
        val outputOptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/OpenMeasureAI")
            }
            ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ).build()
        } else {
            val destFile = storage.legacyCaptureFile(fileName)
            legacyFile = destFile
            ImageCapture.OutputFileOptions.Builder(destFile).build()
        }

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    val savedUri = results.savedUri ?: legacyFile?.let { file ->
                        storage.notifyMediaScanner(file)
                        Uri.fromFile(file)
                    }
                    if (savedUri != null) {
                        onCaptured(savedUri)
                    } else {
                        onError("تم الالتقاط لكن تعذر تحديد مسار الصورة المحفوظة.")
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception.message ?: "خطأ غير معروف أثناء حفظ الصورة")
                }
            }
        )
    }
}
