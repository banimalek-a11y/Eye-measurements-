package com.example.calibration

import com.example.metrology.Point2D
import org.opencv.objdetect.Objdetect

/**
 * Physical geometry of the OpenMeasure A4 planar target (OM-A4-V2).
 * Coordinate origin (0, 0) is the Top-Left corner of the rectified active measurement workspace.
 */
object CalibrationTargetSpec {
    const val TARGET_ID = "OM-A4-V2"
    const val ARUCO_DICTIONARY_ID = Objdetect.DICT_4X4_50

    // A4 physical sheet dimensions in mm
    const val PAGE_WIDTH_MM = 210.0
    const val PAGE_HEIGHT_MM = 297.0

    // 4 corner ArUco markers enclosing the active planar workspace
    const val MARKER_SIZE_MM = 22.0
    const val MARKER_MARGIN_X_MM = 12.0
    const val MARKER_TOP_Y_MM = 48.0
    const val MARKER_BOTTOM_Y_MM = 238.0

    // Active rectified workspace spans outer marker envelope
    const val WORKSPACE_ORIGIN_PAGE_X_MM = MARKER_MARGIN_X_MM
    const val WORKSPACE_ORIGIN_PAGE_Y_MM = MARKER_TOP_Y_MM
    const val WORKSPACE_WIDTH_MM = PAGE_WIDTH_MM - 2.0 * MARKER_MARGIN_X_MM // 186.0 mm
    const val WORKSPACE_HEIGHT_MM = (MARKER_BOTTOM_Y_MM + MARKER_SIZE_MM) - MARKER_TOP_Y_MM // 212.0 mm

    // Output rectified image resolution (bounded memory: ~1860 x 2120 px)
    const val RECTIFIED_PX_PER_MM = 10.0

    // 100 mm verification bar
    const val VERIFICATION_SEGMENT_MM = 100.0

    // 9x4 squares -> 8x3 internal corners (detectable by findChessboardCornersSB)
    const val CHECKERBOARD_COLS = 9
    const val CHECKERBOARD_ROWS = 4
    const val CHECKERBOARD_INNER_COLS = CHECKERBOARD_COLS - 1 // 8
    const val CHECKERBOARD_INNER_ROWS = CHECKERBOARD_ROWS - 1 // 3
    const val CHECKERBOARD_SQUARE_MM = 6.0

    val REQUIRED_MARKER_IDS = listOf(0, 1, 2, 3)

    /**
     * Exact physical coordinates (in workspace mm) of the 4 corners [TL, TR, BR, BL]
     * for each of the 4 ArUco markers (IDs 0, 1, 2, 3).
     * Order matches OpenCV's ArucoDetector.detectMarkers corner ordering.
     */
    fun markerCornersWorkspaceMm(markerId: Int): List<Point2D> {
        val xLeft = 0.0
        val xRight = WORKSPACE_WIDTH_MM - MARKER_SIZE_MM
        val yTop = 0.0
        val yBottom = WORKSPACE_HEIGHT_MM - MARKER_SIZE_MM

        val (ox, oy) = when (markerId) {
            0 -> xLeft to yTop      // Top-Left
            1 -> xRight to yTop     // Top-Right
            2 -> xRight to yBottom  // Bottom-Right
            3 -> xLeft to yBottom   // Bottom-Left
            else -> error("Unsupported marker ID: $markerId")
        }
        return listOf(
            Point2D(ox, oy),
            Point2D(ox + MARKER_SIZE_MM, oy),
            Point2D(ox + MARKER_SIZE_MM, oy + MARKER_SIZE_MM),
            Point2D(ox, oy + MARKER_SIZE_MM)
        )
    }
}
