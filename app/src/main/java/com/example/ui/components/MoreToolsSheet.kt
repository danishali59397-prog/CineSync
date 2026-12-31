package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ControlPolicy
import com.example.model.WatchMode

@Composable
fun MoreToolsSheet(
  watchMode: WatchMode,
  isSolo: Boolean,
  isHost: Boolean,
  controlPolicy: ControlPolicy,
  canControlPlayback: Boolean,
  pointerModeEnabled: Boolean,
  cinemaFocusMode: Boolean,
  muteVoiceNotes: Boolean,
  skipIntroSeconds: Int,
  nudgeCooldownSec: Int,
  clarityActiveLabel: String,
  sleepTimerLabel: String,
  resizeLabel: String,
  onSkipIntro: () -> Unit,
  onClarityRewind: () -> Unit,
  onOpenSleepTimer: () -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenQueue: () -> Unit,
  onTogglePointerMode: () -> Unit,
  onOpenIntermission: () -> Unit,
  onSendNudge: () -> Unit,
  onOpenQrInvite: () -> Unit,
  onOpenAudioEnhancer: () -> Unit,
  onOpenAudioTracks: () -> Unit,
  onOpenSubtitles: () -> Unit,
  onOpenSyncOffset: () -> Unit,
  onCycleResizeMode: () -> Unit,
  onTogglePolicy: () -> Unit,
  onToggleFocusMode: () -> Unit,
  onToggleMuteVoice: () -> Unit,
  onToggleLock: () -> Unit,
  onOpenRating: () -> Unit,
  onTogglePortraitTheater: () -> Unit,
  onOpenQuickType: () -> Unit,
  slowNetAntiBuffer: Boolean = false,
  onToggleSlowNetAntiBuffer: () -> Unit = {},
  onOpenChangeVideo: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp)
      .heightIn(max = 560.dp),
  ) {
    Column(
      modifier = Modifier
        .padding(18.dp)
        .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "More Player Tools",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("more_tools_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      if (!isSolo) {
        ToolRow(
          icon = Icons.Rounded.QrCode2,
          title = "Room QR & Code",
          subtitle = "Show scannable invite code",
          onClick = { onDismiss(); onOpenQrInvite() },
          tag = "tool_qr_invite",
        )
        ToolRow(
          icon = Icons.Rounded.Splitscreen,
          title = "Portrait Chat Split View",
          subtitle = "Pin 16:9 video above live chat & keyboard",
          onClick = { onDismiss(); onTogglePortraitTheater() },
          tag = "tool_split_theater",
        )
        ToolRow(
          icon = Icons.Rounded.Keyboard,
          title = "Quick Type Bar",
          subtitle = "Float single-line input over movie",
          onClick = { onDismiss(); onOpenQuickType() },
          tag = "tool_quick_type",
        )
        ToolRow(
          icon = Icons.Rounded.TouchApp,
          title = if (pointerModeEnabled) "Laser Pointer (ON)" else "Laser Pointer",
          subtitle = "Tap video to highlight a scene for partner",
          highlighted = pointerModeEnabled,
          onClick = { onDismiss(); onTogglePointerMode() },
          tag = "tool_pointer_mode",
        )
        ToolRow(
          icon = Icons.Rounded.Coffee,
          title = "Intermission Break",
          subtitle = "Pause both screens with snack timer",
          onClick = { onDismiss(); onOpenIntermission() },
          tag = "tool_intermission",
        )
        ToolRow(
          icon = Icons.Rounded.WavingHand,
          title = if (nudgeCooldownSec > 0) "Nudge Partner (${nudgeCooldownSec}s)" else "Nudge Partner",
          subtitle = "Send a polite haptic tap",
          onClick = { if (nudgeCooldownSec <= 0) { onDismiss(); onSendNudge() } },
          tag = "tool_nudge",
        )
        ToolRow(
          icon = if (muteVoiceNotes) Icons.Rounded.MicOff else Icons.AutoMirrored.Rounded.VolumeUp,
          title = if (muteVoiceNotes) "Unmute Voice Notes" else "Mute Voice Notes",
          subtitle = "Toggle incoming Push-to-Talk clips",
          onClick = { onDismiss(); onToggleMuteVoice() },
          tag = "tool_mute_voice",
        )
        ToolRow(
          icon = Icons.Rounded.Tune,
          title = "Scene Offset Calibration",
          subtitle = "Sync different movie cuts (±30s)",
          onClick = { onDismiss(); onOpenSyncOffset() },
          tag = "tool_sync_offset",
        )
        if (isHost) {
          ToolRow(
            icon = Icons.Rounded.LockOpen,
            title = "Control Policy: ${controlPolicy.label}",
            subtitle = "Tap to toggle Everyone / Host Only",
            onClick = { onTogglePolicy(); onDismiss() },
            tag = "tool_control_policy",
          )
        }
        ToolRow(
          icon = Icons.Rounded.VisibilityOff,
          title = if (cinemaFocusMode) "Cinema Focus Mode (ON)" else "Cinema Focus Mode",
          subtitle = "Hide chat & floating reactions",
          highlighted = cinemaFocusMode,
          onClick = { onDismiss(); onToggleFocusMode() },
          tag = "tool_focus_mode",
        )
      }

      if (canControlPlayback) {
        ToolRow(
          icon = Icons.Rounded.FastForward,
          title = "Skip Intro (+${skipIntroSeconds}s)",
          subtitle = "Jump forward together",
          onClick = { onDismiss(); onSkipIntro() },
          tag = "tool_skip_intro",
        )
        ToolRow(
          icon = Icons.Rounded.Hearing,
          title = if (clarityActiveLabel.isNotBlank()) "Clarity Rewind ($clarityActiveLabel)" else "Clarity Rewind (−8s)",
          subtitle = "Boost dialogue & subtitles for 10s",
          highlighted = clarityActiveLabel.isNotBlank(),
          onClick = { onDismiss(); onClarityRewind() },
          tag = "tool_clarity_rewind",
        )
      }

      ToolRow(
        icon = Icons.Rounded.Bedtime,
        title = if (sleepTimerLabel != "Off") "Sleep Timer ($sleepTimerLabel)" else "Sleep Timer",
        subtitle = "Gentle 10s audio fade-out before pause",
        highlighted = sleepTimerLabel != "Off",
        onClick = { onDismiss(); onOpenSleepTimer() },
        tag = "tool_sleep_timer",
      )
      ToolRow(
        icon = Icons.Rounded.Tune,
        title = if (slowNetAntiBuffer) "Slow Internet Mode (ON)" else "Slow Internet Mode (Anti-Buffer)",
        subtitle = "4.5s startup / 7s rebuffer cushion (24MB safe)",
        highlighted = slowNetAntiBuffer,
        onClick = { onToggleSlowNetAntiBuffer(); onDismiss() },
        tag = "tool_slow_net_mode",
      )
      if (canControlPlayback) {
        ToolRow(
          icon = Icons.Rounded.FastForward,
          title = "Change Video / Paste Link",
          subtitle = "Load a different YouTube or direct link",
          onClick = { onDismiss(); onOpenChangeVideo() },
          tag = "tool_change_video",
        )
      }
      ToolRow(
        icon = Icons.Rounded.BookmarkAdd,
        title = "Scene Bookmarks",
        subtitle = "Save & jump to favorite moments",
        onClick = { onDismiss(); onOpenBookmarks() },
        tag = "tool_bookmarks",
      )
      ToolRow(
        icon = Icons.Rounded.AutoAwesome,
        title = "Rate Movie & Save Memory",
        subtitle = "Add to Our Scrapbook or export ticket PNG",
        onClick = { onDismiss(); onOpenRating() },
        tag = "tool_rate_memory",
      )

      if (watchMode == WatchMode.LOCAL) {
        ToolRow(
          icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
          title = "Episode Queue",
          subtitle = "Switch or add episodes for binge watching",
          onClick = { onDismiss(); onOpenQueue() },
          tag = "tool_queue",
        )
      }

      if (watchMode != WatchMode.YOUTUBE) {
        ToolRow(
          icon = Icons.Rounded.GraphicEq,
          title = "Audio Enhancer & Eye-Care",
          subtitle = "Dialogue boost, Night mode & warm dim",
          onClick = { onDismiss(); onOpenAudioEnhancer() },
          tag = "tool_audio_enhancer",
        )
        ToolRow(
          icon = Icons.Rounded.AudioFile,
          title = "Audio Language Track",
          subtitle = "Switch Hindi / English / embedded tracks",
          onClick = { onDismiss(); onOpenAudioTracks() },
          tag = "tool_audio_tracks",
        )
        ToolRow(
          icon = Icons.Rounded.Subtitles,
          title = "Subtitles & Dual Subs",
          subtitle = "Load external .SRT / .VTT & style captions",
          onClick = { onDismiss(); onOpenSubtitles() },
          tag = "tool_subtitles",
        )
        ToolRow(
          icon = Icons.Rounded.AspectRatio,
          title = "Video Aspect: $resizeLabel",
          subtitle = "Tap to cycle Fit / Zoom / Stretch",
          onClick = { onCycleResizeMode() },
          tag = "tool_aspect_ratio",
        )
      }

      ToolRow(
        icon = Icons.Rounded.LockOpen,
        title = "Lock Screen Controls",
        subtitle = "Prevent accidental taps while watching",
        onClick = { onDismiss(); onToggleLock() },
        tag = "tool_lock_screen",
      )
      Spacer(Modifier.height(4.dp))
    }
  }
}

@Composable
private fun ToolRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  highlighted: Boolean = false,
  tag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = if (highlighted) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    },
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(
      1.dp,
      if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    ),
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 54.dp)
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(22.dp),
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
