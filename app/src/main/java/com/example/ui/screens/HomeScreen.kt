package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.ScrapbookStats
import com.example.data.WatchHistoryEntry
import com.example.model.RecentRoom
import com.example.model.TransportMode
import com.example.ui.components.formatShortTime
import com.example.ui.theme.LockGreen
import java.util.Locale

@Composable
fun HomeScreen(
  displayName: String,
  recentRooms: List<RecentRoom>,
  watchHistory: List<WatchHistoryEntry> = emptyList(),
  scrapbookStats: ScrapbookStats = ScrapbookStats(),
  onOpenScrapbook: () -> Unit = {},
  onCreateRoomClick: () -> Unit,
  onJoinRoomClick: () -> Unit,
  onSoloWatchClick: () -> Unit,
  onResumeHistory: (WatchHistoryEntry) -> Unit = {},
  onDeleteHistory: (String) -> Unit = {},
  onRejoinRoom: (RecentRoom) -> Unit,
  onDeleteRecent: (String) -> Unit,
  onSettingsClick: () -> Unit,
  onFriendsClick: () -> Unit = {},
  friendsUnreadCount: Int = 0,
  modifier: Modifier = Modifier,
) {
  val accentPrimary = MaterialTheme.colorScheme.primary
  val accentSecondary = MaterialTheme.colorScheme.secondary
  val bgColor = MaterialTheme.colorScheme.background
  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 640.dp),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Top Bar
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // Brand Lockup
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                Brush.linearGradient(
                  colors = listOf(accentPrimary.copy(alpha = 0.28f), accentSecondary.copy(alpha = 0.28f)),
                ),
              ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Theaters,
              contentDescription = null,
              tint = accentPrimary,
              modifier = Modifier.size(22.dp),
            )
          }
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.headlineSmall,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = "Welcome, $displayName • v${BuildConfig.VERSION_NAME}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Box {
            IconButton(
              onClick = onFriendsClick,
              modifier = Modifier.testTag("home_friends_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.People,
                contentDescription = "Friends",
                tint = MaterialTheme.colorScheme.onBackground,
              )
            }
            if (friendsUnreadCount > 0) {
              Box(
                modifier = Modifier
                  .align(Alignment.TopEnd)
                  .padding(top = 10.dp, end = 10.dp)
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(accentPrimary),
              )
            }
          }
          IconButton(
            onClick = onSettingsClick,
            modifier = Modifier.testTag("home_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = stringResource(R.string.cd_settings),
              tint = MaterialTheme.colorScheme.onBackground,
            )
          }
        }
      }

      // Hero Cinema Banner
      item {
        val previewPainter = if (LocalInspectionMode.current) {
          painterResource(R.drawable.img_cinema_hero_1798661832442)
        } else {
          null
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 7.8f)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
          AsyncImage(
            model = R.drawable.img_cinema_hero_1798661832442,
            contentDescription = stringResource(R.string.cd_hero_art),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          // Left scrim for crisp typography contrast
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(
                Brush.horizontalGradient(
                  colors = listOf(
                    bgColor.copy(alpha = 0.92f),
                    bgColor.copy(alpha = 0.58f),
                    Color.Transparent,
                  ),
                ),
              ),
          )
          Column(
            modifier = Modifier
              .align(Alignment.CenterStart)
              .padding(horizontal = 20.dp, vertical = 14.dp)
              .fillMaxWidth(0.76f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              color = LockGreen.copy(alpha = 0.16f),
              border = BorderStroke(1.dp, LockGreen.copy(alpha = 0.4f)),
              shape = RoundedCornerShape(999.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Lock,
                  contentDescription = null,
                  tint = LockGreen,
                  modifier = Modifier.size(12.dp),
                )
                Text(
                  text = "AES-256-GCM E2E SYNC",
                  style = MaterialTheme.typography.labelSmall,
                  color = LockGreen,
                )
              }
            }
            Text(
              text = "Same scene.\nDifferent cities.",
              style = MaterialTheme.typography.headlineLarge,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = "480p Hindi & 1080p English stay locked to the exact millisecond.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // 2 Primary Hero Action Cards
      item {
        PrimaryActionCard(
          title = stringResource(R.string.home_create_room),
          subtitle = stringResource(R.string.home_create_room_desc),
          icon = Icons.Rounded.AddCircleOutline,
          accent = accentPrimary,
          tag = "create_room_card",
          onClick = onCreateRoomClick,
        )
      }

      item {
        PrimaryActionCard(
          title = stringResource(R.string.home_join_room),
          subtitle = stringResource(R.string.home_join_room_desc),
          icon = Icons.Rounded.GroupAdd,
          accent = accentSecondary,
          tag = "join_room_card",
          onClick = onJoinRoomClick,
        )
      }

      // Solo Cinema Watch
      item {
        Surface(
          onClick = onSoloWatchClick,
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("solo_watch_card"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.home_solo_watch),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(R.string.home_solo_watch_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      // Our Scrapbook & Movie Nights Stats Card
      item {
        Surface(
          onClick = onOpenScrapbook,
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, accentPrimary.copy(alpha = 0.35f)),
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("scrapbook_summary_card"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accentPrimary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = stringResource(R.string.cd_scrapbook),
                tint = accentPrimary,
                modifier = Modifier.size(22.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.home_scrapbook_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              val hours = String.format(Locale.US, "%.1f", scrapbookStats.totalMinutes / 60f)
              val avg = if (scrapbookStats.averageRating > 0f) {
                String.format(Locale.US, "%.1f★", scrapbookStats.averageRating)
              } else {
                "—"
              }
              Text(
                text = if (scrapbookStats.totalMovies == 0) {
                  "Rate movies together to collect retro ticket memories"
                } else {
                  "${scrapbookStats.totalMovies} movies • ${hours}h • Avg $avg • ${scrapbookStats.totalReactions} reactions"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // Resume Together Watch History
      if (watchHistory.isNotEmpty()) {
        item {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = null,
              tint = accentPrimary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = stringResource(R.string.home_resume_together),
              style = MaterialTheme.typography.titleSmall,
              color = accentPrimary,
            )
          }
        }
        itemsIndexed(
          items = watchHistory.take(5),
          key = { index, item ->
            "hist_${item.roomCode}_${item.mediaRef.hashCode()}_${item.title.hashCode()}_$index"
          },
        ) { _, entry ->
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, accentPrimary.copy(alpha = 0.28f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onResumeHistory(entry) },
          ) {
            Column(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = entry.title.ifBlank { "Room ${entry.roomCode}" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${formatShortTime(entry.lastPositionMs)} / ${formatShortTime(entry.durationMs)} • ${entry.roomCode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentSecondary,
                  )
                }
                IconButton(onClick = { onDeleteHistory(entry.key) }) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove from history",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (entry.durationMs > 0L) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                  progress = { (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f) },
                  color = accentPrimary,
                  trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 10.dp)
                    .height(4.dp)
                    .clip(CircleShape),
                )
              }
            }
          }
        }
      }

      // Recent Rooms Header
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.home_recent_rooms),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (recentRooms.isEmpty()) {
        item {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(18.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Theaters,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = stringResource(R.string.home_no_recent_rooms),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(recentRooms, key = { it.roomCode }) { room ->
          RecentRoomCard(
            room = room,
            onClick = { onRejoinRoom(room) },
            onDelete = { onDeleteRecent(room.roomCode) },
          )
        }
      }
    }
  }
}

@Composable
private fun PrimaryActionCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  accent: Color,
  tag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
    shape = RoundedCornerShape(22.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(tag),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .background(
          Brush.horizontalGradient(
            colors = listOf(accent.copy(alpha = 0.14f), Color.Transparent),
          ),
        )
        .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Box(
          modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.2f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(28.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Spacer(Modifier.height(3.dp))
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun RecentRoomCard(
  room: RecentRoom,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = room.title.ifBlank { "Room ${room.roomCode}" },
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "${room.roomCode} • ${room.watchMode.label}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
          if (room.transportMode == TransportMode.LAN_DIRECT) {
            Icon(
              imageVector = Icons.Rounded.Wifi,
              contentDescription = null,
              tint = LockGreen,
              modifier = Modifier.size(13.dp),
            )
          }
        }
      }
      IconButton(onClick = onDelete) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Remove recent room",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
