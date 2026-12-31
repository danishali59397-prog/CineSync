package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.cinema.IntermissionState
import com.example.cinema.LivePoll
import com.example.cinema.MovieNightFunEngine
import com.example.data.MovieMemory
import com.example.data.MovieMood
import com.example.data.ScrapbookStats
import com.example.ui.theme.LockGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InviteQrDialog(
  roomCode: String,
  deepLink: String,
  onCopyInvite: () -> Unit,
  onShareInvite: () -> Unit,
  onDismiss: () -> Unit,
  onInviteFriend: (() -> Unit)? = null,
) {
  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      tonalElevation = 8.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(20.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text(
              text = "Instant Room QR",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Scan to join encrypted room in 1 second",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("invite_qr_close_button"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
          }
        }
        Spacer(Modifier.height(16.dp))
        QrCodeCanvas(payload = deepLink, size = 200.dp)
        Spacer(Modifier.height(16.dp))
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 10.dp),
          ) {
            Text("ROOM CODE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
              text = roomCode,
              style = MaterialTheme.typography.headlineSmall,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
          }
        }
        Spacer(Modifier.height(16.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onCopyInvite,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("invite_qr_copy_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Copy")
          }
          Button(
            onClick = onShareInvite,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("invite_qr_share_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share")
          }
        }
        if (onInviteFriend != null) {
          Spacer(Modifier.height(10.dp))
          OutlinedButton(
            onClick = onInviteFriend,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("invite_qr_friend_button"),
          ) {
            Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Invite Friend")
          }
        }
      }
    }
  }
}

@Composable
fun IntermissionPickerSheet(
  onStartMinutes: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  var customText by remember { mutableStateOf("3") }
  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(20.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Coffee, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Cinema Intermission", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
          }
        }
        Text(
          text = "Pauses both screens cleanly and shows a synced snack-break countdown.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MovieNightFunEngine.INTERMISSION_PRESETS_MIN.forEach { mins ->
            Button(
              onClick = { onStartMinutes(mins) },
              colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
              ),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("intermission_preset_${mins}m"),
            ) {
              Text("$mins min", fontWeight = FontWeight.SemiBold)
            }
          }
        }
        Spacer(Modifier.height(14.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = customText,
            onValueChange = { raw -> customText = raw.filter { it.isDigit() }.take(2) },
            label = { Text("Custom (1-30m)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
              .weight(1f)
              .testTag("intermission_custom_input"),
          )
          Button(
            onClick = {
              val mins = (customText.toIntOrNull() ?: 3).coerceIn(1, 30)
              onStartMinutes(mins)
            },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("intermission_custom_start"),
          ) {
            Text("Start")
          }
        }
      }
    }
  }
}

@Composable
fun IntermissionOverlay(
  state: IntermissionState,
  isSolo: Boolean,
  onToggleReady: () -> Unit,
  onResumeNow: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!state.active) return
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .background(Color(0xD906070B))
      .padding(24.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
      modifier = Modifier.fillMaxWidth(0.92f),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
      ) {
        Text(
          text = "INTERMISSION",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text = "Grab Snacks 🍿",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
          text = "Resuming in ${MovieNightFunEngine.formatCountdown(state.remainingSec)}",
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.secondary,
          fontWeight = FontWeight.Bold,
        )
        if (!isSolo) {
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ReadyStatusPill(label = "You", ready = state.selfReady)
            ReadyStatusPill(label = "Partner", ready = state.partnerReady)
          }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = if (isSolo) onResumeNow else onToggleReady,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("intermission_ready_button"),
          ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = when {
                isSolo -> "Resume Movie"
                state.selfReady -> "Waiting for Partner…"
                else -> "Ready to Resume"
              },
            )
          }
          if (!isSolo && state.selfReady && !state.partnerReady) {
            OutlinedButton(
              onClick = onResumeNow,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text("End Break")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ReadyStatusPill(label: String, ready: Boolean) {
  val tint = if (ready) LockGreen else MaterialTheme.colorScheme.onSurfaceVariant
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = if (ready) LockGreen.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
  ) {
    Text(
      text = if (ready) "$label • Ready" else "$label • Away",
      style = MaterialTheme.typography.labelSmall,
      color = tint,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
    )
  }
}

@Composable
fun LivePollCornerPill(
  poll: LivePoll,
  onVote: (Int) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
    modifier = modifier.fillMaxWidth(0.72f),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(
            Icons.Rounded.Poll,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "LIVE POLL • ${poll.createdBy}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("poll_dismiss_button"),
        ) {
          Icon(
            Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_close),
            modifier = Modifier.size(16.dp),
          )
        }
      }
      Text(
        text = poll.question,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        PollVoteButton(
          label = poll.optionA,
          votes = poll.votesA,
          selected = poll.myVote == 0,
          onClick = { onVote(0) },
          modifier = Modifier
            .weight(1f)
            .testTag("poll_vote_option_a"),
        )
        PollVoteButton(
          label = poll.optionB,
          votes = poll.votesB,
          selected = poll.myVote == 1,
          onClick = { onVote(1) },
          modifier = Modifier
            .weight(1f)
            .testTag("poll_vote_option_b"),
        )
      }
    }
  }
}

@Composable
private fun PollVoteButton(
  label: String,
  votes: Int,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(
      1.dp,
      if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
    ),
    modifier = modifier
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick),
  ) {
    Row(
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(4.dp))
      Text(
        text = "$votes",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.secondary,
      )
    }
  }
}

@Composable
fun RatingMemorySheet(
  movieTitle: String,
  partnerRating: Int,
  partnerMood: MovieMood?,
  partnerNote: String,
  reactionsCount: Int,
  onSaveToScrapbook: (Int, MovieMood, String) -> Unit,
  onSavePngToGallery: (Int, MovieMood, String) -> Unit,
  onShareMemoryCard: (Int, MovieMood, String) -> Unit,
  onDismiss: () -> Unit,
) {
  var rating by remember { mutableIntStateOf(5) }
  var selectedMood by remember { mutableStateOf(MovieMood.COZY) }
  var note by remember { mutableStateOf("") }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(20.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Movie Night Memory", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
          }
        }
        Text(
          text = movieTitle.ifBlank { "Tonight's Movie" },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$reactionsCount reactions shared this session",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.Center,
        ) {
          (1..5).forEach { star ->
            IconButton(
              onClick = { rating = star },
              modifier = Modifier.testTag("rating_star_$star"),
            ) {
              Icon(
                imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = "Rate $star stars",
                tint = if (star <= rating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
              )
            }
          }
        }
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MovieMood.entries.forEach { mood ->
            FilterChip(
              selected = selectedMood == mood,
              onClick = { selectedMood = mood },
              label = { Text("${mood.emoji} ${mood.label}") },
              modifier = Modifier.testTag("mood_chip_${mood.name.lowercase()}"),
            )
          }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = note,
          onValueChange = { note = it.take(100) },
          label = { Text("1-line memory note (optional)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("memory_note_input"),
        )
        if (partnerRating > 0) {
          Spacer(Modifier.height(10.dp))
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(10.dp)) {
              Text(
                text = "Partner rated: ${"★".repeat(partnerRating)} ${partnerMood?.let { "${it.emoji} ${it.label}" }.orEmpty()}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
              )
              if (partnerNote.isNotBlank()) {
                Text(
                  text = "“$partnerNote”",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
        Spacer(Modifier.height(16.dp))
        Button(
          onClick = { onSaveToScrapbook(rating, selectedMood, note) },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("save_memory_button"),
        ) {
          Text("Save to Scrapbook & Sync Rating")
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = { onSavePngToGallery(rating, selectedMood, note) },
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("save_memory_png_button"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Save PNG")
          }
          OutlinedButton(
            onClick = { onShareMemoryCard(rating, selectedMood, note) },
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("share_memory_card_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Share Card")
          }
        }
      }
    }
  }
}

@Composable
fun ScrapbookDialog(
  stats: ScrapbookStats,
  memories: List<MovieMemory>,
  onShareMemory: (MovieMemory) -> Unit,
  onDeleteMemory: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 580.dp),
    ) {
      Column(modifier = Modifier.padding(20.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Our Scrapbook", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
          }
        }
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatMiniCard("Movies", "${stats.totalMovies}", Modifier.weight(1f))
          StatMiniCard("Hours", String.format(Locale.US, "%.1f", stats.totalMinutes / 60f), Modifier.weight(1f))
          StatMiniCard(
            "Avg ★",
            if (stats.averageRating > 0f) String.format(Locale.US, "%.1f", stats.averageRating) else "—",
            Modifier.weight(1f),
          )
          StatMiniCard("React", "${stats.totalReactions}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        if (memories.isEmpty()) {
          Text(
            text = "Finish a movie together and tap Rate to collect retro ticket memory cards here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 28.dp),
          )
        } else {
          LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.heightIn(max = 360.dp),
          ) {
            items(memories, key = { it.id }) { m ->
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(12.dp),
                ) {
                  Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                      .size(44.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primaryContainer),
                  ) {
                    Text(m.myMood.emoji, style = MaterialTheme.typography.titleMedium)
                  }
                  Spacer(Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = m.title,
                      style = MaterialTheme.typography.titleSmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${dateFmt.format(Date(m.dateMs))} • ${"★".repeat(m.myRating)}" +
                        if (m.partnerRating > 0) " / P:${m.partnerRating}★" else "",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (m.note.isNotBlank()) {
                      Text(
                        text = "“${m.note}”",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                  IconButton(onClick = { onShareMemory(m) }) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share memory card", modifier = Modifier.size(18.dp))
                  }
                  IconButton(onClick = { onDeleteMemory(m.id) }) {
                    Icon(
                      Icons.Rounded.DeleteOutline,
                      contentDescription = "Delete memory",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = modifier,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
      Text(
        text = value,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
