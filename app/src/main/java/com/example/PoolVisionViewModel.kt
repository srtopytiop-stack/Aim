package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.capture.CaptureFrameEvent
import com.example.capture.CaptureSessionState
import com.example.capture.FrameAnalysisListener
import com.example.capture.ScreenCaptureService
import com.example.data.PreferencesRepository
import com.example.data.UserSettings
import com.example.model.FeltProfile
import com.example.model.TableCalibration
import com.example.model.Vec2
import com.example.model.VisionDiagnosticSnapshot
import com.example.overlay.OverlayController
import com.example.vision.BenchmarkReport
import com.example.vision.OpenCvRuntime
import com.example.vision.PoolVisionPipeline
import com.example.vision.ScenarioPreset
import com.example.vision.table.TableHomography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PoolTab {
  CONTROL,
  CALIBRATION,
  DIAGNOSTICS,
}

data class PoolVisionUiState(
  val settings: UserSettings = UserSettings(),
  val selectedTab: PoolTab = PoolTab.CONTROL,
  val isCapturing: Boolean = false,
  val hasOverlayPermission: Boolean = false,
  val hasNotificationPermission: Boolean = true,
  val openCvLoaded: Boolean = false,
  val selectedScenario: ScenarioPreset = ScenarioPreset.STANDARD_CUT,
  val simulationAimDeg: Float = ScenarioPreset.STANDARD_CUT.defaultAimDeg,
  val snapshot: VisionDiagnosticSnapshot = VisionDiagnosticSnapshot(),
  val homography: TableHomography =
    TableHomography.fromScreenNormCorners(TableCalibration.defaultNormalizedCorners()),
  val lastAnalyzedSourceLabel: String = "Interactive Physics Preview",
  val benchmarkReport: BenchmarkReport? = null,
)

class PoolVisionViewModel(application: Application) : AndroidViewModel(application) {

  private val prefs = PreferencesRepository(application)
  private val pipeline = PoolVisionPipeline()
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _uiState = MutableStateFlow(PoolVisionUiState())
  val uiState: StateFlow<PoolVisionUiState> = _uiState.asStateFlow()

  private var captureService: ScreenCaptureService? = null
  private var isBound = false
  private var serviceStateJob: Job? = null

  private val overlayController =
    OverlayController(
      context = application,
      onToggleVisibility = { toggleOverlayVisibility() },
      onAdjustAngle = { delta -> adjustManualAngle(delta) },
      onResetAngle = { setManualAngleOffset(0f) },
      onStopSession = { stopCaptureAndOverlay() },
      onExcludedRectsChanged = { rects -> captureService?.setExcludedOverlayRects(rects) },
    )

  private val frameListener =
    object : FrameAnalysisListener {
      override fun onCapturedFrame(event: CaptureFrameEvent) {
        val currentSettings = _uiState.value.settings
        val (snap, map) =
          pipeline.processFrame(
            bitmap = event.bitmap,
            settings = currentSettings,
            captureEvent = event,
            isLiveCapture = true,
          )
        captureService?.updateLastLatency(snap.telemetry.analysisLatencyMs)
        _uiState.update {
          it.copy(
            snapshot = snap,
            homography = map,
            lastAnalyzedSourceLabel = "Live MediaProjection",
          )
        }
        mainHandler.post {
          overlayController.updateOverlay(
            snapshot = snap,
            appearance = currentSettings.appearance,
            homography = map,
            overlayVisible = currentSettings.overlayVisible,
          )
        }
      }
    }

  private val serviceConnection =
    object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        val binder = service as? ScreenCaptureService.LocalBinder ?: return
        val svc = binder.getService()
        captureService = svc
        isBound = true
        svc.setMaxAdaptiveFps(_uiState.value.settings.adaptiveMaxFps)
        svc.setFrameAnalysisListener(frameListener)
        serviceStateJob?.cancel()
        serviceStateJob =
          viewModelScope.launch {
            var sawActive = false
            svc.sessionState.collect { sessionState ->
              when (sessionState) {
                CaptureSessionState.ACTIVE -> {
                  sawActive = true
                  _uiState.update { it.copy(isCapturing = true) }
                }
                CaptureSessionState.STARTING -> {
                  _uiState.update { it.copy(isCapturing = true) }
                }
                CaptureSessionState.STOPPED,
                CaptureSessionState.ERROR -> {
                  if (sawActive || sessionState == CaptureSessionState.ERROR) {
                    _uiState.update { it.copy(isCapturing = false) }
                    overlayController.detach()
                  }
                }
                CaptureSessionState.IDLE -> Unit
              }
            }
          }
      }

      override fun onServiceDisconnected(name: ComponentName?) {
        serviceStateJob?.cancel()
        serviceStateJob = null
        captureService = null
        isBound = false
        _uiState.update { it.copy(isCapturing = false) }
      }
    }

  init {
    val cvReady = OpenCvRuntime.ensureInitialized()
    _uiState.update { it.copy(openCvLoaded = cvReady) }
    refreshPermissions()
    recomputeSimulation(
      settings = _uiState.value.settings,
      aimDeg = _uiState.value.simulationAimDeg,
      scenario = _uiState.value.selectedScenario,
    )

    viewModelScope.launch {
      prefs.settingsFlow.collect { newSettings ->
        captureService?.setMaxAdaptiveFps(newSettings.adaptiveMaxFps)
        if (!_uiState.value.isCapturing) {
          _uiState.update { it.copy(settings = newSettings) }
          recomputeSimulation(newSettings, _uiState.value.simulationAimDeg, _uiState.value.selectedScenario)
        } else {
          // Immediately recompute trajectory on latest detected balls so angle/spin/physics edits
          // feel instantaneous (60fps) on the floating overlay without waiting for next capture frame.
          val updatedSnap = pipeline.recomputeTrajectoryOnly(_uiState.value.snapshot, newSettings)
          val updatedMap = TableHomography.fromScreenNormCorners(newSettings.calibration.cornersNormScreen)
          _uiState.update {
            it.copy(
              settings = newSettings,
              snapshot = updatedSnap,
              homography = if (newSettings.autoDetectTable) it.homography else updatedMap,
            )
          }
          overlayController.updateOverlay(
            snapshot = updatedSnap,
            appearance = newSettings.appearance,
            homography = _uiState.value.homography,
            overlayVisible = newSettings.overlayVisible,
          )
        }
      }
    }
  }

  fun refreshPermissions() {
    val ctx = getApplication<Application>()
    val overlayOk = Settings.canDrawOverlays(ctx)
    val notifOk =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
          android.content.pm.PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    _uiState.update {
      it.copy(
        hasOverlayPermission = overlayOk,
        hasNotificationPermission = notifOk,
      )
    }
  }

  fun selectTab(tab: PoolTab) {
    _uiState.update { it.copy(selectedTab = tab) }
  }

  fun selectScenario(preset: ScenarioPreset) {
    _uiState.update {
      it.copy(
        selectedScenario = preset,
        simulationAimDeg = preset.defaultAimDeg,
      )
    }
    if (!_uiState.value.isCapturing) {
      recomputeSimulation(_uiState.value.settings, preset.defaultAimDeg, preset)
    }
  }

  fun toggleLanguage() {
    val next = if (_uiState.value.settings.languageCode == "ar") "en" else "ar"
    viewModelScope.launch { prefs.setLanguage(next) }
  }

  fun toggleOverlayVisibility() {
    val next = !_uiState.value.settings.overlayVisible
    viewModelScope.launch { prefs.setOverlayVisible(next) }
  }

  fun setCalibrationMode(enabled: Boolean) {
    viewModelScope.launch { prefs.setCalibrationMode(enabled) }
  }

  fun setAutoDetectTable(enabled: Boolean) {
    viewModelScope.launch { prefs.setAutoDetectTable(enabled) }
  }

  fun setFeltProfile(profile: FeltProfile) {
    viewModelScope.launch { prefs.setFeltProfile(profile) }
  }

  fun setLineColor(argb: Long) {
    viewModelScope.launch { prefs.setLineColor(argb) }
  }

  fun setSecondaryColor(argb: Long) {
    viewModelScope.launch { prefs.setSecondaryColor(argb) }
  }

  fun setOpacity(opacity: Float) {
    viewModelScope.launch { prefs.setOpacity(opacity) }
  }

  fun setStrokeWidthDp(widthDp: Float) {
    viewModelScope.launch { prefs.setStrokeWidthDp(widthDp) }
  }

  fun setShowGhostBall(show: Boolean) {
    viewModelScope.launch { prefs.setShowGhostBall(show) }
  }

  fun setShowIdealComparison(show: Boolean) {
    viewModelScope.launch { prefs.setShowIdealComparison(show) }
  }

  fun setShowBallDiagnostics(show: Boolean) {
    viewModelScope.launch { prefs.setShowBallDiagnostics(show) }
  }

  fun setManualAngleOffset(offsetDeg: Float) {
    viewModelScope.launch { prefs.setManualAngleOffset(offsetDeg) }
  }

  fun adjustManualAngle(deltaDeg: Float) {
    val next = (_uiState.value.settings.manualAngleOffsetDeg + deltaDeg).coerceIn(-45f, 45f)
    setManualAngleOffset(next)
  }

  fun updatePhysicsCalibration(
    ballRestitution: Float = _uiState.value.settings.physics.ballRestitution,
    cushionRestitution: Float = _uiState.value.settings.physics.cushionRestitution,
    clothFriction: Float = _uiState.value.settings.physics.clothFriction,
    english: Float = _uiState.value.settings.physics.spin.english,
    followDraw: Float = _uiState.value.settings.physics.spin.followDraw,
  ) {
    viewModelScope.launch {
      prefs.setPhysicsCalibration(
        ballRestitution = ballRestitution,
        cushionRestitution = cushionRestitution,
        clothFriction = clothFriction,
        english = english,
        followDraw = followDraw,
      )
    }
  }

  fun setAdaptiveMaxFps(fps: Int) {
    viewModelScope.launch { prefs.setAdaptiveMaxFps(fps) }
  }

  fun updateCorner(index: Int, newNormPos: Vec2) {
    val current = _uiState.value.settings.calibration.cornersNormScreen.toMutableList()
    if (index !in current.indices) return
    current[index] = Vec2(newNormPos.x.coerceIn(0.02f, 0.98f), newNormPos.y.coerceIn(0.02f, 0.98f))
    viewModelScope.launch { prefs.setCalibrationCorners(current) }
  }

  fun resetCorners() {
    viewModelScope.launch {
      prefs.setCalibrationCorners(TableCalibration.defaultNormalizedCorners())
    }
  }

  fun setSimulationAimDeg(deg: Float) {
    _uiState.update { it.copy(simulationAimDeg = deg) }
    if (!_uiState.value.isCapturing) {
      recomputeSimulation(_uiState.value.settings, deg, _uiState.value.selectedScenario)
    }
  }

  fun startCaptureAndOverlay(resultCode: Int, resultData: Intent) {
    val ctx = getApplication<Application>()
    val startIntent =
      Intent(ctx, ScreenCaptureService::class.java).apply {
        action = ScreenCaptureService.ACTION_START
        putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
        putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, resultData)
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      ctx.startForegroundService(startIntent)
    } else {
      ctx.startService(startIntent)
    }
    ctx.bindService(Intent(ctx, ScreenCaptureService::class.java), serviceConnection, Context.BIND_AUTO_CREATE)

    if (overlayController.canDrawOverlays()) {
      overlayController.attach()
      overlayController.updateOverlay(
        snapshot = _uiState.value.snapshot,
        appearance = _uiState.value.settings.appearance,
        homography = _uiState.value.homography,
        overlayVisible = _uiState.value.settings.overlayVisible,
      )
    }
    _uiState.update { it.copy(isCapturing = true) }
  }

  fun stopCaptureAndOverlay() {
    val ctx = getApplication<Application>()
    overlayController.detach()
    serviceStateJob?.cancel()
    serviceStateJob = null
    val boundService = captureService
    boundService?.setFrameAnalysisListener(null)
    if (boundService != null) {
      boundService.stopCaptureFromClient()
    } else {
      runCatching {
        ctx.startService(
          Intent(ctx, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
          }
        )
      }
    }
    if (isBound) {
      runCatching { ctx.unbindService(serviceConnection) }
      isBound = false
    }
    captureService = null
    pipeline.resetTracking()
    _uiState.update { it.copy(isCapturing = false) }
    recomputeSimulation(_uiState.value.settings, _uiState.value.simulationAimDeg, _uiState.value.selectedScenario)
  }

  fun analyzeBuiltInSampleScreenshot() {
    viewModelScope.launch(Dispatchers.Default) {
      val ctx = getApplication<Application>()
      val bitmap =
        BitmapFactory.decodeResource(ctx.resources, R.drawable.img_pool_hero_banner_1796650571603)
          ?: return@launch
      try {
        val (snap, map) =
          pipeline.processFrame(
            bitmap = bitmap,
            settings = _uiState.value.settings,
            captureEvent = null,
            isLiveCapture = false,
          )
        _uiState.update {
          it.copy(
            snapshot = snap,
            homography = map,
            lastAnalyzedSourceLabel = "Built-in Sample Table",
          )
        }
      } finally {
        bitmap.recycle()
      }
    }
  }

  fun runSyntheticBenchmark() {
    viewModelScope.launch(Dispatchers.Default) {
      val (snap, map, report) = pipeline.runSyntheticAccuracyBenchmark(_uiState.value.settings)
      _uiState.update {
        it.copy(
          snapshot = snap,
          homography = map,
          benchmarkReport = report,
          lastAnalyzedSourceLabel = "Synthetic Accuracy Benchmark",
        )
      }
    }
  }

  fun analyzeUriScreenshot(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val ctx = getApplication<Application>()
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      ctx.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, boundsOpts)
      }
      val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxEdgePx = 1600)
      val decoded: Bitmap? =
        ctx.contentResolver.openInputStream(uri)?.use { stream ->
          val opts =
            BitmapFactory.Options().apply {
              inPreferredConfig = Bitmap.Config.ARGB_8888
              inSampleSize = sampleSize
            }
          BitmapFactory.decodeStream(stream, null, opts)
        }
      if (decoded != null) {
        try {
          val (snap, map) =
            pipeline.processFrame(
              bitmap = decoded,
              settings = _uiState.value.settings,
              captureEvent = null,
              isLiveCapture = false,
            )
          _uiState.update {
            it.copy(
              snapshot = snap,
              homography = map,
              lastAnalyzedSourceLabel = uri.lastPathSegment ?: "Picked Screenshot",
            )
          }
        } finally {
          decoded.recycle()
        }
      }
    }
  }

  private fun computeInSampleSize(width: Int, height: Int, maxEdgePx: Int): Int {
    if (width <= 0 || height <= 0) return 1
    var sampleSize = 1
    var longest = maxOf(width, height)
    while (longest / sampleSize > maxEdgePx) {
      sampleSize *= 2
    }
    return sampleSize
  }

  private fun recomputeSimulation(
    settings: UserSettings,
    aimDeg: Float,
    scenario: ScenarioPreset,
  ) {
    val (snap, map) =
      pipeline.computeSimulatedSnapshot(
        balls = PoolVisionPipeline.ballsForScenario(scenario),
        cueAimDeg = aimDeg,
        settings = settings,
      )
    _uiState.update {
      it.copy(
        snapshot = snap,
        homography = map,
        lastAnalyzedSourceLabel = "Interactive Physics Preview (${scenario.name})",
      )
    }
  }

  override fun onCleared() {
    serviceStateJob?.cancel()
    serviceStateJob = null
    overlayController.detach()
    if (isBound) {
      runCatching { getApplication<Application>().unbindService(serviceConnection) }
      isBound = false
    }
    pipeline.release()
    super.onCleared()
  }
}
