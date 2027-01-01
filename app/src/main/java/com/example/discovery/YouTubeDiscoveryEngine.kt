package com.example.discovery

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

val DISCOVERY_CATEGORIES: List<String> = listOf(
  "All",
  "Movies",
  "Songs",
  "Cartoons",
  "Comedy",
  "Lofi",
  "Trending",
)

@Immutable
data class YouTubeVideoItem(
  val videoId: String,
  val title: String,
  val channel: String,
  val durationText: String,
  val viewCountText: String = "",
  val publishedText: String = "",
  val thumbnailUrl: String = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg",
  val isLive: Boolean = false,
)

/**
 * Pure-Kotlin JSON parser so discovery parsing runs identically on Android
 * and inside pure-JVM JUnit tests without stubbed org.json classes.
 */
object SimpleJsonParser {
  fun parse(raw: String): Any? {
    val reader = Reader(raw)
    reader.skipWs()
    if (reader.isDone()) return null
    val result = reader.readValue(depth = 0)
    reader.skipWs()
    return result
  }

  private class Reader(private val src: String) {
    private var idx = 0
    private val len = src.length

    fun isDone(): Boolean = idx >= len

    fun skipWs() {
      while (idx < len) {
        when (src[idx]) {
          ' ', '\t', '\n', '\r' -> idx++
          else -> return
        }
      }
    }

    fun readValue(depth: Int): Any? {
      if (depth > 80) return null
      skipWs()
      if (idx >= len) return null
      return when (src[idx]) {
        '{' -> readObject(depth + 1)
        '[' -> readArray(depth + 1)
        '"' -> readString()
        't' -> readLiteral("true", true)
        'f' -> readLiteral("false", false)
        'n' -> readLiteral("null", null)
        else -> readNumber()
      }
    }

    private fun readObject(depth: Int): Map<String, Any?> {
      idx++ // consume '{'
      val map = LinkedHashMap<String, Any?>()
      skipWs()
      if (idx < len && src[idx] == '}') {
        idx++
        return map
      }
      while (idx < len) {
        skipWs()
        if (idx >= len || src[idx] != '"') break
        val key = readString()
        skipWs()
        if (idx < len && src[idx] == ':') idx++ else break
        val value = readValue(depth)
        map[key] = value
        skipWs()
        if (idx < len && src[idx] == ',') {
          idx++
          continue
        }
        if (idx < len && src[idx] == '}') {
          idx++
          break
        }
        break
      }
      return map
    }

    private fun readArray(depth: Int): List<Any?> {
      idx++ // consume '['
      val list = ArrayList<Any?>()
      skipWs()
      if (idx < len && src[idx] == ']') {
        idx++
        return list
      }
      while (idx < len) {
        list.add(readValue(depth))
        skipWs()
        if (idx < len && src[idx] == ',') {
          idx++
          continue
        }
        if (idx < len && src[idx] == ']') {
          idx++
          break
        }
        break
      }
      return list
    }

    private fun readString(): String {
      idx++ // consume opening '"'
      val sb = StringBuilder()
      while (idx < len) {
        val ch = src[idx++]
        if (ch == '"') return sb.toString()
        if (ch == '\\' && idx < len) {
          when (val esc = src[idx++]) {
            '"' -> sb.append('"')
            '\\' -> sb.append('\\')
            '/' -> sb.append('/')
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            'n' -> sb.append('\n')
            'r' -> sb.append('\r')
            't' -> sb.append('\t')
            'u' -> {
              if (idx + 4 <= len) {
                val hex = src.substring(idx, idx + 4)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                  sb.append(code.toChar())
                  idx += 4
                } else {
                  sb.append('u')
                }
              }
            }
            else -> sb.append(esc)
          }
        } else {
          sb.append(ch)
        }
      }
      return sb.toString()
    }

    private fun readLiteral(expected: String, value: Any?): Any? {
      if (src.startsWith(expected, idx)) {
        idx += expected.length
        return value
      }
      idx++
      return null
    }

    private fun readNumber(): Number? {
      val start = idx
      if (idx < len && src[idx] == '-') idx++
      while (idx < len && (src[idx].isDigit() || src[idx] == '.' || src[idx] == 'e' || src[idx] == 'E' || src[idx] == '+' || src[idx] == '-')) {
        if (idx > start && (src[idx] == '-' || src[idx] == '+') && src[idx - 1] != 'e' && src[idx - 1] != 'E') break
        idx++
      }
      if (idx == start) {
        idx++
        return null
      }
      val rawNum = src.substring(start, idx)
      return rawNum.toLongOrNull() ?: rawNum.toDoubleOrNull()
    }
  }
}

object YouTubeDiscoveryParser {

  private val REJECTED_DURATION_WORDS = listOf(
    "ago",
    "view",
    "streamed",
    "watching",
    "subscriber",
    "premier",
    "upcoming",
    "hour",
    "minute",
    "min ",
    "second",
    "sec ",
    "day",
    "week",
    "month",
    "year",
    "now",
    "new",
    "short",
  )

  fun isValidVideoId(id: String): Boolean {
    if (id.length != 11) return false
    return id.all { ch ->
      ch.isLetterOrDigit() || ch == '_' || ch == '-'
    }
  }

  /**
   * Parses strictly real video durations (MM:SS, H:MM:SS, LIVE, or ISO-8601 PT...).
   * Strictly rejects relative timestamps like "5h ago" or "3mo ago" or view strings.
   */
  fun parseRealDurationText(vararg candidates: String?): String {
    for (raw in candidates) {
      val trimmed = raw?.trim().orEmpty()
      if (trimmed.isEmpty()) continue
      val upper = trimmed.uppercase(Locale.US)
      if (upper == "LIVE" || upper == "LIVE NOW") return "LIVE"
      if (upper.startsWith("PT")) {
        parseIsoDuration(upper)?.let { return it }
        continue
      }
      val lower = trimmed.lowercase(Locale.US)
      if (REJECTED_DURATION_WORDS.any { lower.contains(it) }) continue
      val normalized = trimmed.replace('.', ':')
      if (isClockTimestamp(normalized)) return normalized
    }
    return ""
  }

  private fun isClockTimestamp(value: String): Boolean {
    val parts = value.split(':')
    if (parts.size !in 2..3) return false
    if (parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return false
    val first = parts.first()
    if (first.length !in 1..3) return false
    for (i in 1 until parts.size) {
      val part = parts[i]
      if (part.length != 2) return false
      val num = part.toIntOrNull() ?: return false
      if (num !in 0..59) return false
    }
    return true
  }

  private fun parseIsoDuration(iso: String): String? {
    if (!iso.startsWith("PT") || iso.length < 4) return null
    var hours = 0L
    var minutes = 0L
    var seconds = 0L
    var numBuf = StringBuilder()
    var hasAny = false
    for (i in 2 until iso.length) {
      val ch = iso[i]
      if (ch.isDigit()) {
        numBuf.append(ch)
      } else {
        val value = numBuf.toString().toLongOrNull() ?: return null
        numBuf = StringBuilder()
        when (ch) {
          'H' -> {
            hours = value
            hasAny = true
          }
          'M' -> {
            minutes = value
            hasAny = true
          }
          'S' -> {
            seconds = value
            hasAny = true
          }
          else -> return null
        }
      }
    }
    if (!hasAny || numBuf.isNotEmpty()) return null
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
  }

  /**
   * Parses YouTube autocomplete JSON (`["q", ["sug1", "sug2", ...]]`).
   */
  fun parseAutocompleteJson(raw: String, maxItems: Int = 5): List<String> {
    if (raw.isBlank()) return emptyList()
    val parsed = SimpleJsonParser.parse(raw) as? List<*> ?: return emptyList()
    val suggestions = parsed.getOrNull(1) as? List<*> ?: return emptyList()
    val seen = LinkedHashSet<String>()
    for (item in suggestions) {
      val text = (item as? String)?.trim().orEmpty()
      if (text.isNotEmpty()) {
        seen.add(text)
        if (seen.size >= maxItems) break
      }
    }
    return seen.toList()
  }

  /**
   * Brace-balanced extraction of `ytInitialData` JSON object without fragile Regex.
   */
  fun extractYtInitialDataJson(html: String): String? {
    if (html.isBlank()) return null
    val markers = listOf(
      "var ytInitialData =",
      "window[\"ytInitialData\"] =",
      "ytInitialData =",
    )
    var markerPos = -1
    for (marker in markers) {
      val idx = html.indexOf(marker)
      if (idx >= 0) {
        markerPos = idx + marker.length
        break
      }
    }
    if (markerPos < 0) return null
    val start = html.indexOf('{', markerPos)
    if (start < 0) return null

    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until html.length) {
      val ch = html[i]
      if (inString) {
        if (escaped) {
          escaped = false
        } else if (ch == '\\') {
          escaped = true
        } else if (ch == '"') {
          inString = false
        }
      } else {
        when (ch) {
          '"' -> inString = true
          '{' -> depth++
          '}' -> {
            depth--
            if (depth == 0) {
              return html.substring(start, i + 1)
            }
          }
        }
      }
    }
    return null
  }

  fun parseSearchResultsHtml(html: String, maxItems: Int = 15): List<YouTubeVideoItem> {
    val json = extractYtInitialDataJson(html) ?: return emptyList()
    return parseVideosFromInitialDataJson(json, excludeVideoId = "", maxItems = maxItems)
  }

  fun parseRelatedVideosHtml(
    html: String,
    excludeVideoId: String = "",
    maxItems: Int = 15,
  ): List<YouTubeVideoItem> {
    val json = extractYtInitialDataJson(html) ?: return emptyList()
    return parseVideosFromInitialDataJson(json, excludeVideoId = excludeVideoId, maxItems = maxItems)
  }

  fun parseVideosFromInitialDataJson(
    json: String,
    excludeVideoId: String = "",
    maxItems: Int = 15,
  ): List<YouTubeVideoItem> {
    val root = SimpleJsonParser.parse(json) ?: return emptyList()
    val results = ArrayList<YouTubeVideoItem>()
    val seenIds = LinkedHashSet<String>()
    if (excludeVideoId.isNotBlank()) seenIds.add(excludeVideoId)
    collectRenderers(root, seenIds, results, maxItems, depth = 0)
    return results
  }

  private fun collectRenderers(
    node: Any?,
    seenIds: LinkedHashSet<String>,
    out: MutableList<YouTubeVideoItem>,
    maxItems: Int,
    depth: Int,
  ) {
    if (out.size >= maxItems || depth > 40 || node == null) return
    when (node) {
      is Map<*, *> -> {
        val videoObj = (node["videoRenderer"] as? Map<*, *>)
          ?: (node["compactVideoRenderer"] as? Map<*, *>)
        if (videoObj != null) {
          extractVideoItem(videoObj)?.let { item ->
            if (seenIds.add(item.videoId)) {
              out.add(item)
              if (out.size >= maxItems) return
            }
          }
        }
        for (value in node.values) {
          collectRenderers(value, seenIds, out, maxItems, depth + 1)
          if (out.size >= maxItems) return
        }
      }
      is List<*> -> {
        for (entry in node) {
          collectRenderers(entry, seenIds, out, maxItems, depth + 1)
          if (out.size >= maxItems) return
        }
      }
    }
  }

  private fun extractVideoItem(map: Map<*, *>): YouTubeVideoItem? {
    val videoId = (map["videoId"] as? String)?.trim().orEmpty()
    if (!isValidVideoId(videoId)) return null

    val title = extractText(map["title"]).trim()
    if (title.isEmpty()) return null

    val channel = extractText(map["ownerText"])
      .ifBlank { extractText(map["longBylineText"]) }
      .ifBlank { extractText(map["shortBylineText"]) }
      .trim()
      .ifBlank { "YouTube" }

    val overlayCandidates = ArrayList<String?>()
    val overlays = map["thumbnailOverlays"] as? List<*>
    if (overlays != null) {
      for (entry in overlays) {
        val overlayMap = entry as? Map<*, *> ?: continue
        val timeStatus = overlayMap["thumbnailOverlayTimeStatusRenderer"] as? Map<*, *> ?: continue
        overlayCandidates.add(extractText(timeStatus["text"]))
        val style = (timeStatus["style"] as? String)?.uppercase(Locale.US).orEmpty()
        if (style == "LIVE") overlayCandidates.add("LIVE")
      }
    }

    val badges = map["badges"] as? List<*>
    var isLiveBadge = false
    if (badges != null) {
      for (badge in badges) {
        val badgeMap = badge as? Map<*, *> ?: continue
        val meta = badgeMap["metadataBadgeRenderer"] as? Map<*, *> ?: continue
        val label = extractText(meta["label"]).ifBlank { (meta["label"] as? String).orEmpty() }
        val style = (meta["style"] as? String).orEmpty()
        if (label.equals("LIVE", ignoreCase = true) || style.contains("LIVE", ignoreCase = true)) {
          isLiveBadge = true
        }
      }
    }

    val lengthText = extractText(map["lengthText"])
    val durationText = parseRealDurationText(
      lengthText,
      *overlayCandidates.toTypedArray(),
      if (isLiveBadge) "LIVE" else null,
    )

    val viewCountText = extractText(map["shortViewCountText"])
      .ifBlank { extractText(map["viewCountText"]) }
      .trim()
    val publishedText = extractText(map["publishedTimeText"]).trim()

    return YouTubeVideoItem(
      videoId = videoId,
      title = title,
      channel = channel,
      durationText = durationText,
      viewCountText = viewCountText,
      publishedText = publishedText,
      thumbnailUrl = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg",
      isLive = durationText == "LIVE",
    )
  }

  private fun extractText(node: Any?): String {
    if (node == null) return ""
    if (node is String) return node
    val map = node as? Map<*, *> ?: return ""
    (map["simpleText"] as? String)?.let { return it }
    val runs = map["runs"] as? List<*>
    if (runs != null) {
      val sb = StringBuilder()
      for (run in runs) {
        val runMap = run as? Map<*, *> ?: continue
        val text = runMap["text"] as? String ?: continue
        sb.append(text)
      }
      return sb.toString()
    }
    return ""
  }
}

/**
 * Pure-JVM ad/tracker blocker & direct stream detector for the Web Movie browser.
 * Strictly NEVER blocks video/subtitle streams (.m3u8, .mp4, .ts, .webm, .mkv, .vtt, .srt).
 */
object WebMovieAdBlocker {
  private val SAFE_MEDIA_EXTENSIONS = listOf(
    ".m3u8",
    ".mp4",
    ".ts",
    ".webm",
    ".mkv",
    ".vtt",
    ".srt",
    ".m4s",
    ".m4v",
  )

  private val DIRECT_STREAM_EXTENSIONS = listOf(
    ".m3u8",
    ".mp4",
    ".webm",
    ".mkv",
  )

  private val BLOCKED_HOSTS = setOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "google-analytics.com",
    "analytics.google.com",
    "popads.net",
    "popcash.net",
    "propellerads.com",
    "adsterra.com",
    "exoclick.com",
    "juicyads.com",
    "taboola.com",
    "outbrain.com",
    "mgid.com",
    "adnxs.com",
    "pubmatic.com",
    "rubiconproject.com",
    "smartadserver.com",
    "adsrvr.org",
    "onclickalgo.com",
    "monetag.com",
    "hilltopads.com",
    "clickadu.com",
    "admaven.com",
    "trafficjunky.net",
    "zedo.com",
    "advertising.com",
    "histats.com",
    "mc.yandex.ru",
    "scorecardresearch.com",
    "quantserve.com",
    "adroll.com",
    "criteo.com",
    "casalemedia.com",
    "openx.net",
    "media.net",
    "bidswitch.net",
    "adsymptotic.com",
    "moatads.com",
    "amazon-adsystem.com",
    "connect.facebook.net",
    "bet365.com",
    "1xbet.com",
    "highperformanceformat.com",
    "profitablegatecpm.com",
    "effectivegatecpm.com",
  )

  private val BLOCKED_PATH_HINTS = listOf(
    "/pagead/",
    "/popunder",
    "/ads.js",
    "/adserver",
    "/advert.",
    "/preroll",
  )

  private fun extractPathLower(url: String): String {
    val noFragment = url.substringBefore('#')
    val noQuery = noFragment.substringBefore('?')
    return noQuery.lowercase(Locale.US)
  }

  private fun extractHostLower(url: String): String {
    return try {
      URI(url.trim()).host?.lowercase(Locale.US).orEmpty()
    } catch (_: Throwable) {
      ""
    }
  }

  fun isDirectStreamUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true) &&
      !trimmed.startsWith("https://", ignoreCase = true)
    ) {
      return false
    }
    val path = extractPathLower(trimmed)
    return DIRECT_STREAM_EXTENSIONS.any { path.endsWith(it) }
  }

  fun shouldBlockRequest(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return false
    val path = extractPathLower(trimmed)
    // Hard safety rule: NEVER block actual video or subtitle segments/manifests.
    if (SAFE_MEDIA_EXTENSIONS.any { path.endsWith(it) }) return false

    val host = extractHostLower(trimmed)
    if (host.isNotEmpty()) {
      for (blocked in BLOCKED_HOSTS) {
        if (host == blocked || host.endsWith(".$blocked")) return true
      }
    }
    return BLOCKED_PATH_HINTS.any { path.contains(it) }
  }
}

class YouTubeDiscoveryClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(8, TimeUnit.SECONDS)
    .followRedirects(true)
    .build(),
) {
  private val cacheLock = Any()
  private val videoListCache = object : LinkedHashMap<String, List<YouTubeVideoItem>>(24, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<YouTubeVideoItem>>?): Boolean {
      return size > MAX_CACHE_ENTRIES
    }
  }

  suspend fun fetchAutocomplete(query: String): List<String> = withContext(Dispatchers.IO) {
    val trimmed = query.trim()
    if (trimmed.length < 2) return@withContext emptyList()
    try {
      val encoded = URLEncoder.encode(trimmed, "UTF-8")
      val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=$encoded"
      val request = Request.Builder()
        .url(url)
        .header("User-Agent", DESKTOP_UA)
        .build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@withContext emptyList()
        val body = response.body?.string().orEmpty()
        YouTubeDiscoveryParser.parseAutocompleteJson(body, maxItems = 5)
      }
    } catch (_: Throwable) {
      emptyList()
    }
  }

  suspend fun fetchSearch(query: String, page: Int = 0): Result<List<YouTubeVideoItem>> =
    withContext(Dispatchers.IO) {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
      val pageTerm = buildPagedQuery(trimmed, page)
      val cacheKey = "search:${pageTerm.lowercase(Locale.US)}"
      getCached(cacheKey)?.let { return@withContext Result.success(it) }

      try {
        val encoded = URLEncoder.encode(pageTerm, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded&hl=en"
        val html = fetchHtml(url)
        val items = YouTubeDiscoveryParser.parseSearchResultsHtml(html, maxItems = PAGE_SIZE)
        if (items.isNotEmpty()) putCached(cacheKey, items)
        Result.success(items)
      } catch (t: Throwable) {
        Result.failure(t)
      }
    }

  suspend fun fetchRelated(
    videoId: String,
    fallbackTitle: String = "",
    page: Int = 0,
  ): Result<List<YouTubeVideoItem>> = withContext(Dispatchers.IO) {
    if (!YouTubeDiscoveryParser.isValidVideoId(videoId)) {
      val q = fallbackTitle.ifBlank { "trending movies songs" }
      return@withContext fetchSearch(q, page)
    }
    val cacheKey = "rel:$videoId:$page"
    getCached(cacheKey)?.let { return@withContext Result.success(it) }

    if (page == 0) {
      try {
        val url = "https://www.youtube.com/watch?v=$videoId&hl=en"
        val html = fetchHtml(url)
        val related = YouTubeDiscoveryParser.parseRelatedVideosHtml(
          html = html,
          excludeVideoId = videoId,
          maxItems = PAGE_SIZE,
        )
        if (related.isNotEmpty()) {
          putCached(cacheKey, related)
          return@withContext Result.success(related)
        }
      } catch (_: Throwable) {
        // Fall through to title-based search below
      }
    }
    val query = fallbackTitle.trim().take(60).ifBlank { "popular music videos" }
    val searchRes = fetchSearch(query, page)
    searchRes.map { list -> list.filterNot { it.videoId == videoId } }
      .onSuccess { if (it.isNotEmpty()) putCached(cacheKey, it) }
  }

  suspend fun fetchCategory(category: String, page: Int = 0): Result<List<YouTubeVideoItem>> {
    val baseQuery = when (category) {
      "Movies" -> "full movies official hindi english"
      "Songs" -> "latest hit songs official music video"
      "Cartoons" -> "classic cartoons animated episodes"
      "Comedy" -> "best stand up comedy funny clips"
      "Lofi" -> "lofi hip hop chill beats mix"
      "Trending" -> "trending music movies videos today"
      else -> "trending songs movies entertainment"
    }
    return fetchSearch(baseQuery, page)
  }

  fun clearCache() {
    synchronized(cacheLock) {
      videoListCache.clear()
    }
  }

  private fun fetchHtml(url: String): String {
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", DESKTOP_UA)
      .header("Accept-Language", "en-US,en;q=0.9")
      .build()
    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw IllegalStateException("HTTP ${response.code}")
      }
      return response.body?.string().orEmpty()
    }
  }

  private fun buildPagedQuery(base: String, page: Int): String {
    val suffix = when (page % PAGE_SUFFIXES.size) {
      0 -> ""
      else -> " ${PAGE_SUFFIXES[page % PAGE_SUFFIXES.size]}"
    }
    return (base + suffix).trim()
  }

  private fun getCached(key: String): List<YouTubeVideoItem>? = synchronized(cacheLock) {
    videoListCache[key]
  }

  private fun putCached(key: String, items: List<YouTubeVideoItem>) {
    synchronized(cacheLock) {
      videoListCache[key] = items
    }
  }

  companion object {
    const val PAGE_SIZE = 15
    private const val MAX_CACHE_ENTRIES = 24
    private const val DESKTOP_UA =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val PAGE_SUFFIXES = listOf("", "popular", "latest", "best", "mix", "official", "full")
  }
}
