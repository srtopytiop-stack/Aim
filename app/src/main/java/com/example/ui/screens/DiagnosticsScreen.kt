package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.PoolVisionUiState
import com.example.model.BallType
import com.example.model.DetectedBall
import com.example.ui.AppStrings
import java.util.Locale

@Composable
fun DiagnosticsScreen(
  state: PoolVisionUiState,
  strings: AppStrings,
  onRunSampleScreenshotTest: () -> Unit,
  onPickScreenshot: () -> Unit,
  onRunSyntheticBenchmark: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snap = state.snapshot
  val telemetry = snap.telemetry

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("diagnostics_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // 1. Confidence Overview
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
            Icon(Icons.Default.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(strings.confidenceTitle, style = MaterialTheme.typography.titleMedium)
          }

          ConfidenceProgressBar(
            label = strings.overallConfidence,
            confidence = telemetry.cvConfidence,
            color = MaterialTheme.colorScheme.primary,
          )

          ConfidenceProgressBar(
            label = strings.tableLockConfidence,
            confidence = snap.tableConfidence,
            color = MaterialTheme.colorScheme.tertiary,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column {
              Text(
                strings.aimDetectionLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              val aimText =
                snap.aimEstimate?.let {
                  "${strings.aimSourceLabel(it.source)} (${String.format(Locale.US, "%.1f°", it.rawAngleDeg)})"
                } ?: "--"
              Text(aimText, style = MaterialTheme.typography.labelMedium)
            }

            Column(horizontalAlignment = Alignment.End) {
              Text(
                strings.pocketLockLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              val pocketText =
                snap.trajectoryPlan?.pocketPrediction?.let {
                  "${strings.pocketShortName(it.pocketNameKey)} (${(it.confidence * 100).toInt()}%)"
                } ?: strings.noPocketLock
              Text(
                pocketText,
                style = MaterialTheme.typography.labelMedium,
                color =
                  if (snap.trajectoryPlan?.pocketPrediction != null) MaterialTheme.colorScheme.tertiary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    // 2. Performance Telemetry (7 metrics)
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
            Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Text(strings.telemetryTitle, style = MaterialTheme.typography.titleMedium)
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            MetricTile(
              label = strings.latencyLabel,
              value = String.format(Locale.US, "%.1f ms", telemetry.analysisLatencyMs),
              modifier = Modifier.weight(1f),
            )
            MetricTile(
              label = strings.captureFpsLabel,
              value = String.format(Locale.US, "%.1f", telemetry.captureFps),
              modifier = Modifier.weight(1f),
            )
            MetricTile(
              label = strings.processingFpsLabel,
              value = String.format(Locale.US, "%.1f", telemetry.processingFps),
              modifier = Modifier.weight(1f),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            MetricTile(
              label = strings.adaptiveIntervalLabel,
              value = "${telemetry.adaptiveIntervalMs} ms",
              modifier = Modifier.weight(1f),
            )
            MetricTile(
              label = strings.memoryLabel,
              value = String.format(Locale.US, "%.1f MB", telemetry.memoryUsedMb),
              modifier = Modifier.weight(1f),
            )
            MetricTile(
              label = strings.cpuTimeLabel,
              value = "${telemetry.cpuTimeMs} ms",
              modifier = Modifier.weight(1f),
            )
            MetricTile(
              label = strings.droppedFramesLabel,
              value = "${telemetry.frameDroppedCount}",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // 3. Screenshot Vision & Physics Lab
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
            Icon(Icons.Default.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(strings.visionLabTitle, style = MaterialTheme.typography.titleMedium)
          }

          Text(
            text = "${strings.lastAnalyzedPrefix} ${state.lastAnalyzedSourceLabel}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = onRunSampleScreenshotTest,
              modifier =
                Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("run_sample_vision_button"),
            ) {
              Text(strings.runSampleTest)
            }
            OutlinedButton(
              onClick = onPickScreenshot,
              modifier =
                Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("pick_screenshot_button"),
            ) {
              Icon(Icons.Default.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(strings.pickScreenshot)
            }
          }

          FilledTonalButton(
            onClick = onRunSyntheticBenchmark,
            modifier =
              Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("run_benchmark_button"),
          ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.runBenchmark)
          }

          state.benchmarkReport?.let { rep ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surface,
              modifier = Modifier.fillMaxWidth().testTag("benchmark_report_card"),
            ) {
              Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = strings.benchmarkTitle,
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                  text =
                    String.format(
                      Locale.US,
                      "Table=%s (%.0f%%)  •  Balls=%d/%d  •  Cue=%s  •  %.1f ms",
                      if (rep.tableDetected) "OK" else "MISS",
                      rep.tableConfidence * 100f,
                      rep.detectedBalls,
                      rep.expectedBalls,
                      if (rep.cueDetected) "YES" else "NO",
                      rep.latencyMs,
                    ),
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
          }
        }
      }
    }

    // 4. Detected Balls Diagnostics List
    item {
      Text(
        text = "${strings.detectedBallsTitle} (${snap.balls.size})",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
      )
    }

    if (snap.balls.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
          Text(
            text = strings.noBallsDetected,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(snap.balls, key = { it.id }) { ball ->
        BallDiagnosticRow(
          ball = ball,
          strings = strings,
          modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        )
      }
    }
  }
}

@Composable
private fun ConfidenceProgressBar(
  label: String,
  confidence: Float,
  color: Color,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(label, style = MaterialTheme.typography.bodyMedium)
      Text(
        "${(confidence * 100).toInt()}%",
        style = MaterialTheme.typography.labelMedium,
        color = color,
      )
    }
    LinearProgressIndicator(
      progress = { confidence.coerceIn(0f, 1f) },
      modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
      color = color,
      trackColor = MaterialTheme.colorScheme.surface,
    )
  }
}

@Composable
private fun MetricTile(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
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
private fun BallDiagnosticRow(
  ball: DetectedBall,
  strings: AppStrings,
  modifier: Modifier = Modifier,
) {
  val dotColor =
    when (ball.type) {
      BallType.CUE -> Color(0xFFF5F8F7)
      BallType.EIGHT_BALL -> Color(0xFF14171A)
      BallType.SOLID -> Color(0xFFFFB300)
      BallType.STRIPE -> Color(0xFF2979FF)
      BallType.UNKNOWN -> Color(0xFF90A4AE)
    }

  Card(
    modifier = modifier.testTag("ball_diagnostic_${ball.id}"),
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(22.dp)
              .clip(CircleShape)
              .background(dotColor)
        )
        Column {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "#${ball.id} ${strings.ballTypeLabel(ball.type)}",
              style = MaterialTheme.typography.titleMedium,
            )
            if (ball.isOccluded) {
              Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
              ) {
                Text(
                  text = strings.occludedBadge,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text =
              String.format(
                Locale.US,
                "X=%.3f  Y=%.3f  R=%.3f",
                ball.centerNorm.x,
                ball.centerNorm.y,
                ball.radiusNorm,
              ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Text(
        text = "${(ball.confidence * 100).toInt()}%",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.tertiary,
      )
    }
  }
}
