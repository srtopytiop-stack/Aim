package com.example.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import com.example.capture.CaptureFrameEvent
import com.example.data.UserSettings
import com.example.model.AimEstimate
import com.example.model.AimSource
import com.example.model.BallType
import com.example.model.DetectedBall
import com.example.model.FeltProfile
import com.example.model.PerformanceTelemetry
import com.example.model.TableCalibration
import com.example.model.Vec2
import com.example.model.VisionDiagnosticSnapshot
import com.example.physics.TrajectoryEngine
import com.example.vision.aim.AimDetectionModule
import com.example.vision.balls.BallDetectionModule
import com.example.vision.table.TableDetectionModule
import com.example.vision.table.TableHomography
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class ScenarioPreset(val defaultAimDeg: Float) {
  STANDARD_CUT(-7.2f),
  BANK_REBOUND(36.0f),
  CLUSTER_BREAK(1.8f),
  EIGHT_BALL_POT(16.5f),
}

data class BenchmarkReport(
  val tableDetected: Boolean,
  val tableConfidence: Float,
  val expectedBalls: Int,
  val detectedBalls: Int,
  val cueDetected: Boolean,
  val latencyMs: Double,
  val pocketPredicted: Boolean,
)

/**
 * Coordinates TableDetectionModule, BallDetectionModule, AimDetectionModule, and TrajectoryEngine
 * to produce a complete normalized VisionDiagnosticSnapshot from either a live MediaProjection
 * frame or a static screenshot Bitmap.
 */
class PoolVisionPipeline(
  private val tableModule: TableDetectionModule = TableDetectionModule(),
  private val ballModule: BallDetectionModule = BallDetectionModule(),
  private val aimModule: AimDetectionModule = AimDetectionModule(),
  private val trajectoryEngine: TrajectoryEngine = TrajectoryEngine(),
) {

  fun processFrame(
    bitmap: Bitmap,
    settings: UserSettings,
    captureEvent: CaptureFrameEvent? = null,
    isLiveCapture: Boolean = false,
  ): Pair<VisionDiagnosticSnapshot, TableHomography> {
    val startNs = SystemClock.elapsedRealtimeNanos()

    val tableResult =
      tableModule.detectTable(
        bitmap = bitmap,
        calibration = settings.calibration,
        autoDetect = settings.autoDetectTable,
      )

    val balls =
      ballModule.detectBalls(
        bitmap = bitmap,
        homography = tableResult.homography,
        dominantFeltHueOpenCv = tableResult.dominantFeltHue,
        useTemporalTracking = isLiveCapture,
      )

    val cueBall = balls.firstOrNull { it.type == BallType.CUE }
    val aimEstimate: AimEstimate? =
      aimModule.estimateAim(
        bitmap = bitmap,
        homography = tableResult.homography,
        cueBall = cueBall,
        manualAngleOffsetDeg = settings.manualAngleOffsetDeg,
        manualOverrideAngleDeg = settings.manualAimOverrideDeg,
        aspectRatio = settings.physics.tableAspectRatio,
      )

    val trajectoryPlan =
      if (cueBall != null && aimEstimate != null) {
        trajectoryEngine.computeTrajectory(
          cueBall = cueBall,
          aimDirectionIso = aimEstimate.direction,
          balls = balls,
          pockets = tableResult.pockets,
          params = settings.physics,
        )
      } else {
        null
      }

    val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs).coerceAtLeast(1L) / 1_000_000.0
    val avgBallConf =
      if (balls.isNotEmpty()) balls.map { it.confidence }.average().toFloat() else 0f
    val combinedConf =
      ((tableResult.confidence * 0.45f) + (avgBallConf * 0.35f) + ((aimEstimate?.confidence ?: 0f) * 0.20f))
        .coerceIn(0f, 1f)

    val telemetry =
      PerformanceTelemetry(
        analysisLatencyMs = elapsedMs,
        captureFps = captureEvent?.captureFps ?: 0f,
        processingFps = captureEvent?.processingFps ?: 0f,
        adaptiveIntervalMs = captureEvent?.adaptiveIntervalMs ?: 66L,
        memoryUsedMb = captureEvent?.memoryUsedMb ?: estimateHeapMb(),
        cpuTimeMs = captureEvent?.cpuTimeMs ?: 0L,
        cvConfidence = combinedConf,
        frameDroppedCount = captureEvent?.droppedFrames ?: 0,
      )

    val snapshot =
      VisionDiagnosticSnapshot(
        tableDetected = tableResult.detected,
        tableConfidence = tableResult.confidence,
        pockets = tableResult.pockets,
        balls = balls,
        aimEstimate = aimEstimate,
        trajectoryPlan = trajectoryPlan,
        telemetry = telemetry,
        isLiveCapture = isLiveCapture,
        timestampMs = System.currentTimeMillis(),
      )

    return snapshot to tableResult.homography
  }

  /**
   * Immediately recalculates the trajectory on already-detected balls when the user tweaks manual
   * angle offset, spin, or physics parameters while live capture is active or static.
   */
  fun recomputeTrajectoryOnly(
    snapshot: VisionDiagnosticSnapshot,
    settings: UserSettings,
  ): VisionDiagnosticSnapshot {
    val cueBall = snapshot.balls.firstOrNull { it.type == BallType.CUE } ?: return snapshot
    val prevAim = snapshot.aimEstimate ?: return snapshot
    val correctedDeg = AimDetectionModule.normalizeDegrees(prevAim.rawAngleDeg + settings.manualAngleOffsetDeg)
    val rad = (correctedDeg * PI / 180.0).toFloat()
    val updatedAim =
      prevAim.copy(
        direction = Vec2(cos(rad), sin(rad)),
        manualOffsetDeg = settings.manualAngleOffsetDeg,
        source = if (settings.manualAngleOffsetDeg != 0f) AimSource.MANUAL_OVERRIDE else prevAim.source,
      )
    val updatedPlan =
      trajectoryEngine.computeTrajectory(
        cueBall = cueBall,
        aimDirectionIso = updatedAim.direction,
        balls = snapshot.balls,
        pockets = snapshot.pockets.ifEmpty { TableDetectionModule.standardPockets() },
        params = settings.physics,
      )
    return snapshot.copy(
      aimEstimate = updatedAim,
      trajectoryPlan = updatedPlan,
      timestampMs = System.currentTimeMillis(),
    )
  }

  /**
   * Computes a trajectory snapshot directly from controlled table simulation coordinates without
   * requiring a live capture bitmap.
   */
  fun computeSimulatedSnapshot(
    balls: List<DetectedBall>,
    cueAimDeg: Float,
    settings: UserSettings,
  ): Pair<VisionDiagnosticSnapshot, TableHomography> {
    val startNs = SystemClock.elapsedRealtimeNanos()
    val homography = TableHomography.fromScreenNormCorners(settings.calibration.cornersNormScreen)
    val pockets = TableDetectionModule.standardPockets()
    val cueBall = balls.firstOrNull { it.type == BallType.CUE }

    val aimEstimate =
      aimModule.estimateAim(
        bitmap = null,
        homography = homography,
        cueBall = cueBall,
        manualAngleOffsetDeg = settings.manualAngleOffsetDeg,
        manualOverrideAngleDeg = cueAimDeg,
        aspectRatio = settings.physics.tableAspectRatio,
      )

    val plan =
      if (cueBall != null && aimEstimate != null) {
        trajectoryEngine.computeTrajectory(
          cueBall = cueBall,
          aimDirectionIso = aimEstimate.direction,
          balls = balls,
          pockets = pockets,
          params = settings.physics,
        )
      } else {
        null
      }

    val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs).coerceAtLeast(1L) / 1_000_000.0
    val snapshot =
      VisionDiagnosticSnapshot(
        tableDetected = true,
        tableConfidence = 1.0f,
        pockets = pockets,
        balls = balls,
        aimEstimate = aimEstimate,
        trajectoryPlan = plan,
        telemetry =
          PerformanceTelemetry(
            analysisLatencyMs = elapsedMs,
            captureFps = 0f,
            processingFps = 0f,
            adaptiveIntervalMs = 50L,
            memoryUsedMb = estimateHeapMb(),
            cpuTimeMs = 0L,
            cvConfidence = 0.98f,
            frameDroppedCount = 0,
          ),
        isLiveCapture = false,
        timestampMs = System.currentTimeMillis(),
      )
    return snapshot to homography
  }

  /**
   * Renders a controlled ground-truth billiards table image, executes the full CV + Physics
   * pipeline, and verifies detection accuracy and latency.
   */
  fun runSyntheticAccuracyBenchmark(settings: UserSettings): Triple<VisionDiagnosticSnapshot, TableHomography, BenchmarkReport> {
    val width = 800
    val height = 460
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    canvas.drawColor(Color.rgb(16, 18, 22))
    paint.color = Color.rgb(72, 40, 22)
    canvas.drawRect(60f, 50f, 740f, 410f, paint)

    // Emerald green felt X:[80..720], Y:[70..390]
    paint.color = Color.rgb(16, 120, 62)
    canvas.drawRect(80f, 70f, 720f, 390f, paint)

    paint.color = Color.rgb(5, 8, 6)
    val pockets = listOf(80f to 70f, 400f to 70f, 720f to 70f, 80f to 390f, 400f to 390f, 720f to 390f)
    for ((px, py) in pockets) {
      canvas.drawCircle(px, py, 14f, paint)
    }

    val r = 11f
    // Cue ball (0.25, 0.50)
    paint.color = Color.rgb(245, 248, 246)
    canvas.drawCircle(240f, 230f, r, paint)

    // Aim line toward top-right cut shot
    paint.color = Color.rgb(248, 250, 252)
    paint.strokeWidth = 3f
    canvas.drawLine(255f, 227f, 520f, 182f, paint)

    // Solid ball (0.72, 0.34)
    paint.color = Color.rgb(255, 165, 0)
    canvas.drawCircle(541f, 179f, r, paint)

    // Stripe ball (0.56, 0.72)
    paint.color = Color.rgb(30, 110, 240)
    canvas.drawCircle(438f, 300f, r, paint)
    paint.color = Color.WHITE
    canvas.drawRect(430f, 296f, 446f, 304f, paint)

    // 8-ball (0.82, 0.70)
    paint.color = Color.rgb(12, 14, 18)
    canvas.drawCircle(605f, 294f, r, paint)

    val benchmarkSettings =
      settings.copy(
        autoDetectTable = true,
        calibration = TableCalibration(feltProfile = FeltProfile.EMERALD_GREEN),
      )
    val (snap, map) =
      try {
        processFrame(bitmap, benchmarkSettings, isLiveCapture = false)
      } finally {
        bitmap.recycle()
      }

    val report =
      BenchmarkReport(
        tableDetected = snap.tableDetected,
        tableConfidence = snap.tableConfidence,
        expectedBalls = 4,
        detectedBalls = snap.balls.size,
        cueDetected = snap.balls.any { it.type == BallType.CUE },
        latencyMs = snap.telemetry.analysisLatencyMs,
        pocketPredicted = snap.trajectoryPlan?.pocketPrediction != null,
      )
    return Triple(snap, map, report)
  }

  fun resetTracking() {
    ballModule.resetTracking()
    aimModule.reset()
  }

  fun release() {
    tableModule.release()
    ballModule.release()
  }

  private fun estimateHeapMb(): Float {
    val rt = Runtime.getRuntime()
    return (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
  }

  companion object {
    fun ballsForScenario(preset: ScenarioPreset): List<DetectedBall> {
      val r = 0.0255f
      return when (preset) {
        ScenarioPreset.STANDARD_CUT ->
          listOf(
            DetectedBall(1, Vec2(0.26f, 0.52f), r, Vec2.ZERO, 14f, BallType.CUE, 0.99f),
            DetectedBall(2, Vec2(0.66f, 0.44f), r, Vec2.ZERO, 14f, BallType.SOLID, 0.96f, dominantHue = 45f),
            DetectedBall(3, Vec2(0.74f, 0.25f), r, Vec2.ZERO, 14f, BallType.STRIPE, 0.94f, dominantHue = 215f),
            DetectedBall(4, Vec2(0.81f, 0.68f), r, Vec2.ZERO, 14f, BallType.EIGHT_BALL, 0.97f),
            DetectedBall(5, Vec2(0.54f, 0.74f), r, Vec2.ZERO, 14f, BallType.SOLID, 0.92f, dominantHue = 5f),
          )
        ScenarioPreset.BANK_REBOUND ->
          listOf(
            DetectedBall(1, Vec2(0.24f, 0.34f), r, Vec2.ZERO, 14f, BallType.CUE, 0.99f),
            DetectedBall(2, Vec2(0.58f, 0.68f), r, Vec2.ZERO, 14f, BallType.SOLID, 0.96f, dominantHue = 12f),
            DetectedBall(3, Vec2(0.84f, 0.28f), r, Vec2.ZERO, 14f, BallType.EIGHT_BALL, 0.97f),
          )
        ScenarioPreset.CLUSTER_BREAK ->
          listOf(
            DetectedBall(1, Vec2(0.22f, 0.50f), r, Vec2.ZERO, 14f, BallType.CUE, 0.99f),
            DetectedBall(2, Vec2(0.68f, 0.50f), r, Vec2.ZERO, 14f, BallType.SOLID, 0.96f),
            DetectedBall(3, Vec2(0.73f, 0.44f), r, Vec2.ZERO, 14f, BallType.STRIPE, 0.94f),
            DetectedBall(4, Vec2(0.73f, 0.56f), r, Vec2.ZERO, 14f, BallType.EIGHT_BALL, 0.97f),
            DetectedBall(5, Vec2(0.78f, 0.38f), r, Vec2.ZERO, 14f, BallType.SOLID, 0.95f),
            DetectedBall(6, Vec2(0.78f, 0.62f), r, Vec2.ZERO, 14f, BallType.STRIPE, 0.93f),
          )
        ScenarioPreset.EIGHT_BALL_POT ->
          listOf(
            DetectedBall(1, Vec2(0.32f, 0.64f), r, Vec2.ZERO, 14f, BallType.CUE, 0.99f),
            DetectedBall(2, Vec2(0.78f, 0.78f), r, Vec2.ZERO, 14f, BallType.EIGHT_BALL, 0.98f),
            DetectedBall(3, Vec2(0.50f, 0.30f), r, Vec2.ZERO, 14f, BallType.SOLID, 0.93f),
          )
      }
    }
  }
}
