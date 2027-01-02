package com.example.flagship

import java.util.zip.CRC32
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM flagship streaming engines for CineSync.
 * Zero Android framework dependencies so every engine is 100% unit-testable on JVM.
 */

data class DetectedStream(
  val url: String,
  val isHls: Boolean,
  val referer: String = "",
  val origin: String = "",
  val userAgent: String = "",
  val cookie: String = "",
  val title: String = "",
  val sourcePageUrl: String = "",
) {
  /** Builds safe HTTP request headers for ExoPlayer DefaultHttpDataSource. */
  fun toHttpHeadersMap(): Map<String, String> = buildMap {
    if (referer.isNotBlank()) put("Referer", referer.trim())
    val resolvedOrigin = origin.trim().ifBlank { PlaybackSourceRouter.originFromUrl(referer.ifBlank { sourcePageUrl }) }
    if (resolvedOrigin.isNotBlank()) put("Origin", resolvedOrigin)
    if (userAgent.isNotBlank()) put("User-Agent", userAgent.trim())
    if (cookie.isNotBlank()) put("Cookie", cookie.trim())
  }
}

/**
 * Filters intercepted WebView requests to detect playable `.m3u8` (HLS), `.mp4`, `.mkv`, and `.webm` streams
 * while ignoring ads, trackers, and tiny media segments.
 */
object StreamSnifferFilter {
  private val AD_HOSTS = listOf(
    "doubleclick.net",
    "googlesyndication.com",
    "google-analytics.com",
    "googletagmanager.com",
    "adservice.google",
    "facebook.com/tr",
    "analytics.",
    "pixel.",
    "tracker.",
  )

  private val IGNORED_EXTENSIONS = listOf(".ts", ".m4s", ".vtt", ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".woff", ".css", ".js")

  fun inspect(
    rawUrl: String,
    requestHeaders: Map<String, String> = emptyMap(),
    pageUrl: String = "",
    pageTitle: String = "",
    cookie: String = "",
  ): DetectedStream? {
    val cleanUrl = rawUrl.trim()
    if (cleanUrl.isEmpty()) return null
    val lower = cleanUrl.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
    if (AD_HOSTS.any { lower.contains(it) }) return null

    val pathOnly = lower.substringBefore('?').substringBefore('#')
    if (IGNORED_EXTENSIONS.any { pathOnly.endsWith(it) }) return null

    val isHls = pathOnly.endsWith(".m3u8") ||
      lower.contains(".m3u8?") ||
      lower.contains("m3u8") ||
      pathOnly.contains("/hls/") ||
      pathOnly.contains("/master") ||
      pathOnly.contains("/playlist") ||
      pathOnly.contains("/manifest")
    val isMp4 = pathOnly.endsWith(".mp4") || lower.contains(".mp4?")
    val isMkv = pathOnly.endsWith(".mkv") || lower.contains(".mkv?")
    val isWebm = pathOnly.endsWith(".webm") || lower.contains(".webm?")
    if (!isHls && !isMp4 && !isMkv && !isWebm) return null

    // Ignore obvious tiny preview/ad clips
    if (lower.contains("preview") && lower.contains("thumb")) return null

    val referer = requestHeaders.entries
      .firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
      ?.takeIf { it.isNotBlank() }
      ?: pageUrl.trim()
    val origin = requestHeaders.entries
      .firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
      ?.takeIf { it.isNotBlank() }
      ?: PlaybackSourceRouter.originFromUrl(referer.ifBlank { pageUrl.trim() })
    val userAgent = requestHeaders.entries
      .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
      ?.takeIf { it.isNotBlank() }
      ?: ""
    val label = pageTitle.trim().takeIf { it.isNotBlank() }
      ?: cleanUrl.substringBefore('?').substringAfterLast('/').ifBlank {
        when {
          isHls -> "HLS Stream"
          isMkv -> "MKV Stream"
          isWebm -> "WebM Stream"
          else -> "MP4 Stream"
        }
      }

    return DetectedStream(
      url = cleanUrl,
      isHls = isHls,
      referer = referer,
      origin = origin,
      userAgent = userAgent,
      cookie = cookie,
      title = label.take(64),
      sourcePageUrl = pageUrl.trim(),
    )
  }
}

data class SrtCue(
  val index: Int,
  val startMs: Long,
  val endMs: Long,
  val text: String,
)

/**
 * Pure-JVM `.srt` subtitle parser and timing-offset lookup (`±0.5s` nudge).
 */
object SrtSubtitleParser {
  private val TIMESTAMP_LINE_REGEX = Regex(
    """(\d{2}):(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{2}):(\d{2}):(\d{2})[,.](\d{3})""",
  )

  fun parse(srtContent: String): List<SrtCue> {
    if (srtContent.isBlank()) return emptyList()
    val normalized = srtContent.replace("\r\n", "\n").replace('\r', '\n').trim()
    val blocks = normalized.split(Regex("""\n{2,}"""))
    val out = ArrayList<SrtCue>(blocks.size)
    for (block in blocks) {
      val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
      if (lines.size < 2) continue
      val timeLineIdx = lines.indexOfFirst { TIMESTAMP_LINE_REGEX.containsMatchIn(it) }
      if (timeLineIdx < 0) continue
      val match = TIMESTAMP_LINE_REGEX.find(lines[timeLineIdx]) ?: continue
      val g = match.groupValues
      val startMs = toMillis(g[1], g[2], g[3], g[4])
      val endMs = toMillis(g[5], g[6], g[7], g[8])
      if (endMs <= startMs) continue
      val text = lines.drop(timeLineIdx + 1).joinToString("\n").trim()
      if (text.isEmpty()) continue
      val idx = if (timeLineIdx > 0) lines[timeLineIdx - 1].toIntOrNull() ?: (out.size + 1) else out.size + 1
      out.add(SrtCue(index = idx, startMs = startMs, endMs = endMs, text = text))
    }
    return out.sortedBy { it.startMs }
  }

  fun findActiveCue(cues: List<SrtCue>, positionMs: Long, offsetMs: Long = 0L): SrtCue? {
    val adjusted = positionMs + offsetMs
    return cues.firstOrNull { adjusted in it.startMs..it.endMs }
  }

  private fun toMillis(h: String, m: String, s: String, ms: String): Long =
    h.toLong() * 3_600_000L + m.toLong() * 60_000L + s.toLong() * 1_000L + ms.toLong()
}

data class MediaChunkPacket(
  val transferId: String,
  val mediaType: String, // "VOICE" or "PHOTO"
  val chunkIndex: Int,
  val totalChunks: Int,
  val totalChecksum: Long,
  val payload: ByteArray,
  val viewOnce: Boolean = false,
)

/**
 * Dedicated paced chunk splitter/reassembler for `<roomTopic>/media` (`qos = 0`, `retained = false`).
 * Enforces strict 4GB-safe size caps: `<= 65KB` photos, `<= 135KB` voice notes, `<= 14KB` per chunk.
 */
object MediaChunkTransfer {
  const val MAX_CHUNK_BYTES = 14 * 1024
  const val CHUNK_DELAY_MS = 60L
  const val MAX_PHOTO_BYTES = 65 * 1024
  const val MAX_VOICE_BYTES = 135 * 1024

  fun mediaSubTopic(roomTopic: String): String =
    "${roomTopic.trimEnd('/')}/media"

  fun maxBytesFor(mediaType: String): Int =
    if (mediaType.equals("PHOTO", ignoreCase = true)) MAX_PHOTO_BYTES else MAX_VOICE_BYTES

  fun crc32(bytes: ByteArray): Long {
    val crc = CRC32()
    crc.update(bytes)
    return crc.value
  }

  fun split(
    transferId: String,
    mediaType: String,
    data: ByteArray,
    viewOnce: Boolean = false,
    maxChunkBytes: Int = MAX_CHUNK_BYTES,
  ): Result<List<MediaChunkPacket>> = runCatching {
    require(data.isNotEmpty()) { "Empty media payload" }
    val limit = maxBytesFor(mediaType)
    require(data.size <= limit) { "$mediaType exceeds limit (${data.size} > $limit bytes)" }
    val safeChunkSize = maxChunkBytes.coerceIn(1024, MAX_CHUNK_BYTES)
    val totalChunks = (data.size + safeChunkSize - 1) / safeChunkSize
    val checksum = crc32(data)
    List(totalChunks) { idx ->
      val from = idx * safeChunkSize
      val to = min(data.size, from + safeChunkSize)
      MediaChunkPacket(
        transferId = transferId,
        mediaType = mediaType.uppercase(),
        chunkIndex = idx,
        totalChunks = totalChunks,
        totalChecksum = checksum,
        payload = data.copyOfRange(from, to),
        viewOnce = viewOnce,
      )
    }
  }

  fun reassemble(chunks: List<MediaChunkPacket>): Result<ByteArray> = runCatching {
    require(chunks.isNotEmpty()) { "No chunks to reassemble" }
    val expectedTotal = chunks.first().totalChunks
    val expectedChecksum = chunks.first().totalChecksum
    require(chunks.size == expectedTotal) { "Incomplete transfer (${chunks.size}/$expectedTotal)" }
    val ordered = chunks.sortedBy { it.chunkIndex }
    val totalSize = ordered.sumOf { it.payload.size }
    val out = ByteArray(totalSize)
    var offset = 0
    for (chunk in ordered) {
      System.arraycopy(chunk.payload, 0, out, offset, chunk.payload.size)
      offset += chunk.payload.size
    }
    require(crc32(out) == expectedChecksum) { "Checksum mismatch" }
    out
  }
}

/**
 * View-Once snap state that wipes bytes from RAM immediately on close and marks status "Opened".
 */
class ViewOnceMediaState(
  private var data: ByteArray?,
  var opened: Boolean = false,
) {
  val statusLabel: String
    get() = if (opened) "Opened" else "🔒 View-Once Photo"

  fun peek(): ByteArray? = if (opened) null else data

  fun markOpenedAndWipe() {
    data?.fill(0)
    data = null
    opened = true
  }
}

/**
 * Clamps extracted RGB accent colors so Ambilight stays dark-safe and high-contrast
 * on the Midnight Neo-Cinema UI.
 */
object AmbilightColorClamp {
  fun clampDarkSafeRgb(argb: Int): Int {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
    val targetLum = lum.coerceIn(0.14f, 0.34f)
    val scale = if (lum > 0.001f) targetLum / lum else 1f
    val cr = (r * scale).coerceIn(0.06f, 0.55f)
    val cg = (g * scale).coerceIn(0.06f, 0.55f)
    val cb = (b * scale).coerceIn(0.10f, 0.65f)
    return (0xFF shl 24) or
      ((cr * 255f).toInt() shl 16) or
      ((cg * 255f).toInt() shl 8) or
      (cb * 255f).toInt()
  }

  fun luminance(argb: Int): Float {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
  }
}

object PlaybackSpeedSync {
  val SUPPORTED_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

  fun normalize(speed: Float): Float =
    SUPPORTED_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f

  fun nextSpeed(current: Float): Float {
    val idx = SUPPORTED_SPEEDS.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
    return if (idx < 0) 1.0f else SUPPORTED_SPEEDS[(idx + 1) % SUPPORTED_SPEEDS.size]
  }

  fun formatLabel(speed: Float): String =
    if (speed == 1.0f) "1x" else "${speed}x".replace(".0x", "x")
}

object ReconnectBackoff {
  private val DELAYS_MS = listOf(1_000L, 2_000L, 4_000L)

  fun delayForAttempt(attemptIndex: Int): Long {
    val clamped = max(0, min(attemptIndex, DELAYS_MS.lastIndex))
    return DELAYS_MS[clamped]
  }
}

object AudioDuckingController {
  const val DUCKED_YT_VOLUME = 25
  const val NORMAL_YT_VOLUME = 100
  const val DUCKED_EXO_VOLUME = 0.25f
  const val NORMAL_EXO_VOLUME = 1.0f

  fun youtubeVolumeFor(voiceNotePlaying: Boolean): Int =
    if (voiceNotePlaying) DUCKED_YT_VOLUME else NORMAL_YT_VOLUME

  fun exoVolumeFor(voiceNotePlaying: Boolean): Float =
    if (voiceNotePlaying) DUCKED_EXO_VOLUME else NORMAL_EXO_VOLUME
}

/**
 * Pure-JVM router ensuring HTML movie watch pages (like https://hdplay4u.net/watch/...)
 * are never sent to ExoPlayer, disguised HLS streams get application/x-mpegURL MIME type,
 * and ExoPlayer container-parse errors fall back cleanly to WEB_PAGE mode.
 */
object PlaybackSourceRouter {
  const val SOURCE_WEB_PAGE = "WEB_PAGE"
  const val SOURCE_DIRECT_STREAM = "DIRECT_STREAM"
  const val MIME_HLS = "application/x-mpegURL"

  const val ERROR_CODE_PARSING_CONTAINER_MALFORMED = 3001
  const val ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED = 3003
  const val ERROR_CODE_IO_BAD_HTTP_STATUS = 2004
  const val BUFFER_FALLBACK_TIMEOUT_MS = 8_000L

  fun originFromUrl(rawUrl: String): String {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) return ""
    val schemeEnd = clean.indexOf("://")
    if (schemeEnd <= 0) return ""
    val pathStart = clean.indexOf('/', schemeEnd + 3)
    val queryStart = clean.indexOf('?', schemeEnd + 3)
    val end = listOf(pathStart, queryStart).filter { it > 0 }.minOrNull() ?: clean.length
    return clean.substring(0, end)
  }

  fun isHtmlWatchUrl(rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) return false
    val lower = clean.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    return StreamSnifferFilter.inspect(clean) == null
  }

  fun resolveSourceType(rawUrl: String): String =
    if (isHtmlWatchUrl(rawUrl)) SOURCE_WEB_PAGE else SOURCE_DIRECT_STREAM

  fun classifyMimeType(rawUrl: String): String? {
    val hit = StreamSnifferFilter.inspect(rawUrl) ?: return null
    return if (hit.isHls) MIME_HLS else null
  }

  fun shouldFallbackToWebPage(errorCode: Int, fallbackWebPageUrl: String): Boolean {
    if (fallbackWebPageUrl.isBlank()) return false
    return errorCode == ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
      errorCode == ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
      errorCode == ERROR_CODE_IO_BAD_HTTP_STATUS
  }

  fun shouldAutoFallbackOnBufferTimeout(
    isBuffering: Boolean,
    bufferingElapsedMs: Long,
    fallbackWebPageUrl: String,
  ): Boolean {
    if (!isBuffering || fallbackWebPageUrl.isBlank()) return false
    return bufferingElapsedMs >= BUFFER_FALLBACK_TIMEOUT_MS
  }
}

/**
 * Pure-JVM state controller & CSS constants for the WEB_PAGE Cinema Video Lock feature.
 * Auto-locks onto the active movie <video> / <iframe> once playback begins and lets users
 * temporarily unlock back to raw Page mode to pick servers/episodes.
 */
class WebCinemaLockController {
  var isVideoLocked: Boolean = false
    private set
  var userUnlockedPage: Boolean = false
    private set

  fun onPageNavigated() {
    isVideoLocked = false
    userUnlockedPage = false
  }

  fun onActiveVideoStarted(elementWidthPx: Int): Boolean {
    if (elementWidthPx < MIN_VIDEO_WIDTH_PX) return false
    if (userUnlockedPage) return false
    isVideoLocked = true
    return true
  }

  fun toggle(): Boolean {
    if (isVideoLocked) {
      isVideoLocked = false
      userUnlockedPage = true
    } else {
      isVideoLocked = true
      userUnlockedPage = false
    }
    return isVideoLocked
  }

  fun lockVideo() {
    isVideoLocked = true
    userUnlockedPage = false
  }

  fun unlockPage() {
    isVideoLocked = false
    userUnlockedPage = true
  }

  companion object {
    const val MIN_VIDEO_WIDTH_PX = 180
    const val LOCKED_CLASS = "__cs_cinema_locked"
    const val LOCKED_PAGE_CLASS = "__cs_page_scroll_locked"
    const val LOCKED_ANCESTOR_CLASS = "__cs_cinema_ancestor"
    const val CINEMA_LOCK_CSS =
      "html.$LOCKED_PAGE_CLASS,body.$LOCKED_PAGE_CLASS{overflow:hidden!important;overscroll-behavior:none!important;background:#000!important;}" +
        ".$LOCKED_CLASS{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;z-index:2147483647!important;background:#000!important;margin:0!important;padding:0!important;object-fit:contain!important;transform:none!important;}" +
        ".$LOCKED_ANCESTOR_CLASS{position:static!important;transform:none!important;filter:none!important;overflow:visible!important;z-index:auto!important;contain:none!important;}"
  }
}

/**
 * Pure-JVM fast ad, pop-under, analytics, and tracker blocker for WEB_PAGE WebViews.
 * Never blocks video/HLS media requests (`.m3u8`, `.ts`, `.m4s`, `.mp4`, `.mkv`, `.webm`).
 */
object WebAdBlocker {
  private val MEDIA_EXTENSIONS = listOf(".m3u8", ".ts", ".m4s", ".mp4", ".mkv", ".webm")
  private val BLOCKED_PATTERNS = listOf(
    "doubleclick.net",
    "googlesyndication.com",
    "google-analytics.com",
    "googletagmanager.com",
    "popads.net",
    "popcash.net",
    "propellerads.com",
    "exoclick.com",
    "adsterra.com",
    "juicyads.com",
    "clickadu.com",
    "yandex.ru/metrika",
    "facebook.net/tr",
  )

  fun shouldBlock(rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) return false
    val lower = clean.lowercase()
    val pathOnly = lower.substringBefore('?').substringBefore('#')
    if (MEDIA_EXTENSIONS.any { pathOnly.endsWith(it) }) return false
    return BLOCKED_PATTERNS.any { lower.contains(it) }
  }
}

/**
 * Single Source of Truth room playback state for frame-accurate Watch-Together sync.
 */
data class RoomSyncState(
  val videoUrl: String,
  val videoType: String, // "YOUTUBE", "DIRECT_STREAM", "WEB_PAGE"
  val isPlaying: Boolean,
  val anchorTimeMs: Long,
  val updatedAtMs: Long,
  val updatedBy: String,
)

object RoomSyncMath {
  const val DRIFT_THRESHOLD_MS = 1_000L
  const val HEARTBEAT_INTERVAL_MS = 2_000L

  /**
   * Latency compensation formula:
   * expectedTime = isPlaying ? anchorTime + (nowMs + clockOffsetMs - updatedAt) : anchorTime
   */
  fun computeExpectedTimeMs(
    state: RoomSyncState,
    nowMs: Long,
    clockOffsetMs: Long = 0L,
  ): Long {
    if (!state.isPlaying) return state.anchorTimeMs.coerceAtLeast(0L)
    val adjustedNow = nowMs + clockOffsetMs
    val elapsedMs = (adjustedNow - state.updatedAtMs).coerceAtLeast(0L)
    return (state.anchorTimeMs + elapsedMs).coerceAtLeast(0L)
  }

  fun shouldCorrectDrift(
    localPosMs: Long,
    expectedPosMs: Long,
    thresholdMs: Long = DRIFT_THRESHOLD_MS,
  ): Boolean = kotlin.math.abs(localPosMs - expectedPosMs) > thresholdMs
}

/**
 * Anti-echo loop guard (`isApplyingRemoteSync`) with 400ms debounce so peers never
 * trigger infinite Play/Pause/Seek ping-pong loops.
 */
class RemoteSyncLock(private val debounceMs: Long = 400L) {
  @Volatile private var lockUntilMs: Long = 0L

  fun engage(nowMs: Long) {
    lockUntilMs = nowMs + debounceMs
  }

  fun isLocked(nowMs: Long): Boolean = nowMs < lockUntilMs

  fun release() {
    lockUntilMs = 0L
  }
}

/**
 * Guest auto-retry controller for REQUEST_ROOM_STATE (every 2s, up to 5 times)
 * so "Connected (2/2) — Loading host video..." never gets stuck.
 */
class RoomStateRetryController(
  val intervalMs: Long = 2_000L,
  val maxRetries: Int = 5,
) {
  private var attempts: Int = 0

  fun shouldRetry(hasVideoPayload: Boolean): Boolean {
    if (hasVideoPayload || attempts >= maxRetries) return false
    attempts++
    return true
  }

  fun reset() {
    attempts = 0
  }

  fun attemptCount(): Int = attempts
}

/**
 * Smart two-tier drift correction (zero buffering stutter):
 * - Drift < 350ms -> NONE (silky smooth)
 * - Drift 350ms..1500ms -> SOFT_RATE(1.06f if behind, 0.94f if ahead), restores 1.0f when < 150ms
 * - Drift > 1500ms -> HARD_SEEK(expectedPosMs)
 */
sealed class DriftAction {
  data object None : DriftAction()
  data class SoftRate(val rate: Float) : DriftAction()
  data class HardSeek(val targetPosMs: Long) : DriftAction()
}

object TwoTierDriftSync {
  const val SOFT_SYNC_MIN_MS = 350L
  const val SOFT_SYNC_MAX_MS = 1_500L
  const val SOFT_RESTORE_MS = 150L
  const val CATCH_UP_RATE = 1.06f
  const val SLOW_DOWN_RATE = 0.94f

  fun evaluate(
    localPosMs: Long,
    expectedPosMs: Long,
    currentlySoftSyncing: Boolean = false,
  ): DriftAction {
    val diff = expectedPosMs - localPosMs // positive = local is behind
    val absDiff = kotlin.math.abs(diff)
    return when {
      absDiff > SOFT_SYNC_MAX_MS -> DriftAction.HardSeek(expectedPosMs.coerceAtLeast(0L))
      absDiff in SOFT_SYNC_MIN_MS..SOFT_SYNC_MAX_MS -> {
        DriftAction.SoftRate(if (diff > 0L) CATCH_UP_RATE else SLOW_DOWN_RATE)
      }
      currentlySoftSyncing && absDiff < SOFT_RESTORE_MS -> DriftAction.SoftRate(1.0f)
      else -> DriftAction.None
    }
  }
}

/**
 * Coalesces rapid -10s / +10s taps into a single synced seek event after a 250ms debounce.
 */
class RapidSeekCoalescer(val debounceMs: Long = 250L) {
  private var accumulatedDeltaMs: Long = 0L
  private var syncVersion: Long = 0L
  private var basePosMs: Long = 0L

  fun registerTap(currentPosMs: Long, deltaMs: Long): Long {
    if (accumulatedDeltaMs == 0L) {
      basePosMs = currentPosMs.coerceAtLeast(0L)
    }
    accumulatedDeltaMs += deltaMs
    return (basePosMs + accumulatedDeltaMs).coerceAtLeast(0L)
  }

  fun pendingDeltaMs(): Long = accumulatedDeltaMs

  fun flush(): Pair<Long, Long>? {
    if (accumulatedDeltaMs == 0L) return null
    val target = (basePosMs + accumulatedDeltaMs).coerceAtLeast(0L)
    accumulatedDeltaMs = 0L
    syncVersion++
    return target to syncVersion
  }
}

/**
 * Detects clickable timestamps in chat messages (e.g. "12:45" or "1:05:20").
 */
object ChatTimestampParser {
  private val TIMESTAMP_REGEX = Regex("""\b(?:(\d{1,2}):)?(\d{1,2}):(\d{2})\b""")

  data class Match(val label: String, val positionMs: Long, val range: IntRange)

  fun findAll(text: String): List<Match> {
    if (text.isBlank()) return emptyList()
    return TIMESTAMP_REGEX.findAll(text).mapNotNull { m ->
      val h = m.groupValues[1].toLongOrNull() ?: 0L
      val min = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
      val sec = m.groupValues[3].toLongOrNull() ?: return@mapNotNull null
      if (min >= 60L || sec >= 60L) return@mapNotNull null
      val ms = (h * 3_600L + min * 60L + sec) * 1_000L
      Match(label = m.value, positionMs = ms, range = m.range)
    }.toList()
  }
}

/**
 * Detects messages containing strictly 1..3 emojis so chat can render them jumbo (38sp-44sp).
 */
object JumboEmojiDetector {
  fun isJumboEmojiOnly(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    var emojiCount = 0
    var i = 0
    while (i < trimmed.length) {
      val cp = trimmed.codePointAt(i)
      val charCount = Character.charCount(cp)
      when {
        cp == 0x200D || cp == 0xFE0F || Character.isWhitespace(cp) -> Unit
        cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x1F1E6..0x1F1FF -> emojiCount++
        else -> return false
      }
      i += charCount
    }
    return emojiCount in 1..3
  }
}

object FloatingReactionCap {
  const val MAX_PARTICLES = 12

  fun <T> addCapped(current: List<T>, item: T): List<T> {
    val next = current + item
    return if (next.size > MAX_PARTICLES) next.takeLast(MAX_PARTICLES) else next
  }
}

enum class MovieMood(val label: String, val emoji: String) {
  SNACKING("Snacking", "🍿"),
  SCARED("Scared", "😱"),
  EMOTIONAL("Emotional", "😭"),
  LAUGHING("Laughing", "🤣"),
  LOVING_IT("Loving it", "❤️"),
  SLEEPY("Sleepy", "😴"),
}

object SoundboardPopupCap {
  const val MAX_POPUPS = 4
  const val AUTO_DISMISS_MS = 1_500L

  fun <T> addCapped(current: List<T>, item: T): List<T> {
    val next = current + item
    return if (next.size > MAX_POPUPS) next.takeLast(MAX_POPUPS) else next
  }
}

/**
 * Tracks the 5-second synchronized "Sync Pulse" heartbeat window.
 * Triggers a synced haptic pulse + ripple when both partners tap within 5s.
 */
class SyncPulseWindow(private val windowMs: Long = 5_000L) {
  private var initiatorTapMs: Long? = null

  fun onInitiate(nowMs: Long) {
    initiatorTapMs = nowMs
  }

  fun onPartnerTap(nowMs: Long): Boolean {
    val start = initiatorTapMs ?: return false
    val matched = (nowMs - start) in 0L..windowMs
    if (matched) initiatorTapMs = null
    return matched
  }

  fun reset() {
    initiatorTapMs = null
  }
}
