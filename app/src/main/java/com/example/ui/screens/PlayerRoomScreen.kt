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
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.model.ChatMessage
import com.example.model.ConnectionState
import com.example.model.ControlPolicy
import com.example.model.ReactionParticle
import com.example.model.RoomSession
import com.example.model.SubtitleConfig
import com.example.model.SyncMetrics
import com.example.model.VideoResizeOption
import com.example.model.WatchMode
import com.example.player.YouTubePlayerHandle
import com.example.player.YouTubePlayerHost
import com.example.ui.components.ChatCornerToast
import com.example.ui.components.ChatDrawerOverlay
import com.example.ui.components.FloatingReactionsLayer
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
  cinemaFocusMode: Boolean,
  isLandscape: Boolean,
  resizeOption: VideoResizeOption,
  subtitleConfig: SubtitleConfig,
  syncMetrics: SyncMetrics,
  partnerName: String,
  partnerStatusPill: String,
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
  onToggleReady: () -> Unit,
  onTogglePolicy: () -> Unit,
  onToggleLock: () -> Unit,
  onToggleFocusMode: () -> Unit,
  onToggleFullscreen: () -> Unit,
  onCycleResizeMode: () -> Unit,
  onShareInvite: () -> Unit,
  onOpenOffsetSheet: () -> Unit,
  onOpenAudioSheet: () -> Unit,
  onOpenSubtitleSheet: () -> Unit,
  onToggleChat: () -> Unit,
  onSendChat: (String) -> Unit,
  onSendReaction: (String) -> Unit,
  onYtReady: () -> Unit,
  onYtStateChanged: (isPlaying: Boolean, isBuffering: Boolean, posMs: Long, durMs: Long) -> Unit,
  onYtError: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val audioManager = remember(context) {
    context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  }

  var hudVisible by remember { mutableStateOf(true) }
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

  // Auto-hide HUD after 4 seconds while actively playing
  LaunchedEffect(hudVisible, isPlaying, showChatDrawer, isLocked) {
    if (hudVisible && isPlaying && !showChatDrawer && !isLocked) {
      delay(4000L)
      hudVisible = false
    }
  }

  // Auto-clear brief gesture/double-tap indicators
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

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(OledObsidian)
      .onSizeChanged { containerSize = it },
  ) {
    // 1. Hardware Video Surface (SurfaceView for ExoPlayer, never TextureView!)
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
        subtitleConfig = subtitleConfig,
        modifier = Modifier
          .fillMaxSize()
          .then(videoScaleModifier),
      )
    }

    // 2. Cinema Gesture Layer (Tap, Double-Tap ±10s, Brightness/Volume swipe, Pinch-Zoom)
    Box(
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(isLocked, canControlPlayback, containerSize) {
          detectTapGestures(
            onTap = {
              hudVisible = !hudVisible
            },
            onDoubleTap = { offset ->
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
                // Left swipe: Screen brightness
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
                // Right swipe: Media volume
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
            if (zoom != 1f) {
              pinchScale = (pinchScale * zoom).coerceIn(1f, 2.2f)
            }
          }
        },
    )

    // 3. Floating Reactions Pool (Max 8 recycled particles)
    if (!cinemaFocusMode) {
      FloatingReactionsLayer(
        particles = reactions,
        modifier = Modifier.fillMaxSize(),
      )
    }

    // 4. Buffering Spinner
    if (isBuffering) {
      CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.align(Alignment.Center),
      )
    }

    // 5. Double-Tap ±10s Feedback Flash
    AnimatedVisibility(
      visible = doubleTapFeedback.isNotEmpty(),
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        color = CinemaScrim,
        shape = RoundedCornerShape(16.dp),
      ) {
        Text(
          text = doubleTapFeedback,
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
      }
    }

    // 6. Brightness / Volume Swipe HUD Pill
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
            imageVector = if (gestureHudLabel == "Brightness") Icons.Rounded.Brightness6 else Icons.Rounded.VolumeUp,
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

    // 7. Synchronized 3-2-1 Countdown Overlay
    AnimatedVisibility(
      visible = countdownNumber != null && countdownNumber > 0,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        color = OledObsidian.copy(alpha = 0.82f),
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
            Text(
              text = "SYNC PLAY",
              style = MaterialTheme.typography.labelSmall,
              color = SyncCyan,
            )
          }
        }
      }
    }

    // 8. Subtle Partner Status Pill (always readable even when HUD is hidden)
    if (!session.isSolo && partnerStatusPill.isNotBlank()) {
      Surface(
        color = GlassPillSurface,
        border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
          .align(Alignment.TopCenter)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(top = 56.dp),
      ) {
        Text(
          text = partnerStatusPill,
          style = MaterialTheme.typography.labelSmall,
          color = WarnAmber,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
      }
    }

    // 9. Chat Corner Preview Toast (when drawer closed & not in Focus mode)
    if (!showChatDrawer && !cinemaFocusMode) {
      ChatCornerToast(
        message = latestToastMessage,
        onClick = onToggleChat,
        modifier = Modifier
          .align(Alignment.BottomStart)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(bottom = if (hudVisible) 136.dp else 20.dp),
      )
    }

    // 10. Cinema HUD (Locked vs Full Controls)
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
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = stringResource(R.string.cd_lock_screen),
                tint = CinemaCoral,
              )
            }
          }
        }
      } else {
        Box(modifier = Modifier.fillMaxSize()) {
          // Top gradient & bar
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
              .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onBackClick,
              modifier = Modifier.testTag("player_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onBackground,
              )
            }

            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = session.mediaTitle.ifBlank { "CineSync Theater" },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                val statusColor = when (connectionState) {
                  ConnectionState.CONNECTED -> LockGreen
                  ConnectionState.SOLO -> SyncCyan
                  ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> WarnAmber
                  ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.error
                }
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .background(statusColor, CircleShape),
                )
                Text(
                  text = if (session.isSolo) {
                    "Solo Cinema"
                  } else {
                    "${session.roomCode} • ${connectionState.label} • ${syncMetrics.rttMs}ms"
                  },
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                )
              }
            }

            if (!session.isSolo) {
              IconButton(
                onClick = onShareInvite,
                modifier = Modifier.testTag("share_invite_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Share,
                  contentDescription = stringResource(R.string.cd_share_invite),
                  tint = SyncCyan,
                )
              }
              IconButton(
                onClick = onToggleFocusMode,
                modifier = Modifier.testTag("focus_mode_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.VisibilityOff,
                  contentDescription = stringResource(R.string.cd_focus_mode),
                  tint = if (cinemaFocusMode) CinemaCoral else MaterialTheme.colorScheme.onBackground,
                )
              }
            }

            IconButton(
              onClick = onToggleLock,
              modifier = Modifier.testTag("lock_screen_button"),
            ) {
              Icon(
                imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = stringResource(R.string.cd_lock_screen),
                tint = MaterialTheme.colorScheme.onBackground,
              )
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
              modifier = Modifier
                .size(56.dp)
                .testTag("rewind_10_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.Replay10,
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
              modifier = Modifier
                .size(72.dp)
                .testTag("play_pause_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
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
              modifier = Modifier
                .size(56.dp)
                .testTag("forward_10_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.Forward10,
                  contentDescription = stringResource(R.string.cd_forward_10),
                  tint = if (canControlPlayback) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(30.dp),
                )
              }
            }
          }

          // Bottom gradient, Ready Handshake, Isolated Seekbar & Tool Row
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter)
              .background(
                Brush.verticalGradient(
                  colors = listOf(androidx.compose.ui.graphics.Color.Transparent, OledObsidian.copy(alpha = 0.92f)),
                ),
              )
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(horizontal = 12.dp, vertical = 8.dp),
          ) {
            if (!session.isSolo && (!selfReady || !partnerReady)) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Button(
                  onClick = onToggleReady,
                  colors = ButtonDefaults.buttonColors(
                    containerColor = if (selfReady) LockGreen else SyncCyan,
                  ),
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("ready_handshake_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = OledObsidian,
                  )
                  Spacer(Modifier.width(6.dp))
                  Text(
                    text = if (selfReady) "Ready ✓ (Tap to Cancel)" else "I’m Ready (3-2-1 Play)",
                    color = OledObsidian,
                  )
                }
                if (partnerName.isNotBlank()) {
                  Text(
                    text = if (partnerReady) "$partnerName ready ✓" else "Waiting for $partnerName…",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (partnerReady) LockGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            // Isolated seekbar prevents 500ms timer from recomposing the whole player tree
            IsolatedSeekBar(
              exoPlayer = exoPlayer,
              watchMode = session.watchMode,
              ytPositionMs = ytPositionMs,
              ytDurationMs = ytDurationMs,
              enabled = canControlPlayback,
              onSeekTo = onSeekTo,
            )

            // Bottom Action Bar
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (!session.isSolo) {
                  IconButton(
                    onClick = onOpenOffsetSheet,
                    modifier = Modifier.testTag("sync_offset_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Tune,
                      contentDescription = stringResource(R.string.cd_sync_offset),
                      tint = SyncCyan,
                    )
                  }
                  if (session.isHost) {
                    Surface(
                      onClick = onTogglePolicy,
                      color = GlassPillSurface,
                      shape = RoundedCornerShape(10.dp),
                      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                      modifier = Modifier.height(48.dp),
                    ) {
                      Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp),
                      ) {
                        Text(
                          text = if (session.controlPolicy == ControlPolicy.HOST_ONLY) "Host Only" else "Everyone",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                      }
                    }
                  }
                }
                if (session.watchMode != WatchMode.YOUTUBE) {
                  IconButton(
                    onClick = onOpenAudioSheet,
                    modifier = Modifier.testTag("audio_track_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.AudioFile,
                      contentDescription = stringResource(R.string.cd_audio_tracks),
                      tint = MaterialTheme.colorScheme.onBackground,
                    )
                  }
                  IconButton(
                    onClick = onOpenSubtitleSheet,
                    modifier = Modifier.testTag("subtitle_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Subtitles,
                      contentDescription = stringResource(R.string.cd_subtitles),
                      tint = if (subtitleConfig.enabled) CinemaCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }

              Row(verticalAlignment = Alignment.CenterVertically) {
                if (session.watchMode != WatchMode.YOUTUBE) {
                  IconButton(
                    onClick = onCycleResizeMode,
                    modifier = Modifier.testTag("resize_mode_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.AspectRatio,
                      contentDescription = stringResource(R.string.cd_resize_mode),
                      tint = MaterialTheme.colorScheme.onBackground,
                    )
                  }
                }
                if (!session.isSolo && !cinemaFocusMode) {
                  IconButton(
                    onClick = onToggleChat,
                    modifier = Modifier.testTag("toggle_chat_button"),
                  ) {
                    Icon(
                      imageVector = Icons.AutoMirrored.Rounded.Chat,
                      contentDescription = stringResource(R.string.cd_chat),
                      tint = if (showChatDrawer) CinemaCoral else MaterialTheme.colorScheme.onBackground,
                    )
                  }
                }
                IconButton(
                  onClick = onToggleFullscreen,
                  modifier = Modifier.testTag("fullscreen_button"),
                ) {
                  Icon(
                    imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = stringResource(R.string.cd_fullscreen),
                    tint = MaterialTheme.colorScheme.onBackground,
                  )
                }
              }
            }
          }
        }
      }
    }

    // 11. Slide-In Glassmorphic Chat Drawer
    if (!session.isSolo && !cinemaFocusMode) {
      ChatDrawerOverlay(
        visible = showChatDrawer,
        messages = chatMessages,
        onSendMessage = onSendChat,
        onSendReaction = onSendReaction,
        onClose = onToggleChat,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
    }
  }
}

@Composable
private fun ExoSurfaceViewWithSubtitles(
  player: ExoPlayer,
  subtitleConfig: SubtitleConfig,
  modifier: Modifier = Modifier,
) {
  var subtitleViewRef by remember { mutableStateOf<SubtitleView?>(null) }

  DisposableEffect(player, subtitleConfig.delayMs) {
    val delayMs = subtitleConfig.delayMs.coerceAtLeast(0L)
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

  LaunchedEffect(subtitleConfig.sizeSp, subtitleConfig.enabled) {
    subtitleViewRef?.apply {
      visibility = if (subtitleConfig.enabled) android.view.View.VISIBLE else android.view.View.GONE
      setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleConfig.sizeSp)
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

        // Direct hardware SurfaceView composition (NEVER TextureView!)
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
          setStyle(
            CaptionStyleCompat(
              Color.WHITE,
              Color.TRANSPARENT,
              Color.TRANSPARENT,
              CaptionStyleCompat.EDGE_TYPE_OUTLINE,
              Color.BLACK,
              Typeface.DEFAULT_BOLD,
            ),
          )
          setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleConfig.sizeSp)
          setApplyEmbeddedStyles(true)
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

/**
 * Isolated seekbar timer composable: updates at 2 Hz without triggering recomposition
 * of the ExoPlayer surface, chat list, or reaction particles.
 */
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
      delay(500L)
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
