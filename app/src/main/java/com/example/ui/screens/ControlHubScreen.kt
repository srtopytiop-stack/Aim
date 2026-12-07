package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.PoolVisionUiState
import com.example.R
import com.example.ui.AppStrings
import com.example.ui.components.InteractiveTablePreview
import com.example.vision.ScenarioPreset
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlHubScreen(
  state: PoolVisionUiState,
  strings: AppStrings,
  onToggleLanguage: () -> Unit,
  onStartStopCapture: () -> Unit,
  onToggleOverlayVisible: () -> Unit,
  onRequestOverlayPermission: () -> Unit,
  onRequestNotificationPermission: () -> Unit,
  onSelectScenario: (ScenarioPreset) -> Unit,
  onAimAngleDrag: (Float) -> Unit,
  onManualOffsetChange: (Float) -> Unit,
  onAdjustManualAngle: (Float) -> Unit,
  onSpinChange: (english: Float, followDraw: Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // 1. Hero Telemetry Header Banner
    item {
      Card(
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Box(modifier = Modifier.fillMaxWidth().height(168.dp)) {
          Image(
            painter = painterResource(id = R.drawable.img_pool_hero_banner_1796650571603),
            contentDescription = strings.appTitle,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    listOf(Color(0x8807110E), Color(0xEE07110E))
                  )
                )
          )
          Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(50),
                color =
                  if (state.isCapturing) MaterialTheme.colorScheme.tertiaryContainer
                  else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                          if (state.isCapturing) MaterialTheme.colorScheme.tertiary
                          else MaterialTheme.colorScheme.secondary
                        )
                  )
                  Text(
                    text = if (state.isCapturing) strings.statusLive else strings.statusStandby,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
              }

              FilledTonalButton(
                onClick = onToggleLanguage,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("language_toggle_button"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Translate,
                  contentDescription = strings.languageSwitchLabel,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(strings.languageSwitchLabel, style = MaterialTheme.typography.labelMedium)
              }
            }

            Column {
              Text(
                text = strings.appTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
              )
              Text(
                text = strings.subtitleTagline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(Modifier.height(4.dp))
              Text(
                text = if (state.openCvLoaded) strings.openCvReady else strings.openCvFallback,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }
    }

    // 2. Primary Start/Stop & Overlay Visibility Controls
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
          Button(
            onClick = onStartStopCapture,
            modifier =
              Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("start_stop_button"),
            shape = RoundedCornerShape(14.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor =
                  if (state.isCapturing) MaterialTheme.colorScheme.error
                  else MaterialTheme.colorScheme.primary,
                contentColor =
                  if (state.isCapturing) Color.White
                  else MaterialTheme.colorScheme.onPrimary,
              ),
          ) {
            Icon(
              imageVector = if (state.isCapturing) Icons.Default.Stop else Icons.Default.PlayArrow,
              contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text =
                if (state.isCapturing) strings.stopCaptureOverlay
                else strings.startCaptureOverlay,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector =
                  if (state.settings.overlayVisible) Icons.Default.Visibility
                  else Icons.Default.VisibilityOff,
                contentDescription = strings.overlayVisibilityLabel,
                tint = MaterialTheme.colorScheme.primary,
              )
              Column {
                Text(strings.overlayVisibilityLabel, style = MaterialTheme.typography.titleMedium)
                Text(
                  strings.overlayVisibleDesc,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Switch(
              checked = state.settings.overlayVisible,
              onCheckedChange = { onToggleOverlayVisible() },
              modifier = Modifier.testTag("overlay_visibility_toggle"),
            )
          }
        }
      }
    }

    // 3. Permission Readiness Cards
    item {
      AnimatedVisibility(visible = !state.hasOverlayPermission || !state.hasNotificationPermission) {
        Card(
          modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = strings.permissionsTitle,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.secondary,
            )

            PermissionRow(
              icon = { Icon(Icons.Default.Layers, contentDescription = null) },
              title = strings.overlayPermTitle,
              granted = state.hasOverlayPermission,
              strings = strings,
              testTag = "grant_overlay_permission_button",
              onGrant = onRequestOverlayPermission,
            )

            PermissionRow(
              icon = { Icon(Icons.Default.NotificationsActive, contentDescription = null) },
              title = strings.notifPermTitle,
              granted = state.hasNotificationPermission,
              strings = strings,
              testTag = "grant_notification_permission_button",
              onGrant = onRequestNotificationPermission,
            )
          }
        }
      }
    }

    // 4. Interactive Normalized Table & Trajectory Preview + Shot Telemetry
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CenterFocusStrong,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(strings.interactiveTableTitle, style = MaterialTheme.typography.titleMedium)
            }
            state.snapshot.trajectoryPlan?.pocketPrediction?.let { pot ->
              Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.tertiaryContainer,
              ) {
                Text(
                  text = "${(pot.confidence * 100).toInt()}% POT",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }
          }

          if (!state.isCapturing) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              ScenarioPreset.entries.forEach { preset ->
                FilterChip(
                  selected = state.selectedScenario == preset,
                  onClick = { onSelectScenario(preset) },
                  label = { Text(strings.scenarioLabel(preset)) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("scenario_${preset.name.lowercase()}"),
                )
              }
            }
          }

          InteractiveTablePreview(
            snapshot = state.snapshot,
            appearance = state.settings.appearance,
            overlayVisible = state.settings.overlayVisible,
            calibrationCorners = state.settings.calibration.cornersNormScreen,
            isCalibrationEditMode = false,
            onAimAngleDrag = onAimAngleDrag,
            modifier = Modifier.testTag("interactive_table_preview"),
          )

          // Live Shot Telemetry Bar
          val plan = state.snapshot.trajectoryPlan
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ShotMetricPill(
              label = strings.shotTelemetryCut,
              value = plan?.cutAngleDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "--",
              modifier = Modifier.weight(1f),
            )
            ShotMetricPill(
              label = strings.shotTelemetryTarget,
              value = plan?.targetBall?.let { strings.ballTypeLabel(it.type) } ?: "--",
              modifier = Modifier.weight(1f),
            )
            ShotMetricPill(
              label = strings.shotTelemetryPocket,
              value = plan?.pocketPrediction?.let { strings.pocketShortName(it.pocketNameKey) } ?: "--",
              modifier = Modifier.weight(1f),
            )
          }

          if (!state.isCapturing) {
            LabeledSliderRow(
              label = strings.aimSweepLabel,
              valueText = String.format(Locale.US, "%.1f°", state.simulationAimDeg),
              value = state.simulationAimDeg,
              valueRange = -180f..180f,
              testTag = "preview_aim_sweep_slider",
              onValueChange = onAimAngleDrag,
            )
          }

          Text(
            text = strings.interactiveTableHint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    // 5. Manual Angle Correction & Spin Controls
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(strings.manualAngleTitle, style = MaterialTheme.typography.titleMedium)
            TextButton(
              onClick = { onManualOffsetChange(0f) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_angle_button"),
            ) {
              Text(strings.resetAngle)
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { onAdjustManualAngle(-1f) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("angle_minus_button"),
              contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "-1°", modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("-1°", style = MaterialTheme.typography.labelMedium)
            }

            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = String.format(Locale.US, "%+.1f°", state.settings.manualAngleOffsetDeg),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Slider(
                value = state.settings.manualAngleOffsetDeg,
                onValueChange = onManualOffsetChange,
                valueRange = -45f..45f,
                modifier = Modifier.testTag("manual_angle_slider"),
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary),
              )
            }

            OutlinedButton(
              onClick = { onAdjustManualAngle(1f) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("angle_plus_button"),
              contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
              Text("+1°", style = MaterialTheme.typography.labelMedium)
              Spacer(Modifier.width(4.dp))
              Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "+1°", modifier = Modifier.size(18.dp))
            }
          }

          Text(strings.spinControlsTitle, style = MaterialTheme.typography.titleMedium)

          val spin = state.settings.physics.spin
          LabeledSliderRow(
            label = strings.englishSpinLabel,
            valueText = String.format(Locale.US, "%+.2f", spin.english),
            value = spin.english,
            valueRange = -1f..1f,
            testTag = "spin_english_slider",
            onValueChange = { onSpinChange(it, spin.followDraw) },
          )

          LabeledSliderRow(
            label = strings.followDrawLabel,
            valueText = String.format(Locale.US, "%+.2f", spin.followDraw),
            value = spin.followDraw,
            valueRange = -1f..1f,
            testTag = "spin_follow_draw_slider",
            onValueChange = { onSpinChange(spin.english, it) },
          )
        }
      }
    }

    item {
      Text(
        text = strings.policyNotice,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
    }
  }
}

@Composable
private fun ShotMetricPill(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun PermissionRow(
  icon: @Composable () -> Unit,
  title: String,
  granted: Boolean,
  strings: AppStrings,
  testTag: String,
  onGrant: () -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.weight(1f),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      icon()
      Text(title, style = MaterialTheme.typography.bodyLarge)
    }
    if (granted) {
      Text(
        text = strings.permGranted,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.tertiary,
      )
    } else {
      FilledTonalButton(
        onClick = onGrant,
        modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
      ) {
        Text(strings.permGrantAction)
      }
    }
  }
}

@Composable
fun LabeledSliderRow(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  testTag: String,
  onValueChange: (Float) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(label, style = MaterialTheme.typography.bodyMedium)
      Text(
        valueText,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
