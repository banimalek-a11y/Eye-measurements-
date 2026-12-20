package com.example.calibration

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.objdetect.Dictionary
import org.opencv.objdetect.Objdetect
import java.io.File
import java.io.FileOutputStream

object CalibrationSheetPdfGenerator {

    private const val MM_TO_PT = 72.0f / 25.4f

    fun generateA4TargetPdf(outputFile: File): File {
        outputFile.parentFile?.mkdirs()

        val pageWidthPt = (CalibrationTargetSpec.PAGE_WIDTH_MM * MM_TO_PT).toInt()
        val pageHeightPt = (CalibrationTargetSpec.PAGE_HEIGHT_MM * MM_TO_PT).toInt()

        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, 1).create()
        val page = document.startPage(pageInfo)

        try {
            drawTargetOnCanvas(page.canvas)
            document.finishPage(page)
            FileOutputStream(outputFile).use { out ->
                document.writeTo(out)
            }
        } finally {
            document.close()
        }
        return outputFile
    }

    private fun drawTargetOnCanvas(canvas: Canvas) {
        canvas.save()
        canvas.scale(MM_TO_PT, MM_TO_PT)
        canvas.drawColor(Color.WHITE)

        val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 0.35f
        }
        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            style = Paint.Style.STROKE
            strokeWidth = 0.25f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 4.2f
            isFakeBoldText = true
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 2.6f
        }

        // Header
        canvas.drawText(
            "OpenMeasure AI — Target ${CalibrationTargetSpec.TARGET_ID}",
            12f,
            11.5f,
            titlePaint
        )
        canvas.drawText(
            "PRINT AT 100% SCALE (DO NOT FIT TO PAGE) — VERIFY 100.0 mm BAR BELOW",
            12f,
            16.5f,
            subtitlePaint
        )

        // 9x4 checkerboard strip (top-left) for M3 intrinsic camera calibration (8x3 inner corners)
        val cbStartX = 12f
        val cbStartY = 20f
        val sq = CalibrationTargetSpec.CHECKERBOARD_SQUARE_MM.toFloat()
        for (r in 0 until CalibrationTargetSpec.CHECKERBOARD_ROWS) {
            for (c in 0 until CalibrationTargetSpec.CHECKERBOARD_COLS) {
                if ((r + c) % 2 == 0) {
                    canvas.drawRect(
                        cbStartX + c * sq,
                        cbStartY + r * sq,
                        cbStartX + (c + 1) * sq,
                        cbStartY + (r + 1) * sq,
                        blackPaint
                    )
                }
            }
        }
        canvas.drawRect(
            cbStartX,
            cbStartY,
            cbStartX + CalibrationTargetSpec.CHECKERBOARD_COLS * sq,
            cbStartY + CalibrationTargetSpec.CHECKERBOARD_ROWS * sq,
            strokePaint
        )

        // 100.0 mm verification bar (top-right, cleanly spaced from checkerboard ending at x=66)
        val verifyX1 = 96f
        val verifyX2 = verifyX1 + CalibrationTargetSpec.VERIFICATION_SEGMENT_MM.toFloat()
        val verifyY = 32f
        canvas.drawLine(verifyX1, verifyY, verifyX2, verifyY, strokePaint)
        canvas.drawLine(verifyX1, verifyY - 4.5f, verifyX1, verifyY + 4.5f, strokePaint)
        canvas.drawLine(verifyX2, verifyY - 4.5f, verifyX2, verifyY + 4.5f, strokePaint)
        for (step in 10..90 step 10) {
            val tickH = if (step == 50) 3.2f else 1.8f
            canvas.drawLine(verifyX1 + step, verifyY - tickH, verifyX1 + step, verifyY + tickH, strokePaint)
        }
        canvas.drawText("100.0 mm PRINT VERIFICATION SEGMENT", verifyX1 + 14f, verifyY - 6f, subtitlePaint)
        canvas.drawText("0 mm", verifyX1 - 2.5f, verifyY + 8f, subtitlePaint)
        canvas.drawText("50 mm", verifyX1 + 46f, verifyY + 8f, subtitlePaint)
        canvas.drawText("100 mm", verifyX2 - 5f, verifyY + 8f, subtitlePaint)

        // Active workspace boundary guide
        val wsLeft = CalibrationTargetSpec.WORKSPACE_ORIGIN_PAGE_X_MM.toFloat()
        val wsTop = CalibrationTargetSpec.WORKSPACE_ORIGIN_PAGE_Y_MM.toFloat()
        val wsRight = wsLeft + CalibrationTargetSpec.WORKSPACE_WIDTH_MM.toFloat()
        val wsBottom = wsTop + CalibrationTargetSpec.WORKSPACE_HEIGHT_MM.toFloat()
        canvas.drawRect(wsLeft, wsTop, wsRight, wsBottom, guidePaint)

        // 4 ArUco markers at workspace corners
        val dictionary = Objdetect.getPredefinedDictionary(CalibrationTargetSpec.ARUCO_DICTIONARY_ID)
        for (id in CalibrationTargetSpec.REQUIRED_MARKER_IDS) {
            val corners = CalibrationTargetSpec.markerCornersWorkspaceMm(id)
            val topLeft = corners[0]
            val pageX = wsLeft + topLeft.x.toFloat()
            val pageY = wsTop + topLeft.y.toFloat()
            val size = CalibrationTargetSpec.MARKER_SIZE_MM.toFloat()

            val markerBitmap = renderMarkerBitmap(dictionary, id, 240)
            try {
                canvas.drawBitmap(
                    markerBitmap,
                    null,
                    RectF(pageX, pageY, pageX + size, pageY + size),
                    null
                )
            } finally {
                markerBitmap.recycle()
            }
            val labelY = if (id == 0 || id == 1) pageY + size + 3.2f else pageY - 1.2f
            canvas.drawText("ID:$id", pageX + 1f, labelY, subtitlePaint)
        }

        // Center placement crosshairs
        val centerX = (wsLeft + wsRight) / 2f
        val centerY = (wsTop + wsBottom) / 2f
        canvas.drawLine(centerX - 10f, centerY, centerX + 10f, centerY, guidePaint)
        canvas.drawLine(centerX, centerY - 10f, centerX, centerY + 10f, guidePaint)
        canvas.drawCircle(centerX, centerY, 2.5f, guidePaint)

        canvas.drawText(
            "PLACE PART FLAT INSIDE THIS CALIBRATED ZONE",
            centerX - 36f,
            wsBottom + 10f,
            subtitlePaint
        )
        canvas.drawText(
            "Target: ${CalibrationTargetSpec.TARGET_ID} | DICT_4X4_50 | 186.0 x 212.0 mm | 9x4 Checkerboard (6 mm)",
            12f,
            286f,
            subtitlePaint
        )

        canvas.restore()
    }

    private fun renderMarkerBitmap(
        dictionary: Dictionary,
        id: Int,
        sidePx: Int
    ): Bitmap {
        val mat = Mat()
        return try {
            dictionary.generateImageMarker(id, sidePx, mat, 1)
            Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888).also { bmp ->
                Utils.matToBitmap(mat, bmp)
            }
        } finally {
            mat.release()
        }
    }
}
