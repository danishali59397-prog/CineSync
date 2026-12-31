package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.cinema.CinemaSoundType
import com.example.cinema.HighlightSpark
import com.example.cinema.SmartMediaBrain
import com.example.cinema.SyncComboDetector
import com.example.model.StreamQualityPreset
import com.example.sync.CooperativeHoldState
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.LockGreen
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.WarnAmber
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight Compose Canvas celebration burst when both users tap the same emoji within 3.5s.
 * Capped strictly at 10 particles (6 in Turbo Lite) to stay cool on 4GB RAM devices.
 */
@Composable
fun SyncComboBurstOverlay(
  combo: SyncComboDetector.ComboEvent?,
  turboLiteEnabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val progress = remember(combo?.triggeredAtMs) { Animatable(0f) }
  LaunchedEffect(combo?.triggeredAtMs) {
    if (combo != null) {
      progress.snapTo(0f)
      progress.animateTo(1f, tween(durationMillis = 1250, easing = FastOutSlowInEasing))
    }
  }
  if (combo == null) return
  val p = progress.value
  val particleCount = if (turboLiteEnabled) 6 else 10
  val goldColor = Color(0xFFFFD54F)

  Box(modifier = modifier, contentAlignment = Alignment.Center) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val cx = size.width / 2f
      val cy = size.height / 2f
      val maxRadius = minOf(size.width, size.height) * 0.36f
      val alpha = (1f - p).coerceIn(0f, 1f)
      for (i in 0 until particleCount) {
        val angle = (2.0 * PI * i / particleCount) - (PI / 2.0)
        val radius = maxRadius * p
        val x = cx + (cos(angle) * radius).toFloat()
        val y = cy + (sin(angle) * radius).toFloat()
        val color = if (i % 2 == 0) goldColor else CinemaCoral
        drawCircle(
          color = color.copy(alpha = alpha),
          radius = (10f * (1f - p * 0.55f)).dp.toPx(),
          center = Offset(x, y),
        )
      }
    }
    Surface(
      color = GlassPillSurface,
      border = BorderStroke(1.5.dp, goldColor.copy(alpha = (1f - p * 0.4f).coerceIn(0f, 1f))),
      shape = RoundedCornerShape(999.dp),
    ) {
      Text(
        text = "SYNC COMBO! ${combo.emoji}🔥✨",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = goldColor,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
      )
    }
  }
}

/**
 * 0 KB procedural Cinema Soundboard bar with 6 micro-sounds + 1-tap Mute toggle.
 */
@Composable
fun CinemaSoundboardStrip(
  isMuted: Boolean,
  cooldownSec: Int,
  onPlaySound: (CinemaSoundType) -> Unit,
  onToggleMute: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      onClick = onToggleMute,
      color = if (isMuted) CinemaCoral.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, if (isMuted) CinemaCoral else MaterialTheme.colorScheme.outlineVariant),
      shape = CircleShape,
      modifier = Modifier
        .size(48.dp)
        .testTag("soundboard_mute_button"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
          contentDescription = if (isMuted) "Unmute Soundboard" else "Mute Soundboard",
          tint = if (isMuted) CinemaCoral else SyncCyan,
          modifier = Modifier.size(18.dp),
        )
      }
    }
    CinemaSoundType.entries.forEach { sound ->
      val enabled = !isMuted && cooldownSec <= 0
      Surface(
        onClick = { if (enabled) onPlaySound(sound) },
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("soundboard_${sound.name.lowercase()}"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(text = sound.emoji, fontSize = 14.sp)
          Text(
            text = if (cooldownSec > 0 && !isMuted) "${cooldownSec}s" else sound.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/**
 * Cooperative Smart Buffering / Phone-Call Hold banner with manual "Play Anyway".
 */
@Composable
fun SmartHoldBanner(
  state: CooperativeHoldState,
  onPlayAnyway: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = state.isVisible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Surface(
      color = GlassPillSurface,
      border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.7f)),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.testTag("smart_hold_banner"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = state.message.ifBlank { "Partner buffering…" },
          style = MaterialTheme.typography.labelMedium,
          color = WarnAmber,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Button(
          onClick = onPlayAnyway,
          colors = ButtonDefaults.buttonColors(containerColor = WarnAmber),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("smart_hold_play_anyway_button"),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = OledObsidian, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Play Anyway", color = OledObsidian, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

/**
 * Honest 10-second mobile NAT fallback card for remote P2P movie streaming.
 */
@Composable
fun NatFallbackCard(
  onSwitchToLink: () -> Unit,
  onOpenSettings: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = Color(0xEE11141E),
    border = BorderStroke(1.dp, CinemaCoral.copy(alpha = 0.75f)),
    shape = RoundedCornerShape(18.dp),
    modifier = modifier
      .padding(14.dp)
      .testTag("nat_fallback_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = CinemaCoral, modifier = Modifier.size(28.dp))
      Text(
        text = "Direct phone-to-phone stream blocked by mobile network NAT — switch to YouTube/Direct Link or add a free TURN server in Settings",
        style = MaterialTheme.typography.bodySmall,
        color = Color.White,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = 48.dp)) {
          Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Settings")
        }
        Button(
          onClick = onSwitchToLink,
          colors = ButtonDefaults.buttonColors(containerColor = SyncCyan),
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = OledObsidian, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("YouTube / Link", color = OledObsidian, fontWeight = FontWeight.Bold)
        }
      }
      OutlinedButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
        Text("Keep Waiting")
      }
    }
  }
}

/**
 * Friendly YouTube embed error card (101/150) with one-tap "Change Video".
 */
@Composable
fun YouTubeBlockedCard(
  errorInfo: SmartMediaBrain.YouTubeErrorInfo,
  onChangeVideo: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = Color(0xEE11141E),
    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.7f)),
    shape = RoundedCornerShape(18.dp),
    modifier = modifier
      .padding(14.dp)
      .testTag("youtube_blocked_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = WarnAmber, modifier = Modifier.size(28.dp))
      Text(
        text = errorInfo.title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White,
      )
      Text(
        text = errorInfo.message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(2.dp))
      Button(
        onClick = onChangeVideo,
        colors = ButtonDefaults.buttonColors(containerColor = SyncCyan),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("change_video_button"),
      ) {
        Text("Change Video", color = OledObsidian, fontWeight = FontWeight.Bold)
      }
    }
  }
}

/**
 * Quick dialog to paste a new YouTube or direct video link while inside a room.
 */
@Composable
fun ChangeVideoDialog(
  onPasteFromClipboard: () -> String,
  onConfirmYouTubeOrLink: (isYouTube: Boolean, mediaRef: String, title: String) -> Unit,
  onDismiss: () -> Unit,
) {
  var input by remember { mutableStateOf("") }
  var error by remember { mutableStateOf("") }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
          text = "Change Video",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }
      OutlinedTextField(
        value = input,
        onValueChange = { input = it; error = "" },
        label = { Text("Paste YouTube or Direct .mp4 / .m3u8 URL") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("change_video_input"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = false,
          onClick = {
            val clip = onPasteFromClipboard()
            if (clip.isNotBlank()) {
              input = clip
              error = ""
            }
          },
          label = { Text("Paste Link") },
          leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp)) },
          modifier = Modifier.testTag("paste_link_chip"),
        )
      }
      if (error.isNotBlank()) {
        Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
      }
      Button(
        onClick = {
          val ytId = SmartMediaBrain.extractYouTubeVideoId(input)
          if (ytId != null) {
            onConfirmYouTubeOrLink(true, ytId, "YouTube ($ytId)")
            onDismiss()
          } else if (SmartMediaBrain.isSafeHttpUrl(input)) {
            val title = input.trim().substringAfterLast('/').substringBefore('?').ifBlank { "Direct Stream" }
            onConfirmYouTubeOrLink(false, input.trim(), title)
            onDismiss()
          } else {
            error = "Paste a valid YouTube link or https:// video URL."
          }
        },
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("confirm_change_video_button"),
      ) {
        Text("Load & Sync Video")
      }
    }
  }
}

/**
 * Subtle golden Highlight Sparks along the seekbar track (max 20 markers).
 */
@Composable
fun SeekbarHighlightSparks(
  sparks: List<HighlightSpark>,
  durationMs: Long,
  modifier: Modifier = Modifier,
) {
  if (sparks.isEmpty() || durationMs <= 0L) return
  val gold = Color(0xFFFFD54F)
  Canvas(modifier = modifier.height(5.dp).fillMaxWidth()) {
    val w = size.width
    val cy = size.height / 2f
    sparks.take(20).forEach { spark ->
      val frac = (spark.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
      val r = (2.0f + (spark.intensity * 0.25f).coerceAtMost(1.8f)).dp.toPx()
      drawCircle(
        color = gold.copy(alpha = (0.55f + spark.intensity * 0.08f).coerceAtMost(1f)),
        radius = r,
        center = Offset(w * frac, cy),
      )
    }
  }
}

/**
 * One-tap "Sync Pulse" badge ("⚡ In Sync" / "Tap to Sync").
 */
@Composable
fun SyncPulseBadge(
  inSync: Boolean,
  rttMs: Long,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val color = if (inSync) LockGreen else WarnAmber
  Surface(
    onClick = onClick,
    color = color.copy(alpha = 0.14f),
    border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    shape = RoundedCornerShape(999.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag("sync_pulse_badge"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Icon(Icons.Rounded.Bolt, contentDescription = "Sync Pulse", tint = color, modifier = Modifier.size(14.dp))
      Text(
        text = if (inSync) {
          if (rttMs > 0L) "In Sync • ${rttMs}ms" else "In Sync"
        } else {
          "Tap to Sync"
        },
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
      )
    }
  }
}

/**
 * Slow-Internet Low-Data Quality Selector chip strip for remote P2P movie streaming.
 */
@Composable
fun HostStreamQualitySelector(
  selected: StreamQualityPreset,
  onSelect: (StreamQualityPreset) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    StreamQualityPreset.entries.forEach { preset ->
      FilterChip(
        selected = selected == preset,
        onClick = { onSelect(preset) },
        label = { Text(preset.label, maxLines = 1) },
        modifier = Modifier.testTag("stream_quality_${preset.name.lowercase()}"),
      )
    }
  }
}
