package com.example.capture

import android.graphics.Bitmap
import android.graphics.Rect
import android.media.Image
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Reusable buffer pool to eliminate per-frame Bitmap and pixel array allocations during live
 * MediaProjection frame capture and OpenCV vision analysis.
 */
class FrameBufferPool {
  private var analysisBitmap: Bitmap? = null
  private var argbPixels: IntArray = IntArray(0)
  private var previousLumaSample: IntArray = IntArray(0)
  @Volatile private var isReleased: Boolean = false

  val width: Int
    get() = analysisBitmap?.width ?: 0

  val height: Int
    get() = analysisBitmap?.height ?: 0

  @Synchronized
  fun ensureCapacity(targetWidth: Int, targetHeight: Int): Bitmap {
    val existing = analysisBitmap
    if (existing != null && !existing.isRecycled && existing.width == targetWidth && existing.height == targetHeight) {
      return existing
    }
    existing?.recycle()
    val created = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    analysisBitmap = created
    val pixelCount = targetWidth * targetHeight
    if (argbPixels.size != pixelCount) {
      argbPixels = IntArray(pixelCount)
    }
    previousLumaSample = IntArray(64)
    return created
  }

  /**
   * Copies an RGBA_8888 [Image] into the pooled [Bitmap], respecting row padding/stride, and
   * masks out any self-owned overlay regions (e.g., floating HUD pill) so the vision pipeline
   * never processes its own overlay graphics.
   */
  @Synchronized
  fun copyImageToPooledBitmap(
    image: Image,
    excludedRectsInAnalysisCoords: List<Rect>,
  ): Bitmap? {
    if (isReleased) return null
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null

    val bitmap = ensureCapacity(width, height)
    if (bitmap.isRecycled) return null
    val buffer: ByteBuffer = plane.buffer
    val pixelStride = plane.pixelStride
    val rowStride = plane.rowStride
    val rowPadding = rowStride - pixelStride * width

    if (rowPadding == 0) {
      buffer.rewind()
      bitmap.copyPixelsFromBuffer(buffer)
    } else {
      // Stride-aware copy into reusable IntArray without intermediate Bitmap allocations
      buffer.rewind()
      val needed = width * height
      if (argbPixels.size != needed) {
        argbPixels = IntArray(needed)
      }
      val rowBytes = ByteArray(rowStride)
      for (y in 0 until height) {
        val toRead = minOf(rowStride, buffer.remaining())
        buffer.get(rowBytes, 0, toRead)
        val rowOffset = y * width
        var srcIdx = 0
        for (x in 0 until width) {
          val r = rowBytes[srcIdx].toInt() and 0xFF
          val g = rowBytes[srcIdx + 1].toInt() and 0xFF
          val b = rowBytes[srcIdx + 2].toInt() and 0xFF
          val a = rowBytes[srcIdx + 3].toInt() and 0xFF
          argbPixels[rowOffset + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
          srcIdx += pixelStride
        }
      }
      bitmap.setPixels(argbPixels, 0, width, 0, 0, width, height)
    }

    if (excludedRectsInAnalysisCoords.isNotEmpty()) {
      maskExcludedRegions(bitmap, excludedRectsInAnalysisCoords)
    }
    return bitmap
  }

  private fun maskExcludedRegions(bitmap: Bitmap, rects: List<Rect>) {
    val w = bitmap.width
    val h = bitmap.height
    for (rect in rects) {
      val left = rect.left.coerceIn(0, w)
      val top = rect.top.coerceIn(0, h)
      val right = rect.right.coerceIn(0, w)
      val bottom = rect.bottom.coerceIn(0, h)
      val rw = right - left
      val rh = bottom - top
      if (rw > 0 && rh > 0) {
        val count = rw * rh
        val maskBuf = if (argbPixels.size >= count) argbPixels else IntArray(count)
        maskBuf.fill(0xFF000000.toInt(), 0, count)
        bitmap.setPixels(maskBuf, 0, rw, left, top, rw, rh)
      }
    }
  }

  /**
   * Computes a fast 8x8 grid luminance delta against the prior sampled frame to drive adaptive
   * analysis frequency without running full OpenCV pipelines on static frames.
   */
  @Synchronized
  fun computeMotionScore(bitmap: Bitmap): Float {
    if (isReleased || bitmap.isRecycled) return 0f
    val w = bitmap.width
    val h = bitmap.height
    if (w < 8 || h < 8) return 1f
    var diffSum = 0L
    var idx = 0
    for (gy in 0 until 8) {
      val py = (gy * h) / 8 + h / 16
      for (gx in 0 until 8) {
        val px = (gx * w) / 8 + w / 16
        val pixel = bitmap.getPixel(px.coerceIn(0, w - 1), py.coerceIn(0, h - 1))
        val luma = (((pixel shr 16) and 0xFF) * 3 + ((pixel shr 8) and 0xFF) * 6 + (pixel and 0xFF)) / 10
        diffSum += abs(luma - previousLumaSample[idx])
        previousLumaSample[idx] = luma
        idx++
      }
    }
    return (diffSum / 64f) / 255f
  }

  @Synchronized
  fun resetForNewSession() {
    isReleased = false
    previousLumaSample.fill(0)
  }

  @Synchronized
  fun release() {
    isReleased = true
    analysisBitmap?.recycle()
    analysisBitmap = null
    argbPixels = IntArray(0)
  }
}

/**
 * Adaptive processing scheduler that lowers CV workload when the table is stationary and
 * increases responsiveness when balls or the cue stick are moving.
 */
class AdaptiveFrameScheduler(
  private var maxFps: Int = 20,
  private val minIdleIntervalMs: Long = 240L,
) {
  private var lastProcessedTimeMs: Long = 0L
  private var currentIntervalMs: Long = 50L
  private var staticStreakCount: Int = 0

  fun setMaxFps(fps: Int) {
    maxFps = fps.coerceIn(5, 30)
  }

  fun currentIntervalMs(): Long = currentIntervalMs

  fun shouldProcessFrame(nowMs: Long, motionScore: Float, lastLatencyMs: Double): Boolean {
    val minActiveInterval = (1000L / maxFps).coerceAtLeast(33L)
    val latencyGuard = (lastLatencyMs * 1.4).toLong().coerceAtLeast(minActiveInterval)

    currentIntervalMs =
      if (motionScore > 0.015f) {
        staticStreakCount = 0
        latencyGuard
      } else {
        staticStreakCount++
        val backoff = minActiveInterval + staticStreakCount * 25L
        backoff.coerceIn(latencyGuard, minIdleIntervalMs)
      }

    if (nowMs - lastProcessedTimeMs >= currentIntervalMs) {
      lastProcessedTimeMs = nowMs
      return true
    }
    return false
  }
}
