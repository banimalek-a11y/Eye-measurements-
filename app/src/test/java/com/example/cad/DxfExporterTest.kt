package com.example.cad

import com.example.metrology.CameraMetadata
import com.example.metrology.MeasurementKind
import com.example.metrology.MeasurementResult
import com.example.metrology.Point2D
import com.example.metrology.QualityStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DxfExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportsMillimeterDxfWithLineCircleAndOutlineEntities() {
        val outFile = tempFolder.newFile("part.dxf")
        val meta = CameraMetadata("TestPhone", 1860, 2120, 10.0, lensUndistorted = true)
        val measurements = listOf(
            MeasurementResult(
                id = "m1",
                kind = MeasurementKind.DISTANCE_2PT,
                label = "Edge",
                nominalValueMm = 40.0,
                expandedUncertaintyMm = 0.28,
                qualityStatus = QualityStatus.PASS,
                targetId = "OM-A4-V2",
                verifiedScaleMm = 100.0,
                cameraMetadata = meta,
                imageIds = listOf("proj1"),
                snappedToEdge = true,
                warnings = emptyList(),
                failedChecks = emptyList(),
                imagePointsMm = listOf(Point2D(20.0, 50.0), Point2D(60.0, 50.0)),
                createdAtEpochMs = 0L
            ),
            MeasurementResult(
                id = "m2",
                kind = MeasurementKind.CIRCLE_DIAMETER_3PT,
                label = "Hole",
                nominalValueMm = 12.0,
                expandedUncertaintyMm = 0.25,
                qualityStatus = QualityStatus.PASS,
                targetId = "OM-A4-V2",
                verifiedScaleMm = 100.0,
                cameraMetadata = meta,
                imageIds = listOf("proj1"),
                snappedToEdge = true,
                warnings = emptyList(),
                failedChecks = emptyList(),
                imagePointsMm = listOf(Point2D(40.0, 80.0)),
                createdAtEpochMs = 0L
            ),
            MeasurementResult(
                id = "m3",
                kind = MeasurementKind.AUTO_BBOX_WIDTH,
                label = "Auto Width",
                nominalValueMm = 50.0,
                expandedUncertaintyMm = 0.45,
                qualityStatus = QualityStatus.PASS,
                targetId = "OM-A4-V2",
                verifiedScaleMm = 100.0,
                cameraMetadata = meta,
                imageIds = listOf("proj1"),
                warnings = emptyList(),
                failedChecks = emptyList(),
                imagePointsMm = listOf(
                    Point2D(30.0, 30.0),
                    Point2D(80.0, 30.0),
                    Point2D(80.0, 90.0),
                    Point2D(30.0, 90.0)
                ),
                createdAtEpochMs = 0L
            )
        )

        DxfExporter.exportMeasurementsToDxf(outFile, measurements, workspaceHeightMm = 212.0)
        val text = outFile.readText()

        assertTrue(text.contains("\$INSUNITS\n70\n4"))
        assertTrue(text.contains("LINE\n8\nMEASUREMENTS_2PT"))
        assertTrue(text.contains("CIRCLE\n8\nHOLES_CIRCLES"))
        assertTrue(text.contains("LINE\n8\nPART_OUTLINE"))
        assertTrue(text.contains("D=12.0000 +- 0.2500 mm"))
    }
}
