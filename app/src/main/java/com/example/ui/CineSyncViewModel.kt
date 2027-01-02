package com.example.ui

import android.app.Application
import android.util.Log
import java.util.concurrent.atomic.AtomicLong
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import com.example.flagship.DetectedStream
import com.example.flagship.PlaybackSourceRouter
import com.example.sync.WebSyncGuard
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import android.net.Uri
import android.widget.Toast
import com.example.audio.CinemaAudioFxController
import com.example.audio.CinemaAudioPreset
import com.example.audio.CinemaSubtitleStyle
import com.example.audio.SubtitleColorChoice
import com.example.CineSyncApplication
import com.example.cinema.CinemaHaptics
import com.example.cinema.CinemaSleepTimer
import com.example.cinema.ClarityRewindState
import com.example.cinema.IntermissionState
import com.example.cinema.LivePoll
import com.example.cinema.MemoryCardRenderer
import com.example.cinema.MovieNightFunEngine
import com.example.cinema.PartnerPresence
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SleepTimerMode
import com.example.cinema.SleepTimerState
import com.example.cinema.SmartClarityRewind
import com.example.cinema.SpoilerChatCodec
import com.example.perf.LowRamPerformanceGuard
import com.example.perf.TurboLiteMode
import com.example.data.CineSyncPrefs
import com.example.data.MovieMemory
import com.example.data.MovieMood
import com.example.data.SceneBookmark
import com.example.data.ScrapbookStats
import com.example.data.WatchHistoryCodec
import com.example.data.WatchHistoryEntry
import com.example.data.WatchMemoryScrapbook
import com.example.model.ActiveCinemaFx
import com.example.model.ActiveDialogState
import com.example.model.ChatMessage
import com.example.model.ChatReactionReducer
import com.example.model.ChatStateTracker
import com.example.model.ChatTypingThrottler
import com.example.model.CinemaFxCooldownGuard
import com.example.model.CinemaFxProtocol
import com.example.model.CinemaFxType
import com.example.model.ConnectionState
import com.example.model.ControlPolicy
import com.example.model.LiveMood
import com.example.model.MessageEffect
import com.example.model.ProChatReducer
import com.example.model.ProChatWireCodec
import com.example.model.ProQuickChip
import com.example.model.ReactionParticle
import com.example.model.RecentRoom
import com.example.model.RelayDiagnostics
import com.example.model.RoomSession
import com.example.model.SharedQueueItem
import com.example.model.SharedRoomQueueReducer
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
import com.example.player.DualSubtitleEngine
import com.example.player.EpisodeItem
import com.example.player.SeriesQueueEngine
import com.example.player.SubtitleCue
import com.example.player.YouTubePlayerHandle
import com.example.service.PlaybackSyncService
import com.example.sync.PartnerPresenceSnapshot
import com.example.sync.PartnerPresenceTracker
import com.example.sync.PlaybackSyncController
import com.example.sync.PureBase64
import com.example.sync.RoomCrypto
import com.example.sync.RoomPresenceStatus
import com.example.sync.SyncTransportEngine
import com.example.ui.components.MAX_CONCURRENT_REACTIONS
import com.example.ui.components.PointerRipple
import com.example.ui.components.ScreenPointerMath
import com.example.ui.components.UpdaterUiState
import com.example.cinema.CanvasBubble
import com.example.cinema.CanvasStamp
import com.example.cinema.CanvasStroke
import com.example.cinema.CanvasWireCodec
import com.example.cinema.HighlightSpark
import com.example.cinema.HighlightSparksTracker
import com.example.cinema.LiveCanvasRules
import com.example.cinema.LiveCanvasState
import com.example.cinema.NormalizedPoint
import com.example.cinema.PlayBubbleCaption
import com.example.cinema.PlayStampType
import com.example.cinema.ReactionComboTracker
import com.example.cinema.SceneNudgeGuard
import com.example.cinema.SmartMediaBrain
import com.example.cinema.SyncComboDetector
import com.example.model.HostStreamMode
import com.example.model.StreamQualityPreset
import com.example.stream.HttpLocalMovieServer
import com.example.stream.LocalStreamDescriptor
import com.example.stream.StreamBitrateController
import com.example.stream.TurnServerConfig
import com.example.stream.WebRtcP2pHandle
import com.example.player.WebPageHandle
import com.example.sync.CooperativeHoldState
import com.example.sync.FlagshipSyncEngine
import com.example.sync.NetworkSwitchMonitor
import com.example.sync.SameSceneSyncEngine
import com.example.sync.SmartSyncBrain
import com.example.ui.theme.CinemaMoodTheme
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

data class NudgeBanner(
  val text: String,
  val eventId: Long,
)

class CineSyncViewModel(application: Application) : AndroidViewModel(application) {

  private val prefs = CineSyncPrefs(application)
  private val transport = SyncTransportEngine()
  private val syncController = PlaybackSyncController()
  private val updater = AppUpdater(application)
  private val audioFx = CinemaAudioFxController()
  val queueEngine = SeriesQueueEngine()

  private val selfSenderId: String = UUID.randomUUID().toString().take(12)
  val localSenderId: String get() = selfSenderId
  private val presenceTracker = PartnerPresenceTracker(selfSenderId)

  val displayName: StateFlow<String> = prefs.displayName
    .stateIn(viewModelScope, SharingStarted.Eagerly, "Cinema Fan")
  val customBrokerUrl: StateFlow<String> = prefs.customBrokerUrl
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val githubRepoOverride: StateFlow<String> = prefs.githubRepoOverride
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val autoPipEnabled: StateFlow<Boolean> = prefs.autoPipEnabled
    .stateIn(viewModelScope, SharingStarted.Eagerly, true)
  val skipIntroSeconds: StateFlow<Int> = prefs.skipIntroSeconds
    .stateIn(viewModelScope, SharingStarted.Eagerly, SeriesQueueEngine.DEFAULT_SKIP_INTRO_SECONDS)
  val eyeCareDimFraction: StateFlow<Float> = prefs.eyeCareDimFraction
    .stateIn(viewModelScope, SharingStarted.Eagerly, 0f)
  val audioPreset: StateFlow<CinemaAudioPreset> = prefs.audioPreset
    .stateIn(viewModelScope, SharingStarted.Eagerly, CinemaAudioPreset.ORIGINAL)
  val recentRooms: StateFlow<List<RecentRoom>> = prefs.recentRooms
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val watchHistory: StateFlow<List<WatchHistoryEntry>> = prefs.watchHistory
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val moodTheme: StateFlow<CinemaMoodTheme> = prefs.moodTheme
    .stateIn(viewModelScope, SharingStarted.Eagerly, CinemaMoodTheme.OBSIDIAN_GOLD)
  val hapticsEnabled: StateFlow<Boolean> = prefs.hapticsEnabled
    .stateIn(viewModelScope, SharingStarted.Eagerly, true)
  val memories: StateFlow<List<MovieMemory>> = prefs.memories
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val turboLiteMode: StateFlow<TurboLiteMode> = prefs.turboLiteMode
    .stateIn(viewModelScope, SharingStarted.Eagerly, TurboLiteMode.AUTO)
  val customQuickReplies: StateFlow<List<String>> = prefs.customQuickReplies
    .stateIn(viewModelScope, SharingStarted.Eagerly, QuickRepliesCodec.DEFAULTS)
  val slowNetAntiBuffer: StateFlow<Boolean> = prefs.slowNetAntiBuffer
    .stateIn(viewModelScope, SharingStarted.Eagerly, false)
  val turnServerUrl: StateFlow<String> = prefs.turnServerUrl
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val turnUsername: StateFlow<String> = prefs.turnUsername
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val turnCredential: StateFlow<String> = prefs.turnCredential
    .stateIn(viewModelScope, SharingStarted.Eagerly, "")
  val streamQualityPreset: StateFlow<StreamQualityPreset> = prefs.streamQualityPreset
    .stateIn(viewModelScope, SharingStarted.Eagerly, StreamQualityPreset.SMOOTH_480P)

  // V5 Engines
  private val httpMovieServer = HttpLocalMovieServer(application)
  val webrtcHandle = WebRtcP2pHandle()
  private val smartSyncBrain = SmartSyncBrain()
  private val comboDetector = SyncComboDetector()
  private val sparksTracker = HighlightSparksTracker()
  private val reactionComboTracker = ReactionComboTracker()
  private val sceneNudgeGuard = SceneNudgeGuard()
  private var networkSwitchMonitor: NetworkSwitchMonitor? = null

  private val _activeComboEvent = MutableStateFlow<SyncComboDetector.ComboEvent?>(null)
  val activeComboEvent: StateFlow<SyncComboDetector.ComboEvent?> = _activeComboEvent.asStateFlow()
  private val _highlightSparks = MutableStateFlow<List<HighlightSpark>>(emptyList())
  val highlightSparks: StateFlow<List<HighlightSpark>> = _highlightSparks.asStateFlow()
  private val _sceneNudgePulseActive = MutableStateFlow(false)
  val sceneNudgePulseActive: StateFlow<Boolean> = _sceneNudgePulseActive.asStateFlow()
  private val _sceneNudgeCooldownSec = MutableStateFlow(0)
  val sceneNudgeCooldownSec: StateFlow<Int> = _sceneNudgeCooldownSec.asStateFlow()
  private val _sceneNudgeToast = MutableStateFlow<String?>(null)
  val sceneNudgeToast: StateFlow<String?> = _sceneNudgeToast.asStateFlow()
  private val _playModeEnabled = MutableStateFlow(false)
  val playModeEnabled: StateFlow<Boolean> = _playModeEnabled.asStateFlow()
  private val _liveCanvasState = MutableStateFlow(LiveCanvasState())
  val liveCanvasState: StateFlow<LiveCanvasState> = _liveCanvasState.asStateFlow()
  private val _cooperativeHold = MutableStateFlow(CooperativeHoldState())
  val cooperativeHold: StateFlow<CooperativeHoldState> = _cooperativeHold.asStateFlow()
  private val _natBlocked = MutableStateFlow(false)
  val natBlocked: StateFlow<Boolean> = _natBlocked.asStateFlow()
  private val _youtubeErrorInfo = MutableStateFlow<SmartMediaBrain.YouTubeErrorInfo?>(null)
  val youtubeErrorInfo: StateFlow<SmartMediaBrain.YouTubeErrorInfo?> = _youtubeErrorInfo.asStateFlow()
  private val _showChangeVideoDialog = MutableStateFlow(false)
  val showChangeVideoDialog: StateFlow<Boolean> = _showChangeVideoDialog.asStateFlow()
  private val _activeStreamQuality = MutableStateFlow(StreamQualityPreset.SMOOTH_480P)
  val activeStreamQuality: StateFlow<StreamQualityPreset> = _activeStreamQuality.asStateFlow()
  private val _showDurationMismatchSlider = MutableStateFlow(false)
  val showDurationMismatchSlider: StateFlow<Boolean> = _showDurationMismatchSlider.asStateFlow()
  private val _isInSyncPulse = MutableStateFlow(true)
  val isInSyncPulse: StateFlow<Boolean> = _isInSyncPulse.asStateFlow()
  private val _hostStreamDescriptor = MutableStateFlow<LocalStreamDescriptor?>(null)
  private var syncPingJob: Job? = null
  private var comboClearJob: Job? = null
  private var sceneNudgePulseJob: Job? = null
  private var sceneNudgeToastJob: Job? = null
  private var sceneNudgeCooldownJob: Job? = null
  private var networkReconnectJob: Job? = null
  private var statusPillAutoClearJob: Job? = null
  private var ytStuckRecoverJob: Job? = null
  private var ytStuckNudgedForCurrentStall = false
  private val _ytShowTapToResume = MutableStateFlow(false)
  val ytShowTapToResume: StateFlow<Boolean> = _ytShowTapToResume.asStateFlow()
  private var syncPingSeq = 0L
  private val syncPingSentTimes = LinkedHashMap<Long, Long>()
  private var networkRetryAttempt = 0
  private var hasSentWebRtcOfferForCurrentPeer = false
  private var lastTransportState: ConnectionState = ConnectionState.DISCONNECTED

  private val deviceRamPair: Pair<Boolean, Long> = LowRamPerformanceGuard.detectDeviceRam(application)
  val deviceRamLabel: String = LowRamPerformanceGuard.formatRamGb(deviceRamPair.second)

  private val _turboLiteEnabled = MutableStateFlow(
    LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.AUTO, deviceRamPair.first, deviceRamPair.second),
  )
  val turboLiteEnabled: StateFlow<Boolean> = _turboLiteEnabled.asStateFlow()

  private val _cacheSizeLabel = MutableStateFlow("0.0 MB")
  val cacheSizeLabel: StateFlow<String> = _cacheSizeLabel.asStateFlow()

  private val _portraitTheaterMode = MutableStateFlow(false)
  val portraitTheaterMode: StateFlow<Boolean> = _portraitTheaterMode.asStateFlow()

  private val _clarityRewindState = MutableStateFlow(ClarityRewindState())
  val clarityRewindState: StateFlow<ClarityRewindState> = _clarityRewindState.asStateFlow()
  private var clarityRewindJob: Job? = null

  private val _sleepTimerState = MutableStateFlow(SleepTimerState())
  val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()
  private var sleepTimerJob: Job? = null

  val connectionState: StateFlow<ConnectionState> = transport.connectionState
  val relayDiagnostics: StateFlow<RelayDiagnostics> = transport.relayDiagnostics

  private val _activeSession = MutableStateFlow<RoomSession?>(null)
  val activeSession: StateFlow<RoomSession?> = _activeSession.asStateFlow()

  private val _dialogs = MutableStateFlow(ActiveDialogState())
  val dialogs: StateFlow<ActiveDialogState> = _dialogs.asStateFlow()

  private val _pickedMovieUri = MutableStateFlow("")
  val pickedMovieUri: StateFlow<String> = _pickedMovieUri.asStateFlow()
  private val _pickedMovieTitle = MutableStateFlow("")
  val pickedMovieTitle: StateFlow<String> = _pickedMovieTitle.asStateFlow()

  private val _queueEpisodes = MutableStateFlow<List<EpisodeItem>>(emptyList())
  val queueEpisodes: StateFlow<List<EpisodeItem>> = _queueEpisodes.asStateFlow()
  private val _queueIndex = MutableStateFlow(0)
  val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()
  private val _nextEpisodeCountdown = MutableStateFlow<Int?>(null)
  val nextEpisodeCountdown: StateFlow<Int?> = _nextEpisodeCountdown.asStateFlow()
  private var autoNextDismissedForIndex = -1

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
  private val _inPipMode = MutableStateFlow(false)
  val inPipMode: StateFlow<Boolean> = _inPipMode.asStateFlow()
  private val _resizeOption = MutableStateFlow(VideoResizeOption.FIT)
  val resizeOption: StateFlow<VideoResizeOption> = _resizeOption.asStateFlow()

  private val _subtitleStyle = MutableStateFlow(CinemaSubtitleStyle())
  val subtitleStyle: StateFlow<CinemaSubtitleStyle> = _subtitleStyle.asStateFlow()
  private val _audioTracks = MutableStateFlow<List<TrackItem>>(emptyList())
  val audioTracks: StateFlow<List<TrackItem>> = _audioTracks.asStateFlow()
  private val _subtitleTracks = MutableStateFlow<List<TrackItem>>(emptyList())
  val subtitleTracks: StateFlow<List<TrackItem>> = _subtitleTracks.asStateFlow()

  private val _bookmarks = MutableStateFlow<List<SceneBookmark>>(emptyList())
  val bookmarks: StateFlow<List<SceneBookmark>> = _bookmarks.asStateFlow()

  private val _syncMetrics = MutableStateFlow(SyncMetrics())
  val syncMetrics: StateFlow<SyncMetrics> = _syncMetrics.asStateFlow()
  private val _durationCheck = MutableStateFlow(syncController.compareDurations(0L, 0L))
  val durationCheck: StateFlow<PlaybackSyncController.DurationCheck> = _durationCheck.asStateFlow()

  private val _partnerName = MutableStateFlow("")
  val partnerName: StateFlow<String> = _partnerName.asStateFlow()
  private val _partnerStatusPill = MutableStateFlow("")
  val partnerStatusPill: StateFlow<String> = _partnerStatusPill.asStateFlow()
  private val lastBannerEventId = AtomicLong(0L)
  private val _nudgeBanner = MutableStateFlow<NudgeBanner?>(null)
  val nudgeBanner: StateFlow<NudgeBanner?> = _nudgeBanner.asStateFlow()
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
  private val _unreadChatCount = MutableStateFlow(0)
  val unreadChatCount: StateFlow<Int> = _unreadChatCount.asStateFlow()
  private val chatStateTracker = ChatStateTracker()
  private val chatTypingThrottler = ChatTypingThrottler()
  private var typingPauseStopJob: Job? = null
  private var partnerTypingExpiryJob: Job? = null
  private val _partnerIsTyping = MutableStateFlow(false)
  val partnerIsTyping: StateFlow<Boolean> = _partnerIsTyping.asStateFlow()
  private val playbackPacketGuard = com.example.sync.PlaybackPacketGuard(
    maxIds = 100,
    maxStaleMs = SmartSyncBrain.MAX_STALE_PLAYBACK_PACKET_MS,
  )
  private val changeVideoGuard = com.example.sync.PlaybackPacketGuard(
    maxIds = 100,
    maxStaleMs = 60_000L,
  )
  private val _sharedQueue = MutableStateFlow<List<SharedQueueItem>>(emptyList())
  val sharedQueue: StateFlow<List<SharedQueueItem>> = _sharedQueue.asStateFlow()
  private var isAppInForeground = true
  private val _isAppInForegroundFlow = MutableStateFlow(true)
  val isAppInForegroundFlow: StateFlow<Boolean> = _isAppInForegroundFlow.asStateFlow()

  // Strictly recycled pool of 18 reaction slots
  private val _reactions = MutableStateFlow(List(MAX_CONCURRENT_REACTIONS) { ReactionParticle() })
  val reactions: StateFlow<List<ReactionParticle>> = _reactions.asStateFlow()
  private var reactionCursor = 0
  private var reactionSeq = 1L

  private val _updaterState = MutableStateFlow<UpdaterUiState>(UpdaterUiState.Idle)
  val updaterState: StateFlow<UpdaterUiState> = _updaterState.asStateFlow()

  // V3 Cinema Soul State
  private val _pointerModeEnabled = MutableStateFlow(false)
  val pointerModeEnabled: StateFlow<Boolean> = _pointerModeEnabled.asStateFlow()
  private val _pointerRipples = MutableStateFlow<List<PointerRipple>>(emptyList())
  val pointerRipples: StateFlow<List<PointerRipple>> = _pointerRipples.asStateFlow()
  private var pointerSeq = 1L

  private val _intermissionState = MutableStateFlow(IntermissionState())
  val intermissionState: StateFlow<IntermissionState> = _intermissionState.asStateFlow()
  private var intermissionJob: Job? = null

  private val _activePoll = MutableStateFlow<LivePoll?>(null)
  val activePoll: StateFlow<LivePoll?> = _activePoll.asStateFlow()
  private var pollExpiryJob: Job? = null

  private val _partnerPresence = MutableStateFlow(PartnerPresence.WATCHING)
  val partnerPresence: StateFlow<PartnerPresence> = _partnerPresence.asStateFlow()
  private val _roomPresence = MutableStateFlow(PartnerPresenceSnapshot())
  val roomPresence: StateFlow<PartnerPresenceSnapshot> = _roomPresence.asStateFlow()
  private val _hostSuggestedMovieTitle = MutableStateFlow("")
  val hostSuggestedMovieTitle: StateFlow<String> = _hostSuggestedMovieTitle.asStateFlow()
  private val _showQuickTypeBarRequest = MutableStateFlow(false)
  val showQuickTypeBarRequest: StateFlow<Boolean> = _showQuickTypeBarRequest.asStateFlow()
  private var lastNudgeSentMs = 0L
  private val _nudgeCooldownSec = MutableStateFlow(0)
  val nudgeCooldownSec: StateFlow<Int> = _nudgeCooldownSec.asStateFlow()
  private var nudgeCooldownJob: Job? = null

  private val _secondarySubCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
  val secondarySubCues: StateFlow<List<SubtitleCue>> = _secondarySubCues.asStateFlow()
  private val _secondarySubName = MutableStateFlow("")
  val secondarySubName: StateFlow<String> = _secondarySubName.asStateFlow()
  private val _secondarySubEnabled = MutableStateFlow(false)
  val secondarySubEnabled: StateFlow<Boolean> = _secondarySubEnabled.asStateFlow()
  private val _secondarySubSizeSp = MutableStateFlow(15f)
  val secondarySubSizeSp: StateFlow<Float> = _secondarySubSizeSp.asStateFlow()
  private val _secondarySubColor = MutableStateFlow(SubtitleColorChoice.WARM_YELLOW)
  val secondarySubColor: StateFlow<SubtitleColorChoice> = _secondarySubColor.asStateFlow()

  private val _sessionReactionsCount = MutableStateFlow(0)
  val sessionReactionsCount: StateFlow<Int> = _sessionReactionsCount.asStateFlow()
  private val _partnerRating = MutableStateFlow(0)
  val partnerRating: StateFlow<Int> = _partnerRating.asStateFlow()
  private val _partnerMood = MutableStateFlow<MovieMood?>(null)
  val partnerMood: StateFlow<MovieMood?> = _partnerMood.asStateFlow()
  private val _partnerRatingNote = MutableStateFlow("")
  val partnerRatingNote: StateFlow<String> = _partnerRatingNote.asStateFlow()

  private val _pinnedMessageId = MutableStateFlow<String?>(null)
  val pinnedMessageId: StateFlow<String?> = _pinnedMessageId.asStateFlow()
  private val _myMood = MutableStateFlow<LiveMood?>(null)
  val myMood: StateFlow<LiveMood?> = _myMood.asStateFlow()
  private val _partnerLiveMood = MutableStateFlow<LiveMood?>(null)
  val partnerLiveMood: StateFlow<LiveMood?> = _partnerLiveMood.asStateFlow()
  private val _cinemaFloatMessage = MutableStateFlow<ChatMessage?>(null)
  val cinemaFloatMessage: StateFlow<ChatMessage?> = _cinemaFloatMessage.asStateFlow()
  private var cinemaFloatJob: Job? = null
  private val _syncPulseActive = MutableStateFlow(false)
  val syncPulseActive: StateFlow<Boolean> = _syncPulseActive.asStateFlow()
  private var syncPulseJob: Job? = null

  private val _activeCinemaFx = MutableStateFlow<ActiveCinemaFx?>(null)
  val activeCinemaFx: StateFlow<ActiveCinemaFx?> = _activeCinemaFx.asStateFlow()
  private val _fxCooldownUntilMs = MutableStateFlow(0L)
  val fxCooldownUntilMs: StateFlow<Long> = _fxCooldownUntilMs.asStateFlow()
  private val cinemaFxCooldownGuard = CinemaFxCooldownGuard()
  private var cinemaFxExpiryJob: Job? = null

  var exoPlayer: ExoPlayer? = null
    private set
  val ytHandle = YouTubePlayerHandle()
  val webPageHandle = WebPageHandle()
  private val sameSceneSync = SameSceneSyncEngine()
  private val flagshipSync = FlagshipSyncEngine()
  private val _syncStatusBadge = MutableStateFlow("")
  val syncStatusBadge: StateFlow<String> = _syncStatusBadge.asStateFlow()
  private val activePeerIds = LinkedHashSet<String>()
  @Volatile private var declaredHostId: String? = null
  @Volatile private var lastSyncHeartbeatSentAtMs: Long = 0L
  @Volatile private var webPagePositionMs: Long = 0L
  @Volatile private var lastLocalBufferingBroadcast: Boolean = false
  @Volatile private var pausedForPartnerBuffer: Boolean = false
  @Volatile private var localBufferHoldActive: Boolean = false
  @Volatile private var localBufferHoldPosMs: Long = 0L
  @Volatile private var partnerBufferHoldActive: Boolean = false
  @Volatile private var lastWebPageVideoBuffering: Boolean = false
  private var bufferBarrierTimeoutJob: Job? = null
  private var prepareFailsafeJob: Job? = null
  private var bufferHoldFailsafeJob: Job? = null
  private var localBufferDebounceJob: Job? = null
  private var goPlayJob: Job? = null
  private var postGoVerifyJob: Job? = null
  private var exoBufferFallbackJob: Job? = null
  private var lastTimestampMsgAtMs: Long = 0L
  private val webSyncGuard = WebSyncGuard()
  @Volatile private var activeStreamHeaders: Map<String, String> = emptyMap()
  @Volatile private var activeStreamUserAgent: String = ""

  // Live active YouTube quality reported back by IFrame API (local per-device only)
  private val _activeYtQualityRaw = MutableStateFlow("")
  val activeYtQualityRaw: StateFlow<String> = _activeYtQualityRaw.asStateFlow()

  // Strictly RAM-only in-session Web tab memory (NEVER written to disk; wiped on room exit / onCleared)
  private val _sessionWebTabUrl = MutableStateFlow("https://www.google.com")
  val sessionWebTabUrl: StateFlow<String> = _sessionWebTabUrl.asStateFlow()
  @Volatile private var sessionWebTabState: android.os.Bundle? = null

  fun updateSessionWebTabUrl(url: String) {
    val clean = url.trim()
    if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
      _sessionWebTabUrl.value = clean
    }
  }

  fun getSessionWebTabState(): android.os.Bundle? = sessionWebTabState

  fun saveSessionWebTabState(bundle: android.os.Bundle) {
    sessionWebTabState = bundle
  }

  private fun clearSessionWebTab() {
    _sessionWebTabUrl.value = "https://www.google.com"
    sessionWebTabState = null
  }

  fun onYouTubeActiveQualityChanged(rawQuality: String) {
    _activeYtQualityRaw.value = rawQuality.trim().lowercase()
  }

  fun applyExoQualityCap(quality: com.example.player.YouTubePlaybackQuality) {
    val player = exoPlayer ?: return
    val cap = com.example.player.YouTubePlaybackQuality.exoMaxVideoSize(quality)
    runCatching {
      val builder = player.trackSelectionParameters.buildUpon()
      if (cap == null) {
        builder.clearVideoSizeConstraints()
      } else {
        builder.setMaxVideoSize(cap.first, cap.second)
      }
      player.trackSelectionParameters = builder.build()
    }
  }

  fun sendLiveTimestampMessage() {
    val now = System.currentTimeMillis()
    if (now - lastTimestampMsgAtMs < 2_000L) return
    lastTimestampMsgAtMs = now
    val posMs = currentPlaybackPositionMs()
    val stamp = FlagshipSyncEngine.formatMovieTimestamp(posMs)
    sendChatMessage("⏱️ Movie Time: $stamp", isSpoiler = false)
  }

  private var syncLoopJob: Job? = null
  private var presenceBeatJob: Job? = null
  private var bufferingHintJob: Job? = null
  private var countdownJob: Job? = null
  private var nextEpJob: Job? = null
  private var toastJob: Job? = null
  private var calibrationJob: Job? = null
  private var scheduledPlayJob: Job? = null
  private var suppressLocalBroadcast = false
  private var lastHostPosMs = 0L
  private var lastHostSentAtMs = 0L
  private var lastHostPlaying = false
  private val pingSendTimes = LinkedHashMap<Long, Long>()
  private var pingSeq = 0L
  private var historyTickCounter = 0
  private var pendingSeekOnReadyMs = 0L
  private var pendingPlayOnReady = false

  init {
    viewModelScope.launch {
      prefs.purgeLegacyHistory()
    }
    viewModelScope.launch {
      _subtitleStyle.value = prefs.subtitleStyle.first()
    }
    viewModelScope.launch {
      transport.incomingEvents.collect(::handleIncomingEvent)
    }
    viewModelScope.launch {
      transport.connectionState.collect { state ->
        val prev = lastTransportState
        lastTransportState = state
        val s = _activeSession.value
        if (state == ConnectionState.CONNECTED && prev != ConnectionState.CONNECTED && s != null && !s.isSolo) {
          val needState = if (!s.isHost && s.mediaRef.isBlank()) "need_state" else ""
          emitEvent(SyncEventType.JOIN_HELLO, note = needState)
          if (s.isHost && prev == ConnectionState.CONNECTING) {
            emitRoomSyncState()
          } else if (!s.isHost) {
            // Instant catch-up on reconnect via QoS 1 SYNC_STATE_REQUEST
            emitEvent(
              type = SyncEventType.SYNC_STATE_REQUEST,
              sentAtMs = flagshipSync.syncedNowMs(System.currentTimeMillis()),
              messageId = newEventId(),
              seq = presenceTracker.nextSeq(),
              syncEpoch = flagshipSync.lastAppliedEpoch,
            )
          }
          emitMediaMeta()
          runClockCalibrationBurst()
        }
      }
    }
    viewModelScope.launch {
      transport.relayDiagnostics.collect { diag ->
        _syncMetrics.update {
          it.copy(
            activeBroker = diag.statusLabel,
            relayDetail = diag.perRelaySummary.ifBlank { diag.lastError },
            relayLastEvent = diag.lastEvent,
          )
        }
      }
    }
    viewModelScope.launch {
      prefs.turboLiteMode.collect { mode ->
        _turboLiteEnabled.value = LowRamPerformanceGuard.shouldEnableTurboLite(
          mode = mode,
          isLowRamDevice = deviceRamPair.first,
          totalRamBytes = deviceRamPair.second,
        )
      }
    }
    (getApplication<Application>() as? CineSyncApplication)?.onMemoryTrimListener = {
      handleMemoryTrim()
    }
    refreshCacheSize()
  }

  private fun handleMemoryTrim() {
    _chatMessages.update { list ->
      if (list.size > LowRamPerformanceGuard.TURBO_CHAT_TRIM_LIMIT) {
        list.takeLast(LowRamPerformanceGuard.TURBO_CHAT_TRIM_LIMIT)
      } else {
        list
      }
    }
    _pointerRipples.value = emptyList()
    _latestToast.value = null
    refreshCacheSize()
  }

  // ---- Deep Link & PiP ----

  fun handleDeepLinkUri(uriString: String) {
    val parsed = RoomCrypto.parseDeepLink(uriString) ?: return
    val current = _activeSession.value
    if (current != null && !current.isSolo && current.roomCode == parsed.roomCode) {
      return
    }
    if (current != null) {
      leaveRoom()
    }
    val transportMode = if (parsed.lanHostIp.isNotBlank()) {
      TransportMode.LAN_DIRECT
    } else {
      TransportMode.CLOUD_WSS
    }
    // Auto-join immediately with zero manual typing!
    // Host responds to JOIN_HELLO with ROOM_SYNC_STATE to auto-load YouTube/Link or prompt Local movie.
    startRoom(
      roomCode = parsed.roomCode,
      isHost = false,
      isSolo = false,
      watchMode = WatchMode.YOUTUBE,
      mediaRef = "",
      mediaTitle = "Room ${parsed.roomCode}",
      transportMode = transportMode,
      lanHostIp = parsed.lanHostIp,
      policy = ControlPolicy.EVERYONE,
    )
  }

  fun setGuestLocalMovie(uri: String, title: String) {
    setPickedMovie(uri, title)
    val s = _activeSession.value ?: return
    val updated = s.copy(
      watchMode = WatchMode.LOCAL,
      mediaRef = uri,
      mediaTitle = title,
    )
    _activeSession.value = updated
    pendingSeekOnReadyMs = lastHostPosMs.coerceAtLeast(0L)
    prepareMediaPlayer(updated)
    if (!s.isSolo) {
      emitMediaMeta()
      emitEvent(SyncEventType.JOIN_HELLO)
      if (lastHostPlaying) {
        presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.EXO_SUPPRESS_MS, System.currentTimeMillis())
        applyLocalPlay(emitToPartner = false, posMs = pendingSeekOnReadyMs)
      }
    }
    showTransientStatusPill("Loaded: $title")
  }

  fun sendLeaveByeOnDestroy() {
    val session = _activeSession.value
    if (session != null && !session.isSolo) {
      emitEvent(SyncEventType.LEAVE_BYE)
      emitEvent(SyncEventType.LEAVE)
    }
  }

  fun shouldEnterPipOnLeave(): Boolean =
    autoPipEnabled.value && _activeSession.value != null && _isPlaying.value

  fun setInPipMode(inPip: Boolean) {
    _inPipMode.value = inPip
    if (inPip) {
      _dialogs.update { it.copy(showChatDrawer = false) }
    }
    if (_activeSession.value?.isSolo == false) {
      emitEvent(
        SyncEventType.PRESENCE,
        text = if (inPip) PartnerPresence.IN_PIP.name else PartnerPresence.WATCHING.name,
      )
    }
  }

  // ---- Media / Queue Selection ----

  fun setPickedMovie(uri: String, title: String) {
    _pickedMovieUri.value = uri
    _pickedMovieTitle.value = title
    queueEngine.setQueue(listOf(EpisodeItem(uri, title)), startAtIndex = 0)
    syncQueueState()
  }

  fun setPickedQueue(items: List<EpisodeItem>, startPlayingIfActive: Boolean = false) {
    if (items.isEmpty()) return
    queueEngine.setQueue(items, startAtIndex = 0)
    syncQueueState()
    val first = queueEngine.currentEpisode ?: return
    _pickedMovieUri.value = first.uri
    _pickedMovieTitle.value = first.title
    autoNextDismissedForIndex = -1
    if (startPlayingIfActive && _activeSession.value != null) {
      loadQueueEpisode(0, emitToPartner = true)
    }
  }

  fun loadQueueEpisode(index: Int, emitToPartner: Boolean = true) {
    val ep = queueEngine.jumpToIndex(index) ?: return
    syncQueueState()
    cancelNextEpisodeCountdown(emitToPartner = false)
    autoNextDismissedForIndex = -1
    val s = _activeSession.value ?: return
    val updated = s.copy(mediaRef = ep.uri, mediaTitle = ep.title, watchMode = WatchMode.LOCAL)
    _activeSession.value = updated
    pendingSeekOnReadyMs = 0L
    prepareMediaPlayer(updated)
    applyLocalPlay(emitToPartner = false, posMs = 0L)
    if (emitToPartner && !s.isSolo) {
      emitEvent(SyncEventType.QUEUE_NEXT, positionMs = index.toLong(), mediaTitle = ep.title)
    }
  }

  fun playNextEpisodeTogether() {
    if (!queueEngine.hasNext) return
    val nextIdx = queueEngine.currentIndex + 1
    loadQueueEpisode(nextIdx, emitToPartner = true)
  }

  fun cancelNextEpisodeCountdown(emitToPartner: Boolean = true) {
    nextEpJob?.cancel()
    nextEpJob = null
    _nextEpisodeCountdown.value = null
    autoNextDismissedForIndex = queueEngine.currentIndex
    if (emitToPartner) {
      emitEvent(SyncEventType.QUEUE_CANCEL)
    }
  }

  private fun startNextEpisodeCountdown() {
    if (nextEpJob != null || !queueEngine.hasNext) return
    if (autoNextDismissedForIndex == queueEngine.currentIndex) return
    nextEpJob = viewModelScope.launch {
      for (sec in SeriesQueueEngine.AUTO_NEXT_COUNTDOWN_SEC downTo 1) {
        _nextEpisodeCountdown.value = sec
        delay(1000L)
      }
      _nextEpisodeCountdown.value = null
      nextEpJob = null
      playNextEpisodeTogether()
    }
  }

  private fun syncQueueState() {
    _queueEpisodes.value = queueEngine.episodes
    _queueIndex.value = queueEngine.currentIndex
  }

  fun setExternalSubtitle(uri: String, name: String) {
    _subtitleStyle.update { it.copy(externalUri = uri, externalName = name, enabled = true) }
    reloadExoMediaKeepPosition()
  }

  fun updateSubtitleStyle(style: CinemaSubtitleStyle) {
    _subtitleStyle.value = style
    exoPlayer?.let { CineSyncExoFactory.setSubtitlesEnabled(it, style.enabled) }
    viewModelScope.launch { prefs.saveSubtitleStyle(style) }
  }

  // ---- Audio Enhancer / Eye-Care / Skip Intro ----

  fun selectAudioPreset(preset: CinemaAudioPreset) {
    viewModelScope.launch { prefs.setAudioPreset(preset) }
    val sessionId = exoPlayer?.audioSessionId ?: 0
    val applied = audioFx.applyPreset(sessionId, preset)
    if (!applied && preset != CinemaAudioPreset.ORIGINAL) {
      showTransientStatusPill("Audio preset limited on this device")
    }
  }

  fun setEyeCareDim(fraction: Float) {
    viewModelScope.launch { prefs.setEyeCareDim(fraction.coerceIn(0f, 0.40f)) }
  }

  fun setSkipIntroPreset(seconds: Int) {
    queueEngine.setSkipIntroPreset(seconds)
    viewModelScope.launch { prefs.setSkipIntroSeconds(seconds) }
  }

  fun skipIntroTogether() {
    if (!canControlPlayback()) return
    val jumpMs = skipIntroSeconds.value * 1000L
    val target = (currentPlaybackPositionMs() + jumpMs).coerceAtLeast(0L)
    applyLocalSeek(target, emitToPartner = true)
    emitEvent(SyncEventType.SKIP_INTRO, positionMs = target, note = "${skipIntroSeconds.value}s")
    showTransientStatusPill("Skipped intro (+${skipIntroSeconds.value}s)")
  }

  // ---- Shared Scene Bookmarks ----

  fun addBookmarkAtCurrentScene(label: String) {
    val s = _activeSession.value ?: return
    val ts = currentPlaybackPositionMs()
    val bm = SceneBookmark(
      id = UUID.randomUUID().toString().take(8),
      timestampMs = ts,
      label = label.trim().take(40).ifBlank { "Favorite scene 🔥" },
      createdBy = displayName.value,
      createdAtMs = System.currentTimeMillis(),
    )
    val updated = WatchHistoryCodec.upsertBookmark(_bookmarks.value, bm)
    _bookmarks.value = updated
    persistBookmarks(s, updated)
    if (!s.isSolo) {
      emitEvent(
        SyncEventType.BOOKMARK_ADD,
        positionMs = ts,
        text = bm.label,
        messageId = bm.id,
      )
    }
    addSystemMessage("Bookmarked: ${bm.label}")
  }

  fun deleteBookmark(id: String) {
    val s = _activeSession.value ?: return
    val updated = WatchHistoryCodec.removeBookmark(_bookmarks.value, id)
    _bookmarks.value = updated
    persistBookmarks(s, updated)
    if (!s.isSolo) {
      emitEvent(SyncEventType.BOOKMARK_REMOVE, messageId = id)
    }
  }

  fun jumpToBookmark(bm: SceneBookmark) {
    if (!canControlPlayback()) return
    applyLocalSeek(bm.timestampMs, emitToPartner = true)
    showTransientStatusPill("Jumped to: ${bm.label}")
  }

  private fun persistBookmarks(session: RoomSession, list: List<SceneBookmark>) {
    val key = bookmarkKeyFor(session)
    viewModelScope.launch { prefs.saveBookmarksForRoom(key, list) }
  }

  private fun bookmarkKeyFor(session: RoomSession): String =
    if (session.isSolo) "solo_${session.mediaTitle.hashCode()}" else session.roomCode

  // ---- Dialog controls ----

  fun openCreateRoom() {
    _prefillRoom.value = null
    _dialogs.update { it.copy(showCreateRoom = true) }
  }

  fun openJoinRoom(prefill: RecentRoom? = null) {
    _prefillRoom.value = prefill
    _dialogs.update { it.copy(showJoinRoom = true) }
  }

  fun openSoloSetup() = _dialogs.update { it.copy(showSoloSetup = true) }
  fun openSettings() = _dialogs.update { it.copy(showSettings = true) }
  fun openUpdater() {
    _dialogs.update { it.copy(showSettings = false, showUpdater = true) }
    checkForUpdates()
  }
  fun openOffsetSheet() = _dialogs.update { it.copy(showOffsetSheet = true) }
  fun openAudioSheet() = _dialogs.update { it.copy(showAudioSheet = true) }
  fun openSubtitleSheet() = _dialogs.update { it.copy(showSubtitleSheet = true) }
  fun openAudioEnhancerSheet() = _dialogs.update { it.copy(showAudioEnhancerSheet = true) }
  fun openBookmarksSheet() = _dialogs.update { it.copy(showBookmarksSheet = true) }
  fun openQueueSheet() = _dialogs.update { it.copy(showQueueSheet = true) }
  fun openSyncRadar() = _dialogs.update { it.copy(showSyncRadar = true) }
  fun openIntermissionPicker() = _dialogs.update { it.copy(showIntermissionPicker = true) }
  fun openRatingSheet() = _dialogs.update { it.copy(showRatingSheet = true) }
  fun openInviteQrSheet() = _dialogs.update { it.copy(showInviteQrSheet = true) }
  fun openScrapbookSheet() = _dialogs.update { it.copy(showScrapbookSheet = true) }
  fun openSleepTimerSheet() = _dialogs.update { it.copy(showSleepTimerSheet = true) }
  fun openMoreToolsSheet() {
    dismissNudgeBanner()
    _dialogs.update { it.copy(showMoreToolsSheet = true) }
  }
  fun requestQuickTypeBar() {
    _dialogs.update { it.copy(showMoreToolsSheet = false) }
    _showQuickTypeBarRequest.value = true
  }
  fun consumeQuickTypeRequest() {
    _showQuickTypeBarRequest.value = false
  }
  fun onChatForegroundChanged(inForeground: Boolean) {
    isAppInForeground = inForeground
    _isAppInForegroundFlow.value = inForeground
    if (!inForeground) {
      clearActiveCinemaFx()
      clearLiveCanvas()
      cancelBackgroundSyncLoops()
    } else {
      val s = _activeSession.value
      if (s != null) {
        if (syncLoopJob?.isActive != true) {
          startSyncHeartbeatLoop()
        }
        if (!s.isSolo && syncPingJob?.isActive != true) {
          startSyncPingLoop()
        }
      }
      if (isActivelyViewingChat()) {
        _unreadChatCount.value = chatStateTracker.resetUnread()
        maybeSendChatSeenForLatestPartner()
      }
    }
  }

  private fun cancelBackgroundSyncLoops() {
    syncLoopJob?.cancel()
    syncLoopJob = null
    syncPingJob?.cancel()
    syncPingJob = null
    calibrationJob?.cancel()
    calibrationJob = null
    prepareFailsafeJob?.cancel()
    prepareFailsafeJob = null
    bufferHoldFailsafeJob?.cancel()
    bufferHoldFailsafeJob = null
    localBufferDebounceJob?.cancel()
    localBufferDebounceJob = null
    goPlayJob?.cancel()
    goPlayJob = null
  }

  private fun isActivelyViewingChat(): Boolean {
    val session = _activeSession.value ?: return false
    if (session.isSolo) return false
    val isPortraitViewing = !_isLandscape.value
    val isFullscreenViewing = _isLandscape.value && _dialogs.value.showChatDrawer
    return isAppInForeground && (isPortraitViewing || isFullscreenViewing)
  }

  private fun maybeSendChatSeenForLatestPartner() {
    if (!isActivelyViewingChat()) return
    val latestPartnerMsg = _chatMessages.value.lastOrNull { !it.isMine && !it.isSystem } ?: return
    if (chatStateTracker.shouldSendSeen(latestPartnerMsg.id, isActivelyViewingChat = true)) {
      chatStateTracker.markAckSent(latestPartnerMsg.id)
      val seenAt = maxOf(System.currentTimeMillis(), latestPartnerMsg.timestampMs)
      emitEvent(
        SyncEventType.CHAT_SEEN,
        sentAtMs = seenAt,
        messageId = latestPartnerMsg.id,
      )
    }
  }

  fun toggleChatDrawer() {
    val opening = !_dialogs.value.showChatDrawer
    _dialogs.update { it.copy(showChatDrawer = opening) }
    _latestToast.value = null
    if (opening) {
      _unreadChatCount.value = chatStateTracker.resetUnread()
      maybeSendChatSeenForLatestPartner()
    }
  }
  fun promptLeaveConfirm() = _dialogs.update { it.copy(showLeaveConfirm = true) }
  fun dismissLeaveConfirm() = _dialogs.update { it.copy(showLeaveConfirm = false) }
  fun closeAllOverlays() {
    _dialogs.value = ActiveDialogState()
  }

  fun saveSettings(name: String, broker: String, repo: String, autoPip: Boolean) {
    viewModelScope.launch {
      prefs.saveSettings(name, broker, repo, autoPip)
    }
  }

  fun saveTurnConfig(url: String, username: String, credential: String) {
    viewModelScope.launch {
      prefs.saveTurnConfig(url, username, credential)
    }
  }

  fun currentTurnConfig(): TurnServerConfig = TurnServerConfig(
    url = turnServerUrl.value,
    username = turnUsername.value,
    credential = turnCredential.value,
  )

  fun toggleSlowNetAntiBuffer() {
    val next = !slowNetAntiBuffer.value
    viewModelScope.launch { prefs.setSlowNetAntiBuffer(next) }
    val s = _activeSession.value
    if (s != null && s.watchMode != WatchMode.YOUTUBE && s.mediaRef.isNotBlank()) {
      val savedPos = currentPlaybackPositionMs()
      val wasPlaying = _isPlaying.value
      pendingSeekOnReadyMs = savedPos
      prepareMediaPlayer(s, forceSlowNet = next)
      if (wasPlaying) applyLocalPlay(emitToPartner = false, posMs = savedPos)
    }
    showTransientStatusPill(if (next) "Slow Internet Mode ON (Anti-Buffer)" else "Standard buffer mode")
  }

  fun setSlowNetAntiBuffer(enabled: Boolean) {
    if (slowNetAntiBuffer.value != enabled) toggleSlowNetAntiBuffer()
  }

  fun setStreamQuality(preset: StreamQualityPreset) {
    _activeStreamQuality.value = preset
    viewModelScope.launch { prefs.setStreamQualityPreset(preset) }
    webrtcHandle.setQuality(preset)
    showTransientStatusPill("Stream quality: ${preset.label}")
  }

  fun dismissNatBlocked() { _natBlocked.value = false }
  fun openChangeVideoDialog() { _showChangeVideoDialog.value = true }
  fun dismissChangeVideoDialog() { _showChangeVideoDialog.value = false }

  fun switchRoomVideo(isYouTube: Boolean, mediaRef: String, title: String) {
    val s = _activeSession.value ?: return
    _youtubeErrorInfo.value = null
    _natBlocked.value = false
    httpMovieServer.stop()
    webrtcHandle.release()
    val updated = s.copy(
      watchMode = if (isYouTube) WatchMode.YOUTUBE else WatchMode.DIRECT_URL,
      hostStreamMode = HostStreamMode.SYNC_ONLY,
      mediaRef = mediaRef,
      mediaTitle = title,
    )
    _activeSession.value = updated
    pendingSeekOnReadyMs = 0L
    if (isYouTube) {
      releaseExoPlayer()
      _ytPositionMs.value = 0L
      _ytShowTapToResume.value = false
      pendingPlayOnReady = false
      ytHandle.resetLoadedState()
      ytHandle.loadVideo(mediaRef, 0.0, shouldPlay = false)
    } else {
      prepareMediaPlayer(updated)
    }
    if (!s.isSolo) emitRoomSyncState()
    showTransientStatusPill("Loaded: $title")
  }

  fun switchToDiscoveredVideo(item: SharedQueueItem, fromRemote: Boolean = false, senderLabel: String = "") {
    val s = _activeSession.value ?: return
    if (!fromRemote && !s.isHost && s.controlPolicy == ControlPolicy.HOST_ONLY) {
      addVideoToSharedQueue(item)
      showTransientStatusPill("Host only — added to Up Next")
      return
    }
    _youtubeErrorInfo.value = null
    _natBlocked.value = false
    httpMovieServer.stop()
    webrtcHandle.release()

    val cleanTitle = item.title.ifBlank { "Video" }
    val cleanRef = item.id.ifBlank { item.sourceUrl }
    val updated = s.copy(
      watchMode = item.watchMode,
      hostStreamMode = HostStreamMode.SYNC_ONLY,
      mediaRef = cleanRef,
      mediaTitle = cleanTitle,
    )
    _activeSession.value = updated
    smartSyncBrain.reset()
    pendingSeekOnReadyMs = 0L
    lastHostPosMs = 0L
    lastHostSentAtMs = System.currentTimeMillis()
    lastHostPlaying = item.watchMode != WatchMode.WEB_PAGE

    when (item.watchMode) {
      WatchMode.YOUTUBE -> {
        releaseExoPlayer()
        _ytPositionMs.value = 0L
        _ytDurationMs.value = 0L
        _ytShowTapToResume.value = false
        pendingPlayOnReady = true
        ytHandle.loadVideo(cleanRef, 0.0, shouldPlay = true)
        _isPlaying.value = true
      }
      WatchMode.DIRECT_URL -> {
        _ytPositionMs.value = 0L
        prepareMediaPlayer(updated)
        applyLocalPlay(emitToPartner = false, posMs = 0L)
      }
      WatchMode.WEB_PAGE -> {
        releaseExoPlayer()
        _ytPositionMs.value = 0L
        _ytShowTapToResume.value = false
        _isPlaying.value = false
      }
      WatchMode.LOCAL -> Unit
    }

    val actor = if (fromRemote) senderLabel.ifBlank { "Partner" } else displayName.value
    addSystemMessage("🎬 $actor played \"$cleanTitle\"")

    if (!fromRemote && !s.isSolo) {
      val now = System.currentTimeMillis()
      val msgId = newEventId()
      changeVideoGuard.shouldAccept(msgId, now, now, syncController.clockOffsetMs)
      emitEvent(
        SyncEventType.CHANGE_VIDEO,
        sentAtMs = now,
        positionMs = 0L,
        isPlaying = item.watchMode != WatchMode.WEB_PAGE,
        watchMode = item.watchMode,
        mediaRef = cleanRef,
        mediaTitle = cleanTitle,
        messageId = msgId,
        seq = presenceTracker.nextSeq(),
        sourcePageUrl = updated.fallbackSourcePageUrl,
      )
    }
    showTransientStatusPill("Now playing: $cleanTitle")
  }

  fun addVideoToSharedQueue(item: SharedQueueItem) {
    val updated = SharedRoomQueueReducer.addItem(_sharedQueue.value, item)
    _sharedQueue.value = updated
    emitQueueSync()
    showTransientStatusPill("Queued: ${item.title}")
  }

  fun removeFromSharedQueue(itemId: String) {
    val updated = SharedRoomQueueReducer.removeItem(_sharedQueue.value, itemId)
    _sharedQueue.value = updated
    emitQueueSync()
  }

  fun playDiscoveryVideo(item: com.example.discovery.YouTubeVideoItem) {
    val mode = if (item.isDirectUrl) WatchMode.DIRECT_URL else WatchMode.YOUTUBE
    val ref = if (item.isDirectUrl) item.sourceUrl else item.videoId
    switchToDiscoveredVideo(
      SharedQueueItem(
        id = ref,
        title = item.title,
        channel = item.channel,
        durationText = item.durationText,
        watchMode = mode,
        sourceUrl = item.sourceUrl,
      ),
      fromRemote = false,
    )
  }

  fun playDiscoveryDirectLink(url: String, title: String) {
    val cleanUrl = url.trim()
    if (cleanUrl.isEmpty()) return
    val detected = com.example.discovery.DiscoverySmartLink.detect(cleanUrl)
    if (detected is com.example.discovery.DetectedSmartLink.DirectMediaLink) {
      playDirectStreamUrl(cleanUrl, title.ifBlank { detected.label })
    } else {
      syncWebPage(cleanUrl, title.ifBlank { "Web Video" })
    }
  }

  fun addToSharedQueue(item: com.example.discovery.YouTubeVideoItem) {
    val mode = if (item.isDirectUrl) WatchMode.DIRECT_URL else WatchMode.YOUTUBE
    val ref = if (item.isDirectUrl) item.sourceUrl else item.videoId
    addVideoToSharedQueue(
      SharedQueueItem(
        id = ref,
        title = item.title,
        channel = item.channel,
        durationText = item.durationText,
        watchMode = mode,
        sourceUrl = item.sourceUrl,
      ),
    )
  }

  fun playSharedQueueItem(item: com.example.discovery.SharedQueueItem) {
    val mode = if (item.isDirectUrl) WatchMode.DIRECT_URL else WatchMode.YOUTUBE
    val ref = if (item.isDirectUrl) item.resolvedSourceUrl else item.videoId.ifBlank { item.id }
    switchToDiscoveredVideo(
      SharedQueueItem(
        id = ref,
        title = item.title,
        channel = item.channel,
        durationText = item.duration,
        watchMode = mode,
        sourceUrl = item.resolvedSourceUrl,
      ),
      fromRemote = false,
    )
  }

  fun playNextFromSharedQueue() {
    val (next, remaining) = SharedRoomQueueReducer.popNext(_sharedQueue.value)
    if (next == null) return
    _sharedQueue.value = remaining
    emitQueueSync()
    switchToDiscoveredVideo(next, fromRemote = false)
  }

  private fun emitQueueSync() {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    emitEvent(
      SyncEventType.QUEUE_SYNC,
      text = SharedRoomQueueReducer.encodeWire(_sharedQueue.value),
      messageId = newEventId(),
      seq = presenceTracker.nextSeq(),
    )
  }

  fun syncWebPage(url: String, title: String) {
    val cleanUrl = url.trim()
    if (cleanUrl.isBlank()) return
    switchToDiscoveredVideo(
      SharedQueueItem(
        id = cleanUrl,
        title = title.ifBlank { "Shared Web Page" },
        channel = "Web",
        sourceUrl = cleanUrl,
        watchMode = WatchMode.WEB_PAGE,
      ),
      fromRemote = false,
    )
  }

  fun playDirectStreamUrl(url: String, title: String) {
    val cleanUrl = url.trim()
    if (cleanUrl.isBlank()) return
    activeStreamHeaders = emptyMap()
    activeStreamUserAgent = ""
    switchToDiscoveredVideo(
      SharedQueueItem(
        id = cleanUrl,
        title = title.ifBlank { "Web Stream" },
        channel = "Stream",
        sourceUrl = cleanUrl,
        watchMode = WatchMode.DIRECT_URL,
      ),
      fromRemote = false,
    )
  }

  /** Plays a sniffed direct stream with captured Referer/Origin/User-Agent/Cookie headers & sourcePageUrl fallback. */
  fun playDirectStreamWithMeta(stream: DetectedStream) {
    val cleanUrl = stream.url.trim()
    if (cleanUrl.isBlank()) return
    val s = _activeSession.value ?: return
    val fallbackPage = stream.sourcePageUrl.ifBlank { stream.referer }.trim()
    activeStreamHeaders = stream.toHttpHeadersMap()
    activeStreamUserAgent = stream.userAgent.trim()
    _youtubeErrorInfo.value = null
    _natBlocked.value = false
    httpMovieServer.stop()
    webrtcHandle.release()

    val cleanTitle = stream.title.ifBlank { "Web Stream" }
    val updated = s.copy(
      watchMode = WatchMode.DIRECT_URL,
      hostStreamMode = HostStreamMode.SYNC_ONLY,
      mediaRef = cleanUrl,
      mediaTitle = cleanTitle,
      fallbackSourcePageUrl = fallbackPage,
    )
    _activeSession.value = updated
    smartSyncBrain.reset()
    pendingSeekOnReadyMs = 0L
    lastHostPosMs = 0L
    lastHostSentAtMs = System.currentTimeMillis()
    lastHostPlaying = true
    _ytPositionMs.value = 0L
    prepareMediaPlayer(updated)
    applyLocalPlay(emitToPartner = false, posMs = 0L)

    val actor = displayName.value
    addSystemMessage("🎬 $actor played \"$cleanTitle\"")
    if (!s.isSolo) {
      val now = System.currentTimeMillis()
      val msgId = newEventId()
      changeVideoGuard.shouldAccept(msgId, now, now, syncController.clockOffsetMs)
      emitEvent(
        SyncEventType.CHANGE_VIDEO,
        sentAtMs = now,
        positionMs = 0L,
        isPlaying = true,
        watchMode = WatchMode.DIRECT_URL,
        mediaRef = cleanUrl,
        mediaTitle = cleanTitle,
        messageId = msgId,
        seq = presenceTracker.nextSeq(),
        sourcePageUrl = fallbackPage,
      )
    }
    showTransientStatusPill("Now playing: $cleanTitle")
  }

  private fun fallbackStreamToWebPage(reason: String) {
    val s = _activeSession.value ?: return
    val fallbackUrl = s.fallbackSourcePageUrl.trim()
    if (fallbackUrl.isBlank() || s.watchMode == WatchMode.WEB_PAGE) return
    exoBufferFallbackJob?.cancel()
    exoBufferFallbackJob = null
    activeStreamHeaders = emptyMap()
    activeStreamUserAgent = ""
    releaseExoPlayer()
    val updated = s.copy(
      watchMode = WatchMode.WEB_PAGE,
      hostStreamMode = HostStreamMode.SYNC_ONLY,
      mediaRef = fallbackUrl,
      fallbackSourcePageUrl = "",
    )
    _activeSession.value = updated
    _isBuffering.value = false
    _isPlaying.value = false
    webSyncGuard.onPageLoaded(System.currentTimeMillis())
    showTransientStatusPill(reason)
    addSystemMessage("🌐 Switched to Web Player automatically")
  }

  fun playAnywayFromHold() {
    _cooperativeHold.update { it.copy(dismissedLocally = true) }
    applyLocalPlay(emitToPartner = false)
  }

  fun sendSceneNudge() {
    val now = System.currentTimeMillis()
    if (!sceneNudgeGuard.canSend(now)) return
    sceneNudgeGuard.markSent(now)
    CinemaHaptics.pulseSceneNudge(getApplication(), hapticsEnabled.value)
    triggerSceneNudgePulse()
    startSceneNudgeCooldownTick()
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.SCENE_NUDGE, text = "LOOK")
    }
    showTransientStatusPill("👀 Sent look nudge!")
  }

  fun togglePlayMode() {
    val next = !_playModeEnabled.value
    _playModeEnabled.value = next
    if (next) {
      showTransientStatusPill("✏️ Play Mode ON")
    }
  }

  fun setPlayModeEnabled(enabled: Boolean) {
    _playModeEnabled.value = enabled
  }

  fun clearLiveCanvas() {
    _playModeEnabled.value = false
    if (_liveCanvasState.value.hasActiveItems) {
      _liveCanvasState.value = LiveCanvasState()
    }
  }

  fun onCanvasPlaybackStateChanged(isPlaying: Boolean) {
    if (isPlaying && _liveCanvasState.value.strokes.isNotEmpty()) {
      val now = System.currentTimeMillis()
      _liveCanvasState.update { LiveCanvasRules.onPlaybackResumed(it, now) }
    }
  }

  fun pruneExpiredCanvasItems(nowMs: Long) {
    val current = _liveCanvasState.value
    if (!current.hasActiveItems) return
    val next = LiveCanvasRules.pruneExpired(current, nowMs, _isPlaying.value)
    if (next !== current) {
      _liveCanvasState.value = next
    }
  }

  fun streamCanvasStroke(id: String, points: List<NormalizedPoint>, finished: Boolean) {
    val session = _activeSession.value ?: return
    if (points.isEmpty()) return
    val now = System.currentTimeMillis()
    val drawnPaused = !_isPlaying.value
    val existing = _liveCanvasState.value.strokes.firstOrNull { it.id == id }
    val stroke = CanvasStroke(
      id = id,
      senderId = selfSenderId,
      isHostColor = session.isHost,
      points = points,
      createdAtMs = existing?.createdAtMs ?: now,
      updatedAtMs = now,
      finished = finished,
      drawnWhilePaused = existing?.drawnWhilePaused ?: drawnPaused,
      resumeFadeStartMs = 0L,
    )
    _liveCanvasState.update { LiveCanvasRules.upsertStroke(it, stroke) }
    if (!session.isSolo) {
      val payload = CanvasWireCodec.encodeStroke(
        CanvasWireCodec.StrokePacket(
          id = stroke.id,
          isHostColor = stroke.isHostColor,
          finished = stroke.finished,
          drawnWhilePaused = stroke.drawnWhilePaused,
          points = stroke.points,
        ),
      )
      emitEvent(SyncEventType.CANVAS_STROKE, text = payload, sentAtMs = now)
    }
  }

  fun placeCanvasStamp(nx: Float, ny: Float, type: PlayStampType) {
    val session = _activeSession.value ?: return
    val now = System.currentTimeMillis()
    val id = "st_${UUID.randomUUID().toString().replace("-", "").take(10)}"
    val stamp = CanvasStamp(
      id = id,
      nx = nx.coerceIn(0f, 1f),
      ny = ny.coerceIn(0f, 1f),
      stampType = type,
      senderId = selfSenderId,
      isMine = true,
      createdAtMs = now,
      catchableUntilMs = now + LiveCanvasRules.CATCH_WINDOW_MS,
    )
    _liveCanvasState.update { LiveCanvasRules.addStamp(it, stamp) }
    if (type == PlayStampType.TOMATO) {
      CinemaHaptics.pulseTomatoSplat(getApplication(), hapticsEnabled.value)
    }
    if (!session.isSolo) {
      val payload = CanvasWireCodec.encodeStamp(
        CanvasWireCodec.StampPacket(
          id = stamp.id,
          nx = stamp.nx,
          ny = stamp.ny,
          stampType = type,
        ),
      )
      emitEvent(SyncEventType.CANVAS_STAMP, text = payload, sentAtMs = now)
    }
  }

  fun placeCanvasBubble(nx: Float, ny: Float, caption: PlayBubbleCaption) {
    val session = _activeSession.value ?: return
    val now = System.currentTimeMillis()
    val id = "bb_${UUID.randomUUID().toString().replace("-", "").take(10)}"
    val bubble = CanvasBubble(
      id = id,
      nx = nx.coerceIn(0f, 1f),
      ny = ny.coerceIn(0f, 1f),
      caption = caption,
      senderId = selfSenderId,
      isMine = true,
      createdAtMs = now,
    )
    _liveCanvasState.update { LiveCanvasRules.addBubble(it, bubble) }
    if (!session.isSolo) {
      val payload = CanvasWireCodec.encodeBubble(
        CanvasWireCodec.BubblePacket(
          id = bubble.id,
          nx = bubble.nx,
          ny = bubble.ny,
          caption = caption,
        ),
      )
      emitEvent(SyncEventType.CANVAS_BUBBLE, text = payload, sentAtMs = now)
    }
  }

  fun catchCanvasStamp(stamp: CanvasStamp) {
    val session = _activeSession.value ?: return
    val now = System.currentTimeMillis()
    val (updated, burst) = LiveCanvasRules.attemptCatch(
      state = _liveCanvasState.value,
      stampId = stamp.id,
      nowMs = now,
      requirePartnerOrigin = true,
    )
    if (burst == null) return
    _liveCanvasState.value = updated
    CinemaHaptics.pulseHeartCatch(getApplication(), hapticsEnabled.value)
    if (!session.isSolo) {
      val payload = CanvasWireCodec.encodeCatch(
        CanvasWireCodec.CatchPacket(
          stampId = stamp.id,
          nx = stamp.nx,
          ny = stamp.ny,
        ),
      )
      emitEvent(SyncEventType.CANVAS_CATCH, text = payload, sentAtMs = now)
    }
  }

  private fun triggerSceneNudgePulse() {
    sceneNudgePulseJob?.cancel()
    _sceneNudgePulseActive.value = true
    sceneNudgePulseJob = viewModelScope.launch {
      delay(SceneNudgeGuard.PULSE_DURATION_MS)
      _sceneNudgePulseActive.value = false
    }
  }

  private fun showSceneNudgeToast(message: String) {
    sceneNudgeToastJob?.cancel()
    _sceneNudgeToast.value = message
    sceneNudgeToastJob = viewModelScope.launch {
      delay(3_200L)
      _sceneNudgeToast.value = null
    }
  }

  private fun startSceneNudgeCooldownTick() {
    sceneNudgeCooldownJob?.cancel()
    sceneNudgeCooldownJob = viewModelScope.launch {
      while (isActive) {
        val rem = sceneNudgeGuard.remainingCooldownSec(System.currentTimeMillis())
        _sceneNudgeCooldownSec.value = rem
        if (rem <= 0) break
        delay(350L)
      }
    }
  }

  private fun recordHighlightSpark() {
    val pos = currentPlaybackPositionMs()
    if (pos > 0L) {
      _highlightSparks.value = sparksTracker.recordActivity(pos)
    }
  }

  private fun triggerComboCelebration(combo: SyncComboDetector.ComboEvent) {
    _activeComboEvent.value = combo
    CinemaHaptics.pulseNudge(getApplication(), hapticsEnabled.value)
    comboClearJob?.cancel()
    comboClearJob = viewModelScope.launch {
      delay(1_450L)
      if (_activeComboEvent.value?.triggeredAtMs == combo.triggeredAtMs) {
        _activeComboEvent.value = null
      }
    }
  }

  // ---- V5 WebRTC P2P Callbacks ----

  fun onWebRtcSignal(kind: String, payload: String) {
    val s = _activeSession.value ?: return
    if (s.isSolo || payload.isBlank()) return
    when (kind) {
      "offer" -> emitEvent(SyncEventType.WEBRTC_OFFER, text = payload, mediaTitle = s.mediaTitle)
      "answer" -> emitEvent(SyncEventType.WEBRTC_ANSWER, text = payload)
      "ice" -> emitEvent(SyncEventType.WEBRTC_ICE, text = payload)
    }
  }

  fun onWebRtcPlaybackState(state: String, posMs: Long, durMs: Long) {
    if (posMs > 0L) _ytPositionMs.value = posMs
    if (durMs > 0L) {
      _ytDurationMs.value = durMs
      updateLocalDuration(durMs)
    }
    when (state) {
      "playing" -> _isPlaying.value = true
      "paused" -> _isPlaying.value = false
      "ice_connected", "ice_completed" -> {
        _natBlocked.value = false
        showTransientStatusPill("Direct P2P stream connected 🟢")
      }
    }
  }

  fun onWebRtcNetworkStats(rttMs: Long, lossPercent: Double) {
    if (rttMs > 0L) {
      val rolling = smartSyncBrain.recordRttSample(rttMs)
      _syncMetrics.update { it.copy(rttMs = rolling) }
    }
    val next = StreamBitrateController.recommendPreset(
      selectedPreset = streamQualityPreset.value,
      activePreset = _activeStreamQuality.value,
      rttMs = rttMs,
      packetLossPercent = lossPercent,
    )
    if (next != _activeStreamQuality.value) {
      _activeStreamQuality.value = next
      webrtcHandle.setQuality(next)
      showTransientStatusPill("Adaptive quality -> ${next.label}")
    }
  }

  fun onWebRtcNatBlocked() {
    _natBlocked.value = true
    showTransientStatusPill("P2P blocked by NAT — switch link or add TURN")
  }

  fun setMoodTheme(theme: CinemaMoodTheme) {
    viewModelScope.launch { prefs.setMoodTheme(theme) }
  }

  fun setHapticsEnabled(enabled: Boolean) {
    viewModelScope.launch { prefs.setHapticsEnabled(enabled) }
  }

  fun setTurboLiteMode(mode: TurboLiteMode) {
    _turboLiteEnabled.value = LowRamPerformanceGuard.shouldEnableTurboLite(
      mode = mode,
      isLowRamDevice = deviceRamPair.first,
      totalRamBytes = deviceRamPair.second,
    )
    viewModelScope.launch { prefs.setTurboLiteMode(mode) }
  }

  fun refreshCacheSize() {
    viewModelScope.launch(Dispatchers.IO) {
      val bytes = LowRamPerformanceGuard.computeCacheBytes(getApplication<Application>().cacheDir)
      _cacheSizeLabel.value = LowRamPerformanceGuard.formatCacheMb(bytes)
    }
  }

  fun cleanCacheNow() {
    viewModelScope.launch(Dispatchers.IO) {
      val cacheDir = getApplication<Application>().cacheDir
      val freed = LowRamPerformanceGuard.sweepOrphanedCache(cacheDir, deleteAllSubCaches = true)
      val remaining = LowRamPerformanceGuard.computeCacheBytes(cacheDir)
      _cacheSizeLabel.value = LowRamPerformanceGuard.formatCacheMb(remaining)
      withContext(Dispatchers.Main) {
        Toast.makeText(
          getApplication(),
          "Cleaned ${LowRamPerformanceGuard.formatCacheMb(freed)}",
          Toast.LENGTH_SHORT,
        ).show()
      }
    }
  }

  fun addQuickReply(raw: String) {
    val updated = QuickRepliesCodec.addPhrase(customQuickReplies.value, raw)
    viewModelScope.launch { prefs.saveQuickReplies(updated) }
  }

  fun updateQuickReply(index: Int, raw: String) {
    val updated = QuickRepliesCodec.updatePhrase(customQuickReplies.value, index, raw)
    viewModelScope.launch { prefs.saveQuickReplies(updated) }
  }

  fun removeQuickReply(index: Int) {
    val updated = QuickRepliesCodec.removePhrase(customQuickReplies.value, index)
    viewModelScope.launch { prefs.saveQuickReplies(updated) }
  }

  fun resetQuickReplies() {
    viewModelScope.launch { prefs.saveQuickReplies(QuickRepliesCodec.DEFAULTS) }
  }

  // ---- V3 Pointer, Intermission, Mini-Polls, Presence, Nudge ----

  fun togglePointerMode() {
    _pointerModeEnabled.update { !it }
  }

  fun sendPointer(xNorm: Float, yNorm: Float) {
    val cx = ScreenPointerMath.clampNormalized(xNorm)
    val cy = ScreenPointerMath.clampNormalized(yNorm)
    spawnPointerRipple(cx, cy, displayName.value, isMine = true)
    CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.POINTER, text = ScreenPointerMath.encodeCoords(cx, cy))
    }
  }

  private fun spawnPointerRipple(x: Float, y: Float, sender: String, isMine: Boolean) {
    val id = pointerSeq++
    val ripple = PointerRipple(
      id = id,
      xNorm = x,
      yNorm = y,
      senderName = sender,
      spawnedAtMs = System.currentTimeMillis(),
      isMine = isMine,
    )
    val cap = LowRamPerformanceGuard.maxPointerRipples(_turboLiteEnabled.value)
    _pointerRipples.update { ScreenPointerMath.appendCapped(it, ripple).takeLast(cap) }
    viewModelScope.launch {
      delay(ScreenPointerMath.RIPPLE_DURATION_MS + 150L)
      _pointerRipples.update { list -> list.filterNot { it.id == id } }
    }
  }

  fun startIntermission(minutes: Int, emitToPartner: Boolean = true) {
    _dialogs.update { it.copy(showIntermissionPicker = false) }
    val safeMin = minutes.coerceIn(1, 30)
    val next = MovieNightFunEngine.startIntermission(safeMin, displayName.value)
    _intermissionState.value = next
    applyLocalPause(emitToPartner = false)
    if (emitToPartner && _activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.INTERMISSION_START, positionMs = safeMin.toLong())
    }
    startIntermissionTicker()
  }

  private fun startIntermissionTicker() {
    intermissionJob?.cancel()
    intermissionJob = viewModelScope.launch {
      while (isActive && _intermissionState.value.active) {
        delay(1000L)
        val ticked = MovieNightFunEngine.tickIntermission(_intermissionState.value)
        _intermissionState.value = ticked
        if (!ticked.active) {
          applyLocalPlay(emitToPartner = false)
          break
        }
      }
    }
  }

  fun markIntermissionReady() {
    val updated = MovieNightFunEngine.markReady(_intermissionState.value, isSelf = true, ready = true)
    _intermissionState.value = updated
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.INTERMISSION_READY, ready = true)
    }
    if (!updated.active) {
      intermissionJob?.cancel()
      applyLocalPlay(emitToPartner = true)
    }
  }

  fun resumeFromIntermissionNow() {
    intermissionJob?.cancel()
    _intermissionState.value = IntermissionState()
    applyLocalPlay(emitToPartner = true)
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.INTERMISSION_READY, ready = true, note = "force")
    }
  }

  fun createPoll(question: String, optionA: String, optionB: String) {
    val q = question.trim().take(80)
    if (q.isEmpty()) return
    val poll = LivePoll(
      id = UUID.randomUUID().toString().take(8),
      question = q,
      optionA = optionA.trim().take(24).ifBlank { "Yes" },
      optionB = optionB.trim().take(24).ifBlank { "No" },
      createdBy = displayName.value,
      expiresAtMs = System.currentTimeMillis() + MovieNightFunEngine.POLL_LIFETIME_MS,
    )
    showLivePoll(poll)
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.POLL_CREATE, text = MovieNightFunEngine.encodePollPayload(poll))
    }
  }

  fun votePoll(optionIndex: Int) {
    val current = _activePoll.value ?: return
    val updated = MovieNightFunEngine.applyPollVote(current, isSelf = true, optionIndex = optionIndex)
    _activePoll.value = updated
    CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.POLL_VOTE, messageId = current.id, positionMs = optionIndex.toLong())
    }
  }

  fun dismissPoll() {
    pollExpiryJob?.cancel()
    _activePoll.value = null
  }

  private fun showLivePoll(poll: LivePoll) {
    pollExpiryJob?.cancel()
    _activePoll.value = poll
    pollExpiryJob = viewModelScope.launch {
      delay(MovieNightFunEngine.POLL_LIFETIME_MS)
      if (_activePoll.value?.id == poll.id) _activePoll.value = null
    }
  }

  fun setTypingPresence(typing: Boolean) {
    if (_activeSession.value?.isSolo != false) return
    val now = System.currentTimeMillis()
    typingPauseStopJob?.cancel()
    if (typing) {
      if (chatTypingThrottler.shouldEmit(true, now)) {
        emitEvent(SyncEventType.CHAT_TYPING, isTypingFlag = true, sentAtMs = now)
      }
      typingPauseStopJob = viewModelScope.launch {
        delay(ChatTypingThrottler.PAUSE_STOP_MS)
        if (chatTypingThrottler.shouldEmit(false, System.currentTimeMillis())) {
          emitEvent(SyncEventType.CHAT_TYPING, isTypingFlag = false, sentAtMs = System.currentTimeMillis())
        }
      }
    } else {
      if (chatTypingThrottler.shouldEmit(false, now)) {
        emitEvent(SyncEventType.CHAT_TYPING, isTypingFlag = false, sentAtMs = now)
      }
    }
  }

  fun sendNudge() {
    val now = System.currentTimeMillis()
    if (!MovieNightFunEngine.canSendNudge(lastNudgeSentMs, now)) {
      showNudgeBanner("Nudge cooldown: ${nudgeCooldownSec.value}s")
      return
    }
    lastNudgeSentMs = now
    CinemaHaptics.pulseNudge(getApplication(), hapticsEnabled.value)
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.NUDGE)
      showNudgeBanner("Sent gentle nudge 👋")
    }
    nudgeCooldownJob?.cancel()
    nudgeCooldownJob = viewModelScope.launch {
      while (isActive) {
        val rem = MovieNightFunEngine.nudgeRemainingCooldownSec(lastNudgeSentMs, System.currentTimeMillis())
        _nudgeCooldownSec.value = rem
        if (rem <= 0) break
        delay(500L)
      }
    }
  }

  // ---- V3 Dual Subtitles (.SRT / .VTT) ----

  fun loadSecondarySubtitle(uriString: String, fileName: String) {
    viewModelScope.launch(Dispatchers.IO) {
      val parsed = try {
        val uri = Uri.parse(uriString)
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
          val maxBytes = 2 * 1024 * 1024
          val buf = ByteArray(maxBytes)
          var total = 0
          while (total < maxBytes) {
            val read = stream.read(buf, total, maxBytes - total)
            if (read <= 0) break
            total += read
          }
          val text = String(buf, 0, total, Charsets.UTF_8)
          DualSubtitleEngine.parse(text)
        }.orEmpty()
      } catch (_: Throwable) {
        emptyList()
      }
      withContext(Dispatchers.Main) {
        if (parsed.isNotEmpty()) {
          _secondarySubCues.value = parsed
          _secondarySubName.value = fileName
          _secondarySubEnabled.value = true
          Toast.makeText(getApplication(), "Loaded ${parsed.size} dual subtitle cues", Toast.LENGTH_SHORT).show()
        } else {
          Toast.makeText(getApplication(), "No valid .SRT/.VTT cues found", Toast.LENGTH_SHORT).show()
        }
      }
    }
  }

  fun setSecondarySubEnabled(enabled: Boolean) { _secondarySubEnabled.value = enabled }
  fun setSecondarySubSizeSp(sizeSp: Float) { _secondarySubSizeSp.value = sizeSp.coerceIn(12f, 24f) }
  fun setSecondarySubColor(choice: SubtitleColorChoice) { _secondarySubColor.value = choice }
  fun clearSecondarySubtitle() {
    _secondarySubCues.value = emptyList()
    _secondarySubName.value = ""
    _secondarySubEnabled.value = false
  }

  // ---- V3 Movie Night Memory Card & Scrapbook ----

  private fun buildMemorySnapshot(rating: Int, mood: MovieMood, note: String): MovieMemory {
    val s = _activeSession.value
    val topBm = _bookmarks.value.firstOrNull()
    val safeTitle = s?.mediaTitle?.ifBlank { "Movie Night" } ?: "Movie Night"
    return MovieMemory(
      id = "${s?.roomCode.orEmpty()}_${safeTitle.hashCode()}",
      title = safeTitle,
      dateMs = System.currentTimeMillis(),
      durationMs = currentDurationMs(),
      myRating = rating.coerceIn(1, 5),
      partnerRating = _partnerRating.value,
      myMood = mood,
      partnerMood = _partnerMood.value,
      note = note.trim().take(100),
      reactionsCount = _sessionReactionsCount.value,
      topBookmarkLabel = topBm?.label.orEmpty(),
      topBookmarkMs = topBm?.timestampMs ?: 0L,
    )
  }

  fun saveAndSyncRatingMemory(rating: Int, mood: MovieMood, note: String) {
    val memory = buildMemorySnapshot(rating, mood, note)
    viewModelScope.launch { prefs.saveMemory(memory) }
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.RATING_SHARE, text = WatchMemoryScrapbook.encodeRatingSync(rating, mood, note))
    }
    _dialogs.update { it.copy(showRatingSheet = false) }
    Toast.makeText(getApplication(), "Saved to Our Scrapbook!", Toast.LENGTH_SHORT).show()
  }

  fun exportMemoryPngToGallery(rating: Int, mood: MovieMood, note: String) {
    val memory = buildMemorySnapshot(rating, mood, note)
    viewModelScope.launch(Dispatchers.IO) {
      prefs.saveMemory(memory)
      val uri = MemoryCardRenderer.saveToGallery(getApplication(), memory)
      withContext(Dispatchers.Main) {
        Toast.makeText(
          getApplication(),
          if (uri != null) "Ticket saved to Pictures/CineSync" else "Could not save ticket image",
          Toast.LENGTH_SHORT,
        ).show()
      }
    }
  }

  fun shareMemoryCardImage(rating: Int, mood: MovieMood, note: String) {
    val memory = buildMemorySnapshot(rating, mood, note)
    viewModelScope.launch { prefs.saveMemory(memory) }
    MemoryCardRenderer.shareMemoryCard(getApplication(), memory)
  }

  fun shareSavedMemory(memory: MovieMemory) {
    MemoryCardRenderer.shareMemoryCard(getApplication(), memory)
  }

  fun deleteMemory(id: String) {
    viewModelScope.launch { prefs.removeMemory(id) }
  }

  fun buildCurrentRoomDeepLink(): String {
    val s = _activeSession.value ?: return ""
    val lanIp = if (s.transportMode == TransportMode.LAN_DIRECT && s.isHost) {
      SyncTransportEngine.findLocalWifiIpv4().orEmpty()
    } else {
      s.lanHostIp
    }
    return RoomCrypto.buildHttpsInviteLink(s.roomCode, lanIp)
  }

  fun removeRecentRoom(code: String) {
    viewModelScope.launch { prefs.removeRecentRoom(code) }
  }

  fun removeWatchHistory(key: String) {
    viewModelScope.launch { prefs.removeWatchHistory(key) }
  }

  fun resumeFromHistory(entry: WatchHistoryEntry) {
    startRoom(
      roomCode = entry.roomCode,
      isHost = entry.isHost,
      isSolo = entry.roomCode == "SOLO",
      watchMode = entry.watchMode,
      mediaRef = entry.mediaRef,
      mediaTitle = entry.title,
      transportMode = entry.transportMode,
      lanHostIp = entry.lanHostIp,
      policy = ControlPolicy.EVERYONE,
      initialSeekMs = entry.lastPositionMs,
      initialOffsetMs = entry.sceneOffsetMs,
    )
  }

  fun startRoom(
    roomCode: String,
    isHost: Boolean,
    isSolo: Boolean,
    watchMode: WatchMode,
    mediaRef: String,
    mediaTitle: String,
    transportMode: TransportMode,
    lanHostIp: String,
    policy: ControlPolicy,
    initialSeekMs: Long = 0L,
    initialOffsetMs: Long = 0L,
    hostStreamMode: HostStreamMode = HostStreamMode.SYNC_ONLY,
    streamQuality: StreamQualityPreset = StreamQualityPreset.SMOOTH_480P,
  ) {
    val session = RoomSession(
      roomCode = if (isSolo) "SOLO" else RoomCrypto.normalizeRoomCode(roomCode),
      roomPin = "",
      isHost = isHost,
      isSolo = isSolo,
      transportMode = transportMode,
      lanHostIp = lanHostIp,
      watchMode = watchMode,
      mediaRef = mediaRef,
      mediaTitle = mediaTitle,
      controlPolicy = policy,
      hostStreamMode = hostStreamMode,
      streamQuality = streamQuality,
    )
    _activeStreamQuality.value = streamQuality
    _natBlocked.value = false
    _youtubeErrorInfo.value = null
    _cooperativeHold.value = CooperativeHoldState()
    _activeComboEvent.value = null
    clearLiveCanvas()
    comboDetector.reset()
    sparksTracker.clear()
    _highlightSparks.value = emptyList()
    smartSyncBrain.reset()
    playbackPacketGuard.reset()
    changeVideoGuard.reset()
    _sharedQueue.value = emptyList()
    _showDurationMismatchSlider.value = false
    _isInSyncPulse.value = true
    hasSentWebRtcOfferForCurrentPeer = false
    _hostStreamDescriptor.value = null
    httpMovieServer.stop()
    webrtcHandle.release()

    if (isHost && !isSolo && watchMode == WatchMode.LOCAL && hostStreamMode == HostStreamMode.LAN_HTTP_STREAM && mediaRef.isNotBlank()) {
      val localIp = SyncTransportEngine.findLocalWifiIpv4().orEmpty()
      if (localIp.isNotBlank()) {
        _hostStreamDescriptor.value = httpMovieServer.start(Uri.parse(mediaRef), mediaTitle, localIp)
      }
    }

    presenceTracker.resetForNewRoom()
    _roomPresence.value = presenceTracker.snapshot
    _hostSuggestedMovieTitle.value = ""
    _dialogs.value = ActiveDialogState()
    _activeSession.value = session
    _chatMessages.value = emptyList()
    _latestToast.value = null
    chatStateTracker.reset()
    _unreadChatCount.value = 0
    _partnerName.value = ""
    dismissNudgeBanner()
    _selfReady.value = false
    _partnerReady.value = false
    _countdownNumber.value = null
    _nextEpisodeCountdown.value = null
    _isLocked.value = false
    _cinemaFocusMode.value = false
    _isPlaying.value = false
    _pointerModeEnabled.value = false
    _pointerRipples.value = emptyList()
    _intermissionState.value = IntermissionState()
    _activePoll.value = null
    _partnerPresence.value = PartnerPresence.WATCHING
    _sessionReactionsCount.value = 0
    _partnerRating.value = 0
    _partnerMood.value = null
    _partnerRatingNote.value = ""
    cinemaFloatJob?.cancel()
    syncPulseJob?.cancel()
    _pinnedMessageId.value = null
    _myMood.value = null
    _partnerLiveMood.value = null
    _cinemaFloatMessage.value = null
    _syncPulseActive.value = false
    cinemaFxExpiryJob?.cancel()
    _activeCinemaFx.value = null
    cinemaFxCooldownGuard.reset()
    _fxCooldownUntilMs.value = 0L
    reactionComboTracker.reset()
    sceneNudgeGuard.reset()
    _sceneNudgePulseActive.value = false
    _sceneNudgeCooldownSec.value = 0
    _sceneNudgeToast.value = null
    _ytPositionMs.value = initialSeekMs
    _ytDurationMs.value = 0L
    lastHostPosMs = initialSeekMs
    lastHostPlaying = false
    lastHostSentAtMs = 0L
    pendingSeekOnReadyMs = initialSeekMs
    pendingPlayOnReady = false
    _ytShowTapToResume.value = false
    ytStuckNudgedForCurrentStall = false
    autoNextDismissedForIndex = -1
    syncController.resetCalibration()
    syncController.setSceneOffsetMs(initialOffsetMs)
    _syncMetrics.value = SyncMetrics(userSceneOffsetMs = syncController.userSceneOffsetMs)

    if (watchMode == WatchMode.LOCAL && mediaRef.isNotBlank() && queueEngine.episodes.none { it.uri == mediaRef }) {
      queueEngine.setQueue(listOf(EpisodeItem(mediaRef, mediaTitle)), 0)
      syncQueueState()
    }

    viewModelScope.launch {
      _bookmarks.value = prefs.bookmarksForRoom(bookmarkKeyFor(session)).first()
    }

    prepareMediaPlayer(session)

    if (!isSolo) {
      viewModelScope.launch {
        val key = withContext(Dispatchers.Default) {
          RoomCrypto.deriveKey(session.roomCode)
        }
        val broker = customBrokerUrl.first()
        transport.start(session, key, selfSenderId, broker)
        PlaybackSyncService.start(getApplication(), session.roomCode)
        addSystemMessage("Room ${session.roomCode} encrypted with AES-256-GCM")
        startSyncHeartbeatLoop()
        startPresenceBeatLoop()
        startSyncPingLoop()
        startNetworkSwitchMonitor(session, key, broker)
        _hostStreamDescriptor.value?.let { desc ->
          emitEvent(SyncEventType.HOST_STREAM_OFFER, text = desc.encode(), mediaTitle = desc.title)
        }
      }
    } else {
      startSyncHeartbeatLoop()
    }
  }

  fun leaveRoom() {
    saveWatchHistorySnapshot()
    val session = _activeSession.value
    if (session != null && !session.isSolo) {
      emitEvent(SyncEventType.LEAVE_BYE)
      emitEvent(SyncEventType.LEAVE)
    }
    syncLoopJob?.cancel()
    presenceBeatJob?.cancel()
    bufferingHintJob?.cancel()
    countdownJob?.cancel()
    nextEpJob?.cancel()
    calibrationJob?.cancel()
    toastJob?.cancel()
    intermissionJob?.cancel()
    pollExpiryJob?.cancel()
    nudgeCooldownJob?.cancel()
    clarityRewindJob?.cancel()
    sleepTimerJob?.cancel()
    syncPingJob?.cancel()
    comboClearJob?.cancel()
    sceneNudgePulseJob?.cancel()
    sceneNudgeToastJob?.cancel()
    sceneNudgeCooldownJob?.cancel()
    networkReconnectJob?.cancel()
    statusPillAutoClearJob?.cancel()
    ytStuckRecoverJob?.cancel()
    scheduledPlayJob?.cancel()
    cinemaFloatJob?.cancel()
    syncPulseJob?.cancel()
    _pinnedMessageId.value = null
    _myMood.value = null
    _partnerLiveMood.value = null
    _cinemaFloatMessage.value = null
    _syncPulseActive.value = false
    cinemaFxExpiryJob?.cancel()
    _activeCinemaFx.value = null
    cinemaFxCooldownGuard.reset()
    _fxCooldownUntilMs.value = 0L
    reactionComboTracker.reset()
    sceneNudgeGuard.reset()
    _sceneNudgePulseActive.value = false
    _sceneNudgeCooldownSec.value = 0
    _sceneNudgeToast.value = null
    clearLiveCanvas()
    pingSendTimes.clear()
    syncPingSentTimes.clear()
    networkSwitchMonitor?.stop()
    networkSwitchMonitor = null
    httpMovieServer.stop()
    webrtcHandle.release()
    ytHandle.wipeSessionData()
    ytHandle.resetLoadedState()
    webPageHandle.wipeSessionData()
    clearSessionWebTab()
    _activeYtQualityRaw.value = ""
    exoBufferFallbackJob?.cancel()
    exoBufferFallbackJob = null
    activeStreamHeaders = emptyMap()
    activeStreamUserAgent = ""
    webSyncGuard.onPageLoaded(0L)
    com.example.discovery.DiscoveryMixBuilder.clearSessionSeen()
    sameSceneSync.reset()
    flagshipSync.reset()
    _syncStatusBadge.value = ""
    activePeerIds.clear()
    declaredHostId = null
    lastSyncHeartbeatSentAtMs = 0L
    webPagePositionMs = 0L
    lastLocalBufferingBroadcast = false
    pausedForPartnerBuffer = false
    localBufferHoldActive = false
    localBufferHoldPosMs = 0L
    partnerBufferHoldActive = false
    lastWebPageVideoBuffering = false
    bufferBarrierTimeoutJob?.cancel()
    bufferBarrierTimeoutJob = null
    prepareFailsafeJob?.cancel()
    prepareFailsafeJob = null
    bufferHoldFailsafeJob?.cancel()
    bufferHoldFailsafeJob = null
    localBufferDebounceJob?.cancel()
    localBufferDebounceJob = null
    goPlayJob?.cancel()
    goPlayJob = null
    postGoVerifyJob?.cancel()
    postGoVerifyJob = null
    restoreClarityRewindSettingsIfNeeded()
    exoPlayer?.volume = 1.0f
    audioFx.release()
    transport.stop()
    PlaybackSyncService.stop(getApplication())
    releaseExoPlayer()
    lastTransportState = ConnectionState.DISCONNECTED
    _ytShowTapToResume.value = false
    pendingPlayOnReady = false
    ytStuckNudgedForCurrentStall = false

    viewModelScope.launch(Dispatchers.IO) {
      LowRamPerformanceGuard.sweepOrphanedCache(getApplication<Application>().cacheDir)
      refreshCacheSize()
    }

    presenceTracker.resetForNewRoom()
    _roomPresence.value = presenceTracker.snapshot
    _hostSuggestedMovieTitle.value = ""
    _showQuickTypeBarRequest.value = false
    _activeSession.value = null
    _dialogs.value = ActiveDialogState()
    _isPlaying.value = false
    _isBuffering.value = false
    _isLandscape.value = false
    _portraitTheaterMode.value = false
    _inPipMode.value = false
    _isLocked.value = false
    _cinemaFocusMode.value = false
    _sharedQueue.value = emptyList()
    changeVideoGuard.reset()
    _pointerModeEnabled.value = false
    _pointerRipples.value = emptyList()
    _intermissionState.value = IntermissionState()
    _clarityRewindState.value = ClarityRewindState()
    _sleepTimerState.value = SleepTimerState()
    _activePoll.value = null
    _partnerPresence.value = PartnerPresence.WATCHING
    chatTypingThrottler.reset()
    typingPauseStopJob?.cancel()
    partnerTypingExpiryJob?.cancel()
    _partnerIsTyping.value = false
    _countdownNumber.value = null
    _nextEpisodeCountdown.value = null
    _partnerStatusPill.value = ""
    _chatMessages.value = emptyList()
    _natBlocked.value = false
    _youtubeErrorInfo.value = null
    _showChangeVideoDialog.value = false
    _cooperativeHold.value = CooperativeHoldState()
    _activeComboEvent.value = null
    _hostStreamDescriptor.value = null
    sparksTracker.clear()
    _highlightSparks.value = emptyList()
  }

  fun canControlPlayback(): Boolean {
    val s = _activeSession.value ?: return false
    return s.isSolo || s.isHost || s.controlPolicy == ControlPolicy.EVERYONE
  }

  fun togglePlayPause() {
    if (!canControlPlayback()) {
      showTransientStatusPill("Host controls playback")
      return
    }
    val pos = currentPlaybackPositionMs()
    if (_isPlaying.value) {
      applyLocalPause(emitToPartner = true, posMs = pos)
      saveWatchHistorySnapshot()
    } else {
      applyLocalPlay(emitToPartner = true, posMs = pos)
    }
  }

  fun seekTo(targetMs: Long) {
    if (!canControlPlayback()) return
    applyLocalSeek(targetMs.coerceAtLeast(0L), emitToPartner = true)
  }

  fun seekDelta(deltaMs: Long) {
    val target = FlagshipSyncEngine.computeAbsoluteSeekTarget(
      currentPosMs = currentPlaybackPositionMs(),
      deltaMs = deltaMs,
      durationMs = currentDurationMs(),
    )
    seekTo(target)
  }

  fun forceResyncNow() {
    runClockCalibrationBurst()
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    val now = System.currentTimeMillis()
    if (s.isHost) {
      val pos = currentPlaybackPositionMs()
      val playing = _isPlaying.value
      val executeAt = if (playing) {
        smartSyncBrain.computeExecuteAtMs(syncController.syncedNow(now))
      } else {
        0L
      }
      emitEvent(
        SyncEventType.SEEK,
        positionMs = pos,
        isPlaying = playing,
        messageId = newEventId(),
        seq = presenceTracker.nextSeq(),
        executeAtMs = executeAt,
      )
      showTransientStatusPill("Synced ⚡")
    } else {
      // Pull live Host state immediately AND align to RTT/2-compensated cached Host timeline right away
      emitEvent(SyncEventType.JOIN_HELLO, note = "need_state")
      if (lastHostSentAtMs > 0L) {
        val rtt = smartSyncBrain.rollingRttMs.coerceAtLeast(syncController.medianRttMs)
        val compensatedHostPos = smartSyncBrain.compensatePosition(lastHostPosMs, rtt, lastHostPlaying)
        val expected = syncController.expectedLocalPosition(
          hostPosMs = compensatedHostPos,
          hostSentAtMs = lastHostSentAtMs,
          hostIsPlaying = lastHostPlaying,
          localNowMs = now,
        )
        presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, now)
        applyLocalSeek(expected, emitToPartner = false)
        if (s.watchMode != WatchMode.YOUTUBE) {
          applyPlaybackSpeed(PlaybackSyncController.NORMAL_SPEED)
        }
        _isInSyncPulse.value = true
        showTransientStatusPill("Synced ⚡")
      }
    }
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
  fun toggleLandscape() {
    val next = !_isLandscape.value
    _isLandscape.value = next
    if (next) {
      _portraitTheaterMode.value = false
    } else {
      _unreadChatCount.value = chatStateTracker.resetUnread()
      maybeSendChatSeenForLatestPartner()
    }
  }
  fun togglePortraitTheaterMode() {
    val next = !_portraitTheaterMode.value
    _portraitTheaterMode.value = next
    if (next) {
      _isLandscape.value = false
      _dialogs.update { it.copy(showChatDrawer = false) }
    }
  }
  fun cycleResizeMode() {
    val values = VideoResizeOption.entries
    _resizeOption.update { values[(values.indexOf(it) + 1) % values.size] }
  }

  // ---- V4 Smart Clarity Rewind & Gentle Sleep Timer ----

  fun triggerSmartClarityRewind() {
    val s = _activeSession.value ?: return
    if (!canControlPlayback()) return
    val currentPos = currentPlaybackPositionMs()
    val target = SmartClarityRewind.computeRewindTargetMs(currentPos)
    applyLocalSeek(target, emitToPartner = true)

    val prevState = _clarityRewindState.value
    val nextState = SmartClarityRewind.activate(
      currentAudioPreset = audioPreset.value,
      currentSubtitlesEnabled = _subtitleStyle.value.enabled,
      alreadyActiveState = prevState,
    )
    _clarityRewindState.value = nextState

    if (s.watchMode != WatchMode.YOUTUBE) {
      exoPlayer?.let { player ->
        audioFx.applyPreset(player.audioSessionId, CinemaAudioPreset.DIALOGUE)
        CineSyncExoFactory.setSubtitlesEnabled(player, true)
      }
      _subtitleStyle.update { it.copy(enabled = true) }
    }
    showTransientStatusPill("Clarity boost (-8s • 10s)")

    clarityRewindJob?.cancel()
    clarityRewindJob = viewModelScope.launch {
      while (isActive && _clarityRewindState.value.active) {
        delay(1000L)
        val (ticked, shouldRestore) = SmartClarityRewind.tick(_clarityRewindState.value)
        _clarityRewindState.value = ticked
        if (shouldRestore) {
          applyRestoredClaritySettings(ticked)
          break
        }
      }
    }
  }

  private fun restoreClarityRewindSettingsIfNeeded() {
    val st = _clarityRewindState.value
    if (st.active) {
      applyRestoredClaritySettings(st)
      _clarityRewindState.value = ClarityRewindState()
    }
  }

  private fun applyRestoredClaritySettings(st: ClarityRewindState) {
    exoPlayer?.let { player ->
      audioFx.applyPreset(player.audioSessionId, st.savedAudioPreset)
      CineSyncExoFactory.setSubtitlesEnabled(player, st.savedSubtitlesEnabled)
    }
    _subtitleStyle.update { it.copy(enabled = st.savedSubtitlesEnabled) }
  }

  fun setSleepTimer(mode: SleepTimerMode) {
    sleepTimerJob?.cancel()
    val startState = CinemaSleepTimer.start(mode)
    _sleepTimerState.value = startState
    exoPlayer?.volume = 1.0f
    if (mode == SleepTimerMode.OFF) {
      showTransientStatusPill("Sleep timer off")
      return
    }
    showTransientStatusPill("Sleep timer: ${mode.label}")
    if (mode == SleepTimerMode.END_OF_EPISODE) return

    sleepTimerJob = viewModelScope.launch {
      while (isActive && _sleepTimerState.value.isActive) {
        delay(1000L)
        val (next, shouldPause) = CinemaSleepTimer.tick(_sleepTimerState.value)
        _sleepTimerState.value = next
        if (shouldPause) {
          pauseForSleepTimer()
          break
        } else if (next.fadingOut) {
          exoPlayer?.volume = CinemaSleepTimer.computeFadeVolume(next.remainingSec)
        }
      }
    }
  }

  private fun pauseForSleepTimer() {
    applyLocalPause(emitToPartner = true)
    exoPlayer?.volume = 1.0f
    _sleepTimerState.value = SleepTimerState()
    val notice = "Sleep timer paused playback 🌙"
    addSystemMessage(notice)
    if (_activeSession.value?.isSolo == false) {
      emitEvent(SyncEventType.CHAT, text = notice, messageId = UUID.randomUUID().toString().take(8))
    }
    saveWatchHistorySnapshot()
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
    _subtitleStyle.update { it.copy(enabled = true) }
    CineSyncExoFactory.selectTrack(p, C.TRACK_TYPE_TEXT, item)
    refreshTrackLists(p.currentTracks)
  }

  fun sendChatMessage(text: String, isSpoiler: Boolean = false) =
    sendChatReply(text = text, isSpoiler = isSpoiler, replyTo = null)

  fun sendChatReply(
    text: String,
    isSpoiler: Boolean = false,
    replyTo: ChatMessage? = null,
    sceneTimestampMs: Long? = null,
    effect: MessageEffect = MessageEffect.NONE,
  ) {
    val rawTrimmed = text.trim().take(280)
    if (rawTrimmed.isEmpty()) return
    // Immediately cancel typing indicator on send
    setTypingPresence(false)
    val payload = SpoilerChatCodec.wrap(rawTrimmed, isSpoiler)
    val id = UUID.randomUUID().toString().take(8)
    val replyId = replyTo?.id?.takeIf { it.isNotBlank() }
    val replySender = replyTo?.let { if (it.isMine) displayName.value else it.senderName }?.take(40)
    val replySnippet = replyTo?.let {
      val clean = if (SpoilerChatCodec.isSpoiler(it.text)) "Spoiler message" else it.text
      clean.trim().take(com.example.sync.SyncJson.MAX_REPLY_TEXT_LEN)
    }
    val safeSceneTs = sceneTimestampMs?.coerceAtLeast(0L)
    val msg = ChatMessage(
      id = id,
      senderId = selfSenderId,
      senderName = displayName.value,
      text = payload,
      timestampMs = System.currentTimeMillis(),
      isMine = true,
      replyToMsgId = replyId,
      replyToSender = replySender,
      replyToText = replySnippet,
      sceneTimestampMs = safeSceneTs,
      effect = effect,
    )
    appendChat(msg)
    if (effect == MessageEffect.CINEMA_FLOAT) showCinemaFloat(msg)
    recordHighlightSpark()
    emitEvent(
      SyncEventType.CHAT,
      text = payload,
      messageId = id,
      replyToMsgId = replyId,
      replyToSender = replySender,
      replyToText = replySnippet,
      sceneTimestampMs = safeSceneTs,
      effectName = effect.name,
    )
  }

  fun sendSceneBookmarkMessage() {
    val posMs = currentPlaybackPositionMs().coerceAtLeast(0L)
    sendChatReply(
      text = "Check out this scene",
      isSpoiler = false,
      replyTo = null,
      sceneTimestampMs = posMs,
    )
  }

  fun jumpToSceneTimestamp(targetMs: Long) {
    if (!canControlPlayback()) {
      showTransientStatusPill("Host controls playback")
      return
    }
    val safeMs = targetMs.coerceAtLeast(0L)
    seekTo(safeMs)
    showTransientStatusPill("Jumped to scene ⚡")
  }

  fun toggleChatReaction(msgId: String, emoji: String) {
    if (msgId.isBlank() || emoji.isBlank()) return
    val current = _chatMessages.value.firstOrNull { it.id == msgId } ?: return
    val nextEmoji = ChatReactionReducer.toggleSelfReaction(current.reactions, selfSenderId, emoji)
    _chatMessages.update { list ->
      ChatReactionReducer.applyReaction(list, msgId, selfSenderId, nextEmoji)
    }
    CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
    emitEvent(
      SyncEventType.CHAT_REACT,
      messageId = msgId,
      sentAtMs = System.currentTimeMillis(),
      reactionEmoji = nextEmoji,
    )
  }

  fun getCurrentPlaybackPositionMs(): Long = currentPlaybackPositionMs().coerceAtLeast(0L)

  fun dismissCinemaFloat() {
    cinemaFloatJob?.cancel()
    _cinemaFloatMessage.value = null
  }

  private fun showCinemaFloat(msg: ChatMessage) {
    cinemaFloatJob?.cancel()
    _cinemaFloatMessage.value = msg
    cinemaFloatJob = viewModelScope.launch {
      delay(4_000L)
      if (_cinemaFloatMessage.value?.id == msg.id) {
        _cinemaFloatMessage.value = null
      }
    }
  }

  private fun triggerSyncPulseOverlay(withHaptic: Boolean = true) {
    syncPulseJob?.cancel()
    _syncPulseActive.value = true
    if (withHaptic) CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
    syncPulseJob = viewModelScope.launch {
      delay(5_000L)
      _syncPulseActive.value = false
    }
  }

  fun editChatMessage(msgId: String, newText: String) {
    val clean = newText.trim().take(280)
    if (msgId.isBlank() || clean.isEmpty()) return
    _chatMessages.update { list -> ProChatReducer.applyEdit(list, msgId, clean) }
    emitEvent(
      SyncEventType.CHAT_EDIT,
      messageId = msgId,
      text = ProChatWireCodec.encodeEditPayload(msgId, clean),
    )
  }

  fun unsendChatMessage(msgId: String) {
    if (msgId.isBlank()) return
    _chatMessages.update { list -> ProChatReducer.applyUnsend(list, msgId) }
    if (_pinnedMessageId.value == msgId) _pinnedMessageId.value = null
    if (_cinemaFloatMessage.value?.id == msgId) dismissCinemaFloat()
    emitEvent(SyncEventType.CHAT_UNSEND, messageId = msgId)
  }

  fun pinChatMessage(msgId: String?) {
    val clean = msgId?.takeIf { it.isNotBlank() }
    _pinnedMessageId.value = clean
    emitEvent(SyncEventType.CHAT_PIN, messageId = clean.orEmpty())
  }

  fun sendDoodleSticker(base64: String) {
    val clean = base64.trim()
    if (!ProChatWireCodec.isValidDoodleBase64(clean)) return
    val id = UUID.randomUUID().toString().take(8)
    val msg = ChatMessage(
      id = id,
      senderId = selfSenderId,
      senderName = displayName.value,
      text = "🎨 Neon Doodle",
      timestampMs = System.currentTimeMillis(),
      isMine = true,
      doodleBase64 = clean,
    )
    appendChat(msg)
    recordHighlightSpark()
    emitEvent(SyncEventType.DOODLE_STICKER, messageId = id, text = clean)
  }

  fun setUserMood(mood: LiveMood?) {
    _myMood.value = mood
    emitEvent(SyncEventType.USER_MOOD, text = ProChatWireCodec.encodeUserMood(mood))
  }

  fun sendSyncPulse() {
    triggerSyncPulseOverlay(withHaptic = true)
    emitEvent(SyncEventType.SYNC_PULSE)
    showTransientStatusPill("💞 Sync Pulse sent!")
  }

  fun triggerCinemaFx(fxType: CinemaFxType) {
    val now = System.currentTimeMillis()
    if (!cinemaFxCooldownGuard.canTrigger(nowMs = now, isFxActive = _activeCinemaFx.value != null)) {
      val waitSec = ((cinemaFxCooldownGuard.remainingCooldownMs(now) + 999L) / 1000L).coerceAtLeast(1L)
      showTransientStatusPill("FX cooldown: ${waitSec}s")
      return
    }
    val fxId = UUID.randomUUID().toString().take(10)
    val fx = CinemaFxProtocol.buildLocalFx(
      fxId = fxId,
      fxType = fxType,
      senderId = selfSenderId,
      nowMs = now,
    )
    startCinemaFx(fx, nowMs = now)
    val s = _activeSession.value
    if (s != null && !s.isSolo) {
      transport.sendEvent(
        CinemaFxProtocol.toSyncEvent(
          fx = fx,
          senderName = displayName.value,
          isHost = s.isHost,
        ),
      )
    }
  }

  fun clearActiveCinemaFx(fxId: String? = null) {
    val current = _activeCinemaFx.value ?: return
    if (fxId != null && current.fxId != fxId) return
    cinemaFxExpiryJob?.cancel()
    cinemaFxExpiryJob = null
    _activeCinemaFx.value = null
  }

  private fun startCinemaFx(fx: ActiveCinemaFx, nowMs: Long) {
    cinemaFxCooldownGuard.markTriggered(nowMs)
    _fxCooldownUntilMs.value = cinemaFxCooldownGuard.cooldownUntilMs()
    cinemaFxExpiryJob?.cancel()
    _activeCinemaFx.value = fx
    val leadDelay = (fx.executeAtMs - nowMs).coerceIn(0L, 450L)
    cinemaFxExpiryJob = viewModelScope.launch {
      delay(leadDelay + fx.durationMs + 250L)
      if (_activeCinemaFx.value?.fxId == fx.fxId) {
        _activeCinemaFx.value = null
      }
    }
  }

  fun handleQuickProChip(chip: ProQuickChip) {
    when (chip.actionId) {
      "REWIND_10" -> {
        if (canControlPlayback()) {
          seekDelta(-10_000L)
          showTransientStatusPill("⏪ Rewound 10s")
        } else {
          showTransientStatusPill("Host controls playback")
        }
      }
      "PAUSE_1M" -> {
        if (canControlPlayback()) {
          if (_isPlaying.value) applyLocalPause(emitToPartner = true, posMs = currentPlaybackPositionMs())
          showTransientStatusPill("⏸️ Paused 1 min")
          sendChatReply(text = "⏸️ Pause 1 min", isSpoiler = false, effect = MessageEffect.CINEMA_FLOAT)
        } else {
          showTransientStatusPill("Host controls playback")
        }
      }
      "PLOT_TWIST" -> sendChatReply(text = "😱 Plot Twist!", effect = MessageEffect.SHOUT)
      "BEST_SCENE" -> sendChatReply(text = "🔥 Best Scene", effect = MessageEffect.CINEMA_FLOAT)
      "DYING" -> sendChatReply(text = "🤣 Dying", effect = MessageEffect.SHOUT)
    }
  }

  private fun newEventId(): String = UUID.randomUUID().toString().take(12)

  fun sendReaction(emoji: String) {
    val now = System.currentTimeMillis()
    val comboStreak = reactionComboTracker.registerTap(emoji, now)
    _sessionReactionsCount.update { it + 1 }
    spawnReactionBurst(emoji, comboStreak)
    recordHighlightSpark()
    comboDetector.onReaction(emoji, isMine = true, nowMs = now)?.let {
      triggerComboCelebration(it)
    }
    CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
    emitEvent(
      SyncEventType.REACTION,
      text = emoji,
      note = ReactionComboTracker.encodeComboNote(comboStreak),
    )
  }

  fun runClockCalibrationBurst() {
    val session = _activeSession.value ?: return
    if (session.isSolo || !isAppInForeground) return
    calibrationJob?.cancel()
    calibrationJob = viewModelScope.launch(Dispatchers.Default) {
      repeat(FlagshipSyncEngine.NTP_BURST_COUNT) {
        if (!isActive || !isAppInForeground) return@launch
        val seq = ++pingSeq
        val t1 = System.currentTimeMillis()
        synchronized(pingSendTimes) { recordPingSent(pingSendTimes, seq, t1) }
        emitEvent(SyncEventType.CLOCK_PING, pingSeq = seq, pingOrigMs = t1, sentAtMs = t1)
        delay(FlagshipSyncEngine.NTP_BURST_SPACING_MS)
      }
    }
  }

  fun onYouTubeReady() {
    _youtubeErrorInfo.value = null
    ytHandle.requestPoll()
    val targetMs = pendingSeekOnReadyMs
    val shouldPlay = pendingPlayOnReady
    pendingSeekOnReadyMs = 0L
    pendingPlayOnReady = false
    if (targetMs > 0L) {
      val elapsedSinceHost = if (shouldPlay && lastHostSentAtMs > 0L) {
        (System.currentTimeMillis() - lastHostSentAtMs).coerceIn(0L, 15_000L)
      } else {
        0L
      }
      val compensatedMs = (targetMs + elapsedSinceHost).coerceAtLeast(0L)
      presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, System.currentTimeMillis())
      smartSyncBrain.markYouTubeSeek(System.currentTimeMillis())
      ytHandle.seekTo(compensatedMs, shouldPlay = shouldPlay, durationMs = _ytDurationMs.value)
      _ytPositionMs.value = compensatedMs
      if (shouldPlay) {
        _isPlaying.value = true
        scheduleYouTubeStuckRecoveryCheck()
      }
    } else if (shouldPlay) {
      presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, System.currentTimeMillis())
      ytHandle.play()
      _isPlaying.value = true
      scheduleYouTubeStuckRecoveryCheck()
    }
    emitMediaMeta()
  }

  fun onYouTubeStateChanged(stateCode: Int, playing: Boolean, buffering: Boolean, posMs: Long, durMs: Long) {
    // NEVER broadcast PLAY / PAUSE / SEEK from player callbacks (kills ping-pong loops!).
    val now = System.currentTimeMillis()
    val inRemoteSeekGuard = ytHandle.isWithinRemoteSeekGuard(now)
    if (!(inRemoteSeekGuard && ytHandle.lastRemoteSeekTargetMs >= 0L && abs(posMs - ytHandle.lastRemoteSeekTargetMs) > 3_000L)) {
      _ytPositionMs.value = posMs
    }
    if (durMs > 0L) {
      _ytDurationMs.value = durMs
      updateLocalDuration(durMs)
    }
    _isBuffering.value = buffering
    if (stateCode == 1) {
      _youtubeErrorInfo.value = null
      cancelBufferingHint()
      cancelYouTubeStuckRecovery()
      if (!inRemoteSeekGuard && !flagshipSync.isLocalBroadcastSuppressed(now)) {
        handleLocalBufferingChanged(isBuffering = false, posMs = _ytPositionMs.value)
      }
    } else if (buffering) {
      scheduleBufferingHint("Buffering…")
      if (_isPlaying.value) scheduleYouTubeStuckRecoveryCheck()
      if (!inRemoteSeekGuard && !flagshipSync.isLocalBroadcastSuppressed(now) && _isPlaying.value) {
        handleLocalBufferingChanged(isBuffering = true, posMs = _ytPositionMs.value)
      }
    } else if (stateCode == -1 && _isPlaying.value) {
      scheduleYouTubeStuckRecoveryCheck()
    } else {
      cancelBufferingHint()
    }
    if (!suppressLocalBroadcast && !presenceTracker.isLocalEventSuppressed(now) && !inRemoteSeekGuard && stateCode in listOf(1, 2, 0)) {
      _isPlaying.value = playing
      if (!playing) cancelYouTubeStuckRecovery()
    }
    if (stateCode == 0 && _activeSession.value?.isHost == true && _sharedQueue.value.isNotEmpty()) {
      playNextFromSharedQueue()
    }
  }

  fun onTapToResumeYouTube() {
    _ytShowTapToResume.value = false
    ytStuckNudgedForCurrentStall = false
    applyLocalPlay(emitToPartner = false)
  }

  private fun scheduleYouTubeStuckRecoveryCheck() {
    if (ytStuckRecoverJob?.isActive == true) return
    ytStuckRecoverJob = viewModelScope.launch {
      delay(10_000L)
      if (_activeSession.value?.watchMode == WatchMode.YOUTUBE && _isPlaying.value) {
        if (!ytStuckNudgedForCurrentStall) {
          ytStuckNudgedForCurrentStall = true
          ytHandle.play()
          _ytShowTapToResume.value = true
        } else {
          _ytShowTapToResume.value = true
        }
      }
    }
  }

  private fun cancelYouTubeStuckRecovery() {
    ytStuckRecoverJob?.cancel()
    ytStuckRecoverJob = null
    ytStuckNudgedForCurrentStall = false
    _ytShowTapToResume.value = false
  }

  fun onYouTubeError(code: Int) {
    val info = SmartMediaBrain.mapYouTubeError(code)
    _youtubeErrorInfo.value = info
    showTransientStatusPill(info.title)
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
      title = s.mediaTitle,
      modeLabel = s.watchMode.label,
      lanHostIp = lanIp,
    )
  }

  fun currentPositionForUi(): Long = currentPlaybackPositionMs()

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
    (getApplication<Application>() as? CineSyncApplication)?.onMemoryTrimListener = null
    leaveRoom()
    super.onCleared()
  }

  /** Zero-history privacy mode: never save watch history or resume positions. */
  private fun saveWatchHistorySnapshot() = Unit

  private fun prepareMediaPlayer(session: RoomSession, forceSlowNet: Boolean? = null) {
    releaseExoPlayer()
    if (session.watchMode == WatchMode.YOUTUBE) return
    if (session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) return

    val useLan = session.mediaRef.startsWith("cinesync-lan://")
    val player = CineSyncExoFactory.create(
      context = getApplication(),
      slowNetAntiBuffer = forceSlowNet ?: slowNetAntiBuffer.value,
      useLanDataSource = useLan,
      streamHeaders = activeStreamHeaders,
      userAgent = activeStreamUserAgent,
    )
    player.addListener(object : Player.Listener {
      override fun onTracksChanged(tracks: Tracks) {
        refreshTrackLists(tracks)
      }

      override fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (audioPreset.value != CinemaAudioPreset.ORIGINAL) {
          audioFx.applyPreset(audioSessionId, audioPreset.value)
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val buffering = playbackState == Player.STATE_BUFFERING
        _isBuffering.value = buffering
        if (playbackState == Player.STATE_READY) {
          val dur = player.duration.coerceAtLeast(0L)
          if (dur > 0L) updateLocalDuration(dur)
          if (pendingSeekOnReadyMs > 0L) {
            player.seekTo(pendingSeekOnReadyMs)
            pendingSeekOnReadyMs = 0L
          }
          if (audioPreset.value != CinemaAudioPreset.ORIGINAL) {
            audioFx.applyPreset(player.audioSessionId, audioPreset.value)
          }
        }
        if (playbackState == Player.STATE_ENDED) {
          if (_sleepTimerState.value.mode == SleepTimerMode.END_OF_EPISODE) {
            pauseForSleepTimer()
          } else if (queueEngine.hasNext) {
            startNextEpisodeCountdown()
          } else {
            _dialogs.update { it.copy(showRatingSheet = true) }
          }
        }
        if (buffering) {
          scheduleBufferingHint("Buffering…")
          val nowMs = System.currentTimeMillis()
          if (_isPlaying.value && !suppressLocalBroadcast && !flagshipSync.isLocalBroadcastSuppressed(nowMs)) {
            handleLocalBufferingChanged(isBuffering = true, posMs = player.currentPosition.coerceAtLeast(0L))
          }
          val fallbackUrl = _activeSession.value?.fallbackSourcePageUrl.orEmpty()
          if (fallbackUrl.isNotBlank() && exoBufferFallbackJob?.isActive != true) {
            exoBufferFallbackJob = viewModelScope.launch(Dispatchers.Default) {
              delay(PlaybackSourceRouter.BUFFER_FALLBACK_TIMEOUT_MS)
              if (_isBuffering.value && isAppInForeground &&
                PlaybackSourceRouter.shouldAutoFallbackOnBufferTimeout(
                  isBuffering = true,
                  bufferingElapsedMs = PlaybackSourceRouter.BUFFER_FALLBACK_TIMEOUT_MS,
                  fallbackWebPageUrl = _activeSession.value?.fallbackSourcePageUrl.orEmpty(),
                )
              ) {
                withContext(Dispatchers.Main) {
                  fallbackStreamToWebPage("Stream stalled — switched to Web Player")
                }
              }
            }
          }
        } else {
          exoBufferFallbackJob?.cancel()
          exoBufferFallbackJob = null
          cancelBufferingHint()
          if (playbackState == Player.STATE_READY) {
            handleLocalBufferingChanged(isBuffering = false, posMs = player.currentPosition.coerceAtLeast(0L))
          }
        }
      }

      override fun onIsPlayingChanged(playing: Boolean) {
        _isPlaying.value = playing
      }

      override fun onPlayerError(error: PlaybackException) {
        Log.e(TAG, "ExoPlayer error (${error.errorCode}): ${error.message}")
        val fallbackUrl = _activeSession.value?.fallbackSourcePageUrl.orEmpty()
        if (PlaybackSourceRouter.shouldFallbackToWebPage(error.errorCode, fallbackUrl)) {
          fallbackStreamToWebPage("Direct stream blocked — switched to Web Player")
          return
        }
        showTransientStatusPill("Playback error: ${error.errorCodeName}")
      }
    })

    val subConfig = SubtitleConfig(
      enabled = _subtitleStyle.value.enabled,
      sizeSp = _subtitleStyle.value.sizeSp,
      delayMs = _subtitleStyle.value.delayMs,
      externalUri = _subtitleStyle.value.externalUri,
      externalName = _subtitleStyle.value.externalName,
    )
    val mediaItem = CineSyncExoFactory.buildMediaItem(session.watchMode, session.mediaRef, subConfig)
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
    val subConfig = SubtitleConfig(
      enabled = _subtitleStyle.value.enabled,
      sizeSp = _subtitleStyle.value.sizeSp,
      delayMs = _subtitleStyle.value.delayMs,
      externalUri = _subtitleStyle.value.externalUri,
      externalName = _subtitleStyle.value.externalName,
    )
    val mediaItem = CineSyncExoFactory.buildMediaItem(session.watchMode, session.mediaRef, subConfig) ?: return
    player.setMediaItem(mediaItem)
    player.prepare()
    player.seekTo(savedPos)
    player.playWhenReady = wasPlaying
  }

  private fun releaseExoPlayer() {
    exoBufferFallbackJob?.cancel()
    exoBufferFallbackJob = null
    audioFx.release()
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
      _showDurationMismatchSlider.value = SmartSyncBrain.shouldShowMismatchSlider(
        durMs,
        _syncMetrics.value.partnerDurationMs,
      )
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
    return when {
      s.watchMode == WatchMode.YOUTUBE || s.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC -> _ytPositionMs.value
      s.watchMode == WatchMode.WEB_PAGE -> webPagePositionMs
      else -> exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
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

  private fun executePlayNow() {
    val s = _activeSession.value ?: return
    _partnerStatusPill.value = ""
    _ytShowTapToResume.value = false
    if (s.watchMode == WatchMode.YOUTUBE) {
      ytHandle.play()
      scheduleYouTubeStuckRecoveryCheck()
    } else if (s.watchMode == WatchMode.WEB_PAGE) {
      webPageHandle.playVideo()
    } else if (s.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
      webrtcHandle.play()
    } else {
      exoPlayer?.playWhenReady = true
      exoPlayer?.play()
    }
    _isPlaying.value = true
  }

  private fun applyLocalPlay(
    emitToPartner: Boolean,
    posMs: Long = currentPlaybackPositionMs(),
    remoteExecuteAtMs: Long = 0L,
  ) {
    val s = _activeSession.value ?: return
    scheduledPlayJob?.cancel()
    val now = System.currentTimeMillis()

    if (emitToPartner && !s.isSolo) {
      smartSyncBrain.markUserAction(now)
      initiateReadyBarrier(posMs)
      return
    }

    suppressLocalBroadcast = !emitToPartner
    val waitMs = if (remoteExecuteAtMs > 0L) {
      (remoteExecuteAtMs - syncController.syncedNow(now)).coerceIn(0L, SmartSyncBrain.MAX_EXECUTE_LEAD_MS)
    } else {
      0L
    }
    if (waitMs > 15L) {
      _isPlaying.value = true
      scheduledPlayJob = viewModelScope.launch(Dispatchers.Default) {
        delay(waitMs)
        withContext(Dispatchers.Main) {
          executePlayNow()
          suppressLocalBroadcast = false
        }
      }
    } else {
      executePlayNow()
      suppressLocalBroadcast = false
    }
  }

  private fun applyExoSeekParameters(exact: Boolean) {
    exoPlayer?.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
  }

  private fun applyPauseAndLockAt(exactPosMs: Long, forceSnap: Boolean = false) {
    val s = _activeSession.value ?: return
    val safeTarget = exactPosMs.coerceAtLeast(0L)
    val localPos = currentPlaybackPositionMs()
    val shouldSnap = forceSnap || flagshipSync.shouldSnapOnPause(localPos, safeTarget)
    cancelYouTubeStuckRecovery()
    when {
      s.watchMode == WatchMode.YOUTUBE -> {
        ytHandle.pauseAndLock(safeTarget)
        if (shouldSnap) _ytPositionMs.value = safeTarget
      }
      s.watchMode == WatchMode.WEB_PAGE -> {
        webPageHandle.pauseAndLockVideo(safeTarget)
        if (shouldSnap) webPagePositionMs = safeTarget
      }
      s.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC -> {
        if (shouldSnap) webrtcHandle.seekTo(safeTarget)
        webrtcHandle.pause()
      }
      else -> {
        if (shouldSnap) {
          applyExoSeekParameters(exact = true)
          exoPlayer?.seekTo(safeTarget)
        }
        exoPlayer?.pause()
      }
    }
    _isPlaying.value = false
  }

  private fun applyLocalPause(emitToPartner: Boolean, posMs: Long = currentPlaybackPositionMs()) {
    val s = _activeSession.value ?: return
    scheduledPlayJob?.cancel()
    goPlayJob?.cancel()
    suppressLocalBroadcast = !emitToPartner
    cancelYouTubeStuckRecovery()
    if (s.watchMode == WatchMode.YOUTUBE) {
      ytHandle.pauseAndLock(posMs.coerceAtLeast(0L))
    } else if (s.watchMode == WatchMode.WEB_PAGE) {
      webPageHandle.pauseAndLockVideo(posMs.coerceAtLeast(0L))
    } else if (s.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
      webrtcHandle.pause()
    } else {
      exoPlayer?.pause()
    }
    _isPlaying.value = false
    if (emitToPartner && !s.isSolo) {
      val now = System.currentTimeMillis()
      val stamp = flagshipSync.nextActionStamp(bumpEpoch = true)
      smartSyncBrain.markUserAction(now)
      flagshipSync.suppressLocalBroadcastFor(now)
      presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
      emitEvent(
        SyncEventType.SYNC_PAUSE,
        sentAtMs = flagshipSync.syncedNowMs(now),
        positionMs = posMs.coerceAtLeast(0L),
        isPlaying = false,
        messageId = newEventId(),
        seq = presenceTracker.nextSeq(),
        syncEpoch = stamp.syncEpoch,
        actionSeq = stamp.actionSeq,
        originPeerId = selfSenderId,
      )
      emitSyncState(positionMs = posMs, isPlaying = false, seq = presenceTracker.nextSeq(), sentAtMs = flagshipSync.syncedNowMs(now))
    }
    suppressLocalBroadcast = false
  }

  private fun applyLocalSeek(targetMs: Long, emitToPartner: Boolean, exact: Boolean = false) {
    val s = _activeSession.value ?: return
    scheduledPlayJob?.cancel()
    val safeTarget = targetMs.coerceAtLeast(0L)
    val now = System.currentTimeMillis()
    val playing = _isPlaying.value
    suppressLocalBroadcast = !emitToPartner
    sameSceneSync.markSeekExecuted(now)
    if (!emitToPartner) {
      flagshipSync.suppressLocalBroadcastFor(now)
    }
    if (s.watchMode == WatchMode.YOUTUBE) {
      smartSyncBrain.markYouTubeSeek(now)
      ytHandle.seekTo(
        positionMs = safeTarget,
        shouldPlay = playing,
        durationMs = _ytDurationMs.value,
        isRemoteSeek = !emitToPartner,
      )
      _ytPositionMs.value = safeTarget
    } else if (s.watchMode == WatchMode.WEB_PAGE) {
      webPageHandle.seekVideoTo(safeTarget)
      webPagePositionMs = safeTarget
    } else if (s.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
      webrtcHandle.seekTo(safeTarget)
      _ytPositionMs.value = safeTarget
    } else {
      applyExoSeekParameters(exact = exact)
      exoPlayer?.seekTo(safeTarget)
    }
    if (emitToPartner && !s.isSolo) {
      smartSyncBrain.markUserAction(now)
      flagshipSync.suppressLocalBroadcastFor(now)
      presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
      val epoch = flagshipSync.nextEpoch()
      if (playing) {
        initiateReadyBarrier(safeTarget)
      } else {
        emitEvent(
          SyncEventType.SEEK,
          sentAtMs = flagshipSync.syncedNowMs(now),
          positionMs = safeTarget,
          isPlaying = false,
          messageId = newEventId(),
          seq = presenceTracker.nextSeq(),
          syncEpoch = epoch,
        )
        emitSyncState(positionMs = safeTarget, isPlaying = false, seq = presenceTracker.nextSeq(), sentAtMs = flagshipSync.syncedNowMs(now))
      }
    }
    suppressLocalBroadcast = false
  }

  private fun applyPlaybackSpeed(speed: Float) {
    val s = _activeSession.value ?: return
    val clamped = speed.coerceIn(FlagshipSyncEngine.MICRO_SLOW_DOWN_RATE, FlagshipSyncEngine.MICRO_CATCH_UP_RATE)
    when (s.watchMode) {
      WatchMode.YOUTUBE -> ytHandle.setPlaybackRate(clamped)
      WatchMode.WEB_PAGE -> webPageHandle.setPlaybackRate(clamped)
      else -> exoPlayer?.playbackParameters = PlaybackParameters(clamped, /* pitch = */ 1.0f)
    }
    _syncMetrics.update { it.copy(appliedSpeed = clamped) }
  }

  private fun emitSyncState(
    positionMs: Long,
    isPlaying: Boolean,
    seq: Long = presenceTracker.nextSeq(),
    sentAtMs: Long = System.currentTimeMillis(),
  ) {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    emitEvent(
      type = SyncEventType.SYNC_STATE,
      sentAtMs = sentAtMs,
      positionMs = positionMs.coerceAtLeast(0L),
      durationMs = currentDurationMs(),
      isPlaying = isPlaying,
      mediaRef = if (s.watchMode == WatchMode.LOCAL) "" else s.mediaRef,
      messageId = newEventId(),
      seq = seq,
      playbackRate = _syncMetrics.value.appliedSpeed,
    )
  }

  private fun maybeBroadcastBufferingBarrier(isBuffering: Boolean, posMs: Long) {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    if (lastLocalBufferingBroadcast == isBuffering) return
    lastLocalBufferingBroadcast = isBuffering
    emitEvent(
      type = SyncEventType.BUFFERING,
      sentAtMs = System.currentTimeMillis(),
      positionMs = posMs.coerceAtLeast(0L),
      isPlaying = !isBuffering && _isPlaying.value,
      isBuffering = isBuffering,
      messageId = newEventId(),
      seq = presenceTracker.nextSeq(),
    )
  }

  private fun initiateReadyBarrier(targetPosMs: Long) {
    val s = _activeSession.value ?: return
    if (s.isSolo) {
      executePlayNow()
      return
    }
    val now = System.currentTimeMillis()
    val safeTarget = targetPosMs.coerceAtLeast(0L)
    val epoch = flagshipSync.nextEpoch()
    flagshipSync.suppressLocalBroadcastFor(now)
    presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
    prepareFailsafeJob?.cancel()
    goPlayJob?.cancel()
    activePeerIds.add(selfSenderId)
    val mediaRef = if (s.watchMode == WatchMode.LOCAL) "" else s.mediaRef
    flagshipSync.beginPrepare(epoch, safeTarget, mediaRef, now)
    flagshipSync.recordPeerReady(epoch, selfSenderId)
    applyPauseAndLockAt(safeTarget, forceSnap = true)
    _syncStatusBadge.value = "Syncing..."

    val actionSeq = flagshipSync.nextActionSeq(epoch)
    emitEvent(
      type = SyncEventType.SYNC_PREPARE,
      sentAtMs = flagshipSync.syncedNowMs(now),
      positionMs = safeTarget,
      isPlaying = false,
      mediaRef = mediaRef,
      messageId = newEventId(),
      seq = presenceTracker.nextSeq(),
      syncEpoch = epoch,
      actionSeq = actionSeq,
      originPeerId = selfSenderId,
    )

    // Failsafe timeout: 3000ms
    prepareFailsafeJob = viewModelScope.launch(Dispatchers.Default) {
      delay(FlagshipSyncEngine.PREPARE_FAILSAFE_TIMEOUT_MS)
      if (flagshipSync.prepareState?.epoch == epoch) {
        withContext(Dispatchers.Main) {
          broadcastSyncGo(epoch, safeTarget)
        }
      }
    }
  }

  private fun broadcastSyncGo(epoch: Long, exactPosMs: Long) {
    val active = flagshipSync.prepareState ?: return
    if (active.epoch != epoch) return
    prepareFailsafeJob?.cancel()
    prepareFailsafeJob = null
    val now = System.currentTimeMillis()
    val go = flagshipSync.completePrepareAndBuildGo(exactPosMs, now) ?: return
    val actionSeq = flagshipSync.nextActionSeq(go.epoch)
    flagshipSync.suppressLocalBroadcastFor(now)
    emitEvent(
      type = SyncEventType.SYNC_GO,
      sentAtMs = flagshipSync.syncedNowMs(now),
      positionMs = go.exactPosMs,
      isPlaying = true,
      executeAtMs = go.executeAtSyncedMs,
      messageId = newEventId(),
      seq = presenceTracker.nextSeq(),
      syncEpoch = go.epoch,
      actionSeq = actionSeq,
      originPeerId = selfSenderId,
    )
    scheduleGoPlay(go.exactPosMs, go.executeAtSyncedMs)
  }

  private fun scheduleGoPlay(exactPosMs: Long, executeAtSyncedMs: Long) {
    goPlayJob?.cancel()
    postGoVerifyJob?.cancel()
    val s = _activeSession.value ?: return
    val now = System.currentTimeMillis()
    val safeTarget = exactPosMs.coerceAtLeast(0L)
    val delayMs = flagshipSync.computeGoDelayMs(executeAtSyncedMs, now)
    flagshipSync.suppressLocalBroadcastFor(now)

    // In-JS precision scheduled start for YouTube & WEB_PAGE (performance.now() + setTimeout)
    if (s.watchMode == WatchMode.YOUTUBE) {
      _ytPositionMs.value = safeTarget
      ytHandle.playAt(safeTarget, delayMs)
      _isPlaying.value = true
      lastHostPosMs = safeTarget
      lastHostSentAtMs = executeAtSyncedMs
      lastHostPlaying = true
      _syncStatusBadge.value = "Synced"
    } else if (s.watchMode == WatchMode.WEB_PAGE) {
      webPagePositionMs = safeTarget
      webPageHandle.playVideoAt(safeTarget, delayMs)
      _isPlaying.value = true
      lastHostPosMs = safeTarget
      lastHostSentAtMs = executeAtSyncedMs
      lastHostPlaying = true
      _syncStatusBadge.value = "Synced"
    } else {
      if (flagshipSync.shouldSnapOnPause(currentPlaybackPositionMs(), safeTarget)) {
        if (s.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
          webrtcHandle.seekTo(safeTarget)
          _ytPositionMs.value = safeTarget
        } else {
          applyExoSeekParameters(exact = true)
          exoPlayer?.seekTo(safeTarget)
        }
      }
      goPlayJob = viewModelScope.launch(Dispatchers.Default) {
        if (delayMs > 0L) delay(delayMs)
        withContext(Dispatchers.Main) {
          if (_activeSession.value == null) return@withContext
          lastHostPosMs = safeTarget
          lastHostSentAtMs = flagshipSync.syncedNowMs(System.currentTimeMillis())
          lastHostPlaying = true
          executePlayNow()
          _syncStatusBadge.value = "Synced"
        }
      }
    }

    // Automatic post-start drift verification check 1500ms after SYNC_GO
    postGoVerifyJob = viewModelScope.launch(Dispatchers.Default) {
      delay(delayMs + FlagshipSyncEngine.POST_GO_VERIFY_DELAY_MS)
      withContext(Dispatchers.Main) {
        if (_activeSession.value != null && _isPlaying.value) {
          evaluateAndApplySameSceneDrift(System.currentTimeMillis())
        }
      }
    }
  }

  private fun handleLocalBufferingChanged(isBuffering: Boolean, posMs: Long) {
    val s = _activeSession.value ?: return
    if (s.isSolo || !isAppInForeground) return
    val now = System.currentTimeMillis()
    if (isBuffering) {
      if (partnerBufferHoldActive || localBufferHoldActive || flagshipSync.isLocalBroadcastSuppressed(now)) return
      if (!_isPlaying.value) return
      val capturedPos = posMs.coerceAtLeast(0L)
      localBufferDebounceJob?.cancel()
      localBufferDebounceJob = viewModelScope.launch(Dispatchers.Default) {
        delay(FlagshipSyncEngine.BUFFER_DEBOUNCE_MS)
        if (!_isBuffering.value || partnerBufferHoldActive || localBufferHoldActive || !isAppInForeground) return@launch
        if (flagshipSync.isLocalBroadcastSuppressed(System.currentTimeMillis())) return@launch
        localBufferHoldActive = true
        localBufferHoldPosMs = capturedPos
        val epoch = flagshipSync.nextEpoch()
        val sentNow = System.currentTimeMillis()
        emitEvent(
          type = SyncEventType.SYNC_BUFFER_HOLD,
          sentAtMs = flagshipSync.syncedNowMs(sentNow),
          positionMs = capturedPos,
          isPlaying = false,
          isBuffering = true,
          messageId = newEventId(),
          seq = presenceTracker.nextSeq(),
          syncEpoch = epoch,
        )
        withContext(Dispatchers.Main) {
          _syncStatusBadge.value = "Syncing..."
        }
      }
    } else {
      localBufferDebounceJob?.cancel()
      localBufferDebounceJob = null
      if (localBufferHoldActive) {
        localBufferHoldActive = false
        val resumePos = localBufferHoldPosMs.coerceAtLeast(0L)
        val epoch = flagshipSync.nextEpoch()
        val sentNow = System.currentTimeMillis()
        emitEvent(
          type = SyncEventType.SYNC_BUFFER_HOLD,
          sentAtMs = flagshipSync.syncedNowMs(sentNow),
          positionMs = resumePos,
          isPlaying = false,
          isBuffering = false,
          messageId = newEventId(),
          seq = presenceTracker.nextSeq(),
          syncEpoch = epoch,
        )
        initiateReadyBarrier(resumePos)
      }
    }
  }

  fun onWebPageVideoSyncEvent(event: String, posMs: Long) {
    if (posMs >= 0L) webPagePositionMs = posMs
    val now = System.currentTimeMillis()
    when (event) {
      "stall", "waiting" -> {
        lastWebPageVideoBuffering = true
        _isBuffering.value = true
        if (!flagshipSync.isLocalBroadcastSuppressed(now) &&
          !webSyncGuard.isRemoteEchoSuppressed(now) &&
          _isPlaying.value
        ) {
          handleLocalBufferingChanged(isBuffering = true, posMs = webPagePositionMs)
        }
      }
      "stall_recovered", "playing" -> {
        lastWebPageVideoBuffering = false
        _isBuffering.value = false
        handleLocalBufferingChanged(isBuffering = false, posMs = webPagePositionMs)
      }
      "time" -> {
        if (posMs >= 0L) webPagePositionMs = posMs
      }
      "seeked" -> {
        if (!suppressLocalBroadcast &&
          !flagshipSync.isLocalBroadcastSuppressed(now) &&
          !webSyncGuard.isRemoteEchoSuppressed(now) &&
          canControlPlayback()
        ) {
          applyLocalSeek(posMs, emitToPartner = true)
        }
      }
      "play" -> {
        if (!suppressLocalBroadcast &&
          !flagshipSync.isLocalBroadcastSuppressed(now) &&
          !webSyncGuard.shouldSuppressAutomatedStateToggle(now)
        ) {
          _isPlaying.value = true
          if (canControlPlayback()) initiateReadyBarrier(webPagePositionMs)
        }
      }
      "pause" -> {
        if (!suppressLocalBroadcast &&
          !flagshipSync.isLocalBroadcastSuppressed(now) &&
          !webSyncGuard.shouldSuppressAutomatedStateToggle(now)
        ) {
          _isPlaying.value = false
          if (canControlPlayback()) applyLocalPause(emitToPartner = true, posMs = webPagePositionMs)
        }
      }
    }
  }

  private fun clearPartnerBufferingBarrier(resumeAtPosMs: Long? = null) {
    bufferBarrierTimeoutJob?.cancel()
    bufferBarrierTimeoutJob = null
    bufferHoldFailsafeJob?.cancel()
    bufferHoldFailsafeJob = null
    val wasPausedForPartner = pausedForPartnerBuffer || partnerBufferHoldActive
    pausedForPartnerBuffer = false
    partnerBufferHoldActive = false
    sameSceneSync.clearBufferingBarrier()
    flagshipSync.clearBufferHold()
    if (_partnerStatusPill.value == "Syncing...") {
      _partnerStatusPill.value = ""
    }
    if (_syncStatusBadge.value == "Partner buffering...") {
      _syncStatusBadge.value = "Syncing..."
    }
    if (wasPausedForPartner) {
      if (resumeAtPosMs != null && resumeAtPosMs >= 0L) {
        val drift = abs(resumeAtPosMs - currentPlaybackPositionMs())
        if (drift > FlagshipSyncEngine.PAUSE_SNAP_THRESHOLD_MS) {
          applyLocalSeek(resumeAtPosMs, emitToPartner = false, exact = true)
        }
      }
      applyLocalPlay(emitToPartner = false)
    }
  }

  private fun evaluateAndApplySameSceneDrift(nowMs: Long = System.currentTimeMillis()) {
    val s = _activeSession.value ?: return
    if (s.isSolo || s.isHost) return
    if (lastHostSentAtMs <= 0L || !lastHostPlaying || !_isPlaying.value) return
    if (sameSceneSync.partnerBufferingActive || partnerBufferHoldActive || flagshipSync.prepareState != null) return
    val pos = currentPlaybackPositionMs()
    val expected = flagshipSync.expectedPosMs(
      exactPosMs = lastHostPosMs,
      sentAtSyncedMs = lastHostSentAtMs,
      isPlaying = true,
      localNowMs = nowMs,
      sceneOffsetMs = syncController.userSceneOffsetMs,
    )
    val drift = expected - pos
    val isYouTube = s.watchMode == WatchMode.YOUTUBE
    val supportsSmoothRate = !isYouTube
    val lockedThreshold = if (isYouTube) FlagshipSyncEngine.YOUTUBE_DEADZONE_MS else FlagshipSyncEngine.EXO_DEADZONE_MS
    _isInSyncPulse.value = abs(drift) <= lockedThreshold
    when (
      val action = flagshipSync.evaluateDrift(
        expectedPosMs = expected,
        localPosMs = pos,
        nowMs = nowMs,
        isPlaying = _isPlaying.value,
        isBuffering = _isBuffering.value,
        supportsSmoothRate = supportsSmoothRate,
        isYouTube = isYouTube,
      )
    ) {
      FlagshipSyncEngine.DriftAction.Hold -> {
        if (_syncMetrics.value.appliedSpeed != FlagshipSyncEngine.NORMAL_RATE) {
          applyPlaybackSpeed(FlagshipSyncEngine.NORMAL_RATE)
        }
        _syncMetrics.update { it.copy(lastDriftMs = drift) }
        _syncStatusBadge.value = if (abs(drift) <= lockedThreshold) "Synced" else _syncStatusBadge.value
      }
      is FlagshipSyncEngine.DriftAction.MicroRate -> {
        applyPlaybackSpeed(action.rate)
        _syncMetrics.update { it.copy(lastDriftMs = action.driftMs) }
        _syncStatusBadge.value = if (abs(action.driftMs) <= FlagshipSyncEngine.EXO_HARD_SEEK_THRESHOLD_MS) "Synced" else "Syncing..."
      }
      is FlagshipSyncEngine.DriftAction.HardSeek -> {
        flagshipSync.suppressLocalBroadcastFor(nowMs)
        presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, nowMs)
        applyLocalSeek(action.targetPosMs, emitToPartner = false, exact = action.exact)
        applyPlaybackSpeed(FlagshipSyncEngine.NORMAL_RATE)
        _syncMetrics.update { it.copy(lastDriftMs = action.driftMs) }
        _isInSyncPulse.value = true
        _syncStatusBadge.value = "Syncing..."
      }
    }
  }

  private fun promoteHostIfNeeded() {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    activePeerIds.add(selfSenderId)
    val elected = SameSceneSyncEngine.resolveEffectiveHostId(declaredHostId, activePeerIds)
    if (elected == selfSenderId && !s.isHost) {
      declaredHostId = selfSenderId
      _activeSession.value = s.copy(isHost = true)
      showTransientStatusPill("You are now Sync Host")
    }
  }

  private fun startPresenceBeatLoop() {
    presenceBeatJob?.cancel()
    presenceBeatJob = viewModelScope.launch {
      var beatTick = 0
      while (isActive) {
        val s = _activeSession.value ?: break
        if (s.isSolo) break

        val partnerOnline = presenceTracker.snapshot.isPartnerOnline
        val guestNeedsMedia = !s.isHost && s.mediaRef.isBlank() && _hostSuggestedMovieTitle.value.isBlank()
        val fastRetry = !partnerOnline || guestNeedsMedia

        if (fastRetry) {
          // Broadcast JOIN_HELLO every 2s until BOTH devices reach 2/2 AND guest has host state
          emitEvent(
            SyncEventType.JOIN_HELLO,
            note = if (!s.isHost && s.mediaRef.isBlank()) "need_state" else "",
          )
          beatTick = 0
          delay(2_000L)
        } else {
          delay(2_500L)
          beatTick++
          if (beatTick >= 2) {
            beatTick = 0
            emitEvent(
              SyncEventType.PRESENCE_BEAT,
              note = if (!s.isHost && s.mediaRef.isBlank()) "need_state" else "",
            )
          }
        }

        val now = System.currentTimeMillis()
        val timedOut = presenceTracker.evaluateTimeout(now)
        _roomPresence.value = presenceTracker.snapshot
        if (timedOut) {
          val who = presenceTracker.snapshot.partnerName.ifBlank { "Partner" }
          presenceTracker.snapshot.partnerClientId.takeIf { it.isNotBlank() }?.let { activePeerIds.remove(it) }
          promoteHostIfNeeded()
          _partnerReady.value = false
          showTransientStatusPill("🔴 $who offline")
          if (presenceTracker.shouldAnnouncePresenceChat(RoomPresenceStatus.OFFLINE, now)) {
            addSystemMessage("🔴 $who went offline")
          }
          CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
        }
      }
    }
  }

  private fun scheduleBufferingHint(label: String) {
    // Purely local non-blocking hint — NEVER broadcasts SMART_HOLD or force-pauses partner!
    if (bufferingHintJob?.isActive == true) return
    bufferingHintJob = viewModelScope.launch {
      delay(4_500L)
      if (_isBuffering.value) {
        showTransientStatusPill(label)
      }
    }
  }

  private fun cancelBufferingHint() {
    bufferingHintJob?.cancel()
    bufferingHintJob = null
  }

  private fun startSyncPingLoop() {
    syncPingJob?.cancel()
    syncPingJob = viewModelScope.launch(Dispatchers.Default) {
      delay(1_200L)
      while (isActive && isAppInForeground) {
        val s = _activeSession.value ?: break
        if (s.isSolo) break
        val seq = ++syncPingSeq
        val t1 = System.currentTimeMillis()
        synchronized(syncPingSentTimes) { recordPingSent(syncPingSentTimes, seq, t1) }
        emitEvent(SyncEventType.CLOCK_PING, pingSeq = seq, pingOrigMs = t1, sentAtMs = t1)
        delay(FlagshipSyncEngine.NTP_REFRESH_INTERVAL_MS)
      }
    }
  }

  private fun recordPingSent(map: LinkedHashMap<Long, Long>, seq: Long, ts: Long) {
    map[seq] = ts
    while (map.size > MAX_PENDING_PINGS) {
      val firstKey = map.entries.firstOrNull()?.key ?: break
      map.remove(firstKey)
    }
  }

  private fun nextBannerEventId(): Long {
    val now = System.currentTimeMillis()
    return lastBannerEventId.updateAndGet { prev -> if (now > prev) now else prev + 1L }
  }

  private fun showNudgeBanner(text: String) {
    _nudgeBanner.value = NudgeBanner(text = text, eventId = nextBannerEventId())
  }

  fun dismissNudgeBanner() {
    _nudgeBanner.value = null
    statusPillAutoClearJob?.cancel()
    _partnerStatusPill.value = ""
  }

  private fun showTransientStatusPill(text: String) {
    statusPillAutoClearJob?.cancel()
    _partnerStatusPill.value = text
    if (text.isNotBlank()) {
      statusPillAutoClearJob = viewModelScope.launch {
        delay(2_200L)
        if (_partnerStatusPill.value == text) {
          _partnerStatusPill.value = ""
        }
      }
    }
  }

  private fun startNetworkSwitchMonitor(session: RoomSession, key: javax.crypto.spec.SecretKeySpec, broker: String) {
    networkSwitchMonitor?.stop()
    networkSwitchMonitor = NetworkSwitchMonitor(getApplication()) { label ->
      networkReconnectJob?.cancel()
      networkReconnectJob = viewModelScope.launch {
        val backoff = SmartSyncBrain.computeReconnectBackoffMs(networkRetryAttempt)
        networkRetryAttempt = (networkRetryAttempt + 1).coerceAtMost(3)
        showTransientStatusPill("Switched to $label — reconnecting…")
        delay(backoff)
        if (_activeSession.value?.roomCode == session.roomCode) {
          lastTransportState = ConnectionState.RECONNECTING
          transport.stop()
          transport.start(session, key, selfSenderId, broker)
          delay(1_000L)
          networkRetryAttempt = 0
        }
      }
    }.also { it.start() }
  }

  private fun emitRoomSyncState() {
    val s = _activeSession.value ?: return
    if (s.isSolo) return
    val safeRef = if (s.watchMode == WatchMode.LOCAL) "" else s.mediaRef
    emitEvent(
      SyncEventType.ROOM_SYNC_STATE,
      positionMs = currentPlaybackPositionMs(),
      durationMs = currentDurationMs(),
      isPlaying = _isPlaying.value,
      controlPolicy = s.controlPolicy,
      watchMode = s.watchMode,
      mediaRef = safeRef,
      mediaTitle = s.mediaTitle,
      seq = presenceTracker.nextSeq(),
    )
  }

  private fun applyRoomSyncStateFromHost(event: SyncEvent, session: RoomSession) {
    if (event.mediaTitle.isNotBlank()) {
      _hostSuggestedMovieTitle.value = event.mediaTitle
    }
    val now = System.currentTimeMillis()
    val suppressMs = if (event.watchMode == WatchMode.YOUTUBE) {
      PartnerPresenceTracker.YT_SUPPRESS_MS
    } else {
      PartnerPresenceTracker.EXO_SUPPRESS_MS
    }
    val elapsedMs = if (event.isPlaying && event.sentAtMs > 0L) {
      (now - event.sentAtMs).coerceIn(0L, 15_000L)
    } else {
      0L
    }
    val targetPosMs = (event.positionMs.coerceAtLeast(0L) + elapsedMs + syncController.userSceneOffsetMs)
      .coerceAtLeast(0L)

    when (event.watchMode) {
      WatchMode.YOUTUBE, WatchMode.DIRECT_URL -> {
        if (event.mediaRef.isNotBlank()) {
          val needsLoad = session.watchMode != event.watchMode || session.mediaRef != event.mediaRef
          if (needsLoad) {
            val updated = session.copy(
              watchMode = event.watchMode,
              mediaRef = event.mediaRef,
              mediaTitle = event.mediaTitle.ifBlank { session.mediaTitle },
              controlPolicy = event.controlPolicy,
            )
            _activeSession.value = updated
            presenceTracker.suppressLocalEventsFor(suppressMs, now)
            pendingSeekOnReadyMs = targetPosMs
            lastHostPosMs = event.positionMs.coerceAtLeast(0L)
            lastHostSentAtMs = event.sentAtMs
            lastHostPlaying = event.isPlaying
            if (event.watchMode == WatchMode.YOUTUBE) {
              _ytPositionMs.value = targetPosMs
              if (event.durationMs > 0L) _ytDurationMs.value = event.durationMs
              pendingPlayOnReady = event.isPlaying
              pendingSeekOnReadyMs = targetPosMs
              lastHostSentAtMs = event.sentAtMs
              smartSyncBrain.markYouTubeSeek(now)
              ytHandle.loadVideo(event.mediaRef, targetPosMs / 1000.0, shouldPlay = event.isPlaying)
              _isPlaying.value = event.isPlaying
            } else {
              prepareMediaPlayer(updated)
              if (event.isPlaying) {
                applyLocalPlay(emitToPartner = false, posMs = targetPosMs)
              }
            }
            showTransientStatusPill("Synced with Host: ${updated.mediaTitle}")
          } else {
            presenceTracker.suppressLocalEventsFor(suppressMs, now)
            lastHostPosMs = event.positionMs.coerceAtLeast(0L)
            lastHostSentAtMs = event.sentAtMs
            lastHostPlaying = event.isPlaying
            val driftThreshold = if (event.watchMode == WatchMode.YOUTUBE) {
              SmartSyncBrain.YT_HARD_SEEK_MS
            } else {
              PartnerPresenceTracker.EXO_HARD_SEEK_THRESHOLD_MS
            }
            if (abs(currentPlaybackPositionMs() - targetPosMs) > driftThreshold) {
              applyLocalSeek(targetPosMs, emitToPartner = false)
            }
            if (event.isPlaying && !_isPlaying.value) {
              applyLocalPlay(emitToPartner = false)
            } else if (!event.isPlaying && _isPlaying.value) {
              applyLocalPause(emitToPartner = false)
            }
          }
        }
      }
      WatchMode.WEB_PAGE -> {
        if (event.mediaRef.isNotBlank() && (session.watchMode != WatchMode.WEB_PAGE || session.mediaRef != event.mediaRef)) {
          releaseExoPlayer()
          _activeSession.value = session.copy(
            watchMode = WatchMode.WEB_PAGE,
            mediaRef = event.mediaRef,
            mediaTitle = event.mediaTitle.ifBlank { "Shared Web Page" },
            controlPolicy = event.controlPolicy,
          )
          _isPlaying.value = false
          showTransientStatusPill("Synced web page with Host")
        }
      }
      WatchMode.LOCAL -> {
        if (session.mediaRef.isBlank()) {
          _activeSession.value = session.copy(
            watchMode = WatchMode.LOCAL,
            mediaRef = "",
            mediaTitle = event.mediaTitle.ifBlank { session.mediaTitle },
            controlPolicy = event.controlPolicy,
          )
          lastHostPosMs = event.positionMs.coerceAtLeast(0L)
          lastHostSentAtMs = event.sentAtMs
          lastHostPlaying = event.isPlaying
          showTransientStatusPill("Connected to Host 🟢 — Pick your movie")
        }
      }
    }
  }

  private fun startSyncHeartbeatLoop() {
    syncLoopJob?.cancel()
    syncLoopJob = viewModelScope.launch(Dispatchers.Default) {
      while (isActive && isAppInForeground) {
        delay(750L)
        val s = _activeSession.value ?: break
        val nowMs = System.currentTimeMillis()
        val pos: Long
        val dur: Long
        withContext(Dispatchers.Main) {
          if (s.watchMode == WatchMode.YOUTUBE && _isPlaying.value && isAppInForeground) {
            ytHandle.requestPoll()
          } else if (s.watchMode == WatchMode.WEB_PAGE && _isPlaying.value && isAppInForeground) {
            webPageHandle.queryVideoPositionMs { ms -> webPagePositionMs = ms }
          }
          pos = currentPlaybackPositionMs()
          dur = currentDurationMs()
        }
        if (s.watchMode == WatchMode.LOCAL && queueEngine.shouldOfferAutoNext(pos, dur)) {
          withContext(Dispatchers.Main) { startNextEpisodeCountdown() }
        }

        // Persist "Resume Together" position every ~10 seconds
        historyTickCounter++
        if (historyTickCounter >= 13 && pos > 3000L) {
          historyTickCounter = 0
          withContext(Dispatchers.Main) { saveWatchHistorySnapshot() }
        }

        if (s.isSolo) continue
        activePeerIds.add(selfSenderId)
        if (s.isHost && declaredHostId.isNullOrBlank()) {
          declaredHostId = selfSenderId
        }

        if ((sameSceneSync.partnerBufferingActive && sameSceneSync.isBarrierExpired(nowMs)) ||
          (partnerBufferHoldActive && flagshipSync.isBufferHoldExpired(nowMs))
        ) {
          withContext(Dispatchers.Main) { clearPartnerBufferingBarrier() }
        }

        if (s.isHost) {
          // Host-authoritative heartbeat every 1500ms while playing (retained = false).
          if (_isPlaying.value && !partnerBufferHoldActive && !localBufferHoldActive &&
            (nowMs - lastSyncHeartbeatSentAtMs) >= FlagshipSyncEngine.HEARTBEAT_INTERVAL_MS
          ) {
            lastSyncHeartbeatSentAtMs = nowMs
            val seq = presenceTracker.nextSeq()
            val safeRef = if (s.watchMode == WatchMode.LOCAL) "" else s.mediaRef
            val syncedNow = flagshipSync.syncedNowMs(nowMs)
            emitEvent(
              type = SyncEventType.SYNC_HEARTBEAT,
              sentAtMs = syncedNow,
              positionMs = pos,
              durationMs = dur,
              isPlaying = true,
              mediaRef = safeRef,
              messageId = newEventId(),
              seq = seq,
              playbackRate = 1.0f,
              syncEpoch = flagshipSync.lastAppliedEpoch,
            )
          }
        } else {
          withContext(Dispatchers.Main) {
            evaluateAndApplySameSceneDrift(nowMs)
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
        CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
        delay(950L)
      }
      _countdownNumber.value = null
      _selfReady.value = false
      _partnerReady.value = false
      applyLocalPlay(emitToPartner = false)
      val wait = targetRemoteStartAtMs - syncController.syncedNow(System.currentTimeMillis())
      if (wait in 1..400) delay(wait)
    }
  }

  private fun handleIncomingEvent(event: SyncEvent) {
    val session = _activeSession.value ?: return
    if (presenceTracker.isSelfEcho(event.senderId)) return
    val now = System.currentTimeMillis()
    val isLeaveEvent = event.type == SyncEventType.LEAVE || event.type == SyncEventType.LEAVE_BYE

    if (event.senderName.isNotBlank()) _partnerName.value = event.senderName

    var newlyJoined = false
    if (!isLeaveEvent) {
      activePeerIds.add(selfSenderId)
      if (event.senderId.isNotBlank()) activePeerIds.add(event.senderId)
      if (event.isHost) declaredHostId = event.senderId
      newlyJoined = presenceTracker.onPartnerPacket(event.senderId, event.senderName, now)
      _roomPresence.value = presenceTracker.snapshot
      if (newlyJoined) {
        val who = presenceTracker.snapshot.partnerName.ifBlank { "Partner" }
        showTransientStatusPill("🟢 $who joined!")
        if (presenceTracker.shouldAnnouncePresenceChat(RoomPresenceStatus.CONNECTED, now)) {
          addSystemMessage("🟢 $who joined the room")
          CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
        }
      }
    }

    val suppressMs = if (session.watchMode == WatchMode.YOUTUBE) {
      PartnerPresenceTracker.YT_SUPPRESS_MS
    } else {
      PartnerPresenceTracker.EXO_SUPPRESS_MS
    }

    when (event.type) {
      SyncEventType.JOIN_HELLO -> {
        val safeRef = if (session.watchMode == WatchMode.LOCAL) "" else session.mediaRef
        emitEvent(
          SyncEventType.JOIN_ACK,
          positionMs = currentPlaybackPositionMs(),
          durationMs = currentDurationMs(),
          isPlaying = _isPlaying.value,
          controlPolicy = session.controlPolicy,
          watchMode = session.watchMode,
          mediaRef = safeRef,
          mediaTitle = session.mediaTitle,
        )
        if (session.isHost) {
          emitRoomSyncState()
          _hostStreamDescriptor.value?.let { desc ->
            emitEvent(SyncEventType.HOST_STREAM_OFFER, text = desc.encode(), mediaTitle = desc.title)
          }
          if (session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC && !hasSentWebRtcOfferForCurrentPeer) {
            hasSentWebRtcOfferForCurrentPeer = true
            webrtcHandle.startHostOffer(_activeStreamQuality.value)
          }
        }
        emitMediaMeta()
        runClockCalibrationBurst()
      }
      SyncEventType.JOIN_ACK -> {
        if (!session.isHost && event.isHost && (event.mediaRef.isNotBlank() || event.mediaTitle.isNotBlank())) {
          applyRoomSyncStateFromHost(event, session)
        }
      }
      SyncEventType.ROOM_SYNC_STATE -> {
        if (!session.isHost) {
          applyRoomSyncStateFromHost(event, session)
        }
      }
      SyncEventType.PRESENCE_BEAT -> {
        if (session.isHost && (newlyJoined || event.note == "need_state")) {
          emitRoomSyncState()
        }
      }
      SyncEventType.JOIN -> {
        if (session.isHost) emitRoomSyncState()
        emitMediaMeta()
        runClockCalibrationBurst()
      }
      SyncEventType.LEAVE, SyncEventType.LEAVE_BYE -> {
        activePeerIds.remove(event.senderId)
        val newlyLeft = presenceTracker.onPartnerLeft(event.senderId)
        _roomPresence.value = presenceTracker.snapshot
        _partnerReady.value = false
        clearPartnerBufferingBarrier()
        promoteHostIfNeeded()
        if (newlyLeft || event.type == SyncEventType.LEAVE_BYE) {
          val who = event.senderName.ifBlank { presenceTracker.snapshot.partnerName }.ifBlank { "Partner" }
          showTransientStatusPill("🔴 $who left")
          if (presenceTracker.shouldAnnouncePresenceChat(RoomPresenceStatus.OFFLINE, now, isExplicitLeave = true)) {
            addSystemMessage("🔴 $who left the room")
          }
          CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
        }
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
          _showDurationMismatchSlider.value = SmartSyncBrain.shouldShowMismatchSlider(
            _syncMetrics.value.localDurationMs,
            event.durationMs,
          )
        }
        if (!session.isHost) {
          if (event.mediaTitle.isNotBlank()) _hostSuggestedMovieTitle.value = event.mediaTitle
          _activeSession.value = session.copy(controlPolicy = event.controlPolicy)
        }
      }
      SyncEventType.READY -> {
        _partnerReady.value = event.ready
        if (event.ready && _selfReady.value && session.isHost) {
          triggerSynchronizedCountdown()
        }
      }
      SyncEventType.COUNTDOWN -> runCountdownLocally(event.countdownStartAtMs)
      SyncEventType.PLAY -> {
        if (!playbackPacketGuard.shouldAccept(event.messageId, event.sentAtMs, now, syncController.clockOffsetMs)) return
        if (!presenceTracker.acceptRemotePlaybackCommand(event.senderId, event.seq)) return
        presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, now)
        val anchorMs = if (event.executeAtMs > 0L) event.executeAtMs else event.sentAtMs
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = anchorMs
        lastHostPlaying = true
        val expected = if (event.executeAtMs > 0L && syncController.syncedNow(now) < event.executeAtMs) {
          (event.positionMs + syncController.userSceneOffsetMs).coerceAtLeast(0L)
        } else {
          syncController.expectedLocalPosition(
            event.positionMs,
            anchorMs,
            true,
            now,
          )
        }
        val drift = abs(expected - currentPlaybackPositionMs())
        val hardThreshold = if (session.watchMode == WatchMode.YOUTUBE) {
          SmartSyncBrain.YT_HARD_SEEK_MS
        } else {
          SmartSyncBrain.EXO_HARD_SEEK_MS
        }
        if (drift > hardThreshold) {
          applyLocalSeek(expected, emitToPartner = false)
        }
        applyLocalPlay(emitToPartner = false, posMs = expected, remoteExecuteAtMs = event.executeAtMs)
      }
      SyncEventType.PAUSE -> {
        if (!playbackPacketGuard.shouldAccept(event.messageId, event.sentAtMs, now, syncController.clockOffsetMs)) return
        if (!presenceTracker.acceptRemotePlaybackCommand(event.senderId, event.seq)) return
        presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, now)
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = event.sentAtMs
        lastHostPlaying = false
        showTransientStatusPill("${event.senderName} paused")
        applyLocalPause(emitToPartner = false)
      }
      SyncEventType.SEEK, SyncEventType.SKIP_INTRO -> {
        if (!playbackPacketGuard.shouldAccept(event.messageId, event.sentAtMs, now, syncController.clockOffsetMs)) return
        if (!presenceTracker.acceptRemotePlaybackCommand(event.senderId, event.seq)) return
        presenceTracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, now)
        val anchorMs = if (event.executeAtMs > 0L) event.executeAtMs else event.sentAtMs
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = anchorMs
        val target = if (event.isPlaying && event.executeAtMs <= 0L) {
          val rtt = smartSyncBrain.rollingRttMs.coerceAtLeast(syncController.medianRttMs)
          val comp = smartSyncBrain.compensatePosition(event.positionMs, rtt, true)
          (comp + syncController.userSceneOffsetMs).coerceAtLeast(0L)
        } else {
          (event.positionMs + syncController.userSceneOffsetMs).coerceAtLeast(0L)
        }
        applyLocalSeek(target, emitToPartner = false)
        showTransientStatusPill(
          if (event.type == SyncEventType.SKIP_INTRO) {
            "${event.senderName} skipped intro"
          } else {
            "Synced ⚡"
          },
        )
      }
      SyncEventType.BUFFERING -> {
        if (event.isBuffering) {
          val bufferPos = event.positionMs.coerceAtLeast(0L)
          if (_isPlaying.value && !sameSceneSync.partnerBufferingActive) {
            pausedForPartnerBuffer = true
            if (abs(bufferPos - currentPlaybackPositionMs()) > SameSceneSyncEngine.STEADY_DEADZONE_MS) {
              applyLocalSeek(bufferPos, emitToPartner = false)
            }
            applyLocalPause(emitToPartner = false)
          }
          sameSceneSync.onPartnerBuffering(bufferPos, now)
          _partnerStatusPill.value = "Syncing..."
          bufferBarrierTimeoutJob?.cancel()
          bufferBarrierTimeoutJob = viewModelScope.launch {
            delay(SameSceneSyncEngine.BUFFER_BARRIER_TIMEOUT_MS)
            clearPartnerBufferingBarrier()
          }
        } else {
          clearPartnerBufferingBarrier(resumeAtPosMs = event.positionMs)
        }
      }
      SyncEventType.AUDIO_FOCUS_LOST -> {
        // Disabled intentionally to prevent audio-focus ping-pong pause loops.
      }
      SyncEventType.POLICY -> {
        if (!session.isHost) {
          _activeSession.value = session.copy(controlPolicy = event.controlPolicy)
          addSystemMessage("Host set controls to: ${event.controlPolicy.label}")
        }
      }
      SyncEventType.CHAT -> {
        // Clear partner typing pill immediately when their message arrives
        partnerTypingExpiryJob?.cancel()
        _partnerIsTyping.value = false
        // Implicit Seen Guarantee: any incoming partner message proves partner saw all prior own messages
        _chatMessages.update { chatStateTracker.markPriorOwnSeenOnIncoming(it, event.sentAtMs) }
        val incomingEffect = ProChatWireCodec.decodeEffect(event.effectName)
        val msg = ChatMessage(
          id = event.messageId.ifBlank { UUID.randomUUID().toString().take(8) },
          senderId = event.senderId,
          senderName = event.senderName,
          text = event.text,
          timestampMs = event.sentAtMs,
          isMine = false,
          replyToMsgId = event.replyToMsgId,
          replyToSender = event.replyToSender,
          replyToText = event.replyToText,
          sceneTimestampMs = event.sceneTimestampMs,
          effect = incomingEffect,
        )
        appendChat(msg)
        if (incomingEffect == MessageEffect.CINEMA_FLOAT) showCinemaFloat(msg)
        recordHighlightSpark()
        if (isActivelyViewingChat()) {
          _unreadChatCount.value = chatStateTracker.resetUnread()
          maybeSendChatSeenForLatestPartner()
          // Also surface non-blocking corner preview if user is typing in Portrait mode
          showCornerToast(msg)
        } else if (_isLandscape.value && !_dialogs.value.showChatDrawer) {
          _unreadChatCount.value = chatStateTracker.onIncomingPartnerMessage(isFullscreenWithChatClosed = true)
          showCornerToast(msg)
        } else if (!_dialogs.value.showChatDrawer || _cinemaFocusMode.value) {
          showCornerToast(msg)
        }
      }
      SyncEventType.CHAT_SEEN -> {
        val seenId = event.messageId
        if (seenId.isNotBlank() || event.sentAtMs > 0L) {
          _chatMessages.update {
            chatStateTracker.applySeenReceipt(it, seenId, seenAtMs = event.sentAtMs)
          }
        }
      }
      SyncEventType.CHAT_REACT -> {
        if (event.messageId.isNotBlank() && event.senderId.isNotBlank()) {
          _chatMessages.update { list ->
            ChatReactionReducer.applyReaction(list, event.messageId, event.senderId, event.reactionEmoji)
          }
        }
      }
      SyncEventType.CHAT_EDIT -> {
        val decoded = ProChatWireCodec.decodeEditPayload(event.text) ?: return
        _chatMessages.update { list -> ProChatReducer.applyEdit(list, decoded.first, decoded.second) }
      }
      SyncEventType.CHAT_UNSEND -> {
        val targetId = event.messageId
        if (targetId.isNotBlank()) {
          _chatMessages.update { list -> ProChatReducer.applyUnsend(list, targetId) }
          if (_pinnedMessageId.value == targetId) _pinnedMessageId.value = null
          if (_cinemaFloatMessage.value?.id == targetId) dismissCinemaFloat()
        }
      }
      SyncEventType.CHAT_PIN -> {
        _pinnedMessageId.value = event.messageId.ifBlank { null }
      }
      SyncEventType.DOODLE_STICKER -> {
        if (!ProChatWireCodec.isValidDoodleBase64(event.text)) return
        val msg = ChatMessage(
          id = event.messageId.ifBlank { UUID.randomUUID().toString().take(8) },
          senderId = event.senderId,
          senderName = event.senderName,
          text = "🎨 Neon Doodle",
          timestampMs = event.sentAtMs,
          isMine = false,
          doodleBase64 = event.text,
        )
        appendChat(msg)
        recordHighlightSpark()
        if (isActivelyViewingChat()) {
          _unreadChatCount.value = chatStateTracker.resetUnread()
          maybeSendChatSeenForLatestPartner()
        } else if (_isLandscape.value && !_dialogs.value.showChatDrawer) {
          _unreadChatCount.value = chatStateTracker.onIncomingPartnerMessage(isFullscreenWithChatClosed = true)
          showCornerToast(msg)
        } else if (!_dialogs.value.showChatDrawer || _cinemaFocusMode.value) {
          showCornerToast(msg)
        }
      }
      SyncEventType.USER_MOOD -> {
        _partnerLiveMood.value = ProChatWireCodec.decodeUserMood(event.text)
      }
      SyncEventType.SYNC_PULSE -> {
        triggerSyncPulseOverlay(withHaptic = true)
      }
      SyncEventType.CINEMA_FX -> {
        val fx = CinemaFxProtocol.fromSyncEvent(event) ?: return
        val nowMs = System.currentTimeMillis()
        if (CinemaFxProtocol.isStale(fx, nowMs)) return
        if (!isAppInForeground) return
        if (!cinemaFxCooldownGuard.canTrigger(nowMs = nowMs, isFxActive = _activeCinemaFx.value != null)) return
        startCinemaFx(fx, nowMs = nowMs)
      }
      SyncEventType.CHAT_TYPING -> {
        partnerTypingExpiryJob?.cancel()
        if (event.isTypingFlag) {
          _partnerIsTyping.value = true
          partnerTypingExpiryJob = viewModelScope.launch {
            delay(ChatTypingThrottler.PARTNER_EXPIRE_MS)
            _partnerIsTyping.value = false
          }
        } else {
          _partnerIsTyping.value = false
        }
      }
      SyncEventType.REACTION -> {
        if (event.text.isNotBlank()) {
          val comboStreak = ReactionComboTracker.decodeComboNote(event.note)
          _sessionReactionsCount.update { it + 1 }
          spawnReactionBurst(event.text, comboStreak)
          recordHighlightSpark()
          comboDetector.onReaction(event.text, isMine = false, nowMs = now)?.let {
            triggerComboCelebration(it)
          }
          CinemaHaptics.pulseSoft(getApplication(), hapticsEnabled.value)
        }
      }
      SyncEventType.VOICE_NOTE -> {
        // Removed in lightweight build; ignore legacy packets gracefully.
      }
      SyncEventType.POINTER -> {
        val coords = ScreenPointerMath.decodeCoords(event.text) ?: return
        spawnPointerRipple(coords.first, coords.second, event.senderName, isMine = false)
      }
      SyncEventType.INTERMISSION_START -> {
        val mins = event.positionMs.toInt().coerceIn(1, 30)
        _intermissionState.value = MovieNightFunEngine.startIntermission(mins, event.senderName)
        applyLocalPause(emitToPartner = false)
        startIntermissionTicker()
        showTransientStatusPill("${event.senderName} started a ${mins}m intermission")
      }
      SyncEventType.INTERMISSION_READY -> {
        if (event.note == "force") {
          intermissionJob?.cancel()
          _intermissionState.value = IntermissionState()
          applyLocalPlay(emitToPartner = false)
        } else {
          val updated = MovieNightFunEngine.markReady(_intermissionState.value, isSelf = false, ready = event.ready)
          _intermissionState.value = updated
          if (!updated.active) {
            intermissionJob?.cancel()
            applyLocalPlay(emitToPartner = false)
            showTransientStatusPill("Both ready — resuming!")
          }
        }
      }
      SyncEventType.POLL_CREATE -> {
        val poll = MovieNightFunEngine.decodePollPayload(event.text, event.senderName, System.currentTimeMillis())
        if (poll != null) showLivePoll(poll)
      }
      SyncEventType.POLL_VOTE -> {
        val current = _activePoll.value ?: return
        if (current.id == event.messageId) {
          _activePoll.value = MovieNightFunEngine.applyPollVote(current, isSelf = false, optionIndex = event.positionMs.toInt())
        }
      }
      SyncEventType.PRESENCE -> {
        val parsed = PartnerPresence.entries.firstOrNull { it.name == event.text } ?: PartnerPresence.WATCHING
        _partnerPresence.value = parsed
      }
      SyncEventType.NUDGE -> {
        CinemaHaptics.pulseNudge(getApplication(), hapticsEnabled.value)
        showNudgeBanner("${event.senderName} nudged you 👋")
      }
      SyncEventType.RATING_SHARE -> {
        if (event.note != "live") {
          val decoded = WatchMemoryScrapbook.decodeRatingSync(event.text) ?: return
          _partnerRating.value = decoded.first
          _partnerMood.value = decoded.second
          _partnerRatingNote.value = decoded.third
          showTransientStatusPill("${event.senderName} rated ${"★".repeat(decoded.first)}")
        }
      }
      SyncEventType.QUEUE_NEXT -> {
        val idx = event.positionMs.toInt()
        if (idx in queueEngine.episodes.indices) {
          loadQueueEpisode(idx, emitToPartner = false)
          showTransientStatusPill("Next episode together!")
        }
      }
      SyncEventType.QUEUE_CANCEL -> cancelNextEpisodeCountdown(emitToPartner = false)
      SyncEventType.CHANGE_VIDEO -> {
        if (!changeVideoGuard.shouldAccept(event.messageId, event.sentAtMs, now, syncController.clockOffsetMs)) return
        if (event.mediaRef.isBlank()) return
        val incomingItem = SharedQueueItem(
          id = event.mediaRef,
          title = event.mediaTitle.ifBlank { "Shared Video" },
          channel = event.watchMode.label,
          sourceUrl = if (event.watchMode != WatchMode.YOUTUBE) event.mediaRef else "",
          watchMode = event.watchMode,
        )
        if (event.sourcePageUrl.isNotBlank()) {
          _activeSession.update { it?.copy(fallbackSourcePageUrl = event.sourcePageUrl) }
        }
        if (event.watchMode == WatchMode.WEB_PAGE) {
          webSyncGuard.onPageLoaded(now)
        }
        switchToDiscoveredVideo(incomingItem, fromRemote = true, senderLabel = event.senderName)
      }
      SyncEventType.QUEUE_SYNC -> {
        _sharedQueue.value = SharedRoomQueueReducer.decodeWire(event.text)
      }
      SyncEventType.BOOKMARK_ADD -> {
        val bm = SceneBookmark(
          id = event.messageId.ifBlank { UUID.randomUUID().toString().take(8) },
          timestampMs = event.positionMs.coerceAtLeast(0L),
          label = event.text.take(40).ifBlank { "Shared bookmark" },
          createdBy = event.senderName,
          createdAtMs = event.sentAtMs,
        )
        val updated = WatchHistoryCodec.upsertBookmark(_bookmarks.value, bm)
        _bookmarks.value = updated
        persistBookmarks(session, updated)
        showTransientStatusPill("${event.senderName} bookmarked a scene")
      }
      SyncEventType.BOOKMARK_REMOVE -> {
        val updated = WatchHistoryCodec.removeBookmark(_bookmarks.value, event.messageId)
        _bookmarks.value = updated
        persistBookmarks(session, updated)
      }
      SyncEventType.HEARTBEAT, SyncEventType.SYNC_HEARTBEAT -> {
        if (!session.isHost) {
          if (!sameSceneSync.acceptPacketSeq(event.senderId, event.seq)) return
          if (event.type == SyncEventType.HEARTBEAT &&
            !playbackPacketGuard.shouldAccept(event.messageId, event.sentAtMs, now, flagshipSync.clockOffsetMs)
          ) return
          if (event.syncEpoch > 0L && event.syncEpoch < flagshipSync.lastAppliedEpoch) return
          lastHostPosMs = event.positionMs
          lastHostSentAtMs = event.sentAtMs
          lastHostPlaying = event.isPlaying
          if (event.durationMs > 0L && _syncMetrics.value.partnerDurationMs != event.durationMs) {
            _syncMetrics.update { it.copy(partnerDurationMs = event.durationMs) }
            _durationCheck.value = syncController.compareDurations(
              _syncMetrics.value.localDurationMs,
              event.durationMs,
            )
            _showDurationMismatchSlider.value = SmartSyncBrain.shouldShowMismatchSlider(
              _syncMetrics.value.localDurationMs,
              event.durationMs,
            )
          }
          // Immediate drift check upon heartbeat receipt (never lets phones drift apart!)
          if (event.isPlaying) {
            if (partnerBufferHoldActive) clearPartnerBufferingBarrier()
            evaluateAndApplySameSceneDrift(now)
          }
        }
      }
      SyncEventType.SYNC_STATE -> {
        if (!sameSceneSync.acceptPacketSeq(event.senderId, event.seq)) return
        if (!flagshipSync.acceptEpoch(event.syncEpoch)) return
        flagshipSync.suppressLocalBroadcastFor(now)
        presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
        lastHostPosMs = event.positionMs
        lastHostSentAtMs = event.sentAtMs
        lastHostPlaying = event.isPlaying
        val target = flagshipSync.expectedPosMs(
          exactPosMs = event.positionMs,
          sentAtSyncedMs = event.sentAtMs,
          isPlaying = event.isPlaying,
          localNowMs = now,
          sceneOffsetMs = syncController.userSceneOffsetMs,
        )
        if (event.isPlaying) {
          clearPartnerBufferingBarrier()
          val lockThreshold = if (session.watchMode == WatchMode.YOUTUBE) {
            FlagshipSyncEngine.YOUTUBE_DEADZONE_MS
          } else {
            FlagshipSyncEngine.EXO_DEADZONE_MS
          }
          if (abs(target - currentPlaybackPositionMs()) > lockThreshold) {
            applyLocalSeek(target, emitToPartner = false, exact = false)
          }
          if (!_isPlaying.value) {
            applyLocalPlay(emitToPartner = false, posMs = target)
          }
        } else {
          applyPauseAndLockAt(target)
        }
      }
      SyncEventType.SYNC_STATE_REQUEST -> {
        if (session.isHost) {
          val curPos = currentPlaybackPositionMs()
          val curNow = System.currentTimeMillis()
          emitEvent(
            type = SyncEventType.SYNC_STATE_SNAPSHOT,
            sentAtMs = flagshipSync.syncedNowMs(curNow),
            positionMs = curPos,
            durationMs = currentDurationMs(),
            isPlaying = _isPlaying.value,
            watchMode = session.watchMode,
            mediaRef = if (session.watchMode == WatchMode.LOCAL) "" else session.mediaRef,
            mediaTitle = session.mediaTitle,
            messageId = newEventId(),
            seq = presenceTracker.nextSeq(),
            syncEpoch = flagshipSync.lastAppliedEpoch,
            originPeerId = selfSenderId,
          )
        }
      }
      SyncEventType.SYNC_STATE_SNAPSHOT -> {
        if (session.isHost) return
        if (!flagshipSync.acceptEpoch(event.syncEpoch)) return
        flagshipSync.suppressLocalBroadcastFor(now)
        presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
        lastHostPosMs = event.positionMs.coerceAtLeast(0L)
        lastHostSentAtMs = event.sentAtMs
        lastHostPlaying = event.isPlaying
        val target = flagshipSync.expectedPosMs(
          exactPosMs = event.positionMs,
          sentAtSyncedMs = event.sentAtMs,
          isPlaying = event.isPlaying,
          localNowMs = now,
          sceneOffsetMs = syncController.userSceneOffsetMs,
        )
        if (event.isPlaying) {
          clearPartnerBufferingBarrier()
          applyLocalSeek(target, emitToPartner = false, exact = false)
          if (!_isPlaying.value) applyLocalPlay(emitToPartner = false, posMs = target)
        } else {
          applyPauseAndLockAt(target, forceSnap = true)
        }
        _syncStatusBadge.value = "Synced"
      }
      SyncEventType.SYNC_PREPARE -> {
        if (!flagshipSync.acceptAction(event.syncEpoch, event.actionSeq, event.originPeerId)) return
        flagshipSync.suppressLocalBroadcastFor(now)
        presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
        goPlayJob?.cancel()
        postGoVerifyJob?.cancel()
        scheduledPlayJob?.cancel()
        partnerBufferHoldActive = false
        bufferHoldFailsafeJob?.cancel()
        flagshipSync.clearBufferHold()
        _syncStatusBadge.value = "Syncing..."
        val safeTarget = event.positionMs.coerceAtLeast(0L)
        activePeerIds.add(selfSenderId)
        activePeerIds.add(event.senderId)
        applyPauseAndLockAt(safeTarget, forceSnap = true)
        val actualPos = currentPlaybackPositionMs()
        if (session.isHost) {
          flagshipSync.beginPrepare(event.syncEpoch, safeTarget, event.mediaRef, now)
          flagshipSync.recordPeerReady(event.syncEpoch, event.senderId)
          flagshipSync.recordPeerReady(event.syncEpoch, selfSenderId)
          broadcastSyncGo(event.syncEpoch, safeTarget)
        } else {
          emitEvent(
            type = SyncEventType.SYNC_READY,
            sentAtMs = flagshipSync.syncedNowMs(System.currentTimeMillis()),
            positionMs = actualPos,
            isPlaying = false,
            mediaRef = event.mediaRef,
            messageId = newEventId(),
            seq = presenceTracker.nextSeq(),
            syncEpoch = event.syncEpoch,
            originPeerId = selfSenderId,
          )
        }
      }
      SyncEventType.SYNC_READY -> {
        if (event.syncEpoch <= 0L) return
        activePeerIds.add(selfSenderId)
        activePeerIds.add(event.senderId)
        if (flagshipSync.recordPeerReady(event.syncEpoch, event.senderId)) {
          val state = flagshipSync.prepareState
          if (state != null && flagshipSync.isBarrierReady(activePeerIds)) {
            broadcastSyncGo(state.epoch, state.targetPosMs)
          }
        }
      }
      SyncEventType.SYNC_GO -> {
        if (!flagshipSync.acceptAction(event.syncEpoch, event.actionSeq, event.originPeerId)) return
        prepareFailsafeJob?.cancel()
        prepareFailsafeJob = null
        bufferHoldFailsafeJob?.cancel()
        bufferHoldFailsafeJob = null
        partnerBufferHoldActive = false
        flagshipSync.clearPrepare()
        flagshipSync.clearBufferHold()
        flagshipSync.suppressLocalBroadcastFor(now)
        presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
        scheduleGoPlay(event.positionMs, event.executeAtMs)
      }
      SyncEventType.SYNC_PAUSE -> {
        if (!flagshipSync.acceptAction(event.syncEpoch, event.actionSeq, event.originPeerId)) return
        flagshipSync.suppressLocalBroadcastFor(now)
        presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.ANTI_ECHO_SUPPRESS_MS, now)
        goPlayJob?.cancel()
        postGoVerifyJob?.cancel()
        scheduledPlayJob?.cancel()
        lastHostPosMs = event.positionMs.coerceAtLeast(0L)
        lastHostSentAtMs = event.sentAtMs
        lastHostPlaying = false
        applyPauseAndLockAt(event.positionMs.coerceAtLeast(0L))
        _syncStatusBadge.value = "Synced"
      }
      SyncEventType.SYNC_BUFFER_HOLD -> {
        if (event.isBuffering) {
          if (!flagshipSync.acceptAction(event.syncEpoch, event.actionSeq, event.originPeerId)) return
          flagshipSync.suppressLocalBroadcastFor(now, FlagshipSyncEngine.WEB_ECHO_SUPPRESS_MS)
          webSyncGuard.onRemoteCommandApplied(now)
          presenceTracker.suppressLocalEventsFor(FlagshipSyncEngine.WEB_ECHO_SUPPRESS_MS, now)
          goPlayJob?.cancel()
          scheduledPlayJob?.cancel()
          partnerBufferHoldActive = true
          val holdPos = event.positionMs.coerceAtLeast(0L)
          flagshipSync.enterBufferHold(event.syncEpoch, holdPos, event.senderId, now)
          applyPauseAndLockAt(holdPos)
          _syncStatusBadge.value = "Partner buffering..."
          bufferHoldFailsafeJob?.cancel()
          bufferHoldFailsafeJob = viewModelScope.launch(Dispatchers.Default) {
            delay(FlagshipSyncEngine.BUFFER_HOLD_FAILSAFE_TIMEOUT_MS)
            if (partnerBufferHoldActive && flagshipSync.bufferHoldState?.epoch == event.syncEpoch) {
              withContext(Dispatchers.Main) {
                clearPartnerBufferingBarrier(resumeAtPosMs = holdPos)
              }
            }
          }
        } else {
          bufferHoldFailsafeJob?.cancel()
          bufferHoldFailsafeJob = null
          partnerBufferHoldActive = false
          flagshipSync.clearBufferHold()
          _syncStatusBadge.value = "Syncing..."
        }
      }
      SyncEventType.HOST_STREAM_OFFER -> {
        if (!session.isHost) {
          val desc = LocalStreamDescriptor.decode(event.text) ?: return
          val updated = session.copy(
            watchMode = WatchMode.DIRECT_URL,
            hostStreamMode = HostStreamMode.LAN_HTTP_STREAM,
            mediaRef = desc.toLanDataSourceUri(),
            mediaTitle = desc.title,
          )
          _activeSession.value = updated
          prepareMediaPlayer(updated)
          showTransientStatusPill("Connected to Host LAN Stream (0 MB) 🟢")
        }
      }
      SyncEventType.WEBRTC_OFFER -> {
        if (!session.isHost && event.text.isNotBlank()) {
          val updated = session.copy(
            watchMode = WatchMode.LOCAL,
            hostStreamMode = HostStreamMode.REMOTE_P2P_WEBRTC,
            mediaTitle = event.mediaTitle.ifBlank { session.mediaTitle },
          )
          _activeSession.value = updated
          _natBlocked.value = false
          webrtcHandle.applyRemoteOffer(event.text, _activeStreamQuality.value)
        }
      }
      SyncEventType.WEBRTC_ANSWER -> {
        if (session.isHost && event.text.isNotBlank()) {
          webrtcHandle.applyRemoteAnswer(event.text)
        }
      }
      SyncEventType.WEBRTC_ICE -> {
        if (event.text.isNotBlank()) {
          webrtcHandle.addIceCandidate(event.text)
        }
      }
      SyncEventType.CLOCK_PING -> {
        val t2 = System.currentTimeMillis()
        val t3 = System.currentTimeMillis()
        emitEvent(
          SyncEventType.CLOCK_PONG,
          pingSeq = event.pingSeq,
          pingOrigMs = event.pingOrigMs,
          t2Ms = t2,
          t3Ms = t3,
          sentAtMs = t3,
        )
      }
      SyncEventType.CLOCK_PONG -> {
        val t1 = synchronized(syncPingSentTimes) { syncPingSentTimes.remove(event.pingSeq) }
          ?: synchronized(pingSendTimes) { pingSendTimes.remove(event.pingSeq) }
          ?: event.pingOrigMs
        if (t1 > 0L && event.t2Ms > 0L && event.t3Ms > 0L) {
          val t4 = System.currentTimeMillis()
          val sample = flagshipSync.recordNtpPong(t1 = t1, t2 = event.t2Ms, t3 = event.t3Ms, t4 = t4)
          if (sample != null) {
            smartSyncBrain.recordRttSample(sample.rttMs)
            syncController.recordPong(t0 = t1, tRemote = event.t3Ms, t1 = t4)
            _syncMetrics.update {
              it.copy(
                rttMs = flagshipSync.medianRttMs,
                clockOffsetMs = flagshipSync.clockOffsetMs,
                calibrationSamples = syncController.sampleCount,
              )
            }
            Log.d(TAG, "CLOCK_PONG rtt=${sample.rttMs}ms medianOffset=${flagshipSync.clockOffsetMs}ms")
          }
        }
      }
      SyncEventType.SYNC_PING -> {
        emitEvent(
          SyncEventType.SYNC_PONG,
          pingSeq = event.pingSeq,
          pingOrigMs = event.pingOrigMs,
          sentAtMs = System.currentTimeMillis(),
        )
      }
      SyncEventType.SYNC_PONG -> {
        val t0 = synchronized(syncPingSentTimes) { syncPingSentTimes.remove(event.pingSeq) } ?: event.pingOrigMs
        if (t0 > 0L) {
          val t1 = System.currentTimeMillis()
          val rtt = (t1 - t0).coerceAtLeast(0L)
          val rolling = smartSyncBrain.recordRttSample(rtt)
          val sample = sameSceneSync.recordPong(t0 = t0, tRemote = event.sentAtMs, t1 = t1)
          syncController.recordPong(t0 = t0, tRemote = event.sentAtMs, t1 = t1)
          _syncMetrics.update {
            it.copy(
              rttMs = rolling,
              clockOffsetMs = flagshipSync.clockOffsetMs.takeIf { it != 0L } ?: sameSceneSync.clockOffsetMs,
              calibrationSamples = syncController.sampleCount,
            )
          }
          Log.d(TAG, "SYNC_PONG calibrated rtt=${sample.rttMs}ms offset=${sameSceneSync.clockOffsetMs}ms")
        }
      }
      SyncEventType.SMART_HOLD -> {
        // Disabled intentionally to prevent automatic pause ping-pong loops.
      }
      SyncEventType.SMART_RESUME -> {
        _cooperativeHold.value = CooperativeHoldState()
      }
      SyncEventType.SOUNDBOARD -> {
        // Removed in lightweight build; ignore legacy packets gracefully.
      }
      SyncEventType.SCENE_NUDGE -> {
        CinemaHaptics.pulseSceneNudge(getApplication(), hapticsEnabled.value)
        triggerSceneNudgePulse()
        val sender = event.senderName.ifBlank { "Partner" }
        showSceneNudgeToast("👀 $sender says: Look at this scene!")
      }
      SyncEventType.CANVAS_STROKE -> {
        val pkt = CanvasWireCodec.decodeStroke(event.text) ?: return
        val now = System.currentTimeMillis()
        val existing = _liveCanvasState.value.strokes.firstOrNull { it.id == pkt.id }
        val stroke = CanvasStroke(
          id = pkt.id,
          senderId = event.senderId,
          isHostColor = pkt.isHostColor,
          points = pkt.points,
          createdAtMs = existing?.createdAtMs ?: now,
          updatedAtMs = now,
          finished = pkt.finished,
          drawnWhilePaused = pkt.drawnWhilePaused,
          resumeFadeStartMs = 0L,
        )
        _liveCanvasState.update { LiveCanvasRules.upsertStroke(it, stroke) }
      }
      SyncEventType.CANVAS_STAMP -> {
        val pkt = CanvasWireCodec.decodeStamp(event.text) ?: return
        val now = System.currentTimeMillis()
        val stamp = CanvasStamp(
          id = pkt.id,
          nx = pkt.nx,
          ny = pkt.ny,
          stampType = pkt.stampType,
          senderId = event.senderId,
          isMine = false,
          createdAtMs = now,
          catchableUntilMs = now + LiveCanvasRules.CATCH_WINDOW_MS,
        )
        _liveCanvasState.update { LiveCanvasRules.addStamp(it, stamp) }
        if (pkt.stampType == PlayStampType.TOMATO) {
          CinemaHaptics.pulseTomatoSplat(getApplication(), hapticsEnabled.value)
        }
      }
      SyncEventType.CANVAS_BUBBLE -> {
        val pkt = CanvasWireCodec.decodeBubble(event.text) ?: return
        val now = System.currentTimeMillis()
        val bubble = CanvasBubble(
          id = pkt.id,
          nx = pkt.nx,
          ny = pkt.ny,
          caption = pkt.caption,
          senderId = event.senderId,
          isMine = false,
          createdAtMs = now,
        )
        _liveCanvasState.update { LiveCanvasRules.addBubble(it, bubble) }
      }
      SyncEventType.CANVAS_CATCH -> {
        val pkt = CanvasWireCodec.decodeCatch(event.text) ?: return
        val now = System.currentTimeMillis()
        val (updated, burst) = LiveCanvasRules.attemptCatch(
          state = _liveCanvasState.value,
          stampId = pkt.stampId,
          nowMs = now,
          requirePartnerOrigin = false,
        )
        if (burst != null) {
          _liveCanvasState.value = updated
          CinemaHaptics.pulseHeartCatch(getApplication(), hapticsEnabled.value)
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
    // Deduplicate identical consecutive system messages (e.g. rapid join/offline flaps)
    val lastSys = _chatMessages.value.lastOrNull()
    if (lastSys != null && lastSys.isSystem && lastSys.text == text) return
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
      delay(3500L)
      _latestToast.value = null
    }
  }

  private fun spawnReactionBurst(emoji: String, comboStreak: Int) {
    val maxSlots = MAX_CONCURRENT_REACTIONS
    val count = ReactionComboTracker.burstParticleCount(comboStreak)
    val now = System.currentTimeMillis()
    val isCombo = comboStreak >= 2
    val sizePresets = floatArrayOf(54f, 58f, 62f, 64f, 56f, 60f)

    _reactions.update { current ->
      current.toMutableList().also { list ->
        val centerOffset = (count - 1) / 2f
        for (i in 0 until count) {
          val slot = reactionCursor % maxSlots
          reactionCursor++
          val baseLane = ((slot * 0.11f) + 0.08f) % 0.86f
          val fanStep = if (count > 1) (i - centerOffset) * 38f else 0f
          val sizeSp = sizePresets[(slot + i) % sizePresets.size]
          list[slot] = ReactionParticle(
            id = reactionSeq++,
            emoji = emoji,
            laneFraction = baseLane.coerceIn(0.05f, 0.90f),
            spawnedAtMs = now,
            active = true,
            fontSizeSp = sizeSp,
            fanDriftPx = fanStep,
            comboCount = if (isCombo && i == 0) comboStreak else 1,
          )
        }
      }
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
    mediaRef: String = "",
    mediaTitle: String = "",
    text: String = "",
    messageId: String = "",
    pingSeq: Long = 0L,
    pingOrigMs: Long = 0L,
    countdownStartAtMs: Long = 0L,
    note: String = "",
    seq: Long = 0L,
    executeAtMs: Long = 0L,
    replyToMsgId: String? = null,
    replyToSender: String? = null,
    replyToText: String? = null,
    reactionEmoji: String? = null,
    isTypingFlag: Boolean = false,
    sceneTimestampMs: Long? = null,
    effectName: String = "",
    playbackRate: Float = 1.0f,
    isBuffering: Boolean = false,
    syncEpoch: Long = 0L,
    t2Ms: Long = 0L,
    t3Ms: Long = 0L,
    t4Ms: Long = 0L,
    actionSeq: Long = 0L,
    originPeerId: String = selfSenderId,
    sourcePageUrl: String = "",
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
        mediaRef = mediaRef,
        mediaTitle = mediaTitle,
        text = text,
        messageId = messageId,
        pingSeq = pingSeq,
        pingOrigMs = pingOrigMs,
        countdownStartAtMs = countdownStartAtMs,
        note = note,
        seq = seq,
        executeAtMs = executeAtMs,
        replyToMsgId = replyToMsgId,
        replyToSender = replyToSender,
        replyToText = replyToText,
        reactionEmoji = reactionEmoji,
        isTypingFlag = isTypingFlag,
        sceneTimestampMs = sceneTimestampMs,
        effectName = effectName,
        playbackRate = playbackRate,
        isBuffering = isBuffering,
        syncEpoch = syncEpoch,
        t2Ms = t2Ms,
        t3Ms = t3Ms,
        t4Ms = t4Ms,
        actionSeq = actionSeq,
        originPeerId = originPeerId,
        sourcePageUrl = sourcePageUrl,
      ),
    )
  }

  companion object {
    private const val TAG = "CineSyncViewModel"
    private const val MAX_CHAT_HISTORY = 150
    private const val MAX_PENDING_PINGS = 32
  }
}
