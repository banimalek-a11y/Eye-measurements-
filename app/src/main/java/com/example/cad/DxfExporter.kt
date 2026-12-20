package com.example.cad

import com.example.calibration.CalibrationTargetSpec
import com.example.metrology.MeasurementKind
import com.example.metrology.MeasurementResult
import com.example.metrology.Point2D
import com.example.metrology.UncertaintyEstimator
import java.io.File
import java.util.Locale

/**
 * Generates an ASCII R12 (AC1009) DXF file in Millimeters ($INSUNITS = 4)
 * compatible with LibreCAD, AutoCAD, QCAD, Fusion 360, and Onshape.
 */
object DxfExporter {

    fun exportMeasurementsToDxf(
        outputFile: File,
        measurements: List<MeasurementResult>,
        workspaceHeightMm: Double = CalibrationTargetSpec.WORKSPACE_HEIGHT_MM
    ): File {
        outputFile.parentFile?.mkdirs()

        val sb = StringBuilder()
        // HEADER section
        sb.appendLine("0\nSECTION\n2\nHEADER")
        sb.appendLine("9\n\$ACADVER\n1\nAC1009")
        sb.appendLine("9\n\$INSUNITS\n70\n4") // 4 = Millimeters
        sb.appendLine("0\nENDSEC")

        // TABLES / LAYER definitions
        sb.appendLine("0\nSECTION\n2\nTABLES")
        sb.appendLine("0\nTABLE\n2\nLAYER\n70\n4")
        appendLayer(sb, "MEASUREMENTS_2PT", color = 4) // Cyan
        appendLayer(sb, "HOLES_CIRCLES", color = 3)    // Green
        appendLayer(sb, "PART_OUTLINE", color = 7)     // White/Black
        appendLayer(sb, "ANNOTATIONS", color = 2)      // Yellow
        sb.appendLine("0\nENDTAB\n0\nENDSEC")

        // ENTITIES section
        sb.appendLine("0\nSECTION\n2\nENTITIES")

        val emittedBboxOutline = HashSet<String>()

        for (m in measurements) {
            when (m.kind) {
                MeasurementKind.DISTANCE_2PT -> {
                    if (m.imagePointsMm.size >= 2) {
                        val p1 = toCad(m.imagePointsMm[0], workspaceHeightMm)
                        val p2 = toCad(m.imagePointsMm[1], workspaceHeightMm)
                        appendLine(sb, "MEASUREMENTS_2PT", p1, p2)
                        val mid = Point2D((p1.x + p2.x) / 2.0, (p1.y + p2.y) / 2.0 + 2.0)
                        appendText(
                            sb,
                            "ANNOTATIONS",
                            mid,
                            "${fmt(m.nominalValueMm)} +- ${fmt(m.expandedUncertaintyMm)} mm"
                        )
                    }
                }

                MeasurementKind.CIRCLE_DIAMETER_3PT -> {
                    if (m.imagePointsMm.size >= 3) {
                        val fit = UncertaintyEstimator.fitCircleFrom3Points(
                            m.imagePointsMm[0],
                            m.imagePointsMm[1],
                            m.imagePointsMm[2]
                        )
                        if (fit != null) {
                            val cCad = toCad(fit.center, workspaceHeightMm)
                            appendCircle(sb, "HOLES_CIRCLES", cCad, fit.radiusMm)
                            appendText(
                                sb,
                                "ANNOTATIONS",
                                Point2D(cCad.x + fit.radiusMm + 2.0, cCad.y),
                                "D=${fmt(fit.diameterMm)} +- ${fmt(m.expandedUncertaintyMm)} mm"
                            )
                        }
                    } else if (m.imagePointsMm.size == 1) {
                        val cCad = toCad(m.imagePointsMm[0], workspaceHeightMm)
                        val r = m.nominalValueMm / 2.0
                        appendCircle(sb, "HOLES_CIRCLES", cCad, r)
                        appendText(
                            sb,
                            "ANNOTATIONS",
                            Point2D(cCad.x + r + 2.0, cCad.y),
                            "D=${fmt(m.nominalValueMm)} +- ${fmt(m.expandedUncertaintyMm)} mm"
                        )
                    }
                }

                MeasurementKind.AUTO_BBOX_WIDTH, MeasurementKind.AUTO_BBOX_HEIGHT -> {
                    if (m.imagePointsMm.size == 4) {
                        val key = m.imagePointsMm.joinToString { "${fmt(it.x)},${fmt(it.y)}" }
                        if (emittedBboxOutline.add(key)) {
                            val cadPts = m.imagePointsMm.map { toCad(it, workspaceHeightMm) }
                            for (i in 0 until 4) {
                                appendLine(sb, "PART_OUTLINE", cadPts[i], cadPts[(i + 1) % 4])
                            }
                        }
                    }
                }
            }
        }

        sb.appendLine("0\nENDSEC")
        sb.appendLine("0\nEOF")

        outputFile.writeText(sb.toString())
        return outputFile
    }

    private fun toCad(pt: Point2D, workspaceHeightMm: Double): Point2D =
        Point2D(pt.x, workspaceHeightMm - pt.y)

    private fun appendLayer(sb: StringBuilder, name: String, color: Int) {
        sb.appendLine("0\nLAYER\n2\n$name\n70\n0\n62\n$color\n6\nCONTINUOUS")
    }

    private fun appendLine(sb: StringBuilder, layer: String, a: Point2D, b: Point2D) {
        sb.appendLine("0\nLINE\n8\n$layer")
        sb.appendLine("10\n${fmt(a.x)}\n20\n${fmt(a.y)}\n30\n0.0")
        sb.appendLine("11\n${fmt(b.x)}\n21\n${fmt(b.y)}\n31\n0.0")
    }

    private fun appendCircle(sb: StringBuilder, layer: String, center: Point2D, radius: Double) {
        sb.appendLine("0\nCIRCLE\n8\n$layer")
        sb.appendLine("10\n${fmt(center.x)}\n20\n${fmt(center.y)}\n30\n0.0")
        sb.appendLine("40\n${fmt(radius)}")
    }

    private fun appendText(sb: StringBuilder, layer: String, pos: Point2D, text: String) {
        sb.appendLine("0\nTEXT\n8\n$layer")
        sb.appendLine("10\n${fmt(pos.x)}\n20\n${fmt(pos.y)}\n30\n0.0")
        sb.appendLine("40\n3.0")
        sb.appendLine("1\n$text")
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.4f", v)
}
