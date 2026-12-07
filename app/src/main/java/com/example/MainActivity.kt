package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.StringsAr
import com.example.ui.StringsEn
import com.example.ui.screens.CalibrationStyleScreen
import com.example.ui.screens.ControlHubScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.theme.PoolVisionTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent { PoolVisionRoot() }
  }
}

@Composable
fun PoolVisionRoot(viewModel: PoolVisionViewModel = viewModel()) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val isArabic = state.settings.languageCode == "ar"
  val strings = if (isArabic) StringsAr else StringsEn

  val mediaProjectionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      val data = result.data
      if (result.resultCode == Activity.RESULT_OK && data != null) {
        viewModel.startCaptureAndOverlay(result.resultCode, data)
      }
    }

  val overlayPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      viewModel.refreshPermissions()
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) {
      viewModel.refreshPermissions()
    }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
      if (uri != null) {
        viewModel.analyzeUriScreenshot(uri)
      }
    }

  val launchOverlayPermission = {
    val intent =
      Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
      )
    overlayPermissionLauncher.launch(intent)
  }

  val launchNotificationPermission = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  val handleStartStop = {
    if (state.isCapturing) {
      viewModel.stopCaptureAndOverlay()
    } else {
      viewModel.refreshPermissions()
      if (!Settings.canDrawOverlays(context)) {
        launchOverlayPermission()
      } else {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
      }
    }
  }

  BackHandler(enabled = state.selectedTab != PoolTab.CONTROL) {
    viewModel.selectTab(PoolTab.CONTROL)
  }

  PoolVisionTheme(isArabic = isArabic) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useNavRail = maxWidth >= 600.dp

      Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
          if (!useNavRail) {
            NavigationBar {
              NavigationBarItem(
                selected = state.selectedTab == PoolTab.CONTROL,
                onClick = { viewModel.selectTab(PoolTab.CONTROL) },
                icon = { Icon(Icons.Default.CenterFocusStrong, contentDescription = strings.tabControl) },
                label = { Text(strings.tabControl) },
                modifier = Modifier.testTag("nav_tab_control"),
              )
              NavigationBarItem(
                selected = state.selectedTab == PoolTab.CALIBRATION,
                onClick = { viewModel.selectTab(PoolTab.CALIBRATION) },
                icon = { Icon(Icons.Default.Tune, contentDescription = strings.tabCalibration) },
                label = { Text(strings.tabCalibration) },
                modifier = Modifier.testTag("nav_tab_calibration"),
              )
              NavigationBarItem(
                selected = state.selectedTab == PoolTab.DIAGNOSTICS,
                onClick = { viewModel.selectTab(PoolTab.DIAGNOSTICS) },
                icon = { Icon(Icons.Default.Analytics, contentDescription = strings.tabDiagnostics) },
                label = { Text(strings.tabDiagnostics) },
                modifier = Modifier.testTag("nav_tab_diagnostics"),
              )
            }
          }
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (useNavRail) {
            NavigationRail {
              NavigationRailItem(
                selected = state.selectedTab == PoolTab.CONTROL,
                onClick = { viewModel.selectTab(PoolTab.CONTROL) },
                icon = { Icon(Icons.Default.CenterFocusStrong, contentDescription = strings.tabControl) },
                label = { Text(strings.tabControl) },
                modifier = Modifier.testTag("nav_tab_control"),
              )
              NavigationRailItem(
                selected = state.selectedTab == PoolTab.CALIBRATION,
                onClick = { viewModel.selectTab(PoolTab.CALIBRATION) },
                icon = { Icon(Icons.Default.Tune, contentDescription = strings.tabCalibration) },
                label = { Text(strings.tabCalibration) },
                modifier = Modifier.testTag("nav_tab_calibration"),
              )
              NavigationRailItem(
                selected = state.selectedTab == PoolTab.DIAGNOSTICS,
                onClick = { viewModel.selectTab(PoolTab.DIAGNOSTICS) },
                icon = { Icon(Icons.Default.Analytics, contentDescription = strings.tabDiagnostics) },
                label = { Text(strings.tabDiagnostics) },
                modifier = Modifier.testTag("nav_tab_diagnostics"),
              )
            }
          }

          Crossfade(
            targetState = state.selectedTab,
            animationSpec = tween(durationMillis = 180),
            label = "pool_tab_transition",
            modifier = Modifier.weight(1f),
          ) { activeTab ->
            when (activeTab) {
              PoolTab.CONTROL ->
                ControlHubScreen(
                  state = state,
                  strings = strings,
                  onToggleLanguage = viewModel::toggleLanguage,
                  onStartStopCapture = handleStartStop,
                  onToggleOverlayVisible = viewModel::toggleOverlayVisibility,
                  onRequestOverlayPermission = launchOverlayPermission,
                  onRequestNotificationPermission = launchNotificationPermission,
                  onSelectScenario = viewModel::selectScenario,
                  onAimAngleDrag = viewModel::setSimulationAimDeg,
                  onManualOffsetChange = viewModel::setManualAngleOffset,
                  onAdjustManualAngle = viewModel::adjustManualAngle,
                  onSpinChange = { eng, fd ->
                    viewModel.updatePhysicsCalibration(english = eng, followDraw = fd)
                  },
                )

              PoolTab.CALIBRATION ->
                CalibrationStyleScreen(
                  state = state,
                  strings = strings,
                  onSetCalibrationMode = viewModel::setCalibrationMode,
                  onSetAutoDetectTable = viewModel::setAutoDetectTable,
                  onSetFeltProfile = viewModel::setFeltProfile,
                  onCornerDragged = viewModel::updateCorner,
                  onResetCorners = viewModel::resetCorners,
                  onSetPrimaryColor = viewModel::setLineColor,
                  onSetSecondaryColor = viewModel::setSecondaryColor,
                  onSetOpacity = viewModel::setOpacity,
                  onSetStrokeWidth = viewModel::setStrokeWidthDp,
                  onSetShowGhostBall = viewModel::setShowGhostBall,
                  onSetShowIdealComparison = viewModel::setShowIdealComparison,
                  onSetShowBallDiagnostics = viewModel::setShowBallDiagnostics,
                  onUpdatePhysics = { be, ce, fr ->
                    viewModel.updatePhysicsCalibration(
                      ballRestitution = be,
                      cushionRestitution = ce,
                      clothFriction = fr,
                    )
                  },
                  onSetAdaptiveMaxFps = viewModel::setAdaptiveMaxFps,
                )

              PoolTab.DIAGNOSTICS ->
                DiagnosticsScreen(
                  state = state,
                  strings = strings,
                  onRunSampleScreenshotTest = viewModel::analyzeBuiltInSampleScreenshot,
                  onPickScreenshot = {
                    photoPickerLauncher.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  onRunSyntheticBenchmark = viewModel::runSyntheticBenchmark,
                )
            }
          }
        }
      }
    }
  }
}
