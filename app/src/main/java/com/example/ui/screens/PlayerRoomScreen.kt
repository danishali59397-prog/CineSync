package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.util.TypedValue
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WavingHand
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.example.R
import com.example.audio.CinemaSubtitleStyle
import com.example.audio.SubtitleColorChoice
import com.example.cinema.IntermissionState
import com.example.cinema.LivePoll
import com.example.cinema.PartnerPresence
import com.example.model.ChatMessage
import com.example.model.ConnectionState
import com.example.model.ControlPolicy
import com.example.model.ReactionParticle
import com.example.model.RoomSession
import com.example.model.SyncMetrics
import com.example.model.VideoResizeOption
import com.example.model.WatchMode
import com.example.player.DualSubtitleEngine
import com.example.player.SubtitleCue
import com.example.player.YouTubePlayerHandle
import com.example.player.YouTubePlayerHost
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.ui.graphics.Color as ComposeColor
import com.example.cinema.CinemaSleepTimer
import com.example.cinema.ClarityRewindState
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SleepTimerState
import com.example.perf.LowRamPerformanceGuard
import com.example.ui.components.ChatBubble
import com.example.ui.components.CinemaTypingBar
import com.example.ui.components.ChatCornerToast
import com.example.ui.components.ChatDrawerOverlay
import com.example.ui.components.FloatingReactionsLayer
import com.example.ui.components.IntermissionOverlay
import com.example.ui.components.LivePollCornerPill
import com.example.ui.components.PointerRipple
import com.example.ui.components.ScreenPointerOverlay
import com.example.ui.components.formatShortTime
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.CinemaScrim
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.LockGreen
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.WarnAmber
import kotlinx.coroutines.delay

@Composable
fun PlayerRoomScreen(
  session: RoomSession,
  connectionState: ConnectionState,
  exoPlayer: ExoPlayer?,
  ytHandle: YouTubePlayerHandle,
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
  incomingVoiceLabel: String,
  isRecordingVoice: Boolean,
  recordingElapsedSec: Int,
  muteVoiceNotes: Boolean,
  selfReady: Boolean,
  partnerReady: Boolean,
  countdownNumber: Int?,
  canControlPlayback: Boolean,
  chatMessages: List<ChatMessage>,
  latestToastMessage: ChatMessage?,
  showChatDrawer: Boolean,
  reactions: List<ReactionParticle>,
  ytPositionMs: Long,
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
  onStartVoiceHold: () -> Unit,
  onStopVoiceSend: () -> Unit,
  onCancelVoice: () -> Unit,
  onToggleMuteVoiceNotes: () -> Unit,
  onToggleChat: () -> Unit,
  onSendChat: (String) -> Unit,
  onSendReaction: (String) -> Unit,
  onCreatePoll: (String, String, String) -> Unit = { _, _, _ -> },
  onTypingChanged: (Boolean) -> Unit = {},
  onYtReady: () -> Unit,
  onYtStateChanged: (isPlaying: Boolean, isBuffering: Boolean, posMs: Long, durMs: Long) -> Unit,
  onYtError: (Int) -> Unit,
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
  hasAudioPermission: Boolean = false,
  onRequestAudioPermission: () -> Unit = {},
  onTogglePortraitTheater: () -> Unit = {},
  onTriggerClarityRewind: () -> Unit = {},
  onOpenSleepTimer: () -> Unit = {},
  onSendSpoilerChat: (String, Boolean) -> Unit = { txt, _ -> onSendChat(txt) },
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val audioManager = remember(context) {
    context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  }

  var hudVisible by remember { mutableStateOf(true) }
  var showQuickTypeBar by remember { mutableStateOf(false) }
  var quickDraft by remember { mutableStateOf("") }
  var quickSpoilerArmed by remember { mutableStateOf(false) }
  var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var isAutoDimmed by remember { mutableStateOf(false) }
  var savedBrightnessBeforeDim by remember { mutableFloatStateOf(-1f) }
  var containerSize by remember { mutableStateOf(IntSize(1, 1)) }
  var pinchScale by remember { mutableFloatStateOf(1f) }
  var doubleTapFeedback by remember { mutableStateOf("") }
  var gestureHudLabel by remember { mutableStateOf("") }
  var gestureHudProgress by remember { mutableFloatStateOf(0f) }
  var brightnessFraction by remember {
    val activity = context as? Activity
    val current = activity?.window?.attributes?.screenBrightness ?: 0.5f
    mutableFloatStateOf(if (current in 0f..1f) current else 0.5f)
  }

  // Auto-Dim screen gently after 45s while paused or in intermission; restore on resume/touch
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

  LaunchedEffect(isPlaying, intermissionState.active, lastInteractionMs) {
    if (isPlaying && !intermissionState.active) {
      restoreBrightnessIfDimmed()
    } else {
      delay(45_000L)
      val activity = context as? Activity
      activity?.window?.let { win ->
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
    onDispose {
      restoreBrightnessIfDimmed()
    }
  }

  LaunchedEffect(hudVisible, isPlaying, showChatDrawer, showQuickTypeBar, isLocked, isRecordingVoice) {
    if (hudVisible && isPlaying && !showChatDrawer && !showQuickTypeBar && !isLocked && !isRecordingVoice) {
      delay(4000L)
      hudVisible = false
    }
  }
  LaunchedEffect(gestureHudLabel) {
    if (gestureHudLabel.isNotEmpty()) {
      delay(1200L)
      gestureHudLabel = ""
    }
  }
  LaunchedEffect(doubleTapFeedback) {
    if (doubleTapFeedback.isNotEmpty()) {
      delay(800L)
      doubleTapFeedback = ""
    }
  }

  val videoScaleModifier = when (resizeOption) {
    VideoResizeOption.FIT -> Modifier.graphicsLayer {
      scaleX = pinchScale
      scaleY = pinchScale
    }
    VideoResizeOption.ZOOM -> Modifier.graphicsLayer {
      scaleX = 1.28f * pinchScale
      scaleY = 1.28f * pinchScale
    }
    VideoResizeOption.STRETCH -> Modifier.graphicsLayer {
      scaleX = 1.18f * pinchScale
      scaleY = 1.0f * pinchScale
    }
  }

  val letterboxBg = if (turboLiteEnabled) ComposeColor.Black else OledObsidian

  // 1-Tap Portrait Split-Theater Chat Mode: pinned 16:9 movie frame above live chat & keyboard
  if (portraitTheaterMode && !inPipMode) {
    val chatListState = rememberLazyListState()
    LaunchedEffect(chatMessages.size) {
      if (chatMessages.isNotEmpty()) {
        chatListState.animateScrollToItem(chatMessages.lastIndex)
      }
    }
    Column(
      modifier = modifier
        .fillMaxSize()
        .background(ComposeColor.Black)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .pointerInput(Unit) {
          detectTapGestures {
            lastInteractionMs = System.currentTimeMillis()
            restoreBrightnessIfDimmed()
          }
        },
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f)
          .background(ComposeColor.Black),
      ) {
        if (session.watchMode == WatchMode.YOUTUBE) {
          YouTubePlayerHost(
            videoId = session.mediaRef,
            handle = ytHandle,
            onReady = onYtReady,
            onStateChanged = onYtStateChanged,
            onError = onYtError,
            modifier = Modifier.fillMaxSize(),
          )
        } else if (exoPlayer != null) {
          ExoSurfaceViewWithSubtitles(
            player = exoPlayer,
            subtitleStyle = subtitleStyle,
            modifier = Modifier.fillMaxSize(),
          )
        }
        if (eyeCareDimFraction > 0.01f) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(ComposeColor(0xFFFFA000).copy(alpha = eyeCareDimFraction * 0.42f)),
          )
        }
        if (pointerRipples.isNotEmpty()) {
          ScreenPointerOverlay(ripples = pointerRipples, modifier = Modifier.fillMaxSize())
        }
        if (!cinemaFocusMode) {
          FloatingReactionsLayer(particles = reactions, modifier = Modifier.fillMaxSize())
        }
        // Minimal top controls overlaid cleanly in theater frame
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(Brush.verticalGradient(listOf(ComposeColor.Black.copy(alpha = 0.72f), ComposeColor.Transparent)))
            .padding(horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBackClick, modifier = Modifier.testTag("split_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = ComposeColor.White)
          }
          Text(
            text = session.mediaTitle.ifBlank { "CineSync Theater" },
            style = MaterialTheme.typography.titleSmall,
            color = ComposeColor.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = onTriggerClarityRewind,
            modifier = Modifier.testTag("split_clarity_rewind_button"),
          ) {
            Icon(
              Icons.Rounded.Hearing,
              contentDescription = stringResource(R.string.cd_clarity_rewind),
              tint = if (clarityRewindState.active) SyncCyan else ComposeColor.White,
            )
          }
          IconButton(
            onClick = onOpenSleepTimer,
            modifier = Modifier.testTag("split_sleep_timer_button"),
          ) {
            Icon(
              Icons.Rounded.Bedtime,
              contentDescription = stringResource(R.string.cd_sleep_timer),
              tint = if (sleepTimerState.isActive) MaterialTheme.colorScheme.primary else ComposeColor.White,
            )
          }
          IconButton(
            onClick = onTogglePortraitTheater,
            modifier = Modifier.testTag("exit_split_theater_button"),
          ) {
            Icon(Icons.Rounded.Fullscreen, contentDescription = stringResource(R.string.cd_split_theater), tint = MaterialTheme.colorScheme.secondary)
          }
        }
        // Compact play/seek footer
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .background(Brush.verticalGradient(listOf(ComposeColor.Transparent, ComposeColor.Black.copy(alpha = 0.75f))))
            .padding(horizontal = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = {
              lastInteractionMs = System.currentTimeMillis()
              restoreBrightnessIfDimmed()
              if (canControlPlayback) onPlayPauseClick()
            },
            modifier = Modifier.testTag("split_play_pause_button"),
          ) {
            Icon(
              if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = stringResource(R.string.cd_play_pause),
              tint = ComposeColor.White,
            )
          }
          Box(modifier = Modifier.weight(1f)) {
            IsolatedSeekBar(
              exoPlayer = exoPlayer,
              watchMode = session.watchMode,
              ytPositionMs = ytPositionMs,
              ytDurationMs = ytDurationMs,
              enabled = canControlPlayback,
              onSeekTo = onSeekTo,
            )
          }
        }
      }

      // Live Chat Feed + Quick Emoji Bar + Typing Bar below movie
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surface)
          .imePadding(),
      ) {
        if (!session.isSolo) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            listOf("😂", "🔥", "❤️", "😱", "👏", "🍿").forEach { emoji ->
              Surface(
                onClick = { onSendReaction(emoji) },
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape,
                modifier = Modifier.size(48.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(text = emoji, fontSize = 18.sp)
                }
              }
            }
            if (clarityRewindState.active) {
              Surface(color = SyncCyan.copy(alpha = 0.2f), shape = RoundedCornerShape(999.dp)) {
                Text(
                  text = "Clarity ${clarityRewindState.remainingSec}s",
                  style = MaterialTheme.typography.labelSmall,
                  color = SyncCyan,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }
            if (sleepTimerState.isActive) {
              Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), shape = RoundedCornerShape(999.dp)) {
                Text(
                  text = "🌙 ${CinemaSleepTimer.formatRemaining(sleepTimerState)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }
          }
          LazyColumn(
            state = chatListState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .padding(horizontal = 10.dp),
          ) {
            items(chatMessages, key = { it.id }) { msg ->
              ChatBubble(msg)
            }
          }
          CinemaTypingBar(
            draft = quickDraft,
            quickReplies = customQuickReplies,
            spoilerArmed = quickSpoilerArmed,
            hasAudioPermission = hasAudioPermission,
            onRequestAudioPermission = onRequestAudioPermission,
            onDraftChange = {
              quickDraft = it
              onTypingChanged(it.isNotBlank())
            },
            onToggleSpoiler = { quickSpoilerArmed = !quickSpoilerArmed },
            onSend = { text, sp ->
              onSendSpoilerChat(text, sp)
              quickDraft = ""
              quickSpoilerArmed = false
              onTypingChanged(false)
            },
            onQuickReplyTap = { phrase -> onSendChat(phrase) },
            applyImePadding = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
          )
        } else {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "Solo Theater View • Tap fullscreen above to expand",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    return
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(letterboxBg)
      .onSizeChanged { containerSize = it },
  ) {
    // 1. Direct hardware SurfaceView composition (NEVER TextureView!)
    if (session.watchMode == WatchMode.YOUTUBE) {
      YouTubePlayerHost(
        videoId = session.mediaRef,
        handle = ytHandle,
        onReady = onYtReady,
        onStateChanged = onYtStateChanged,
        onError = onYtError,
        modifier = Modifier.fillMaxSize(),
      )
    } else if (exoPlayer != null) {
      ExoSurfaceViewWithSubtitles(
        player = exoPlayer,
        subtitleStyle = subtitleStyle,
        modifier = Modifier
          .fillMaxSize()
          .then(videoScaleModifier),
      )
    }

    // 1b. Late-Night Warm Eye-Care Overlay (0%–40% subtle amber dim)
    if (eyeCareDimFraction > 0.01f) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(androidx.compose.ui.graphics.Color(0xFFFFA000).copy(alpha = eyeCareDimFraction * 0.42f)),
      )
    }

    // Pure clean video inside Picture-in-Picture mode
    if (inPipMode) return@Box

    // 2. Cinema Gesture Layer
    Box(
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(isLocked, canControlPlayback, containerSize) {
          detectTapGestures(
            onTap = {
              lastInteractionMs = System.currentTimeMillis()
              restoreBrightnessIfDimmed()
              hudVisible = !hudVisible
            },
            onDoubleTap = { offset ->
              lastInteractionMs = System.currentTimeMillis()
              restoreBrightnessIfDimmed()
              if (isLocked || !canControlPlayback) return@detectTapGestures
              if (offset.x < containerSize.width * 0.4f) {
                onSeekDelta(-10_000L)
                doubleTapFeedback = "−10s"
              } else if (offset.x > containerSize.width * 0.6f) {
                onSeekDelta(10_000L)
                doubleTapFeedback = "+10s"
              } else {
                onPlayPauseClick()
              }
            },
          )
        }
        .pointerInput(isLocked, containerSize) {
          if (isLocked) return@pointerInput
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
        .pointerInput(isLocked) {
          if (isLocked) return@pointerInput
          detectTransformGestures { _, _, zoom, _ ->
            if (zoom != 1f) pinchScale = (pinchScale * zoom).coerceIn(1f, 2.2f)
          }
        },
    )

    // 1c. Dual Subtitle Top Track (isolated lightweight 300ms lookup)
    if (secondarySubEnabled && secondarySubCues.isNotEmpty() && session.watchMode != WatchMode.YOUTUBE) {
      DualSubtitleTopOverlay(
        exoPlayer = exoPlayer,
        cues = secondarySubCues,
        delayMs = subtitleStyle.delayMs,
        sizeSp = secondarySubSizeSp,
        colorChoice = secondarySubColor,
        modifier = Modifier
          .align(Alignment.TopCenter)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(top = if (hudVisible) 66.dp else 18.dp, start = 20.dp, end = 20.dp),
      )
    }

    // 3. Floating Reactions Pool (max 8 recycled slots)
    if (!cinemaFocusMode) {
      FloatingReactionsLayer(particles = reactions, modifier = Modifier.fillMaxSize())
    }

    // 3b. Synced "Look Here!" Laser Pointer Ripples (max 3 concurrent)
    if (pointerRipples.isNotEmpty()) {
      ScreenPointerOverlay(ripples = pointerRipples, modifier = Modifier.fillMaxSize())
    }

    // 3c. Pointer tap capture layer (only intercepts touches when Pointer Mode is active & unlocked)
    if (pointerModeEnabled && !isLocked) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(containerSize) {
            detectTapGestures { offset ->
              val nx = offset.x / containerSize.width.coerceAtLeast(1)
              val ny = offset.y / containerSize.height.coerceAtLeast(1)
              onPointerTap(nx, ny)
            }
          },
      ) {
        Surface(
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier
            .align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 60.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          ) {
            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
            Text(
              text = "Pointer ON • Tap video to point",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          }
        }
      }
    }

    if (isBuffering) {
      CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.align(Alignment.Center),
      )
    }

    // Double-Tap ±10s Feedback
    AnimatedVisibility(
      visible = doubleTapFeedback.isNotEmpty(),
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(color = CinemaScrim, shape = RoundedCornerShape(16.dp)) {
        Text(
          text = doubleTapFeedback,
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
      }
    }

    // Brightness / Volume Swipe Pill
    AnimatedVisibility(
      visible = gestureHudLabel.isNotEmpty(),
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.TopCenter)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(top = 64.dp),
    ) {
      Surface(
        color = GlassPillSurface,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = if (gestureHudLabel == "Brightness") Icons.Rounded.Brightness6 else Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = "$gestureHudLabel ${(gestureHudProgress * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    // 3-2-1 Sync Countdown
    AnimatedVisibility(
      visible = countdownNumber != null && countdownNumber > 0,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        color = OledObsidian.copy(alpha = 0.84f),
        border = BorderStroke(2.dp, CinemaCoral),
        shape = CircleShape,
        modifier = Modifier.size(120.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = "${countdownNumber ?: 3}",
              style = MaterialTheme.typography.displayLarge.copy(fontSize = 48.sp),
              color = CinemaCoral,
            )
            Text("SYNC PLAY", style = MaterialTheme.typography.labelSmall, color = SyncCyan)
          }
        }
      }
    }

    // Incoming Voice Note / Partner Status Pill
    val activeBannerText = incomingVoiceLabel.ifBlank { partnerStatusPill }
    if (!session.isSolo && activeBannerText.isNotBlank()) {
      val bannerColor = if (incomingVoiceLabel.isNotBlank()) SyncCyan else WarnAmber
      Surface(
        color = GlassPillSurface,
        border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
          .align(Alignment.TopCenter)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(top = 56.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (incomingVoiceLabel.isNotBlank()) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = SyncCyan, modifier = Modifier.size(14.dp))
          }
          Text(text = activeBannerText, style = MaterialTheme.typography.labelSmall, color = bannerColor)
        }
      }
    }

    // Live PTT Recording Pulse Indicator
    if (isRecordingVoice) {
      val pulse by rememberInfiniteTransition(label = "micPulse").animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse),
        label = "pulseScale",
      )
      Surface(
        color = CinemaCoral.copy(alpha = 0.92f),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
          .align(Alignment.Center)
          .graphicsLayer {
            scaleX = pulse
            scaleY = pulse
          },
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Rounded.Mic, contentDescription = null, tint = OledObsidian)
          Text(
            text = "Recording ${recordingElapsedSec}s / 10s • Release to send",
            style = MaterialTheme.typography.titleSmall,
            color = OledObsidian,
          )
        }
      }
    }

    // Live Mini-Poll Corner Pill (non-intrusive translucent)
    if (!session.isSolo && !cinemaFocusMode && activePoll != null) {
      LivePollCornerPill(
        poll = activePoll,
        onVote = onVotePoll,
        onDismiss = onDismissPoll,
        modifier = Modifier
          .align(Alignment.TopStart)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(start = 14.dp, top = 76.dp),
      )
    }

    // Synced Intermission Break Card Overlay
    if (intermissionState.active) {
      IntermissionOverlay(
        state = intermissionState,
        isSolo = session.isSolo,
        onToggleReady = onMarkIntermissionReady,
        onResumeNow = onResumeIntermissionNow,
        modifier = Modifier.fillMaxSize(),
      )
    }

    // Netflix-Style Synced "Next Episode in 10s" Overlay
    AnimatedVisibility(
      visible = nextEpisodeCountdown != null && nextEpisodeCountdown > 0,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(end = 16.dp, bottom = 120.dp),
    ) {
      Surface(
        color = GlassPillSurface,
        border = BorderStroke(1.dp, SyncCyan.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("next_episode_card"),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = onCancelNextEpisode,
              modifier = Modifier.height(48.dp),
            ) { Text("Cancel") }
            Button(
              onClick = onPlayNextEpisodeNow,
              colors = ButtonDefaults.buttonColors(containerColor = SyncCyan),
              modifier = Modifier.height(48.dp),
            ) {
              Text("Play Next Together", color = OledObsidian)
            }
          }
        }
      }
    }

    // Chat Corner Preview Toast
    if (!showChatDrawer && !cinemaFocusMode) {
      ChatCornerToast(
        message = latestToastMessage,
        onClick = onToggleChat,
        modifier = Modifier
          .align(Alignment.BottomStart)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(bottom = if (hudVisible) 144.dp else 20.dp),
      )
    }

    // Cinema HUD
    AnimatedVisibility(
      visible = hudVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      if (isLocked) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        ) {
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
          // Top Bar with Tappable Live Sync Health Radar Pill
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.TopCenter)
              .background(
                Brush.verticalGradient(
                  colors = listOf(OledObsidian.copy(alpha = 0.88f), androidx.compose.ui.graphics.Color.Transparent),
                ),
              )
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onBackClick,
              modifier = Modifier.testTag("player_back_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }

            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = session.mediaTitle.ifBlank { "CineSync Theater" },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val statusColor = when (connectionState) {
                ConnectionState.CONNECTED -> LockGreen
                ConnectionState.SOLO -> SyncCyan
                ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> WarnAmber
                ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.error
              }
              Surface(
                onClick = { if (!session.isSolo) onOpenSyncRadar() },
                enabled = !session.isSolo,
                color = statusColor.copy(alpha = 0.14f),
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
                      .background(statusColor, CircleShape),
                  )
                  Text(
                    text = if (session.isSolo) {
                      "Solo Cinema"
                    } else {
                      "${session.roomCode} • ${syncMetrics.rttMs}ms • ${String.format(java.util.Locale.US, "%.2fx", syncMetrics.appliedSpeed)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    maxLines = 1,
                  )
                }
              }
            }

            if (canControlPlayback) {
              IconButton(
                onClick = onTriggerClarityRewind,
                modifier = Modifier.testTag("clarity_rewind_button"),
              ) {
                Icon(
                  Icons.Rounded.Hearing,
                  contentDescription = stringResource(R.string.cd_clarity_rewind),
                  tint = if (clarityRewindState.active) SyncCyan else MaterialTheme.colorScheme.onBackground,
                )
              }
            }
            IconButton(
              onClick = onOpenSleepTimer,
              modifier = Modifier.testTag("sleep_timer_button"),
            ) {
              Icon(
                Icons.Rounded.Bedtime,
                contentDescription = stringResource(R.string.cd_sleep_timer),
                tint = if (sleepTimerState.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
              )
            }
            if (session.watchMode == WatchMode.LOCAL) {
              IconButton(
                onClick = onOpenQueueSheet,
                modifier = Modifier.testTag("series_queue_button"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = stringResource(R.string.cd_series_queue), tint = MaterialTheme.colorScheme.secondary)
              }
            }
            IconButton(
              onClick = onOpenBookmarksSheet,
              modifier = Modifier.testTag("bookmarks_button"),
            ) {
              Icon(Icons.Rounded.BookmarkAdd, contentDescription = stringResource(R.string.cd_bookmark_scene), tint = MaterialTheme.colorScheme.onBackground)
            }
            IconButton(
              onClick = onOpenRatingSheet,
              modifier = Modifier.testTag("rate_memory_button"),
            ) {
              Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.cd_rate_memory), tint = MaterialTheme.colorScheme.primary)
            }
            if (!session.isSolo) {
              IconButton(
                onClick = onOpenInviteQrSheet,
                modifier = Modifier.testTag("share_invite_button"),
              ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = stringResource(R.string.cd_invite_qr), tint = MaterialTheme.colorScheme.secondary)
              }
              IconButton(
                onClick = onToggleFocusMode,
                modifier = Modifier.testTag("focus_mode_button"),
              ) {
                Icon(
                  Icons.Rounded.VisibilityOff,
                  contentDescription = stringResource(R.string.cd_focus_mode),
                  tint = if (cinemaFocusMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                )
              }
            }
            IconButton(
              onClick = onToggleLock,
              modifier = Modifier.testTag("lock_screen_button"),
            ) {
              Icon(Icons.Rounded.LockOpen, contentDescription = stringResource(R.string.cd_lock_screen))
            }
          }

          // Center Transport Controls
          Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
          ) {
            Surface(
              onClick = { if (canControlPlayback) onSeekDelta(-10_000L) },
              color = CinemaScrim,
              shape = CircleShape,
              modifier = Modifier.size(56.dp).testTag("rewind_10_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  Icons.Rounded.Replay10,
                  contentDescription = stringResource(R.string.cd_rewind_10),
                  tint = if (canControlPlayback) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(30.dp),
                )
              }
            }
            Surface(
              onClick = { if (canControlPlayback) onPlayPauseClick() },
              color = CinemaCoral.copy(alpha = if (canControlPlayback) 0.92f else 0.45f),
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
              onClick = { if (canControlPlayback) onSeekDelta(10_000L) },
              color = CinemaScrim,
              shape = CircleShape,
              modifier = Modifier.size(56.dp).testTag("forward_10_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  Icons.Rounded.Forward10,
                  contentDescription = stringResource(R.string.cd_forward_10),
                  tint = if (canControlPlayback) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(30.dp),
                )
              }
            }
          }

          // Hold-to-Talk Encrypted Voice Button (Side-Right)
          if (!session.isSolo && !cinemaFocusMode) {
            Column(
              modifier = Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(end = 14.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Surface(
                color = if (isRecordingVoice) CinemaCoral else GlassPillSurface,
                border = BorderStroke(1.5.dp, if (isRecordingVoice) CinemaCoral else SyncCyan),
                shape = CircleShape,
                modifier = Modifier
                  .size(56.dp)
                  .pointerInput(Unit) {
                    detectTapGestures(
                      onPress = {
                        onStartVoiceHold()
                        val released = tryAwaitRelease()
                        if (released) onStopVoiceSend() else onCancelVoice()
                      },
                    )
                  }
                  .testTag("hold_to_talk_mic_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = stringResource(R.string.cd_hold_to_talk),
                    tint = if (isRecordingVoice) OledObsidian else SyncCyan,
                  )
                }
              }
              IconButton(
                onClick = onToggleMuteVoiceNotes,
                modifier = Modifier.testTag("mute_voice_button"),
              ) {
                Icon(
                  imageVector = if (muteVoiceNotes) Icons.Rounded.MicOff else Icons.AutoMirrored.Rounded.VolumeUp,
                  contentDescription = stringResource(R.string.cd_mute_voice_notes),
                  tint = if (muteVoiceNotes) CinemaCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }

          // Bottom Controls
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter)
              .background(
                Brush.verticalGradient(
                  colors = listOf(androidx.compose.ui.graphics.Color.Transparent, OledObsidian.copy(alpha = 0.94f)),
                ),
              )
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(horizontal = 10.dp, vertical = 6.dp),
          ) {
            // Skip Intro + Ready Handshake + V3 Fun Controls Row
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (canControlPlayback) {
                Surface(
                  onClick = onSkipIntro,
                  color = GlassPillSurface,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                  shape = RoundedCornerShape(999.dp),
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("skip_intro_button"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(Icons.Rounded.FastForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("+${skipIntroSeconds}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                  }
                }
              }
              if (!session.isSolo) {
                IconButton(
                  onClick = onTogglePointerMode,
                  modifier = Modifier.testTag("pointer_mode_button"),
                ) {
                  Icon(
                    Icons.Rounded.TouchApp,
                    contentDescription = stringResource(R.string.cd_pointer_mode),
                    tint = if (pointerModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(
                  onClick = onOpenIntermissionPicker,
                  modifier = Modifier.testTag("intermission_button"),
                ) {
                  Icon(
                    Icons.Rounded.Coffee,
                    contentDescription = stringResource(R.string.cd_intermission),
                    tint = MaterialTheme.colorScheme.secondary,
                  )
                }
                IconButton(
                  onClick = onSendNudge,
                  enabled = nudgeCooldownSec <= 0,
                  modifier = Modifier.testTag("nudge_partner_button"),
                ) {
                  Icon(
                    Icons.Rounded.WavingHand,
                    contentDescription = stringResource(R.string.cd_nudge_partner),
                    tint = if (nudgeCooldownSec <= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                  )
                }
                // Partner presence aura chip
                Surface(
                  color = GlassPillSurface,
                  shape = RoundedCornerShape(999.dp),
                  border = BorderStroke(1.dp, LockGreen.copy(alpha = 0.4f)),
                ) {
                  Text(
                    text = "${partnerPresence.emoji} ${partnerPresence.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
              Spacer(Modifier.weight(1f))
              if (!session.isSolo && (!selfReady || !partnerReady)) {
                Button(
                  onClick = onToggleReady,
                  colors = ButtonDefaults.buttonColors(containerColor = if (selfReady) LockGreen else MaterialTheme.colorScheme.secondary),
                  modifier = Modifier.height(48.dp).testTag("ready_handshake_button"),
                ) {
                  Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondary)
                  Spacer(Modifier.width(4.dp))
                  Text(if (selfReady) "Ready ✓" else "Ready", color = MaterialTheme.colorScheme.onSecondary)
                }
              }
            }

            IsolatedSeekBar(
              exoPlayer = exoPlayer,
              watchMode = session.watchMode,
              ytPositionMs = ytPositionMs,
              ytDurationMs = ytDurationMs,
              enabled = canControlPlayback,
              onSeekTo = onSeekTo,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (!session.isSolo) {
                  IconButton(onClick = onOpenOffsetSheet, modifier = Modifier.testTag("sync_offset_button")) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.cd_sync_offset), tint = SyncCyan)
                  }
                  if (session.isHost) {
                    Surface(
                      onClick = onTogglePolicy,
                      color = GlassPillSurface,
                      shape = RoundedCornerShape(10.dp),
                      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                      modifier = Modifier.height(48.dp),
                    ) {
                      Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                          text = if (session.controlPolicy == ControlPolicy.HOST_ONLY) "Host" else "All",
                          style = MaterialTheme.typography.labelSmall,
                        )
                      }
                    }
                  }
                }
                if (session.watchMode != WatchMode.YOUTUBE) {
                  IconButton(onClick = onOpenAudioEnhancerSheet, modifier = Modifier.testTag("audio_enhancer_button")) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = stringResource(R.string.cd_audio_enhancer), tint = CinemaCoral)
                  }
                  IconButton(onClick = onOpenAudioSheet, modifier = Modifier.testTag("audio_track_button")) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = stringResource(R.string.cd_audio_tracks))
                  }
                  IconButton(onClick = onOpenSubtitleSheet, modifier = Modifier.testTag("subtitle_button")) {
                    Icon(
                      Icons.Rounded.Subtitles,
                      contentDescription = stringResource(R.string.cd_subtitles),
                      tint = if (subtitleStyle.enabled) CinemaCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }

              Row(verticalAlignment = Alignment.CenterVertically) {
                if (session.watchMode != WatchMode.YOUTUBE) {
                  IconButton(onClick = onCycleResizeMode, modifier = Modifier.testTag("resize_mode_button")) {
                    Icon(Icons.Rounded.AspectRatio, contentDescription = stringResource(R.string.cd_resize_mode))
                  }
                }
                if (!session.isSolo && !cinemaFocusMode) {
                  IconButton(
                    onClick = { showQuickTypeBar = !showQuickTypeBar },
                    modifier = Modifier.testTag("quick_type_toggle_button"),
                  ) {
                    Icon(
                      Icons.Rounded.Keyboard,
                      contentDescription = stringResource(R.string.cd_chat),
                      tint = if (showQuickTypeBar) SyncCyan else MaterialTheme.colorScheme.onBackground,
                    )
                  }
                  IconButton(onClick = onTogglePortraitTheater, modifier = Modifier.testTag("split_theater_button")) {
                    Icon(
                      Icons.Rounded.Splitscreen,
                      contentDescription = stringResource(R.string.cd_split_theater),
                      tint = MaterialTheme.colorScheme.secondary,
                    )
                  }
                  IconButton(onClick = onToggleChat, modifier = Modifier.testTag("toggle_chat_button")) {
                    Icon(
                      Icons.AutoMirrored.Rounded.Chat,
                      contentDescription = stringResource(R.string.cd_chat),
                      tint = if (showChatDrawer) CinemaCoral else MaterialTheme.colorScheme.onBackground,
                    )
                  }
                }
                IconButton(onClick = onToggleFullscreen, modifier = Modifier.testTag("fullscreen_button")) {
                  Icon(
                    if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = stringResource(R.string.cd_fullscreen),
                  )
                }
              }
            }
          }
        }
      }
    }

    // Active V4 Clarity Rewind / Sleep Timer status chips
    if (clarityRewindState.active || sleepTimerState.isActive) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(top = 60.dp, end = 12.dp),
      ) {
        if (clarityRewindState.active) {
          Surface(color = SyncCyan.copy(alpha = 0.22f), shape = RoundedCornerShape(999.dp)) {
            Text(
              text = "Clarity ${clarityRewindState.remainingSec}s",
              style = MaterialTheme.typography.labelSmall,
              color = SyncCyan,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        if (sleepTimerState.isActive) {
          Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), shape = RoundedCornerShape(999.dp)) {
            Text(
              text = "🌙 ${CinemaSleepTimer.formatRemaining(sleepTimerState)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }
    }

    // Zero-Flicker Floating Landscape Typing Bar (uses imePadding ONLY on this overlay)
    if (showQuickTypeBar && !showChatDrawer && !session.isSolo && !cinemaFocusMode) {
      CinemaTypingBar(
        draft = quickDraft,
        quickReplies = customQuickReplies,
        spoilerArmed = quickSpoilerArmed,
        hasAudioPermission = hasAudioPermission,
        onRequestAudioPermission = onRequestAudioPermission,
        onDraftChange = {
          quickDraft = it
          onTypingChanged(it.isNotBlank())
        },
        onToggleSpoiler = { quickSpoilerArmed = !quickSpoilerArmed },
        onSend = { text, sp ->
          onSendSpoilerChat(text, sp)
          quickDraft = ""
          quickSpoilerArmed = false
          onTypingChanged(false)
          showQuickTypeBar = false
        },
        onQuickReplyTap = { phrase -> onSendChat(phrase) },
        applyImePadding = true,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(horizontal = 10.dp, vertical = 8.dp),
      )
    }

    // Slide-In Chat Drawer
    if (!session.isSolo && !cinemaFocusMode) {
      ChatDrawerOverlay(
        visible = showChatDrawer,
        messages = chatMessages,
        quickReplies = customQuickReplies,
        hasAudioPermission = hasAudioPermission,
        onRequestAudioPermission = onRequestAudioPermission,
        onSendMessage = onSendChat,
        onSendSpoilerMessage = onSendSpoilerChat,
        onSendReaction = onSendReaction,
        onCreatePoll = onCreatePoll,
        onTypingChanged = onTypingChanged,
        onClose = onToggleChat,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
    }
  }
}

@Composable
private fun ExoSurfaceViewWithSubtitles(
  player: ExoPlayer,
  subtitleStyle: CinemaSubtitleStyle,
  modifier: Modifier = Modifier,
) {
  var subtitleViewRef by remember { mutableStateOf<SubtitleView?>(null) }

  DisposableEffect(player, subtitleStyle.delayMs) {
    val delayMs = subtitleStyle.delayMs.coerceAtLeast(0L)
    val listener = object : Player.Listener {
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
    onDispose {
      player.removeListener(listener)
      player.clearVideoSurface()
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

        val surfaceView = SurfaceView(ctx).apply {
          layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
          )
        }
        addView(surfaceView)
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
      val sv = frame.getChildAt(0) as? SurfaceView
      if (sv != null) player.setVideoSurfaceView(sv)
    },
  )
}

@Composable
private fun IsolatedSeekBar(
  exoPlayer: ExoPlayer?,
  watchMode: WatchMode,
  ytPositionMs: Long,
  ytDurationMs: Long,
  enabled: Boolean,
  onSeekTo: (Long) -> Unit,
) {
  var posMs by remember { mutableLongStateOf(0L) }
  var durMs by remember { mutableLongStateOf(0L) }
  var dragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(0f) }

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

  val displayPos = if (watchMode == WatchMode.YOUTUBE) ytPositionMs else posMs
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
      color = MaterialTheme.colorScheme.onSurface,
    )
    Slider(
      value = fraction,
      onValueChange = {
        if (enabled) {
          dragging = true
          dragFraction = it
        }
      },
      onValueChangeFinished = {
        if (enabled && displayDur > 0L) {
          onSeekTo((dragFraction * displayDur).toLong())
        }
        dragging = false
      },
      enabled = enabled,
      colors = SliderDefaults.colors(
        thumbColor = CinemaCoral,
        activeTrackColor = CinemaCoral,
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      ),
      modifier = Modifier
        .weight(1f)
        .testTag("cinema_seekbar"),
    )
    Text(
      text = formatShortTime(displayDur),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    color = androidx.compose.ui.graphics.Color(0x9906070B),
    shape = RoundedCornerShape(8.dp),
    modifier = modifier,
  ) {
    Text(
      text = activeText,
      color = androidx.compose.ui.graphics.Color(colorChoice.argb),
      fontSize = sizeSp.sp,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
  }
}

