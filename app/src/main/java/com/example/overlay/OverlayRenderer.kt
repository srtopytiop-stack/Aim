package com.example.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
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

/**
 * Hardware-accelerated transparent Android Canvas view rendering predicted cue-ball & object-ball
 * trajectories, ghost ball collision points, pocket locks, and optional diagnostic markers.
 *
 * Pre-allocates all Paint and Path objects to guarantee zero GC pressure inside onDraw().
 */
class TrajectoryOverlayView(context: Context) : View(context) {

  private var snapshot: VisionDiagnosticSnapshot? = null
  private var appearance: OverlayAppearance = OverlayAppearance()
  private var homography: TableHomography? = null
  private var overlayVisible: Boolean = true

  private val primaryPath = Path()
  private val secondaryPath = Path()
  private val idealPath = Path()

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

      for (seg in plan.segments) {
        val p0 = map.tableToScreenPixels(seg.start, w, h)
        val p1 = map.tableToScreenPixels(seg.end, w, h)
        when (seg.kind) {
          SegmentKind.CUE_PRE_IMPACT,
          SegmentKind.CUE_POST_IMPACT -> {
            primaryPath.moveTo(p0.x, p0.y)
            primaryPath.lineTo(p1.x, p1.y)
          }
          SegmentKind.OBJECT_PRIMARY,
          SegmentKind.OBJECT_REBOUND -> {
            secondaryPath.moveTo(p0.x, p0.y)
            secondaryPath.lineTo(p1.x, p1.y)
          }
          SegmentKind.IDEAL_COMPARISON -> Unit
        }
      }

      canvas.drawPath(primaryPath, glowPaint)
      canvas.drawPath(primaryPath, primaryPaint)
      canvas.drawPath(secondaryPath, secondaryPaint)

      // 3. Ghost ball & impact reticle
      val ghostNorm = plan.ghostBallCenter
      if (appearance.showGhostBall && ghostNorm != null) {
        val ghostPx = map.tableToScreenPixels(ghostNorm, w, h)
        val edgePx = map.tableToScreenPixels(Vec2(ghostNorm.x, ghostNorm.y + 0.0255f), w, h)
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
      }

      // 4. Pocket lock indicator
      plan.pocketPrediction?.let { pot ->
        val pocketPx = map.tableToScreenPixels(pot.entryPoint, w, h)
        pocketLockPaint.color =
          ColorUtils.setAlphaComponent(appearance.pocketLockColorArgb.toInt(), alphaInt)
        pocketLockPaint.strokeWidth = 3f * density
        canvas.drawCircle(pocketPx.x, pocketPx.y, 18f * density, pocketLockPaint)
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

/**
 * Manages the Android WindowManager TYPE_APPLICATION_OVERLAY trajectory canvas and compact
 * draggable floating HUD pill for live manual play.
 */
class OverlayController(
  private val context: Context,
  private val onToggleVisibility: () -> Unit,
  private val onAdjustAngle: (Float) -> Unit,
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

    val pill = buildFloatingPill()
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

  private fun buildFloatingPill(): View {
    val density = context.resources.displayMetrics.density
    val padH = (12 * density).toInt()
    val padV = (8 * density).toInt()

    val container =
      LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(padH, padV, padH, padV)
        setBackgroundColor(0xD90A1713.toInt())
      }

    fun makeActionChip(label: String, textColor: Int, onClick: () -> Unit): TextView =
      TextView(context).apply {
        text = label
        textSize = 12f
        setTextColor(textColor)
        setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
        setOnClickListener { onClick() }
      }

    val toggleChip = makeActionChip("HUD: ON", 0xFF00E5FF.toInt()) { onToggleVisibility() }
    visibilityLabel = toggleChip

    container.addView(toggleChip)
    container.addView(makeActionChip("-1°", 0xFFE2F1EC.toInt()) { onAdjustAngle(-1f) })
    container.addView(makeActionChip("+1°", 0xFFE2F1EC.toInt()) { onAdjustAngle(1f) })
    container.addView(makeActionChip("■", 0xFFFF5252.toInt()) { onStopSession() })

    var initialX = 0
    var initialY = 0
    var touchStartX = 0f
    var touchStartY = 0f

    container.setOnTouchListener { _, event ->
      val params = pillParams ?: return@setOnTouchListener false
      when (event.action) {
        MotionEvent.ACTION_DOWN -> {
          initialX = params.x
          initialY = params.y
          touchStartX = event.rawX
          touchStartY = event.rawY
          false
        }
        MotionEvent.ACTION_MOVE -> {
          params.x = initialX + (event.rawX - touchStartX).toInt()
          params.y = initialY + (event.rawY - touchStartY).toInt()
          runCatching { windowManager.updateViewLayout(container, params) }
          notifyExcludedRects()
          true
        }
        else -> false
      }
    }
    return container
  }
}
