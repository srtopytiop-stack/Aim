package com.example.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class CaptureFrameEvent(
  val bitmap: Bitmap,
  val screenWidth: Int,
  val screenHeight: Int,
  val analysisWidth: Int,
  val analysisHeight: Int,
  val captureFps: Float,
  val processingFps: Float,
  val adaptiveIntervalMs: Long,
  val droppedFrames: Int,
  val memoryUsedMb: Float,
  val cpuTimeMs: Long,
  val timestampMs: Long,
)

enum class CaptureSessionState {
  IDLE,
  STARTING,
  ACTIVE,
  STOPPED,
  ERROR,
}

interface FrameAnalysisListener {
  fun onCapturedFrame(event: CaptureFrameEvent)
}

/**
 * Foreground Service managing the official Android MediaProjection lifecycle, VirtualDisplay,
 * orientation/resolution updates, reusable frame buffers, and background CV dispatch.
 */
class ScreenCaptureService : Service() {

  inner class LocalBinder : Binder() {
    fun getService(): ScreenCaptureService = this@ScreenCaptureService
  }

  private val binder = LocalBinder()
  private var mediaProjection: MediaProjection? = null
  private var virtualDisplay: VirtualDisplay? = null
  private var imageReader: ImageReader? = null
  private var captureThread: HandlerThread? = null
  private var captureHandler: Handler? = null

  private val bufferPool = FrameBufferPool()
  private val scheduler = AdaptiveFrameScheduler()
  private val isProcessingFrame = AtomicBoolean(false)

  private var screenWidth: Int = 1080
  private var screenHeight: Int = 2400
  private var screenDensityDpi: Int = 420
  private var analysisWidth: Int = 540
  private var analysisHeight: Int = 1200

  private var frameCount = 0
  private var processedCount = 0
  private var droppedFrames = 0
  private var fpsWindowStartMs = 0L
  private var currentCaptureFps = 0f
  private var currentProcessingFps = 0f
  private var lastAnalysisLatencyMs = 20.0

  @Volatile private var excludedOverlayRectsScreen: List<Rect> = emptyList()
  @Volatile private var frameListener: FrameAnalysisListener? = null

  private val _sessionState = MutableStateFlow(CaptureSessionState.IDLE)
  val sessionState: StateFlow<CaptureSessionState> = _sessionState.asStateFlow()

  private val _isCapturing = MutableStateFlow(false)
  val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

  private val projectionCallback =
    object : MediaProjection.Callback() {
      override fun onStop() {
        stopCaptureSession(removeForeground = true, finalState = CaptureSessionState.STOPPED)
        stopSelf()
      }
    }

  override fun onBind(intent: Intent?): IBinder = binder

  override fun onCreate() {
    super.onCreate()
    ensureNotificationChannel()
    refreshDisplayMetrics()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopCaptureFromClient()
        return START_NOT_STICKY
      }
      ACTION_START -> {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData: Intent? =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
          } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
          }

        if (resultCode == Activity.RESULT_OK && resultData != null) {
          _sessionState.value = CaptureSessionState.STARTING
          promoteToForeground()
          startMediaProjection(resultCode, resultData)
        } else {
          _sessionState.value = CaptureSessionState.ERROR
          stopSelf()
        }
      }
    }
    return START_NOT_STICKY
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    if (_isCapturing.value) {
      refreshDisplayMetrics()
      recreateVirtualDisplay()
    }
  }

  override fun onDestroy() {
    stopCaptureSession(removeForeground = true, finalState = CaptureSessionState.STOPPED, joinThread = true)
    bufferPool.release()
    super.onDestroy()
  }

  fun stopCaptureFromClient() {
    stopCaptureSession(removeForeground = true, finalState = CaptureSessionState.STOPPED, joinThread = false)
    stopSelf()
  }

  fun setFrameAnalysisListener(listener: FrameAnalysisListener?) {
    frameListener = listener
  }

  fun setExcludedOverlayRects(rectsInScreenCoords: List<Rect>) {
    excludedOverlayRectsScreen = rectsInScreenCoords
  }

  fun setMaxAdaptiveFps(fps: Int) {
    scheduler.setMaxFps(fps)
  }

  fun updateLastLatency(latencyMs: Double) {
    lastAnalysisLatencyMs = latencyMs
  }

  private fun promoteToForeground() {
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun startMediaProjection(resultCode: Int, data: Intent) {
    stopCaptureSession(removeForeground = false, finalState = CaptureSessionState.STARTING, joinThread = true)
    refreshDisplayMetrics()
    bufferPool.resetForNewSession()

    val projectionManager =
      getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    val projection = projectionManager.getMediaProjection(resultCode, data)
    if (projection == null) {
      _sessionState.value = CaptureSessionState.ERROR
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return
    }

    val thread = HandlerThread("PoolVisionCapture").apply { start() }
    captureThread = thread
    val handler = Handler(thread.looper)
    captureHandler = handler

    projection.registerCallback(projectionCallback, handler)
    mediaProjection = projection

    fpsWindowStartMs = SystemClock.elapsedRealtime()
    frameCount = 0
    processedCount = 0
    droppedFrames = 0
    _isCapturing.value = true
    _sessionState.value = CaptureSessionState.ACTIVE

    recreateVirtualDisplay()
  }

  private fun recreateVirtualDisplay() {
    virtualDisplay?.release()
    imageReader?.close()

    val scale = computeAnalysisScale(screenWidth, screenHeight)
    analysisWidth = (screenWidth * scale).toInt().coerceAtLeast(320)
    analysisHeight = (screenHeight * scale).toInt().coerceAtLeast(320)

    val reader =
      ImageReader.newInstance(analysisWidth, analysisHeight, PixelFormat.RGBA_8888, 2)
    reader.setOnImageAvailableListener({ r -> onImageAvailable(r) }, captureHandler)
    imageReader = reader

    virtualDisplay =
      mediaProjection?.createVirtualDisplay(
        "PoolVisionCaptureDisplay",
        analysisWidth,
        analysisHeight,
        screenDensityDpi,
        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
        reader.surface,
        null,
        captureHandler,
      )
  }

  private fun onImageAvailable(reader: ImageReader) {
    val image = try {
      reader.acquireLatestImage()
    } catch (_: IllegalStateException) {
      null
    } ?: return

    try {
      val nowMs = SystemClock.elapsedRealtime()
      frameCount++
      val windowElapsed = nowMs - fpsWindowStartMs
      if (windowElapsed >= 1000L) {
        currentCaptureFps = (frameCount * 1000f) / windowElapsed
        currentProcessingFps = (processedCount * 1000f) / windowElapsed
        frameCount = 0
        processedCount = 0
        fpsWindowStartMs = nowMs
      }

      if (!isProcessingFrame.compareAndSet(false, true)) {
        droppedFrames++
        return
      }

      try {
        val excludedScaled =
          excludedOverlayRectsScreen.map { rect ->
            val sx = analysisWidth.toFloat() / screenWidth.coerceAtLeast(1)
            val sy = analysisHeight.toFloat() / screenHeight.coerceAtLeast(1)
            Rect(
              (rect.left * sx).toInt(),
              (rect.top * sy).toInt(),
              (rect.right * sx).toInt(),
              (rect.bottom * sy).toInt(),
            )
          }
        val bitmap =
          try {
            bufferPool.copyImageToPooledBitmap(image, excludedScaled)
          } catch (_: IllegalStateException) {
            null
          }
        if (bitmap != null) {
          val motionScore = bufferPool.computeMotionScore(bitmap)
          if (scheduler.shouldProcessFrame(nowMs, motionScore, lastAnalysisLatencyMs)) {
            processedCount++
            val runtime = Runtime.getRuntime()
            val jvmUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)
            val nativeUsedMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
            val cpuMs = (Debug.threadCpuTimeNanos().coerceAtLeast(0L)) / 1_000_000L

            frameListener?.onCapturedFrame(
              CaptureFrameEvent(
                bitmap = bitmap,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                analysisWidth = analysisWidth,
                analysisHeight = analysisHeight,
                captureFps = currentCaptureFps,
                processingFps = currentProcessingFps,
                adaptiveIntervalMs = scheduler.currentIntervalMs(),
                droppedFrames = droppedFrames,
                memoryUsedMb = jvmUsedMb + nativeUsedMb,
                cpuTimeMs = cpuMs,
                timestampMs = nowMs,
              )
            )
          }
        }
      } finally {
        isProcessingFrame.set(false)
      }
    } finally {
      image.close()
    }
  }

  private fun stopCaptureSession(
    removeForeground: Boolean,
    finalState: CaptureSessionState = CaptureSessionState.STOPPED,
    joinThread: Boolean = false,
  ) {
    _isCapturing.value = false
    _sessionState.value = finalState
    captureHandler?.removeCallbacksAndMessages(null)
    virtualDisplay?.release()
    virtualDisplay = null
    imageReader?.close()
    imageReader = null
    mediaProjection?.unregisterCallback(projectionCallback)
    mediaProjection?.stop()
    mediaProjection = null
    val thread = captureThread
    thread?.quitSafely()
    if (joinThread && thread != null && Thread.currentThread() !== thread) {
      runCatching { thread.join(400L) }
    }
    captureThread = null
    captureHandler = null
    if (removeForeground) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    }
  }

  private fun refreshDisplayMetrics() {
    val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = wm.currentWindowMetrics.bounds
      screenWidth = bounds.width().coerceAtLeast(320)
      screenHeight = bounds.height().coerceAtLeast(320)
      screenDensityDpi = resources.configuration.densityDpi
    } else {
      val dm = DisplayMetrics()
      @Suppress("DEPRECATION")
      wm.defaultDisplay.getRealMetrics(dm)
      screenWidth = dm.widthPixels.coerceAtLeast(320)
      screenHeight = dm.heightPixels.coerceAtLeast(320)
      screenDensityDpi = dm.densityDpi
    }
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.capture_notification_channel),
          NotificationManager.IMPORTANCE_LOW,
        )
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, ScreenCaptureService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setContentTitle(getString(R.string.app_name))
      .setContentText(getString(R.string.capture_notification_text))
      .setSmallIcon(R.mipmap.ic_launcher)
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(0, getString(R.string.action_stop), stopIntent)
      .build()
  }

  companion object {
    const val ACTION_START = "com.example.capture.ACTION_START"
    const val ACTION_STOP = "com.example.capture.ACTION_STOP"
    const val EXTRA_RESULT_CODE = "extra_result_code"
    const val EXTRA_RESULT_DATA = "extra_result_data"
    private const val CHANNEL_ID = "pool_vision_capture_channel"
    private const val NOTIFICATION_ID = 4401

    fun computeAnalysisScale(width: Int, height: Int): Float {
      val maxDim = maxOf(width, height).coerceAtLeast(1)
      return (960f / maxDim).coerceIn(0.35f, 1.0f)
    }
  }
}
