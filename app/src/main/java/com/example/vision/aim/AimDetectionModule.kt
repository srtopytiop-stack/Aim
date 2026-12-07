package com.example.vision.aim

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.AimEstimate
import com.example.model.AimSource
import com.example.model.DetectedBall
import com.example.model.Vec2
import com.example.vision.table.TableHomography
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Estimates aiming direction around the cue ball from visible cue-stick / guideline visual cues,
 * applies temporal angular smoothing, and supports manual angle correction or full override.
 */
class AimDetectionModule {

  private var smoothedSin: Float? = null
  private var smoothedCos: Float? = null

  fun estimateAim(
    bitmap: Bitmap?,
    homography: TableHomography,
    cueBall: DetectedBall?,
    manualAngleOffsetDeg: Float,
    manualOverrideAngleDeg: Float?,
    aspectRatio: Float = 2.0f,
  ): AimEstimate? {
    val cue = cueBall ?: return null

    if (manualOverrideAngleDeg != null) {
      val finalDeg = normalizeDegrees(manualOverrideAngleDeg + manualAngleOffsetDeg)
      val rad = Math.toRadians(finalDeg.toDouble()).toFloat()
      return AimEstimate(
        cueBallCenter = cue.centerNorm,
        direction = Vec2.fromAngleRad(rad),
        confidence = 1.0f,
        source = AimSource.MANUAL_OVERRIDE,
        rawAngleDeg = manualOverrideAngleDeg,
        manualOffsetDeg = manualAngleOffsetDeg,
      )
    }

    val visualDetection =
      if (bitmap != null) {
        detectVisualAimAroundCue(bitmap, homography, cue.centerNorm, cue.radiusNorm, aspectRatio)
      } else {
        null
      }

    val (rawDeg, conf, source) =
      visualDetection ?: Triple(0f, 0.35f, AimSource.AIM_LINE_PROJECTION)

    val radRaw = Math.toRadians(rawDeg.toDouble()).toFloat()
    val s = sin(radRaw)
    val c = cos(radRaw)
    val alpha = 0.55f
    val nextSin = smoothedSin?.let { it * (1f - alpha) + s * alpha } ?: s
    val nextCos = smoothedCos?.let { it * (1f - alpha) + c * alpha } ?: c
    smoothedSin = nextSin
    smoothedCos = nextCos

    val smoothedDeg = normalizeDegrees(Math.toDegrees(atan2(nextSin, nextCos).toDouble()).toFloat())
    val correctedDeg = normalizeDegrees(smoothedDeg + manualAngleOffsetDeg)
    val finalRad = Math.toRadians(correctedDeg.toDouble()).toFloat()

    return AimEstimate(
      cueBallCenter = cue.centerNorm,
      direction = Vec2.fromAngleRad(finalRad),
      confidence = conf,
      source = source,
      rawAngleDeg = smoothedDeg,
      manualOffsetDeg = manualAngleOffsetDeg,
    )
  }

  fun reset() {
    smoothedSin = null
    smoothedCos = null
  }

  /**
   * Scans radial sectors around the cue ball in isotropic table coordinates looking for either a
   * bright dotted aiming guide ahead of the ball or a cue-stick shaft behind the ball.
   */
  private fun detectVisualAimAroundCue(
    bitmap: Bitmap,
    homography: TableHomography,
    cueCenterNorm: Vec2,
    cueRadiusNorm: Float,
    aspectRatio: Float,
  ): Triple<Float, Float, AimSource>? {
    val sw = bitmap.width
    val sh = bitmap.height
    if (sw <= 16 || sh <= 16) return null

    val sectorScores = FloatArray(72) // 5-degree steps around 360 deg
    val hsv = FloatArray(3)
    val rIso = cueRadiusNorm.coerceAtLeast(0.02f)

    for (sector in 0 until 72) {
      val angleRad = (sector * 5.0 * PI / 180.0).toFloat()
      val dx = cos(angleRad)
      val dy = sin(angleRad)

      var brightLineHits = 0
      var stickShaftHits = 0

      // Sample 12 steps along ray from 1.6R to 8.0R
      for (step in 1..12) {
        val distIso = rIso * (1.3f + step * 0.55f)
        val nx = cueCenterNorm.x + (dx * distIso) / aspectRatio
        val ny = cueCenterNorm.y + dy * distIso
        if (nx !in 0.01f..0.99f || ny !in 0.01f..0.99f) break

        val px = homography.tableToScreenPixels(Vec2(nx, ny), sw.toFloat(), sh.toFloat())
        val ix = px.x.roundToInt().coerceIn(0, sw - 1)
        val iy = px.y.roundToInt().coerceIn(0, sh - 1)
        Color.colorToHSV(bitmap.getPixel(ix, iy), hsv)

        // Bright white/cyan aiming projection line ahead of cue ball
        if (hsv[2] > 0.78f && hsv[1] < 0.45f) {
          brightLineHits++
        }
        // Wooden / carbon cue stick shaft behind cue ball (low-medium saturation warm wood or dark shaft)
        if (hsv[0] in 15f..48f && hsv[1] in 0.25f..0.75f && hsv[2] > 0.35f) {
          stickShaftHits++
        }
      }

      // If stick is detected at angle theta, aiming direction is theta + 180 deg
      val oppositeSector = (sector + 36) % 72
      sectorScores[sector] += brightLineHits * 1.4f
      sectorScores[oppositeSector] += stickShaftHits * 1.1f
    }

    var bestSector = 0
    var bestScore = 0f
    var secondScore = 0f
    for (i in sectorScores.indices) {
      val s = sectorScores[i]
      if (s > bestScore) {
        secondScore = bestScore
        bestScore = s
        bestSector = i
      } else if (s > secondScore) {
        secondScore = s
      }
    }

    if (bestScore < 3.0f) return null
    val separation = ((bestScore - secondScore) / bestScore.coerceAtLeast(1f)).coerceIn(0.1f, 1f)
    val conf = (0.48f + separation * 0.45f).coerceIn(0.45f, 0.94f)
    val deg = bestSector * 5f
    return Triple(deg, conf, AimSource.CUE_STICK_VISION)
  }

  companion object {
    fun normalizeDegrees(deg: Float): Float {
      var d = deg % 360f
      if (d < 0f) d += 360f
      return d
    }
  }
}
