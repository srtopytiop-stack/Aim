package com.example.model

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Vec2(val x: Float, val y: Float) {
  operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)

  operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)

  operator fun times(scalar: Float): Vec2 = Vec2(x * scalar, y * scalar)

  operator fun div(scalar: Float): Vec2 = Vec2(x / scalar, y / scalar)

  fun dot(other: Vec2): Float = x * other.x + y * other.y

  fun cross(other: Vec2): Float = x * other.y - y * other.x

  fun lengthSq(): Float = x * x + y * y

  fun length(): Float = hypot(x, y)

  fun normalized(): Vec2 {
    val len = length()
    return if (len > 1e-6f) Vec2(x / len, y / len) else Vec2(1f, 0f)
  }

  fun distanceTo(other: Vec2): Float = hypot(x - other.x, y - other.y)

  fun rotated(radians: Float): Vec2 {
    val c = cos(radians)
    val s = sin(radians)
    return Vec2(x * c - y * s, x * s + y * c)
  }

  fun angleRad(): Float = atan2(y, x)

  companion object {
    val ZERO = Vec2(0f, 0f)

    fun fromAngleRad(radians: Float): Vec2 = Vec2(cos(radians), sin(radians))
  }
}

enum class BallType {
  CUE,
  SOLID,
  STRIPE,
  EIGHT_BALL,
  UNKNOWN,
}

enum class AimSource {
  CUE_STICK_VISION,
  AIM_LINE_PROJECTION,
  MANUAL_OVERRIDE,
}

enum class SegmentKind {
  CUE_PRE_IMPACT,
  CUE_POST_IMPACT,
  OBJECT_PRIMARY,
  OBJECT_REBOUND,
  IDEAL_COMPARISON,
}

enum class FeltProfile {
  EMERALD_GREEN,
  TOURNAMENT_BLUE,
  BURGUNDY_CLOTH,
  AUTO_DETECT,
}

data class PocketLocation(
  val id: Int,
  val nameKey: String,
  val position: Vec2,
  val captureRadius: Float,
  val isCorner: Boolean,
)

data class DetectedBall(
  val id: Int,
  val centerNorm: Vec2,
  val radiusNorm: Float,
  val centerScreen: Vec2,
  val radiusScreen: Float,
  val type: BallType,
  val confidence: Float,
  val isOccluded: Boolean = false,
  val dominantHue: Float = 0f,
)

data class AimEstimate(
  val cueBallCenter: Vec2,
  val direction: Vec2,
  val confidence: Float,
  val source: AimSource,
  val rawAngleDeg: Float,
  val manualOffsetDeg: Float,
)

data class TrajectorySegment(
  val start: Vec2,
  val end: Vec2,
  val kind: SegmentKind,
  val bounceIndex: Int = 0,
)

data class PocketPrediction(
  val pocketId: Int,
  val pocketNameKey: String,
  val entryPoint: Vec2,
  val confidence: Float,
)

data class SpinParameters(
  val english: Float = 0f,
  val followDraw: Float = 0f,
)

data class PhysicsParameters(
  val ballRadiusNormY: Float = 0.0255f,
  val tableAspectRatio: Float = 2.0f,
  val ballRestitution: Float = 0.93f,
  val cushionRestitution: Float = 0.84f,
  val clothFriction: Float = 0.018f,
  val spin: SpinParameters = SpinParameters(),
  val maxCueBounces: Int = 2,
  val maxObjectBounces: Int = 2,
  val showIdealComparison: Boolean = true,
)

data class TrajectoryPlan(
  val segments: List<TrajectorySegment>,
  val idealSegments: List<TrajectorySegment>,
  val ghostBallCenter: Vec2?,
  val impactPoint: Vec2?,
  val targetBall: DetectedBall?,
  val pocketPrediction: PocketPrediction?,
  val cutAngleDeg: Float? = null,
)

data class TableCalibration(
  val cornersNormScreen: List<Vec2> = defaultNormalizedCorners(),
  val isAutoDetected: Boolean = false,
  val feltProfile: FeltProfile = FeltProfile.AUTO_DETECT,
  val tableAspectRatio: Float = 2.0f,
  val confidence: Float = 0f,
) {
  companion object {
    fun defaultNormalizedCorners(): List<Vec2> =
      listOf(
        Vec2(0.14f, 0.22f), // top-left
        Vec2(0.86f, 0.22f), // top-right
        Vec2(0.86f, 0.78f), // bottom-right
        Vec2(0.14f, 0.78f), // bottom-left
      )
  }
}

data class OverlayAppearance(
  val lineColorArgb: Long = 0xFF00E5FF,
  val secondaryColorArgb: Long = 0xFFFFB300,
  val pocketLockColorArgb: Long = 0xFF00E676,
  val opacity: Float = 0.90f,
  val strokeWidthDp: Float = 3.0f,
  val showGhostBall: Boolean = true,
  val showIdealComparison: Boolean = true,
  val showBallDiagnostics: Boolean = true,
  val showCalibrationGrid: Boolean = false,
)

data class PerformanceTelemetry(
  val analysisLatencyMs: Double = 0.0,
  val captureFps: Float = 0f,
  val processingFps: Float = 0f,
  val adaptiveIntervalMs: Long = 66L,
  val memoryUsedMb: Float = 0f,
  val cpuTimeMs: Long = 0L,
  val cvConfidence: Float = 0f,
  val frameDroppedCount: Int = 0,
)

data class VisionDiagnosticSnapshot(
  val tableDetected: Boolean = false,
  val tableConfidence: Float = 0f,
  val pockets: List<PocketLocation> = emptyList(),
  val balls: List<DetectedBall> = emptyList(),
  val aimEstimate: AimEstimate? = null,
  val trajectoryPlan: TrajectoryPlan? = null,
  val telemetry: PerformanceTelemetry = PerformanceTelemetry(),
  val isLiveCapture: Boolean = false,
  val timestampMs: Long = 0L,
)
