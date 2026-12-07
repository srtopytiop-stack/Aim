package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.PoolVisionUiState
import com.example.model.FeltProfile
import com.example.model.Vec2
import com.example.ui.AppStrings
import com.example.ui.components.InteractiveTablePreview
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalibrationStyleScreen(
  state: PoolVisionUiState,
  strings: AppStrings,
  onSetCalibrationMode: (Boolean) -> Unit,
  onSetAutoDetectTable: (Boolean) -> Unit,
  onSetFeltProfile: (FeltProfile) -> Unit,
  onCornerDragged: (Int, Vec2) -> Unit,
  onResetCorners: () -> Unit,
  onSetPrimaryColor: (Long) -> Unit,
  onSetSecondaryColor: (Long) -> Unit,
  onSetOpacity: (Float) -> Unit,
  onSetStrokeWidth: (Float) -> Unit,
  onSetShowGhostBall: (Boolean) -> Unit,
  onSetShowIdealComparison: (Boolean) -> Unit,
  onSetShowBallDiagnostics: (Boolean) -> Unit,
  onUpdatePhysics: (ballE: Float, cushionE: Float, friction: Float) -> Unit,
  onSetAdaptiveMaxFps: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colorPresets =
    listOf(
      0xFF00E5FFL to "Cyan",
      0xFFFFB300L to "Gold",
      0xFF00E676L to "Emerald",
      0xFFFF5252L to "Coral",
      0xFFFFFFFFL to "White",
    )

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // 1. Calibration Mode & 4-Corner Homography Editor
    item {
      Card(
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(strings.calibrationModeTitle, style = MaterialTheme.typography.titleMedium)
              Text(
                strings.calibrationModeDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = state.settings.calibrationMode,
              onCheckedChange = onSetCalibrationMode,
              modifier = Modifier.testTag("calibration_mode_toggle"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(strings.autoDetectTableLabel, style = MaterialTheme.typography.bodyLarge)
            Switch(
              checked = state.settings.autoDetectTable,
              onCheckedChange = onSetAutoDetectTable,
              modifier = Modifier.testTag("auto_detect_table_toggle"),
            )
          }

          Text(strings.feltProfileLabel, style = MaterialTheme.typography.bodyMedium)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FeltProfile.entries.forEach { profile ->
              FilterChip(
                selected = state.settings.calibration.feltProfile == profile,
                onClick = { onSetFeltProfile(profile) },
                label = { Text(strings.feltLabel(profile)) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("felt_${profile.name.lowercase()}"),
              )
            }
          }

          InteractiveTablePreview(
            snapshot = state.snapshot,
            appearance = state.settings.appearance,
            overlayVisible = state.settings.overlayVisible,
            calibrationCorners = state.settings.calibration.cornersNormScreen,
            isCalibrationEditMode = true,
            onCornerDragged = onCornerDragged,
            modifier = Modifier.testTag("calibration_corner_editor"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = strings.cornerHint,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onResetCorners,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_corners_button"),
            ) {
              Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(strings.resetCorners)
            }
          }
        }
      }
    }

    // 2. Overlay Line Color, Opacity & Thickness Settings
    item {
      Card(
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(strings.stylingTitle, style = MaterialTheme.typography.titleMedium)
          }

          Text(strings.primaryColorLabel, style = MaterialTheme.typography.bodyMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            colorPresets.forEach { (argb, name) ->
              ColorSwatchButton(
                argb = argb,
                selected = state.settings.appearance.lineColorArgb == argb,
                contentDesc = name,
                testTag = "primary_color_${name.lowercase()}",
                onClick = { onSetPrimaryColor(argb) },
              )
            }
          }

          Text(strings.secondaryColorLabel, style = MaterialTheme.typography.bodyMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            colorPresets.forEach { (argb, name) ->
              ColorSwatchButton(
                argb = argb,
                selected = state.settings.appearance.secondaryColorArgb == argb,
                contentDesc = name,
                testTag = "secondary_color_${name.lowercase()}",
                onClick = { onSetSecondaryColor(argb) },
              )
            }
          }

          LabeledSliderRow(
            label = strings.opacityLabel,
            valueText = "${(state.settings.appearance.opacity * 100).toInt()}%",
            value = state.settings.appearance.opacity,
            valueRange = 0.15f..1.0f,
            testTag = "opacity_slider",
            onValueChange = onSetOpacity,
          )

          LabeledSliderRow(
            label = strings.thicknessLabel,
            valueText = String.format(Locale.US, "%.1f dp", state.settings.appearance.strokeWidthDp),
            value = state.settings.appearance.strokeWidthDp,
            valueRange = 1.5f..8.0f,
            testTag = "thickness_slider",
            onValueChange = onSetStrokeWidth,
          )

          HorizontalDivider(color = MaterialTheme.colorScheme.outline)

          ToggleRow(
            label = strings.showGhostBallLabel,
            checked = state.settings.appearance.showGhostBall,
            testTag = "toggle_ghost_ball",
            onCheckedChange = onSetShowGhostBall,
          )
          ToggleRow(
            label = strings.showIdealVsCalibratedLabel,
            checked = state.settings.appearance.showIdealComparison,
            testTag = "toggle_ideal_comparison",
            onCheckedChange = onSetShowIdealComparison,
          )
          ToggleRow(
            label = strings.showBallDiagnosticsLabel,
            checked = state.settings.appearance.showBallDiagnostics,
            testTag = "toggle_ball_diagnostics",
            onCheckedChange = onSetShowBallDiagnostics,
          )
        }
      }
    }

    // 3. Physics Engine Coefficients & Cloth Presets
    item {
      Card(
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Text(strings.physicsCalibrationTitle, style = MaterialTheme.typography.titleMedium)
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { onUpdatePhysics(0.96f, 0.88f, 0.011f) },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("preset_pro_fast"),
              contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
              Text(strings.physicsPresetPro, maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
              onClick = { onUpdatePhysics(0.93f, 0.84f, 0.018f) },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("preset_club_std"),
              contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
              Text(strings.physicsPresetClub, maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
              onClick = { onUpdatePhysics(0.89f, 0.78f, 0.028f) },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("preset_slow_felt"),
              contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
              Text(strings.physicsPresetSlow, maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
          }

          val p = state.settings.physics
          LabeledSliderRow(
            label = strings.ballRestitutionLabel,
            valueText = String.format(Locale.US, "%.2f", p.ballRestitution),
            value = p.ballRestitution,
            valueRange = 0.70f..1.0f,
            testTag = "ball_restitution_slider",
            onValueChange = { onUpdatePhysics(it, p.cushionRestitution, p.clothFriction) },
          )

          LabeledSliderRow(
            label = strings.cushionRestitutionLabel,
            valueText = String.format(Locale.US, "%.2f", p.cushionRestitution),
            value = p.cushionRestitution,
            valueRange = 0.65f..0.98f,
            testTag = "cushion_restitution_slider",
            onValueChange = { onUpdatePhysics(p.ballRestitution, it, p.clothFriction) },
          )

          LabeledSliderRow(
            label = strings.clothFrictionLabel,
            valueText = String.format(Locale.US, "%.3f", p.clothFriction),
            value = p.clothFriction,
            valueRange = 0.005f..0.06f,
            testTag = "cloth_friction_slider",
            onValueChange = { onUpdatePhysics(p.ballRestitution, p.cushionRestitution, it) },
          )

          LabeledSliderRow(
            label = strings.adaptiveFpsLabel,
            valueText = "${state.settings.adaptiveMaxFps} FPS",
            value = state.settings.adaptiveMaxFps.toFloat(),
            valueRange = 5f..30f,
            testTag = "adaptive_fps_slider",
            onValueChange = { onSetAdaptiveMaxFps(it.toInt()) },
          )
        }
      }
    }
  }
}

@Composable
private fun ColorSwatchButton(
  argb: Long,
  selected: Boolean,
  contentDesc: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Box(
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .size(44.dp)
        .clip(CircleShape)
        .background(Color(argb))
        .border(
          width = if (selected) 3.dp else 1.dp,
          color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline,
          shape = CircleShape,
        )
        .clickable(onClick = onClick)
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    if (selected) {
      Icon(
        imageVector = Icons.Default.Check,
        contentDescription = contentDesc,
        tint = Color(0xFF07110E),
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun ToggleRow(
  label: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
