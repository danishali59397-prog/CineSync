package com.example.cinema

import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Pure-JVM engine for Live Cinema Play Mode:
 *  - Normalized coordinate conversion (exact alignment across different phone sizes & orientations)
 *  - Dual-color Live Neon Doodle stroke simplification & smart pause/play auto-fade
 *  - Tap-to-Stamp stickers + Tomato splat / Rose sparkle metadata
 *  - 1-tap Funny Comic Bubbles with viewport edge clamping
 *  - "Catch the Kiss / Heart" mini-game (3500ms catchable window, single-catch idempotency)
 *  - Compact allocation-light wire codec (< 1KB per stroke packet)
 */

enum class PlayModeTool(val label: String, val emoji: String) {
  DRAW("Draw", "✏️"),
  STAMP("Stamp", "🤡"),
  BUBBLE("Bubble", "💬"),
}

enum class PlayStampType(
  val emoji: String,
  val label: String,
  val isCatchable: Boolean = false,
) {
  TOMATO("🍅", "Tomato"),
  ROSE("🌹", "Rose"),
  KISS("💋", "Kiss", isCatchable = true),
  HEART("❤️", "Heart", isCatchable = true),
  CROWN("👑", "Crown"),
  CLOWN("🤡", "Clown"),
  SKULL("💀", "Skull");

  companion object {
    fun fromKey(raw: String): PlayStampType? =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
  }
}

enum class PlayBubbleCaption(val text: String) {
  JHOOTA("Jhoota! 🤥"),
  OSCAR("Oscar do isko 🏆"),
  BILKUL_TUMHARI("Bilkul tumhari tarah ❤️"),
  OVERACTING("Overacting 😂"),
  PEECHE_DEKHO("Peeche dekho! 👀"),
  CUTE("Cute!! 🥺");

  companion object {
    fun fromKey(raw: String): PlayBubbleCaption? =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
  }
}

data class NormalizedPoint(
  val nx: Float,
  val ny: Float,
)

object NormalizedViewportMath {
  fun toNormalized(x: Float, y: Float, viewportWidth: Float, viewportHeight: Float): NormalizedPoint {
    val w = viewportWidth.coerceAtLeast(1f)
    val h = viewportHeight.coerceAtLeast(1f)
    return NormalizedPoint(
      nx = (x / w).coerceIn(0f, 1f),
      ny = (y / h).coerceIn(0f, 1f),
    )
  }

  fun toViewportX(nx: Float, viewportWidth: Float): Float =
    nx.coerceIn(0f, 1f) * viewportWidth.coerceAtLeast(0f)

  fun toViewportY(ny: Float, viewportHeight: Float): Float =
    ny.coerceIn(0f, 1f) * viewportHeight.coerceAtLeast(0f)

  /**
   * Clamps a comic speech bubble's top-left anchor inside [viewportWidth] x [viewportHeight]
   * with [marginPx] padding so text never clips off screen edges.
   */
  fun clampBubbleTopLeft(
    anchorX: Float,
    anchorY: Float,
    bubbleWidth: Float,
    bubbleHeight: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    marginPx: Float = 8f,
    pointerGapPx: Float = 10f,
  ): Pair<Float, Float> {
    val maxLeft = (viewportWidth - bubbleWidth - marginPx).coerceAtLeast(marginPx)
    val left = (anchorX - bubbleWidth / 2f).coerceIn(marginPx, maxLeft)
    val maxTop = (viewportHeight - bubbleHeight - marginPx).coerceAtLeast(marginPx)
    val desiredTop = anchorY - bubbleHeight - pointerGapPx
    val top = desiredTop.coerceIn(marginPx, maxTop)
    return left to top
  }
}

object StrokeSimplifier {
  const val MIN_DISTANCE = 0.012f
  const val MAX_POINTS_PER_STROKE = 40
  const val STREAM_THROTTLE_MS = 90L

  fun shouldAppend(points: List<NormalizedPoint>, next: NormalizedPoint): Boolean {
    if (points.size >= MAX_POINTS_PER_STROKE) return false
    val last = points.lastOrNull() ?: return true
    val dist = hypot((next.nx - last.nx).toDouble(), (next.ny - last.ny).toDouble()).toFloat()
    return dist >= MIN_DISTANCE
  }

  fun appendSimplified(points: List<NormalizedPoint>, next: NormalizedPoint): List<NormalizedPoint> {
    val clamped = NormalizedPoint(next.nx.coerceIn(0f, 1f), next.ny.coerceIn(0f, 1f))
    return if (shouldAppend(points, clamped)) points + clamped else points
  }

  fun simplifyAll(raw: List<NormalizedPoint>): List<NormalizedPoint> {
    if (raw.isEmpty()) return emptyList()
    val out = ArrayList<NormalizedPoint>(raw.size.coerceAtMost(MAX_POINTS_PER_STROKE))
    for (pt in raw) {
      val clamped = NormalizedPoint(pt.nx.coerceIn(0f, 1f), pt.ny.coerceIn(0f, 1f))
      if (shouldAppend(out, clamped)) {
        out.add(clamped)
        if (out.size >= MAX_POINTS_PER_STROKE) break
      }
    }
    return out
  }
}

data class CanvasStroke(
  val id: String,
  val senderId: String,
  val isHostColor: Boolean,
  val points: List<NormalizedPoint>,
  val createdAtMs: Long,
  val updatedAtMs: Long = createdAtMs,
  val finished: Boolean = false,
  val drawnWhilePaused: Boolean = false,
  val resumeFadeStartMs: Long = 0L,
)

data class CanvasStamp(
  val id: String,
  val nx: Float,
  val ny: Float,
  val stampType: PlayStampType,
  val senderId: String,
  val isMine: Boolean,
  val createdAtMs: Long,
  val catchableUntilMs: Long = createdAtMs + LiveCanvasRules.CATCH_WINDOW_MS,
  val caught: Boolean = false,
)

data class CanvasBubble(
  val id: String,
  val nx: Float,
  val ny: Float,
  val caption: PlayBubbleCaption,
  val senderId: String,
  val isMine: Boolean,
  val createdAtMs: Long,
)

data class HeartCatchBurst(
  val id: String,
  val nx: Float,
  val ny: Float,
  val emoji: String,
  val createdAtMs: Long,
)

data class LiveCanvasState(
  val strokes: List<CanvasStroke> = emptyList(),
  val stamps: List<CanvasStamp> = emptyList(),
  val bubbles: List<CanvasBubble> = emptyList(),
  val catchBursts: List<HeartCatchBurst> = emptyList(),
) {
  val hasActiveItems: Boolean
    get() = strokes.isNotEmpty() || stamps.isNotEmpty() || bubbles.isNotEmpty() || catchBursts.isNotEmpty()
}

object LiveCanvasRules {
  const val MAX_ACTIVE_STROKES = 16
  const val MAX_ACTIVE_STAMPS = 12
  const val MAX_ACTIVE_BUBBLES = 12
  const val MAX_ACTIVE_BURSTS = 8

  const val STROKE_HOLD_PLAYING_MS = 3_200L
  const val STROKE_FADE_PLAYING_MS = 800L
  const val STROKE_TOTAL_PLAYING_MS = STROKE_HOLD_PLAYING_MS + STROKE_FADE_PLAYING_MS // 4000ms

  const val STROKE_MAX_PAUSED_MS = 20_000L
  const val STROKE_RESUME_FADE_MS = 1_200L

  const val STAMP_LIFETIME_MS = 4_000L
  const val STAMP_DEBOUNCE_MS = 300L
  const val BUBBLE_LIFETIME_MS = 4_000L
  const val CATCH_WINDOW_MS = 3_500L
  const val CATCH_BURST_DURATION_MS = 1_400L

  val HEART_CATCH_HAPTIC_MS: LongArray = longArrayOf(0L, 45L, 65L, 45L)
  const val TOMATO_SPLAT_HAPTIC_MS = 40L

  fun strokeAlpha(stroke: CanvasStroke, nowMs: Long, isPlaying: Boolean): Float {
    if (!stroke.finished) return 1f
    val refTime = stroke.updatedAtMs
    return if (stroke.drawnWhilePaused) {
      if (!isPlaying && stroke.resumeFadeStartMs == 0L) {
        val elapsedPaused = (nowMs - refTime).coerceAtLeast(0L)
        if (elapsedPaused >= STROKE_MAX_PAUSED_MS) 0f else if (elapsedPaused > STROKE_MAX_PAUSED_MS - 800L) {
          ((STROKE_MAX_PAUSED_MS - elapsedPaused) / 800f).coerceIn(0f, 1f)
        } else {
          1f
        }
      } else {
        val fadeStart = if (stroke.resumeFadeStartMs > 0L) stroke.resumeFadeStartMs else nowMs
        val elapsed = (nowMs - fadeStart).coerceAtLeast(0L)
        (1f - (elapsed.toFloat() / STROKE_RESUME_FADE_MS)).coerceIn(0f, 1f)
      }
    } else {
      val elapsed = (nowMs - refTime).coerceAtLeast(0L)
      when {
        elapsed <= STROKE_HOLD_PLAYING_MS -> 1f
        elapsed >= STROKE_TOTAL_PLAYING_MS -> 0f
        else -> (1f - ((elapsed - STROKE_HOLD_PLAYING_MS).toFloat() / STROKE_FADE_PLAYING_MS)).coerceIn(0f, 1f)
      }
    }
  }

  fun stampAlpha(stamp: CanvasStamp, nowMs: Long): Float {
    val elapsed = (nowMs - stamp.createdAtMs).coerceAtLeast(0L)
    if (elapsed >= STAMP_LIFETIME_MS) return 0f
    return if (elapsed < 3_200L) 1f else (1f - ((elapsed - 3_200L) / 800f)).coerceIn(0f, 1f)
  }

  fun bubbleAlpha(bubble: CanvasBubble, nowMs: Long): Float {
    val elapsed = (nowMs - bubble.createdAtMs).coerceAtLeast(0L)
    if (elapsed >= BUBBLE_LIFETIME_MS) return 0f
    return if (elapsed < 3_250L) 1f else (1f - ((elapsed - 3_250L) / 750f)).coerceIn(0f, 1f)
  }

  fun isStampCatchable(stamp: CanvasStamp, nowMs: Long): Boolean =
    !stamp.isMine &&
      !stamp.caught &&
      stamp.stampType.isCatchable &&
      nowMs in stamp.createdAtMs..stamp.catchableUntilMs

  fun upsertStroke(state: LiveCanvasState, stroke: CanvasStroke): LiveCanvasState {
    val trimmedPoints = stroke.points.take(StrokeSimplifier.MAX_POINTS_PER_STROKE)
    val sanitized = stroke.copy(points = trimmedPoints)
    val idx = state.strokes.indexOfFirst { it.id == sanitized.id }
    val next = if (idx >= 0) {
      state.strokes.toMutableList().also { it[idx] = sanitized }
    } else {
      (state.strokes + sanitized).takeLast(MAX_ACTIVE_STROKES)
    }
    return state.copy(strokes = next)
  }

  fun onPlaybackResumed(state: LiveCanvasState, nowMs: Long): LiveCanvasState {
    if (state.strokes.isEmpty()) return state
    var changed = false
    val updated = state.strokes.map { s ->
      if (s.drawnWhilePaused && s.finished && s.resumeFadeStartMs == 0L) {
        changed = true
        s.copy(resumeFadeStartMs = nowMs)
      } else {
        s
      }
    }
    return if (changed) state.copy(strokes = updated) else state
  }

  fun addStamp(state: LiveCanvasState, stamp: CanvasStamp): LiveCanvasState {
    if (state.stamps.any { it.id == stamp.id }) return state
    return state.copy(stamps = (state.stamps + stamp).takeLast(MAX_ACTIVE_STAMPS))
  }

  fun addBubble(state: LiveCanvasState, bubble: CanvasBubble): LiveCanvasState {
    if (state.bubbles.any { it.id == bubble.id }) return state
    return state.copy(bubbles = (state.bubbles + bubble).takeLast(MAX_ACTIVE_BUBBLES))
  }

  /**
   * Attempts a single idempotent catch on [stampId].
   * Returns Pair(updatedState, triggeredBurstOrNull).
   */
  fun attemptCatch(
    state: LiveCanvasState,
    stampId: String,
    nowMs: Long,
    requirePartnerOrigin: Boolean,
  ): Pair<LiveCanvasState, HeartCatchBurst?> {
    val target = state.stamps.firstOrNull { it.id == stampId } ?: return state to null
    if (target.caught || !target.stampType.isCatchable) return state to null
    if (requirePartnerOrigin && target.isMine) return state to null
    if (nowMs > target.catchableUntilMs || nowMs < target.createdAtMs) return state to null

    val burst = HeartCatchBurst(
      id = "catch_${target.id}",
      nx = target.nx,
      ny = target.ny,
      emoji = target.stampType.emoji,
      createdAtMs = nowMs,
    )
    val remainingStamps = state.stamps.filterNot { it.id == stampId }
    val nextBursts = (state.catchBursts + burst).takeLast(MAX_ACTIVE_BURSTS)
    return state.copy(stamps = remainingStamps, catchBursts = nextBursts) to burst
  }

  fun pruneExpired(state: LiveCanvasState, nowMs: Long, isPlaying: Boolean): LiveCanvasState {
    if (!state.hasActiveItems) return state
    val nextStrokes = state.strokes.filter { strokeAlpha(it, nowMs, isPlaying) > 0.005f }
    val nextStamps = state.stamps.filter { stampAlpha(it, nowMs) > 0.005f }
    val nextBubbles = state.bubbles.filter { bubbleAlpha(it, nowMs) > 0.005f }
    val nextBursts = state.catchBursts.filter { (nowMs - it.createdAtMs) < CATCH_BURST_DURATION_MS }
    return if (
      nextStrokes.size == state.strokes.size &&
      nextStamps.size == state.stamps.size &&
      nextBubbles.size == state.bubbles.size &&
      nextBursts.size == state.catchBursts.size
    ) {
      state
    } else {
      LiveCanvasState(nextStrokes, nextStamps, nextBubbles, nextBursts)
    }
  }
}

/**
 * Compact pipe-delimited wire codec for encrypted MQTT canvas events (< 1KB per stroke).
 */
object CanvasWireCodec {
  data class StrokePacket(
    val id: String,
    val isHostColor: Boolean,
    val finished: Boolean,
    val drawnWhilePaused: Boolean,
    val points: List<NormalizedPoint>,
  )

  data class StampPacket(
    val id: String,
    val nx: Float,
    val ny: Float,
    val stampType: PlayStampType,
  )

  data class BubblePacket(
    val id: String,
    val nx: Float,
    val ny: Float,
    val caption: PlayBubbleCaption,
  )

  data class CatchPacket(
    val stampId: String,
    val nx: Float,
    val ny: Float,
  )

  private fun q(v: Float): Int = (v.coerceIn(0f, 1f) * 1000f).roundToInt()
  private fun dq(raw: String): Float? = raw.toIntOrNull()?.let { (it / 1000f).coerceIn(0f, 1f) }

  fun encodeStroke(packet: StrokePacket): String {
    val pts = packet.points.take(StrokeSimplifier.MAX_POINTS_PER_STROKE)
    val ptsStr = pts.joinToString(";") { "${q(it.nx)},${q(it.ny)}" }
    val safeId = packet.id.replace("|", "").take(16)
    return buildString(160) {
      append(safeId)
      append('|')
      append(if (packet.isHostColor) '1' else '0')
      append('|')
      append(if (packet.finished) '1' else '0')
      append('|')
      append(if (packet.drawnWhilePaused) '1' else '0')
      append('|')
      append(ptsStr)
    }
  }

  fun decodeStroke(raw: String): StrokePacket? {
    val parts = raw.split('|')
    if (parts.size < 5 || parts[0].isBlank()) return null
    val pts = parts[4].split(';').mapNotNull { token ->
      val xy = token.split(',')
      if (xy.size != 2) return@mapNotNull null
      val nx = dq(xy[0]) ?: return@mapNotNull null
      val ny = dq(xy[1]) ?: return@mapNotNull null
      NormalizedPoint(nx, ny)
    }.take(StrokeSimplifier.MAX_POINTS_PER_STROKE)
    if (pts.isEmpty()) return null
    return StrokePacket(
      id = parts[0],
      isHostColor = parts[1] == "1",
      finished = parts[2] == "1",
      drawnWhilePaused = parts[3] == "1",
      points = pts,
    )
  }

  fun encodeStamp(packet: StampPacket): String =
    "${packet.id.replace("|", "").take(16)}|${q(packet.nx)}|${q(packet.ny)}|${packet.stampType.name}"

  fun decodeStamp(raw: String): StampPacket? {
    val parts = raw.split('|')
    if (parts.size < 4 || parts[0].isBlank()) return null
    val nx = dq(parts[1]) ?: return null
    val ny = dq(parts[2]) ?: return null
    val type = PlayStampType.fromKey(parts[3]) ?: return null
    return StampPacket(parts[0], nx, ny, type)
  }

  fun encodeBubble(packet: BubblePacket): String =
    "${packet.id.replace("|", "").take(16)}|${q(packet.nx)}|${q(packet.ny)}|${packet.caption.name}"

  fun decodeBubble(raw: String): BubblePacket? {
    val parts = raw.split('|')
    if (parts.size < 4 || parts[0].isBlank()) return null
    val nx = dq(parts[1]) ?: return null
    val ny = dq(parts[2]) ?: return null
    val caption = PlayBubbleCaption.fromKey(parts[3]) ?: return null
    return BubblePacket(parts[0], nx, ny, caption)
  }

  fun encodeCatch(packet: CatchPacket): String =
    "${packet.stampId.replace("|", "").take(16)}|${q(packet.nx)}|${q(packet.ny)}"

  fun decodeCatch(raw: String): CatchPacket? {
    val parts = raw.split('|')
    if (parts.size < 3 || parts[0].isBlank()) return null
    val nx = dq(parts[1]) ?: return null
    val ny = dq(parts[2]) ?: return null
    return CatchPacket(parts[0], nx, ny)
  }
}
