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
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .writeTimeout(8, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  private val relatedCache = ConcurrentHashMap<String, List<YouTubeVideoItem>>()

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
        val url = "https://www.youtube.com/results?search_query=$encoded&sp=EgIQAQ%253D%253D"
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
          "https://www.youtube.com/results?search_query=$encoded&sp=EgIQAQ%253D%253D",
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
