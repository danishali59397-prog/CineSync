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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SubtitleConfig
import com.example.model.TrackItem

@Composable
fun AudioTrackSheet(
  tracks: List<TrackItem>,
  onSelectTrack: (TrackItem) -> Unit,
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
    Column(
      modifier = Modifier
        .padding(20.dp)
        .verticalScroll(rememberScrollState()),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Audio Track",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }
      Spacer(Modifier.height(8.dp))
      Text(
        text = "Switch between Hindi, English, or Original audio tracks without affecting your partner.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(14.dp))
      if (tracks.isEmpty()) {
        Text(
          text = "No selectable audio tracks reported by this media yet.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        tracks.forEach { item ->
          TrackOptionRow(item = item, onClick = {
            onSelectTrack(item)
            onDismiss()
          })
          Spacer(Modifier.height(8.dp))
        }
      }
    }
  }
}

@Composable
fun SubtitleSheet(
  tracks: List<TrackItem>,
  config: SubtitleConfig,
  onToggleEnabled: (Boolean) -> Unit,
  onSelectTrack: (TrackItem) -> Unit,
  onPickExternalFile: () -> Unit,
  onSizeChange: (Float) -> Unit,
  onDelayChange: (Long) -> Unit,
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
    Column(
      modifier = Modifier
        .padding(20.dp)
        .verticalScroll(rememberScrollState()),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Subtitles",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        Switch(
          checked = config.enabled,
          onCheckedChange = onToggleEnabled,
          modifier = Modifier.testTag("subtitle_enabled_switch"),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      Spacer(Modifier.height(10.dp))
      Button(
        onClick = onPickExternalFile,
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("pick_external_subtitle_button"),
      ) {
        Text(
          text = if (config.externalName.isNotBlank()) {
            "Loaded: ${config.externalName}"
          } else {
            "Load External .SRT / .VTT / .ASS"
          },
        )
      }

      Spacer(Modifier.height(14.dp))
      Text(
        text = "Subtitle Size: ${config.sizeSp.toInt()}sp",
        style = MaterialTheme.typography.titleSmall,
      )
      Slider(
        value = config.sizeSp,
        onValueChange = onSizeChange,
        valueRange = 13f..28f,
      )

      Text(
        text = "Timing Offset: ${formatOffsetSec(config.delayMs)}",
        style = MaterialTheme.typography.titleSmall,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { onDelayChange((config.delayMs - 500L).coerceIn(-15_000L, 15_000L)) },
          modifier = Modifier
            .weight(1f)
            .height(48.dp),
        ) { Text("−0.5s") }
        OutlinedButton(
          onClick = { onDelayChange(0L) },
          modifier = Modifier
            .weight(1f)
            .height(48.dp),
        ) { Text("Reset") }
        OutlinedButton(
          onClick = { onDelayChange((config.delayMs + 500L).coerceIn(-15_000L, 15_000L)) },
          modifier = Modifier
            .weight(1f)
            .height(48.dp),
        ) { Text("+0.5s") }
      }

      if (tracks.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(12.dp))
        Text(
          text = "Embedded & Loaded Tracks",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        tracks.forEach { item ->
          TrackOptionRow(item = item, onClick = {
            onSelectTrack(item)
            onDismiss()
          })
          Spacer(Modifier.height(8.dp))
        }
      }
    }
  }
}

@Composable
private fun TrackOptionRow(item: TrackItem, onClick: () -> Unit) {
  Surface(
    onClick = onClick,
    color = if (item.isSelected) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    },
    border = BorderStroke(
      1.dp,
      if (item.isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
    ),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .height(52.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = item.label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
      )
      if (item.isSelected) {
        Icon(
          imageVector = Icons.Rounded.Check,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}
