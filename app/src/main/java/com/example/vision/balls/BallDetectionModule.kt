package com.example.vision.balls

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.BallType
import com.example.model.DetectedBall
import com.example.model.Vec2
import com.example.vision.OpenCvRuntime
import com.example.vision.table.TableHomography
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Temporal tracker stabilizing ball coordinates across frames and preserving partially occluded
 * detections for brief intervals.
 */
class BallTracker {
  private data class TrackState(
    var ball: DetectedBall,
    var missedFrames: Int = 0,
  )

  private val tracks = mutableListOf<TrackState>()
  private var nextId = 1

  @Synchronized
  fun update(detections: List<DetectedBall>): List<DetectedBall> {
    val unmatchedTracks = tracks.toMutableList()
    val updatedTracks = mutableListOf<TrackState>()

    for (det in detections) {
      var bestTrack: TrackState? = null
      var bestDist = 0.045f
      for (t in unmatchedTracks) {
        val d = t.ball.centerNorm.distanceTo(det.centerNorm)
        if (d < bestDist) {
          bestDist = d
          bestTrack = t
        }
      }

      if (bestTrack != null) {
        unmatchedTracks.remove(bestTrack)
        val alpha = 0.65f
        val smoothedPos =
          Vec2(
            bestTrack.ball.centerNorm.x * (1f - alpha) + det.centerNorm.x * alpha,
            bestTrack.ball.centerNorm.y * (1f - alpha) + det.centerNorm.y * alpha,
          )
        val resolvedType =
          if (det.type == BallType.UNKNOWN && bestTrack.ball.type != BallType.UNKNOWN) {
            bestTrack.ball.type
          } else {
            det.type
          }
        val merged =
          det.copy(
            id = bestTrack.ball.id,
            centerNorm = smoothedPos,
            type = resolvedType,
          )
        updatedTracks.add(TrackState(merged, missedFrames = 0))
      } else {
        updatedTracks.add(TrackState(det.copy(id = nextId++), missedFrames = 0))
      }
    }

    // Retain briefly occluded tracks up to 2 frames with confidence decay
    for (stale in unmatchedTracks) {
      if (stale.missedFrames < 2) {
        updatedTracks.add(
          TrackState(
            ball = stale.ball.copy(
              confidence = (stale.ball.confidence * 0.72f).coerceAtLeast(0.25f),
              isOccluded = true,
            ),
            missedFrames = stale.missedFrames + 1,
          )
        )
      }
    }

    tracks.clear()
    tracks.addAll(updatedTracks)
    return tracks.map { it.ball }
  }

  @Synchronized
  fun reset() {
    tracks.clear()
    nextId = 1
  }
}

/**
 * Detects circular billiard balls inside the perspective-warped table ROI, estimates centers and
 * radii, classifies cue / solid / stripe / 8-ball, and tracks positions across frames.
 */
class BallDetectionModule {

  private val tracker = BallTracker()

  private var srcRgbaMat: Mat? = null
  private var warpedMat: Mat? = null
  private var grayMat: Mat? = null
  private var circlesMat: Mat? = null
  private var warpBitmap: Bitmap? = null
  private var warpPixels: IntArray = IntArray(WARP_W * WARP_H)
  private var screenPixels: IntArray = IntArray(0)

  fun detectBalls(
    bitmap: Bitmap,
    homography: TableHomography,
    dominantFeltHueOpenCv: Float,
    useTemporalTracking: Boolean = true,
  ): List<DetectedBall> {
    val rawDetections =
      if (OpenCvRuntime.isLoaded) {
        detectWithOpenCv(bitmap, homography, dominantFeltHueOpenCv)
      } else {
        detectWithPureKotlin(bitmap, homography, dominantFeltHueOpenCv)
      }
    return if (useTemporalTracking) tracker.update(rawDetections) else rawDetections
  }

  fun resetTracking() {
    tracker.reset()
  }

  private fun detectWithOpenCv(
    bitmap: Bitmap,
    homography: TableHomography,
    dominantFeltHueOpenCv: Float,
  ): List<DetectedBall> {
    val w = bitmap.width.toFloat()
    val h = bitmap.height.toFloat()

    val srcMat = srcRgbaMat ?: Mat().also { srcRgbaMat = it }
    val warped = warpedMat ?: Mat(WARP_H, WARP_W, CvType.CV_8UC4).also { warpedMat = it }
    val gray = grayMat ?: Mat().also { grayMat = it }
    val circles = circlesMat ?: Mat().also { circlesMat = it }

    Utils.bitmapToMat(bitmap, srcMat)

    val tl = homography.tableToScreenPixels(Vec2(0f, 0f), w, h)
    val tr = homography.tableToScreenPixels(Vec2(1f, 0f), w, h)
    val br = homography.tableToScreenPixels(Vec2(1f, 1f), w, h)
    val bl = homography.tableToScreenPixels(Vec2(0f, 1f), w, h)

    val srcQuad =
      MatOfPoint2f(
        Point(tl.x.toDouble(), tl.y.toDouble()),
        Point(tr.x.toDouble(), tr.y.toDouble()),
        Point(br.x.toDouble(), br.y.toDouble()),
        Point(bl.x.toDouble(), bl.y.toDouble()),
      )
    val dstQuad =
      MatOfPoint2f(
        Point(0.0, 0.0),
        Point(WARP_W.toDouble(), 0.0),
        Point(WARP_W.toDouble(), WARP_H.toDouble()),
        Point(0.0, WARP_H.toDouble()),
      )
    val transform = Imgproc.getPerspectiveTransform(srcQuad, dstQuad)
    try {
      Imgproc.warpPerspective(srcMat, warped, transform, Size(WARP_W.toDouble(), WARP_H.toDouble()))
    } finally {
      srcQuad.release()
      dstQuad.release()
      transform.release()
    }

    val wBitmap = ensureWarpBitmap()
    Utils.matToBitmap(warped, wBitmap)
    wBitmap.getPixels(warpPixels, 0, WARP_W, 0, 0, WARP_W, WARP_H)

    Imgproc.cvtColor(warped, gray, Imgproc.COLOR_RGBA2GRAY)
    Imgproc.GaussianBlur(gray, gray, Size(7.0, 7.0), 1.4)

    val minRadius = (WARP_H * 0.018).toInt().coerceAtLeast(5)
    val maxRadius = (WARP_H * 0.036).toInt().coerceAtLeast(minRadius + 4)

    Imgproc.HoughCircles(
      gray,
      circles,
      Imgproc.HOUGH_GRADIENT,
      1.15,
      minRadius * 1.9,
      95.0,
      20.0,
      minRadius,
      maxRadius,
    )

    val candidates = mutableListOf<DetectedBall>()
    val cols = circles.cols()
    val buf = FloatArray(3)
    for (i in 0 until cols) {
      circles.get(0, i, buf)
      val cx = buf[0]
      val cy = buf[1]
      val r = buf[2]
      val normPos = Vec2((cx / WARP_W).coerceIn(0f, 1f), (cy / WARP_H).coerceIn(0f, 1f))
      val normR = r / WARP_H.toFloat()

      val classification = classifyBallFromWarpPixels(cx, cy, r, dominantFeltHueOpenCv)
      if (classification.nonFeltRatio < 0.28f) continue

      val screenCenter = homography.tableToScreenPixels(normPos, w, h)
      val screenEdge = homography.tableToScreenPixels(Vec2(normPos.x, normPos.y + normR), w, h)
      val screenRadius = screenCenter.distanceTo(screenEdge).coerceAtLeast(4f)

      candidates.add(
        DetectedBall(
          id = i + 1,
          centerNorm = normPos,
          radiusNorm = normR,
          centerScreen = screenCenter,
          radiusScreen = screenRadius,
          type = classification.type,
          confidence = classification.confidence,
          isOccluded = classification.nonFeltRatio in 0.28f..0.52f,
          dominantHue = classification.dominantHue,
        )
      )
    }

    return ensureSingleCueBall(candidates)
  }

  /**
   * Pure Kotlin warped-table circular blob detector used when running in JVM/Robolectric tests
   * without native OpenCV shared libraries.
   */
  private fun detectWithPureKotlin(
    bitmap: Bitmap,
    homography: TableHomography,
    dominantFeltHueOpenCv: Float,
  ): List<DetectedBall> {
    val sw = bitmap.width
    val sh = bitmap.height
    val count = sw * sh
    if (screenPixels.size != count) {
      screenPixels = IntArray(count)
    }
    bitmap.getPixels(screenPixels, 0, sw, 0, 0, sw, sh)

    // Sample warped table into WARP_W x WARP_H buffer via homography
    for (wy in 0 until WARP_H) {
      val ny = (wy + 0.5f) / WARP_H
      val rowOff = wy * WARP_W
      for (wx in 0 until WARP_W) {
        val nx = (wx + 0.5f) / WARP_W
        val sp = homography.tableToScreenPixels(Vec2(nx, ny), sw.toFloat(), sh.toFloat())
        val sx = sp.x.roundToInt().coerceIn(0, sw - 1)
        val sy = sp.y.roundToInt().coerceIn(0, sh - 1)
        warpPixels[rowOff + wx] = screenPixels[sy * sw + sx]
      }
    }

    // Build foreground (non-felt) binary mask with 2px margin away from pockets
    val fg = BooleanArray(WARP_W * WARP_H)
    val hsv = FloatArray(3)
    val feltDeg = dominantFeltHueOpenCv * 2f
    for (y in 4 until WARP_H - 4) {
      val rowOff = y * WARP_W
      for (x in 4 until WARP_W - 4) {
        Color.colorToHSV(warpPixels[rowOff + x], hsv)
        val isFelt =
          hsv[1] > 0.28f &&
            hsv[2] > 0.14f &&
            (abs(hsv[0] - feltDeg) < 35f || abs(hsv[0] - feltDeg) > 325f)
        // Also ignore dark pocket holes at table corners/midpoints
        val nx = x.toFloat() / WARP_W
        val ny = y.toFloat() / WARP_H
        val nearPocket =
          ((nx < 0.04f || nx > 0.96f || abs(nx - 0.5f) < 0.035f) && (ny < 0.06f || ny > 0.94f))
        fg[rowOff + x] = !isFelt && !nearPocket
      }
    }

    // Connected components BFS on foreground pixels
    val visited = BooleanArray(WARP_W * WARP_H)
    val queue = IntArray(WARP_W * WARP_H)
    val detections = mutableListOf<DetectedBall>()
    val minArea = (WARP_H * 0.018f).let { it * it * 2.2f }.toInt().coerceAtLeast(35)
    val maxArea = (WARP_H * 0.045f).let { it * it * 4.5f }.toInt()

    var idCounter = 1
    for (idx in fg.indices) {
      if (!fg[idx] || visited[idx]) continue
      var head = 0
      var tail = 0
      queue[tail++] = idx
      visited[idx] = true

      var sumX = 0L
      var sumY = 0L
      var minX = WARP_W
      var maxX = 0
      var minY = WARP_H
      var maxY = 0
      var area = 0

      while (head < tail) {
        val cur = queue[head++]
        val cx = cur % WARP_W
        val cy = cur / WARP_W
        sumX += cx
        sumY += cy
        area++
        if (cx < minX) minX = cx
        if (cx > maxX) maxX = cx
        if (cy < minY) minY = cy
        if (cy > maxY) maxY = cy

        if (cx > 0) {
          val left = cur - 1
          if (fg[left] && !visited[left]) {
            visited[left] = true
            queue[tail++] = left
          }
        }
        if (cx < WARP_W - 1) {
          val right = cur + 1
          if (fg[right] && !visited[right]) {
            visited[right] = true
            queue[tail++] = right
          }
        }
        if (cy > 0) {
          val up = cur - WARP_W
          if (fg[up] && !visited[up]) {
            visited[up] = true
            queue[tail++] = up
          }
        }
        if (cy < WARP_H - 1) {
          val down = cur + WARP_W
          if (fg[down] && !visited[down]) {
            visited[down] = true
            queue[tail++] = down
          }
        }
      }

      if (area in minArea..maxArea) {
        val bw = (maxX - minX + 1).toFloat()
        val bh = (maxY - minY + 1).toFloat()
        val aspect = min(bw, bh) / max(bw, bh).coerceAtLeast(1f)
        if (aspect >= 0.45f) {
          val cx = sumX.toFloat() / area
          val cy = sumY.toFloat() / area
          val radiusPx = ((bw + bh) * 0.25f).coerceIn(WARP_H * 0.018f, WARP_H * 0.040f)
          val normPos = Vec2(cx / WARP_W, cy / WARP_H)
          val normR = radiusPx / WARP_H
          val cls = classifyBallFromWarpPixels(cx, cy, radiusPx, dominantFeltHueOpenCv)
          val sc = homography.tableToScreenPixels(normPos, sw.toFloat(), sh.toFloat())
          val se = homography.tableToScreenPixels(Vec2(normPos.x, normPos.y + normR), sw.toFloat(), sh.toFloat())
          detections.add(
            DetectedBall(
              id = idCounter++,
              centerNorm = normPos,
              radiusNorm = normR,
              centerScreen = sc,
              radiusScreen = sc.distanceTo(se).coerceAtLeast(4f),
              type = cls.type,
              confidence = cls.confidence,
              isOccluded = aspect < 0.72f,
              dominantHue = cls.dominantHue,
            )
          )
        }
      }
    }

    return ensureSingleCueBall(detections)
  }

  private data class ClassificationResult(
    val type: BallType,
    val confidence: Float,
    val nonFeltRatio: Float,
    val dominantHue: Float,
  )

  private fun classifyBallFromWarpPixels(
    cx: Float,
    cy: Float,
    radius: Float,
    dominantFeltHueOpenCv: Float,
  ): ClassificationResult {
    val sampleR = (radius * 0.78f).coerceAtLeast(3f)
    val x0 = (cx - sampleR).toInt().coerceIn(0, WARP_W - 1)
    val x1 = (cx + sampleR).toInt().coerceIn(0, WARP_W - 1)
    val y0 = (cy - sampleR).toInt().coerceIn(0, WARP_H - 1)
    val y1 = (cy + sampleR).toInt().coerceIn(0, WARP_H - 1)

    val hsv = FloatArray(3)
    val feltDeg = dominantFeltHueOpenCv * 2f

    var total = 0
    var nonFelt = 0
    var whiteCount = 0
    var darkCount = 0
    var vividCount = 0
    var hueSum = 0f

    for (y in y0..y1) {
      val dy = y - cy
      val rowOff = y * WARP_W
      for (x in x0..x1) {
        val dx = x - cx
        if (dx * dx + dy * dy > sampleR * sampleR) continue
        total++
        Color.colorToHSV(warpPixels[rowOff + x], hsv)
        val isFelt =
          hsv[1] > 0.28f &&
            hsv[2] > 0.14f &&
            (abs(hsv[0] - feltDeg) < 35f || abs(hsv[0] - feltDeg) > 325f)
        if (!isFelt) {
          nonFelt++
          when {
            hsv[1] < 0.25f && hsv[2] > 0.72f -> whiteCount++
            hsv[2] < 0.24f -> darkCount++
            hsv[1] >= 0.35f && hsv[2] >= 0.25f -> {
              vividCount++
              hueSum += hsv[0]
            }
          }
        }
      }
    }

    if (total == 0 || nonFelt == 0) {
      return ClassificationResult(BallType.UNKNOWN, 0.2f, 0f, 0f)
    }

    val nonFeltRatio = nonFelt.toFloat() / total
    val whiteRatio = whiteCount.toFloat() / nonFelt
    val darkRatio = darkCount.toFloat() / nonFelt
    val vividRatio = vividCount.toFloat() / nonFelt
    val meanHue = if (vividCount > 0) hueSum / vividCount else 0f

    val (type, clsConf) =
      when {
        whiteRatio >= 0.65f && vividRatio < 0.18f ->
          BallType.CUE to (0.65f + whiteRatio * 0.33f)
        darkRatio >= 0.52f ->
          BallType.EIGHT_BALL to (0.62f + darkRatio * 0.34f)
        whiteRatio in 0.22f..0.64f && vividRatio >= 0.18f ->
          BallType.STRIPE to (0.60f + min(whiteRatio, vividRatio) * 0.65f)
        vividRatio >= 0.42f ->
          BallType.SOLID to (0.62f + vividRatio * 0.34f)
        else ->
          BallType.UNKNOWN to 0.45f
      }

    val finalConf = (clsConf * (0.5f + 0.5f * nonFeltRatio)).coerceIn(0.25f, 0.98f)
    return ClassificationResult(type, finalConf, nonFeltRatio, meanHue)
  }

  private fun ensureSingleCueBall(balls: List<DetectedBall>): List<DetectedBall> {
    val cueCandidates = balls.filter { it.type == BallType.CUE }
    if (cueCandidates.size <= 1) return balls
    val bestCue = cueCandidates.maxByOrNull { it.confidence }
    return balls.map { b ->
      if (b.type == BallType.CUE && b !== bestCue) {
        b.copy(type = BallType.STRIPE, confidence = (b.confidence * 0.85f).coerceAtLeast(0.45f))
      } else {
        b
      }
    }
  }

  private fun ensureWarpBitmap(): Bitmap {
    val existing = warpBitmap
    if (existing != null && !existing.isRecycled) return existing
    return Bitmap.createBitmap(WARP_W, WARP_H, Bitmap.Config.ARGB_8888).also { warpBitmap = it }
  }

  fun release() {
    srcRgbaMat?.release()
    warpedMat?.release()
    grayMat?.release()
    circlesMat?.release()
    warpBitmap?.recycle()
    srcRgbaMat = null
    warpedMat = null
    grayMat = null
    circlesMat = null
    warpBitmap = null
  }

  companion object {
    const val WARP_W = 640
    const val WARP_H = 320
  }
}
