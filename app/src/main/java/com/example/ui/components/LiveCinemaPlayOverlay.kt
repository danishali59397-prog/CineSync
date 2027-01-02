package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cinema.CanvasBubble
import com.example.cinema.CanvasStamp
import com.example.cinema.CanvasStroke
import com.example.cinema.HeartCatchBurst
import com.example.cinema.LiveCanvasRules
import com.example.cinema.LiveCanvasState
import com.example.cinema.NormalizedPoint
import com.example.cinema.NormalizedViewportMath
import com.example.cinema.PlayBubbleCaption
import com.example.cinema.PlayModeTool
import com.example.cinema.PlayStampType
import com.example.cinema.StrokeSimplifier
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.SyncCyan
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val NeonPink = Color(0xFFFF3B8E)
private val NeonCyan = Color(0xFF00E5FF)
private val PlayToolbarBg = Color(0xD912141E)
private val PlayToolbarBorder = Color(0x33FFFFFF)
private val TomatoRed = Color(0xFFE53935)
private val RoseGold = Color(0xFFFFD54F)

/**
 * Single lightweight Compose overlay for Live Cinema Play Mode.
 *
 * - Runs ONE `withFrameNanos` frame ticker strictly while `canvasState.hasActiveItems == true`
 *   (exits immediately when idle -> 0% idle CPU/battery).
 * - When Play Mode is OFF, places ZERO full-screen touch interceptor over the video — only
 *   localized `56.dp x 56.dp` clickable targets directly on top of catchable partner 💋/❤️ stamps.
 * - Uses NO `Modifier.blur()`, NO bitmaps, NO GIFs.
 */
@Composable
fun LiveCinemaPlayOverlay(
  canvasState: LiveCanvasState,
  playModeEnabled: Boolean,
  isPlaying: Boolean,
  isHostColor: Boolean,
  isAppInForeground: Boolean,
  onStrokeStream: (id: String, points: List<NormalizedPoint>, finished: Boolean) -> Unit,
  onPlaceStamp: (nx: Float, ny: Float, type: PlayStampType) -> Unit,
  onPlaceBubble: (nx: Float, ny: Float, caption: PlayBubbleCaption) -> Unit,
  onCatchStamp: (CanvasStamp) -> Unit,
  onPruneExpired: (nowMs: Long) -> Unit,
  onClosePlayMode: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedTool by remember { mutableStateOf(PlayModeTool.DRAW) }
  var selectedStamp by remember { mutableStateOf(PlayStampType.TOMATO) }
  var selectedBubble by remember { mutableStateOf(PlayBubbleCaption.JHOOTA) }
  var activeStrokeId by remember { mutableStateOf("") }
  var activePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
  var lastStreamSentMs by remember { mutableLongStateOf(0L) }
  var lastStampSentMs by remember { mutableLongStateOf(0L) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }

  // Reset local in-progress stroke whenever Play Mode closes
  LaunchedEffect(playModeEnabled) {
    if (!playModeEnabled) {
      activeStrokeId = ""
      activePoints = emptyList()
    }
  }

  // ONE single frame ticker — runs ONLY while there is at least one active item on canvas!
  var frameNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  val shouldTick = isAppInForeground && (canvasState.hasActiveItems || activePoints.isNotEmpty())
  val latestOnPrune by rememberUpdatedState(onPruneExpired)

  LaunchedEffect(shouldTick) {
    if (!shouldTick) return@LaunchedEffect
    frameNowMs = System.currentTimeMillis()
    var lastPruneMs = 0L
    while (true) {
      withFrameNanos {
        val now = System.currentTimeMillis()
        frameNowMs = now
        if (now - lastPruneMs >= 200L) {
          lastPruneMs = now
          latestOnPrune(now)
        }
      }
    }
  }

  val nowMs = if (shouldTick) frameNowMs else System.currentTimeMillis()

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .onSizeChanged { viewportSize = it },
  ) {
    val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
    val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
    val density = LocalDensity.current

    // 1. Touch capture layer — active strictly when Play Mode is ON
    if (playModeEnabled) {
      val latestStrokeCallback by rememberUpdatedState(onStrokeStream)
      val latestStampCallback by rememberUpdatedState(onPlaceStamp)
      val latestBubbleCallback by rememberUpdatedState(onPlaceBubble)

      Box(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(selectedTool, selectedStamp, selectedBubble, viewportSize) {
            if (selectedTool == PlayModeTool.DRAW) {
              detectDragGestures(
                onDragStart = { start ->
                  val pt = NormalizedViewportMath.toNormalized(start.x, start.y, widthPx, heightPx)
                  val id = UUID.randomUUID().toString().take(10)
                  activeStrokeId = id
                  activePoints = listOf(pt)
                  lastStreamSentMs = System.currentTimeMillis()
                  latestStrokeCallback(id, activePoints, false)
                },
                onDrag = { change, _ ->
                  change.consume()
                  val pt = NormalizedViewportMath.toNormalized(change.position.x, change.position.y, widthPx, heightPx)
                  val next = StrokeSimplifier.appendSimplified(activePoints, pt)
                  if (next.size != activePoints.size) {
                    activePoints = next
                    val t = System.currentTimeMillis()
                    if (t - lastStreamSentMs >= StrokeSimplifier.STREAM_THROTTLE_MS && activeStrokeId.isNotEmpty()) {
                      lastStreamSentMs = t
                      latestStrokeCallback(activeStrokeId, next, false)
                    }
                  }
                },
                onDragEnd = {
                  if (activeStrokeId.isNotEmpty() && activePoints.isNotEmpty()) {
                    latestStrokeCallback(activeStrokeId, activePoints, true)
                  }
                  activeStrokeId = ""
                  activePoints = emptyList()
                },
                onDragCancel = {
                  if (activeStrokeId.isNotEmpty() && activePoints.isNotEmpty()) {
                    latestStrokeCallback(activeStrokeId, activePoints, true)
                  }
                  activeStrokeId = ""
                  activePoints = emptyList()
                },
              )
            } else {
              detectTapGestures(
                onTap = { offset ->
                  val t = System.currentTimeMillis()
                  if (selectedTool == PlayModeTool.STAMP) {
                    if (t - lastStampSentMs >= LiveCanvasRules.STAMP_DEBOUNCE_MS) {
                      lastStampSentMs = t
                      val pt = NormalizedViewportMath.toNormalized(offset.x, offset.y, widthPx, heightPx)
                      latestStampCallback(pt.nx, pt.ny, selectedStamp)
                    }
                  } else {
                    if (t - lastStampSentMs >= LiveCanvasRules.STAMP_DEBOUNCE_MS) {
                      lastStampSentMs = t
                      val pt = NormalizedViewportMath.toNormalized(offset.x, offset.y, widthPx, heightPx)
                      latestBubbleCallback(pt.nx, pt.ny, selectedBubble)
                    }
                  }
                },
              )
            }
          }
          .testTag("play_mode_touch_surface"),
      )
    }

    // 2. Single lightweight Canvas rendering neon strokes + splat/sparkle/halo/heart-burst FX
    if (canvasState.hasActiveItems || activePoints.isNotEmpty()) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        fun drawNeonStroke(points: List<NormalizedPoint>, isHost: Boolean, alpha: Float) {
          if (points.isEmpty() || alpha <= 0.005f) return
          val color = if (isHost) NeonPink else NeonCyan
          if (points.size == 1) {
            val c = Offset(
              NormalizedViewportMath.toViewportX(points[0].nx, w),
              NormalizedViewportMath.toViewportY(points[0].ny, h),
            )
            drawCircle(color = color.copy(alpha = 0.28f * alpha), radius = 10.dp.toPx(), center = c)
            drawCircle(color = color.copy(alpha = alpha), radius = 4.dp.toPx(), center = c)
            return
          }
          val path = Path().apply {
            moveTo(
              NormalizedViewportMath.toViewportX(points[0].nx, w),
              NormalizedViewportMath.toViewportY(points[0].ny, h),
            )
            for (i in 1 until points.size) {
              lineTo(
                NormalizedViewportMath.toViewportX(points[i].nx, w),
                NormalizedViewportMath.toViewportY(points[i].ny, h),
              )
            }
          }
          // Soft neon outer halo (NO Modifier.blur!) + bright inner core
          drawPath(
            path = path,
            color = color.copy(alpha = 0.28f * alpha),
            style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = path,
            color = color.copy(alpha = 0.96f * alpha),
            style = Stroke(width = 3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        canvasState.strokes.forEach { stroke ->
          val alpha = LiveCanvasRules.strokeAlpha(stroke, nowMs, isPlaying)
          drawNeonStroke(stroke.points, stroke.isHostColor, alpha)
        }
        if (activePoints.isNotEmpty()) {
          drawNeonStroke(activePoints, isHostColor, 1f)
        }

        // Stamp backing FX: Tomato splat ring + 6 dots, Rose 6 sparkles, Catchable pink halo ring
        canvasState.stamps.forEach { stamp ->
          val elapsed = (nowMs - stamp.createdAtMs).coerceAtLeast(0L)
          val alpha = LiveCanvasRules.stampAlpha(stamp, nowMs)
          if (alpha <= 0.005f) return@forEach
          val cx = NormalizedViewportMath.toViewportX(stamp.nx, w)
          val cy = NormalizedViewportMath.toViewportY(stamp.ny, h)

          when (stamp.stampType) {
            PlayStampType.TOMATO -> {
              val p = (elapsed.toFloat() / 650f).coerceIn(0f, 1f)
              val slideY = ((elapsed - 400L).coerceAtLeast(0L) / 3600f) * 18.dp.toPx()
              drawCircle(
                color = TomatoRed.copy(alpha = 0.30f * alpha),
                radius = (26.dp.toPx() * (0.4f + 0.6f * p)),
                center = Offset(cx, cy + slideY),
              )
              drawCircle(
                color = TomatoRed.copy(alpha = 0.72f * alpha),
                radius = (30.dp.toPx() * (0.5f + 0.5f * p)),
                style = Stroke(width = 2.5.dp.toPx()),
                center = Offset(cx, cy + slideY),
              )
              for (i in 0 until 6) {
                val angle = (2.0 * PI * i / 6.0) + 0.35
                val dist = (22f + (i % 2) * 10f).dp.toPx() * p
                drawCircle(
                  color = TomatoRed.copy(alpha = 0.85f * alpha),
                  radius = (3.6f + (i % 3) * 1.1f).dp.toPx(),
                  center = Offset(
                    cx + (cos(angle) * dist).toFloat(),
                    cy + slideY + (sin(angle) * dist).toFloat(),
                  ),
                )
              }
            }
            PlayStampType.ROSE -> {
              val p = (elapsed.toFloat() / 1600f).coerceIn(0f, 1f)
              for (i in 0 until 6) {
                val angle = (2.0 * PI * i / 6.0) - (PI / 2.0)
                val dist = (24f + 26f * p).dp.toPx()
                val sparkColor = if (i % 2 == 0) RoseGold else NeonPink
                drawCircle(
                  color = sparkColor.copy(alpha = (1f - p * 0.6f) * alpha),
                  radius = (3.5f * (1f - p * 0.4f)).dp.toPx(),
                  center = Offset(
                    cx + (cos(angle) * dist).toFloat(),
                    cy + (sin(angle) * dist).toFloat(),
                  ),
                )
              }
            }
            else -> Unit
          }

          if (LiveCanvasRules.isStampCatchable(stamp, nowMs)) {
            val pulse = 0.5f + 0.5f * sin(elapsed * 0.009f)
            drawCircle(
              color = NeonPink.copy(alpha = (0.35f + 0.45f * pulse) * alpha),
              radius = (26.dp.toPx() + pulse * 10.dp.toPx()),
              style = Stroke(width = 2.6.dp.toPx()),
              center = Offset(cx, cy),
            )
          }
        }

        // Celebratory Heart Catch Burst: 10 hearts/sparkles radiating out from (nx, ny)
        canvasState.catchBursts.forEach { burst ->
          val elapsed = (nowMs - burst.createdAtMs).coerceAtLeast(0L)
          val p = (elapsed.toFloat() / LiveCanvasRules.CATCH_BURST_DURATION_MS).coerceIn(0f, 1f)
          if (p >= 1f) return@forEach
          val cx = NormalizedViewportMath.toViewportX(burst.nx, w)
          val cy = NormalizedViewportMath.toViewportY(burst.ny, h)
          val alpha = (1f - p).coerceIn(0f, 1f)
          val maxDist = 78.dp.toPx()
          for (i in 0 until 10) {
            val angle = (2.0 * PI * i / 10.0) - (PI / 2.0)
            val dist = maxDist * p
            val c = if (i % 2 == 0) NeonPink else RoseGold
            drawCircle(
              color = c.copy(alpha = alpha),
              radius = (5.5f * (1f - p * 0.45f)).dp.toPx(),
              center = Offset(
                cx + (cos(angle) * dist).toFloat(),
                cy + (sin(angle) * dist).toFloat(),
              ),
            )
          }
        }
      }

      // 3. Crisp Emoji Stamps + Localized 56.dp Catch Targets (never blocks rest of video!)
      canvasState.stamps.forEach { stamp ->
        key(stamp.id) {
          val alpha = LiveCanvasRules.stampAlpha(stamp, nowMs)
          if (alpha > 0.005f) {
            val elapsed = (nowMs - stamp.createdAtMs).coerceAtLeast(0L)
            val cx = NormalizedViewportMath.toViewportX(stamp.nx, widthPx)
            val cy = NormalizedViewportMath.toViewportY(stamp.ny, heightPx)
            val catchable = LiveCanvasRules.isStampCatchable(stamp, nowMs)

            val scale = when (stamp.stampType) {
              PlayStampType.TOMATO -> {
                val t = (elapsed.toFloat() / 220f).coerceIn(0f, 1f)
                1.9f - 0.9f * t
              }
              PlayStampType.ROSE -> {
                val t = (elapsed.toFloat() / 420f).coerceIn(0f, 1f)
                when {
                  t < 0.6f -> 0.4f + (t / 0.6f) * 0.8f
                  else -> 1.2f - ((t - 0.6f) / 0.4f) * 0.2f
                }
              }
              else -> {
                val t = (elapsed.toFloat() / 360f).coerceIn(0f, 1f)
                when {
                  t < 0.55f -> 0.35f + (t / 0.55f) * 0.9f
                  else -> 1.25f - ((t - 0.55f) / 0.45f) * 0.25f
                }
              }
            }
            val slideYPx = if (stamp.stampType == PlayStampType.TOMATO) {
              with(density) { (((elapsed - 400L).coerceAtLeast(0L) / 3600f) * 18.dp.toPx()) }
            } else {
              0f
            }
            val rot = when (stamp.stampType) {
              PlayStampType.TOMATO -> 0f
              PlayStampType.ROSE -> sin(elapsed * 0.004f) * 6f
              else -> sin(elapsed * 0.006f) * 9f
            }
            val targetSizePx = with(density) { 56.dp.toPx() }
            val interactionSource = remember(stamp.id) { MutableInteractionSource() }

            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(56.dp)
                .offset {
                  IntOffset(
                    (cx - targetSizePx / 2f).roundToInt(),
                    (cy - targetSizePx / 2f + slideYPx).roundToInt(),
                  )
                }
                .then(
                  if (catchable) {
                    Modifier
                      .semantics { contentDescription = "Catch ${stamp.stampType.label}" }
                      .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = { onCatchStamp(stamp) },
                      )
                      .testTag("catch_stamp_${stamp.id}")
                  } else {
                    Modifier
                  },
                ),
            ) {
              Text(
                text = stamp.stampType.emoji,
                fontSize = 36.sp,
                modifier = Modifier.graphicsLayer {
                  scaleX = scale
                  scaleY = scale
                  rotationZ = rot
                  this.alpha = alpha
                },
              )
            }
          }
        }
      }

      // 4. Floating Comic Speech Bubbles (edge-clamped so text never clips!)
      canvasState.bubbles.forEach { bubble ->
        key(bubble.id) {
          ComicSpeechBubbleOverlay(
            bubble = bubble,
            nowMs = nowMs,
            viewportWidthPx = widthPx,
            viewportHeightPx = heightPx,
          )
        }
      }

      // 5. Floating "💋 Caught!" / "❤️ Caught!" badges
      canvasState.catchBursts.forEach { burst ->
        key(burst.id) {
          HeartCatchBadgeOverlay(
            burst = burst,
            nowMs = nowMs,
            viewportWidthPx = widthPx,
            viewportHeightPx = heightPx,
          )
        }
      }
    }

    // 6. Sleek floating mini-toolbar along the bottom edge of the video area when Play Mode is ON
    AnimatedVisibility(
      visible = playModeEnabled,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
      PlayModeMiniToolbar(
        selectedTool = selectedTool,
        selectedStamp = selectedStamp,
        selectedBubble = selectedBubble,
        isHostColor = isHostColor,
        onSelectTool = { selectedTool = it },
        onSelectStamp = { selectedStamp = it },
        onSelectBubble = { selectedBubble = it },
        onClose = onClosePlayMode,
      )
    }
  }
}

@Composable
private fun ComicSpeechBubbleOverlay(
  bubble: CanvasBubble,
  nowMs: Long,
  viewportWidthPx: Float,
  viewportHeightPx: Float,
) {
  val alpha = LiveCanvasRules.bubbleAlpha(bubble, nowMs)
  if (alpha <= 0.005f) return
  val elapsed = (nowMs - bubble.createdAtMs).coerceAtLeast(0L)
  val popScale = if (elapsed < 220L) {
    0.55f + (elapsed / 220f) * 0.45f
  } else {
    1f
  }

  val density = LocalDensity.current
  var measuredSize by remember(bubble.id) { mutableStateOf(IntSize.Zero) }
  val estW = if (measuredSize.width > 0) measuredSize.width.toFloat() else with(density) { 150.dp.toPx() }
  val estH = if (measuredSize.height > 0) measuredSize.height.toFloat() else with(density) { 42.dp.toPx() }

  val anchorX = NormalizedViewportMath.toViewportX(bubble.nx, viewportWidthPx)
  val anchorY = NormalizedViewportMath.toViewportY(bubble.ny, viewportHeightPx)
  val marginPx = with(density) { 8.dp.toPx() }
  val pointerGapPx = with(density) { 8.dp.toPx() }

  val (leftPx, topPx) = NormalizedViewportMath.clampBubbleTopLeft(
    anchorX = anchorX,
    anchorY = anchorY,
    bubbleWidth = estW,
    bubbleHeight = estH,
    viewportWidth = viewportWidthPx,
    viewportHeight = viewportHeightPx,
    marginPx = marginPx,
    pointerGapPx = pointerGapPx,
  )

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
      .onSizeChanged { measuredSize = it }
      .graphicsLayer {
        scaleX = popScale
        scaleY = popScale
        this.alpha = alpha
      }
      .testTag("comic_bubble_${bubble.id}"),
  ) {
    Surface(
      color = Color(0xF5FFFFFF),
      border = BorderStroke(1.5.dp, Color(0xFF141724)),
      shape = RoundedCornerShape(14.dp),
      shadowElevation = 4.dp,
    ) {
      Text(
        text = bubble.caption.text,
        color = Color(0xFF11131C),
        fontSize = 12.5.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      )
    }
    Canvas(modifier = Modifier.size(width = 12.dp, height = 6.dp)) {
      val tri = Path().apply {
        moveTo(0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width / 2f, size.height)
        close()
      }
      drawPath(tri, color = Color(0xF5FFFFFF))
    }
  }
}

@Composable
private fun HeartCatchBadgeOverlay(
  burst: HeartCatchBurst,
  nowMs: Long,
  viewportWidthPx: Float,
  viewportHeightPx: Float,
) {
  val elapsed = (nowMs - burst.createdAtMs).coerceAtLeast(0L)
  val p = (elapsed.toFloat() / LiveCanvasRules.CATCH_BURST_DURATION_MS).coerceIn(0f, 1f)
  if (p >= 1f) return
  val density = LocalDensity.current
  val cx = NormalizedViewportMath.toViewportX(burst.nx, viewportWidthPx)
  val cy = NormalizedViewportMath.toViewportY(burst.ny, viewportHeightPx)
  val driftY = with(density) { (p * 42.dp.toPx()) }
  val badgeHalfW = with(density) { 52.dp.toPx() }
  val left = (cx - badgeHalfW).coerceIn(8f, (viewportWidthPx - badgeHalfW * 2f - 8f).coerceAtLeast(8f))
  val alpha = if (p > 0.65f) ((1f - p) / 0.35f).coerceIn(0f, 1f) else 1f

  Surface(
    color = Color(0xEB150B1F),
    border = BorderStroke(1.2.dp, NeonPink),
    shape = RoundedCornerShape(999.dp),
    modifier = Modifier
      .offset { IntOffset(left.roundToInt(), (cy - 22f - driftY).roundToInt()) }
      .graphicsLayer {
        this.alpha = alpha
        val s = if (p < 0.16f) 0.6f + (p / 0.16f) * 0.55f else 1.05f
        scaleX = s
        scaleY = s
      }
      .testTag("heart_catch_badge"),
  ) {
    Text(
      text = "${burst.emoji} Caught!",
      color = RoseGold,
      fontSize = 13.sp,
      fontWeight = FontWeight.ExtraBold,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
    )
  }
}

@Composable
private fun PlayModeMiniToolbar(
  selectedTool: PlayModeTool,
  selectedStamp: PlayStampType,
  selectedBubble: PlayBubbleCaption,
  isHostColor: Boolean,
  onSelectTool: (PlayModeTool) -> Unit,
  onSelectStamp: (PlayStampType) -> Unit,
  onSelectBubble: (PlayBubbleCaption) -> Unit,
  onClose: () -> Unit,
) {
  Surface(
    color = PlayToolbarBg,
    border = BorderStroke(1.dp, PlayToolbarBorder),
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("play_mode_mini_toolbar"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      // Sub-picker for Stamp or Bubble mode (compact, horizontally scrollable)
      if (selectedTool == PlayModeTool.STAMP) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PlayStampType.entries.forEach { stamp ->
            val active = stamp == selectedStamp
            Surface(
              onClick = { onSelectStamp(stamp) },
              color = if (active) NeonPink.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
              border = BorderStroke(1.dp, if (active) NeonPink else Color.Transparent),
              shape = CircleShape,
              modifier = Modifier
                .size(48.dp)
                .testTag("play_stamp_${stamp.name.lowercase()}"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(text = stamp.emoji, fontSize = 20.sp)
              }
            }
          }
        }
      } else if (selectedTool == PlayModeTool.BUBBLE) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PlayBubbleCaption.entries.forEach { caption ->
            val active = caption == selectedBubble
            Surface(
              onClick = { onSelectBubble(caption) },
              color = if (active) Color(0xF5FFFFFF) else Color.White.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, if (active) SyncCyan else Color.White.copy(alpha = 0.22f)),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("play_bubble_${caption.name.lowercase()}"),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
              ) {
                Text(
                  text = caption.text,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = if (active) Color(0xFF11131C) else Color.White,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }

      // Main compact mode row: Draw | Stamp | Bubble | Close (✕)
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        PlayModeTool.entries.forEach { tool ->
          val active = tool == selectedTool
          val accent = when {
            tool == PlayModeTool.DRAW && isHostColor -> NeonPink
            tool == PlayModeTool.DRAW -> NeonCyan
            tool == PlayModeTool.STAMP -> RoseGold
            else -> SyncCyan
          }
          Surface(
            onClick = { onSelectTool(tool) },
            color = if (active) accent.copy(alpha = 0.24f) else Color.Transparent,
            border = BorderStroke(1.dp, if (active) accent else Color.White.copy(alpha = 0.16f)),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("play_tool_${tool.name.lowercase()}"),
          ) {
            Row(
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 8.dp),
            ) {
              Text(text = tool.emoji, fontSize = 14.sp)
              Text(
                text = " ${tool.label}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) Color.White else Color.White.copy(alpha = 0.78f),
                maxLines = 1,
              )
            }
          }
        }
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClose)
            .testTag("play_mode_close_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Exit Play Mode",
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}
