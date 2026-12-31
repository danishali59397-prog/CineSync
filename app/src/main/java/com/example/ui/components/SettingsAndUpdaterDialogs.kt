package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.HorizontalDivider
import com.example.BuildConfig
import com.example.R
import com.example.cinema.QuickRepliesCodec
import com.example.model.UpdateManifest
import com.example.perf.TurboLiteMode
import com.example.ui.theme.CinemaMoodTheme
import com.example.ui.theme.LockGreen

sealed class UpdaterUiState {
  data object Idle : UpdaterUiState()
  data object Checking : UpdaterUiState()
  data object NoRepo : UpdaterUiState()
  data class UpToDate(val versionName: String) : UpdaterUiState()
  data class Available(val manifest: UpdateManifest) : UpdaterUiState()
  data class Downloading(val progress: Float) : UpdaterUiState()
  data class Error(val message: String) : UpdaterUiState()
  data object InstallerLaunched : UpdaterUiState()
}

@Composable
fun SettingsDialog(
  currentName: String,
  currentBroker: String,
  currentRepo: String,
  currentAutoPip: Boolean,
  currentMoodTheme: CinemaMoodTheme = CinemaMoodTheme.OBSIDIAN_GOLD,
  currentHapticsEnabled: Boolean = true,
  currentTurboLiteMode: TurboLiteMode = TurboLiteMode.AUTO,
  turboLiteActive: Boolean = false,
  deviceRamLabel: String = "",
  cacheSizeLabel: String = "0.0 MB",
  customQuickReplies: List<String> = QuickRepliesCodec.DEFAULTS,
  currentSlowNetAntiBuffer: Boolean = false,
  currentTurnUrl: String = "",
  currentTurnUsername: String = "",
  currentTurnCredential: String = "",
  onSave: (name: String, broker: String, repo: String, autoPip: Boolean) -> Unit,
  onSaveTurnConfig: (url: String, username: String, credential: String) -> Unit = { _, _, _ -> },
  onToggleSlowNetAntiBuffer: (Boolean) -> Unit = {},
  onSelectMoodTheme: (CinemaMoodTheme) -> Unit = {},
  onToggleHaptics: (Boolean) -> Unit = {},
  onSelectTurboLiteMode: (TurboLiteMode) -> Unit = {},
  onCleanCache: () -> Unit = {},
  onAddQuickReply: (String) -> Unit = {},
  onUpdateQuickReply: (Int, String) -> Unit = { _, _ -> },
  onRemoveQuickReply: (Int) -> Unit = {},
  onResetQuickReplies: () -> Unit = {},
  onOpenUpdater: () -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember(currentName) { mutableStateOf(currentName) }
  var broker by remember(currentBroker) { mutableStateOf(currentBroker) }
  var repo by remember(currentRepo) { mutableStateOf(currentRepo.ifBlank { BuildConfig.GITHUB_REPO }) }
  var autoPip by remember(currentAutoPip) { mutableStateOf(currentAutoPip) }
  var turnUrl by remember(currentTurnUrl) { mutableStateOf(currentTurnUrl) }
  var turnUser by remember(currentTurnUsername) { mutableStateOf(currentTurnUsername) }
  var turnCred by remember(currentTurnCredential) { mutableStateOf(currentTurnCredential) }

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
          text = stringResource(R.string.settings_title),
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }

      Spacer(Modifier.height(10.dp))
      OutlinedTextField(
        value = name,
        onValueChange = { if (it.length <= 24) name = it },
        label = { Text(stringResource(R.string.settings_display_name)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_name_input"),
      )

      Spacer(Modifier.height(12.dp))
      OutlinedTextField(
        value = broker,
        onValueChange = { broker = it },
        label = { Text(stringResource(R.string.settings_broker_label)) },
        placeholder = { Text(stringResource(R.string.settings_broker_hint)) },
        singleLine = true,
        supportingText = {
          Text("Only wss:// allowed. Mirrors across EMQX, Mosquitto & Eclipse (443) automatically.")
        },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_broker_input"),
      )

      Spacer(Modifier.height(12.dp))
      OutlinedTextField(
        value = repo,
        onValueChange = { repo = it },
        label = { Text("GitHub Repo for Updates (owner/repo)") },
        placeholder = { Text("username/CineSync") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_repo_input"),
      )

      Spacer(Modifier.height(12.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Auto-PiP on Home Press", style = MaterialTheme.typography.titleSmall)
          Text(
            "Reply to texts in floating mini-player without breaking sync.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = autoPip,
          onCheckedChange = { autoPip = it },
          modifier = Modifier.testTag("settings_auto_pip_switch"),
        )
      }

      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Tactile Reaction Haptics", style = MaterialTheme.typography.titleSmall)
          Text(
            "Gentle vibration pulse for reactions, nudges & 3-2-1 countdown.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = currentHapticsEnabled,
          onCheckedChange = onToggleHaptics,
          modifier = Modifier.testTag("settings_haptics_switch"),
        )
      }

      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Slow Internet Mode (Anti-Buffer)", style = MaterialTheme.typography.titleSmall)
          Text(
            "Buffers 4.5s upfront / 7s rebuffer (keeps 24MB low-RAM cap) so 3G/4G plays smoothly.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = currentSlowNetAntiBuffer,
          onCheckedChange = onToggleSlowNetAntiBuffer,
          modifier = Modifier.testTag("settings_slow_net_switch"),
        )
      }

      Spacer(Modifier.height(12.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(10.dp))
      Text("Optional TURN Relay (Remote P2P NAT Bypass)", style = MaterialTheme.typography.titleSmall)
      Spacer(Modifier.height(4.dp))
      OutlinedTextField(
        value = turnUrl,
        onValueChange = { turnUrl = it },
        label = { Text("TURN URL (turn: or turns:)") },
        placeholder = { Text("turn:openrelay.metered.ca:80") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("settings_turn_url_input"),
      )
      Spacer(Modifier.height(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
          value = turnUser,
          onValueChange = { turnUser = it },
          label = { Text("TURN User") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = turnCred,
          onValueChange = { turnCred = it },
          label = { Text("TURN Password") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f),
        )
      }

      Spacer(Modifier.height(12.dp))
      Text("Cinema Mood Theme", style = MaterialTheme.typography.titleSmall)
      Spacer(Modifier.height(6.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CinemaMoodTheme.entries.forEach { theme ->
          FilterChip(
            selected = currentMoodTheme == theme,
            onClick = { onSelectMoodTheme(theme) },
            label = { Text(theme.label) },
            leadingIcon = {
              Box(
                modifier = Modifier
                  .size(14.dp)
                  .background(theme.swatchColor, CircleShape),
              )
            },
            modifier = Modifier.testTag("theme_chip_${theme.name.lowercase()}"),
          )
        }
      }

      Spacer(Modifier.height(14.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(10.dp))

      // Turbo Lite 4GB RAM Guard
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        Column {
          Text("Turbo Lite (4GB RAM Smooth)", style = MaterialTheme.typography.titleSmall)
          Text(
            text = "${if (turboLiteActive) "Active" else "Standard"}${if (deviceRamLabel.isNotBlank()) " • $deviceRamLabel" else ""}",
            style = MaterialTheme.typography.labelSmall,
            color = if (turboLiteActive) LockGreen else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Spacer(Modifier.height(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TurboLiteMode.entries.forEach { mode ->
          FilterChip(
            selected = currentTurboLiteMode == mode,
            onClick = { onSelectTurboLiteMode(mode) },
            label = { Text(mode.label) },
            modifier = Modifier.testTag("turbo_mode_${mode.name.lowercase()}"),
          )
        }
      }

      Spacer(Modifier.height(12.dp))
      // 64GB Storage & Cache Cleaner
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
          Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(Modifier.padding(horizontal = 4.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("Storage & Cache Cleaner", style = MaterialTheme.typography.titleSmall)
            Text(
              text = "Cache used: $cacheSizeLabel",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OutlinedButton(
            onClick = onCleanCache,
            modifier = Modifier.testTag("clean_cache_button"),
          ) {
            Text("Clean")
          }
        }
      }

      Spacer(Modifier.height(14.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(10.dp))

      QuickRepliesSettingsSection(
        quickReplies = customQuickReplies,
        onAdd = onAddQuickReply,
        onUpdate = onUpdateQuickReply,
        onRemove = onRemoveQuickReply,
        onResetDefaults = onResetQuickReplies,
      )

      Spacer(Modifier.height(16.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            onSave(name, broker, repo, autoPip)
            onSaveTurnConfig(turnUrl, turnUser, turnCred)
            onOpenUpdater()
          },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("open_updater_button"),
        ) {
          Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
          Spacer(Modifier.padding(horizontal = 3.dp))
          Text("Check Update")
        }
        Button(
          onClick = {
            onSave(name, broker, repo, autoPip)
            onSaveTurnConfig(turnUrl, turnUser, turnCred)
            onDismiss()
          },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("save_settings_button"),
        ) {
          Text(stringResource(R.string.action_save))
        }
      }

      Spacer(Modifier.height(12.dp))
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.Security, contentDescription = null, tint = LockGreen)
        Text(
          text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) • AES-256-GCM • Low-RAM 24MB Cap",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
fun UpdaterDialog(
  state: UpdaterUiState,
  onCheckAgain: () -> Unit,
  onDownloadAndInstall: (UpdateManifest) -> Unit,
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
        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.padding(horizontal = 4.dp))
        Text(
          text = "Tamper-Proof Updater",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }
      Spacer(Modifier.height(10.dp))

      when (state) {
        UpdaterUiState.Idle, UpdaterUiState.Checking -> {
          Text("Checking GitHub Releases for latest signed build…")
          Spacer(Modifier.height(12.dp))
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        UpdaterUiState.NoRepo -> {
          Text(
            text = "No GitHub repository detected from git origin yet. Enter owner/repo in Settings to enable verified rolling updates.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        is UpdaterUiState.UpToDate -> {
          Text(
            text = "You are on the latest version (v${state.versionName}).",
            style = MaterialTheme.typography.bodyMedium,
            color = LockGreen,
          )
        }
        is UpdaterUiState.Available -> {
          Text(
            text = "Update v${state.manifest.versionName} (#${state.manifest.versionCode}) available!",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
          Spacer(Modifier.height(6.dp))
          Text(
            text = "SHA-256: ${state.manifest.sha256.take(20)}…\nSignature fingerprint verified before install.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (state.manifest.notes.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(text = state.manifest.notes, style = MaterialTheme.typography.bodySmall)
          }
          Spacer(Modifier.height(14.dp))
          Button(
            onClick = { onDownloadAndInstall(state.manifest) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("download_update_button"),
          ) {
            Text("Verify & Install Update")
          }
        }
        is UpdaterUiState.Downloading -> {
          Text("Downloading & verifying SHA-256 + signing key… ${(state.progress * 100).toInt()}%")
          Spacer(Modifier.height(12.dp))
          LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.fillMaxWidth(),
          )
        }
        is UpdaterUiState.Error -> {
          Text(
            text = state.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
          )
          Spacer(Modifier.height(12.dp))
          OutlinedButton(
            onClick = onCheckAgain,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Text("Retry Check")
          }
        }
        UpdaterUiState.InstallerLaunched -> {
          Text(
            text = "Checksum and certificate verified! Complete installation in the Android installer prompt.",
            style = MaterialTheme.typography.bodyMedium,
            color = LockGreen,
          )
        }
      }
    }
  }
}
