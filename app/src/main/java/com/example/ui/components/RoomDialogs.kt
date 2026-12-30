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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ControlPolicy
import com.example.model.TransportMode
import com.example.model.WatchMode
import com.example.player.YouTubeUrlParser
import com.example.sync.RoomCrypto
import com.example.sync.SyncTransportEngine

@Composable
fun RoomSetupDialog(
  title: String,
  isJoin: Boolean,
  isSolo: Boolean,
  pickedMovieTitle: String,
  pickedMovieUri: String,
  initialCode: String = "",
  initialPin: String = "",
  initialLanIp: String = "",
  onPickLocalMovie: () -> Unit,
  onPickMultipleEpisodes: () -> Unit = {},
  onPickSeasonFolder: () -> Unit = {},
  onConfirm: (
    roomCode: String,
    roomPin: String,
    watchMode: WatchMode,
    mediaRef: String,
    mediaTitle: String,
    transportMode: TransportMode,
    lanHostIp: String,
    policy: ControlPolicy,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  var watchMode by remember { mutableStateOf(WatchMode.LOCAL) }
  var transportMode by remember { mutableStateOf(TransportMode.CLOUD_WSS) }
  var controlPolicy by remember { mutableStateOf(ControlPolicy.EVERYONE) }
  var roomCode by remember {
    mutableStateOf(
      if (isJoin) initialCode else RoomCrypto.generateRoomCode(),
    )
  }
  var roomPin by remember {
    mutableStateOf(
      if (isJoin) initialPin else RoomCrypto.generatePin(),
    )
  }
  var linkInput by remember { mutableStateOf("") }
  var invitePaste by remember { mutableStateOf("") }
  var lanIp by remember { mutableStateOf(initialLanIp) }
  var errorText by remember { mutableStateOf("") }
  val localHostIp = remember { SyncTransportEngine.findLocalWifiIpv4().orEmpty() }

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
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      Spacer(Modifier.height(10.dp))

      // Watch Mode Selector
      Text(
        text = "Watch Mode",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WatchMode.entries.forEach { mode ->
          FilterChip(
            selected = watchMode == mode,
            onClick = {
              watchMode = mode
              errorText = ""
            },
            label = { Text(mode.label, maxLines = 1) },
            leadingIcon = {
              val icon = when (mode) {
                WatchMode.LOCAL -> Icons.Rounded.Movie
                WatchMode.YOUTUBE -> Icons.Rounded.PlayCircle
                WatchMode.DIRECT_URL -> Icons.Rounded.Link
              }
              Icon(icon, contentDescription = null)
            },
            modifier = Modifier.testTag("mode_chip_${mode.name.lowercase()}"),
          )
        }
      }

      Spacer(Modifier.height(12.dp))

      // Media Source Input
      when (watchMode) {
        WatchMode.LOCAL -> {
          OutlinedButton(
            onClick = onPickLocalMovie,
            modifier = Modifier
              .fillMaxWidth()
              .height(54.dp)
              .testTag("pick_movie_button"),
          ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
              text = if (pickedMovieTitle.isNotBlank()) pickedMovieTitle else "Choose Movie (.mp4, .mkv, .webm)",
              maxLines = 1,
            )
          }
          Spacer(Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onPickMultipleEpisodes,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("pick_multi_episodes_button"),
            ) {
              Text("Multi Episodes", maxLines = 1)
            }
            OutlinedButton(
              onClick = onPickSeasonFolder,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("pick_season_folder_button"),
            ) {
              Text("Season Folder", maxLines = 1)
            }
          }
          Spacer(Modifier.height(4.dp))
          Text(
            text = "Never uploaded. Works even if you have 480p Hindi & partner has 1080p English.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        WatchMode.YOUTUBE -> {
          OutlinedTextField(
            value = linkInput,
            onValueChange = {
              linkInput = it
              errorText = ""
            },
            label = { Text("YouTube Video URL or ID") },
            placeholder = { Text("https://youtu.be/...") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("youtube_url_input"),
          )
        }
        WatchMode.DIRECT_URL -> {
          OutlinedTextField(
            value = linkInput,
            onValueChange = {
              linkInput = it
              errorText = ""
            },
            label = { Text("Direct .mp4 / .m3u8 (HLS) URL") },
            placeholder = { Text("https://example.com/stream.m3u8") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("direct_url_input"),
          )
        }
      }

      if (!isSolo) {
        Spacer(Modifier.height(16.dp))

        if (isJoin) {
          OutlinedTextField(
            value = invitePaste,
            onValueChange = { raw ->
              invitePaste = raw
              val parsed = RoomCrypto.parseInvite(raw)
              if (parsed != null) {
                roomCode = parsed.first
                roomPin = parsed.second
                if (parsed.third.isNotBlank()) {
                  lanIp = parsed.third
                  transportMode = TransportMode.LAN_DIRECT
                }
              }
            },
            label = { Text("Paste Invite Text (Auto-Fills Code & PIN)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
          )
          Spacer(Modifier.height(10.dp))
        }

        // Room Code + PIN
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = roomCode,
            onValueChange = {
              roomCode = RoomCrypto.normalizeRoomCode(it)
              errorText = ""
            },
            label = { Text("6-Char Code") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .weight(1.2f)
              .testTag("room_code_input"),
          )
          OutlinedTextField(
            value = roomPin,
            onValueChange = {
              roomPin = RoomCrypto.normalizePin(it)
              errorText = ""
            },
            label = { Text("4-Digit PIN") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("room_pin_input"),
          )
        }

        Spacer(Modifier.height(12.dp))

        // Transport Mode
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TransportMode.entries.forEach { mode ->
            FilterChip(
              selected = transportMode == mode,
              onClick = { transportMode = mode },
              label = { Text(mode.label, maxLines = 1) },
              leadingIcon = if (mode == TransportMode.LAN_DIRECT) {
                { Icon(Icons.Rounded.Wifi, contentDescription = null) }
              } else null,
            )
          }
        }

        if (transportMode == TransportMode.LAN_DIRECT) {
          Spacer(Modifier.height(8.dp))
          if (isJoin) {
            OutlinedTextField(
              value = lanIp,
              onValueChange = { lanIp = it },
              label = { Text("Host Wi-Fi IP Address") },
              placeholder = { Text("192.168.1.24") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth(),
            )
          } else {
            Text(
              text = "Your local Wi-Fi IP: ${localHostIp.ifBlank { "Connect to Wi-Fi first" }}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
        }

        if (!isJoin) {
          Spacer(Modifier.height(10.dp))
          Text(
            text = "Playback Controls",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(4.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlPolicy.entries.forEach { policy ->
              FilterChip(
                selected = controlPolicy == policy,
                onClick = { controlPolicy = policy },
                label = { Text(policy.label) },
              )
            }
          }
        }
      }

      if (errorText.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        Text(
          text = errorText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      Spacer(Modifier.height(18.dp))
      Button(
        onClick = {
          val resolvedRef = when (watchMode) {
            WatchMode.LOCAL -> pickedMovieUri
            WatchMode.YOUTUBE -> YouTubeUrlParser.extractVideoId(linkInput).orEmpty()
            WatchMode.DIRECT_URL -> linkInput.trim()
          }
          val resolvedTitle = when (watchMode) {
            WatchMode.LOCAL -> pickedMovieTitle.ifBlank { "Local Movie" }
            WatchMode.YOUTUBE -> "YouTube ($resolvedRef)"
            WatchMode.DIRECT_URL -> linkInput.substringAfterLast('/').substringBefore('?').ifBlank { "Direct Stream" }
          }

          if (watchMode == WatchMode.LOCAL && resolvedRef.isBlank()) {
            errorText = "Please choose a local movie file first."
            return@Button
          }
          if (watchMode == WatchMode.YOUTUBE && resolvedRef.isBlank()) {
            errorText = "Enter a valid YouTube URL or 11-char video ID."
            return@Button
          }
          if (watchMode == WatchMode.DIRECT_URL && !YouTubeUrlParser.isSafeDirectUrl(resolvedRef)) {
            errorText = "Enter a valid https:// or http:// stream URL."
            return@Button
          }
          if (!isSolo) {
            if (roomCode.length != 6) {
              errorText = "Room code must be 6 characters."
              return@Button
            }
            if (roomPin.length != 4) {
              errorText = "Room PIN must be 4 digits."
              return@Button
            }
            if (isJoin && transportMode == TransportMode.LAN_DIRECT && lanIp.trim().isBlank()) {
              errorText = "Enter the host's local Wi-Fi IP address."
              return@Button
            }
          }

          onConfirm(
            roomCode,
            roomPin,
            watchMode,
            resolvedRef,
            resolvedTitle,
            transportMode,
            lanIp.trim(),
            controlPolicy,
          )
        },
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("confirm_room_setup_button"),
      ) {
        Text(
          text = when {
            isSolo -> "Start Solo Cinema"
            isJoin -> "Join Encrypted Room"
            else -> "Create Encrypted Room"
          },
        )
      }
    }
  }
}
