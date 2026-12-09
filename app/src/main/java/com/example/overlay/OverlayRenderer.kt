package com.example.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.example.model.BallType
import com.example.model.OverlayAppearance
import com.example.model.SegmentKind
import com.example.model.Vec2
import com.example.model.VisionDiagnosticSnapshot
import com.example.vision.table.TableHomography
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hardware-accelerated transparent Android Canvas view rendering predicted cue-ball & object-ball
 * trajectories, directional arrowheads, ghost ball collision points, cut-angle telemetry badge,
 * pocket locks, and optional diagnostic rings.
 *
 * Pre-allocates all Paint, Path, and RectF objects to guarantee zero GC pressure inside onDraw().
 */
class TrajectoryOverlayView(context: Context) : View(context) {

  private var snapshot: VisionDiagnosticSnapshot? = null
  private var appearance: OverlayAppearance = OverlayAppearance()
  private var homography: TableHomography? = null
  private var overlayVisible: Boolean = true

  private val primaryPath = Path()
  private val secondaryPath = Path()
  private val idealPath = Path()
  private val arrowPath = Path()
  private val badgeRect = RectF()

  private val primaryPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }

  private val glowPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }

  private val secondaryPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }

  private val arrowFillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }

  private val idealPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f)
    }

  private val ghostFillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }

  private val ghostStrokePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
    }

  private val pocketLockPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
    }

  private val tableFramePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      pathEffect = DashPathEffect(floatArrayOf(20f, 14f), 0f)
    }

  private val ballRingPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
    }

  private val badgeBgPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }

  private val badgeTextPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      textAlign = Paint.Align.CENTER
    }

  fun updateState(
    snapshot: VisionDiagnosticSnapshot?,
    appearance: OverlayAppearance,
    homography: TableHomography?,
    overlayVisible: Boolean,
  ) {
    this.snapshot = snapshot
    this.appearance = appearance
    this.homography = homography
    this.overlayVisible = overlayVisible
    invalidate()
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (!overlayVisible) return
    val snap = snapshot ?: return
    val map = homography ?: return
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    val density = resources.displayMetrics.density
    val alphaInt = (appearance.opacity.coerceIn(0.15f, 1.0f) * 255).toInt()
    val strokePx = appearance.strokeWidthDp * density

    // 1. Optional calibration frame and pocket markers
    if (appearance.showCalibrationGrid || !snap.tableDetected) {
      drawTableBoundaryAndPockets(canvas, map, w, h, density, alphaInt)
    }

    // 2. Trajectory paths
    val plan = snap.trajectoryPlan
    if (plan != null) {
      if (appearance.showIdealComparison && plan.idealSegments.isNotEmpty()) {
        idealPaint.color = ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), (alphaInt * 0.45f).toInt())
        idealPaint.strokeWidth = (strokePx * 0.65f).coerceAtLeast(1.5f)
        idealPath.reset()
        for (seg in plan.idealSegments) {
          val p0 = map.tableToScreenPixels(seg.start, w, h)
          val p1 = map.tableToScreenPixels(seg.end, w, h)
          idealPath.moveTo(p0.x, p0.y)
          idealPath.lineTo(p1.x, p1.y)
        }
        canvas.drawPath(idealPath, idealPaint)
      }

      val primaryColor = appearance.lineColorArgb.toInt()
      val secondaryColor = appearance.secondaryColorArgb.toInt()
      primaryPaint.color = ColorUtils.setAlphaComponent(primaryColor, alphaInt)
      primaryPaint.strokeWidth = strokePx
      glowPaint.color = ColorUtils.setAlphaComponent(primaryColor, (alphaInt * 0.25f).toInt())
      glowPaint.strokeWidth = strokePx * 2.4f

      secondaryPaint.color = ColorUtils.setAlphaComponent(secondaryColor, alphaInt)
      secondaryPaint.strokeWidth = strokePx * 0.9f

      primaryPath.reset()
      secondaryPath.reset()

      var lastCuePostPair: Pair<Vec2, Vec2>? = null
      var lastObjPair: Pair<Vec2, Vec2>? = null

      for (seg in plan.segments) {
        val p0 = map.tableToScreenPixels(seg.start, w, h)
        val p1 = map.tableToScreenPixels(seg.end, w, h)
        when (seg.kind) {
          SegmentKind.CUE_PRE_IMPACT -> {
            primaryPath.moveTo(p0.x, p0.y)
            primaryPath.lineTo(p1.x, p1.y)
          }
          SegmentKind.CUE_POST_IMPACT -> {
            primaryPath.moveTo(p0.x, p0.y)
            primaryPath.lineTo(p1.x, p1.y)
            lastCuePostPair = p0 to p1
          }
          SegmentKind.OBJECT_PRIMARY,
          SegmentKind.OBJECT_REBOUND -> {
            secondaryPath.moveTo(p0.x, p0.y)
            secondaryPath.lineTo(p1.x, p1.y)
            lastObjPair = p0 to p1
          }
          SegmentKind.IDEAL_COMPARISON -> Unit
        }
      }

      canvas.drawPath(primaryPath, glowPaint)
      canvas.drawPath(primaryPath, primaryPaint)
      canvas.drawPath(secondaryPath, secondaryPaint)

      // Directional arrowheads on cue post-impact & final object segment
      lastCuePostPair?.let { (p0, p1) ->
        drawArrowHead(canvas, p0, p1, primaryColor, alphaInt, strokePx * 2.4f)
      }
      lastObjPair?.let { (p0, p1) ->
        drawArrowHead(canvas, p0, p1, secondaryColor, alphaInt, strokePx * 2.4f)
      }

      // 3. Ghost ball & impact reticle + cut angle telemetry badge
      val ghostNorm = plan.ghostBallCenter
      if (appearance.showGhostBall && ghostNorm != null) {
        val ghostPx = map.tableToScreenPixels(ghostNorm, w, h)
        val cueRadiusNorm = snap.balls.firstOrNull { it.type == BallType.CUE }?.radiusNorm ?: 0.0255f
        val edgePx = map.tableToScreenPixels(Vec2(ghostNorm.x, ghostNorm.y + cueRadiusNorm), w, h)
        val radiusPx = ghostPx.distanceTo(edgePx).coerceIn(8f * density, 34f * density)

        ghostFillPaint.color = ColorUtils.setAlphaComponent(primaryColor, (alphaInt * 0.16f).toInt())
        ghostStrokePaint.color = ColorUtils.setAlphaComponent(primaryColor, alphaInt)
        ghostStrokePaint.strokeWidth = (strokePx * 0.7f).coerceAtLeast(1.5f)
        canvas.drawCircle(ghostPx.x, ghostPx.y, radiusPx, ghostFillPaint)
        canvas.drawCircle(ghostPx.x, ghostPx.y, radiusPx, ghostStrokePaint)

        plan.impactPoint?.let { impactNorm ->
          val impactPx = map.tableToScreenPixels(impactNorm, w, h)
          canvas.drawCircle(impactPx.x, impactPx.y, 4.5f * density, ghostStrokePaint)
        }

        plan.cutAngleDeg?.let { cutDeg ->
          val badgeLabel =
            plan.pocketPrediction?.let { pot ->
              String.format(Locale.US, "%.0f° • %d%% POT", cutDeg, (pot.confidence * 100).toInt())
            } ?: String.format(Locale.US, "%.0f° CUT", cutDeg)
          drawFloatingBadge(canvas, ghostPx.x, ghostPx.y - radiusPx - 14f * density, badgeLabel, density, alphaInt)
        }
      }

      // 4. Pocket lock indicator
      plan.pocketPrediction?.let { pot ->
        val pocketPx = map.tableToScreenPixels(pot.entryPoint, w, h)
        pocketLockPaint.color =
          ColorUtils.setAlphaComponent(appearance.pocketLockColorArgb.toInt(), alphaInt)
        pocketLockPaint.strokeWidth = 3f * density
        canvas.drawCircle(pocketPx.x, pocketPx.y, 19f * density, pocketLockPaint)
        canvas.drawCircle(pocketPx.x, pocketPx.y, 10f * density, pocketLockPaint)
      }
    }

    // 5. Optional ball diagnostic rings
    if (appearance.showBallDiagnostics) {
      ballRingPaint.strokeWidth = 2f * density
      for (ball in snap.balls) {
        val centerPx = map.tableToScreenPixels(ball.centerNorm, w, h)
        val radiusPx = ball.radiusScreen.coerceIn(8f * density, 38f * density)
        val ringColor =
          when (ball.type) {
            BallType.CUE -> 0xFF00E5FF.toInt()
            BallType.EIGHT_BALL -> 0xFFFFB300.toInt()
            BallType.SOLID -> 0xFF00E676.toInt()
            BallType.STRIPE -> 0xFFFF6E40.toInt()
            BallType.UNKNOWN -> 0xFFB0BEC5.toInt()
          }
        ballRingPaint.color = ColorUtils.setAlphaComponent(ringColor, (alphaInt * 0.85f).toInt())
        canvas.drawCircle(centerPx.x, centerPx.y, radiusPx, ballRingPaint)
      }
    }
  }

  private fun drawArrowHead(
    canvas: Canvas,
    start: Vec2,
    end: Vec2,
    colorInt: Int,
    alphaInt: Int,
    headSize: Float,
  ) {
    val len = start.distanceTo(end)
    if (len < headSize * 1.4f) return
    val angle = atan2(end.y - start.y, end.x - start.x)
    val leftAngle = angle + Math.toRadians(152.0).toFloat()
    val rightAngle = angle - Math.toRadians(152.0).toFloat()

    arrowPath.reset()
    arrowPath.moveTo(end.x, end.y)
    arrowPath.lineTo(end.x + cos(leftAngle) * headSize, end.y + sin(leftAngle) * headSize)
    arrowPath.lineTo(end.x + cos(rightAngle) * headSize, end.y + sin(rightAngle) * headSize)
    arrowPath.close()

    arrowFillPaint.color = ColorUtils.setAlphaComponent(colorInt, alphaInt)
    canvas.drawPath(arrowPath, arrowFillPaint)
  }

  private fun drawFloatingBadge(
    canvas: Canvas,
    cx: Float,
    cy: Float,
    text: String,
    density: Float,
    alphaInt: Int,
  ) {
    badgeTextPaint.textSize = 11f * density
    val textW = badgeTextPaint.measureText(text)
    val padH = 8f * density
    val boxW = textW + padH * 2f
    val boxH = 20f * density
    val safeCx = cx.coerceIn(boxW * 0.5f + 8f, (width - boxW * 0.5f - 8f).coerceAtLeast(boxW * 0.5f + 8f))
    val safeCy = cy.coerceAtLeast(boxH * 0.5f + 8f)

    badgeRect.set(safeCx - boxW * 0.5f, safeCy - boxH * 0.5f, safeCx + boxW * 0.5f, safeCy + boxH * 0.5f)
    badgeBgPaint.color = ColorUtils.setAlphaComponent(0xFF07110E.toInt(), (alphaInt * 0.85f).toInt())
    canvas.drawRoundRect(badgeRect, 10f * density, 10f * density, badgeBgPaint)

    badgeTextPaint.color = ColorUtils.setAlphaComponent(0xFFE7F3EE.toInt(), alphaInt)
    val textY = safeCy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
    canvas.drawText(text, safeCx, textY, badgeTextPaint)
  }

  private fun drawTableBoundaryAndPockets(
    canvas: Canvas,
    map: TableHomography,
    w: Float,
    h: Float,
    density: Float,
    alphaInt: Int,
  ) {
    tableFramePaint.color = ColorUtils.setAlphaComponent(0xFF00E676.toInt(), (alphaInt * 0.7f).toInt())
    tableFramePaint.strokeWidth = 2f * density

    val tl = map.tableToScreenPixels(Vec2(0f, 0f), w, h)
    val tr = map.tableToScreenPixels(Vec2(1f, 0f), w, h)
    val br = map.tableToScreenPixels(Vec2(1f, 1f), w, h)
    val bl = map.tableToScreenPixels(Vec2(0f, 1f), w, h)

    primaryPath.reset()
    primaryPath.moveTo(tl.x, tl.y)
    primaryPath.lineTo(tr.x, tr.y)
    primaryPath.lineTo(br.x, br.y)
    primaryPath.lineTo(bl.x, bl.y)
    primaryPath.close()
    canvas.drawPath(primaryPath, tableFramePaint)

    val pockets = listOf(
      Vec2(0f, 0f), Vec2(0.5f, 0f), Vec2(1f, 0f),
      Vec2(0f, 1f), Vec2(0.5f, 1f), Vec2(1f, 1f),
    )
    pocketLockPaint.color = ColorUtils.setAlphaComponent(0xFFFFB300.toInt(), (alphaInt * 0.8f).toInt())
    pocketLockPaint.strokeWidth = 2f * density
    for (p in pockets) {
      val px = map.tableToScreenPixels(p, w, h)
      canvas.drawCircle(px.x, px.y, 13f * density, pocketLockPaint)
    }
  }
}

private class DraggablePillLayout(
  context: Context,
  private val onDragMove: (dx: Int, dy: Int) -> Unit,
  private val onDragEnd: () -> Unit,
) : LinearLayout(context) {

  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private var startRawX = 0f
  private var startRawY = 0f
  private var lastRawX = 0f
  private var lastRawY = 0f
  private var isDragging = false

  override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        startRawX = ev.rawX
        startRawY = ev.rawY
        lastRawX = ev.rawX
        lastRawY = ev.rawY
        isDragging = false
        return false
      }
      MotionEvent.ACTION_MOVE -> {
        if (abs(ev.rawX - startRawX) > touchSlop || abs(ev.rawY - startRawY) > touchSlop) {
          isDragging = true
          return true
        }
      }
    }
    return false
  }

  override fun onTouchEvent(event: MotionEvent): Boolean {
    when (event.actionMasked) {
      MotionEvent.ACTION_MOVE -> {
        val dx = (event.rawX - lastRawX).toInt()
        val dy = (event.rawY - lastRawY).toInt()
        lastRawX = event.rawX
        lastRawY = event.rawY
        if (dx != 0 || dy != 0) {
          onDragMove(dx, dy)
        }
        return true
      }
      MotionEvent.ACTION_UP,
      MotionEvent.ACTION_CANCEL -> {
        isDragging = false
        onDragEnd()
        return true
      }
    }
    return super.onTouchEvent(event)
  }
}

/**
 * Manages the Android WindowManager TYPE_APPLICATION_OVERLAY trajectory canvas and compact
 * draggable floating HUD pill for live manual play.
 */
class OverlayController(
  private val context: Context,
  private val onToggleVisibility: () -> Unit,
  private val onAdjustAngle: (Float) -> Unit,
  private val onResetAngle: () -> Unit,
  private val onStopSession: () -> Unit,
  private val onExcludedRectsChanged: (List<Rect>) -> Unit,
) {
  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private var canvasView: TrajectoryOverlayView? = null
  private var pillView: View? = null
  private var pillParams: WindowManager.LayoutParams? = null
  private var visibilityLabel: TextView? = null

  var isAttached: Boolean = false
    private set

  fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

  fun attach() {
    if (isAttached || !canDrawOverlays()) return

    val overlayType =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
      }

    val canvasParams =
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
          WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
          WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
          WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
      )

    val view = TrajectoryOverlayView(context)
    windowManager.addView(view, canvasParams)
    canvasView = view

    val pParams =
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = 32
        y = 140
      }

    val pill = buildFloatingPill(pParams)
    windowManager.addView(pill, pParams)
    pillView = pill
    pillParams = pParams
    isAttached = true
    notifyExcludedRects()
  }

  fun updateOverlay(
    snapshot: VisionDiagnosticSnapshot?,
    appearance: OverlayAppearance,
    homography: TableHomography?,
    overlayVisible: Boolean,
  ) {
    canvasView?.updateState(snapshot, appearance, homography, overlayVisible)
    visibilityLabel?.text = if (overlayVisible) "HUD: ON" else "HUD: OFF"
  }

  fun detach() {
    if (!isAttached) return
    canvasView?.let { runCatching { windowManager.removeView(it) } }
    pillView?.let { runCatching { windowManager.removeView(it) } }
    canvasView = null
    pillView = null
    pillParams = null
    visibilityLabel = null
    isAttached = false
    onExcludedRectsChanged(emptyList())
  }

  private fun notifyExcludedRects() {
    val pill = pillView ?: return
    pill.post {
      val loc = IntArray(2)
      pill.getLocationOnScreen(loc)
      val rect = Rect(loc[0], loc[1], loc[0] + pill.width, loc[1] + pill.height)
      onExcludedRectsChanged(listOf(rect))
    }
  }

  private fun buildFloatingPill(params: WindowManager.LayoutParams): View {
    val density = context.resources.displayMetrics.density
    val padH = (12 * density).toInt()
    val padV = (6 * density).toInt()

    lateinit var container: DraggablePillLayout
    container =
      DraggablePillLayout(
        context = context,
        onDragMove = { dx, dy ->
          val dm = context.resources.displayMetrics
          val maxX = (dm.widthPixels - container.width).coerceAtLeast(0)
          val maxY = (dm.heightPixels - container.height).coerceAtLeast(0)
          params.x = (params.x + dx).coerceIn(0, maxX)
          params.y = (params.y + dy).coerceIn(0, maxY)
          runCatching { windowManager.updateViewLayout(container, params) }
        },
        onDragEnd = { notifyExcludedRects() },
      ).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(padH, padV, padH, padV)
        elevation = 8f * density
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(0xE6081410.toInt())
            setStroke((1.2f * density).toInt().coerceAtLeast(1), 0x8000E5FF.toInt())
          }
      }

    fun makeActionChip(label: String, textColor: Int, onClick: () -> Unit): TextView =
      TextView(context).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        minHeight = (48 * density).toInt()
        minWidth = (36 * density).toInt()
        setTextColor(textColor)
        setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
        setOnClickListener { onClick() }
      }

    val toggleChip = makeActionChip("HUD: ON", 0xFF00E5FF.toInt()) { onToggleVisibility() }
    visibilityLabel = toggleChip

    container.addView(toggleChip)
    container.addView(makeActionChip("-1°", 0xFFE7F3EE.toInt()) { onAdjustAngle(-1f) })
    container.addView(makeActionChip("0°", 0xFFFFB300.toInt()) { onResetAngle() })
    container.addView(makeActionChip("+1°", 0xFFE7F3EE.toInt()) { onAdjustAngle(1f) })
    container.addView(makeActionChip("■", 0xFFFF5252.toInt()) { onStopSession() })

    return container
  }
}
