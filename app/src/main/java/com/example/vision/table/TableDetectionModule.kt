package com.example.vision.table

import android.graphics.Bitmap
import com.example.model.FeltProfile
import com.example.model.PocketLocation
import com.example.model.TableCalibration
import com.example.model.Vec2
import com.example.vision.OpenCvRuntime
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 3x3 Projective Homography between normalized screen coordinates [0..1, 0..1] and
 * normalized playable table coordinates [0..1, 0..1].
 *
 * Uses pure Kotlin 8-DOF Direct Linear Transform (DLT) with Gaussian elimination so coordinate
 * mapping works identically on Android devices and pure JVM/Robolectric tests.
 */
class TableHomography private constructor(
  private val screenToTableM: DoubleArray,
  private val tableToScreenM: DoubleArray,
) {

  fun screenNormToTable(screenNorm: Vec2): Vec2 = applyHomography(screenToTableM, screenNorm)

  fun tableToScreenNorm(tableNorm: Vec2): Vec2 = applyHomography(tableToScreenM, tableNorm)

  fun screenPixelsToTable(px: Vec2, screenWidth: Float, screenHeight: Float): Vec2 {
    val nx = px.x / screenWidth.coerceAtLeast(1f)
    val ny = px.y / screenHeight.coerceAtLeast(1f)
    return screenNormToTable(Vec2(nx, ny))
  }

  fun tableToScreenPixels(tableNorm: Vec2, screenWidth: Float, screenHeight: Float): Vec2 {
    val sn = tableToScreenNorm(tableNorm)
    return Vec2(sn.x * screenWidth, sn.y * screenHeight)
  }

  private fun applyHomography(m: DoubleArray, p: Vec2): Vec2 {
    val x = p.x.toDouble()
    val y = p.y.toDouble()
    val w = m[6] * x + m[7] * y + m[8]
    val safeW = if (abs(w) < 1e-9) 1e-9 else w
    val ox = (m[0] * x + m[1] * y + m[2]) / safeW
    val oy = (m[3] * x + m[4] * y + m[5]) / safeW
    return Vec2(ox.toFloat(), oy.toFloat())
  }

  companion object {
    private val TABLE_CORNERS =
      listOf(
        Vec2(0f, 0f), // top-left
        Vec2(1f, 0f), // top-right
        Vec2(1f, 1f), // bottom-right
        Vec2(0f, 1f), // bottom-left
      )

    fun fromScreenNormCorners(corners: List<Vec2>): TableHomography {
      val safeCorners =
        if (corners.size == 4) corners else TableCalibration.defaultNormalizedCorners()
      val s2t = solveHomography(safeCorners, TABLE_CORNERS)
      val t2s = solveHomography(TABLE_CORNERS, safeCorners)
      return TableHomography(s2t, t2s)
    }

    private fun solveHomography(src: List<Vec2>, dst: List<Vec2>): DoubleArray {
      // 8x9 augmented matrix for 8 unknowns h0..h7 (h8 = 1)
      val a = Array(8) { DoubleArray(9) }
      for (i in 0 until 4) {
        val sx = src[i].x.toDouble()
        val sy = src[i].y.toDouble()
        val dx = dst[i].x.toDouble()
        val dy = dst[i].y.toDouble()

        val r0 = i * 2
        a[r0][0] = sx
        a[r0][1] = sy
        a[r0][2] = 1.0
        a[r0][3] = 0.0
        a[r0][4] = 0.0
        a[r0][5] = 0.0
        a[r0][6] = -dx * sx
        a[r0][7] = -dx * sy
        a[r0][8] = dx

        val r1 = r0 + 1
        a[r1][0] = 0.0
        a[r1][1] = 0.0
        a[r1][2] = 0.0
        a[r1][3] = sx
        a[r1][4] = sy
        a[r1][5] = 1.0
        a[r1][6] = -dy * sx
        a[r1][7] = -dy * sy
        a[r1][8] = dy
      }

      // Gaussian elimination with partial pivoting
      for (col in 0 until 8) {
        var pivot = col
        var maxVal = abs(a[col][col])
        for (row in col + 1 until 8) {
          val v = abs(a[row][col])
          if (v > maxVal) {
            maxVal = v
            pivot = row
          }
        }
        if (pivot != col) {
          val tmp = a[col]
          a[col] = a[pivot]
          a[pivot] = tmp
        }
        val diag = if (abs(a[col][col]) < 1e-12) 1e-12 else a[col][col]
        for (k in col until 9) {
          a[col][k] /= diag
        }
        for (row in 0 until 8) {
          if (row == col) continue
          val factor = a[row][col]
          for (k in col until 9) {
            a[row][k] -= factor * a[col][k]
          }
        }
      }

      return doubleArrayOf(
        a[0][8], a[1][8], a[2][8],
        a[3][8], a[4][8], a[5][8],
        a[6][8], a[7][8], 1.0,
      )
    }
  }
}

data class TableDetectionResult(
  val detected: Boolean,
  val confidence: Float,
  val cornersNormScreen: List<Vec2>,
  val homography: TableHomography,
  val pockets: List<PocketLocation>,
  val dominantFeltHue: Float,
)

/**
 * Detects the playable billiards table surface, six pockets, and screen<->table homography.
 * Uses OpenCV contour + polygon approximation when available on-device, with a deterministic
 * pure-Kotlin HSV segmentation fallback for headless JVM/Robolectric testing.
 */
class TableDetectionModule {

  // Reusable OpenCV scratch Mats (lazily initialized only when OpenCV is loaded)
  private var rgbaMat: Mat? = null
  private var rgbMat: Mat? = null
  private var hsvMat: Mat? = null
  private var maskMat: Mat? = null
  private var morphKernel: Mat? = null
  private var fallbackPixels: IntArray = IntArray(0)

  fun detectTable(
    bitmap: Bitmap,
    calibration: TableCalibration,
    autoDetect: Boolean,
  ): TableDetectionResult {
    val pockets = standardPockets()
    if (!autoDetect) {
      val homography = TableHomography.fromScreenNormCorners(calibration.cornersNormScreen)
      return TableDetectionResult(
        detected = true,
        confidence = 0.95f,
        cornersNormScreen = calibration.cornersNormScreen,
        homography = homography,
        pockets = pockets,
        dominantFeltHue = defaultHueForProfile(calibration.feltProfile),
      )
    }

    return if (OpenCvRuntime.isLoaded) {
      detectWithOpenCv(bitmap, calibration, pockets)
    } else {
      detectWithFallbackPixelScanner(bitmap, calibration, pockets)
    }
  }

  private fun detectWithOpenCv(
    bitmap: Bitmap,
    calibration: TableCalibration,
    pockets: List<PocketLocation>,
  ): TableDetectionResult {
    val w = bitmap.width
    val h = bitmap.height
    val rgba = rgbaMat ?: Mat().also { rgbaMat = it }
    val rgb = rgbMat ?: Mat().also { rgbMat = it }
    val hsv = hsvMat ?: Mat().also { hsvMat = it }
    val mask = maskMat ?: Mat().also { maskMat = it }
    val kernel =
      morphKernel ?: Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)).also {
        morphKernel = it
      }

    Utils.bitmapToMat(bitmap, rgba)
    Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
    Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)

    val (lower, upper, hueCenter) = resolveOpenCvHsvRange(hsv, calibration.feltProfile)
    Core.inRange(hsv, lower, upper, mask)
    Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
    Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)

    val contours = ArrayList<MatOfPoint>()
    val hierarchy = Mat()
    try {
      Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
    } finally {
      hierarchy.release()
    }

    val frameArea = (w * h).toDouble().coerceAtLeast(1.0)
    var bestArea = 0.0
    var bestQuad: List<Vec2>? = null

    try {
      for (contour in contours) {
        val area = Imgproc.contourArea(contour)
        if (area < frameArea * 0.14 || area <= bestArea) {
          continue
        }
        val pts2f = MatOfPoint2f(*contour.toArray())
        val approx = MatOfPoint2f()
        try {
          val peri = Imgproc.arcLength(pts2f, true)
          Imgproc.approxPolyDP(pts2f, approx, 0.025 * peri, true)

          val approxPts = approx.toArray()
          val candidateCorners =
            if (approxPts.size == 4) {
              approxPts.map { Vec2((it.x / w).toFloat(), (it.y / h).toFloat()) }
            } else {
              val rect = Imgproc.minAreaRect(pts2f)
              val box = arrayOfNulls<Point>(4)
              rect.points(box)
              box.filterNotNull().map { Vec2((it.x / w).toFloat(), (it.y / h).toFloat()) }
            }

          if (candidateCorners.size == 4) {
            bestArea = area
            bestQuad = orderCorners(candidateCorners)
          }
        } finally {
          pts2f.release()
          approx.release()
        }
      }
    } finally {
      for (contour in contours) {
        contour.release()
      }
    }

    return if (bestQuad != null) {
      val areaRatio = (bestArea / frameArea).toFloat()
      val conf = (0.55f + (areaRatio * 0.65f)).coerceIn(0.55f, 0.98f)
      TableDetectionResult(
        detected = true,
        confidence = conf,
        cornersNormScreen = bestQuad,
        homography = TableHomography.fromScreenNormCorners(bestQuad),
        pockets = pockets,
        dominantFeltHue = hueCenter,
      )
    } else {
      val fallbackCorners = calibration.cornersNormScreen
      TableDetectionResult(
        detected = false,
        confidence = 0.20f,
        cornersNormScreen = fallbackCorners,
        homography = TableHomography.fromScreenNormCorners(fallbackCorners),
        pockets = pockets,
        dominantFeltHue = hueCenter,
      )
    }
  }

  private fun detectWithFallbackPixelScanner(
    bitmap: Bitmap,
    calibration: TableCalibration,
    pockets: List<PocketLocation>,
  ): TableDetectionResult {
    val w = bitmap.width
    val h = bitmap.height
    val count = w * h
    if (fallbackPixels.size != count) {
      fallbackPixels = IntArray(count)
    }
    bitmap.getPixels(fallbackPixels, 0, w, 0, 0, w, h)

    val step = max(1, min(w, h) / 140)
    var minX = w
    var maxX = 0
    var minY = h
    var maxY = 0
    var feltSamples = 0
    var totalSamples = 0
    val hsv = FloatArray(3)

    for (y in 0 until h step step) {
      val rowOffset = y * w
      for (x in 0 until w step step) {
        totalSamples++
        val pixel = fallbackPixels[rowOffset + x]
        android.graphics.Color.colorToHSV(pixel, hsv)
        if (matchesFeltProfile(hsv[0], hsv[1], hsv[2], calibration.feltProfile)) {
          feltSamples++
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
      }
    }

    val feltRatio = feltSamples.toFloat() / totalSamples.coerceAtLeast(1)
    if (feltRatio > 0.12f && maxX > minX + w / 5 && maxY > minY + h / 5) {
      val corners =
        listOf(
          Vec2(minX.toFloat() / w, minY.toFloat() / h),
          Vec2(maxX.toFloat() / w, minY.toFloat() / h),
          Vec2(maxX.toFloat() / w, maxY.toFloat() / h),
          Vec2(minX.toFloat() / w, maxY.toFloat() / h),
        )
      val conf = (0.55f + feltRatio * 0.6f).coerceIn(0.55f, 0.96f)
      return TableDetectionResult(
        detected = true,
        confidence = conf,
        cornersNormScreen = corners,
        homography = TableHomography.fromScreenNormCorners(corners),
        pockets = pockets,
        dominantFeltHue = defaultHueForProfile(calibration.feltProfile),
      )
    }

    val fallbackCorners = calibration.cornersNormScreen
    return TableDetectionResult(
      detected = false,
      confidence = 0.18f,
      cornersNormScreen = fallbackCorners,
      homography = TableHomography.fromScreenNormCorners(fallbackCorners),
      pockets = pockets,
      dominantFeltHue = defaultHueForProfile(calibration.feltProfile),
    )
  }

  private fun resolveOpenCvHsvRange(
    hsv: Mat,
    profile: FeltProfile,
  ): Triple<Scalar, Scalar, Float> {
    return when (profile) {
      FeltProfile.EMERALD_GREEN -> Triple(Scalar(38.0, 55.0, 35.0), Scalar(92.0, 255.0, 255.0), 68f)
      FeltProfile.TOURNAMENT_BLUE -> Triple(Scalar(94.0, 65.0, 40.0), Scalar(126.0, 255.0, 255.0), 108f)
      FeltProfile.BURGUNDY_CLOTH -> Triple(Scalar(160.0, 60.0, 35.0), Scalar(179.0, 255.0, 240.0), 172f)
      FeltProfile.AUTO_DETECT -> {
        // Sample center ROI of the image to infer dominant saturated cloth hue
        val rows = hsv.rows()
        val cols = hsv.cols()
        val cyStart = (rows * 0.30).toInt()
        val cyEnd = (rows * 0.70).toInt()
        val cxStart = (cols * 0.25).toInt()
        val cxEnd = (cols * 0.75).toInt()
        val bins = IntArray(36) // 5-degree OpenCV hue bins (0..180)
        val pixel = ByteArray(3)
        val stepY = max(1, (cyEnd - cyStart) / 24)
        val stepX = max(1, (cxEnd - cxStart) / 24)
        for (y in cyStart until cyEnd step stepY) {
          for (x in cxStart until cxEnd step stepX) {
            hsv.get(y, x, pixel)
            val hVal = pixel[0].toInt() and 0xFF
            val sVal = pixel[1].toInt() and 0xFF
            val vVal = pixel[2].toInt() and 0xFF
            if (sVal >= 55 && vVal >= 35) {
              val bin = (hVal / 5).coerceIn(0, 35)
              bins[bin]++
            }
          }
        }
        var bestBin = 13 // ~65 in OpenCV H (green)
        var bestCount = 0
        for (b in bins.indices) {
          if (bins[b] > bestCount) {
            bestCount = bins[b]
            bestBin = b
          }
        }
        val peakHue = (bestBin * 5 + 2).toDouble()
        val lowH = (peakHue - 18.0).coerceAtLeast(0.0)
        val highH = (peakHue + 18.0).coerceAtMost(179.0)
        Triple(Scalar(lowH, 50.0, 35.0), Scalar(highH, 255.0, 255.0), peakHue.toFloat())
      }
    }
  }

  private fun matchesFeltProfile(hDeg: Float, s: Float, v: Float, profile: FeltProfile): Boolean {
    if (s < 0.25f || v < 0.14f) return false
    return when (profile) {
      FeltProfile.EMERALD_GREEN -> hDeg in 85f..175f
      FeltProfile.TOURNAMENT_BLUE -> hDeg in 185f..245f
      FeltProfile.BURGUNDY_CLOTH -> hDeg >= 325f || hDeg <= 18f
      FeltProfile.AUTO_DETECT -> (hDeg in 85f..175f) || (hDeg in 185f..245f)
    }
  }

  private fun defaultHueForProfile(profile: FeltProfile): Float =
    when (profile) {
      FeltProfile.EMERALD_GREEN, FeltProfile.AUTO_DETECT -> 68f
      FeltProfile.TOURNAMENT_BLUE -> 108f
      FeltProfile.BURGUNDY_CLOTH -> 172f
    }

  fun release() {
    rgbaMat?.release()
    rgbMat?.release()
    hsvMat?.release()
    maskMat?.release()
    morphKernel?.release()
    rgbaMat = null
    rgbMat = null
    hsvMat = null
    maskMat = null
    morphKernel = null
  }

  companion object {
    fun standardPockets(): List<PocketLocation> =
      listOf(
        PocketLocation(0, "pocket_tl", Vec2(0.0f, 0.0f), 0.044f, isCorner = true),
        PocketLocation(1, "pocket_tm", Vec2(0.5f, 0.0f), 0.042f, isCorner = false),
        PocketLocation(2, "pocket_tr", Vec2(1.0f, 0.0f), 0.044f, isCorner = true),
        PocketLocation(3, "pocket_bl", Vec2(0.0f, 1.0f), 0.044f, isCorner = true),
        PocketLocation(4, "pocket_bm", Vec2(0.5f, 1.0f), 0.042f, isCorner = false),
        PocketLocation(5, "pocket_br", Vec2(1.0f, 1.0f), 0.044f, isCorner = true),
      )

    /**
     * Orders 4 corners consistently as [topLeft, topRight, bottomRight, bottomLeft].
     */
    fun orderCorners(points: List<Vec2>): List<Vec2> {
      require(points.size == 4) { "Expected 4 corners" }
      val sortedBySum = points.sortedBy { it.x + it.y }
      val topLeft = sortedBySum.first()
      val bottomRight = sortedBySum.last()
      val remaining = points.filter { it !== topLeft && it !== bottomRight }
      if (remaining.size != 2) {
        return TableCalibration.defaultNormalizedCorners()
      }
      val sortedByDiff = remaining.sortedBy { it.y - it.x }
      val topRight = sortedByDiff.first()
      val bottomLeft = sortedByDiff.last()
      return listOf(topLeft, topRight, bottomRight, bottomLeft)
    }
  }
}
