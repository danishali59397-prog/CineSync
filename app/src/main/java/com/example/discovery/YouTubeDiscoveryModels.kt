package com.example.discovery

import androidx.compose.runtime.Immutable
import com.example.player.YouTubeUrlParser
import com.example.sync.SyncJson

@Immutable
data class YouTubeVideoItem(
  val videoId: String,
  val title: String,
  val channel: String = "",
  val duration: String = "",
  val thumbnailUrl: String = thumbnailFor(videoId),
  val sourceUrl: String = "https://www.youtube.com/watch?v=$videoId",
  val isDirectUrl: Boolean = false,
) {
  companion object {
    fun thumbnailFor(videoId: String): String =
      if (videoId.isNotBlank()) "https://i.ytimg.com/vi/$videoId/mqdefault.jpg" else ""
  }
}

@Immutable
data class SharedQueueItem(
  val id: String,
  val videoId: String,
  val title: String,
  val channel: String = "",
  val duration: String = "",
  val sourceUrl: String = "",
  val addedBy: String = "",
  val isDirectUrl: Boolean = false,
) {
  val thumbnailUrl: String
    get() = if (isDirectUrl || videoId.isBlank()) "" else YouTubeVideoItem.thumbnailFor(videoId)

  val resolvedSourceUrl: String
    get() = sourceUrl.ifBlank {
      if (videoId.isNotBlank()) "https://www.youtube.com/watch?v=$videoId" else ""
    }
}

sealed class DetectedSmartLink {
  data class YouTubeLink(val videoId: String, val url: String) : DetectedSmartLink()
  data class DirectMediaLink(val url: String, val label: String) : DetectedSmartLink()
}

object DiscoverySmartLink {
  fun detect(rawInput: String): DetectedSmartLink? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return null
    val ytId = YouTubeUrlParser.extractVideoId(trimmed)
    if (ytId != null && (trimmed.contains("youtu", ignoreCase = true) || trimmed.length == 11)) {
      return DetectedSmartLink.YouTubeLink(
        videoId = ytId,
        url = "https://www.youtube.com/watch?v=$ytId",
      )
    }
    val lower = trimmed.lowercase()
    val looksDirect = (lower.startsWith("https://") || lower.startsWith("http://")) &&
      (lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains(".webm") || lower.contains(".mkv"))
    if (looksDirect && YouTubeUrlParser.isSafeDirectUrl(trimmed)) {
      val tail = trimmed.substringBefore('?').substringAfterLast('/').ifBlank { "Direct Stream" }
      return DetectedSmartLink.DirectMediaLink(url = trimmed, label = tail.take(48))
    }
    return null
  }
}

/**
 * Pure-JVM deduplication guard for CHANGE_VIDEO events so MQTT reconnects never
 * re-switch or restart a video.
 */
class ChangeVideoDedupGuard(private val maxTracked: Int = 64) {
  private val processedIds = LinkedHashSet<String>()

  @Synchronized
  fun shouldProcess(eventId: String): Boolean {
    val clean = eventId.trim()
    if (clean.isEmpty()) return true
    if (processedIds.contains(clean)) return false
    processedIds.add(clean)
    while (processedIds.size > maxTracked) {
      val it = processedIds.iterator()
      if (it.hasNext()) {
        it.next()
        it.remove()
      }
    }
    return true
  }

  @Synchronized
  fun markProcessed(eventId: String) {
    val clean = eventId.trim()
    if (clean.isEmpty()) return
    processedIds.add(clean)
    while (processedIds.size > maxTracked) {
      val it = processedIds.iterator()
      if (it.hasNext()) {
        it.next()
        it.remove()
      }
    }
  }

  @Synchronized
  fun clear() {
    processedIds.clear()
  }
}

/**
 * Pure-JVM shared room "Up Next" queue reducer and compact wire codec for QUEUE_SYNC.
 * Caps queue at [MAX_QUEUE_ITEMS] (20) items.
 */
object SharedQueueReducer {
  const val MAX_QUEUE_ITEMS = 20

  fun addItem(
    queue: List<SharedQueueItem>,
    item: SharedQueueItem,
  ): List<SharedQueueItem> {
    if (queue.size >= MAX_QUEUE_ITEMS) return queue
    val key = item.videoId.ifBlank { item.resolvedSourceUrl }
    if (key.isBlank()) return queue
    if (queue.any { it.videoId.ifBlank { it.resolvedSourceUrl } == key }) return queue
    return queue + item
  }

  fun removeItem(queue: List<SharedQueueItem>, id: String): List<SharedQueueItem> {
    if (id.isBlank()) return queue
    return queue.filterNot { it.id == id }
  }

  /** Pops the head item for auto-advance; returns (nextItem, remainingQueue). */
  fun advance(queue: List<SharedQueueItem>): Pair<SharedQueueItem?, List<SharedQueueItem>> {
    if (queue.isEmpty()) return null to emptyList()
    return queue.first() to queue.drop(1)
  }

  fun encodeQueue(queue: List<SharedQueueItem>): String = buildString(256) {
    append('[')
    queue.take(MAX_QUEUE_ITEMS).forEachIndexed { idx, item ->
      if (idx > 0) append(',')
      append('{')
      append("\"id\":\"").append(SyncJson.escapeJson(item.id)).append("\",")
      append("\"v\":\"").append(SyncJson.escapeJson(item.videoId)).append("\",")
      append("\"t\":\"").append(SyncJson.escapeJson(item.title.take(80))).append("\",")
      append("\"c\":\"").append(SyncJson.escapeJson(item.channel.take(40))).append("\",")
      append("\"d\":\"").append(SyncJson.escapeJson(item.duration.take(12))).append("\",")
      append("\"u\":\"").append(SyncJson.escapeJson(item.sourceUrl.take(240))).append("\",")
      append("\"a\":\"").append(SyncJson.escapeJson(item.addedBy.take(24))).append("\",")
      append("\"dir\":").append(item.isDirectUrl)
      append('}')
    }
    append(']')
  }

  fun decodeQueue(raw: String): List<SharedQueueItem> {
    val s = raw.trim()
    if (s.length < 2 || s.first() != '[' || s.last() != ']') return emptyList()
    val objects = splitTopLevelObjects(s)
    val result = ArrayList<SharedQueueItem>(objects.size)
    for (objStr in objects) {
      val map = SyncJson.parseFlatObject(objStr) ?: continue
      val id = (map["id"] as? String).orEmpty()
      val v = (map["v"] as? String).orEmpty()
      val u = (map["u"] as? String).orEmpty()
      if (v.isBlank() && u.isBlank()) continue
      val item = SharedQueueItem(
        id = id.ifBlank { "${v.ifBlank { "dir" }}_${result.size}" },
        videoId = v,
        title = (map["t"] as? String).orEmpty().ifBlank { v.ifBlank { "Shared Video" } },
        channel = (map["c"] as? String).orEmpty(),
        duration = (map["d"] as? String).orEmpty(),
        sourceUrl = u,
        addedBy = (map["a"] as? String).orEmpty(),
        isDirectUrl = (map["dir"] as? Boolean) ?: false,
      )
      result.add(item)
      if (result.size >= MAX_QUEUE_ITEMS) break
    }
    return result
  }

  private fun splitTopLevelObjects(arrayJson: String): List<String> {
    val out = ArrayList<String>()
    var depth = 0
    var inString = false
    var escaped = false
    var start = -1
    for (i in arrayJson.indices) {
      val ch = arrayJson[i]
      if (inString) {
        if (escaped) {
          escaped = false
        } else if (ch == '\\') {
          escaped = true
        } else if (ch == '"') {
          inString = false
        }
        continue
      }
      when (ch) {
        '"' -> inString = true
        '{' -> {
          if (depth == 0) start = i
          depth++
        }
        '}' -> {
          depth--
          if (depth == 0 && start >= 0) {
            out.add(arrayJson.substring(start, i + 1))
            start = -1
          }
        }
      }
    }
    return out
  }
}

/**
 * Pure-JVM parsers for YouTube autocomplete JSON and `ytInitialData` HTML payloads.
 * Uses zero Android/org.json dependencies so all unit tests run directly on JVM.
 */
object YouTubeDiscoveryParser {
  private val VIDEO_RENDERER_REGEX = Regex(""""videoRenderer"\s*:\s*\{""")
  private val COMPACT_VIDEO_RENDERER_REGEX = Regex(""""compactVideoRenderer"\s*:\s*\{""")
  private val VIDEO_ID_REGEX = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
  private val TITLE_RUNS_REGEX = Regex(""""title"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val TITLE_SIMPLE_REGEX = Regex(""""title"\s*:\s*\{\s*"simpleText"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val CHANNEL_OWNER_REGEX = Regex(""""ownerText"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val CHANNEL_LONG_BYLINE_REGEX = Regex(""""longBylineText"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val CHANNEL_SHORT_BYLINE_REGEX = Regex(""""shortBylineText"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val LENGTH_SIMPLE_REGEX = Regex(""""lengthText"\s*:\s*\{[^{}]*?"simpleText"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val LENGTH_RUNS_REGEX = Regex(""""lengthText"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")

  /**
   * Parses Google/YouTube Firefox autocomplete response:
   * `["query", ["suggestion 1", "suggestion 2", ...], ...]`
   */
  fun parseAutocompleteJson(rawJson: String, maxItems: Int = 5): List<String> {
    val s = rawJson.trim()
    if (!s.startsWith("[")) return emptyList()
    // Find the second element which is the JSON string array of suggestions
    var depth = 0
    var inString = false
    var escaped = false
    var arrayStart = -1
    var arrayEnd = -1
    var seenTopComma = false
    for (i in s.indices) {
      val ch = s[i]
      if (inString) {
        if (escaped) {
          escaped = false
        } else if (ch == '\\') {
          escaped = true
        } else if (ch == '"') {
          inString = false
        }
        continue
      }
      when (ch) {
        '"' -> inString = true
        '[' -> {
          depth++
          if (depth == 2 && seenTopComma && arrayStart < 0) {
            arrayStart = i
          }
        }
        ']' -> {
          if (depth == 2 && arrayStart >= 0 && arrayEnd < 0) {
            arrayEnd = i
            break
          }
          depth--
        }
        ',' -> {
          if (depth == 1) seenTopComma = true
        }
      }
    }
    if (arrayStart < 0 || arrayEnd <= arrayStart) return emptyList()
    val inner = s.substring(arrayStart + 1, arrayEnd)
    val out = ArrayList<String>(maxItems)
    var i = 0
    while (i < inner.length && out.size < maxItems) {
      val qStart = inner.indexOf('"', i)
      if (qStart < 0) break
      val parsed = readJsonString(inner, qStart) ?: break
      val cleaned = parsed.first.trim()
      if (cleaned.isNotEmpty() && cleaned !in out) {
        out.add(cleaned)
      }
      i = parsed.second
    }
    return out
  }

  /** Extracts the raw JSON object assigned to `var ytInitialData = {...};` if present. */
  fun extractYtInitialDataJson(html: String): String? {
    val markers = listOf(
      "var ytInitialData = ",
      "window[\"ytInitialData\"] = ",
      "ytInitialData = ",
    )
    for (marker in markers) {
      val idx = html.indexOf(marker)
      if (idx < 0) continue
      val braceStart = html.indexOf('{', idx + marker.length)
      if (braceStart < 0) continue
      val json = extractBalancedObject(html, braceStart)
      if (json != null) return json
    }
    return null
  }

  fun parseSearchResultsHtml(html: String, maxItems: Int = 15): List<YouTubeVideoItem> {
    if (html.isBlank()) return emptyList()
    val payload = extractYtInitialDataJson(html) ?: html
    return parseRendererBlocks(payload, VIDEO_RENDERER_REGEX, excludeVideoId = null, maxItems = maxItems)
  }

  fun parseRelatedVideosHtml(
    html: String,
    excludeVideoId: String? = null,
    maxItems: Int = 15,
  ): List<YouTubeVideoItem> {
    if (html.isBlank()) return emptyList()
    val payload = extractYtInitialDataJson(html) ?: html
    val compact = parseRendererBlocks(payload, COMPACT_VIDEO_RENDERER_REGEX, excludeVideoId, maxItems)
    if (compact.isNotEmpty()) return compact
    return parseRendererBlocks(payload, VIDEO_RENDERER_REGEX, excludeVideoId, maxItems)
  }

  private fun parseRendererBlocks(
    payload: String,
    rendererRegex: Regex,
    excludeVideoId: String?,
    maxItems: Int,
  ): List<YouTubeVideoItem> {
    val results = ArrayList<YouTubeVideoItem>(maxItems)
    val seenIds = HashSet<String>()
    if (!excludeVideoId.isNullOrBlank()) seenIds.add(excludeVideoId)

    for (match in rendererRegex.findAll(payload)) {
      if (results.size >= maxItems) break
      val braceStart = match.range.last
      val block = extractBalancedObject(payload, braceStart, maxChars = 16_000) ?: continue
      val videoId = VIDEO_ID_REGEX.find(block)?.groupValues?.getOrNull(1) ?: continue
      if (!seenIds.add(videoId)) continue

      val rawTitle = TITLE_RUNS_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: TITLE_SIMPLE_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: continue
      val title = unescapeJsonString(rawTitle).trim()
      if (title.isEmpty()) continue

      val rawChannel = CHANNEL_OWNER_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: CHANNEL_LONG_BYLINE_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: CHANNEL_SHORT_BYLINE_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: ""
      val channel = unescapeJsonString(rawChannel).trim()

      val rawDuration = LENGTH_SIMPLE_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: LENGTH_RUNS_REGEX.find(block)?.groupValues?.getOrNull(1)
        ?: ""
      val duration = unescapeJsonString(rawDuration).trim()

      results.add(
        YouTubeVideoItem(
          videoId = videoId,
          title = title,
          channel = channel,
          duration = duration,
        ),
      )
    }
    return results
  }

  private fun extractBalancedObject(source: String, start: Int, maxChars: Int = 2_500_000): String? {
    if (start < 0 || start >= source.length || source[start] != '{') return null
    val limit = minOf(source.length, start + maxChars)
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until limit) {
      val ch = source[i]
      if (inString) {
        if (escaped) {
          escaped = false
        } else if (ch == '\\') {
          escaped = true
        } else if (ch == '"') {
          inString = false
        }
        continue
      }
      when (ch) {
        '"' -> inString = true
        '{' -> depth++
        '}' -> {
          depth--
          if (depth == 0) {
            return source.substring(start, i + 1)
          }
        }
      }
    }
    return null
  }

  private fun readJsonString(s: String, startQuote: Int): Pair<String, Int>? {
    if (startQuote < 0 || startQuote >= s.length || s[startQuote] != '"') return null
    val raw = StringBuilder()
    var i = startQuote + 1
    var escaped = false
    while (i < s.length) {
      val ch = s[i]
      if (escaped) {
        raw.append('\\').append(ch)
        escaped = false
      } else if (ch == '\\') {
        escaped = true
      } else if (ch == '"') {
        return unescapeJsonString(raw.toString()) to (i + 1)
      } else {
        raw.append(ch)
      }
      i++
    }
    return null
  }

  internal fun unescapeJsonString(input: String): String {
    if (!input.contains('\\')) return input
    val sb = StringBuilder(input.length)
    var i = 0
    while (i < input.length) {
      val ch = input[i]
      if (ch == '\\' && i + 1 < input.length) {
        when (val next = input[i + 1]) {
          '"' -> sb.append('"')
          '\\' -> sb.append('\\')
          '/' -> sb.append('/')
          'b' -> sb.append('\b')
          'f' -> sb.append('\u000C')
          'n' -> sb.append('\n')
          'r' -> sb.append('\r')
          't' -> sb.append('\t')
          'u' -> {
            if (i + 5 < input.length) {
              val hex = input.substring(i + 2, i + 6)
              val code = hex.toIntOrNull(16)
              if (code != null) {
                sb.append(code.toChar())
                i += 4
              } else {
                sb.append("\\u")
              }
            } else {
              sb.append("\\u")
            }
          }
          else -> sb.append(next)
        }
        i += 2
      } else {
        sb.append(ch)
        i++
      }
    }
    return sb.toString()
  }
}
