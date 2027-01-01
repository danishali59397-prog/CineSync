package com.example.discovery

import kotlinx.coroutines.Dispatchers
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
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(6, TimeUnit.SECONDS)
      .writeTimeout(6, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  private val relatedCache = ConcurrentHashMap<String, List<YouTubeVideoItem>>()
  private val categoryCache = ConcurrentHashMap<String, List<YouTubeVideoItem>>()

  fun getCachedCategory(category: String): List<YouTubeVideoItem>? =
    categoryCache[category.trim()]?.takeIf { it.isNotEmpty() }

  fun categoryQueryFor(category: String): String = when (category.trim()) {
    "Movies" -> "full movie hindi dubbed"
    "Songs" -> "latest hindi songs"
    "Cartoons" -> "doraemon hindi episode"
    "Comedy" -> "hindi comedy scene"
    "Lofi" -> "lofi chill beats hindi"
    "Trending" -> "trending songs videos"
    else -> "latest trending videos"
  }

  suspend fun fetchCategory(category: String, maxItems: Int = 18): Result<List<YouTubeVideoItem>> {
    val key = category.trim()
    getCachedCategory(key)?.let { return Result.success(it) }
    val query = categoryQueryFor(key)
    return searchVideos(query, maxItems = maxItems).onSuccess { list ->
      if (list.isNotEmpty()) categoryCache[key] = list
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
   * Fetches a fresh batch of candidate videos using rotating query index [pageIndex].
   * For page 0 with a valid [videoId], prefers YouTube related results first.
   */
  suspend fun fetchVariedForYouBatch(
    videoId: String,
    currentTitle: String,
    pageIndex: Int,
    maxItems: Int = 20,
  ): Result<List<YouTubeVideoItem>> {
    if (pageIndex == 0 && videoId.isNotBlank()) {
      return fetchRelatedVideos(videoId = videoId, fallbackTitle = currentTitle, maxItems = maxItems)
    }
    val queries = buildVariedForYouQueries(currentTitle)
    val query = queries[pageIndex % queries.size]
    return searchVideos(query = query, maxItems = maxItems)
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
