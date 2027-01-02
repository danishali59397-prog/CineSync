package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.WatchMemoryScrapbook
import com.example.friends.FriendsHubOverlay
import com.example.friends.FriendsRelayController
import com.example.friends.IncomingRoomInviteBanner
import com.example.model.ControlPolicy
import com.example.model.TransportMode
import com.example.model.WatchMode
import com.example.navigation.BackNavigationLogic
import com.example.player.EpisodeItem
import com.example.player.SeriesQueueEngine
import com.example.ui.components.AudioEnhancerAndEyeCareSheet
import com.example.ui.components.AudioTrackSheet
import com.example.ui.components.IntermissionPickerSheet
import com.example.ui.components.InviteQrDialog
import com.example.ui.components.MoreToolsSheet
import com.example.ui.components.RatingMemorySheet
import com.example.ui.components.RoomSetupDialog
import com.example.ui.components.SceneBookmarksSheet
import com.example.ui.components.ScrapbookDialog
import com.example.ui.components.SeriesQueueSheet
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SleepTimerSheet
import com.example.ui.components.SubtitleStudioSheet
import com.example.ui.components.SyncOffsetSheet
import com.example.ui.components.SyncRadarDialog
import com.example.ui.components.ChangeVideoDialog
import com.example.ui.components.UpdaterDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayerRoomScreen
import com.example.ui.theme.CinemaScrim
import com.example.ui.theme.CineSyncTheme

@Composable
fun CineSyncApp(viewModel: CineSyncViewModel = viewModel()) {
  val context = LocalContext.current
  val activity = context as? Activity

  val displayName by viewModel.displayName.collectAsStateWithLifecycle()
  val customBroker by viewModel.customBrokerUrl.collectAsStateWithLifecycle()
  val repoOverride by viewModel.githubRepoOverride.collectAsStateWithLifecycle()
  val autoPip by viewModel.autoPipEnabled.collectAsStateWithLifecycle()
  val muteVoiceNotes by viewModel.muteVoiceNotes.collectAsStateWithLifecycle()
  val skipIntroSeconds by viewModel.skipIntroSeconds.collectAsStateWithLifecycle()
  val eyeCareDim by viewModel.eyeCareDimFraction.collectAsStateWithLifecycle()
  val audioPreset by viewModel.audioPreset.collectAsStateWithLifecycle()
  val recentRooms by viewModel.recentRooms.collectAsStateWithLifecycle()
  val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
  val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
  val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
  val dialogs by viewModel.dialogs.collectAsStateWithLifecycle()
  val pickedMovieUri by viewModel.pickedMovieUri.collectAsStateWithLifecycle()
  val pickedMovieTitle by viewModel.pickedMovieTitle.collectAsStateWithLifecycle()
  val queueEpisodes by viewModel.queueEpisodes.collectAsStateWithLifecycle()
  val queueIndex by viewModel.queueIndex.collectAsStateWithLifecycle()
  val nextEpisodeCountdown by viewModel.nextEpisodeCountdown.collectAsStateWithLifecycle()
  val prefillRoom by viewModel.prefillRoom.collectAsStateWithLifecycle()
  val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
  val isBuffering by viewModel.isBuffering.collectAsStateWithLifecycle()
  val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()
  val inPipMode by viewModel.inPipMode.collectAsStateWithLifecycle()
  val cinemaFocusMode by viewModel.cinemaFocusMode.collectAsStateWithLifecycle()
  val isLandscape by viewModel.isLandscape.collectAsStateWithLifecycle()
  val resizeOption by viewModel.resizeOption.collectAsStateWithLifecycle()
  val subtitleStyle by viewModel.subtitleStyle.collectAsStateWithLifecycle()
  val audioTracks by viewModel.audioTracks.collectAsStateWithLifecycle()
  val subtitleTracks by viewModel.subtitleTracks.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
  val syncMetrics by viewModel.syncMetrics.collectAsStateWithLifecycle()
  val durationCheck by viewModel.durationCheck.collectAsStateWithLifecycle()
  val partnerName by viewModel.partnerName.collectAsStateWithLifecycle()
  val partnerStatusPill by viewModel.partnerStatusPill.collectAsStateWithLifecycle()
  val nudgeBanner by viewModel.nudgeBanner.collectAsStateWithLifecycle()
  val partnerIsTyping by viewModel.partnerIsTyping.collectAsStateWithLifecycle()
  val incomingVoiceLabel by viewModel.incomingVoiceLabel.collectAsStateWithLifecycle()
  val isRecordingVoice by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
  val recordingElapsedSec by viewModel.recordingElapsedSec.collectAsStateWithLifecycle()
  val selfReady by viewModel.selfReady.collectAsStateWithLifecycle()
  val partnerReady by viewModel.partnerReady.collectAsStateWithLifecycle()
  val countdownNumber by viewModel.countdownNumber.collectAsStateWithLifecycle()
  val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
  val latestToast by viewModel.latestToast.collectAsStateWithLifecycle()
  val unreadChatCount by viewModel.unreadChatCount.collectAsStateWithLifecycle()
  val reactions by viewModel.reactions.collectAsStateWithLifecycle()
  val updaterState by viewModel.updaterState.collectAsStateWithLifecycle()
  val ytDurMs by viewModel.ytDurationMs.collectAsStateWithLifecycle()
  val ytShowTapToResume by viewModel.ytShowTapToResume.collectAsStateWithLifecycle()

  // V3 Cinema Soul state
  val moodTheme by viewModel.moodTheme.collectAsStateWithLifecycle()
  val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
  val memories by viewModel.memories.collectAsStateWithLifecycle()
  val scrapbookStats = remember(memories) { WatchMemoryScrapbook.computeStats(memories) }
  val pointerModeEnabled by viewModel.pointerModeEnabled.collectAsStateWithLifecycle()
  val pointerRipples by viewModel.pointerRipples.collectAsStateWithLifecycle()
  val intermissionState by viewModel.intermissionState.collectAsStateWithLifecycle()
  val activePoll by viewModel.activePoll.collectAsStateWithLifecycle()
  val partnerPresence by viewModel.partnerPresence.collectAsStateWithLifecycle()
  val nudgeCooldownSec by viewModel.nudgeCooldownSec.collectAsStateWithLifecycle()
  val secondarySubCues by viewModel.secondarySubCues.collectAsStateWithLifecycle()
  val secondarySubName by viewModel.secondarySubName.collectAsStateWithLifecycle()
  val secondarySubEnabled by viewModel.secondarySubEnabled.collectAsStateWithLifecycle()
  val secondarySubSizeSp by viewModel.secondarySubSizeSp.collectAsStateWithLifecycle()
  val secondarySubColor by viewModel.secondarySubColor.collectAsStateWithLifecycle()
  val sessionReactionsCount by viewModel.sessionReactionsCount.collectAsStateWithLifecycle()
  val partnerRating by viewModel.partnerRating.collectAsStateWithLifecycle()
  val partnerMood by viewModel.partnerMood.collectAsStateWithLifecycle()
  val partnerRatingNote by viewModel.partnerRatingNote.collectAsStateWithLifecycle()

  // V4 Master Polish state
  val turboLiteMode by viewModel.turboLiteMode.collectAsStateWithLifecycle()
  val turboLiteEnabled by viewModel.turboLiteEnabled.collectAsStateWithLifecycle()
  val cacheSizeLabel by viewModel.cacheSizeLabel.collectAsStateWithLifecycle()
  val customQuickReplies by viewModel.customQuickReplies.collectAsStateWithLifecycle()
  val portraitTheaterMode by viewModel.portraitTheaterMode.collectAsStateWithLifecycle()
  val clarityRewindState by viewModel.clarityRewindState.collectAsStateWithLifecycle()
  val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()

  // V5 Real-Device Fixes & Presence state
  val roomPresence by viewModel.roomPresence.collectAsStateWithLifecycle()
  val relayDiagnostics by viewModel.relayDiagnostics.collectAsStateWithLifecycle()
  val hostSuggestedMovieTitle by viewModel.hostSuggestedMovieTitle.collectAsStateWithLifecycle()
  val showQuickTypeBarRequest by viewModel.showQuickTypeBarRequest.collectAsStateWithLifecycle()
  val isAppInForeground by viewModel.isAppInForegroundFlow.collectAsStateWithLifecycle()

  // V5 Master Upgrade state
  val slowNetAntiBuffer by viewModel.slowNetAntiBuffer.collectAsStateWithLifecycle()
  val soundboardMuted by viewModel.soundboardMuted.collectAsStateWithLifecycle()
  val soundboardCooldownSec by viewModel.soundboardCooldownSec.collectAsStateWithLifecycle()
  val turnServerUrl by viewModel.turnServerUrl.collectAsStateWithLifecycle()
  val turnUsername by viewModel.turnUsername.collectAsStateWithLifecycle()
  val turnCredential by viewModel.turnCredential.collectAsStateWithLifecycle()
  val activeStreamQuality by viewModel.activeStreamQuality.collectAsStateWithLifecycle()
  val activeCombo by viewModel.activeComboEvent.collectAsStateWithLifecycle()
  val highlightSparks by viewModel.highlightSparks.collectAsStateWithLifecycle()
  val cooperativeHold by viewModel.cooperativeHold.collectAsStateWithLifecycle()
  val natBlocked by viewModel.natBlocked.collectAsStateWithLifecycle()
  val youtubeErrorInfo by viewModel.youtubeErrorInfo.collectAsStateWithLifecycle()
  val showChangeVideoDialog by viewModel.showChangeVideoDialog.collectAsStateWithLifecycle()
  val isInSyncPulse by viewModel.isInSyncPulse.collectAsStateWithLifecycle()
  val showDurationMismatchSlider by viewModel.showDurationMismatchSlider.collectAsStateWithLifecycle()
  val turnConfig = remember(turnServerUrl, turnUsername, turnCredential) {
    com.example.stream.TurnServerConfig(turnServerUrl, turnUsername, turnCredential)
  }
  val readClipboard: () -> String = remember(context) {
    {
      val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
      cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    }
  }

  val hasAudioPermission = ContextCompat.checkSelfPermission(
    context,
    Manifest.permission.RECORD_AUDIO,
  ) == PackageManager.PERMISSION_GRANTED

  var lastHomeBackMs by remember { mutableLongStateOf(0L) }

  // Isolated Friends Hub & Direct Lobby Chat controller (reuses EMQX WSS, zero impact on room relay)
  val friendsController = remember(context) { FriendsRelayController(context.applicationContext) }
  var showFriendsHub by remember { mutableStateOf(false) }
  val friendsList by friendsController.friends.collectAsStateWithLifecycle()
  val friendsUnreadCount = remember(friendsList) { friendsList.sumOf { it.unreadCount } }
  val pendingRoomInvite by friendsController.pendingInvite.collectAsStateWithLifecycle()

  LaunchedEffect(displayName) {
    friendsController.syncMyDisplayName(displayName)
  }

  DisposableEffect(friendsController) {
    friendsController.start()
    onDispose {
      friendsController.dispose()
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> viewModel.onChatForegroundChanged(true)
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.onChatForegroundChanged(false)
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Lazy RECORD_AUDIO runtime permission launcher (ONLY triggered when user taps mic!)
  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (!granted) {
      Toast.makeText(context, "Microphone permission needed for Hold-to-Talk voice notes", Toast.LENGTH_SHORT).show()
    }
  }

  // Zero-permission SAF pickers
  val moviePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val title = queryDisplayName(context, uri)
      if (activeSession != null) {
        viewModel.setGuestLocalMovie(uri.toString(), title)
      } else {
        viewModel.setPickedMovie(uri.toString(), title)
      }
    }
  }

  val multiEpisodeLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris: List<Uri> ->
    if (uris.isNotEmpty()) {
      val items = uris.map { uri ->
        runCatching {
          context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        EpisodeItem(uri = uri.toString(), title = queryDisplayName(context, uri))
      }
      viewModel.setPickedQueue(items, startPlayingIfActive = activeSession != null)
      Toast.makeText(context, "Queued ${items.size} episodes (sorted)", Toast.LENGTH_SHORT).show()
    }
  }

  val seasonFolderLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree(),
  ) { treeUri: Uri? ->
    if (treeUri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val items = queryVideosInFolder(context, treeUri)
      if (items.isNotEmpty()) {
        viewModel.setPickedQueue(items, startPlayingIfActive = activeSession != null)
        Toast.makeText(context, "Loaded ${items.size} episodes from folder", Toast.LENGTH_SHORT).show()
      } else {
        Toast.makeText(context, "No video files found in folder", Toast.LENGTH_SHORT).show()
      }
    }
  }

  val subtitlePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      viewModel.setExternalSubtitle(uri.toString(), queryDisplayName(context, uri))
    }
  }

  val dualSubtitlePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      viewModel.loadSecondarySubtitle(uri.toString(), queryDisplayName(context, uri))
    }
  }

  LaunchedEffect(isLandscape, activeSession != null) {
    activity?.requestedOrientation = when {
      activeSession == null -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      isLandscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
  }

  BackHandler(enabled = true) {
    val nonLeaveOverlayOpen = dialogs.showCreateRoom ||
      dialogs.showJoinRoom ||
      dialogs.showSoloSetup ||
      dialogs.showSettings ||
      dialogs.showUpdater ||
      dialogs.showOffsetSheet ||
      dialogs.showAudioSheet ||
      dialogs.showSubtitleSheet ||
      dialogs.showAudioEnhancerSheet ||
      dialogs.showBookmarksSheet ||
      dialogs.showQueueSheet ||
      dialogs.showSyncRadar ||
      dialogs.showChatDrawer ||
      dialogs.showIntermissionPicker ||
      dialogs.showRatingSheet ||
      dialogs.showInviteQrSheet ||
      dialogs.showScrapbookSheet ||
      dialogs.showPollCreator ||
      dialogs.showSleepTimerSheet ||
      dialogs.showMoreToolsSheet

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

  CineSyncTheme(moodTheme = moodTheme) {
  Box(modifier = Modifier.fillMaxSize()) {
    val session = activeSession
    if (session == null) {
      HomeScreen(
        displayName = displayName,
        recentRooms = recentRooms,
        watchHistory = watchHistory,
        scrapbookStats = scrapbookStats,
        onOpenScrapbook = viewModel::openScrapbookSheet,
        onCreateRoomClick = viewModel::openCreateRoom,
        onJoinRoomClick = { viewModel.openJoinRoom(null) },
        onSoloWatchClick = viewModel::openSoloSetup,
        onResumeHistory = viewModel::resumeFromHistory,
        onDeleteHistory = viewModel::removeWatchHistory,
        onRejoinRoom = { viewModel.openJoinRoom(it) },
        onDeleteRecent = viewModel::removeRecentRoom,
        onSettingsClick = viewModel::openSettings,
        onFriendsClick = { showFriendsHub = true },
        friendsUnreadCount = friendsUnreadCount,
      )
    } else {
      PlayerRoomRoute(
        session = session,
        viewModel = viewModel,
        inPipMode = inPipMode,
        isAppInForeground = isAppInForeground,
        hasAudioPermission = hasAudioPermission,
        turnConfig = turnConfig,
        onLaunchMicPermission = {
          micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onChooseLocalMovie = {
          moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream"))
        },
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
      dialogs.showSubtitleSheet ||
      dialogs.showAudioEnhancerSheet ||
      dialogs.showBookmarksSheet ||
      dialogs.showQueueSheet ||
      dialogs.showSyncRadar ||
      dialogs.showScrapbookSheet ||
      dialogs.showSleepTimerSheet ||
      dialogs.showMoreToolsSheet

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
              onPickLocalMovie = { moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickMultipleEpisodes = { multiEpisodeLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickSeasonFolder = { seasonFolderLauncher.launch(null) },
              onPasteFromClipboard = readClipboard,
              defaultStreamQuality = activeStreamQuality,
              onConfirm = { code, mode, ref, title, transport, lanIp, policy, streamMode, quality ->
                viewModel.startRoom(
                  code, true, false, mode, ref, title, transport, lanIp, policy,
                  hostStreamMode = streamMode, streamQuality = quality,
                )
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
              initialLanIp = prefillRoom?.lanHostIp.orEmpty(),
              onPickLocalMovie = { moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickMultipleEpisodes = { multiEpisodeLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickSeasonFolder = { seasonFolderLauncher.launch(null) },
              onPasteFromClipboard = readClipboard,
              defaultStreamQuality = activeStreamQuality,
              onConfirm = { code, mode, ref, title, transport, lanIp, policy, _, quality ->
                viewModel.startRoom(
                  code, false, false, mode, ref, title, transport, lanIp, policy,
                  streamQuality = quality,
                )
              },
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSoloSetup -> RoomSetupDialog(
              title = stringResource(R.string.home_solo_watch),
              isJoin = false,
              isSolo = true,
              pickedMovieTitle = pickedMovieTitle,
              pickedMovieUri = pickedMovieUri,
              onPickLocalMovie = { moviePickerLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickMultipleEpisodes = { multiEpisodeLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickSeasonFolder = { seasonFolderLauncher.launch(null) },
              onPasteFromClipboard = readClipboard,
              defaultStreamQuality = activeStreamQuality,
              onConfirm = { code, mode, ref, title, transport, lanIp, policy, _, _ ->
                viewModel.startRoom(code, true, true, mode, ref, title, transport, lanIp, policy)
              },
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSettings -> SettingsDialog(
              currentName = displayName,
              currentBroker = customBroker,
              currentRepo = repoOverride,
              currentAutoPip = autoPip,
              currentMoodTheme = moodTheme,
              currentHapticsEnabled = hapticsEnabled,
              currentTurboLiteMode = turboLiteMode,
              turboLiteActive = turboLiteEnabled,
              deviceRamLabel = viewModel.deviceRamLabel,
              cacheSizeLabel = cacheSizeLabel,
              customQuickReplies = customQuickReplies,
              currentSlowNetAntiBuffer = slowNetAntiBuffer,
              currentTurnUrl = turnServerUrl,
              currentTurnUsername = turnUsername,
              currentTurnCredential = turnCredential,
              onSave = viewModel::saveSettings,
              onSaveTurnConfig = viewModel::saveTurnConfig,
              onToggleSlowNetAntiBuffer = viewModel::setSlowNetAntiBuffer,
              onSelectMoodTheme = viewModel::setMoodTheme,
              onToggleHaptics = viewModel::setHapticsEnabled,
              onSelectTurboLiteMode = viewModel::setTurboLiteMode,
              onCleanCache = viewModel::cleanCacheNow,
              onAddQuickReply = viewModel::addQuickReply,
              onUpdateQuickReply = viewModel::updateQuickReply,
              onRemoveQuickReply = viewModel::removeQuickReply,
              onResetQuickReplies = viewModel::resetQuickReplies,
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
            dialogs.showSubtitleSheet -> SubtitleStudioSheet(
              tracks = subtitleTracks,
              style = subtitleStyle,
              secondarySubName = secondarySubName,
              secondarySubEnabled = secondarySubEnabled,
              secondarySubSizeSp = secondarySubSizeSp,
              secondarySubColor = secondarySubColor,
              onStyleChange = viewModel::updateSubtitleStyle,
              onSelectTrack = viewModel::selectSubtitleTrack,
              onPickExternalFile = { subtitlePickerLauncher.launch(arrayOf("*/*")) },
              onPickSecondarySubtitle = { dualSubtitlePickerLauncher.launch(arrayOf("*/*")) },
              onToggleSecondarySubtitle = viewModel::setSecondarySubEnabled,
              onSecondarySubSizeChange = viewModel::setSecondarySubSizeSp,
              onSecondarySubColorChange = viewModel::setSecondarySubColor,
              onClearSecondarySubtitle = viewModel::clearSecondarySubtitle,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showAudioEnhancerSheet -> AudioEnhancerAndEyeCareSheet(
              selectedPreset = audioPreset,
              eyeCareDimFraction = eyeCareDim,
              skipIntroSeconds = skipIntroSeconds,
              muteVoiceNotes = muteVoiceNotes,
              onSelectPreset = viewModel::selectAudioPreset,
              onEyeCareDimChange = viewModel::setEyeCareDim,
              onSkipIntroPresetChange = viewModel::setSkipIntroPreset,
              onToggleMuteVoiceNotes = viewModel::setMuteVoiceNotes,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showBookmarksSheet -> SceneBookmarksSheet(
              bookmarks = bookmarks,
              currentPositionMs = viewModel.currentPositionForUi(),
              onAddBookmark = viewModel::addBookmarkAtCurrentScene,
              onJumpToBookmark = viewModel::jumpToBookmark,
              onDeleteBookmark = viewModel::deleteBookmark,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showQueueSheet -> SeriesQueueSheet(
              episodes = queueEpisodes,
              currentIndex = queueIndex,
              onSelectEpisode = { viewModel.loadQueueEpisode(it, true) },
              onPickMultipleEpisodes = { multiEpisodeLauncher.launch(arrayOf("video/*", "application/octet-stream")) },
              onPickSeasonFolder = { seasonFolderLauncher.launch(null) },
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSyncRadar -> SyncRadarDialog(
              connectionState = connectionState,
              metrics = syncMetrics,
              onForceResync = viewModel::forceResyncNow,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showScrapbookSheet -> ScrapbookDialog(
              stats = scrapbookStats,
              memories = memories,
              onShareMemory = viewModel::shareSavedMemory,
              onDeleteMemory = viewModel::deleteMemory,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showSleepTimerSheet -> SleepTimerSheet(
              state = sleepTimerState,
              onSelectMode = viewModel::setSleepTimer,
              onDismiss = viewModel::closeAllOverlays,
            )
            dialogs.showMoreToolsSheet && activeSession != null -> {
              val s = activeSession!!
              MoreToolsSheet(
                watchMode = s.watchMode,
                isSolo = s.isSolo,
                isHost = s.isHost,
                controlPolicy = s.controlPolicy,
                canControlPlayback = viewModel.canControlPlayback(),
                pointerModeEnabled = pointerModeEnabled,
                cinemaFocusMode = cinemaFocusMode,
                muteVoiceNotes = muteVoiceNotes,
                skipIntroSeconds = skipIntroSeconds,
                nudgeCooldownSec = nudgeCooldownSec,
                clarityActiveLabel = if (clarityRewindState.active) "${clarityRewindState.remainingSec}s" else "",
                sleepTimerLabel = if (sleepTimerState.isActive) sleepTimerState.mode.label else "Off",
                resizeLabel = resizeOption.label,
                onSkipIntro = viewModel::skipIntroTogether,
                onClarityRewind = viewModel::triggerSmartClarityRewind,
                onOpenSleepTimer = viewModel::openSleepTimerSheet,
                onOpenBookmarks = viewModel::openBookmarksSheet,
                onOpenQueue = viewModel::openQueueSheet,
                onTogglePointerMode = viewModel::togglePointerMode,
                onOpenIntermission = viewModel::openIntermissionPicker,
                onSendNudge = viewModel::sendNudge,
                onOpenQrInvite = viewModel::openInviteQrSheet,
                onOpenAudioEnhancer = viewModel::openAudioEnhancerSheet,
                onOpenAudioTracks = viewModel::openAudioSheet,
                onOpenSubtitles = viewModel::openSubtitleSheet,
                onOpenSyncOffset = viewModel::openOffsetSheet,
                onCycleResizeMode = viewModel::cycleResizeMode,
                onTogglePolicy = viewModel::toggleControlPolicy,
                onToggleFocusMode = viewModel::toggleFocusMode,
                onToggleMuteVoice = { viewModel.setMuteVoiceNotes(!muteVoiceNotes) },
                onToggleLock = viewModel::toggleLock,
                onOpenRating = viewModel::openRatingSheet,
                onTogglePortraitTheater = viewModel::togglePortraitTheaterMode,
                onOpenQuickType = viewModel::requestQuickTypeBar,
                slowNetAntiBuffer = slowNetAntiBuffer,
                onToggleSlowNetAntiBuffer = viewModel::toggleSlowNetAntiBuffer,
                onOpenChangeVideo = viewModel::openChangeVideoDialog,
                onDismiss = viewModel::closeAllOverlays,
              )
            }
          }
        }
      }
    }

    // V3 Standalone Dialogs
    if (dialogs.showInviteQrSheet && activeSession != null) {
      val s = activeSession!!
      InviteQrDialog(
        roomCode = s.roomCode,
        deepLink = viewModel.buildCurrentRoomDeepLink(),
        onCopyInvite = {
          val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
          cm?.setPrimaryClip(android.content.ClipData.newPlainText("CineSync Invite", viewModel.buildShareInvite()))
          Toast.makeText(context, "Invite copied!", Toast.LENGTH_SHORT).show()
        },
        onShareInvite = {
          val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, viewModel.buildShareInvite())
          }
          context.startActivity(Intent.createChooser(shareIntent, "Share CineSync Room Invite"))
        },
        onInviteFriend = {
          viewModel.closeAllOverlays()
          showFriendsHub = true
        },
        onDismiss = viewModel::closeAllOverlays,
      )
    }

    if (dialogs.showIntermissionPicker) {
      IntermissionPickerSheet(
        onStartMinutes = { viewModel.startIntermission(it, emitToPartner = true) },
        onDismiss = viewModel::closeAllOverlays,
      )
    }

    if (dialogs.showRatingSheet) {
      RatingMemorySheet(
        movieTitle = activeSession?.mediaTitle.orEmpty(),
        partnerRating = partnerRating,
        partnerMood = partnerMood,
        partnerNote = partnerRatingNote,
        reactionsCount = sessionReactionsCount,
        onSaveToScrapbook = viewModel::saveAndSyncRatingMemory,
        onSavePngToGallery = viewModel::exportMemoryPngToGallery,
        onShareMemoryCard = viewModel::shareMemoryCardImage,
        onDismiss = viewModel::closeAllOverlays,
      )
    }

    if (showChangeVideoDialog) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(CinemaScrim)
          .clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = viewModel::dismissChangeVideoDialog,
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
          ChangeVideoDialog(
            onPasteFromClipboard = readClipboard,
            onConfirmYouTubeOrLink = viewModel::switchRoomVideo,
            onDismiss = viewModel::dismissChangeVideoDialog,
          )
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
    if (showFriendsHub) {
      FriendsHubOverlay(
        controller = friendsController,
        activeRoomCode = activeSession?.takeUnless { it.isSolo }?.roomCode,
        activeMediaTitle = activeSession?.mediaTitle.orEmpty(),
        activeWatchMode = activeSession?.watchMode?.name ?: "LOCAL",
        onDismiss = { showFriendsHub = false },
      )
    }

    IncomingRoomInviteBanner(
      invite = pendingRoomInvite,
      onJoinNow = { invite ->
        friendsController.dismissPendingInvite()
        showFriendsHub = false
        val targetMode = WatchMode.entries.firstOrNull { it.name == invite.watchMode } ?: WatchMode.LOCAL
        viewModel.startRoom(
          roomCode = invite.roomCode,
          isHost = false,
          isSolo = false,
          watchMode = targetMode,
          mediaRef = "",
          mediaTitle = invite.mediaTitle,
          transportMode = TransportMode.CLOUD_WSS,
          lanHostIp = "",
          policy = ControlPolicy.EVERYONE,
        )
      },
      onLater = friendsController::dismissPendingInvite,
      modifier = Modifier.align(Alignment.TopCenter),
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

private fun queryVideosInFolder(context: android.content.Context, treeUri: Uri): List<EpisodeItem> {
  return try {
    val docId = DocumentsContract.getTreeDocumentId(treeUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
    val projection = arrayOf(
      DocumentsContract.Document.COLUMN_DOCUMENT_ID,
      DocumentsContract.Document.COLUMN_DISPLAY_NAME,
      DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    val list = ArrayList<EpisodeItem>()
    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      while (cursor.moveToNext()) {
        val id = cursor.getString(0) ?: continue
        val name = cursor.getString(1) ?: continue
        val mime = cursor.getString(2).orEmpty()
        if (mime.startsWith("video/") || SeriesQueueEngine.isSupportedVideoName(name)) {
          val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
          list.add(EpisodeItem(uri = fileUri.toString(), title = name))
        }
      }
    }
    SeriesQueueEngine.sortNaturally(list)
  } catch (_: Throwable) {
    emptyList()
  }
}

@Composable
private fun PlayerRoomRoute(
  session: com.example.model.RoomSession,
  viewModel: CineSyncViewModel,
  inPipMode: Boolean,
  isAppInForeground: Boolean,
  hasAudioPermission: Boolean,
  turnConfig: com.example.stream.TurnServerConfig,
  onLaunchMicPermission: () -> Unit,
  onChooseLocalMovie: () -> Unit,
) {
  val context = LocalContext.current
  val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
  val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
  val isBuffering by viewModel.isBuffering.collectAsStateWithLifecycle()
  val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()
  val cinemaFocusMode by viewModel.cinemaFocusMode.collectAsStateWithLifecycle()
  val isLandscape by viewModel.isLandscape.collectAsStateWithLifecycle()
  val resizeOption by viewModel.resizeOption.collectAsStateWithLifecycle()
  val subtitleStyle by viewModel.subtitleStyle.collectAsStateWithLifecycle()
  val eyeCareDim by viewModel.eyeCareDimFraction.collectAsStateWithLifecycle()
  val skipIntroSeconds by viewModel.skipIntroSeconds.collectAsStateWithLifecycle()
  val queueEpisodes by viewModel.queueEpisodes.collectAsStateWithLifecycle()
  val queueIndex by viewModel.queueIndex.collectAsStateWithLifecycle()
  val nextEpisodeCountdown by viewModel.nextEpisodeCountdown.collectAsStateWithLifecycle()
  val syncMetrics by viewModel.syncMetrics.collectAsStateWithLifecycle()
  val partnerName by viewModel.partnerName.collectAsStateWithLifecycle()
  val partnerStatusPill by viewModel.partnerStatusPill.collectAsStateWithLifecycle()
  val nudgeBanner by viewModel.nudgeBanner.collectAsStateWithLifecycle()
  val partnerIsTyping by viewModel.partnerIsTyping.collectAsStateWithLifecycle()
  val incomingVoiceLabel by viewModel.incomingVoiceLabel.collectAsStateWithLifecycle()
  val isRecordingVoice by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
  val recordingElapsedSec by viewModel.recordingElapsedSec.collectAsStateWithLifecycle()
  val muteVoiceNotes by viewModel.muteVoiceNotes.collectAsStateWithLifecycle()
  val selfReady by viewModel.selfReady.collectAsStateWithLifecycle()
  val partnerReady by viewModel.partnerReady.collectAsStateWithLifecycle()
  val countdownNumber by viewModel.countdownNumber.collectAsStateWithLifecycle()
  val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
  val latestToast by viewModel.latestToast.collectAsStateWithLifecycle()
  val dialogs by viewModel.dialogs.collectAsStateWithLifecycle()
  val unreadChatCount by viewModel.unreadChatCount.collectAsStateWithLifecycle()
  val reactions by viewModel.reactions.collectAsStateWithLifecycle()
  val ytDurMs by viewModel.ytDurationMs.collectAsStateWithLifecycle()
  val ytShowTapToResume by viewModel.ytShowTapToResume.collectAsStateWithLifecycle()
  val pointerModeEnabled by viewModel.pointerModeEnabled.collectAsStateWithLifecycle()
  val pointerRipples by viewModel.pointerRipples.collectAsStateWithLifecycle()
  val intermissionState by viewModel.intermissionState.collectAsStateWithLifecycle()
  val activePoll by viewModel.activePoll.collectAsStateWithLifecycle()
  val partnerPresence by viewModel.partnerPresence.collectAsStateWithLifecycle()
  val nudgeCooldownSec by viewModel.nudgeCooldownSec.collectAsStateWithLifecycle()
  val secondarySubCues by viewModel.secondarySubCues.collectAsStateWithLifecycle()
  val secondarySubEnabled by viewModel.secondarySubEnabled.collectAsStateWithLifecycle()
  val secondarySubSizeSp by viewModel.secondarySubSizeSp.collectAsStateWithLifecycle()
  val secondarySubColor by viewModel.secondarySubColor.collectAsStateWithLifecycle()
  val turboLiteEnabled by viewModel.turboLiteEnabled.collectAsStateWithLifecycle()
  val portraitTheaterMode by viewModel.portraitTheaterMode.collectAsStateWithLifecycle()
  val clarityRewindState by viewModel.clarityRewindState.collectAsStateWithLifecycle()
  val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
  val customQuickReplies by viewModel.customQuickReplies.collectAsStateWithLifecycle()
  val roomPresence by viewModel.roomPresence.collectAsStateWithLifecycle()
  val relayDiagnostics by viewModel.relayDiagnostics.collectAsStateWithLifecycle()
  val hostSuggestedMovieTitle by viewModel.hostSuggestedMovieTitle.collectAsStateWithLifecycle()
  val showQuickTypeBarRequest by viewModel.showQuickTypeBarRequest.collectAsStateWithLifecycle()
  val activeStreamQuality by viewModel.activeStreamQuality.collectAsStateWithLifecycle()
  val natBlocked by viewModel.natBlocked.collectAsStateWithLifecycle()
  val youtubeErrorInfo by viewModel.youtubeErrorInfo.collectAsStateWithLifecycle()
  val cooperativeHold by viewModel.cooperativeHold.collectAsStateWithLifecycle()
  val activeCombo by viewModel.activeComboEvent.collectAsStateWithLifecycle()
  val highlightSparks by viewModel.highlightSparks.collectAsStateWithLifecycle()
  val soundboardMuted by viewModel.soundboardMuted.collectAsStateWithLifecycle()
  val soundboardCooldownSec by viewModel.soundboardCooldownSec.collectAsStateWithLifecycle()
  val isInSyncPulse by viewModel.isInSyncPulse.collectAsStateWithLifecycle()
  val showDurationMismatchSlider by viewModel.showDurationMismatchSlider.collectAsStateWithLifecycle()
  val sharedQueue by viewModel.sharedQueue.collectAsStateWithLifecycle()
  val pinnedMessageId by viewModel.pinnedMessageId.collectAsStateWithLifecycle()
  val myMood by viewModel.myMood.collectAsStateWithLifecycle()
  val partnerLiveMood by viewModel.partnerLiveMood.collectAsStateWithLifecycle()
  val cinemaFloatMessage by viewModel.cinemaFloatMessage.collectAsStateWithLifecycle()
  val syncPulseActive by viewModel.syncPulseActive.collectAsStateWithLifecycle()
  val myLiveStarRating by viewModel.myLiveStarRating.collectAsStateWithLifecycle()
  val partnerStarRating by viewModel.partnerRating.collectAsStateWithLifecycle()
  val activeCinemaFx by viewModel.activeCinemaFx.collectAsStateWithLifecycle()
  val fxCooldownUntilMs by viewModel.fxCooldownUntilMs.collectAsStateWithLifecycle()
  val syncStatusBadge by viewModel.syncStatusBadge.collectAsStateWithLifecycle()
  val activeYtQualityRaw by viewModel.activeYtQualityRaw.collectAsStateWithLifecycle()
  val sessionWebTabUrl by viewModel.sessionWebTabUrl.collectAsStateWithLifecycle()

  PlayerRoomScreen(
    session = session,
    connectionState = connectionState,
    exoPlayer = viewModel.exoPlayer,
    ytHandle = viewModel.ytHandle,
    webPageHandle = viewModel.webPageHandle,
    isPlaying = isPlaying,
    isBuffering = isBuffering,
    isLocked = isLocked,
    inPipMode = inPipMode,
    cinemaFocusMode = cinemaFocusMode,
    isLandscape = isLandscape,
    resizeOption = resizeOption,
    subtitleStyle = subtitleStyle,
    eyeCareDimFraction = eyeCareDim,
    skipIntroSeconds = skipIntroSeconds,
    nextEpisodeTitle = queueEpisodes.getOrNull(queueIndex + 1)?.title.orEmpty(),
    nextEpisodeCountdown = nextEpisodeCountdown,
    syncMetrics = syncMetrics,
    partnerName = partnerName,
    partnerStatusPill = partnerStatusPill,
    nudgeBanner = nudgeBanner,
    onDismissNudgeBanner = viewModel::dismissNudgeBanner,
    partnerIsTyping = partnerIsTyping,
    selfSenderId = viewModel.localSenderId,
    onReactToMessage = viewModel::toggleChatReaction,
    onTagScene = viewModel::sendSceneBookmarkMessage,
    onJumpToScene = viewModel::jumpToSceneTimestamp,
    incomingVoiceLabel = incomingVoiceLabel,
    isRecordingVoice = isRecordingVoice,
    recordingElapsedSec = recordingElapsedSec,
    muteVoiceNotes = muteVoiceNotes,
    selfReady = selfReady,
    partnerReady = partnerReady,
    countdownNumber = countdownNumber,
    canControlPlayback = viewModel.canControlPlayback(),
    chatMessages = chatMessages,
    latestToastMessage = latestToast,
    showChatDrawer = dialogs.showChatDrawer,
    unreadChatCount = unreadChatCount,
    reactions = reactions,
    ytPositionMsFlow = viewModel.ytPositionMs,
    ytDurationMs = ytDurMs,
    onBackClick = {
      if (session.isSolo) viewModel.leaveRoom() else viewModel.promptLeaveConfirm()
    },
    onPlayPauseClick = viewModel::togglePlayPause,
    onSeekTo = viewModel::seekTo,
    onSeekDelta = viewModel::seekDelta,
    onSkipIntro = viewModel::skipIntroTogether,
    onPlayNextEpisodeNow = viewModel::playNextEpisodeTogether,
    onCancelNextEpisode = { viewModel.cancelNextEpisodeCountdown(true) },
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
    onOpenSyncRadar = viewModel::openSyncRadar,
    onOpenOffsetSheet = viewModel::openOffsetSheet,
    onOpenAudioSheet = viewModel::openAudioSheet,
    onOpenSubtitleSheet = viewModel::openSubtitleSheet,
    onOpenAudioEnhancerSheet = viewModel::openAudioEnhancerSheet,
    onOpenBookmarksSheet = viewModel::openBookmarksSheet,
    onOpenQueueSheet = viewModel::openQueueSheet,
    onStartVoiceHold = {
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
      ) == PackageManager.PERMISSION_GRANTED
      if (granted) {
        viewModel.startVoiceRecording()
      } else {
        onLaunchMicPermission()
      }
    },
    onStopVoiceSend = viewModel::stopVoiceRecordingAndSend,
    onCancelVoice = viewModel::cancelVoiceRecording,
    onToggleMuteVoiceNotes = { viewModel.setMuteVoiceNotes(!muteVoiceNotes) },
    onToggleChat = viewModel::toggleChatDrawer,
    onSendChat = viewModel::sendChatMessage,
    onSendReaction = viewModel::sendReaction,
    onCreatePoll = viewModel::createPoll,
    onTypingChanged = viewModel::setTypingPresence,
    onYtReady = viewModel::onYouTubeReady,
    onYtStateChanged = viewModel::onYouTubeStateChanged,
    onYtError = viewModel::onYouTubeError,
    ytShowTapToResume = ytShowTapToResume,
    onTapToResumeYouTube = viewModel::onTapToResumeYouTube,
    pointerModeEnabled = pointerModeEnabled,
    pointerRipples = pointerRipples,
    intermissionState = intermissionState,
    activePoll = activePoll,
    partnerPresence = partnerPresence,
    nudgeCooldownSec = nudgeCooldownSec,
    secondarySubCues = secondarySubCues,
    secondarySubEnabled = secondarySubEnabled,
    secondarySubSizeSp = secondarySubSizeSp,
    secondarySubColor = secondarySubColor,
    onTogglePointerMode = viewModel::togglePointerMode,
    onPointerTap = viewModel::sendPointer,
    onOpenIntermissionPicker = viewModel::openIntermissionPicker,
    onMarkIntermissionReady = viewModel::markIntermissionReady,
    onResumeIntermissionNow = viewModel::resumeFromIntermissionNow,
    onVotePoll = viewModel::votePoll,
    onDismissPoll = viewModel::dismissPoll,
    onSendNudge = viewModel::sendNudge,
    onOpenRatingSheet = viewModel::openRatingSheet,
    onOpenInviteQrSheet = viewModel::openInviteQrSheet,
    turboLiteEnabled = turboLiteEnabled,
    portraitTheaterMode = portraitTheaterMode,
    clarityRewindState = clarityRewindState,
    sleepTimerState = sleepTimerState,
    customQuickReplies = customQuickReplies,
    hasAudioPermission = hasAudioPermission,
    onRequestAudioPermission = onLaunchMicPermission,
    onTogglePortraitTheater = viewModel::togglePortraitTheaterMode,
    onTriggerClarityRewind = viewModel::triggerSmartClarityRewind,
    onOpenSleepTimer = viewModel::openSleepTimerSheet,
    onSendSpoilerChat = { text, sp -> viewModel.sendChatMessage(text, isSpoiler = sp) },
    onSendChatReply = { text, sp, replyTo -> viewModel.sendChatReply(text, isSpoiler = sp, replyTo = replyTo) },
    isAppInForeground = isAppInForeground,
    roomPresence = roomPresence,
    relayDiagnostics = relayDiagnostics,
    hostSuggestedMovieTitle = hostSuggestedMovieTitle,
    onChooseLocalMovie = onChooseLocalMovie,
    onOpenMoreTools = viewModel::openMoreToolsSheet,
    showQuickTypeBarRequest = showQuickTypeBarRequest,
    sharedQueue = sharedQueue,
    onPlayDiscoveryVideo = viewModel::playDiscoveryVideo,
    onPlayDiscoveryDirectLink = viewModel::playDiscoveryDirectLink,
    onAddToSharedQueue = viewModel::addToSharedQueue,
    onPlaySharedQueueItem = viewModel::playSharedQueueItem,
    onRemoveFromSharedQueue = viewModel::removeFromSharedQueue,
    onConsumeQuickTypeRequest = viewModel::consumeQuickTypeRequest,
    webrtcHandle = viewModel.webrtcHandle,
    turnConfig = turnConfig,
    activeStreamQuality = activeStreamQuality,
    natBlocked = natBlocked,
    youtubeErrorInfo = youtubeErrorInfo,
    cooperativeHold = cooperativeHold,
    activeCombo = activeCombo,
    highlightSparks = highlightSparks,
    soundboardMuted = soundboardMuted,
    soundboardCooldownSec = soundboardCooldownSec,
    isInSyncPulse = isInSyncPulse,
    showDurationMismatchSlider = showDurationMismatchSlider,
    onWebRtcSignal = viewModel::onWebRtcSignal,
    onWebRtcPlaybackState = viewModel::onWebRtcPlaybackState,
    onWebRtcNetworkStats = viewModel::onWebRtcNetworkStats,
    onWebRtcNatBlocked = viewModel::onWebRtcNatBlocked,
    onDismissNatBlocked = viewModel::dismissNatBlocked,
    onOpenSettings = viewModel::openSettings,
    onOpenChangeVideo = viewModel::openChangeVideoDialog,
    onPlayAnywayFromHold = viewModel::playAnywayFromHold,
    onPlaySoundboard = viewModel::playSoundboardSound,
    onToggleSoundboardMute = viewModel::toggleSoundboardMute,
    onForceResync = viewModel::forceResyncNow,
    onSceneOffsetChange = viewModel::setSceneOffsetMs,
    onSelectStreamQuality = viewModel::setStreamQuality,
    onPlayDiscoveredVideo = { item -> viewModel.switchToDiscoveredVideo(item, fromRemote = false) },
    onQueueDiscoveredVideo = viewModel::addVideoToSharedQueue,
    onRemoveQueuedVideo = viewModel::removeFromSharedQueue,
    onSyncWebPage = viewModel::syncWebPage,
    onPlayDirectStream = viewModel::playDirectStreamUrl,
    onPlayDirectStreamMeta = viewModel::playDirectStreamWithMeta,
    pinnedMessageId = pinnedMessageId,
    myMood = myMood,
    partnerLiveMood = partnerLiveMood,
    cinemaFloatMessage = cinemaFloatMessage,
    syncPulseActive = syncPulseActive,
    myStarRating = myLiveStarRating,
    partnerStarRating = partnerStarRating,
    onPinMessage = viewModel::pinChatMessage,
    onEditMessage = viewModel::editChatMessage,
    onUnsendMessage = viewModel::unsendChatMessage,
    onSendWithEffect = { text, sp, replyTo, effect ->
      viewModel.sendChatReply(text, isSpoiler = sp, replyTo = replyTo, effect = effect)
    },
    onSendDoodle = viewModel::sendDoodleSticker,
    onSelectMood = viewModel::setUserMood,
    onSendSyncPulse = viewModel::sendSyncPulse,
    onSubmitLiveRating = viewModel::submitLiveStarRating,
    onQuickProChipTap = viewModel::handleQuickProChip,
    onGetCurrentPositionMs = viewModel::getCurrentPlaybackPositionMs,
    onDismissCinemaFloat = viewModel::dismissCinemaFloat,
    activeCinemaFx = activeCinemaFx,
    fxCooldownUntilMs = fxCooldownUntilMs,
    onTriggerCinemaFx = viewModel::triggerCinemaFx,
    onClearCinemaFx = viewModel::clearActiveCinemaFx,
    syncStatusBadge = syncStatusBadge,
    onWebPageVideoSyncEvent = viewModel::onWebPageVideoSyncEvent,
    activeYtQualityRaw = activeYtQualityRaw,
    onYtQualityChanged = viewModel::onYouTubeActiveQualityChanged,
    onSelectExoQualityCap = viewModel::applyExoQualityCap,
    onSendTimestamp = viewModel::sendLiveTimestampMessage,
    sessionWebTabUrl = sessionWebTabUrl,
    sessionWebTabState = viewModel.getSessionWebTabState(),
    onUpdateWebTabUrl = viewModel::updateSessionWebTabUrl,
    onSaveWebTabState = viewModel::saveSessionWebTabState,
  )
}

