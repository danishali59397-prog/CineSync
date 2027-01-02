package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.YouTubePlaybackQuality
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan

/**
 * Compact per-device YouTube quality pill button (`Auto`, `360p`, `480p`, `HD`, `1080p`).
 * Local-only: selecting a resolution NEVER broadcasts a room sync event.
 */
@Composable
fun YouTubeQualityPillButton(
  selectedQuality: YouTubePlaybackQuality,
  onSelectQuality: (YouTubePlaybackQuality) -> Unit,
  activeQualityRaw: String = "",
  onMenuExpandedChange: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }

  DisposableEffect(Unit) {
    onDispose {
      onMenuExpandedChange(false)
    }
  }

  val badgeText = remember(selectedQuality, activeQualityRaw) {
    YouTubePlaybackQuality.formatQualityBadge(selectedQuality, activeQualityRaw)
  }

  Box(modifier = modifier) {
    Surface(
      onClick = {
        val next = !expanded
        expanded = next
        onMenuExpandedChange(next)
      },
      color = GlassPillSurface,
      border = BorderStroke(
        width = 0.8.dp,
        color = if (selectedQuality == YouTubePlaybackQuality.AUTO) {
          Color.White.copy(alpha = 0.22f)
        } else {
          SyncCyan.copy(alpha = 0.65f)
        },
      ),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .heightIn(min = 26.dp)
        .testTag("yt_quality_pill_button"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = "Video quality",
          tint = if (selectedQuality == YouTubePlaybackQuality.AUTO) Color.White else SyncCyan,
          modifier = Modifier.size(12.dp),
        )
        Text(
          text = badgeText,
          fontSize = 10.5.sp,
          fontWeight = FontWeight.SemiBold,
          color = if (selectedQuality == YouTubePlaybackQuality.AUTO) Color.White else SyncCyan,
          maxLines = 1,
        )
      }
    }

    DropdownMenu(
      expanded = expanded,
      onDismissRequest = {
        expanded = false
        onMenuExpandedChange(false)
      },
      shape = RoundedCornerShape(14.dp),
      containerColor = OledSurfaceElevated,
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
        Text(
          text = "Video Quality",
          style = MaterialTheme.typography.labelLarge,
          color = Color(0xFFF3F6FC),
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "This device only",
          fontSize = 10.5.sp,
          color = Color(0xFF94A3B8),
        )
      }
      HorizontalDivider(color = OledBorder, thickness = 0.6.dp)
      YouTubePlaybackQuality.entries.forEach { quality ->
        val isSelected = quality == selectedQuality
        DropdownMenuItem(
          text = {
            Column {
              Text(
                text = quality.label,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) SyncCyan else Color(0xFFF3F6FC),
              )
              Text(
                text = quality.hint,
                fontSize = 10.5.sp,
                color = Color(0xFF94A3B8),
              )
            }
          },
          trailingIcon = {
            if (isSelected) {
              Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = SyncCyan,
                modifier = Modifier.size(18.dp),
              )
            }
          },
          onClick = {
            expanded = false
            onMenuExpandedChange(false)
            onSelectQuality(quality)
          },
          modifier = Modifier.testTag("yt_quality_option_${quality.key}"),
        )
      }
    }
  }
}
