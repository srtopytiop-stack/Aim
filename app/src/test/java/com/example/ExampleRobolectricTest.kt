package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.UserSettings
import com.example.model.BallType
import com.example.model.FeltProfile
import com.example.model.TableCalibration
import com.example.model.Vec2
import com.example.overlay.TrajectoryOverlayView
import com.example.vision.PoolVisionPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Pool Vision", appName)
  }

  @Test
  fun `vision pipeline detects table balls aim and trajectory from synthetic screenshot`() {
    val width = 800
    val height = 460
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Outer dark screen background
    canvas.drawColor(Color.rgb(18, 20, 22))

    // Table rails
    paint.color = Color.rgb(75, 42, 24)
    canvas.drawRect(60f, 50f, 740f, 410f, paint)

    // Emerald green tournament felt playable area: X in [80..720], Y in [70..390]
    paint.color = Color.rgb(16, 118, 62)
    canvas.drawRect(80f, 70f, 720f, 390f, paint)

    // 6 dark pocket circles
    paint.color = Color.rgb(5, 8, 6)
    val pockets = listOf(
      80f to 70f, 400f to 70f, 720f to 70f,
      80f to 390f, 400f to 390f, 720f to 390f,
    )
    for ((px, py) in pockets) {
      canvas.drawCircle(px, py, 14f, paint)
    }

    // Cue ball at normalized (0.25, 0.50) -> px (240, 230)
    val ballRadius = 11f
    paint.color = Color.rgb(245, 248, 246)
    canvas.drawCircle(240f, 230f, ballRadius, paint)

    // Bright white aiming line pointing right toward solid ball
    paint.color = Color.rgb(248, 250, 252)
    paint.strokeWidth = 3f
    canvas.drawLine(255f, 230f, 480f, 230f, paint)

    // Solid yellow/orange ball at normalized (0.65, 0.50) -> px (496, 230)
    paint.color = Color.rgb(255, 165, 0)
    canvas.drawCircle(496f, 230f, ballRadius, paint)

    // 8-ball at normalized (0.78, 0.30) -> px (579, 166)
    paint.color = Color.rgb(12, 14, 18)
    canvas.drawCircle(579f, 166f, ballRadius, paint)

    val pipeline = PoolVisionPipeline()
    val settings =
      UserSettings(
        autoDetectTable = true,
        calibration = TableCalibration(feltProfile = FeltProfile.EMERALD_GREEN),
      )

    val (snapshot, homography) =
      try {
        pipeline.processFrame(bitmap, settings, isLiveCapture = false)
      } finally {
        bitmap.recycle()
      }

    assertTrue("Table felt should be detected", snapshot.tableDetected)
    assertTrue("Table confidence should be > 0.5", snapshot.tableConfidence > 0.5f)
    assertEquals(6, snapshot.pockets.size)
    assertTrue("Should detect cue and object balls", snapshot.balls.size >= 2)
    assertTrue("Cue ball should be classified", snapshot.balls.any { it.type == BallType.CUE })
    assertNotNull("Aim estimate should be produced", snapshot.aimEstimate)
    assertNotNull("Trajectory plan should be computed", snapshot.trajectoryPlan)

    // Verify OverlayRenderer View renders cleanly without throwing
    val context = ApplicationProvider.getApplicationContext<Context>()
    val overlayView = TrajectoryOverlayView(context)
    overlayView.layout(0, 0, width, height)
    overlayView.updateState(snapshot, settings.appearance, homography, overlayVisible = true)
    val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
      overlayView.draw(Canvas(outBitmap))
    } finally {
      outBitmap.recycle()
    }
  }

  @Test
  fun `compose ui navigates tabs and toggles arabic rtl mode`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("start_stop_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("overlay_visibility_toggle").assertIsDisplayed()

    // Switch language to Arabic and wait for DataStore preference update
    composeTestRule.onNodeWithTag("language_toggle_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithText("بدء الالتقاط والتراكب").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("بدء الالتقاط والتراكب").assertIsDisplayed()

    // Navigate to Calibration tab and Diagnostics tab
    composeTestRule.onNodeWithTag("nav_tab_calibration").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("calibration_mode_toggle").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_diagnostics").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("diagnostics_list").performScrollToNode(hasTestTag("run_benchmark_button"))
    composeTestRule.onNodeWithTag("run_benchmark_button").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithText("نتيجة اختبار الدقة الاصطناعي").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("benchmark_report_card").assertIsDisplayed()
  }
}
