package com.example.vision

import android.util.Log
import org.opencv.android.OpenCVLoader

object OpenCvRuntime {
  @Volatile
  var isLoaded: Boolean = false
    private set

  fun ensureInitialized(): Boolean {
    if (isLoaded) return true
    val loaded =
      try {
        OpenCVLoader.initLocal()
      } catch (t: Throwable) {
        Log.w("OpenCvRuntime", "OpenCV native init unavailable in this environment: ${t.message}")
        false
      }
    isLoaded = loaded
    return loaded
  }
}
