package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.CinemaAudioPreset
import com.example.audio.CinemaSubtitleStyle
import com.example.audio.SubtitleColorChoice
import com.example.data.SceneBookmark
import com.example.model.ConnectionState
import com.example.model.SyncMetrics
import com.example.model.TrackItem
import com.example.player.EpisodeItem
import com.example.player.SeriesQueueEngine
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.LockGreen
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.WarnAmber
import java.util.Locale

@Composable
fun AudioEnhancerAndEyeCareSheet(
  selectedPreset: CinemaAudioPreset,
  eyeCareDimFraction: Float,
  skipIntroSeconds: Int,
  muteVoiceNotes: Boolean,
  onSelectPreset: (CinemaAudioPreset) -> Unit,
  onEyeCareDimChange: (Float) -> Unit,
  onSkipIntroPresetChange: (Int) -> Unit,
  onToggleMuteVoiceNotes: (Boolean) -> Unit,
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
        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CinemaCoral)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Cinema Audio & Eye-Care",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      Spacer(Modifier.height(10.dp))
      Text(
        text = "Hardware Audio Preset",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(8.dp))
      CinemaAudioPreset.entries.forEach { preset ->
        val active = preset == selectedPreset
        Surface(
          onClick = { onSelectPreset(preset) },
          color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, if (active) CinemaCoral else MaterialTheme.colorScheme.outline),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("audio_preset_${preset.name.lowercase()}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(preset.label, style = MaterialTheme.typography.titleSmall)
              Text(
                preset.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (active) {
              Icon(Icons.Rounded.Check, contentDescription = null, tint = CinemaCoral)
            }
          }
        }
      }

      Spacer(Modifier.height(14.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.NightsStay, contentDescription = null, tint = WarnAmber)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Late-Night Warm Eye-Care: ${(eyeCareDimFraction * 100).toInt()}%",
          style = MaterialTheme.typography.titleSmall,
        )
      }
      Slider(
        value = eyeCareDimFraction,
        onValueChange = onEyeCareDimChange,
        valueRange = 0f..0.40f,
        modifier = Modifier.testTag("eye_care_slider"),
      )

      Spacer(Modifier.height(10.dp))
      Text(
        text = "Skip Intro Jump Duration",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SeriesQueueEngine.SKIP_INTRO_PRESETS.forEach { sec ->
          FilterChip(
            selected = skipIntroSeconds == sec,
            onClick = { onSkipIntroPresetChange(sec) },
            label = { Text("+${sec}s") },
          )
        }
      }

      Spacer(Modifier.height(12.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Mute Incoming Voice Notes", style = MaterialTheme.typography.titleSmall)
          Text(
            "Keep movie volume untouched when partner uses PTT mic.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = muteVoiceNotes,
          onCheckedChange = onToggleMuteVoiceNotes,
          modifier = Modifier.testTag("mute_voice_notes_switch"),
        )
      }
    }
  }
}

@Composable
fun SubtitleStudioSheet(
  tracks: List<TrackItem>,
  style: CinemaSubtitleStyle,
  secondarySubName: String = "",
  secondarySubEnabled: Boolean = false,
  secondarySubSizeSp: Float = 15f,
  secondarySubColor: SubtitleColorChoice = SubtitleColorChoice.WARM_YELLOW,
  onStyleChange: (CinemaSubtitleStyle) -> Unit,
  onSelectTrack: (TrackItem) -> Unit,
  onPickExternalFile: () -> Unit,
  onPickSecondarySubtitle: () -> Unit = {},
  onToggleSecondarySubtitle: (Boolean) -> Unit = {},
  onSecondarySubSizeChange: (Float) -> Unit = {},
  onSecondarySubColorChange: (SubtitleColorChoice) -> Unit = {},
  onClearSecondarySubtitle: () -> Unit = {},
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
        Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = SyncCyan)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Subtitle Studio",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        Switch(
          checked = style.enabled,
          onCheckedChange = { onStyleChange(style.copy(enabled = it)) },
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
          text = if (style.externalName.isNotBlank()) "Loaded: ${style.externalName}" else "Load External .SRT / .VTT / .ASS",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(Modifier.height(12.dp))
      Text("Text Size: ${style.sizeSp.toInt()}sp", style = MaterialTheme.typography.titleSmall)
      Slider(
        value = style.sizeSp,
        onValueChange = { onStyleChange(style.copy(sizeSp = it)) },
        valueRange = 13f..30f,
      )

      Text("Text Color", style = MaterialTheme.typography.titleSmall)
      Spacer(Modifier.height(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtitleColorChoice.entries.forEach { choice ->
          FilterChip(
            selected = style.colorChoice == choice,
            onClick = { onStyleChange(style.copy(colorChoice = choice)) },
            label = { Text(choice.label) },
            leadingIcon = {
              Box(
                modifier = Modifier
                  .size(14.dp)
                  .background(Color(choice.argb), CircleShape),
              )
            },
          )
        }
      }

      Spacer(Modifier.height(10.dp))
      Text("Background Box Opacity: ${(style.bgOpacity * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
      Slider(
        value = style.bgOpacity,
        onValueChange = { onStyleChange(style.copy(bgOpacity = it)) },
        valueRange = 0f..0.85f,
      )

      Text("Bottom Margin: ${(style.bottomMarginFraction * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
      Slider(
        value = style.bottomMarginFraction,
        onValueChange = { onStyleChange(style.copy(bottomMarginFraction = it)) },
        valueRange = 0.02f..0.20f,
      )

      Text("Timing Delay: ${formatOffsetSec(style.delayMs)}", style = MaterialTheme.typography.titleSmall)
      Slider(
        value = style.delayMs / 1000f,
        onValueChange = { sec ->
          val snapped = (Math.round(sec * 10f) * 100L).coerceIn(-5000L, 5000L)
          onStyleChange(style.copy(delayMs = snapped))
        },
        valueRange = -5f..5f,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { onStyleChange(style.copy(delayMs = (style.delayMs - 100L).coerceIn(-5000L, 5000L))) },
          modifier = Modifier.weight(1f).height(48.dp),
        ) { Text("−0.1s") }
        OutlinedButton(
          onClick = { onStyleChange(style.copy(delayMs = 0L)) },
          modifier = Modifier.weight(1f).height(48.dp),
        ) { Text("0.0s") }
        OutlinedButton(
          onClick = { onStyleChange(style.copy(delayMs = (style.delayMs + 100L).coerceIn(-5000L, 5000L))) },
          modifier = Modifier.weight(1f).height(48.dp),
        ) { Text("+0.1s") }
      }

      Spacer(Modifier.height(14.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Dual Subtitle (Top Track)", style = MaterialTheme.typography.titleSmall)
          Text(
            text = if (secondarySubName.isNotBlank()) secondarySubName else "Learn languages with 2 simultaneous .SRT/.VTT tracks",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Switch(
          checked = secondarySubEnabled && secondarySubName.isNotBlank(),
          enabled = secondarySubName.isNotBlank(),
          onCheckedChange = onToggleSecondarySubtitle,
          modifier = Modifier.testTag("dual_subtitle_switch"),
        )
      }
      Spacer(Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onPickSecondarySubtitle,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("pick_dual_subtitle_button"),
        ) {
          Text(if (secondarySubName.isNotBlank()) "Change Top Sub" else "Load Top .SRT/.VTT")
        }
        if (secondarySubName.isNotBlank()) {
          OutlinedButton(
            onClick = onClearSecondarySubtitle,
            modifier = Modifier.height(48.dp),
          ) { Text("Clear") }
        }
      }
      if (secondarySubName.isNotBlank()) {
        Spacer(Modifier.height(8.dp))
        Text("Top Size: ${secondarySubSizeSp.toInt()}sp", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = secondarySubSizeSp,
          onValueChange = onSecondarySubSizeChange,
          valueRange = 12f..24f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          SubtitleColorChoice.entries.forEach { choice ->
            FilterChip(
              selected = secondarySubColor == choice,
              onClick = { onSecondarySubColorChange(choice) },
              label = { Text(choice.label) },
            )
          }
        }
      }

      if (tracks.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(10.dp))
        Text("Embedded & Loaded Tracks", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        tracks.forEach { item ->
          Surface(
            onClick = {
              onSelectTrack(item)
              onDismiss()
            },
            color = if (item.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 3.dp)
              .height(48.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(item.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
              if (item.isSelected) Icon(Icons.Rounded.Check, contentDescription = null, tint = CinemaCoral)
            }
          }
        }
      }
    }
  }
}

@Composable
fun SceneBookmarksSheet(
  bookmarks: List<SceneBookmark>,
  currentPositionMs: Long,
  onAddBookmark: (label: String) -> Unit,
  onJumpToBookmark: (SceneBookmark) -> Unit,
  onDeleteBookmark: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var labelDraft by remember { mutableStateOf("") }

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
        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = CinemaCoral)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Shared Scene Bookmarks",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = labelDraft,
          onValueChange = { if (it.length <= 40) labelDraft = it },
          label = { Text("Moment at ${formatShortTime(currentPositionMs)}") },
          placeholder = { Text("Epic scene 🔥") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f),
        )
        Button(
          onClick = {
            onAddBookmark(labelDraft.trim().ifBlank { "Favorite scene 🔥" })
            labelDraft = ""
          },
          modifier = Modifier
            .height(52.dp)
            .testTag("add_bookmark_button"),
        ) {
          Text("Save")
        }
      }

      Spacer(Modifier.height(14.dp))
      if (bookmarks.isEmpty()) {
        Text(
          text = "No bookmarks yet. Tap Save to pin this moment for both phones!",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        bookmarks.forEach { bm ->
          Surface(
            onClick = {
              onJumpToBookmark(bm)
              onDismiss()
            },
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 4.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = formatShortTime(bm.timestampMs),
                style = MaterialTheme.typography.labelMedium,
                color = SyncCyan,
              )
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(bm.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                  text = "Saved by ${bm.createdBy}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bookmark")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun SeriesQueueSheet(
  episodes: List<EpisodeItem>,
  currentIndex: Int,
  onSelectEpisode: (Int) -> Unit,
  onPickMultipleEpisodes: () -> Unit,
  onPickSeasonFolder: () -> Unit,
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
        Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = SyncCyan)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Binge Series Queue",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onPickMultipleEpisodes,
          modifier = Modifier.weight(1f).height(48.dp),
        ) { Text("Pick Episodes") }
        OutlinedButton(
          onClick = onPickSeasonFolder,
          modifier = Modifier.weight(1f).height(48.dp),
        ) { Text("Season Folder") }
      }

      Spacer(Modifier.height(14.dp))
      if (episodes.isEmpty()) {
        Text(
          text = "Load multiple episodes or a season folder for Netflix-style auto-next together.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(vertical = 10.dp),
        )
      } else {
        episodes.forEachIndexed { idx, ep ->
          val active = idx == currentIndex
          Surface(
            onClick = {
              onSelectEpisode(idx)
              onDismiss()
            },
            color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, if (active) SyncCyan else MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 4.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = String.format(Locale.US, "%02d", idx + 1),
                style = MaterialTheme.typography.labelMedium,
                color = if (active) SyncCyan else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(Modifier.width(12.dp))
              Text(
                text = ep.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              if (active) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = SyncCyan)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun SyncRadarDialog(
  connectionState: ConnectionState,
  metrics: SyncMetrics,
  onForceResync: () -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, LockGreen.copy(alpha = 0.45f)),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp),
  ) {
    Column(modifier = Modifier.padding(20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Radar, contentDescription = null, tint = LockGreen)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Live Sync Health Radar",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }
      Spacer(Modifier.height(12.dp))
      RadarRow("Transport", connectionState.label, if (connectionState == ConnectionState.CONNECTED) LockGreen else WarnAmber)
      RadarRow("Endpoint", metrics.activeBroker.ifBlank { "Standby" }.take(34), MaterialTheme.colorScheme.onSurface)
      if (metrics.relayDetail.isNotBlank()) {
        RadarRow("Relays", metrics.relayDetail.take(36), MaterialTheme.colorScheme.onSurfaceVariant)
      }
      if (metrics.relayLastEvent.isNotBlank()) {
        RadarRow("Last Event", metrics.relayLastEvent.take(32), SyncCyan)
      }
      RadarRow("RTT Ping", "${metrics.rttMs} ms", if (metrics.rttMs < 150) LockGreen else WarnAmber)
      RadarRow("Current Drift", "${metrics.lastDriftMs} ms", if (kotlin.math.abs(metrics.lastDriftMs) < 120) LockGreen else WarnAmber)
      RadarRow("Active Speed", String.format(Locale.US, "%.2fx", metrics.appliedSpeed), SyncCyan)
      RadarRow("Clock Samples", "${metrics.calibrationSamples}", MaterialTheme.colorScheme.onSurfaceVariant)

      Spacer(Modifier.height(16.dp))
      Button(
        onClick = {
          onForceResync()
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = LockGreen),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("force_resync_button"),
      ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiary)
        Spacer(Modifier.width(6.dp))
        Text("Force Re-Sync Now", color = MaterialTheme.colorScheme.onTertiary)
      }
    }
  }
}

@Composable
private fun RadarRow(label: String, value: String, valueColor: Color) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 5.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.labelMedium, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
