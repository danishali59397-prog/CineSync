package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.util.TypedValue
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.example.R
import com.example.audio.CinemaSubtitleStyle
import com.example.audio.SubtitleColorChoice
import com.example.cinema.CanvasStamp
import com.example.cinema.CinemaSleepTimer
import com.example.cinema.ClarityRewindState
import com.example.cinema.IntermissionState
import com.example.cinema.LiveCanvasState
import com.example.cinema.LivePoll
import com.example.cinema.NormalizedPoint
import com.example.cinema.PartnerPresence
import com.example.cinema.PlayBubbleCaption
import com.example.cinema.PlayStampType
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SleepTimerState
import com.example.cinema.SpoilerChatCodec
import com.example.model.ActiveCinemaFx
import com.example.model.ChatMessage
import com.example.model.CinemaFxType
import com.example.model.ConnectionState
import com.example.model.ReactionParticle
import com.example.model.RelayDiagnostics
import com.example.model.RoomSession
import com.example.model.SharedQueueItem
import com.example.model.SyncMetrics
import com.example.model.VideoResizeOption
import com.example.model.WatchMode
import com.example.perf.LowRamPerformanceGuard
import com.example.player.DualSubtitleEngine
import com.example.player.SubtitleCue
import com.example.player.SyncedWebPageHost
import com.example.player.WebPageHandle
import com.example.player.YouTubePlaybackQuality
import com.example.player.YouTubePlayerHandle
import com.example.player.YouTubePlayerHost
import com.example.player.YouTubeQualityPrefs
import com.example.sync.PartnerPresenceSnapshot
import com.example.sync.RoomPresenceStatus
import com.example.sync.VideoBrightnessBoost
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.ChatBubble
import com.example.ui.components.ChatCornerToast
import com.example.ui.components.ChatDrawerOverlay
import com.example.ui.components.CinemaFxMenuButton
import com.example.ui.components.CinemaFxOverlay
import com.example.ui.components.CinemaTypingBar
import androidx.compose.material.icons.rounded.Search
import com.example.ui.components.DiscoveryDrawerOverlay
import com.example.ui.components.NewMessageJumpPill
import com.example.ui.components.PartnerTypingPill
import com.example.ui.components.FloatingReactionsLayer
import com.example.ui.components.IntermissionOverlay
import com.example.ui.components.LiveCinemaPlayOverlay
import com.example.ui.components.LivePollCornerPill
import com.example.ui.components.PointerRipple
import com.example.ui.components.ScreenPointerOverlay
import com.example.ui.components.YouTubeQualityPillButton
import com.example.ui.components.formatShortTime
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.CinemaScrim
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.LockGreen
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.OledSurface
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import com.example.cinema.HighlightSpark
import com.example.cinema.SmartMediaBrain
import com.example.cinema.SyncComboDetector
import com.example.model.HostStreamMode
import com.example.model.StreamQualityPreset
import com.example.stream.TurnServerConfig
import com.example.stream.WebRtcP2pHandle
import com.example.stream.WebRtcP2pVideoHost
import com.example.sync.CooperativeHoldState
import com.example.ui.components.AnimatedFaceEmojiGrid
import com.example.ui.components.HostStreamQualitySelector
import com.example.ui.components.NatFallbackCard
import com.example.ui.components.SeekbarHighlightSparks
import com.example.ui.components.SmartHoldBanner
import com.example.ui.components.SyncComboBurstOverlay
import com.example.ui.components.SyncPulseBadge
import com.example.ui.components.YouTubeBlockedCard
import com.example.ui.theme.WarnAmber
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.LiveMood
import com.example.model.MessageEffect
import com.example.model.ProChatReducer
import com.example.model.ProQuickChip
import com.example.ui.components.CinemaFloatOverlay
import com.example.ui.components.InlineEditMessageDialog
import com.example.ui.components.LiveMoodPill
import com.example.ui.components.NeonDoodlePadDialog
import com.example.ui.components.PinnedMessageStrip
import com.example.ui.components.SyncPulseHeartbeatOverlay
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerRoomScreen(
  session: RoomSession,
  connectionState: ConnectionState,
  exoPlayer: ExoPlayer?,
  ytHandle: YouTubePlayerHandle,
  webPageHandle: WebPageHandle? = null,
  isPlaying: Boolean,
  isBuffering: Boolean,
  isLocked: Boolean,
  inPipMode: Boolean,
  cinemaFocusMode: Boolean,
  isLandscape: Boolean,
  resizeOption: VideoResizeOption,
  subtitleStyle: CinemaSubtitleStyle,
  eyeCareDimFraction: Float,
  skipIntroSeconds: Int,
  nextEpisodeTitle: String,
  nextEpisodeCountdown: Int?,
  syncMetrics: SyncMetrics,
  partnerName: String,
  partnerStatusPill: String,
  nudgeBanner: com.example.ui.NudgeBanner? = null,
  onDismissNudgeBanner: () -> Unit = {},
  partnerIsTyping: Boolean = false,
  selfSenderId: String = "",
  onReactToMessage: (String, String) -> Unit = { _, _ -> },
  onTagScene: () -> Unit = {},
  onJumpToScene: (Long) -> Unit = {},
  selfReady: Boolean,
  partnerReady: Boolean,
  countdownNumber: Int?,
  canControlPlayback: Boolean,
  chatMessages: List<ChatMessage>,
  latestToastMessage: ChatMessage?,
  showChatDrawer: Boolean,
  unreadChatCount: Int = 0,
  reactions: List<ReactionParticle>,
  ytPositionMs: Long = 0L,
  ytPositionMsFlow: StateFlow<Long>? = null,
  ytDurationMs: Long,
  onBackClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekDelta: (Long) -> Unit,
  onSkipIntro: () -> Unit,
  onPlayNextEpisodeNow: () -> Unit,
  onCancelNextEpisode: () -> Unit,
  onToggleReady: () -> Unit,
  onTogglePolicy: () -> Unit,
  onToggleLock: () -> Unit,
  onToggleFocusMode: () -> Unit,
  onToggleFullscreen: () -> Unit,
  onCycleResizeMode: () -> Unit,
  onShareInvite: () -> Unit,
  onOpenSyncRadar: () -> Unit,
  onOpenOffsetSheet: () -> Unit,
  onOpenAudioSheet: () -> Unit,
  onOpenSubtitleSheet: () -> Unit,
  onOpenAudioEnhancerSheet: () -> Unit,
  onOpenBookmarksSheet: () -> Unit,
  onOpenQueueSheet: () -> Unit,
  onToggleChat: () -> Unit,
  onSendChat: (String) -> Unit,
  onSendReaction: (String) -> Unit,
  onCreatePoll: (String, String, String) -> Unit = { _, _, _ -> },
  onTypingChanged: (Boolean) -> Unit = {},
  onYtReady: () -> Unit,
  onYtStateChanged: (stateCode: Int, isPlaying: Boolean, isBuffering: Boolean, posMs: Long, durMs: Long) -> Unit,
  onYtError: (Int) -> Unit,
  ytShowTapToResume: Boolean = false,
  onTapToResumeYouTube: () -> Unit = {},
  // V3 Cinema Soul Props
  pointerModeEnabled: Boolean = false,
  pointerRipples: List<PointerRipple> = emptyList(),
  intermissionState: IntermissionState = IntermissionState(),
  activePoll: LivePoll? = null,
  partnerPresence: PartnerPresence = PartnerPresence.WATCHING,
  nudgeCooldownSec: Int = 0,
  secondarySubCues: List<SubtitleCue> = emptyList(),
  secondarySubEnabled: Boolean = false,
  secondarySubSizeSp: Float = 15f,
  secondarySubColor: SubtitleColorChoice = SubtitleColorChoice.WARM_YELLOW,
  onTogglePointerMode: () -> Unit = {},
  onPointerTap: (Float, Float) -> Unit = { _, _ -> },
  onOpenIntermissionPicker: () -> Unit = {},
  onMarkIntermissionReady: () -> Unit = {},
  onResumeIntermissionNow: () -> Unit = {},
  onVotePoll: (Int) -> Unit = {},
  onDismissPoll: () -> Unit = {},
  onSendNudge: () -> Unit = {},
  onOpenRatingSheet: () -> Unit = {},
  onOpenInviteQrSheet: () -> Unit = {},
  // V4 Master Polish Props
  turboLiteEnabled: Boolean = false,
  portraitTheaterMode: Boolean = false,
  clarityRewindState: ClarityRewindState = ClarityRewindState(),
  sleepTimerState: SleepTimerState = SleepTimerState(),
  customQuickReplies: List<String> = QuickRepliesCodec.DEFAULTS,
  onTogglePortraitTheater: () -> Unit = {},
  onTriggerClarityRewind: () -> Unit = {},
  onOpenSleepTimer: () -> Unit = {},
  onSendSpoilerChat: (String, Boolean) -> Unit = { txt, _ -> onSendChat(txt) },
  onSendChatReply: (String, Boolean, ChatMessage?) -> Unit = { txt, sp, _ -> onSendSpoilerChat(txt, sp) },
  isAppInForeground: Boolean = true,
  // V5 Real-Device Fix Props
  roomPresence: PartnerPresenceSnapshot = PartnerPresenceSnapshot(),
  relayDiagnostics: RelayDiagnostics = RelayDiagnostics(),
  hostSuggestedMovieTitle: String = "",
  onChooseLocalMovie: () -> Unit = {},
  onOpenMoreTools: () -> Unit = {},
  showQuickTypeBarRequest: Boolean = false,
  onConsumeQuickTypeRequest: () -> Unit = {},
  // V5 Host-Only Streaming + Smart Brain + Cinema Fun Props
  webrtcHandle: WebRtcP2pHandle? = null,
  turnConfig: TurnServerConfig = TurnServerConfig(),
  activeStreamQuality: StreamQualityPreset = StreamQualityPreset.SMOOTH_480P,
  natBlocked: Boolean = false,
  youtubeErrorInfo: SmartMediaBrain.YouTubeErrorInfo? = null,
  cooperativeHold: CooperativeHoldState = CooperativeHoldState(),
  activeCombo: SyncComboDetector.ComboEvent? = null,
  highlightSparks: List<HighlightSpark> = emptyList(),
  isInSyncPulse: Boolean = true,
  showDurationMismatchSlider: Boolean = false,
  onWebRtcSignal: (String, String) -> Unit = { _, _ -> },
  onWebRtcPlaybackState: (String, Long, Long) -> Unit = { _, _, _ -> },
  onWebRtcNetworkStats: (Long, Double) -> Unit = { _, _ -> },
  onWebRtcNatBlocked: () -> Unit = {},
  onDismissNatBlocked: () -> Unit = {},
  onOpenSettings: () -> Unit = {},
  onOpenChangeVideo: () -> Unit = {},
  onPlayAnywayFromHold: () -> Unit = {},
  sceneNudgePulseActive: Boolean = false,
  sceneNudgeCooldownSec: Int = 0,
  sceneNudgeToast: String? = null,
  onSendSceneNudge: () -> Unit = {},
  onForceResync: () -> Unit = {},
  onSceneOffsetChange: (Long) -> Unit = {},
  onSelectStreamQuality: (StreamQualityPreset) -> Unit = {},
  sharedQueue: List<SharedQueueItem> = emptyList(),
  onPlayDiscoveryVideo: (com.example.discovery.YouTubeVideoItem) -> Unit = {},
  onPlayDiscoveryDirectLink: (String, String) -> Unit = { _, _ -> },
  onAddToSharedQueue: (com.example.discovery.YouTubeVideoItem) -> Unit = {},
  onPlaySharedQueueItem: (com.example.discovery.SharedQueueItem) -> Unit = {},
  onRemoveFromSharedQueue: (String) -> Unit = {},
  onPlayDiscoveredVideo: (SharedQueueItem) -> Unit = {},
  onQueueDiscoveredVideo: (SharedQueueItem) -> Unit = {},
  onRemoveQueuedVideo: (String) -> Unit = onRemoveFromSharedQueue,
  onSyncWebPage: (String, String) -> Unit = { _, _ -> },
  onPlayDirectStream: (String, String) -> Unit = onPlayDiscoveryDirectLink,
  onPlayDirectStreamMeta: (com.example.flagship.DetectedStream) -> Unit = { stream ->
    onPlayDirectStream(stream.url, stream.title)
  },
  // Pro Watch-Together Chat Props
  pinnedMessageId: String? = null,
  myMood: LiveMood? = null,
  partnerLiveMood: LiveMood? = null,
  cinemaFloatMessage: ChatMessage? = null,
  syncPulseActive: Boolean = false,
  onPinMessage: (String?) -> Unit = {},
  onEditMessage: (String, String) -> Unit = { _, _ -> },
  onUnsendMessage: (String) -> Unit = {},
  onSendWithEffect: (String, Boolean, ChatMessage?, MessageEffect) -> Unit = { txt, sp, rep, _ -> onSendChatReply(txt, sp, rep) },
  onSendDoodle: (String) -> Unit = {},
  onSelectMood: (LiveMood?) -> Unit = {},
  onSendSyncPulse: () -> Unit = {},
  onQuickProChipTap: (ProQuickChip) -> Unit = {},
  onGetCurrentPositionMs: (() -> Long)? = null,
  onDismissCinemaFloat: () -> Unit = {},
  // Synced Cinema FX Overlays
  activeCinemaFx: ActiveCinemaFx? = null,
  fxCooldownUntilMs: Long = 0L,
  onTriggerCinemaFx: (CinemaFxType) -> Unit = {},
  onClearCinemaFx: (String?) -> Unit = {},
  // Flagship Sub-Second Sync
  syncStatusBadge: String = "",
  onWebPageVideoSyncEvent: (String, Long) -> Unit = { _, _ -> },
  activeYtQualityRaw: String = "",
  onYtQualityChanged: (String) -> Unit = {},
  onSelectExoQualityCap: (YouTubePlaybackQuality) -> Unit = {},
  onSendTimestamp: (() -> Unit)? = null,
  sessionWebTabUrl: String = "https://www.google.com",
  sessionWebTabState: android.os.Bundle? = null,
  onUpdateWebTabUrl: (String) -> Unit = {},
  onSaveWebTabState: (android.os.Bundle) -> Unit = {},
  // Live Cinema Play Mode
  liveCanvasState: LiveCanvasState = LiveCanvasState(),
  playModeEnabled: Boolean = false,
  onTogglePlayMode: () -> Unit = {},
  onCanvasStrokeStream: (String, List<NormalizedPoint>, Boolean) -> Unit = { _, _, _ -> },
  onCanvasPlaceStamp: (Float, Float, PlayStampType) -> Unit = { _, _, _ -> },
  onCanvasPlaceBubble: (Float, Float, PlayBubbleCaption) -> Unit = { _, _, _ -> },
  onCanvasCatchStamp: (CanvasStamp) -> Unit = {},
  onCanvasPruneExpired: (Long) -> Unit = {},
  onClearLiveCanvas: () -> Unit = {},
  onCanvasPlaybackChanged: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var showDiscoveryDrawer by remember { mutableStateOf(false) }
  var showDoodlePad by remember { mutableStateOf(false) }
  var portraitEditingMessage by remember { mutableStateOf<ChatMessage?>(null) }
  val fallbackWebPageHandle = remember { WebPageHandle() }
  val syncedWebPageHandle = webPageHandle ?: fallbackWebPageHandle
  val view = LocalView.current
  val audioManager = remember(context) {
    context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  }

  // Proper Immersive Mode in Landscape Fullscreen; visible system bars in Portrait
  LaunchedEffect(isLandscape, inPipMode) {
    val window = (context as? Activity)?.window ?: return@LaunchedEffect
    val controller = WindowCompat.getInsetsController(window, view)
    if (isLandscape && !inPipMode) {
      controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      controller.show(WindowInsetsCompat.Type.systemBars())
    }
  }
  DisposableEffect(Unit) {
    onDispose {
      (context as? Activity)?.window?.let { win ->
        WindowCompat.getInsetsController(win, view).show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  var hudVisible by remember { mutableStateOf(!isPlaying) }
  var isScrubbing by remember { mutableStateOf(false) }
  var isQualityMenuOpen by remember { mutableStateOf(false) }
  var ytPreferredQuality by remember(context) { mutableStateOf(YouTubeQualityPrefs.load(context)) }
  var brightnessBoost by remember { mutableStateOf(VideoBrightnessBoost.NORMAL) }
  val isExoPlayerMode = session.watchMode != WatchMode.YOUTUBE &&
    session.watchMode != WatchMode.WEB_PAGE &&
    session.hostStreamMode != HostStreamMode.REMOTE_P2P_WEBRTC
  val lifecycleOwner = LocalLifecycleOwner.current
  var showRelayDebug by remember { mutableStateOf(false) }
  var showQuickTypeBar by remember { mutableStateOf(false) }
  var portraitReplyingTo by remember { mutableStateOf<ChatMessage?>(null) }
  var portraitExtrasTrayOpen by remember { mutableStateOf(false) }
  var portraitFocusTick by remember { mutableIntStateOf(0) }
  var portraitHighlightId by remember { mutableStateOf<String?>(null) }
  var portraitShowNewMsgPill by remember { mutableStateOf(false) }
  var portraitTypingToast by remember { mutableStateOf<ChatMessage?>(null) }
  var htmlFullscreenView by remember { mutableStateOf<View?>(null) }
  var htmlFullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
  BackHandler(enabled = htmlFullscreenView != null) {
    val cb = htmlFullscreenCallback
    htmlFullscreenView = null
    htmlFullscreenCallback = null
    runCatching { cb?.onCustomViewHidden() }
    val activity = context as? Activity
    if (activity != null && !isLandscape) {
      activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
      WindowCompat.getInsetsController(activity.window, view).show(WindowInsetsCompat.Type.systemBars())
    }
  }
  var cachedPortraitContainerHeight by remember { mutableStateOf(0.dp) }
  var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var isAutoDimmed by remember { mutableStateOf(false) }
  var savedBrightnessBeforeDim by remember { mutableFloatStateOf(-1f) }
  var containerSize by remember { mutableStateOf(IntSize(1, 1)) }
  var pinchScale by remember { mutableFloatStateOf(1f) }
  var zoomPillLabel by remember { mutableStateOf("") }
  var doubleTapSide by remember { mutableIntStateOf(0) }
  var doubleTapBurstTick by remember { mutableIntStateOf(0) }
  val doubleTapAnim = remember { Animatable(0f) }
  var gestureHudLabel by remember { mutableStateOf("") }
  var gestureHudProgress by remember { mutableFloatStateOf(0f) }
  var brightnessFraction by remember {
    val activity = context as? Activity
    val current = activity?.window?.attributes?.screenBrightness ?: 0.5f
    mutableFloatStateOf(if (current in 0f..1f) current else 0.5f)
  }

  LaunchedEffect(showQuickTypeBarRequest) {
    if (showQuickTypeBarRequest) {
      showQuickTypeBar = true
      onConsumeQuickTypeRequest()
    }
  }

  fun restoreBrightnessIfDimmed() {
    if (isAutoDimmed) {
      (context as? Activity)?.window?.let { win ->
        val lp = win.attributes
        lp.screenBrightness = savedBrightnessBeforeDim
        win.attributes = lp
      }
      isAutoDimmed = false
    }
  }

  fun resetWindowBrightnessToSystem() {
    (context as? Activity)?.window?.let { win ->
      val lp = win.attributes
      if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        win.attributes = lp
      }
    }
  }

  // Per-device movie-area-only brightness boost (never synced to partner).
  LaunchedEffect(brightnessBoost, session.watchMode, session.mediaRef, isAppInForeground) {
    val css = brightnessBoost.cssFilter()
    when (session.watchMode) {
      WatchMode.YOUTUBE -> {
        ytHandle.setBrightnessFilter(css)
        resetWindowBrightnessToSystem()
      }
      WatchMode.WEB_PAGE -> {
        syncedWebPageHandle.setVideoBrightnessFilter(css)
        resetWindowBrightnessToSystem()
      }
      else -> {
        if (isExoPlayerMode && isAppInForeground && brightnessBoost.isBoosted) {
          (context as? Activity)?.window?.let { win ->
            val lp = win.attributes
            lp.screenBrightness = brightnessBoost.windowBrightness
            win.attributes = lp
          }
        } else {
          resetWindowBrightnessToSystem()
        }
      }
    }
  }

  // Always restore system brightness on ON_STOP and room exit (battery & OLED safety).
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        resetWindowBrightnessToSystem()
        onClearLiveCanvas()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      ytHandle.setBrightnessFilter("none")
      syncedWebPageHandle.setVideoBrightnessFilter("none")
      resetWindowBrightnessToSystem()
      onClearLiveCanvas()
    }
  }

  LaunchedEffect(isPlaying) {
    onCanvasPlaybackChanged(isPlaying)
  }

  LaunchedEffect(isPlaying, intermissionState.active, lastInteractionMs) {
    if (isPlaying && !intermissionState.active) {
      restoreBrightnessIfDimmed()
    } else {
      delay(45_000L)
      (context as? Activity)?.window?.let { win ->
        if (!isAutoDimmed) {
          savedBrightnessBeforeDim = win.attributes.screenBrightness
          val lp = win.attributes
          lp.screenBrightness = 0.08f
          win.attributes = lp
          isAutoDimmed = true
        }
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose { restoreBrightnessIfDimmed() }
  }

  // Calm single HUD auto-hide timer: 3500ms while playing (stays visible while paused or actively scrubbing)
  LaunchedEffect(hudVisible, isPlaying, isScrubbing, isQualityMenuOpen, showChatDrawer, showQuickTypeBar, isLocked, playModeEnabled, lastInteractionMs) {
    if (hudVisible && isPlaying && !isScrubbing && !isQualityMenuOpen && !showChatDrawer && !showQuickTypeBar && !isLocked && !playModeEnabled) {
      delay(3_500L)
      hudVisible = false
    }
  }
  LaunchedEffect(gestureHudLabel) {
    if (gestureHudLabel.isNotEmpty()) {
      delay(1_200L)
      gestureHudLabel = ""
    }
  }
  LaunchedEffect(doubleTapBurstTick) {
    if (doubleTapBurstTick > 0) {
      doubleTapAnim.snapTo(0f)
      doubleTapAnim.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
      )
      doubleTapSide = 0
      doubleTapAnim.snapTo(0f)
    }
  }
  LaunchedEffect(zoomPillLabel) {
    if (zoomPillLabel.isNotEmpty()) {
      delay(1_500L)
      zoomPillLabel = ""
    }
  }
  LaunchedEffect(portraitHighlightId) {
    if (portraitHighlightId != null) {
      delay(1_200L)
      portraitHighlightId = null
    }
  }

  // Strictly draw-phase scale (never recreates or reloads WebView or SurfaceView!)
  val effectiveZoom = (resizeOption.scaleFactor * pinchScale).coerceIn(1.0f, 2.0f)
  val videoScaleModifier = Modifier.graphicsLayer {
    scaleX = effectiveZoom
    scaleY = effectiveZoom
  }

  val isFullscreenOrPip = isLandscape || inPipMode
  val letterboxBg = if (turboLiteEnabled) ComposeColor.Black else OledObsidian
  val needsGuestLocalMovie = !session.isSolo && !session.isHost &&
    session.watchMode == WatchMode.LOCAL && session.mediaRef.isBlank()
  val isImeVisible = WindowInsets.isImeVisible
  val reversedChatMessages = remember(chatMessages) { chatMessages.asReversed() }
  val latestMineMsgId by remember(chatMessages) {
    derivedStateOf { chatMessages.lastOrNull { it.isMine && !it.isSystem }?.id }
  }
  val chatListState = rememberLazyListState()
  val portraitScope = rememberCoroutineScope()
  val portraitNearBottom by remember {
    derivedStateOf { chatListState.firstVisibleItemIndex <= 1 }
  }

  LaunchedEffect(chatMessages.size) {
    if (isFullscreenOrPip || chatMessages.isEmpty()) return@LaunchedEffect
    val latest = chatMessages.last()
    if (latest.isMine || portraitNearBottom) {
      portraitShowNewMsgPill = false
      chatListState.animateScrollToItem(0)
    } else if (!latest.isSystem) {
      portraitShowNewMsgPill = true
    }
  }
  LaunchedEffect(isFullscreenOrPip) {
    if (isFullscreenOrPip) {
      portraitExtrasTrayOpen = false
    }
  }
  LaunchedEffect(portraitNearBottom) {
    if (portraitNearBottom) portraitShowNewMsgPill = false
  }
  LaunchedEffect(latestToastMessage?.id, isImeVisible, isFullscreenOrPip) {
    if (!isFullscreenOrPip && isImeVisible && latestToastMessage != null) {
      val incoming = latestToastMessage
      portraitTypingToast = incoming
      delay(3_500L)
      if (portraitTypingToast?.id == incoming.id) {
        portraitTypingToast = null
      }
    } else if (!isImeVisible || isFullscreenOrPip) {
      portraitTypingToast = null
    }
  }

  val videoTopPadding by animateDpAsState(
    targetValue = if (!isFullscreenOrPip && isImeVisible) 0.dp else 56.dp,
    animationSpec = tween(durationMillis = 180),
    label = "portrait_video_top_padding",
  )

  // Single root tree: Slot 0 of Column ALWAYS holds the exact same video surface instance
  // across Portrait, Landscape Fullscreen, AND PiP so WebView/SurfaceView is NEVER recreated.
  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(if (isFullscreenOrPip) letterboxBg else OledObsidian)
      .then(
        if (!isFullscreenOrPip) {
          Modifier.statusBarsPadding()
        } else {
          Modifier
        },
      )
      .pointerInput(Unit) {
        detectTapGestures {
          lastInteractionMs = System.currentTimeMillis()
          restoreBrightnessIfDimmed()
        }
      },
  ) {
    if (!isFullscreenOrPip && !isImeVisible && maxHeight > 400.dp) {
      cachedPortraitContainerHeight = maxHeight
    }
    val refPortraitHeight = if (cachedPortraitContainerHeight > 0.dp) cachedPortraitContainerHeight else maxHeight
    val basePortraitVideoHeight = if (cinemaFocusMode && !isFullscreenOrPip) {
      (refPortraitHeight * 0.78f).coerceAtLeast(320.dp)
    } else {
      (refPortraitHeight * 0.38f).coerceIn(280.dp, 340.dp)
    }
    val minBottomTypingSpace = if (portraitReplyingTo != null) 114.dp else 72.dp
    val portraitVideoHeight = if (isImeVisible && maxHeight > 0.dp && !cinemaFocusMode) {
      basePortraitVideoHeight.coerceAtMost((maxHeight - minBottomTypingSpace).coerceAtLeast(180.dp))
    } else {
      basePortraitVideoHeight
    }

    // LAYER 1: Persistent video surface at fixed Column slot 0 + Portrait lower panel
    Column(modifier = Modifier.fillMaxSize()) {
      key("persistent_video_surface") {
        val videoBoxModifier = if (!isFullscreenOrPip) {
          if (session.watchMode == WatchMode.WEB_PAGE) {
            Modifier
              .fillMaxWidth()
              .padding(top = videoTopPadding)
              .aspectRatio(16f / 9f)
              .background(ComposeColor.Black)
              .onSizeChanged { containerSize = it }
          } else {
            Modifier
              .fillMaxWidth()
              .padding(top = videoTopPadding)
              .height(portraitVideoHeight)
              .background(ComposeColor.Black)
              .onSizeChanged { containerSize = it }
          }
        } else {
          Modifier
            .fillMaxSize()
            .background(letterboxBg)
            .onSizeChanged { containerSize = it }
        }

        Box(modifier = videoBoxModifier.clipToBounds()) {
          // ---- SINGLE PERSISTENT VIDEO HOST ----
          if (session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC && webrtcHandle != null) {
            WebRtcP2pVideoHost(
              isHost = session.isHost,
              hostMovieUri = session.mediaRef,
              qualityPreset = activeStreamQuality,
              turnConfig = turnConfig,
              handle = webrtcHandle,
              onSignal = onWebRtcSignal,
              onPlaybackState = onWebRtcPlaybackState,
              onNetworkStats = onWebRtcNetworkStats,
              onNatBlocked = onWebRtcNatBlocked,
              modifier = Modifier
                .fillMaxSize()
                .then(videoScaleModifier),
            )
          } else if (session.watchMode == WatchMode.YOUTUBE && session.mediaRef.isNotBlank()) {
            YouTubePlayerHost(
              videoId = session.mediaRef,
              handle = ytHandle,
              inPipMode = inPipMode,
              initialQuality = ytPreferredQuality,
              onReady = onYtReady,
              onStateChanged = onYtStateChanged,
              onError = onYtError,
              onQualityChanged = onYtQualityChanged,
              modifier = Modifier
                .fillMaxSize()
                .then(videoScaleModifier),
            )
          } else if (session.watchMode == WatchMode.WEB_PAGE && session.mediaRef.isNotBlank()) {
            SyncedWebPageHost(
              url = session.mediaRef,
              handle = syncedWebPageHandle,
              showReloadPill = true,
              isFullscreen = isFullscreenOrPip,
              enableCinemaVideoLock = true,
              wipeOnDispose = true,
              onToggleFullscreen = onToggleFullscreen,
              onCustomFullscreenViewChanged = { fsView, cb ->
                htmlFullscreenView = fsView
                htmlFullscreenCallback = cb
              },
              onDirectStreamDetectedMeta = { stream ->
                onPlayDirectStreamMeta(stream)
              },
              onVideoSyncEvent = onWebPageVideoSyncEvent,
              modifier = Modifier.fillMaxSize(),
            )
          } else if (session.watchMode != WatchMode.YOUTUBE && exoPlayer != null && session.mediaRef.isNotBlank()) {
            ExoSurfaceViewWithSubtitles(
              player = exoPlayer,
              subtitleStyle = subtitleStyle,
              resizeOption = resizeOption,
              modifier = Modifier
                .fillMaxSize()
                .then(videoScaleModifier),
            )
          } else {
            // Empty state waiting for host link or guest file choice
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(ComposeColor(0xFF0A0C12)),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
              ) {
                if (needsGuestLocalMovie) {
                  Text(
                    text = if (roomPresence.isPartnerOnline) "Connected to Host" else "Room ${session.roomCode}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (roomPresence.isPartnerOnline) LockGreen else WarnAmber,
                  )
                  Text(
                    text = if (hostSuggestedMovieTitle.isNotBlank()) {
                      "Pick your copy of “$hostSuggestedMovieTitle”"
                    } else {
                      "Pick your downloaded movie to sync"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Button(
                    onClick = onChooseLocalMovie,
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .testTag("guest_choose_movie_button"),
                  ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Choose Movie")
                  }
                } else {
                  CircularProgressIndicator(color = SyncCyan, modifier = Modifier.size(28.dp))
                  Text(
                    text = when {
                      !relayDiagnostics.isConnected && relayDiagnostics.hasError ->
                        "Relay unreachable — check internet or tap badge"
                      !relayDiagnostics.isConnected ->
                        "Connecting to cloud relay…"
                      !roomPresence.isPartnerOnline ->
                        "Waiting for Host (1/2) • Code: ${session.roomCode}"
                      else ->
                        "Connected (2/2) — Loading Host video…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          if (eyeCareDimFraction > 0.01f) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(ComposeColor(0xFFFFA000).copy(alpha = eyeCareDimFraction * 0.42f)),
            )
          }
          // Real left-edge brightness dim overlay (0f..0.70f dark scrim) — disabled in WEB_PAGE mode
          if (session.watchMode != WatchMode.WEB_PAGE && brightnessFraction < 0.99f) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(ComposeColor.Black.copy(alpha = ((1f - brightnessFraction).coerceIn(0f, 1f) * 0.70f))),
            )
          }

          // Skip all HUD/chrome layers in Picture-in-Picture mode
          if (!inPipMode) {
            if (secondarySubEnabled && secondarySubCues.isNotEmpty() && session.watchMode != WatchMode.YOUTUBE) {
              DualSubtitleTopOverlay(
                exoPlayer = exoPlayer,
                cues = secondarySubCues,
                delayMs = subtitleStyle.delayMs,
                sizeSp = secondarySubSizeSp,
                colorChoice = secondarySubColor,
                modifier = Modifier
                  .align(Alignment.TopCenter)
                  .padding(top = if (isLandscape && hudVisible) 64.dp else 10.dp, start = 14.dp, end = 14.dp),
              )
            }

            if (!cinemaFocusMode) {
              FloatingReactionsLayer(particles = reactions, modifier = Modifier.fillMaxSize())
            }
            if (activeCombo != null) {
              SyncComboBurstOverlay(
                combo = activeCombo,
                turboLiteEnabled = turboLiteEnabled,
                modifier = Modifier.fillMaxSize(),
              )
            }
            if (pointerRipples.isNotEmpty()) {
              ScreenPointerOverlay(ripples = pointerRipples, modifier = Modifier.fillMaxSize())
            }

            // Single unified gesture layer (disabled in WEB_PAGE mode so Cloudflare & web controls receive native touches!)
            if (session.watchMode != WatchMode.WEB_PAGE) Box(
              modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked, canControlPlayback, pointerModeEnabled, containerSize) {
                  detectTapGestures(
                    onTap = { offset ->
                      lastInteractionMs = System.currentTimeMillis()
                      restoreBrightnessIfDimmed()
                      if (pointerModeEnabled && !isLocked) {
                        onPointerTap(
                          offset.x / containerSize.width.coerceAtLeast(1),
                          offset.y / containerSize.height.coerceAtLeast(1),
                        )
                      } else {
                        hudVisible = !hudVisible
                      }
                    },
                    onDoubleTap = { offset ->
                      lastInteractionMs = System.currentTimeMillis()
                      restoreBrightnessIfDimmed()
                      if (isLocked || pointerModeEnabled) return@detectTapGestures
                      val leftBound = containerSize.width * 0.35f
                      val rightBound = containerSize.width * 0.65f
                      if (offset.x in leftBound..rightBound) {
                        if (pinchScale > 1.04f) {
                          pinchScale = 1.0f
                          zoomPillLabel = "Zoom: ${resizeOption.label}"
                        } else if (canControlPlayback) {
                          onPlayPauseClick()
                        }
                        return@detectTapGestures
                      }
                      if (!canControlPlayback) return@detectTapGestures
                      if (offset.x < leftBound) {
                        onSeekDelta(-10_000L)
                        doubleTapSide = -1
                        doubleTapBurstTick++
                      } else if (offset.x > rightBound) {
                        onSeekDelta(10_000L)
                        doubleTapSide = 1
                        doubleTapBurstTick++
                      }
                    },
                  )
                }
                .pointerInput(isLocked, pointerModeEnabled, containerSize) {
                  if (isLocked || pointerModeEnabled) return@pointerInput
                  var startX = 0f
                  detectVerticalDragGestures(
                    onDragStart = { start -> startX = start.x },
                    onVerticalDrag = { _, dragAmount ->
                      val delta = -dragAmount / containerSize.height.coerceAtLeast(1)
                      if (startX < containerSize.width * 0.5f) {
                        val next = (brightnessFraction + delta * 1.4f).coerceIn(0.05f, 1f)
                        brightnessFraction = next
                        (context as? Activity)?.window?.let { win ->
                          val lp = win.attributes
                          lp.screenBrightness = next
                          win.attributes = lp
                        }
                        gestureHudLabel = "Brightness"
                        gestureHudProgress = next
                      } else if (audioManager != null) {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val frac = (curVol.toFloat() / maxVol + delta * 1.8f).coerceIn(0f, 1f)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (frac * maxVol).toInt(), 0)
                        gestureHudLabel = "Volume"
                        gestureHudProgress = frac
                      }
                    },
                  )
                }
                .then(
                  if (!isLocked) {
                    Modifier.pointerInput(isLocked, resizeOption) {
                      detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                          val next = (pinchScale * zoom).coerceIn(1.0f, 2.0f)
                          pinchScale = next
                          val pct = (resizeOption.scaleFactor * next).coerceIn(1.0f, 2.0f)
                          zoomPillLabel = "Zoom: ${String.format(java.util.Locale.US, "%.1fx", pct)}"
                        }
                      }
                    }
                  } else {
                    Modifier
                  },
                ),
            )

            // Scrim: strictly transparent when HUD hidden, max 0.30f alpha when visible (smooth 180ms fade)
            val scrimColor by animateColorAsState(
              targetValue = if (hudVisible && !isLocked && session.mediaRef.isNotBlank()) {
                ComposeColor.Black.copy(alpha = 0.28f)
              } else {
                ComposeColor.Transparent
              },
              animationSpec = tween(durationMillis = 180),
              label = "hudScrimFade",
            )
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(scrimColor),
            )

            if (isBuffering && session.mediaRef.isNotBlank()) {
              CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                  .align(Alignment.Center)
                  .size(if (isLandscape) 40.dp else 32.dp),
              )
            }

            if (doubleTapSide != 0 && doubleTapAnim.value > 0.001f) {
              DoubleTapSeekRipple(
                isForward = doubleTapSide > 0,
                progress = doubleTapAnim.value,
                modifier = Modifier.fillMaxSize(),
              )
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = gestureHudLabel.isNotEmpty(),
              enter = fadeIn(),
              exit = fadeOut(),
              modifier = Modifier
                .align(if (isLandscape) Alignment.TopCenter else Alignment.CenterEnd)
                .padding(
                  top = if (isLandscape) 60.dp else 0.dp,
                  end = if (isLandscape) 0.dp else 10.dp,
                ),
            ) {
              Surface(
                color = GlassPillSurface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = if (gestureHudLabel == "Brightness") Icons.Rounded.Brightness6 else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "$gestureHudLabel ${(gestureHudProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = ComposeColor.White,
                  )
                }
              }
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = zoomPillLabel.isNotEmpty(),
              enter = fadeIn(tween(150)),
              exit = fadeOut(tween(150)),
              modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isLandscape) 60.dp else 10.dp),
            ) {
              Surface(
                color = GlassPillSurface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ComposeColor.White.copy(alpha = 0.12f)),
                modifier = Modifier.testTag("video_zoom_pill"),
              ) {
                Text(
                  text = zoomPillLabel,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = SyncCyan,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
              }
            }

            // Strictly eventId-keyed auto-dismiss so playback ticks NEVER restart the 2.2s timer
            LaunchedEffect(nudgeBanner?.eventId) {
              val currentId = nudgeBanner?.eventId ?: return@LaunchedEffect
              delay(2_200L)
              onDismissNudgeBanner()
            }

            // 1.5s glowing cinema border pulse around the video container on partner "👀 Look!" nudge
            androidx.compose.animation.AnimatedVisibility(
              visible = sceneNudgePulseActive,
              enter = fadeIn(tween(150)),
              exit = fadeOut(tween(300)),
              modifier = Modifier.fillMaxSize(),
            ) {
              val borderTransition = rememberInfiniteTransition(label = "scene_nudge_border")
              val borderAlpha by borderTransition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(tween(260), RepeatMode.Reverse),
                label = "scene_nudge_alpha",
              )
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .border(
                    width = 3.5.dp,
                    brush = Brush.linearGradient(
                      listOf(
                        SyncCyan.copy(alpha = borderAlpha),
                        ComposeColor(0xFFFFD54F).copy(alpha = borderAlpha),
                        CinemaCoral.copy(alpha = borderAlpha),
                      ),
                    ),
                    shape = RoundedCornerShape(if (isLandscape) 0.dp else 12.dp),
                  )
                  .testTag("scene_nudge_border_pulse"),
              )
            }

            // Single non-overlapping top-center transient status toast (priority: Scene Nudge > Nudge > Partner/Sync)
            val sceneToast = sceneNudgeToast.orEmpty()
            val toastText = if (session.isSolo) {
              ""
            } else {
              sceneToast
                .ifBlank { nudgeBanner?.text.orEmpty() }
                .ifBlank { partnerStatusPill }
            }
            val isNudgeToast = sceneToast.isNotBlank() || nudgeBanner != null
            androidx.compose.animation.AnimatedVisibility(
              visible = toastText.isNotBlank(),
              enter = fadeIn(tween(180)),
              exit = fadeOut(tween(180)),
              modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isLandscape) 58.dp else 8.dp, start = 16.dp, end = 16.dp),
            ) {
              val toastColor = when {
                sceneToast.isNotBlank() -> ComposeColor(0xFFFFD54F)
                isNudgeToast -> SyncCyan
                toastText.contains("joined", ignoreCase = true) || toastText.contains("Synced", ignoreCase = true) -> LockGreen
                toastText.contains("left", ignoreCase = true) || toastText.contains("offline", ignoreCase = true) -> CinemaCoral
                else -> WarnAmber
              }
              Surface(
                onClick = { onDismissNudgeBanner() },
                color = GlassPillSurface,
                border = BorderStroke(0.8.dp, toastColor.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("transient_status_toast"),
              ) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                  Text(
                    text = toastText,
                    style = MaterialTheme.typography.labelSmall,
                    color = toastColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            // Non-blocking "Tap to Resume" chip if YouTube stays stuck in -1 / 3 > 10s while playing
            androidx.compose.animation.AnimatedVisibility(
              visible = ytShowTapToResume && session.watchMode == WatchMode.YOUTUBE && session.mediaRef.isNotBlank(),
              enter = fadeIn(),
              exit = fadeOut(),
              modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isLandscape && hudVisible) 88.dp else 14.dp),
            ) {
              Surface(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  onTapToResumeYouTube()
                },
                color = CinemaCoral,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("yt_tap_to_resume_chip"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = OledObsidian, modifier = Modifier.size(18.dp))
                  Text(
                    text = "Tap to Resume",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = OledObsidian,
                  )
                }
              }
            }

            // Portrait-only tap-to-show overlay HUD (center transport + bottom gradient scrim seekbar/zoom/Full)
            if (!isLandscape) {
              androidx.compose.animation.AnimatedVisibility(
                visible = hudVisible && !isLocked && session.mediaRef.isNotBlank(),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(160)),
                modifier = Modifier.fillMaxSize(),
              ) {
                Box(modifier = Modifier.fillMaxSize()) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                      .align(Alignment.TopEnd)
                      .padding(top = 4.dp, end = 6.dp),
                  ) {
                    VideoBrightnessPillButton(
                      boost = brightnessBoost,
                      onCycle = {
                        brightnessBoost = brightnessBoost.next()
                        lastInteractionMs = System.currentTimeMillis()
                      },
                    )
                    if (session.watchMode == WatchMode.YOUTUBE || isExoPlayerMode) {
                      YouTubeQualityPillButton(
                        selectedQuality = ytPreferredQuality,
                        activeQualityRaw = if (session.watchMode == WatchMode.YOUTUBE) activeYtQualityRaw else "",
                        onSelectQuality = { quality ->
                          ytPreferredQuality = quality
                          YouTubeQualityPrefs.save(context, quality)
                          if (session.watchMode == WatchMode.YOUTUBE) {
                            ytHandle.setPlaybackQuality(quality)
                          } else {
                            onSelectExoQualityCap(quality)
                          }
                          lastInteractionMs = System.currentTimeMillis()
                        },
                        onMenuExpandedChange = { open ->
                          isQualityMenuOpen = open
                          lastInteractionMs = System.currentTimeMillis()
                        },
                      )
                    }
                  }
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.align(Alignment.Center),
                  ) {
                    Surface(
                      onClick = {
                        lastInteractionMs = System.currentTimeMillis()
                        if (canControlPlayback) {
                          onSeekDelta(-10_000L)
                          doubleTapSide = -1
                          doubleTapBurstTick++
                        }
                      },
                      color = CinemaScrim,
                      shape = CircleShape,
                      modifier = Modifier.size(48.dp).testTag("rewind_10_button"),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Replay10, contentDescription = stringResource(R.string.cd_rewind_10), tint = ComposeColor.White)
                      }
                    }
                    Surface(
                      onClick = {
                        lastInteractionMs = System.currentTimeMillis()
                        if (canControlPlayback) onPlayPauseClick()
                      },
                      color = CinemaCoral.copy(alpha = if (canControlPlayback) 0.94f else 0.45f),
                      shape = CircleShape,
                      modifier = Modifier.size(58.dp).testTag("play_pause_button"),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(
                          if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                          contentDescription = stringResource(R.string.cd_play_pause),
                          tint = OledObsidian,
                          modifier = Modifier.size(34.dp),
                        )
                      }
                    }
                    Surface(
                      onClick = {
                        lastInteractionMs = System.currentTimeMillis()
                        if (canControlPlayback) {
                          onSeekDelta(10_000L)
                          doubleTapSide = 1
                          doubleTapBurstTick++
                        }
                      },
                      color = CinemaScrim,
                      shape = CircleShape,
                      modifier = Modifier.size(48.dp).testTag("forward_10_button"),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Forward10, contentDescription = stringResource(R.string.cd_forward_10), tint = ComposeColor.White)
                      }
                    }
                  }

                  // Subtle bottom gradient scrim with elapsed, seekbar, duration, Fit/Fill zoom, and dark-pill Full button
                  Box(
                    modifier = Modifier
                      .align(Alignment.BottomCenter)
                      .fillMaxWidth()
                      .background(
                        Brush.verticalGradient(
                          listOf(
                            ComposeColor.Transparent,
                            ComposeColor(0xBD07090F),
                          ),
                        ),
                      )
                      .padding(start = 10.dp, end = 8.dp, top = 20.dp, bottom = 6.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                      Box(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                          SeekbarHighlightSparks(
                            sparks = highlightSparks,
                            durationMs = if (session.watchMode == WatchMode.YOUTUBE || session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
                              ytDurationMs
                            } else {
                              syncMetrics.localDurationMs
                            },
                            modifier = Modifier.padding(horizontal = 42.dp),
                          )
                          IsolatedSeekBar(
                            exoPlayer = exoPlayer,
                            watchMode = if (session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) WatchMode.YOUTUBE else session.watchMode,
                            ytPositionMs = ytPositionMs,
                            ytPositionMsFlow = ytPositionMsFlow,
                            ytDurationMs = ytDurationMs,
                            enabled = canControlPlayback && (session.mediaRef.isNotBlank() || session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC),
                            onSeekTo = onSeekTo,
                            onScrubStateChanged = { scrubbing ->
                              isScrubbing = scrubbing
                              lastInteractionMs = System.currentTimeMillis()
                            },
                          )
                        }
                      }
                      IconButton(
                        onClick = {
                          lastInteractionMs = System.currentTimeMillis()
                          val all = VideoResizeOption.entries
                          val nextOption = all[(all.indexOf(resizeOption) + 1) % all.size]
                          pinchScale = 1.0f
                          zoomPillLabel = "Zoom: ${nextOption.label}"
                          onCycleResizeMode()
                        },
                        modifier = Modifier.testTag("portrait_resize_zoom_button"),
                      ) {
                        Icon(
                          imageVector = Icons.Rounded.AspectRatio,
                          contentDescription = "Cycle Fit/Fill zoom",
                          tint = if (resizeOption != VideoResizeOption.FIT || pinchScale > 1.04f) SyncCyan else ComposeColor.White,
                          modifier = Modifier.size(20.dp),
                        )
                      }
                      Surface(
                        onClick = {
                          lastInteractionMs = System.currentTimeMillis()
                          onToggleFullscreen()
                        },
                        color = OledSurfaceElevated.copy(alpha = 0.88f),
                        border = BorderStroke(0.8.dp, OledBorder),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                          .heightIn(min = 48.dp)
                          .testTag("fullscreen_button"),
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                          Icon(
                            Icons.Rounded.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = ComposeColor.White,
                            modifier = Modifier.size(18.dp),
                          )
                          Text(
                            text = "Full",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ComposeColor.White,
                          )
                        }
                      }
                    }
                  }
                }
              }

              // Non-blocking 1-line incoming message preview pill while typing in Portrait
              val typingPreview = portraitTypingToast
              androidx.compose.animation.AnimatedVisibility(
                visible = isImeVisible && typingPreview != null,
                enter = fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 2 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
                modifier = Modifier
                  .align(Alignment.BottomStart)
                  .padding(start = 10.dp, end = 10.dp, bottom = if (hudVisible) 66.dp else 10.dp),
              ) {
                if (typingPreview != null) {
                  val previewSpoiler = SpoilerChatCodec.isSpoiler(typingPreview.text)
                  Surface(
                    color = GlassPillSurface,
                    border = BorderStroke(0.8.dp, SyncCyan.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                      .widthIn(max = 290.dp)
                      .testTag("portrait_typing_incoming_pill"),
                  ) {
                    Text(
                      text = if (previewSpoiler) {
                        "💬 ${typingPreview.senderName}: Spoiler message"
                      } else {
                        "💬 ${typingPreview.senderName}: ${typingPreview.text}"
                      },
                      style = MaterialTheme.typography.labelMedium,
                      color = if (previewSpoiler) MaterialTheme.colorScheme.error else ComposeColor.White,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                  }
                }
              }
            }

            if (countdownNumber != null && countdownNumber > 0) {
              Surface(
                color = OledObsidian.copy(alpha = 0.86f),
                border = BorderStroke(2.dp, CinemaCoral),
                shape = CircleShape,
                modifier = Modifier
                  .align(Alignment.Center)
                  .size(if (isLandscape) 120.dp else 86.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                      text = "$countdownNumber",
                      style = if (isLandscape) MaterialTheme.typography.displayLarge.copy(fontSize = 48.sp) else MaterialTheme.typography.displaySmall,
                      color = CinemaCoral,
                    )
                    if (isLandscape) {
                      Text("SYNC PLAY", style = MaterialTheme.typography.labelSmall, color = SyncCyan)
                    }
                  }
                }
              }
            }

            if (intermissionState.active) {
              IntermissionOverlay(
                state = intermissionState,
                isSolo = session.isSolo,
                onToggleReady = onMarkIntermissionReady,
                onResumeNow = onResumeIntermissionNow,
                modifier = Modifier.fillMaxSize(),
              )
            }

            SmartHoldBanner(
              state = cooperativeHold,
              onPlayAnyway = onPlayAnywayFromHold,
              modifier = Modifier
                .align(if (isLandscape) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(
                  top = if (isLandscape) 94.dp else 0.dp,
                  bottom = if (isLandscape) 0.dp else 8.dp,
                  start = 10.dp,
                  end = 10.dp,
                ),
            )

            if (natBlocked && session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
              NatFallbackCard(
                onSwitchToLink = onOpenChangeVideo,
                onOpenSettings = onOpenSettings,
                onDismiss = onDismissNatBlocked,
                modifier = Modifier.align(Alignment.Center),
              )
            } else if (youtubeErrorInfo != null && session.watchMode == WatchMode.YOUTUBE) {
              YouTubeBlockedCard(
                errorInfo = youtubeErrorInfo,
                onChangeVideo = onOpenChangeVideo,
                modifier = Modifier.align(Alignment.Center),
              )
            }

            CinemaFloatOverlay(
              message = cinemaFloatMessage,
              onDismiss = onDismissCinemaFloat,
              modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                  start = 12.dp,
                  bottom = if (isLandscape && hudVisible) 84.dp else 14.dp,
                ),
            )

            SyncPulseHeartbeatOverlay(
              active = syncPulseActive,
              partnerName = partnerName,
              modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isLandscape) 64.dp else 12.dp),
            )

            LiveCinemaPlayOverlay(
              canvasState = liveCanvasState,
              playModeEnabled = playModeEnabled && !inPipMode,
              isPlaying = isPlaying,
              isHostColor = session.isHost,
              isAppInForeground = isAppInForeground,
              onStrokeStream = onCanvasStrokeStream,
              onPlaceStamp = onCanvasPlaceStamp,
              onPlaceBubble = onCanvasPlaceBubble,
              onCatchStamp = onCanvasCatchStamp,
              onPruneExpired = onCanvasPruneExpired,
              onClosePlayMode = onTogglePlayMode,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }

      // Portrait lower area: bottom-anchored chat (collapsed in Focus mode or while keyboard open so movie keeps full big size)
      if (!isFullscreenOrPip) {

        if (!session.isSolo && !cinemaFocusMode) {
          if (activePoll != null && !cinemaFocusMode) {
            LivePollCornerPill(
              poll = activePoll,
              onVote = onVotePoll,
              onDismiss = onDismissPoll,
              modifier = Modifier
                .fillMaxWidth()
                .background(OledObsidian)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }

          if (session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC && session.isHost && !isImeVisible) {
            HostStreamQualitySelector(
              selected = activeStreamQuality,
              onSelect = onSelectStreamQuality,
              modifier = Modifier
                .fillMaxWidth()
                .background(OledObsidian)
                .padding(horizontal = 10.dp, vertical = 2.dp),
            )
          }

          if (showDurationMismatchSlider && session.watchMode == WatchMode.LOCAL && !isImeVisible) {
            Surface(
              color = WarnAmber.copy(alpha = 0.12f),
              border = BorderStroke(0.8.dp, WarnAmber.copy(alpha = 0.45f)),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .background(OledObsidian)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(
                  text = "Different movie lengths detected • Sync Offset: ${String.format(java.util.Locale.US, "%+.1fs", syncMetrics.userSceneOffsetMs / 1000.0)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = WarnAmber,
                )
                Slider(
                  value = syncMetrics.userSceneOffsetMs.toFloat().coerceIn(-15_000f, 15_000f),
                  onValueChange = { raw ->
                    val snapped = (Math.round(raw / 500.0) * 500L)
                    onSceneOffsetChange(snapped)
                  },
                  valueRange = -15_000f..15_000f,
                  steps = 59,
                  modifier = Modifier.testTag("auto_mismatch_offset_slider"),
                )
              }
            }
          }

          // ONLY the chat LazyColumn area gets weight(1f, fill = true). Collapsed when keyboard opens so big movie + full typing bar fit cleanly.
          if (!isImeVisible) {
            val pinnedPortraitMsg = remember(chatMessages, pinnedMessageId) {
              ProChatReducer.findPinnedMessage(chatMessages, pinnedMessageId)
            }
            PinnedMessageStrip(
              pinnedMessage = pinnedPortraitMsg,
              onJumpToPinned = { targetId ->
                val idx = reversedChatMessages.indexOfFirst { it.id == targetId }
                if (idx >= 0) {
                  portraitHighlightId = targetId
                  portraitScope.launch { chatListState.animateScrollToItem(idx) }
                }
              },
              onUnpin = { onPinMessage(null) },
              modifier = Modifier.background(OledObsidian),
            )
            Box(
              modifier = Modifier
                .weight(1f, fill = true)
                .fillMaxWidth()
                .background(OledObsidian),
            ) {
              if (reversedChatMessages.isEmpty()) {
                Box(
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "Live E2E encrypted chat • Double-tap to ❤️, long-press to react,\nor swipe right to reply. Tap video for controls & Fullscreen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                LazyColumn(
                  state = chatListState,
                  reverseLayout = true,
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                  modifier = Modifier.fillMaxSize(),
                ) {
                  itemsIndexed(
                    items = reversedChatMessages,
                    key = { idx, msg -> "p_${idx}_${msg.id}" },
                    contentType = { _, msg -> if (msg.isSystem) "sys" else "msg" },
                  ) { _, msg ->
                    ChatBubble(
                      msg = msg,
                      isLatestMine = msg.isMine && msg.id == latestMineMsgId,
                      isHighlighted = msg.id == portraitHighlightId,
                      selfSenderId = selfSenderId,
                      onRequestReply = {
                        portraitReplyingTo = it
                        portraitExtrasTrayOpen = false
                        portraitFocusTick++
                      },
                      onQuoteClick = { targetId ->
                        val idx = reversedChatMessages.indexOfFirst { it.id == targetId }
                        if (idx >= 0) {
                          portraitHighlightId = targetId
                          portraitScope.launch { chatListState.animateScrollToItem(idx) }
                        }
                      },
                      onReact = onReactToMessage,
                      onJumpToScene = onJumpToScene,
                      onPinMessage = { id -> onPinMessage(id) },
                      onRequestEdit = { target -> portraitEditingMessage = target },
                      onUnsendMessage = onUnsendMessage,
                    )
                  }
                }
                androidx.compose.animation.AnimatedVisibility(
                  visible = portraitShowNewMsgPill,
                  enter = fadeIn(tween(150)),
                  exit = fadeOut(tween(140)),
                  modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
                ) {
                  NewMessageJumpPill(
                    onClick = {
                      portraitShowNewMsgPill = false
                      if (reversedChatMessages.isNotEmpty()) {
                        portraitScope.launch { chatListState.animateScrollToItem(0) }
                      }
                    },
                  )
                }
              }
              if (isExoPlayerMode && brightnessBoost.isBoosted) {
                Box(
                  modifier = Modifier
                    .matchParentSize()
                    .background(ComposeColor.Black.copy(alpha = brightnessBoost.chatDimVeilAlpha)),
                )
              }
            }
          } else {
            Spacer(modifier = Modifier.weight(1f, fill = true))
          }

          // Non-weighted bottom column: Toggleable Extras Tray + Reply Banner + Fixed 54dp Input Bar
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(OledObsidian)
              .imePadding()
              .navigationBarsPadding(),
          ) {
            AnimatedVisibility(
              visible = portraitExtrasTrayOpen,
              enter = fadeIn(tween(150)) + expandVertically(tween(180)),
              exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
            ) {
              Surface(
                color = OledSurface,
                border = BorderStroke(0.8.dp, OledBorder),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 8.dp, vertical = 4.dp)
                  .testTag("portrait_extras_tray"),
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  // Row 1: Primary Reactions + glowing 👀 Look! Nudge + SyncPulseBadge
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .horizontalScroll(rememberScrollState())
                      .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    listOf("😂", "🔥", "❤️", "😱", "👏", "🍿").forEach { emoji ->
                      Surface(
                        onClick = { onSendReaction(emoji) },
                        color = OledSurfaceElevated,
                        border = BorderStroke(0.8.dp, OledBorder),
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp),
                      ) {
                        Box(contentAlignment = Alignment.Center) {
                          Text(text = emoji, fontSize = 20.sp)
                        }
                      }
                    }
                    Surface(
                      onClick = { if (sceneNudgeCooldownSec <= 0) onSendSceneNudge() },
                      color = if (sceneNudgeCooldownSec > 0) OledSurfaceElevated else SyncCyan.copy(alpha = 0.22f),
                      border = BorderStroke(
                        width = if (sceneNudgeCooldownSec > 0) 0.8.dp else 1.4.dp,
                        color = if (sceneNudgeCooldownSec > 0) OledBorder else SyncCyan,
                      ),
                      shape = CircleShape,
                      modifier = Modifier
                        .size(48.dp)
                        .testTag("scene_nudge_button"),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Text(
                          text = if (sceneNudgeCooldownSec > 0) "${sceneNudgeCooldownSec}s" else "👀",
                          fontSize = if (sceneNudgeCooldownSec > 0) 13.sp else 21.sp,
                          fontWeight = FontWeight.Bold,
                          color = if (sceneNudgeCooldownSec > 0) MaterialTheme.colorScheme.onSurfaceVariant else SyncCyan,
                        )
                      }
                    }
                    SyncPulseBadge(
                      inSync = isInSyncPulse,
                      rttMs = syncMetrics.rttMs,
                      onClick = onForceResync,
                    )
                    Surface(
                      onClick = {
                        onTagScene()
                        portraitExtrasTrayOpen = false
                      },
                      color = SyncCyan.copy(alpha = 0.14f),
                      border = BorderStroke(0.8.dp, SyncCyan.copy(alpha = 0.6f)),
                      shape = RoundedCornerShape(999.dp),
                      modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("portrait_tag_scene_chip"),
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Rounded.BookmarkAdd,
                          contentDescription = "Tag current scene",
                          tint = SyncCyan,
                          modifier = Modifier.size(16.dp),
                        )
                        Text(
                          text = "Tag Scene",
                          style = MaterialTheme.typography.labelMedium,
                          color = SyncCyan,
                          fontWeight = FontWeight.SemiBold,
                        )
                      }
                    }
                    Surface(
                      onClick = {
                        onSendSyncPulse()
                        portraitExtrasTrayOpen = false
                      },
                      color = CinemaCoral.copy(alpha = 0.16f),
                      border = BorderStroke(0.8.dp, CinemaCoral.copy(alpha = 0.65f)),
                      shape = RoundedCornerShape(999.dp),
                      modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("portrait_sync_pulse_chip"),
                    ) {
                      Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                      ) {
                        Text(
                          text = "💞 Sync Pulse",
                          style = MaterialTheme.typography.labelMedium,
                          color = ComposeColor.White,
                          fontWeight = FontWeight.SemiBold,
                        )
                      }
                    }
                  }

                  // Animated Face Emojis Pack (12 faces, 2 compact rows; animates ONLY while drawer is open!)
                  AnimatedFaceEmojiGrid(
                    onSelect = { emoji -> onSendReaction(emoji) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                  )

                  // Row 3: Quick-Replies
                  if (customQuickReplies.isNotEmpty()) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      customQuickReplies.forEachIndexed { idx, phrase ->
                        Surface(
                          onClick = {
                            onSendChatReply(phrase, false, portraitReplyingTo)
                            portraitReplyingTo = null
                            portraitExtrasTrayOpen = false
                          },
                          color = OledSurfaceElevated,
                          border = BorderStroke(0.8.dp, OledBorder),
                          shape = RoundedCornerShape(999.dp),
                          modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("quick_reply_chip_$idx"),
                        ) {
                          Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
                          ) {
                            Text(
                              text = phrase,
                              style = MaterialTheme.typography.labelMedium,
                              color = MaterialTheme.colorScheme.onSurface,
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                            )
                          }
                        }
                      }
                    }
                  }
                }
              }
            }

            PartnerTypingPill(
              partnerName = partnerName,
              visible = partnerIsTyping,
              isAppInForeground = isAppInForeground,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )

            CinemaTypingBar(
              quickReplies = customQuickReplies,
              onSend = { text, sp ->
                onSendChatReply(text, sp, portraitReplyingTo)
                portraitReplyingTo = null
              },
              onQuickReplyTap = { phrase ->
                onSendChatReply(phrase, false, portraitReplyingTo)
                portraitReplyingTo = null
              },
              onTypingChanged = onTypingChanged,
              applyImePadding = false,
              showQuickReplies = false,
              extrasTrayOpen = portraitExtrasTrayOpen,
              onToggleExtrasTray = { portraitExtrasTrayOpen = !portraitExtrasTrayOpen },
              onInputFocused = { portraitExtrasTrayOpen = false },
              replyingTo = portraitReplyingTo,
              onCancelReply = { portraitReplyingTo = null },
              focusRequestTick = portraitFocusTick,
              onSendWithEffect = { text, sp, effect ->
                onSendWithEffect(text, sp, portraitReplyingTo, effect)
                portraitReplyingTo = null
              },
              onGetCurrentPositionMs = onGetCurrentPositionMs,
              onSendTimestamp = onSendTimestamp,
              onOpenDoodlePad = {
                portraitExtrasTrayOpen = false
                showDoodlePad = true
              },
              onQuickProChipTap = onQuickProChipTap,
              modifier = Modifier.padding(vertical = 6.dp),
            )
          }
        } else if (cinemaFocusMode && !session.isSolo) {
          Box(
            modifier = Modifier
              .weight(1f, fill = true)
              .fillMaxWidth()
              .background(OledObsidian)
              .navigationBarsPadding()
              .padding(horizontal = 12.dp, vertical = 8.dp),
          ) {
            ChatCornerToast(
              message = latestToastMessage,
              onClick = onToggleFocusMode,
              modifier = Modifier.align(Alignment.BottomStart),
            )
            Text(
              text = "Focus Mode ON • Tap Focus to restore chat",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.align(Alignment.Center),
            )
          }
        } else {
          Box(
            modifier = Modifier
              .weight(1f, fill = true)
              .fillMaxWidth()
              .background(OledObsidian)
              .navigationBarsPadding()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                text = "Solo Cinema Mode",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Tap the video for controls & fullscreen, or ⋮ More Tools for audio enhancer, subtitles & sleep timer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    // LAYER 2: Portrait top header bar (collapses cleanly while typing without touching persistent WebView slot)
    if (!isFullscreenOrPip) {
      AnimatedVisibility(
        visible = !isImeVisible,
        enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { -it },
        exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it },
        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .height(56.dp)
              .background(OledObsidian)
              .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
          IconButton(onClick = onBackClick, modifier = Modifier.testTag("player_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = session.mediaTitle.ifBlank {
                if (session.isSolo) "CineSync Theater" else "Room ${session.roomCode}"
              },
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            LivePartnerStatusPill(
              isSolo = session.isSolo,
              roomCode = session.roomCode,
              presence = roomPresence,
              syncStatusBadge = syncStatusBadge,
              onClick = {
                if (!session.isSolo) showRelayDebug = !showRelayDebug
              },
            )
          }
          IconButton(
            onClick = { showDiscoveryDrawer = true },
            modifier = Modifier.testTag("top_bar_search_button"),
          ) {
            Icon(
              Icons.Rounded.Search,
              contentDescription = "Search videos or open Web",
              tint = SyncCyan,
            )
          }
          if (!session.isSolo) {
            CinemaFxMenuButton(
              fxCooldownUntilMs = fxCooldownUntilMs,
              isFxActive = activeCinemaFx != null,
              onSelectFx = onTriggerCinemaFx,
              tint = SyncCyan,
            )
          }
          IconButton(
            onClick = onTogglePlayMode,
            modifier = Modifier.testTag("play_mode_toggle_button"),
          ) {
            Icon(
              Icons.Rounded.Edit,
              contentDescription = if (playModeEnabled) "Close Live Play Mode" else "Live Cinema Play Mode",
              tint = if (playModeEnabled) ComposeColor(0xFFFF3B8E) else SyncCyan,
            )
          }
          if (!session.isSolo) {
            IconButton(onClick = onShareInvite, modifier = Modifier.testTag("share_invite_button")) {
              Icon(
                Icons.Rounded.Share,
                contentDescription = stringResource(R.string.cd_share_invite),
                tint = SyncCyan,
              )
            }
          }
          IconButton(onClick = onOpenMoreTools, modifier = Modifier.testTag("more_tools_button")) {
            Icon(
              Icons.Rounded.MoreVert,
              contentDescription = stringResource(R.string.cd_more_tools),
              tint = MaterialTheme.colorScheme.onBackground,
            )
          }
        }
          AnimatedVisibility(visible = !session.isSolo && showRelayDebug) {
            Surface(
              onClick = onOpenSyncRadar,
              color = OledObsidian.copy(alpha = 0.92f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              RelayDebugStatusLine(
                diagnostics = relayDiagnostics,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }

    // LAYER 3: Landscape-only overlays and single clean CineSync HUD
    if (isLandscape && !inPipMode) {
      if (pointerModeEnabled && !isLocked) {
        Surface(
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 58.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          ) {
            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
            Text(
              text = "Pointer ON • Tap video to highlight",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          }
        }
      }

      if (!session.isSolo && !cinemaFocusMode && activePoll != null) {
        LivePollCornerPill(
          poll = activePoll,
          onVote = onVotePoll,
          onDismiss = onDismissPoll,
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 16.dp, top = 72.dp),
        )
      }

      AnimatedVisibility(
        visible = nextEpisodeCountdown != null && nextEpisodeCountdown > 0,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(end = 18.dp, bottom = 92.dp),
      ) {
        Surface(
          color = GlassPillSurface,
          border = BorderStroke(1.dp, SyncCyan.copy(alpha = 0.65f)),
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier.testTag("next_episode_card"),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Text(
              text = "Next Episode in ${nextEpisodeCountdown ?: 10}s",
              style = MaterialTheme.typography.titleSmall,
              color = SyncCyan,
            )
            if (nextEpisodeTitle.isNotBlank()) {
              Text(
                text = nextEpisodeTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(onClick = onCancelNextEpisode, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
              }
              Button(
                onClick = onPlayNextEpisodeNow,
                colors = ButtonDefaults.buttonColors(containerColor = SyncCyan),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text("Play Next", color = OledObsidian)
              }
            }
          }
        }
      }

      if (!showChatDrawer) {
        ChatCornerToast(
          message = latestToastMessage,
          onClick = onToggleChat,
          isFullscreenTranslucent = true,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = if (hudVisible) 76.dp else 72.dp),
        )
      }

      // Unobtrusive persistent floating chat icon with pulsing unread badge when HUD auto-hides in Fullscreen
      if (!hudVisible && !showChatDrawer && !session.isSolo && unreadChatCount > 0) {
        UnreadFloatingChatButton(
          unreadCount = unreadChatCount,
          animatePulse = isAppInForeground,
          onClick = onToggleChat,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 18.dp, bottom = 18.dp),
        )
      }

      AnimatedVisibility(
        visible = hudVisible && !playModeEnabled,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160)),
        modifier = Modifier.fillMaxSize(),
      ) {
        if (isLocked) {
          Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Surface(
              onClick = onToggleLock,
              color = GlassPillSurface,
              border = BorderStroke(1.dp, CinemaCoral),
              shape = CircleShape,
              modifier = Modifier
                .align(Alignment.CenterStart)
                .size(56.dp)
                .testTag("unlock_screen_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.cd_lock_screen), tint = CinemaCoral)
              }
            }
          }
        } else {
          Box(modifier = Modifier.fillMaxSize()) {
            // Top Bar (light subtle gradient, max 0.30f tint)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                  Brush.verticalGradient(listOf(ComposeColor.Black.copy(alpha = 0.30f), ComposeColor.Transparent)),
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(onClick = onBackClick, modifier = Modifier.testTag("player_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = ComposeColor.White)
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = session.mediaTitle.ifBlank { "CineSync Theater" },
                  style = MaterialTheme.typography.titleSmall,
                  color = ComposeColor.White,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                LivePartnerStatusPill(
                  isSolo = session.isSolo,
                  roomCode = session.roomCode,
                  presence = roomPresence,
                  syncStatusBadge = syncStatusBadge,
                  onClick = {
                    lastInteractionMs = System.currentTimeMillis()
                    if (!session.isSolo) showRelayDebug = !showRelayDebug
                  },
                )
                if (!session.isSolo && showRelayDebug) {
                  RelayDebugStatusLine(
                    diagnostics = relayDiagnostics,
                    modifier = Modifier.padding(top = 2.dp),
                  )
                }
              }
              if (!session.isSolo) {
                Surface(
                  onClick = onShareInvite,
                  color = GlassPillSurface,
                  border = BorderStroke(1.dp, SyncCyan.copy(alpha = 0.55f)),
                  shape = RoundedCornerShape(999.dp),
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("share_invite_button"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share_invite), tint = SyncCyan, modifier = Modifier.size(16.dp))
                    Text("Share", style = MaterialTheme.typography.labelMedium, color = SyncCyan)
                  }
                }
                Spacer(Modifier.width(4.dp))
                CinemaFxMenuButton(
                  fxCooldownUntilMs = fxCooldownUntilMs,
                  isFxActive = activeCinemaFx != null,
                  onSelectFx = onTriggerCinemaFx,
                  tint = SyncCyan,
                )
              }
              Surface(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  onTogglePlayMode()
                },
                color = if (playModeEnabled) ComposeColor(0xFFFF3B8E).copy(alpha = 0.28f) else GlassPillSurface,
                border = BorderStroke(
                  1.dp,
                  if (playModeEnabled) ComposeColor(0xFFFF3B8E) else SyncCyan.copy(alpha = 0.55f),
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                  .padding(horizontal = 2.dp)
                  .heightIn(min = 48.dp)
                  .testTag("play_mode_toggle_fullscreen"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    Icons.Rounded.Edit,
                    contentDescription = if (playModeEnabled) "Close Live Play Mode" else "Live Cinema Play Mode",
                    tint = if (playModeEnabled) ComposeColor(0xFFFF3B8E) else SyncCyan,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "Play",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (playModeEnabled) ComposeColor(0xFFFF3B8E) else SyncCyan,
                  )
                }
              }
              if (session.mediaRef.isNotBlank()) {
                VideoBrightnessPillButton(
                  boost = brightnessBoost,
                  onCycle = {
                    brightnessBoost = brightnessBoost.next()
                    lastInteractionMs = System.currentTimeMillis()
                  },
                  modifier = Modifier.padding(end = 2.dp),
                )
              }
              if ((session.watchMode == WatchMode.YOUTUBE || isExoPlayerMode) && session.mediaRef.isNotBlank()) {
                YouTubeQualityPillButton(
                  selectedQuality = ytPreferredQuality,
                  activeQualityRaw = if (session.watchMode == WatchMode.YOUTUBE) activeYtQualityRaw else "",
                  onSelectQuality = { quality ->
                    ytPreferredQuality = quality
                    YouTubeQualityPrefs.save(context, quality)
                    if (session.watchMode == WatchMode.YOUTUBE) {
                      ytHandle.setPlaybackQuality(quality)
                    } else {
                      onSelectExoQualityCap(quality)
                    }
                    lastInteractionMs = System.currentTimeMillis()
                  },
                  onMenuExpandedChange = { open ->
                    isQualityMenuOpen = open
                    lastInteractionMs = System.currentTimeMillis()
                  },
                  modifier = Modifier.padding(end = 2.dp),
                )
              }
              IconButton(onClick = onOpenMoreTools, modifier = Modifier.testTag("more_tools_button")) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_more_tools), tint = ComposeColor.White)
              }
            }

            // Center Transport Controls (±10s, Play/Pause)
            Row(
              modifier = Modifier.align(Alignment.Center),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
              Surface(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  if (canControlPlayback) onSeekDelta(-10_000L)
                },
                color = CinemaScrim,
                shape = CircleShape,
                modifier = Modifier.size(56.dp).testTag("rewind_10_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.Replay10, contentDescription = stringResource(R.string.cd_rewind_10), tint = ComposeColor.White, modifier = Modifier.size(30.dp))
                }
              }
              Surface(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  if (canControlPlayback) onPlayPauseClick()
                },
                color = CinemaCoral.copy(alpha = if (canControlPlayback) 0.94f else 0.45f),
                shape = CircleShape,
                modifier = Modifier.size(72.dp).testTag("play_pause_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play_pause),
                    tint = OledObsidian,
                    modifier = Modifier.size(40.dp),
                  )
                }
              }
              Surface(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  if (canControlPlayback) onSeekDelta(10_000L)
                },
                color = CinemaScrim,
                shape = CircleShape,
                modifier = Modifier.size(56.dp).testTag("forward_10_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.Forward10, contentDescription = stringResource(R.string.cd_forward_10), tint = ComposeColor.White, modifier = Modifier.size(30.dp))
                }
              }
            }

            if (!session.isSolo && !cinemaFocusMode) {
              Surface(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  if (sceneNudgeCooldownSec <= 0) onSendSceneNudge()
                },
                color = if (sceneNudgeCooldownSec > 0) GlassPillSurface else SyncCyan.copy(alpha = 0.24f),
                border = BorderStroke(
                  width = 1.5.dp,
                  color = if (sceneNudgeCooldownSec > 0) OledBorder else SyncCyan,
                ),
                shape = CircleShape,
                modifier = Modifier
                  .align(Alignment.CenterEnd)
                  .padding(end = 18.dp)
                  .size(54.dp)
                  .testTag("scene_nudge_button_fullscreen"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = if (sceneNudgeCooldownSec > 0) "${sceneNudgeCooldownSec}s" else "👀",
                    fontSize = if (sceneNudgeCooldownSec > 0) 14.sp else 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (sceneNudgeCooldownSec > 0) ComposeColor.White.copy(alpha = 0.65f) else SyncCyan,
                  )
                }
              }
            }

            // Bottom Bar (subtle gradient, max 0.30f tint)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                  Brush.verticalGradient(listOf(ComposeColor.Transparent, ComposeColor.Black.copy(alpha = 0.30f))),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Box(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                  SeekbarHighlightSparks(
                    sparks = highlightSparks,
                    durationMs = if (session.watchMode == WatchMode.YOUTUBE || session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) {
                      ytDurationMs
                    } else {
                      syncMetrics.localDurationMs
                    },
                    modifier = Modifier.padding(horizontal = 42.dp),
                  )
                  IsolatedSeekBar(
                    exoPlayer = exoPlayer,
                    watchMode = if (session.hostStreamMode == HostStreamMode.REMOTE_P2P_WEBRTC) WatchMode.YOUTUBE else session.watchMode,
                    ytPositionMs = ytPositionMs,
                    ytPositionMsFlow = ytPositionMsFlow,
                    ytDurationMs = ytDurationMs,
                    enabled = canControlPlayback,
                    onSeekTo = onSeekTo,
                    onScrubStateChanged = { scrubbing ->
                      isScrubbing = scrubbing
                      lastInteractionMs = System.currentTimeMillis()
                    },
                  )
                }
              }
              if (!session.isSolo) {
                SyncPulseBadge(
                  inSync = isInSyncPulse,
                  rttMs = syncMetrics.rttMs,
                  onClick = onForceResync,
                )
              }
              if (!session.isSolo && !cinemaFocusMode) {
                Box(contentAlignment = Alignment.Center) {
                  IconButton(
                    onClick = onToggleChat,
                    modifier = Modifier.testTag("toggle_chat_button"),
                  ) {
                    Icon(
                      Icons.AutoMirrored.Rounded.Chat,
                      contentDescription = stringResource(R.string.cd_chat),
                      tint = if (showChatDrawer) CinemaCoral else ComposeColor.White,
                    )
                  }
                  if (unreadChatCount > 0) {
                    UnreadCountBadge(
                      count = unreadChatCount,
                      animatePulse = hudVisible && isAppInForeground,
                      modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-2).dp, y = 4.dp),
                    )
                  }
                }
              }
              IconButton(
                onClick = {
                  lastInteractionMs = System.currentTimeMillis()
                  val all = VideoResizeOption.entries
                  val nextOption = all[(all.indexOf(resizeOption) + 1) % all.size]
                  pinchScale = 1.0f
                  zoomPillLabel = "Zoom: ${nextOption.label}"
                  onCycleResizeMode()
                },
                modifier = Modifier.testTag("resize_zoom_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.AspectRatio,
                  contentDescription = "Cycle video zoom",
                  tint = if (resizeOption != VideoResizeOption.FIT || pinchScale > 1.04f) SyncCyan else ComposeColor.White,
                )
              }
              Surface(
                onClick = onToggleFullscreen,
                color = SyncCyan,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("fullscreen_button"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    Icons.Rounded.FullscreenExit,
                    contentDescription = stringResource(R.string.cd_fullscreen),
                    tint = OledObsidian,
                    modifier = Modifier.size(20.dp),
                  )
                  Text(
                    text = "Portrait",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = OledObsidian,
                  )
                }
              }
            }
          }
        }
      }

      if (showQuickTypeBar && !showChatDrawer && !session.isSolo && !cinemaFocusMode) {
        Column(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          PartnerTypingPill(
            partnerName = partnerName,
            visible = partnerIsTyping,
            isAppInForeground = isAppInForeground,
          )
          CinemaTypingBar(
            quickReplies = customQuickReplies,
            onSend = { text, sp ->
              onSendSpoilerChat(text, sp)
              showQuickTypeBar = false
            },
            onQuickReplyTap = { phrase -> onSendChat(phrase) },
            onTypingChanged = onTypingChanged,
            onSendWithEffect = { text, sp, effect ->
              onSendWithEffect(text, sp, null, effect)
              showQuickTypeBar = false
            },
            onGetCurrentPositionMs = onGetCurrentPositionMs,
            onSendTimestamp = onSendTimestamp,
            onOpenDoodlePad = {
              showQuickTypeBar = false
              showDoodlePad = true
            },
            onQuickProChipTap = onQuickProChipTap,
            applyImePadding = true,
            isFullscreenFloating = true,
            showQuickReplies = false,
          )
        }
      }

      if (!session.isSolo && !cinemaFocusMode) {
        ChatDrawerOverlay(
          visible = showChatDrawer,
          messages = chatMessages,
          quickReplies = customQuickReplies,
          partnerName = partnerName,
          partnerIsTyping = partnerIsTyping,
          isAppInForeground = isAppInForeground,
          selfSenderId = selfSenderId,
          onSendMessage = onSendChat,
          onSendSpoilerMessage = onSendSpoilerChat,
          onSendReply = onSendChatReply,
          onSendWithEffect = onSendWithEffect,
          onSendReaction = onSendReaction,
          onReactToMessage = onReactToMessage,
          onTagScene = onTagScene,
          onJumpToScene = onJumpToScene,
          onCreatePoll = onCreatePoll,
          onTypingChanged = onTypingChanged,
          pinnedMessageId = pinnedMessageId,
          onPinMessage = onPinMessage,
          onEditMessage = onEditMessage,
          onUnsendMessage = onUnsendMessage,
          onGetCurrentPositionMs = onGetCurrentPositionMs,
          onOpenDoodlePad = { showDoodlePad = true },
          onQuickProChipTap = onQuickProChipTap,
          onSendSyncPulse = onSendSyncPulse,
          onClose = onToggleChat,
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
    }

    // LAYER 4: Space-Saving Suggestions / Queue / Web Drawer (opened from top-bar Search icon)
    DiscoveryDrawerOverlay(
      visible = showDiscoveryDrawer && !inPipMode,
      isFullscreen = isFullscreenOrPip,
      currentVideoId = if (session.watchMode == WatchMode.YOUTUBE) session.mediaRef else "",
      currentMediaTitle = session.mediaTitle,
      sharedQueue = sharedQueue,
      onDismiss = { showDiscoveryDrawer = false },
      onPlayItem = { item ->
        showDiscoveryDrawer = false
        onPlayDiscoveredVideo(item)
      },
      onQueueItem = onQueueDiscoveredVideo,
      onRemoveQueueItem = onRemoveQueuedVideo,
      onSyncWebPage = { url, title ->
        showDiscoveryDrawer = false
        onSyncWebPage(url, title)
      },
      onPlayDirectStream = { url, title ->
        showDiscoveryDrawer = false
        onPlayDirectStream(url, title)
      },
      onPlayDirectStreamMeta = { stream ->
        showDiscoveryDrawer = false
        onPlayDirectStreamMeta(stream)
      },
      sessionWebTabUrl = sessionWebTabUrl,
      sessionWebTabState = sessionWebTabState,
      onUpdateWebTabUrl = onUpdateWebTabUrl,
      onSaveWebTabState = onSaveWebTabState,
      modifier = if (isFullscreenOrPip) {
        Modifier.fillMaxSize()
      } else {
        Modifier
          .fillMaxSize()
          .padding(top = videoTopPadding + portraitVideoHeight)
      },
    )

    if (showDoodlePad) {
      NeonDoodlePadDialog(
        onDismiss = { showDoodlePad = false },
        onSendDoodleBase64 = { b64 ->
          onSendDoodle(b64)
          showDoodlePad = false
        },
      )
    }

    val editingTarget = portraitEditingMessage
    if (editingTarget != null) {
      InlineEditMessageDialog(
        initialText = SpoilerChatCodec.revealText(editingTarget.text),
        onDismiss = { portraitEditingMessage = null },
        onConfirm = { newText ->
          val wrapped = SpoilerChatCodec.wrap(newText, SpoilerChatCodec.isSpoiler(editingTarget.text))
          onEditMessage(editingTarget.id, wrapped)
          portraitEditingMessage = null
        },
      )
    }

    // HTML5 native fullscreen view (e.g. HDPlay4u [ ] button) mounted edge-to-edge BELOW translucent chat toast
    val activeHtmlFsView = htmlFullscreenView
    if (activeHtmlFsView != null) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(ComposeColor.Black),
      ) {
        AndroidView(
          modifier = Modifier.fillMaxSize(),
          factory = { activeHtmlFsView },
        )
        if (!showChatDrawer) {
          ChatCornerToast(
            message = latestToastMessage,
            onClick = onToggleChat,
            isFullscreenTranslucent = true,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(end = 16.dp, bottom = 28.dp),
          )
        }
      }
    }

    // Isolated full-screen non-blocking Cinema FX overlay (composes nothing when idle)
    if (!inPipMode) {
      CinemaFxOverlay(
        activeFx = activeCinemaFx,
        isAppInForeground = isAppInForeground,
        onFxFinished = { finishedId -> onClearCinemaFx(finishedId) },
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
private fun UnreadCountBadge(
  count: Int,
  animatePulse: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val label = if (count > 9) "9+" else count.toString()
  val scale = if (animatePulse) {
    val pulseTransition = rememberInfiniteTransition(label = "unread_pulse")
    pulseTransition.animateFloat(
      initialValue = 1.0f,
      targetValue = 1.15f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 650),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "unread_badge_scale",
    ).value
  } else {
    1.0f
  }
  Surface(
    color = CinemaCoral,
    shape = CircleShape,
    border = BorderStroke(1.dp, ComposeColor.White.copy(alpha = 0.85f)),
    modifier = modifier
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .testTag("fullscreen_unread_badge"),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
      color = ComposeColor.White,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
    )
  }
}

@Composable
private fun UnreadFloatingChatButton(
  unreadCount: Int,
  animatePulse: Boolean = true,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier) {
    Surface(
      onClick = onClick,
      color = ComposeColor(0xD9090C12),
      border = BorderStroke(1.5.dp, CinemaCoral.copy(alpha = 0.9f)),
      shape = CircleShape,
      modifier = Modifier
        .size(48.dp)
        .testTag("floating_unread_chat_button"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Chat,
          contentDescription = stringResource(R.string.cd_chat),
          tint = ComposeColor.White,
          modifier = Modifier.size(22.dp),
        )
      }
    }
    UnreadCountBadge(
      count = unreadCount,
      animatePulse = animatePulse,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .offset(x = 4.dp, y = (-4).dp),
    )
  }
}

@Composable
private fun VideoBrightnessPillButton(
  boost: VideoBrightnessBoost,
  onCycle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = if (boost.isBoosted) WarnAmber else ComposeColor.White
  Surface(
    onClick = onCycle,
    color = GlassPillSurface,
    border = BorderStroke(
      width = 0.8.dp,
      color = if (boost.isBoosted) WarnAmber.copy(alpha = 0.72f) else ComposeColor.White.copy(alpha = 0.22f),
    ),
    shape = RoundedCornerShape(999.dp),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .heightIn(min = 26.dp)
      .testTag("video_brightness_boost_pill"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.WbSunny,
        contentDescription = "Movie brightness boost ${boost.label}",
        tint = accent,
        modifier = Modifier.size(12.dp),
      )
      Text(
        text = boost.label,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = accent,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun LivePartnerStatusPill(
  isSolo: Boolean,
  roomCode: String,
  presence: PartnerPresenceSnapshot,
  syncStatusBadge: String = "",
  onClick: () -> Unit,
) {
  val dotColor = when {
    isSolo -> SyncCyan
    presence.status == RoomPresenceStatus.CONNECTED && syncStatusBadge == "Partner buffering..." -> WarnAmber
    presence.status == RoomPresenceStatus.CONNECTED && syncStatusBadge == "Syncing..." -> SyncCyan
    presence.status == RoomPresenceStatus.CONNECTED -> LockGreen
    presence.status == RoomPresenceStatus.OFFLINE -> CinemaCoral
    else -> WarnAmber
  }
  val label = when {
    isSolo -> "Solo Cinema"
    presence.status == RoomPresenceStatus.CONNECTED -> {
      val name = presence.partnerName.ifBlank { "Partner" }
      when (syncStatusBadge) {
        "Partner buffering..." -> "Partner buffering..."
        "Syncing..." -> "Syncing..."
        "Synced" -> "Synced • $name"
        else -> "Connected (2/2) • $name"
      }
    }
    presence.status == RoomPresenceStatus.OFFLINE -> "Partner offline (1/2)"
    else -> "Waiting for partner (1/2) • $roomCode"
  }

  Surface(
    onClick = onClick,
    enabled = !isSolo,
    color = dotColor.copy(alpha = 0.14f),
    shape = RoundedCornerShape(999.dp),
    modifier = Modifier.testTag("sync_radar_pill"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Box(
        modifier = Modifier
          .size(7.dp)
          .background(dotColor, CircleShape),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = dotColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun RelayDebugStatusLine(
  diagnostics: RelayDiagnostics,
  modifier: Modifier = Modifier,
) {
  val color = when {
    diagnostics.isConnected -> LockGreen
    diagnostics.hasError -> CinemaCoral
    else -> WarnAmber
  }
  Text(
    text = diagnostics.compactDebugLine,
    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.testTag("relay_debug_status_line"),
  )
}

@Composable
private fun ExoSurfaceViewWithSubtitles(
  player: ExoPlayer,
  subtitleStyle: CinemaSubtitleStyle,
  resizeOption: VideoResizeOption,
  modifier: Modifier = Modifier,
) {
  var subtitleViewRef by remember { mutableStateOf<SubtitleView?>(null) }
  var aspectFrameRef by remember { mutableStateOf<AspectRatioFrameLayout?>(null) }

  DisposableEffect(player, subtitleStyle.delayMs) {
    val delayMs = subtitleStyle.delayMs.coerceAtLeast(0L)
    val listener = object : Player.Listener {
      override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
          val ratio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
          aspectFrameRef?.setAspectRatio(ratio)
        }
      }

      override fun onCues(cueGroup: CueGroup) {
        val sv = subtitleViewRef ?: return
        if (delayMs > 0L) {
          sv.postDelayed({ subtitleViewRef?.setCues(cueGroup.cues) }, delayMs)
        } else {
          sv.setCues(cueGroup.cues)
        }
      }
    }
    player.addListener(listener)
    val vs = player.videoSize
    if (vs.width > 0 && vs.height > 0) {
      aspectFrameRef?.setAspectRatio((vs.width.toFloat() * vs.pixelWidthHeightRatio) / vs.height.toFloat())
    }
    onDispose {
      player.removeListener(listener)
      player.clearVideoSurface()
    }
  }

  LaunchedEffect(resizeOption) {
    aspectFrameRef?.resizeMode = when (resizeOption) {
      VideoResizeOption.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
      VideoResizeOption.FILL,
      VideoResizeOption.CINEMA_ZOOM,
      VideoResizeOption.MAX -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }
  }

  LaunchedEffect(
    subtitleStyle.sizeSp,
    subtitleStyle.enabled,
    subtitleStyle.colorChoice,
    subtitleStyle.bgOpacity,
    subtitleStyle.bottomMarginFraction,
  ) {
    subtitleViewRef?.apply {
      visibility = if (subtitleStyle.enabled) android.view.View.VISIBLE else android.view.View.GONE
      setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleStyle.sizeSp)
      setBottomPaddingFraction(subtitleStyle.bottomMarginFraction)
      val bgAlpha = (subtitleStyle.bgOpacity.coerceIn(0f, 0.85f) * 255).toInt()
      val bgColor = Color.argb(bgAlpha, 0, 0, 0)
      setStyle(
        CaptionStyleCompat(
          subtitleStyle.colorChoice.argb,
          bgColor,
          Color.TRANSPARENT,
          if (bgAlpha > 40) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
          Color.BLACK,
          Typeface.DEFAULT_BOLD,
        ),
      )
    }
  }

  AndroidView(
    modifier = modifier,
    factory = { ctx ->
      FrameLayout(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.BLACK)

        val aspectFrame = AspectRatioFrameLayout(ctx).apply {
          layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
            android.view.Gravity.CENTER,
          )
          resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
          setAspectRatio(16f / 9f)
        }
        aspectFrameRef = aspectFrame

        val surfaceView = SurfaceView(ctx).apply {
          layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
          )
          tag = player
        }
        aspectFrame.addView(surfaceView)
        addView(aspectFrame)
        player.setVideoSurfaceView(surfaceView)

        val subtitleView = SubtitleView(ctx).apply {
          layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
          )
          setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleStyle.sizeSp)
          setBottomPaddingFraction(subtitleStyle.bottomMarginFraction)
          setApplyEmbeddedStyles(false)
          setApplyEmbeddedFontSizes(false)
        }
        subtitleViewRef = subtitleView
        addView(subtitleView)
      }
    },
    update = { frame ->
      val af = frame.getChildAt(0) as? AspectRatioFrameLayout
      val sv = af?.getChildAt(0) as? SurfaceView
      // Avoid re-attaching the SurfaceView on every recomposition (prevents black frame flashes)
      if (sv != null && sv.tag !== player) {
        sv.tag = player
        player.setVideoSurfaceView(sv)
      }
    },
  )
}

@Composable
private fun DoubleTapSeekRipple(
  isForward: Boolean,
  progress: Float,
  modifier: Modifier = Modifier,
) {
  val alpha = if (progress < 0.25f) {
    (progress / 0.25f).coerceIn(0f, 1f)
  } else {
    (1f - (progress - 0.25f) / 0.75f).coerceIn(0f, 1f)
  }
  Box(modifier = modifier) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val ovalW = size.width * 0.56f
      val ovalH = size.height * 1.45f
      val leftX = if (isForward) size.width * 0.58f - (progress * size.width * 0.06f) else -ovalW * 0.28f + (progress * size.width * 0.06f)
      val topY = (size.height - ovalH) / 2f
      drawOval(
        color = ComposeColor.White.copy(alpha = 0.20f * alpha),
        topLeft = Offset(leftX, topY),
        size = Size(ovalW, ovalH),
      )
    }
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      modifier = Modifier
        .align(if (isForward) Alignment.CenterEnd else Alignment.CenterStart)
        .padding(horizontal = 28.dp)
        .graphicsLayer {
          this.alpha = alpha
          translationX = (if (isForward) 1f else -1f) * progress * 10f * density
        }
        .testTag(if (isForward) "double_tap_forward_ripple" else "double_tap_rewind_ripple"),
    ) {
      if (!isForward) {
        Icon(
          imageVector = Icons.Rounded.FastRewind,
          contentDescription = null,
          tint = ComposeColor.White,
          modifier = Modifier.size(26.dp),
        )
        Text(
          text = "10s",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = ComposeColor.White,
        )
      } else {
        Text(
          text = "10s",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = ComposeColor.White,
        )
        Icon(
          imageVector = Icons.Rounded.FastForward,
          contentDescription = null,
          tint = ComposeColor.White,
          modifier = Modifier.size(26.dp),
        )
      }
    }
  }
}

@Composable
private fun IsolatedSeekBar(
  exoPlayer: ExoPlayer?,
  watchMode: WatchMode,
  ytPositionMs: Long = 0L,
  ytPositionMsFlow: StateFlow<Long>? = null,
  ytDurationMs: Long,
  enabled: Boolean,
  onSeekTo: (Long) -> Unit,
  onScrubStateChanged: (Boolean) -> Unit = {},
) {
  var posMs by remember { mutableLongStateOf(0L) }
  var durMs by remember { mutableLongStateOf(0L) }
  var dragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(0f) }

  // Isolated collection so ticking YouTube timestamps ONLY recomposes this leaf composable
  val liveYtPosMs = if (watchMode == WatchMode.YOUTUBE && ytPositionMsFlow != null) {
    ytPositionMsFlow.collectAsStateWithLifecycle().value
  } else {
    ytPositionMs
  }

  LaunchedEffect(exoPlayer, watchMode) {
    if (watchMode == WatchMode.YOUTUBE) return@LaunchedEffect
    while (true) {
      if (exoPlayer != null && !dragging) {
        posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        durMs = exoPlayer.duration.coerceAtLeast(0L)
      }
      delay(LowRamPerformanceGuard.HUD_TICK_MS)
    }
  }

  val displayPos = if (watchMode == WatchMode.YOUTUBE) liveYtPosMs else posMs
  val displayDur = if (watchMode == WatchMode.YOUTUBE) ytDurationMs else durMs
  val fraction = if (dragging) {
    dragFraction
  } else if (displayDur > 0L) {
    (displayPos.toFloat() / displayDur.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = formatShortTime(if (dragging && displayDur > 0L) (dragFraction * displayDur).toLong() else displayPos),
      style = MaterialTheme.typography.labelSmall,
      color = ComposeColor.White,
    )
    Slider(
      value = fraction,
      onValueChange = {
        if (enabled) {
          if (!dragging) onScrubStateChanged(true)
          dragging = true
          dragFraction = it
        }
      },
      onValueChangeFinished = {
        if (enabled && displayDur > 0L) {
          val clampedMs = (dragFraction.coerceIn(0f, 1f) * displayDur).toLong().coerceIn(0L, displayDur)
          onSeekTo(clampedMs)
        }
        dragging = false
        onScrubStateChanged(false)
      },
      enabled = enabled,
      colors = SliderDefaults.colors(
        thumbColor = CinemaCoral,
        activeTrackColor = CinemaCoral,
        inactiveTrackColor = OledSurfaceElevated,
      ),
      modifier = Modifier
        .weight(1f)
        .testTag("cinema_seekbar"),
    )
    Text(
      text = if (displayDur > 0L) formatShortTime(displayDur) else "00:00",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun SlimProgressBar(
  exoPlayer: ExoPlayer?,
  watchMode: WatchMode,
  ytPositionMs: Long = 0L,
  ytPositionMsFlow: StateFlow<Long>? = null,
  ytDurationMs: Long,
  modifier: Modifier = Modifier,
) {
  var posMs by remember { mutableLongStateOf(0L) }
  var durMs by remember { mutableLongStateOf(0L) }

  val liveYtPosMs = if (watchMode == WatchMode.YOUTUBE && ytPositionMsFlow != null) {
    ytPositionMsFlow.collectAsStateWithLifecycle().value
  } else {
    ytPositionMs
  }

  LaunchedEffect(exoPlayer, watchMode) {
    if (watchMode == WatchMode.YOUTUBE) return@LaunchedEffect
    while (true) {
      if (exoPlayer != null) {
        posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        durMs = exoPlayer.duration.coerceAtLeast(0L)
      }
      delay(LowRamPerformanceGuard.HUD_TICK_MS)
    }
  }

  val displayPos = if (watchMode == WatchMode.YOUTUBE) liveYtPosMs else posMs
  val displayDur = if (watchMode == WatchMode.YOUTUBE) ytDurationMs else durMs
  val fraction = if (displayDur > 0L) {
    (displayPos.toFloat() / displayDur.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(4.dp)
      .background(OledSurfaceElevated),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth(fraction)
        .height(4.dp)
        .background(CinemaCoral),
    )
  }
}

@Composable
private fun DualSubtitleTopOverlay(
  exoPlayer: ExoPlayer?,
  cues: List<SubtitleCue>,
  delayMs: Long,
  sizeSp: Float,
  colorChoice: SubtitleColorChoice,
  modifier: Modifier = Modifier,
) {
  var activeText by remember { mutableStateOf("") }
  LaunchedEffect(exoPlayer, cues, delayMs) {
    while (true) {
      val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
      val cue = DualSubtitleEngine.findCueAt(cues, pos, delayMs)
      if (cue != activeText) activeText = cue
      delay(300L)
    }
  }
  if (activeText.isBlank()) return
  Surface(
    color = ComposeColor(0x9906070B),
    shape = RoundedCornerShape(8.dp),
    modifier = modifier,
  ) {
    Text(
      text = activeText,
      color = ComposeColor(colorChoice.argb),
      fontSize = sizeSp.sp,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
  }
}
