package com.example.vision

import android.graphics.Bitmap
import android.os.SystemClock
import com.example.capture.CaptureFrameEvent
import com.example.data.UserSettings
import com.example.model.AimEstimate
import com.example.model.BallType
import com.example.model.DetectedBall
import com.example.model.PerformanceTelemetry
import com.example.model.Vec2
import com.example.model.VisionDiagnosticSnapshot
import com.example.physics.TrajectoryEngine
import com.example.vision.aim.AimDetectionModule
import com.example.vision.balls.BallDetectionModule
import com.example.vision.table.TableDetectionModule
import com.example.vision.table.TableHomography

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
   * Computes a trajectory snapshot directly from controlled table simulation coordinates without
   * requiring a live capture bitmap (used for in-app interactive aim/physics preview and tests).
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
    fun sampleScenarioBalls(): List<DetectedBall> {
      val radiusNorm = 0.0255f
      return listOf(
        DetectedBall(1, Vec2(0.26f, 0.52f), radiusNorm, Vec2.ZERO, 14f, BallType.CUE, 0.99f),
        DetectedBall(2, Vec2(0.66f, 0.44f), radiusNorm, Vec2.ZERO, 14f, BallType.SOLID, 0.96f, dominantHue = 45f),
        DetectedBall(3, Vec2(0.74f, 0.25f), radiusNorm, Vec2.ZERO, 14f, BallType.STRIPE, 0.94f, dominantHue = 215f),
        DetectedBall(4, Vec2(0.81f, 0.68f), radiusNorm, Vec2.ZERO, 14f, BallType.EIGHT_BALL, 0.97f),
        DetectedBall(5, Vec2(0.54f, 0.74f), radiusNorm, Vec2.ZERO, 14f, BallType.SOLID, 0.92f, dominantHue = 5f),
      )
    }
  }
}
