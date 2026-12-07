package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FeltProfile
import com.example.model.OverlayAppearance
import com.example.model.PhysicsParameters
import com.example.model.SpinParameters
import com.example.model.TableCalibration
import com.example.model.Vec2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.poolVisionDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "pool_vision_settings")

data class UserSettings(
  val languageCode: String = "en",
  val overlayVisible: Boolean = true,
  val calibrationMode: Boolean = false,
  val manualAngleOffsetDeg: Float = 0f,
  val manualAimOverrideDeg: Float? = null,
  val adaptiveMaxFps: Int = 20,
  val autoDetectTable: Boolean = true,
  val appearance: OverlayAppearance = OverlayAppearance(),
  val physics: PhysicsParameters = PhysicsParameters(),
  val calibration: TableCalibration = TableCalibration(),
)

class PreferencesRepository(private val context: Context) {

  private object Keys {
    val LANGUAGE_CODE = stringPreferencesKey("language_code")
    val OVERLAY_VISIBLE = booleanPreferencesKey("overlay_visible")
    val CALIBRATION_MODE = booleanPreferencesKey("calibration_mode")
    val LINE_COLOR = longPreferencesKey("line_color_argb")
    val SECONDARY_COLOR = longPreferencesKey("secondary_color_argb")
    val OPACITY = floatPreferencesKey("overlay_opacity")
    val STROKE_WIDTH_DP = floatPreferencesKey("stroke_width_dp")
    val SHOW_GHOST_BALL = booleanPreferencesKey("show_ghost_ball")
    val SHOW_IDEAL_COMPARISON = booleanPreferencesKey("show_ideal_comparison")
    val SHOW_BALL_DIAGNOSTICS = booleanPreferencesKey("show_ball_diagnostics")
    val MANUAL_ANGLE_OFFSET = floatPreferencesKey("manual_angle_offset_deg")
    val BALL_RESTITUTION = floatPreferencesKey("ball_restitution")
    val CUSHION_RESTITUTION = floatPreferencesKey("cushion_restitution")
    val CLOTH_FRICTION = floatPreferencesKey("cloth_friction")
    val SPIN_ENGLISH = floatPreferencesKey("spin_english")
    val SPIN_FOLLOW_DRAW = floatPreferencesKey("spin_follow_draw")
    val ADAPTIVE_MAX_FPS = intPreferencesKey("adaptive_max_fps")
    val AUTO_DETECT_TABLE = booleanPreferencesKey("auto_detect_table")
    val FELT_PROFILE = stringPreferencesKey("felt_profile")
    val CORNERS_SERIALIZED = stringPreferencesKey("calibration_corners")
  }

  val settingsFlow: Flow<UserSettings> =
    context.poolVisionDataStore.data.map { prefs ->
      val corners =
        deserializeCorners(prefs[Keys.CORNERS_SERIALIZED])
          ?: TableCalibration.defaultNormalizedCorners()
      val feltProfile =
        prefs[Keys.FELT_PROFILE]?.let { runCatching { FeltProfile.valueOf(it) }.getOrNull() }
          ?: FeltProfile.AUTO_DETECT
      val showIdeal = prefs[Keys.SHOW_IDEAL_COMPARISON] ?: true

      UserSettings(
        languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
        overlayVisible = prefs[Keys.OVERLAY_VISIBLE] ?: true,
        calibrationMode = prefs[Keys.CALIBRATION_MODE] ?: false,
        manualAngleOffsetDeg = prefs[Keys.MANUAL_ANGLE_OFFSET] ?: 0f,
        adaptiveMaxFps = prefs[Keys.ADAPTIVE_MAX_FPS] ?: 20,
        autoDetectTable = prefs[Keys.AUTO_DETECT_TABLE] ?: true,
        appearance =
          OverlayAppearance(
            lineColorArgb = prefs[Keys.LINE_COLOR] ?: 0xFF00E5FF,
            secondaryColorArgb = prefs[Keys.SECONDARY_COLOR] ?: 0xFFFFB300,
            opacity = prefs[Keys.OPACITY] ?: 0.90f,
            strokeWidthDp = prefs[Keys.STROKE_WIDTH_DP] ?: 3.0f,
            showGhostBall = prefs[Keys.SHOW_GHOST_BALL] ?: true,
            showIdealComparison = showIdeal,
            showBallDiagnostics = prefs[Keys.SHOW_BALL_DIAGNOSTICS] ?: true,
            showCalibrationGrid = prefs[Keys.CALIBRATION_MODE] ?: false,
          ),
        physics =
          PhysicsParameters(
            ballRestitution = prefs[Keys.BALL_RESTITUTION] ?: 0.93f,
            cushionRestitution = prefs[Keys.CUSHION_RESTITUTION] ?: 0.84f,
            clothFriction = prefs[Keys.CLOTH_FRICTION] ?: 0.018f,
            spin =
              SpinParameters(
                english = prefs[Keys.SPIN_ENGLISH] ?: 0f,
                followDraw = prefs[Keys.SPIN_FOLLOW_DRAW] ?: 0f,
              ),
            showIdealComparison = showIdeal,
          ),
        calibration =
          TableCalibration(
            cornersNormScreen = corners,
            isAutoDetected = prefs[Keys.AUTO_DETECT_TABLE] ?: true,
            feltProfile = feltProfile,
          ),
      )
    }

  suspend fun setLanguage(code: String) {
    context.poolVisionDataStore.edit { it[Keys.LANGUAGE_CODE] = code }
  }

  suspend fun setOverlayVisible(visible: Boolean) {
    context.poolVisionDataStore.edit { it[Keys.OVERLAY_VISIBLE] = visible }
  }

  suspend fun setCalibrationMode(enabled: Boolean) {
    context.poolVisionDataStore.edit { it[Keys.CALIBRATION_MODE] = enabled }
  }

  suspend fun setLineColor(colorArgb: Long) {
    context.poolVisionDataStore.edit { it[Keys.LINE_COLOR] = colorArgb }
  }

  suspend fun setSecondaryColor(colorArgb: Long) {
    context.poolVisionDataStore.edit { it[Keys.SECONDARY_COLOR] = colorArgb }
  }

  suspend fun setOpacity(opacity: Float) {
    context.poolVisionDataStore.edit { it[Keys.OPACITY] = opacity.coerceIn(0.15f, 1.0f) }
  }

  suspend fun setStrokeWidthDp(widthDp: Float) {
    context.poolVisionDataStore.edit { it[Keys.STROKE_WIDTH_DP] = widthDp.coerceIn(1.5f, 8.0f) }
  }

  suspend fun setShowGhostBall(show: Boolean) {
    context.poolVisionDataStore.edit { it[Keys.SHOW_GHOST_BALL] = show }
  }

  suspend fun setShowIdealComparison(show: Boolean) {
    context.poolVisionDataStore.edit { it[Keys.SHOW_IDEAL_COMPARISON] = show }
  }

  suspend fun setShowBallDiagnostics(show: Boolean) {
    context.poolVisionDataStore.edit { it[Keys.SHOW_BALL_DIAGNOSTICS] = show }
  }

  suspend fun setManualAngleOffset(offsetDeg: Float) {
    context.poolVisionDataStore.edit {
      it[Keys.MANUAL_ANGLE_OFFSET] = offsetDeg.coerceIn(-45f, 45f)
    }
  }

  suspend fun setPhysicsCalibration(
    ballRestitution: Float,
    cushionRestitution: Float,
    clothFriction: Float,
    english: Float,
    followDraw: Float,
  ) {
    context.poolVisionDataStore.edit {
      it[Keys.BALL_RESTITUTION] = ballRestitution.coerceIn(0.70f, 1.0f)
      it[Keys.CUSHION_RESTITUTION] = cushionRestitution.coerceIn(0.65f, 0.98f)
      it[Keys.CLOTH_FRICTION] = clothFriction.coerceIn(0.005f, 0.06f)
      it[Keys.SPIN_ENGLISH] = english.coerceIn(-1f, 1f)
      it[Keys.SPIN_FOLLOW_DRAW] = followDraw.coerceIn(-1f, 1f)
    }
  }

  suspend fun setFeltProfile(profile: FeltProfile) {
    context.poolVisionDataStore.edit { it[Keys.FELT_PROFILE] = profile.name }
  }

  suspend fun setAutoDetectTable(auto: Boolean) {
    context.poolVisionDataStore.edit { it[Keys.AUTO_DETECT_TABLE] = auto }
  }

  suspend fun setCalibrationCorners(corners: List<Vec2>) {
    if (corners.size == 4) {
      context.poolVisionDataStore.edit { it[Keys.CORNERS_SERIALIZED] = serializeCorners(corners) }
    }
  }

  suspend fun setAdaptiveMaxFps(fps: Int) {
    context.poolVisionDataStore.edit { it[Keys.ADAPTIVE_MAX_FPS] = fps.coerceIn(5, 30) }
  }

  companion object {
    fun serializeCorners(corners: List<Vec2>): String =
      corners.joinToString(";") { "${it.x},${it.y}" }

    fun deserializeCorners(raw: String?): List<Vec2>? {
      if (raw.isNullOrBlank()) return null
      val parts = raw.split(";")
      if (parts.size != 4) return null
      val parsed =
        parts.mapNotNull { entry ->
          val coords = entry.split(",")
          if (coords.size != 2) return@mapNotNull null
          val x = coords[0].toFloatOrNull() ?: return@mapNotNull null
          val y = coords[1].toFloatOrNull() ?: return@mapNotNull null
          Vec2(x.coerceIn(0.01f, 0.99f), y.coerceIn(0.01f, 0.99f))
        }
      return if (parsed.size == 4) parsed else null
    }
  }
}
