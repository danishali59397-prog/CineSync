package com.example.discovery

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

  private val BLOCKED_SCHEMES = listOf(
    "intent:",
    "market:",
    "tel:",
    "sms:",
    "mailto:",
    "file:",
    "content:",
    "javascript:",
    "vbscript:",
  )

  fun isBlockedNavigationScheme(url: String): Boolean {
    val clean = url.trim().lowercase(Locale.US)
    if (clean.isEmpty()) return true
    if (BLOCKED_SCHEMES.any { clean.startsWith(it) }) return true
    return !clean.startsWith("http://") && !clean.startsWith("https://")
  }

  /**
   * Returns true if top-level navigation should be blocked (non-http(s) redirects,
   * known popunder/ad-redirect hosts, or blocked ad paths). Safe media streams pass through.
   */
  fun shouldBlockNavigation(url: String): Boolean {
    val trimmed = url.trim()
    if (isBlockedNavigationScheme(trimmed)) return true
    return shouldBlockRequest(trimmed)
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
  private val httpClient: OkHttpClient = sharedHttpClient,
) {
  private val cacheLock get() = sharedCacheLock
  private val videoListCache get() = sharedVideoListCache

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

  fun getCachedCategory(category: String): List<YouTubeVideoItem>? =
    synchronized(sharedCacheLock) { sharedCategoryMap[category.trim()]?.takeIf { it.isNotEmpty() } }
      ?: getCached("cat:${category.lowercase(Locale.US)}:0")

  fun putCachedCategory(category: String, items: List<YouTubeVideoItem>) {
    if (items.isEmpty()) return
    synchronized(sharedCacheLock) {
      sharedCategoryMap[category.trim()] = items
    }
  }

  suspend fun fetchCategory(
    category: String,
    page: Int = 0,
    refreshSeed: Int = 0,
  ): Result<List<YouTubeVideoItem>> = coroutineScope {
    val day = DiscoveryMixBuilder.currentDayOfYear()
    val seed = DiscoveryMixBuilder.computeSeed(day, sessionOpenCount = 0, manualRefreshCount = refreshSeed) + page * 2
    val cacheKey = "cat:${category.lowercase(Locale.US)}:$page:$seed"
    getCached(cacheKey)?.let { return@coroutineScope Result.success(it) }
    val queries = DiscoveryMixBuilder.selectCategoryQueries(category, seed = seed, count = 2)
    val deferred = queries.mapIndexed { idx, q ->
      async(Dispatchers.IO) {
        fetchSearch(q, page = (page + idx) % 2).getOrDefault(emptyList())
      }
    }
    val rawBuckets = deferred.awaitAll()
    val mixed = DiscoveryMixBuilder.mixRoundRobin(
      buckets = rawBuckets,
      excludeVideoId = "",
      maxItems = PAGE_SIZE,
      maxConsecutiveSameChannel = 1,
      maxPerChannel = 2,
      rotateSeed = seed,
    )
    val prioritized = DiscoveryMixBuilder.prioritizeUnseenAndCapChannels(
      items = mixed,
      maxPerChannel = 2,
      maxItems = PAGE_SIZE,
    )
    if (prioritized.isNotEmpty()) {
      DiscoveryMixBuilder.markSessionSeen(prioritized.map { it.videoId })
      putCached(cacheKey, prioritized)
      if (page == 0) putCachedCategory(category, prioritized)
      Result.success(prioritized)
    } else {
      Result.failure(IllegalStateException("Empty category feed"))
    }
  }

  /**
   * Fetches a diverse mix across 2 rotating distinct queries in parallel using dynamic seed
   * (dayOfYear + sessionOpenCount + manualRefreshCount), interleaved round-robin with RAM-only
   * unseen prioritization and channel caps (max 2 per channel).
   */
  suspend fun fetchDiverseForYou(
    excludeVideoId: String,
    excludeTitle: String = "",
    page: Int = 0,
    maxItems: Int = PAGE_SIZE,
    sessionOpenCount: Int = 0,
    manualRefreshCount: Int = 0,
  ): Result<List<YouTubeVideoItem>> = coroutineScope {
    val day = DiscoveryMixBuilder.currentDayOfYear()
    val seed = DiscoveryMixBuilder.computeSeed(day, sessionOpenCount, manualRefreshCount) + page * 2
    val cacheKey = "mix:$excludeVideoId:${excludeTitle.trim().take(24)}:$page:$seed"
    getCached(cacheKey)?.let { return@coroutineScope Result.success(it) }

    val bucketQueries = DiscoveryMixBuilder.selectRotatingBuckets(
      pageIndex = page,
      bucketCount = 2,
      dayOfYear = day,
      sessionOpenCount = sessionOpenCount,
      manualRefreshCount = manualRefreshCount,
    )
    val deferredBuckets = bucketQueries.mapIndexed { idx, query ->
      async(Dispatchers.IO) {
        fetchSearch(query, page = (page + idx) % 2).getOrDefault(emptyList())
      }
    }
    val rawBuckets = deferredBuckets.awaitAll()
    val mixed = DiscoveryMixBuilder.mixRoundRobin(
      buckets = rawBuckets,
      excludeVideoId = excludeVideoId,
      excludeTitle = excludeTitle,
      maxItems = maxItems + 6,
      maxConsecutiveSameChannel = 1,
      maxPerChannel = 2,
      rotateSeed = seed,
    )
    val prioritized = DiscoveryMixBuilder.prioritizeUnseenAndCapChannels(
      items = mixed,
      excludeVideoId = excludeVideoId,
      maxPerChannel = 2,
      maxItems = maxItems,
    )
    if (prioritized.isNotEmpty()) {
      DiscoveryMixBuilder.markSessionSeen(prioritized.map { it.videoId })
      putCached(cacheKey, prioritized)
      if (page == 0) putCachedCategory("All", prioritized)
      Result.success(prioritized)
    } else {
      Result.failure(IllegalStateException("Empty diverse feed"))
    }
  }

  fun clearCategoryCache(category: String) {
    val clean = category.trim()
    val prefix = "cat:${clean.lowercase(Locale.US)}:"
    synchronized(sharedCacheLock) {
      sharedCategoryMap.remove(clean)
      val iter = sharedVideoListCache.keys.iterator()
      while (iter.hasNext()) {
        val k = iter.next()
        if (k.startsWith(prefix) || (clean == "All" && k.startsWith("mix:"))) {
          iter.remove()
        }
      }
    }
  }

  fun clearCache() {
    synchronized(cacheLock) {
      videoListCache.clear()
      sharedCategoryMap.clear()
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
    private const val MAX_CACHE_ENTRIES = 32
    private val sharedCacheLock = Any()
    private val sharedCategoryMap = LinkedHashMap<String, List<YouTubeVideoItem>>(10)
    private val sharedVideoListCache = object : LinkedHashMap<String, List<YouTubeVideoItem>>(MAX_CACHE_ENTRIES, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<YouTubeVideoItem>>?): Boolean {
        return size > MAX_CACHE_ENTRIES
      }
    }
    private val sharedHttpClient: OkHttpClient by lazy {
      OkHttpClient.Builder()
        .connectTimeout(4_500L, TimeUnit.MILLISECONDS)
        .readTimeout(5_500L, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()
    }
    private const val DESKTOP_UA =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val PAGE_SUFFIXES = listOf("", "popular", "latest", "best", "mix", "official", "full")
  }
}
