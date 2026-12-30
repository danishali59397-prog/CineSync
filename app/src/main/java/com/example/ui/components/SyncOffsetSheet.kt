package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SyncMetrics
import com.example.sync.PlaybackSyncController
import com.example.ui.theme.LockGreen
import com.example.ui.theme.WarnAmber
import java.util.Locale

@Composable
fun SyncOffsetSheet(
  metrics: SyncMetrics,
  durationCheck: PlaybackSyncController.DurationCheck,
  onOffsetChange: (Long) -> Unit,
  onNudge: (Long) -> Unit,
  onReset: () -> Unit,
  onApplySuggested: (Long) -> Unit,
  onRecalibrate: () -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp),
  ) {
    Column(modifier = Modifier.padding(20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Scene Sync Calibration",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Align different prints or intros without affecting your partner.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_close),
          )
        }
      }

      Spacer(Modifier.height(14.dp))

      // Duration Match Status Banner
      val matchColor = if (durationCheck.isExactMatch) LockGreen else WarnAmber
      Surface(
        onClick = {
          if (!durationCheck.isExactMatch && durationCheck.suggestedOffsetMs != 0L) {
            onApplySuggested(durationCheck.suggestedOffsetMs)
          }
        },
        enabled = !durationCheck.isExactMatch && durationCheck.suggestedOffsetMs != 0L,
        color = matchColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, matchColor.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("duration_match_banner"),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (durationCheck.isExactMatch) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
            contentDescription = null,
            tint = matchColor,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = durationCheck.summary,
              style = MaterialTheme.typography.titleSmall,
              color = matchColor,
            )
            if (metrics.localDurationMs > 0L || metrics.partnerDurationMs > 0L) {
              Text(
                text = "Yours: ${formatShortTime(metrics.localDurationMs)}  •  Partner: ${formatShortTime(metrics.partnerDurationMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          if (!durationCheck.isExactMatch && durationCheck.suggestedOffsetMs != 0L) {
            Icon(
              imageVector = Icons.Rounded.AutoFixHigh,
              contentDescription = null,
              tint = matchColor,
            )
          }
        }
      }

      Spacer(Modifier.height(16.dp))

      // Scene Offset Readout
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Scene Offset",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = formatOffsetSec(metrics.userSceneOffsetMs),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.secondary,
        )
      }

      Slider(
        value = metrics.userSceneOffsetMs / 1000f,
        onValueChange = { sec ->
          val snappedMs = (Math.round(sec * 10f) * 100L)
          onOffsetChange(snappedMs)
        },
        valueRange = -30f..30f,
        colors = SliderDefaults.colors(
          thumbColor = MaterialTheme.colorScheme.primary,
          activeTrackColor = MaterialTheme.colorScheme.primary,
          inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("scene_offset_slider"),
      )

      // ±0.5s nudge controls
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { onNudge(-PlaybackSyncController.SCENE_OFFSET_STEP_MS) },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("offset_minus_button"),
        ) {
          Text("−0.5s")
        }
        OutlinedButton(
          onClick = onReset,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("offset_reset_button"),
        ) {
          Text("0.0s")
        }
        OutlinedButton(
          onClick = { onNudge(PlaybackSyncController.SCENE_OFFSET_STEP_MS) },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("offset_plus_button"),
        ) {
          Text("+0.5s")
        }
      }

      Spacer(Modifier.height(14.dp))

      // Live Telemetry Summary
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          MetricCol("RTT", "${metrics.rttMs} ms")
          MetricCol("Drift", "${metrics.lastDriftMs} ms")
          MetricCol("Speed", String.format(Locale.US, "%.2fx", metrics.appliedSpeed))
          MetricCol("Samples", "${metrics.calibrationSamples}")
        }
      }

      Spacer(Modifier.height(14.dp))
      Button(
        onClick = onRecalibrate,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("recalibrate_sync_button"),
      ) {
        Text("Run 5× Ping Clock Calibration", color = MaterialTheme.colorScheme.onSecondary)
      }
    }
  }
}

@Composable
private fun MetricCol(label: String, value: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.width(2.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

fun formatOffsetSec(offsetMs: Long): String {
  val sec = offsetMs / 1000.0
  val sign = if (offsetMs > 0) "+" else ""
  return String.format(Locale.US, "%s%.1fs", sign, sec)
}

fun formatShortTime(ms: Long): String {
  if (ms <= 0L) return "--:--"
  val totalSec = ms / 1000L
  val h = totalSec / 3600L
  val m = (totalSec % 3600L) / 60L
  val s = totalSec % 60L
  return if (h > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", h, m, s)
  } else {
    String.format(Locale.US, "%02d:%02d", m, s)
  }
}
