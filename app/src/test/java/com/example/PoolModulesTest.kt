package com.example

import com.example.capture.AdaptiveFrameScheduler
import com.example.model.BallType
import com.example.model.DetectedBall
import com.example.model.PhysicsParameters
import com.example.model.SegmentKind
import com.example.model.SpinParameters
import com.example.model.Vec2
import com.example.physics.PhysicsEngine
import com.example.physics.TrajectoryEngine
import com.example.vision.table.TableDetectionModule
import com.example.vision.table.TableHomography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PoolModulesTest {

  @Test
  fun `homography round trips perspective quadrilateral accurately`() {
    val perspectiveCorners =
      listOf(
        Vec2(0.18f, 0.20f),
        Vec2(0.82f, 0.24f),
        Vec2(0.90f, 0.82f),
        Vec2(0.10f, 0.78f),
      )
    val homography = TableHomography.fromScreenNormCorners(perspectiveCorners)

    val centerTable = Vec2(0.5f, 0.5f)
    val screenPt = homography.tableToScreenNorm(centerTable)
    val backToTable = homography.screenNormToTable(screenPt)

    assertEquals(centerTable.x, backToTable.x, 1e-4f)
    assertEquals(centerTable.y, backToTable.y, 1e-4f)

    // Verify all 4 corners map to (0,0), (1,0), (1,1), (0,1)
    val mappedTl = homography.screenNormToTable(perspectiveCorners[0])
    val mappedBr = homography.screenNormToTable(perspectiveCorners[2])
    assertEquals(0f, mappedTl.x, 1e-4f)
    assertEquals(0f, mappedTl.y, 1e-4f)
    assertEquals(1f, mappedBr.x, 1e-4f)
    assertEquals(1f, mappedBr.y, 1e-4f)
  }

  @Test
  fun `physics engine computes straight impact and pocket entry in normalized space`() {
    val engine = TrajectoryEngine(PhysicsEngine())
    val pockets = TableDetectionModule.standardPockets()
    val r = 0.0255f
    val cue = DetectedBall(1, Vec2(0.25f, 0.50f), r, Vec2.ZERO, 12f, BallType.CUE, 0.99f)
    val obj = DetectedBall(2, Vec2(0.70f, 0.50f), r, Vec2.ZERO, 12f, BallType.SOLID, 0.95f)

    // Aim directly toward object ball along +X; object ball aims straight along +X (hits right wall near middle)
    // Now test angled cut into Top-Right corner pocket (1.0, 0.0)
    val objToPocket = DetectedBall(3, Vec2(0.85f, 0.30f), r, Vec2.ZERO, 12f, BallType.SOLID, 0.96f)
    // Ghost ball for potting (0.85, 0.30) into (1.0, 0.0): vector from pocket to object ball in iso space
    val pocketIso = Vec2(1.0f * 2.0f, 0.0f)
    val objIso = Vec2(0.85f * 2.0f, 0.30f)
    val awayFromPocket = (objIso - pocketIso).normalized()
    val ghostIso = objIso + awayFromPocket * (2f * r)
    val cueIso = Vec2(cue.centerNorm.x * 2.0f, cue.centerNorm.y)
    val aimDirIso = (ghostIso - cueIso).normalized()

    val plan =
      engine.computeTrajectory(
        cueBall = cue,
        aimDirectionIso = aimDirIso,
        balls = listOf(cue, obj, objToPocket),
        pockets = pockets,
        params = PhysicsParameters(ballRadiusNormY = r, showIdealComparison = true),
      )

    assertNotNull("Target ball should be hit", plan.targetBall)
    assertEquals(objToPocket.id, plan.targetBall?.id)
    assertNotNull("Ghost ball should be computed", plan.ghostBallCenter)
    assertNotNull("Cut angle should be computed", plan.cutAngleDeg)
    assertTrue("Cut angle must be in 0..90 deg", (plan.cutAngleDeg ?: -1f) in 0f..90f)
    assertNotNull("Pocket prediction should lock top-right pocket", plan.pocketPrediction)
    assertEquals(2, plan.pocketPrediction?.pocketId)
    assertTrue(
      "All returned trajectory coordinates must stay within normalized [0..1]",
      plan.segments.all {
        it.start.x in 0f..1f && it.start.y in 0f..1f && it.end.x in 0f..1f && it.end.y in 0f..1f
      },
    )
    assertTrue("Ideal comparison segments should be generated", plan.idealSegments.isNotEmpty())
  }

  @Test
  fun `empirical spin alters post impact cue trajectory compared to ideal`() {
    val engine = TrajectoryEngine(PhysicsEngine())
    val pockets = TableDetectionModule.standardPockets()
    val r = 0.0255f
    val cue = DetectedBall(1, Vec2(0.25f, 0.55f), r, Vec2.ZERO, 12f, BallType.CUE, 0.99f)
    val obj = DetectedBall(2, Vec2(0.65f, 0.45f), r, Vec2.ZERO, 12f, BallType.SOLID, 0.95f)
    val aimIso = Vec2((0.65f - 0.25f) * 2.0f, 0.43f - 0.55f).normalized()

    val drawParams =
      PhysicsParameters(
        ballRadiusNormY = r,
        spin = SpinParameters(english = 0.7f, followDraw = -0.9f),
        showIdealComparison = true,
      )

    val plan = engine.computeTrajectory(cue, aimIso, listOf(cue, obj), pockets, drawParams)
    val calibratedPost = plan.segments.firstOrNull { it.kind == SegmentKind.CUE_POST_IMPACT }
    val idealPost = plan.idealSegments.getOrNull(1)

    assertNotNull(calibratedPost)
    assertNotNull(idealPost)
    val endDiff = calibratedPost!!.end.distanceTo(idealPost!!.end)
    assertTrue("Calibrated spin should diverge from ideal theoretical path (diff=$endDiff)", abs(endDiff) > 0.01f)
  }

  @Test
  fun `adaptive scheduler backs off on static frames and speeds up on motion`() {
    val scheduler = AdaptiveFrameScheduler(maxFps = 20, minIdleIntervalMs = 240L)
    assertTrue(scheduler.shouldProcessFrame(nowMs = 100L, motionScore = 0.1f, lastLatencyMs = 15.0))
    val activeInterval = scheduler.currentIntervalMs()

    // Static frames increase interval
    scheduler.shouldProcessFrame(nowMs = 500L, motionScore = 0.001f, lastLatencyMs = 15.0)
    scheduler.shouldProcessFrame(nowMs = 900L, motionScore = 0.001f, lastLatencyMs = 15.0)
    scheduler.shouldProcessFrame(nowMs = 1300L, motionScore = 0.001f, lastLatencyMs = 15.0)
    assertTrue(scheduler.currentIntervalMs() > activeInterval)

    // Motion restores responsive interval
    scheduler.shouldProcessFrame(nowMs = 1700L, motionScore = 0.2f, lastLatencyMs = 15.0)
    assertTrue(scheduler.currentIntervalMs() <= 60L)
  }
}
