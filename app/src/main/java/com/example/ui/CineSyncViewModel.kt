package com.example.ui

import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.CineSyncPrefs
import com.example.model.ActiveDialogState
import com.example.model.ChatMessage
import com.example.model.ConnectionState
import com.example.model.ControlPolicy
import com.example.model.ReactionParticle
import com.example.model.RecentRoom
import com.example.model.RoomSession
import com.example.model.SubtitleConfig
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.SyncMetrics
import com.example.model.TrackItem
import com.example.model.TransportMode
import com.example.model.UpdateManifest
import com.example.model.VideoResizeOption
import com.example.model.WatchMode
import com.example.player.CineSyncExoFactory
import com.example.player.YouTubePlayerHandle
import com.example.service.PlaybackSyncService
import com.example.sync.PlaybackSyncController
import com.example.sync.RoomCrypto
import com.example.sync.SyncTransportEngine
import com.example.ui.components.MAX_CONCURRENT_REACTIONS
import com.example.ui.components.UpdaterUiState
import com.example.update.AppUpdater
import com.example.update.UpdateCheckResult
import com.example.update.UpdateDownloadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

class CineSyncViewModel(application: Application) : AndroidViewModel(application) {

  private val prefs = CineSyncPrefs(application)
  private val transport = SyncTransportEngine()
  private val syncController = PlaybackSyncController()
  private val updater = AppUpdater(application)
  private val audioManager = application.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  private var audioFocusRequest: AudioFocusRequest? = null

  private val selfSenderId: String = UUID.randomUUID().toString().take(12)

  val displayName: StateFlow<String> = prefs.displayName
    .stateIn(viewModelScope, SharingStarted.Eagerly, "Cinema Fan")
  val customBrokerUrl: StateFlow<String> = prefs.customBrokerUrl
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val githubRepoOverride: StateFlow<String> = prefs.githubRepoOverride
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val recentRooms: StateFlow<List<RecentRoom>> = prefs.recentRooms
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val connectionState: StateFlow<ConnectionState> = transport.connectionState

  private val _activeSession = MutableStateFlow<RoomSession?>(null)
  val activeSession: StateFlow<RoomSession?> = _activeSession.asStateFlow()

  private val _dialogs = MutableStateFlow(ActiveDialogState())
  val dialogs: StateFlow<ActiveDialogState> = _dialogs.asStateFlow()

  private val _pickedMovieUri = MutableStateFlow("")
  val pickedMovieUri: StateFlow<String> = _pickedMovieUri.asStateFlow()
  private val _pickedMovieTitle = MutableStateFlow("")
  val pickedMovieTitle: StateFlow<String> = _pickedMovieTitle.asStateFlow()

  private val _prefillRoom = MutableStateFlow<RecentRoom?>(null)
  val prefillRoom: StateFlow<RecentRoom?> = _prefillRoom.asStateFlow()

  private val _isPlaying = MutableStateFlow(false)
  val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
  private val _isBuffering = MutableStateFlow(false)
  val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

  private val _ytPositionMs = MutableStateFlow(0L)
  val ytPositionMs: StateFlow<Long> = _ytPositionMs.asStateFlow()
  private val _ytDurationMs = MutableStateFlow(0L)
  val ytDurationMs: StateFlow<Long> = _ytDurationMs.asStateFlow()

  private val _isLocked = MutableStateFlow(false)
  val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()
  private val _cinemaFocusMode = MutableStateFlow(false)
  val cinemaFocusMode: StateFlow<Boolean> = _cinemaFocusMode.asStateFlow()
  private val _isLandscape = MutableStateFlow(false)
  val isLandscape: StateFlow<Boolean> = _isLandscape.asStateFlow()
  private val _resizeOption = MutableStateFlow(VideoResizeOption.FIT)
  val resizeOption: StateFlow<VideoResizeOption> = _resizeOption.asStateFlow()

  private val _subtitleConfig = MutableStateFlow(SubtitleConfig())
  val subtitleConfig: StateFlow<SubtitleConfig> = _subtitleConfig.asStateFlow()
  private val _audioTracks = MutableStateFlow<List<TrackItem>>(emptyList())
  val audioTracks: StateFlow<List<TrackItem>> = _audioTracks.asStateFlow()
  private val _subtitleTracks = MutableStateFlow<List<TrackItem>>(emptyList())
  val subtitleTracks: StateFlow<List<TrackItem>> = _subtitleTracks.asStateFlow()

  private val _syncMetrics = MutableStateFlow(SyncMetrics())
  val syncMetrics: StateFlow<SyncMetrics> = _syncMetrics.asStateFlow()
  private val _durationCheck = MutableStateFlow(syncController.compareDurations(0L, 0L))
  val durationCheck: StateFlow<PlaybackSyncController.DurationCheck> = _durationCheck.asStateFlow()

  private val _partnerName = MutableStateFlow("")
  val partnerName: StateFlow<String> = _partnerName.asStateFlow()
  private val _partnerStatusPill = MutableStateFlow("")
  val partnerStatusPill: StateFlow<String> = _partnerStatusPill.asStateFlow()
  private val _selfReady = MutableStateFlow(false)
  val selfReady: StateFlow<Boolean> = _selfReady.asStateFlow()
  private val _partnerReady = MutableStateFlow(false)
  val partnerReady: StateFlow<Boolean> = _partnerReady.asStateFlow()
  private val _countdownNumber = MutableStateFlow<Int?>(null)
  val countdownNumber: StateFlow<Int?> = _countdownNumber.asStateFlow()

  private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
  val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()
  private val _latestToast = MutableStateFlow<ChatMessage?>(null)
  val latestToast: StateFlow<ChatMessage?> = _latestToast.asStateFlow()

  // Strictly recycled pool of 8 reaction slots
  private val _reactions = MutableStateFlow(List(MAX_CONCURRENT_REACTIONS) { ReactionParticle() })
  val reactions: StateFlow<List<ReactionParticle>> = _reactions.asStateFlow()
  private var reactionCursor = 0
  private var reactionSeq = 1L

  private val _updaterState = MutableStateFlow<UpdaterUiState>(UpdaterUiState.Idle)
  val updaterState: StateFlow<UpdaterUiState> = _updaterState.asStateFlow()

  var exoPlayer: ExoPlayer? = null
    private set
  val ytHandle = YouTubePlayerHandle()

  private var syncLoopJob: Job? = null
  private var countdownJob: Job? = null
  private var toastJob: Job? = null
  private var calibrationJob: Job? = null
  private var suppressLocalBroadcast = false
  private var lastHostPosMs = 0L
  private var lastHostSentAtMs = 0L
  private var lastHostPlaying = false
  private val pingSendTimes = HashMap<Long, Long>()
  private var pingSeq = 0L
  private var lastPartnerAudioPause = false

  private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
    when (focusChange) {
      AudioManager.AUDIOFOCUS_LOSS,
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
      -> {
        if (_isPlaying.value) {
          applyLocalPause(emitToPartner = false)
          emitEvent(
            SyncEventType.AUDIO_FOCUS_LOST,
            positionMs = currentPlaybackPositionMs(),
            isPlaying = false,
            note = "call",
          )
          _partnerStatusPill.value = "Paused for phone call / audio focus"
        }
      }
    }
  }

  init {
    viewModelScope.launch {
      transport.incomingEvents.collect(::handleIncomingEvent)
    }
    viewModelScope.launch {
      transport.connectionState.collect { state ->
        if (state == ConnectionState.CONNECTED && _activeSession.value?.isSolo == false) {
          emitEvent(SyncEventType.JOIN)
          emitMediaMeta()
          runClockCalibrationBurst()
        }
      }
    }
    viewModelScope.launch {
      transport.activeEndpoint.collect { endpoint ->
        _syncMetrics.update { it.copy(activeBroker = endpoint) }
      }
    }
  }

  fun setPickedMovie(uri: String, title: String) {
    _pickedMovieUri.value = uri
    _pickedMovieTitle.value = title
  }

  fun setExternalSubtitle(uri: String, name: String) {
    _subtitleConfig.update { it.copy(externalUri = uri, externalName = name, enabled = true) }
    reloadExoMediaKeepPosition()
  }

  fun openCreateRoom() {
    _prefillRoom.value = null
    _dialogs.update { it.copy(showCreateRoom = true) }
  }

  fun openJoinRoom(prefill: RecentRoom? = null) {
    _prefillRoom.value = prefill
    _dialogs.update { it.copy(showJoinRoom = true) }
  }

  fun openSoloSetup() {
    _dialogs.update { it.copy(showSoloSetup = true) }
  }

  fun openSettings() {
    _dialogs.update { it.copy(showSettings = true) }
  }

  fun openUpdater() {
    _dialogs.update { it.copy(showSettings = false, showUpdater = true) }
    checkForUpdates()
  }

  fun openOffsetSheet() = _dialogs.update { it.copy(showOffsetSheet = true) }
  fun openAudioSheet() = _dialogs.update { it.copy(showAudioSheet = true) }
  fun openSubtitleSheet() = _dialogs.update { it.copy(showSubtitleSheet = true) }
  fun toggleChatDrawer() {
    _dialogs.update { it.copy(showChatDrawer = !it.showChatDrawer) }
    _latestToast.value = null
  }
  fun promptLeaveConfirm() = _dialogs.update { it.copy(showLeaveConfirm = true) }
  fun dismissLeaveConfirm() = _dialogs.update { it.copy(showLeaveConfirm = false) }
  fun closeAllOverlays() {
    _dialogs.value = ActiveDialogState()
  }

  fun saveSettings(name: String, broker: String, repo: String) {
    viewModelScope.launch {
      prefs.saveSettings(name, broker, repo)
    }
  }

  fun removeRecentRoom(code: String) {
    viewModelScope.launch { prefs.removeRecentRoom(code) }
  }

  fun startRoom(
    roomCode: String,
    roomPin: String,
    isHost: Boolean,
    isSolo: Boolean,
    watchMode: WatchMode,
    mediaRef: String,
    mediaTitle: String,
    transportMode: TransportMode,
    lanHostIp: String,
    policy: ControlPolicy,
  ) {
    val session = RoomSession(
      roomCode = if (isSolo) "SOLO" else RoomCrypto.normalizeRoomCode(roomCode),
      roomPin = if (isSolo) "" else RoomCrypto.normalizePin(roomPin),
      isHost = isHost,
      isSolo = isSolo,
      transportMode = transportMode,
      lanHostIp = lanHostIp,
      watchMode = watchMode,
      mediaRef = mediaRef,
      mediaTitle = mediaTitle,
      controlPolicy = policy,
    )

    _dialogs.value = ActiveDialogState()
    _activeSession.value = session
    _chatMessages.value = emptyList()
    _latestToast.value = null
    _partnerName.value = ""
    _partnerStatusPill.value = ""
    _selfReady.value = false
    _partnerReady.value = false
    _countdownNumber.value = null
    _isLocked.value = false
    _cinemaFocusMode.value = false
    _isPlaying.value = false
    _ytPositionMs.value = 0L
    _ytDurationMs.value = 0L
    lastHostPosMs = 0L
    lastHostPlaying = false
    lastHostSentAtMs = 0L
    syncController.resetCalibration()
    syncController.setSceneOffsetMs(0L)
    _syncMetrics.value = SyncMetrics()

    prepareMediaPlayer(session)
    requestAudioFocus()

    if (!isSolo) {
      viewModelScope.launch {
        val key = withContext(Dispatchers.Default) {
          RoomCrypto.deriveKey(session.roomCode, session.roomPin)
        }
        val broker = customBrokerUrl.first()
        transport.start(session, key, selfSenderId, broker)
        PlaybackSyncService.start(getApplication(), session.roomCode)
        prefs.addRecentRoom(
          RecentRoom(
            roomCode = session.roomCode,
            roomPin = session.roomPin,
            title = session.mediaTitle,
            watchMode = session.watchMode,
            isHost = session.isHost,
            transportMode = session.transportMode,
            lanHostIp = session.lanHostIp,
          ),
        )
        addSystemMessage("Room ${session.roomCode} encrypted with AES-256-GCM")
        startSyncHeartbeatLoop()
      }
    }
  }

  fun leaveRoom() {
    val session = _activeSession.value
    if (session != null && !session.isSolo) {
      emitEvent(SyncEventType.LEAVE)
    }
    syncLoopJob?.cancel()
    countdownJob?.cancel()
    calibrationJob?.cancel()
    toastJob?.cancel()
    transport.stop()
    PlaybackSyncService.stop(getApplication())
    releaseExoPlayer()
    abandonAudioFocus()

    _activeSession.value = null
    _dialogs.value = ActiveDialogState()
    _isPlaying.value = false
    _isBuffering.value = false
    _isLandscape.value = false
    _isLocked.value = false
    _cinemaFocusMode.value = false
    _countdownNumber.value = null
    _partnerStatusPill.value = ""
    _chatMessages.value = emptyList()
  }

  fun canControlPlayback(): Boolean {
    val s = _activeSession.value ?: return false
    return s.isSolo || s.isHost || s.controlPolicy == ControlPolicy.EVERYONE
  }

  fun togglePlayPause() {
    val session = _activeSession.value ?: return
    if (!canControlPlayback()) {
      _partnerStatusPill.value = "Host controls playback"
      return
    }
    val pos = currentPlaybackPositionMs()
    if (_isPlaying.value) {
      applyLocalPause(emitToPartner = true, posMs = pos)
    } else {
      applyLocalPlay(emitToPartner = true, posMs = pos)
    }
  }

  fun seekTo(targetMs: Long) {
    if (!canControlPlayback()) return
    val clamped = targetMs.coerceAtLeast(0L)
    applyLocalSeek(clamped, emitToPartner = true)
  }

  fun seekDelta(deltaMs: Long) {
    seekTo(currentPlaybackPositionMs() + deltaMs)
  }

  fun toggleReady() {
    val next = !_selfReady.value
    _selfReady.value = next
    emitEvent(SyncEventType.READY, ready = next, positionMs = currentPlaybackPositionMs())
    if (next && _partnerReady.value) {
      triggerSynchronizedCountdown()
    }
  }

  fun toggleControlPolicy() {
    val s = _activeSession.value ?: return
    if (!s.isHost) return
    val nextPolicy = if (s.controlPolicy == ControlPolicy.EVERYONE) {
      ControlPolicy.HOST_ONLY
    } else {
      ControlPolicy.EVERYONE
    }
    _activeSession.value = s.copy(controlPolicy = nextPolicy)
    emitEvent(SyncEventType.POLICY, controlPolicy = nextPolicy)
    addSystemMessage("Controls set to: ${nextPolicy.label}")
  }

  fun toggleLock() = _isLocked.update { !it }
  fun toggleFocusMode() = _cinemaFocusMode.update { !it }
  fun toggleLandscape() = _isLandscape.update { !it }
  fun cycleResizeMode() {
    val values = VideoResizeOption.entries
    _resizeOption.update { values[(values.indexOf(it) + 1) % values.size] }
  }

  fun setSceneOffsetMs(offsetMs: Long) {
    syncController.setSceneOffsetMs(offsetMs)
    _syncMetrics.update { it.copy(userSceneOffsetMs = syncController.userSceneOffsetMs) }
  }

  fun nudgeSceneOffset(deltaMs: Long) {
    syncController.nudgeSceneOffset(deltaMs)
    _syncMetrics.update { it.copy(userSceneOffsetMs = syncController.userSceneOffsetMs) }
  }

  fun selectAudioTrack(item: TrackItem) {
    val p = exoPlayer ?: return
    CineSyncExoFactory.selectTrack(p, C.TRACK_TYPE_AUDIO, item)
    refreshTrackLists(p.currentTracks)
  }

  fun selectSubtitleTrack(item: TrackItem) {
    val p = exoPlayer ?: return
    _subtitleConfig.update { it.copy(enabled = true) }
    CineSyncExoFactory.selectTrack(p, C.TRACK_TYPE_TEXT, item)
    refreshTrackLists(p.currentTracks)
  }

  fun setSubtitlesEnabled(enabled: Boolean) {
    _subtitleConfig.update { it.copy(enabled = enabled) }
    exoPlayer?.let { CineSyncExoFactory.setSubtitlesEnabled(it, enabled) }
  }

  fun setSubtitleSize(sp: Float) {
    _subtitleConfig.update { it.copy(sizeSp = sp.coerceIn(13f, 28f)) }
  }

  fun setSubtitleDelay(delayMs: Long) {
    _subtitleConfig.update { it.copy(delayMs = delayMs.coerceIn(-15_000L, 15_000L)) }
  }

  fun sendChatMessage(text: String) {
    val trimmed = text.trim().take(280)
    if (trimmed.isEmpty()) return
    val id = UUID.randomUUID().toString().take(8)
    val msg = ChatMessage(
      id = id,
      senderId = selfSenderId,
      senderName = displayName.value,
      text = trimmed,
      timestampMs = System.currentTimeMillis(),
      isMine = true,
    )
    appendChat(msg)
    emitEvent(SyncEventType.CHAT, text = trimmed, messageId = id)
  }

  fun sendReaction(emoji: String) {
    spawnReaction(emoji)
    emitEvent(SyncEventType.REACTION, text = emoji)
  }

  fun runClockCalibrationBurst() {
    val session = _activeSession.value ?: return
    if (session.isSolo) return
    calibrationJob?.cancel()
    calibrationJob = viewModelScope.launch {
      repeat(5) {
        val seq = ++pingSeq
        val t0 = System.currentTimeMillis()
        pingSendTimes[seq] = t0
        emitEvent(SyncEventType.PING, pingSeq = seq, pingOrigMs = t0)
        delay(220L)
      }
    }
  }

  fun onYouTubeReady() {
    ytHandle.requestPoll()
    emitMediaMeta()
  }

  fun onYouTubeStateChanged(playing: Boolean, buffering: Boolean, posMs: Long, durMs: Long) {
    _ytPositionMs.value = posMs
    if (durMs > 0L) {
      _ytDurationMs.value = durMs
      updateLocalDuration(durMs)
    }
    _isBuffering.value = buffering
    if (buffering && _activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.BUFFERING, positionMs = posMs, isPlaying = false)
    }
    if (!suppressLocalBroadcast && playing != _isPlaying.value) {
      _isPlaying.value = playing
    }
  }

  fun onYouTubeError(code: Int) {
    _partnerStatusPill.value = "YouTube embed error ($code)"
  }

  fun buildShareInvite(): String {
    val s = _activeSession.value ?: return ""
    val lanIp = if (s.transportMode == TransportMode.LAN_DIRECT && s.isHost) {
      SyncTransportEngine.findLocalWifiIpv4().orEmpty()
    } else {
      s.lanHostIp
    }
    return RoomCrypto.formatInviteMessage(
      roomCode = s.roomCode,
      pin = s.roomPin,
      title = s.mediaTitle,
      modeLabel = s.watchMode.label,
      lanHostIp = lanIp,
    )
  }

  fun checkForUpdates() {
    viewModelScope.launch {
      _updaterState.value = UpdaterUiState.Checking
      val result = updater.checkForUpdates(githubRepoOverride.value)
      _updaterState.value = when (result) {
        UpdateCheckResult.NoRepoConfigured -> UpdaterUiState.NoRepo
        is UpdateCheckResult.UpToDate -> UpdaterUiState.UpToDate(result.currentVersion)
        is UpdateCheckResult.UpdateAvailable -> UpdaterUiState.Available(result.manifest)
        is UpdateCheckResult.Error -> UpdaterUiState.Error(result.message)
      }
    }
  }

  fun downloadAndInstallUpdate(manifest: UpdateManifest) {
    viewModelScope.launch {
      _updaterState.value = UpdaterUiState.Downloading(0f)
      when (val res = updater.downloadAndVerify(manifest) { p ->
        _updaterState.value = UpdaterUiState.Downloading(p)
      }) {
        is UpdateDownloadResult.ReadyToInstall -> {
          val launched = updater.launchInstaller(res.apkFile)
          _updaterState.value = if (launched) {
            UpdaterUiState.InstallerLaunched
          } else {
            UpdaterUiState.Error("Enable 'Install unknown apps' permission, then tap again.")
          }
        }
        is UpdateDownloadResult.Error -> {
          _updaterState.value = UpdaterUiState.Error(res.message)
        }
      }
    }
  }

  override fun onCleared() {
    leaveRoom()
    super.onCleared()
  }

  private fun prepareMediaPlayer(session: RoomSession) {
    releaseExoPlayer()
    if (session.watchMode == WatchMode.YOUTUBE) return

    val player = CineSyncExoFactory.create(getApplication())
    player.addListener(object : Player.Listener {
      override fun onTracksChanged(tracks: Tracks) {
        refreshTrackLists(tracks)
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val buffering = playbackState == Player.STATE_BUFFERING
        _isBuffering.value = buffering
        if (playbackState == Player.STATE_READY) {
          val dur = player.duration.coerceAtLeast(0L)
          if (dur > 0L) updateLocalDuration(dur)
        }
        if (buffering && !session.isSolo && _isPlaying.value) {
          emitEvent(SyncEventType.BUFFERING, positionMs = player.currentPosition.coerceAtLeast(0L))
        }
      }

      override fun onIsPlayingChanged(playing: Boolean) {
        _isPlaying.value = playing
      }

      override fun onPlayerError(error: PlaybackException) {
        Log.e(TAG, "ExoPlayer error: ${error.message}")
        _partnerStatusPill.value = "Playback error: ${error.errorCodeName}"
      }
    })

    val mediaItem = CineSyncExoFactory.buildMediaItem(session.watchMode, session.mediaRef, _subtitleConfig.value)
    if (mediaItem != null) {
      player.setMediaItem(mediaItem)
      player.prepare()
    }
    exoPlayer = player
  }

  private fun reloadExoMediaKeepPosition() {
    val session = _activeSession.value ?: return
    val player = exoPlayer ?: return
    if (session.watchMode == WatchMode.YOUTUBE) return
    val savedPos = player.currentPosition.coerceAtLeast(0L)
    val wasPlaying = player.isPlaying
    val mediaItem = CineSyncExoFactory.buildMediaItem(session.watchMode, session.mediaRef, _subtitleConfig.value) ?: return
    player.setMediaItem(mediaItem)
    player.prepare()
    player.seekTo(savedPos)
    player.playWhenReady = wasPlaying
  }

  private fun releaseExoPlayer() {
    exoPlayer?.release()
    exoPlayer = null
    _audioTracks.value = emptyList()
    _subtitleTracks.value = emptyList()
  }

  private fun refreshTrackLists(tracks: Tracks) {
    _audioTracks.value = CineSyncExoFactory.extractTracks(tracks, C.TRACK_TYPE_AUDIO)
    _subtitleTracks.value = CineSyncExoFactory.extractTracks(tracks, C.TRACK_TYPE_TEXT)
  }

  private fun updateLocalDuration(durMs: Long) {
    val prev = _syncMetrics.value.localDurationMs
    if (abs(prev - durMs) > 500L) {
      _syncMetrics.update { it.copy(localDurationMs = durMs) }
      _durationCheck.value = syncController.compareDurations(durMs, _syncMetrics.value.partnerDurationMs)
      emitMediaMeta()
    }
  }

  private fun emitMediaMeta() {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    emitEvent(
      SyncEventType.MEDIA_META,
      durationMs = currentDurationMs(),
      watchMode = s.watchMode,
      mediaTitle = s.mediaTitle,
      controlPolicy = s.controlPolicy,
    )
  }

  private fun currentPlaybackPositionMs(): Long {
    val s = _activeSession.value ?: return 0L
    return if (s.watchMode == WatchMode.YOUTUBE) {
      _ytPositionMs.value
    } else {
      exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
    }
  }

  private fun currentDurationMs(): Long {
    val s = _activeSession.value ?: return 0L
    return if (s.watchMode == WatchMode.YOUTUBE) {
      _ytDurationMs.value
    } else {
      exoPlayer?.duration?.coerceAtLeast(0L) ?: 0L
    }
  }

  private fun applyLocalPlay(emitToPartner: Boolean, posMs: Long = currentPlaybackPositionMs()) {
    requestAudioFocus()
    val s = _activeSession.value ?: return
    suppressLocalBroadcast = !emitToPartner
    _partnerStatusPill.value = ""
    if (s.watchMode == WatchMode.YOUTUBE) {
      ytHandle.play()
    } else {
      exoPlayer?.playWhenReady = true
      exoPlayer?.play()
    }
    _isPlaying.value = true
    if (emitToPartner && !s.isSolo) {
      emitEvent(SyncEventType.PLAY, positionMs = posMs, isPlaying = true)
    }
    suppressLocalBroadcast = false
  }

  private fun applyLocalPause(emitToPartner: Boolean, posMs: Long = currentPlaybackPositionMs()) {
    val s = _activeSession.value ?: return
    suppressLocalBroadcast = !emitToPartner
    if (s.watchMode == WatchMode.YOUTUBE) {
      ytHandle.pause()
    } else {
      exoPlayer?.pause()
    }
    _isPlaying.value = false
    if (emitToPartner && !s.isSolo) {
      emitEvent(SyncEventType.PAUSE, positionMs = posMs, isPlaying = false)
    }
    suppressLocalBroadcast = false
  }

  private fun applyLocalSeek(targetMs: Long, emitToPartner: Boolean) {
    val s = _activeSession.value ?: return
    val safeTarget = targetMs.coerceAtLeast(0L)
    suppressLocalBroadcast = !emitToPartner
    if (s.watchMode == WatchMode.YOUTUBE) {
      ytHandle.seekTo(safeTarget)
      _ytPositionMs.value = safeTarget
    } else {
      exoPlayer?.seekTo(safeTarget)
    }
    if (emitToPartner && !s.isSolo) {
      emitEvent(SyncEventType.SEEK, positionMs = safeTarget, isPlaying = _isPlaying.value)
    }
    suppressLocalBroadcast = false
  }

  private fun applyPlaybackSpeed(speed: Float) {
    val s = _activeSession.value ?: return
    if (s.watchMode == WatchMode.YOUTUBE) {
      ytHandle.setPlaybackRate(speed)
    } else {
      exoPlayer?.playbackParameters = PlaybackParameters(speed)
    }
    _syncMetrics.update { it.copy(appliedSpeed = speed) }
  }

  private fun startSyncHeartbeatLoop() {
    syncLoopJob?.cancel()
    syncLoopJob = viewModelScope.launch {
      while (isActive) {
        delay(2000L)
        val s = _activeSession.value ?: break
        if (s.isSolo) break
        if (s.watchMode == WatchMode.YOUTUBE) {
          ytHandle.requestPoll()
        }
        if (s.isHost) {
          emitEvent(
            SyncEventType.HEARTBEAT,
            positionMs = currentPlaybackPositionMs(),
            durationMs = currentDurationMs(),
            isPlaying = _isPlaying.value,
          )
        } else if (lastHostSentAtMs > 0L && _isPlaying.value && lastHostPlaying) {
          val expected = syncController.expectedLocalPosition(
            hostPosMs = lastHostPosMs,
            hostSentAtMs = lastHostSentAtMs,
            hostIsPlaying = true,
            localNowMs = System.currentTimeMillis(),
          )
          val local = currentPlaybackPositionMs()
          val decision = syncController.evaluateDrift(expected, local)
          when (decision) {
            PlaybackSyncController.DriftDecision.Hold -> {
              _syncMetrics.update { it.copy(lastDriftMs = expected - local) }
            }
            is PlaybackSyncController.DriftDecision.SpeedAdjust -> {
              applyPlaybackSpeed(decision.speed)
              _syncMetrics.update { it.copy(lastDriftMs = decision.driftMs) }
            }
            is PlaybackSyncController.DriftDecision.HardSeek -> {
              applyLocalSeek(decision.targetPosMs, emitToPartner = false)
              applyPlaybackSpeed(PlaybackSyncController.NORMAL_SPEED)
              _syncMetrics.update { it.copy(lastDriftMs = decision.driftMs) }
            }
          }
        }
      }
    }
  }

  private fun triggerSynchronizedCountdown() {
    val startAt = syncController.syncedNow(System.currentTimeMillis()) + 3200L
    emitEvent(
      SyncEventType.COUNTDOWN,
      positionMs = currentPlaybackPositionMs(),
      countdownStartAtMs = startAt,
    )
    runCountdownLocally(startAt)
  }

  private fun runCountdownLocally(targetRemoteStartAtMs: Long) {
    countdownJob?.cancel()
    countdownJob = viewModelScope.launch {
      for (n in 3 downTo 1) {
        _countdownNumber.value = n
        delay(950L)
      }
      _countdownNumber.value = null
      _selfReady.value = false
      _partnerReady.value = false
      applyLocalPlay(emitToPartner = false)
      val wait = (targetRemoteStartAtMs - syncController.syncedNow(System.currentTimeMillis()))
      if (wait in 1..400) delay(wait)
    }
  }

  private fun handleIncomingEvent(event: SyncEvent) {
    val session = _activeSession.value ?: return
    if (event.senderName.isNotBlank()) _partnerName.value = event.senderName

    when (event.type) {
      SyncEventType.JOIN -> {
        addSystemMessage("${event.senderName} joined the room")
        emitMediaMeta()
        runClockCalibrationBurst()
      }
      SyncEventType.LEAVE -> {
        _partnerReady.value = false
        _partnerStatusPill.value = "${event.senderName} left the room"
        addSystemMessage("${event.senderName} disconnected")
      }
      SyncEventType.PING -> {
        emitEvent(
          SyncEventType.PONG,
          pingSeq = event.pingSeq,
          pingOrigMs = event.pingOrigMs,
          sentAtMs = System.currentTimeMillis(),
        )
      }
      SyncEventType.PONG -> {
        val t0 = pingSendTimes.remove(event.pingSeq) ?: event.pingOrigMs
        if (t0 > 0L) {
          syncController.recordPong(t0 = t0, tRemote = event.sentAtMs, t1 = System.currentTimeMillis())
          _syncMetrics.update {
            it.copy(
              rttMs = syncController.medianRttMs,
              clockOffsetMs = syncController.clockOffsetMs,
              calibrationSamples = syncController.sampleCount,
            )
          }
        }
      }
      SyncEventType.MEDIA_META -> {
        if (event.durationMs > 0L) {
          _syncMetrics.update { it.copy(partnerDurationMs = event.durationMs) }
          _durationCheck.value = syncController.compareDurations(
            _syncMetrics.value.localDurationMs,
            event.durationMs,
          )
        }
        if (!session.isHost) {
          _activeSession.value = session.copy(controlPolicy = event.controlPolicy)
        }
      }
      SyncEventType.READY -> {
        _partnerReady.value = event.ready
        if (event.ready && _selfReady.value && session.isHost) {
          triggerSynchronizedCountdown()
        }
      }
      SyncEventType.COUNTDOWN -> {
        runCountdownLocally(event.countdownStartAtMs)
      }
      SyncEventType.PLAY -> {
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = event.sentAtMs
        lastHostPlaying = true
        lastPartnerAudioPause = false
        val expected = syncController.expectedLocalPosition(
          event.positionMs,
          event.sentAtMs,
          true,
          System.currentTimeMillis(),
        )
        val drift = abs(expected - currentPlaybackPositionMs())
        if (drift > PlaybackSyncController.HARD_SEEK_THRESHOLD_MS) {
          applyLocalSeek(expected, emitToPartner = false)
        }
        applyLocalPlay(emitToPartner = false)
      }
      SyncEventType.PAUSE -> {
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = event.sentAtMs
        lastHostPlaying = false
        _partnerStatusPill.value = "${event.senderName} paused"
        applyLocalPause(emitToPartner = false)
      }
      SyncEventType.SEEK -> {
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = event.sentAtMs
        val target = (event.positionMs + syncController.userSceneOffsetMs).coerceAtLeast(0L)
        applyLocalSeek(target, emitToPartner = false)
        _partnerStatusPill.value = "${event.senderName} jumped to scene"
      }
      SyncEventType.BUFFERING -> {
        if (_isPlaying.value) {
          applyLocalPause(emitToPartner = false)
          _partnerStatusPill.value = "Waiting for partner…"
        }
      }
      SyncEventType.AUDIO_FOCUS_LOST -> {
        lastPartnerAudioPause = true
        applyLocalPause(emitToPartner = false)
        _partnerStatusPill.value = "Partner paused (call / audio)"
      }
      SyncEventType.POLICY -> {
        if (!session.isHost) {
          _activeSession.value = session.copy(controlPolicy = event.controlPolicy)
          addSystemMessage("Host set controls to: ${event.controlPolicy.label}")
        }
      }
      SyncEventType.CHAT -> {
        val msg = ChatMessage(
          id = event.messageId.ifBlank { UUID.randomUUID().toString().take(8) },
          senderId = event.senderId,
          senderName = event.senderName,
          text = event.text,
          timestampMs = event.sentAtMs,
          isMine = false,
        )
        appendChat(msg)
        if (!_dialogs.value.showChatDrawer && !_cinemaFocusMode.value) {
          showCornerToast(msg)
        }
      }
      SyncEventType.REACTION -> {
        if (event.text.isNotBlank()) spawnReaction(event.text)
      }
      SyncEventType.HEARTBEAT -> {
        if (!session.isHost) {
          lastHostPosMs = event.positionMs
          lastHostSentAtMs = event.sentAtMs
          lastHostPlaying = event.isPlaying
          if (event.durationMs > 0L && _syncMetrics.value.partnerDurationMs != event.durationMs) {
            _syncMetrics.update { it.copy(partnerDurationMs = event.durationMs) }
            _durationCheck.value = syncController.compareDurations(
              _syncMetrics.value.localDurationMs,
              event.durationMs,
            )
          }
          if (!event.isPlaying && _isPlaying.value && !lastPartnerAudioPause) {
            applyLocalPause(emitToPartner = false)
            _partnerStatusPill.value = "Partner paused"
          }
        }
      }
    }
  }

  private fun appendChat(msg: ChatMessage) {
    _chatMessages.update { list ->
      val updated = list + msg
      if (updated.size > MAX_CHAT_HISTORY) updated.takeLast(MAX_CHAT_HISTORY) else updated
    }
  }

  private fun addSystemMessage(text: String) {
    appendChat(
      ChatMessage(
        id = "sys_${System.nanoTime()}",
        senderId = "sys",
        senderName = "CineSync",
        text = text,
        timestampMs = System.currentTimeMillis(),
        isMine = false,
        isSystem = true,
      ),
    )
  }

  private fun showCornerToast(msg: ChatMessage) {
    toastJob?.cancel()
    _latestToast.value = msg
    toastJob = viewModelScope.launch {
      delay(3600L)
      _latestToast.value = null
    }
  }

  private fun spawnReaction(emoji: String) {
    val slot = reactionCursor % MAX_CONCURRENT_REACTIONS
    reactionCursor++
    val lane = ((slot * 0.14f) + 0.08f).coerceIn(0.05f, 0.92f)
    val particle = ReactionParticle(
      id = reactionSeq++,
      emoji = emoji,
      laneFraction = lane,
      spawnedAtMs = System.currentTimeMillis(),
      active = true,
    )
    _reactions.update { current ->
      current.toMutableList().also { it[slot] = particle }
    }
  }

  private fun emitEvent(
    type: SyncEventType,
    sentAtMs: Long = System.currentTimeMillis(),
    positionMs: Long = 0L,
    durationMs: Long = 0L,
    isPlaying: Boolean = _isPlaying.value,
    ready: Boolean = false,
    controlPolicy: ControlPolicy = _activeSession.value?.controlPolicy ?: ControlPolicy.EVERYONE,
    watchMode: WatchMode = _activeSession.value?.watchMode ?: WatchMode.LOCAL,
    mediaTitle: String = "",
    text: String = "",
    messageId: String = "",
    pingSeq: Long = 0L,
    pingOrigMs: Long = 0L,
    countdownStartAtMs: Long = 0L,
    note: String = "",
  ) {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    transport.sendEvent(
      SyncEvent(
        type = type,
        senderId = selfSenderId,
        senderName = displayName.value,
        isHost = s.isHost,
        sentAtMs = sentAtMs,
        positionMs = positionMs,
        durationMs = durationMs,
        isPlaying = isPlaying,
        ready = ready,
        controlPolicy = controlPolicy,
        watchMode = watchMode,
        mediaTitle = mediaTitle,
        text = text,
        messageId = messageId,
        pingSeq = pingSeq,
        pingOrigMs = pingOrigMs,
        countdownStartAtMs = countdownStartAtMs,
        note = note,
      ),
    )
  }

  private fun requestAudioFocus() {
    val am = audioManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
              .build(),
          )
          .setOnAudioFocusChangeListener(audioFocusListener)
          .build()
          .also { audioFocusRequest = it }
        am.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        am.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
      }
    } catch (_: Throwable) {
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(audioFocusListener)
      }
    } catch (_: Throwable) {
    }
  }

  companion object {
    private const val TAG = "CineSyncViewModel"
    private const val MAX_CHAT_HISTORY = 150
  }
}
