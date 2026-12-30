package com.example.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.navigation.BackNavigationLogic
import com.example.ui.components.AudioTrackSheet
import com.example.ui.components.RoomSetupDialog
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SubtitleSheet
import com.example.ui.components.SyncOffsetSheet
import com.example.ui.components.UpdaterDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayerRoomScreen
import com.example.ui.theme.CinemaScrim

@Composable
fun CineSyncApp(viewModel: CineSyncViewModel = viewModel()) {
  val context = LocalContext.current
  val activity = context as? Activity

  val displayName by viewModel.displayName.collectAsStateWithLifecycle()
  val customBroker by viewModel.customBrokerUrl.collectAsStateWithLifecycle()
  val repoOverride by viewModel.githubRepoOverride.collectAsStateWithLifecycle()
  val recentRooms by viewModel.recentRooms.collectAsStateWithLifecycle()
  val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
  val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
  val dialogs by viewModel.dialogs.collectAsStateWithLifecycle()
  val pickedMovieUri by viewModel.pickedMovieUri.collectAsStateWithLifecycle()
  val pickedMovieTitle by viewModel.pickedMovieTitle.collectAsStateWithLifecycle()
  val prefillRoom by viewModel.prefillRoom.collectAsStateWithLifecycle()
  val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
  val isBuffering by viewModel.isBuffering.collectAsStateWithLifecycle()
  val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()
  val cinemaFocusMode by viewModel.cinemaFocusMode.collectAsStateWithLifecycle()
  val isLandscape by viewModel.isLandscape.collectAsStateWithLifecycle()
  val resizeOption by viewModel.resizeOption.collectAsStateWithLifecycle()
  val subtitleConfig by viewModel.subtitleConfig.collectAsStateWithLifecycle()
  val audioTracks by viewModel.audioTracks.collectAsStateWithLifecycle()
  val subtitleTracks by viewModel.subtitleTracks.collectAsStateWithLifecycle()
  val syncMetrics by viewModel.syncMetrics.collectAsStateWithLifecycle()
  val durationCheck by viewModel.durationCheck.collectAsStateWithLifecycle()
  val partnerName by viewModel.partnerName.collectAsStateWithLifecycle()
  val partnerStatusPill by viewModel.partnerStatusPill.collectAsStateWithLifecycle()
  val selfReady by viewModel.selfReady.collectAsStateWithLifecycle()
  val partnerReady by viewModel.partnerReady.collectAsStateWithLifecycle()
  val countdownNumber by viewModel.countdownNumber.collectAsStateWithLifecycle()
  val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
  val latestToast by viewModel.latestToast.collectAsStateWithLifecycle()
  val reactions by viewModel.reactions.collectAsStateWithLifecycle()
  val updaterState by viewModel.updaterState.collectAsStateWithLifecycle()
  val ytPosMs by viewModel.ytPositionMs.collectAsStateWithLifecycle()
  val ytDurMs by viewModel.ytDurationMs.collectAsStateWithLifecycle()

  var lastHomeBackMs by remember { mutableLongStateOf(0L) }

  // Zero-permission SAF pickers (Google Play policy compliant!)
  val moviePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      viewModel.setPickedMovie(uri.toString(), queryDisplayName(context, uri))
    }
  }

  val subtitlePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      viewModel.setExternalSubtitle(uri.toString(), queryDisplayName(context, uri))
    }
  }

  // Keep orientation synced with Fullscreen toggle
  LaunchedEffect(isLandscape) {
    activity?.requestedOrientation = if (isLandscape) {
      ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    } else {
      ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
  }

  // Complete Back Gesture Hierarchy via BackNavigationLogic
  BackHandler(enabled = true) {
    val nonLeaveOverlayOpen = dialogs.showCreateRoom ||
      dialogs.showJoinRoom ||
      dialogs.showSoloSetup ||
      dialogs.showSettings ||
      dialogs.showUpdater ||
      dialogs.showOffsetSheet ||
      dialogs.showAudioSheet ||
      dialogs.showSubtitleSheet ||
      dialogs.showChatDrawer

    when (
      val action = BackNavigationLogic.resolveBack(
        hasNonLeaveOverlay = nonLeaveOverlayOpen,
        showLeaveConfirm = dialogs.showLeaveConfirm,
        isInPlayerRoom = activeSession != null,
        isSoloMode = activeSession?.isSolo == true,
        lastHomeBackMs = lastHomeBackMs,
        nowMs = System.currentTimeMillis(),
      )
    ) {
      BackNavigationLogic.BackAction.DismissLeaveConfirm -> viewModel.dismissLeaveConfirm()
      BackNavigationLogic.BackAction.CloseTopOverlay -> viewModel.closeAllOverlays()
      BackNavigationLogic.BackAction.PromptLeaveRoom -> viewModel.promptLeaveConfirm()
      BackNavigationLogic.BackAction.LeaveSoloPlayer -> viewModel.leaveRoom()
      is BackNavigationLogic.BackAction.ShowExitToast -> {
        lastHomeBackMs = action.timestampMs
        Toast.makeText(context, context.getString(R.string.press_back_again_exit), Toast.LENGTH_SHORT).show()
      }
      BackNavigationLogic.BackAction.ExitApp -> activity?.finish()
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    val session = activeSession
    if (session == null) {
      HomeScreen(
        displayName = displayName,
        recentRooms = recentRooms,
        onCreateRoomClick = viewModel::openCreateRoom,
        onJoinRoomClick = { viewModel.openJoinRoom(null) },
        onSoloWatchClick = viewModel::openSoloSetup,
        onRejoinRoom = { viewModel.openJoinRoom(it) },
        onDeleteRecent = viewModel::removeRecentRoom,
        onSettingsClick = viewModel::openSettings,
      )
    } else {
      PlayerRoomScreen(
        session = session,
        connectionState = connectionState,
        exoPlayer = viewModel.exoPlayer,
        ytHandle = viewModel.ytHandle,
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        isLocked = isLocked,
        cinemaFocusMode = cinemaFocusMode,
        isLandscape = isLandscape,
        resizeOption = resizeOption,
        subtitleConfig = subtitleConfig,
        syncMetrics = syncMetrics,
        partnerName = partnerName,
        partnerStatusPill = partnerStatusPill,
        selfReady = selfReady,
        partnerReady = partnerReady,
        countdownNumber = countdownNumber,
        canControlPlayback = viewModel.canControlPlayback(),
        chatMessages = chatMessages,
        latestToastMessage = latestToast,
        showChatDrawer = dialogs.showChatDrawer,
        reactions = reactions,
        ytPositionMs = ytPosMs,
        ytDurationMs = ytDurMs,
        onBackClick = {
          if (session.isSolo) viewModel.leaveRoom() else viewModel.promptLeaveConfirm()
        },
        onPlayPauseClick = viewModel::togglePlayPause,
        onSeekTo = viewModel::seekTo,
        onSeekDelta = viewModel::seekDelta,
        onToggleReady = viewModel::toggleReady,
        onTogglePolicy = viewModel::toggleControlPolicy,
        onToggleLock = viewModel::toggleLock,
        onToggleFocusMode = viewModel::toggleFocusMode,
        onToggleFullscreen = viewModel::toggleLandscape,
        onCycleResizeMode = viewModel::cycleResizeMode,
        onShareInvite = {
          val invite = viewModel.buildShareInvite()
          val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, invite)
          }
          context.startActivity(Intent.createChooser(shareIntent, "Share CineSync Room Invite"))
        },
        onOpenOffsetSheet = viewModel::openOffsetSheet,
        onOpenAudioSheet = viewModel::openAudioSheet,
        onOpenSubtitleSheet = viewModel::openSubtitleSheet,
        onToggleChat = viewModel::toggleChatDrawer,
        onSendChat = viewModel::sendChatMessage,
        onSendReaction = viewModel::sendReaction,
        onYtReady = viewModel::onYouTubeReady,
        onYtStateChanged = viewModel::onYouTubeStateChanged,
        onYtError = viewModel::onYouTubeError,
      )
    }

    // Modal Overlays
    val showScrim = dialogs.showCreateRoom ||
      dialogs.showJoinRoom ||
      dialogs.showSoloSetup ||
      dialogs.showSettings ||
      dialogs.showUpdater ||
      dialogs.showOffsetSheet ||
      dialogs.showAudioSheet ||
      dialogs.showSubtitleSheet

    if (showScrim) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(CinemaScrim)
          .clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = viewModel::closeAllOverlays,
          ),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier = Modifier.clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = {},
          ),
        ) {
          when {
            dialogs.showCreateRoom -> RoomSetupDialog(
              title = stringResource(R.string.home_create_room),
              isJoin = false,
              isSolo = false,
              pickedMovieTitle = pickedMovieTitle,
              pickedMovieUri = pickedMovieUri,
              onPickLocalMovie = {
                moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream"))
              },
              onConfirm = { code, pin, mode, ref, title, transport, lanIp, policy ->
                viewModel.startRoom(code, pin, true, false, mode, ref, title, transport, lanIp, policy)
              },
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showJoinRoom -> RoomSetupDialog(
              title = stringResource(R.string.home_join_room),
              isJoin = true,
              isSolo = false,
              pickedMovieTitle = pickedMovieTitle,
              pickedMovieUri = pickedMovieUri,
              initialCode = prefillRoom?.roomCode.orEmpty(),
              initialPin = prefillRoom?.roomPin.orEmpty(),
              initialLanIp = prefillRoom?.lanHostIp.orEmpty(),
              onPickLocalMovie = {
                moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream"))
              },
              onConfirm = { code, pin, mode, ref, title, transport, lanIp, policy ->
                viewModel.startRoom(code, pin, false, false, mode, ref, title, transport, lanIp, policy)
              },
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSoloSetup -> RoomSetupDialog(
              title = stringResource(R.string.home_solo_watch),
              isJoin = false,
              isSolo = true,
              pickedMovieTitle = pickedMovieTitle,
              pickedMovieUri = pickedMovieUri,
              onPickLocalMovie = {
                moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream"))
              },
              onConfirm = { code, pin, mode, ref, title, transport, lanIp, policy ->
                viewModel.startRoom(code, pin, true, true, mode, ref, title, transport, lanIp, policy)
              },
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSettings -> SettingsDialog(
              currentName = displayName,
              currentBroker = customBroker,
              currentRepo = repoOverride,
              onSave = viewModel::saveSettings,
              onOpenUpdater = viewModel::openUpdater,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showUpdater -> UpdaterDialog(
              state = updaterState,
              onCheckAgain = viewModel::checkForUpdates,
              onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showOffsetSheet -> SyncOffsetSheet(
              metrics = syncMetrics,
              durationCheck = durationCheck,
              onOffsetChange = viewModel::setSceneOffsetMs,
              onNudge = viewModel::nudgeSceneOffset,
              onReset = { viewModel.setSceneOffsetMs(0L) },
              onApplySuggested = { suggested ->
                viewModel.setSceneOffsetMs(suggested)
                Toast.makeText(context, "Suggested offset applied", Toast.LENGTH_SHORT).show()
              },
              onRecalibrate = viewModel::runClockCalibrationBurst,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showAudioSheet -> AudioTrackSheet(
              tracks = audioTracks,
              onSelectTrack = viewModel::selectAudioTrack,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSubtitleSheet -> SubtitleSheet(
              tracks = subtitleTracks,
              config = subtitleConfig,
              onToggleEnabled = viewModel::setSubtitlesEnabled,
              onSelectTrack = viewModel::selectSubtitleTrack,
              onPickExternalFile = {
                subtitlePickerLauncher.launch(arrayOf("*/*"))
              },
              onSizeChange = viewModel::setSubtitleSize,
              onDelayChange = viewModel::setSubtitleDelay,
              onDismiss = viewModel::closeAllOverlays,
            )
          }
        }
      }
    }

    if (dialogs.showLeaveConfirm) {
      AlertDialog(
        onDismissRequest = viewModel::dismissLeaveConfirm,
        title = { Text(stringResource(R.string.leave_room_title)) },
        text = { Text(stringResource(R.string.leave_room_message)) },
        confirmButton = {
          Button(
            onClick = viewModel::leaveRoom,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          ) {
            Text(stringResource(R.string.action_leave))
          }
        },
        dismissButton = {
          TextButton(onClick = viewModel::dismissLeaveConfirm) {
            Text(stringResource(R.string.action_stay))
          }
        },
      )
    }
  }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String {
  return try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) return cursor.getString(idx) ?: "Movie"
      }
    }
    uri.lastPathSegment?.substringAfterLast('/') ?: "Movie"
  } catch (_: Throwable) {
    "Movie"
  }
}
