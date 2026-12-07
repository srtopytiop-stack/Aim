package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.model.BallType
import com.example.model.OverlayAppearance
import com.example.model.SegmentKind
import com.example.model.Vec2
import com.example.model.VisionDiagnosticSnapshot
import kotlin.math.atan2

/**
 * Interactive 2:1 normalized billiards table Canvas used both on the Control Hub (drag to test
 * aiming angles & trajectory physics) and Calibration screen (drag TL/TR/BR/BL handles).
 */
@Composable
fun InteractiveTablePreview(
  snapshot: VisionDiagnosticSnapshot,
  appearance: OverlayAppearance,
  overlayVisible: Boolean,
  calibrationCorners: List<Vec2>,
  isCalibrationEditMode: Boolean,
  onAimAngleDrag: ((Float) -> Unit)? = null,
  onCornerDragged: ((Int, Vec2) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val cueBall = snapshot.balls.firstOrNull { it.type == BallType.CUE }
  val outlineColor = MaterialTheme.colorScheme.outline

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .aspectRatio(2.0f)
        .clip(RoundedCornerShape(14.dp))
        .background(Color(0xFF0A1F18))
        .border(1.dp, outlineColor, RoundedCornerShape(14.dp))
  ) {
    Canvas(
      modifier =
        Modifier
          .fillMaxSize()
          .pointerInput(isCalibrationEditMode, cueBall, calibrationCorners) {
            if (isCalibrationEditMode && onCornerDragged != null) {
              var activeCorner = -1
              detectDragGestures(
                onDragStart = { start ->
                  val nx = start.x / size.width.coerceAtLeast(1)
                  val ny = start.y / size.height.coerceAtLeast(1)
                  val pt = Vec2(nx, ny)
                  activeCorner =
                    calibrationCorners.indices.minByOrNull { idx ->
                      calibrationCorners[idx].distanceTo(pt)
                    } ?: -1
                },
                onDrag = { change, _ ->
                  change.consume()
                  if (activeCorner in 0..3) {
                    val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.02f, 0.98f)
                    val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0.02f, 0.98f)
                    onCornerDragged(activeCorner, Vec2(nx, ny))
                  }
                },
              )
            } else if (!isCalibrationEditMode && onAimAngleDrag != null && cueBall != null) {
              detectDragGestures { change, _ ->
                change.consume()
                val nx = change.position.x / size.width.coerceAtLeast(1)
                val ny = change.position.y / size.height.coerceAtLeast(1)
                val dxIso = (nx - cueBall.centerNorm.x) * 2.0f
                val dyIso = ny - cueBall.centerNorm.y
                val deg = Math.toDegrees(atan2(dyIso, dxIso).toDouble()).toFloat()
                onAimAngleDrag(deg)
              }
            }
          }
          .pointerInput(isCalibrationEditMode, cueBall) {
            if (!isCalibrationEditMode && onAimAngleDrag != null && cueBall != null) {
              detectTapGestures { offset ->
                val nx = offset.x / size.width.coerceAtLeast(1)
                val ny = offset.y / size.height.coerceAtLeast(1)
                val dxIso = (nx - cueBall.centerNorm.x) * 2.0f
                val dyIso = ny - cueBall.centerNorm.y
                val deg = Math.toDegrees(atan2(dyIso, dxIso).toDouble()).toFloat()
                onAimAngleDrag(deg)
              }
            }
          }
    ) {
      val w = size.width
      val h = size.height
      val railPad = w * 0.032f
      val playLeft = railPad
      val playTop = railPad
      val playW = w - railPad * 2f
      val playH = h - railPad * 2f

      fun normToPx(p: Vec2): Offset = Offset(playLeft + p.x * playW, playTop + p.y * playH)

      // Outer mahogany/obsidian rail frame
      drawRoundRect(
        color = Color(0xFF172721),
        topLeft = Offset.Zero,
        size = Size(w, h),
        cornerRadius = CornerRadius(14.dp.toPx()),
      )

      // Tournament felt gradient
      drawRoundRect(
        brush =
          Brush.radialGradient(
            colors = listOf(Color(0xFF104834), Color(0xFF0A2E21)),
            center = Offset(w * 0.5f, h * 0.5f),
            radius = w * 0.65f,
          ),
        topLeft = Offset(playLeft, playTop),
        size = Size(playW, playH),
        cornerRadius = CornerRadius(6.dp.toPx()),
      )

      // Subtle center baulk & foot spot markings
      drawLine(
        color = Color.White.copy(alpha = 0.09f),
        start = normToPx(Vec2(0.25f, 0f)),
        end = normToPx(Vec2(0.25f, 1f)),
        strokeWidth = 1.dp.toPx(),
      )
      drawCircle(
        color = Color.White.copy(alpha = 0.14f),
        radius = 3.dp.toPx(),
        center = normToPx(Vec2(0.75f, 0.5f)),
      )

      // 6 pockets
      val pocketRadius = playH * 0.048f
      for (pocket in snapshot.pockets) {
        val c = normToPx(pocket.position)
        drawCircle(color = Color(0xFF030806), radius = pocketRadius, center = c)
        drawCircle(
          color = Color(0xFF285143),
          radius = pocketRadius,
          center = c,
          style = Stroke(width = 1.5.dp.toPx()),
        )
      }

      // Draw Trajectory Plan when visible
      val plan = snapshot.trajectoryPlan
      if (overlayVisible && plan != null) {
        val alpha = appearance.opacity.coerceIn(0.15f, 1.0f)
        val primaryColor = Color(appearance.lineColorArgb).copy(alpha = alpha)
        val secondaryColor = Color(appearance.secondaryColorArgb).copy(alpha = alpha)
        val pocketColor = Color(appearance.pocketLockColorArgb).copy(alpha = alpha)
        val strokePx = appearance.strokeWidthDp.dp.toPx()

        if (appearance.showIdealComparison) {
          val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
          for (seg in plan.idealSegments) {
            drawLine(
              color = Color.White.copy(alpha = alpha * 0.35f),
              start = normToPx(seg.start),
              end = normToPx(seg.end),
              strokeWidth = (strokePx * 0.6f).coerceAtLeast(1.5f),
              pathEffect = dash,
            )
          }
        }

        for (seg in plan.segments) {
          val segColor =
            when (seg.kind) {
              SegmentKind.CUE_PRE_IMPACT,
              SegmentKind.CUE_POST_IMPACT -> primaryColor
              SegmentKind.OBJECT_PRIMARY,
              SegmentKind.OBJECT_REBOUND -> secondaryColor
              SegmentKind.IDEAL_COMPARISON -> Color.White.copy(alpha = 0.35f)
            }
          drawLine(
            color = segColor,
            start = normToPx(seg.start),
            end = normToPx(seg.end),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
          )
        }

        if (appearance.showGhostBall && plan.ghostBallCenter != null) {
          val gc = normToPx(plan.ghostBallCenter)
          val gr = (0.0255f * playH).coerceAtLeast(6f)
          drawCircle(color = primaryColor.copy(alpha = alpha * 0.18f), radius = gr, center = gc)
          drawCircle(
            color = primaryColor,
            radius = gr,
            center = gc,
            style = Stroke(width = (strokePx * 0.65f).coerceAtLeast(1.5f)),
          )
        }

        plan.pocketPrediction?.let { pot ->
          val pc = normToPx(pot.entryPoint)
          drawCircle(
            color = pocketColor,
            radius = pocketRadius * 1.45f,
            center = pc,
            style = Stroke(width = 2.5.dp.toPx()),
          )
        }
      }

      // Draw detected balls
      for (ball in snapshot.balls) {
        val center = normToPx(ball.centerNorm)
        val r = (ball.radiusNorm * playH).coerceAtLeast(6.dp.toPx())
        val fillColor =
          when (ball.type) {
            BallType.CUE -> Color(0xFFF5F8F7)
            BallType.EIGHT_BALL -> Color(0xFF14171A)
            BallType.SOLID -> Color(0xFFFFB300)
            BallType.STRIPE -> Color(0xFF2979FF)
            BallType.UNKNOWN -> Color(0xFF90A4AE)
          }
        drawCircle(color = fillColor, radius = r, center = center)
        if (ball.type == BallType.STRIPE) {
          drawCircle(color = Color.White, radius = r * 0.45f, center = center)
        }
        if (ball.type == BallType.EIGHT_BALL) {
          drawCircle(color = Color.White, radius = r * 0.35f, center = center)
        }
        if (appearance.showBallDiagnostics) {
          val ring =
            when (ball.type) {
              BallType.CUE -> Color(0xFF00E5FF)
              BallType.EIGHT_BALL -> Color(0xFFFFB300)
              BallType.SOLID -> Color(0xFF00E676)
              BallType.STRIPE -> Color(0xFFFF6E40)
              BallType.UNKNOWN -> Color(0xFFB0BEC5)
            }
          drawCircle(
            color = ring.copy(alpha = 0.8f),
            radius = r + 2.dp.toPx(),
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
          )
        }
      }

      // Calibration quad handles when in calibration edit mode
      if (isCalibrationEditMode && calibrationCorners.size == 4) {
        val pts = calibrationCorners.map { Offset(it.x * w, it.y * h) }
        for (i in 0 until 4) {
          val a = pts[i]
          val b = pts[(i + 1) % 4]
          drawLine(
            color = Color(0xFF00E676),
            start = a,
            end = b,
            strokeWidth = 2.dp.toPx(),
          )
        }
        for (pt in pts) {
          drawCircle(color = Color(0xFF00E676), radius = 8.dp.toPx(), center = pt)
          drawCircle(color = Color(0xFF07110E), radius = 3.5.dp.toPx(), center = pt)
        }
      }
    }
  }
}
