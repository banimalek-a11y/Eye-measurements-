package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.storage.ProjectStorage
import com.example.ui.OpenMeasureViewModel
import com.example.ui.components.openPdfOffline
import com.example.ui.components.shareDxfOffline
import com.example.ui.screens.CaptureScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MeasureScreen
import com.example.ui.screens.TargetCalibrationScreen
import com.example.ui.theme.OpenMeasureTheme

private enum class AppTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CAPTURE(R.string.tab_capture, Icons.Filled.CameraAlt, Icons.Outlined.CameraAlt, "nav_capture"),
    MEASURE(R.string.tab_measure, Icons.Filled.Straighten, Icons.Outlined.Straighten, "nav_measure"),
    TARGET(R.string.tab_target, Icons.Filled.Print, Icons.Outlined.Print, "nav_target"),
    HISTORY(R.string.tab_history, Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen, "nav_history")
}

class MainActivity : ComponentActivity() {
    private val viewModel: OpenMeasureViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OpenMeasureTheme {
                OpenMeasureRoot(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenMeasureRoot(viewModel: OpenMeasureViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val storage = remember(context) { ProjectStorage(context) }

    var activeTab by remember { mutableStateOf(AppTab.CAPTURE) }
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasCamera = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    // Zero-permission Android Photo Picker for measurement image selection
    val measurePhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            activeTab = AppTab.MEASURE
            viewModel.processImageUri(uri)
        }
    }

    // Zero-permission Android Photo Picker for M3 checkerboard calibration samples
    val calibrationPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addCalibrationSampleFromUri(uri)
        }
    }

    LaunchedEffect(Unit) {
        val perms = buildList {
            if (!hasCamera) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Straighten,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "• ${stringResource(R.string.brand_subtitle)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val title = stringResource(tab.titleRes)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    modifier = Modifier.testTag(tab.testTag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = title
                                        )
                                    },
                                    label = { Text(title, maxLines = 1) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val title = stringResource(tab.titleRes)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    modifier = Modifier.testTag(tab.testTag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = title
                                        )
                                    },
                                    label = { Text(title, maxLines = 1) }
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Crossfade(
                            targetState = activeTab,
                            animationSpec = tween(durationMillis = 220),
                            label = "tab_crossfade"
                        ) { tab ->
                            when (tab) {
                                AppTab.CAPTURE -> CaptureScreen(
                                    state = state,
                                    hasCamera = hasCamera,
                                    storage = storage,
                                    onRequestCamera = {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                    },
                                    onPickImage = {
                                        measurePhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onGoToTarget = { activeTab = AppTab.TARGET },
                                    onCaptureStarted = { viewModel.setCapturing(true) },
                                    onCaptured = { uri ->
                                        activeTab = AppTab.MEASURE
                                        viewModel.processImageUri(uri)
                                    },
                                    onError = { msg ->
                                        viewModel.setCapturing(false)
                                        viewModel.updateStatus(msg)
                                    }
                                )

                                AppTab.MEASURE -> MeasureScreen(
                                    state = state,
                                    onSelectTool = viewModel::selectTool,
                                    onToggleSnap = viewModel::toggleSnapToEdge,
                                    onTapPointMm = viewModel::addTapPointMm,
                                    onUndoPoint = viewModel::undoLastPendingPoint,
                                    onDeleteMeasurement = viewModel::deleteMeasurement,
                                    onDetectCircles = viewModel::detectCirclesAutomatically,
                                    onExportDxf = {
                                        viewModel.exportActiveProjectDxf { file ->
                                            shareDxfOffline(context, file, viewModel::updateStatus)
                                        }
                                    },
                                    onGoToTarget = { activeTab = AppTab.TARGET }
                                )

                                AppTab.TARGET -> TargetCalibrationScreen(
                                    state = state,
                                    onGeneratePdf = {
                                        viewModel.generateCalibrationPdf { file ->
                                            openPdfOffline(context, file, viewModel::updateStatus)
                                        }
                                    },
                                    onVerifyScale = viewModel::verifyPrintedScale,
                                    onAddCalibrationSample = {
                                        calibrationPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onSolveIntrinsics = viewModel::solveAndSaveIntrinsics,
                                    onClearIntrinsics = viewModel::clearIntrinsics
                                )

                                AppTab.HISTORY -> HistoryScreen(
                                    state = state,
                                    onOpenProject = { projectId ->
                                        viewModel.openSavedProject(projectId) {
                                            activeTab = AppTab.MEASURE
                                        }
                                    },
                                    onExportProjectDxf = { projectId ->
                                        viewModel.exportProjectDxfById(projectId) { file ->
                                            shareDxfOffline(context, file, viewModel::updateStatus)
                                        }
                                    },
                                    onDeleteProject = viewModel::deleteSavedProject
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
