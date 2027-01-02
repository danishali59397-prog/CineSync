package com.example.discovery

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Lightweight, zero-API-key YouTube discovery client using OkHttp on [Dispatchers.IO].
 * Includes an in-memory per-videoId cache for related videos so reopening the panel is instant.
 */
object YouTubeDiscoveryService {
  private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(4_500L, TimeUnit.MILLISECONDS)
      .readTimeout(5_500L, TimeUnit.MILLISECONDS)
      .writeTimeout(5_500L, TimeUnit.MILLISECONDS)
      .followRedirects(true)
      .build()
  }

  private val relatedCache = ConcurrentHashMap<String, List<YouTubeVideoItem>>()
  private val categoryCache = ConcurrentHashMap<String, List<YouTubeVideoItem>>()

  fun getCachedCategory(category: String): List<YouTubeVideoItem>? =
    categoryCache[category.trim()]?.takeIf { it.isNotEmpty() }

  fun categoryQueryFor(category: String, seed: Int = DiscoveryMixBuilder.currentDayOfYear()): String =
    DiscoveryMixBuilder.selectCategoryQueries(category, seed = seed, count = 1).firstOrNull()
      ?: "latest trending videos"

  suspend fun fetchCategory(
    category: String,
    maxItems: Int = 18,
    refreshSeed: Int = 0,
  ): Result<List<YouTubeVideoItem>> = coroutineScope {
    val key = category.trim()
    if (refreshSeed == 0) {
      getCachedCategory(key)?.let { return@coroutineScope Result.success(it) }
    }
    val seed = DiscoveryMixBuilder.computeSeed(
      dayOfYear = DiscoveryMixBuilder.currentDayOfYear(),
      manualRefreshCount = refreshSeed,
    )
    val queries = DiscoveryMixBuilder.selectCategoryQueries(key, seed = seed, count = 2)
    val rawBuckets = queries.map { q ->
      async(Dispatchers.IO) {
        searchVideos(q, maxItems = 12).getOrDefault(emptyList())
      }
    }.awaitAll()
    val mixed = DiscoveryMixBuilder.mixRoundRobin(
      buckets = rawBuckets,
      excludeVideoId = "",
      maxItems = maxItems + 4,
      maxConsecutiveSameChannel = 1,
      maxPerChannel = 2,
      rotateSeed = seed,
    )
    val prioritized = DiscoveryMixBuilder.prioritizeUnseenAndCapChannels(
      items = mixed,
      maxPerChannel = 2,
      maxItems = maxItems,
    )
    if (prioritized.isNotEmpty()) {
      DiscoveryMixBuilder.markSessionSeen(prioritized.map { it.videoId })
      categoryCache[key] = prioritized
      Result.success(prioritized)
    } else {
      Result.failure(IllegalStateException("Empty category results"))
    }
  }

  suspend fun fetchAutocomplete(query: String, maxItems: Int = 5): List<String> =
    withContext(Dispatchers.IO) {
      val clean = query.trim()
      if (clean.length < 2) return@withContext emptyList()
      val encoded = URLEncoder.encode(clean, "UTF-8")
      val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=$encoded"
      val body = executeGet(url) ?: return@withContext emptyList()
      YouTubeDiscoveryParser.parseAutocompleteJson(body, maxItems = maxItems)
    }

  suspend fun searchVideos(query: String, maxItems: Int = 15): Result<List<YouTubeVideoItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val clean = query.trim()
        if (clean.isEmpty()) return@runCatching emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded&hl=en"
        val html = executeGetOrThrow(url)
        YouTubeDiscoveryParser.parseSearchResultsHtml(html, maxItems = maxItems)
      }
    }

  suspend fun fetchRelatedVideos(
    videoId: String,
    fallbackTitle: String = "",
    maxItems: Int = 15,
  ): Result<List<YouTubeVideoItem>> = withContext(Dispatchers.IO) {
    val cleanId = videoId.trim()
    if (cleanId.isNotEmpty()) {
      relatedCache[cleanId]?.let { cached ->
        if (cached.isNotEmpty()) return@withContext Result.success(cached)
      }
    }
    runCatching {
      val primary = if (cleanId.isNotEmpty()) {
        val html = executeGet("https://www.youtube.com/watch?v=$cleanId")
        if (!html.isNullOrBlank()) {
          YouTubeDiscoveryParser.parseRelatedVideosHtml(
            html = html,
            excludeVideoId = cleanId,
            maxItems = maxItems,
          )
        } else {
          emptyList()
        }
      } else {
        emptyList()
      }

      val resolved = if (primary.isNotEmpty()) {
        primary
      } else {
        val query = fallbackTitle
          .takeIf { it.isNotBlank() && !it.startsWith("YouTube (") }
          ?: "trending music movies"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = executeGetOrThrow(
          "https://www.youtube.com/results?search_query=$encoded&hl=en",
        )
        YouTubeDiscoveryParser.parseSearchResultsHtml(html, maxItems = maxItems)
          .filterNot { it.videoId == cleanId }
      }

      if (cleanId.isNotEmpty() && resolved.isNotEmpty()) {
        relatedCache[cleanId] = resolved
      }
      resolved
    }
  }

  /**
   * Builds a rotating list of varied "For You" discovery queries based on the current video title.
   */
  fun buildVariedForYouQueries(currentTitle: String): List<String> {
    val core = SongTitleDeduplicator.normalizeSongTitle(currentTitle)
      .takeIf { it.length >= 3 && !currentTitle.startsWith("YouTube (") }
    return buildList {
      if (core != null) {
        add("similar songs to $core")
        add("$core hit songs")
      }
      add("latest Punjabi Hindi romantic songs")
      add("trending full video songs")
      add("Bollywood superhit movie scenes")
      add("best acoustic nostalgic songs")
    }
  }

  /**
   * Fetches a diverse mix of candidate videos across 2 rotating distinct buckets in parallel
   * using dynamic seed (dayOfYear + sessionOpenCount + manualRefreshCount), interleaved
   * round-robin with RAM-only unseen deduplication and channel caps.
   */
  suspend fun fetchVariedForYouBatch(
    videoId: String,
    currentTitle: String,
    pageIndex: Int,
    maxItems: Int = 20,
    sessionOpenCount: Int = 0,
    manualRefreshCount: Int = 0,
  ): Result<List<YouTubeVideoItem>> = coroutineScope {
    val day = DiscoveryMixBuilder.currentDayOfYear()
    val buckets = DiscoveryMixBuilder.selectRotatingBuckets(
      pageIndex = pageIndex,
      bucketCount = 2,
      dayOfYear = day,
      sessionOpenCount = sessionOpenCount,
      manualRefreshCount = manualRefreshCount,
    )
    val deferred = buckets.map { query ->
      async(Dispatchers.IO) {
        searchVideos(query = query, maxItems = 12).getOrDefault(emptyList())
      }
    }
    val rawBuckets = deferred.awaitAll()
    val seed = DiscoveryMixBuilder.computeSeed(day, sessionOpenCount, manualRefreshCount) + pageIndex
    val mixed = DiscoveryMixBuilder.mixRoundRobin(
      buckets = rawBuckets,
      excludeVideoId = videoId.trim(),
      excludeTitle = currentTitle,
      maxItems = maxItems + 6,
      maxConsecutiveSameChannel = 1,
      maxPerChannel = 2,
      rotateSeed = seed,
    )
    val prioritized = DiscoveryMixBuilder.prioritizeUnseenAndCapChannels(
      items = mixed,
      excludeVideoId = videoId.trim(),
      maxPerChannel = 2,
      maxItems = maxItems,
    )
    if (prioritized.isNotEmpty()) {
      DiscoveryMixBuilder.markSessionSeen(prioritized.map { it.videoId })
      Result.success(prioritized)
    } else {
      val fallbackQuery = buildVariedForYouQueries(currentTitle).let { it[seed % it.size] }
      searchVideos(query = fallbackQuery, maxItems = maxItems)
        .map { list -> list.filterNot { it.videoId == videoId.trim() } }
    }
  }

  private fun executeGet(url: String): String? = runCatching { executeGetOrThrow(url) }.getOrNull()

  private fun executeGetOrThrow(url: String): String {
    val req = Request.Builder()
      .url(url)
      .header("User-Agent", USER_AGENT)
      .header("Accept-Language", "en-US,en;q=0.9")
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) error("HTTP ${resp.code}")
      return resp.body?.string().orEmpty()
    }
  }
}
