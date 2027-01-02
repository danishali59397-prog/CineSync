package com.example.discovery

import androidx.compose.runtime.Immutable
import com.example.player.YouTubeUrlParser
import com.example.sync.SyncJson
import java.util.Locale

@Immutable
data class YouTubeVideoItem(
  val videoId: String,
  val title: String,
  val channel: String = "",
  val durationText: String = "",
  val viewCountText: String = "",
  val publishedText: String = "",
  val viewsAndAge: String = listOf(viewCountText, publishedText)
    .filter { it.isNotBlank() }
    .joinToString(" • "),
  val thumbnailUrl: String = thumbnailFor(videoId),
  val sourceUrl: String = if (videoId.isNotBlank()) "https://www.youtube.com/watch?v=$videoId" else "",
  val isDirectUrl: Boolean = false,
  val isLive: Boolean = durationText.equals("LIVE", ignoreCase = true),
) {
  val duration: String
    get() = durationText

  companion object {
    fun thumbnailFor(videoId: String): String =
      if (videoId.isNotBlank()) "https://i.ytimg.com/vi/$videoId/mqdefault.jpg" else ""
  }
}

/**
 * Pure-JVM diverse "For You" mix builder.
 * Interleaves distinct entertainment/music/movie/comedy/cartoon buckets in round-robin order,
 * excludes the currently playing videoId, deduplicates videoIds, and caps consecutive/total
 * items per channel so suggestions never collapse into one repetitive genre or artist.
 */
object DiscoveryMixBuilder {
  private val seenLock = Any()
  private val sessionSeenVideoIds = LinkedHashSet<String>()
  private const val MAX_SESSION_SEEN = 300

  val CATEGORY_QUERY_POOLS: Map<String, List<String>> = mapOf(
    "All" to listOf(
      "trending music pakistan india 2026 2027",
      "latest bollywood punjabi hit songs",
      "new south indian hindi dubbed full movie",
      "viral comedy clips hindi urdu",
      "nostalgic evergreen hindi songs hits",
      "latest movie trailer hindi 2026 2027",
      "trending pakistani drama ost scenes",
      "best standup comedy hindi urdu",
      "popular travel food vlogs pakistan india",
      "coke studio pakistan live acoustic hits",
    ),
    "Songs" to listOf(
      "latest bollywood romantic songs 2026 2027",
      "new punjabi songs official video",
      "coke studio pakistan best acoustic songs",
      "arijit singh atif aslam love songs",
      "ap dhillon talha anjum hit tracks",
      "hindi party dance songs mix",
      "late night lofi hindi songs slow reverb",
      "evergreen 2000s bollywood hits",
      "trending indie urdu hindi songs",
    ),
    "Movies" to listOf(
      "south indian hindi dubbed full movie",
      "new bollywood full movie hd",
      "punjabi comedy full movie",
      "action thriller hindi dubbed full movie",
      "bollywood comedy full movie",
      "horror hindi dubbed full movie",
      "mystery suspense thriller hindi full movie",
      "superhit romantic hindi full movie",
      "classic family drama full movie hindi",
    ),
    "Cartoons" to listOf(
      "doraemon new episode in hindi",
      "shinchan funny episode hindi",
      "oggy and the cockroaches hindi episode",
      "tom and jerry classic episodes",
      "motu patlu latest episode hindi",
      "ben 10 classic hindi episode",
      "chhota bheem hindi full episode",
      "mr bean cartoon funny episode",
    ),
    "Comedy" to listOf(
      "kapil sharma show best comedy clips",
      "bollywood iconic comedy movie scenes",
      "pakistani stage comedy funny clips",
      "hindi standup comedy viral set",
      "hera pheri welcome comedy scenes",
      "viral funny skits urdu hindi",
      "best prank comedy videos pakistan india",
      "punjabi comedy movie funny scenes",
    ),
    "Lofi" to listOf(
      "hindi lofi chill beats study night",
      "punjabi lofi sad vibes mix",
      "arijit singh lofi slow reverb",
      "atif aslam acoustic lofi mix",
      "rainy night bollywood lofi playlist",
      "urdu indie chill lofi songs",
      "90s bollywood lofi mashup",
      "peaceful instrumental flute lofi",
    ),
    "Trending" to listOf(
      "trending now pakistan youtube",
      "trending videos india today",
      "viral entertainment clips today",
      "new official music videos trending",
      "top movie trailers trending hindi",
      "trending comedy clips this week",
      "viral cricket highlights moments",
      "popular podcast clips hindi urdu",
    ),
  )

  val DIVERSE_FOR_YOU_BUCKETS: List<String> = CATEGORY_QUERY_POOLS["All"].orEmpty()

  fun currentDayOfYear(): Int =
    runCatching { java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR) }.getOrDefault(1)

  /** Dynamic seed combining calendar day, session open count, and manual refresh count. */
  fun computeSeed(
    dayOfYear: Int,
    sessionOpenCount: Int = 0,
    manualRefreshCount: Int = 0,
  ): Int = kotlin.math.abs(dayOfYear * 31 + sessionOpenCount * 7 + manualRefreshCount * 3)

  /** Selects [count] distinct rotating queries from the specified category pool. */
  fun selectCategoryQueries(
    category: String,
    seed: Int,
    count: Int = 2,
  ): List<String> {
    val pool = CATEGORY_QUERY_POOLS[category.trim()] ?: DIVERSE_FOR_YOU_BUCKETS
    val total = pool.size
    if (total == 0) return emptyList()
    val safeCount = count.coerceIn(1, total)
    val start = ((seed % total) + total) % total
    // Use coprime stride (1 or 3 depending on pool size) so consecutive picks come from varied topics
    val stride = if (total > 4 && total % 3 != 0) 3 else 1
    val picked = LinkedHashSet<String>(safeCount)
    var idx = start
    while (picked.size < safeCount) {
      picked.add(pool[idx % total])
      idx += stride
    }
    return picked.toList()
  }

  fun selectRotatingBuckets(
    pageIndex: Int,
    bucketCount: Int = 2,
    dayOfYear: Int = currentDayOfYear(),
    sessionOpenCount: Int = 0,
    manualRefreshCount: Int = 0,
  ): List<String> {
    val seed = computeSeed(dayOfYear, sessionOpenCount, manualRefreshCount) + pageIndex * 2
    return selectCategoryQueries("All", seed = seed, count = bucketCount)
  }

  /** RAM-only seen ID tracking — never written to disk; cleared on room exit. */
  fun markSessionSeen(ids: Collection<String>) {
    if (ids.isEmpty()) return
    synchronized(seenLock) {
      for (raw in ids) {
        val id = raw.trim()
        if (id.isNotEmpty()) {
          sessionSeenVideoIds.add(id)
        }
      }
      while (sessionSeenVideoIds.size > MAX_SESSION_SEEN) {
        val it = sessionSeenVideoIds.iterator()
        if (it.hasNext()) {
          it.next()
          it.remove()
        }
      }
    }
  }

  fun snapshotSessionSeen(): Set<String> = synchronized(seenLock) {
    LinkedHashSet(sessionSeenVideoIds)
  }

  fun clearSessionSeen() {
    synchronized(seenLock) {
      sessionSeenVideoIds.clear()
    }
  }

  /**
   * Prioritizes unseen video IDs (RAM-only) while deduplicating videoIds and capping
   * repeats per channel to [maxPerChannel]. Falls back to seen IDs only if unseen pool is small.
   */
  fun prioritizeUnseenAndCapChannels(
    items: List<YouTubeVideoItem>,
    seenIds: Set<String> = snapshotSessionSeen(),
    excludeVideoId: String = "",
    maxPerChannel: Int = 2,
    maxItems: Int = 20,
  ): List<YouTubeVideoItem> {
    if (items.isEmpty() || maxItems <= 0) return emptyList()
    val deduped = HashSet<String>()
    if (excludeVideoId.isNotBlank()) deduped.add(excludeVideoId)
    val unseen = ArrayList<YouTubeVideoItem>()
    val alreadySeen = ArrayList<YouTubeVideoItem>()
    for (item in items) {
      val id = item.videoId.trim()
      if (id.isEmpty() || !deduped.add(id)) continue
      if (id in seenIds) alreadySeen.add(item) else unseen.add(item)
    }
    val ordered = unseen + alreadySeen
    val channelCounts = HashMap<String, Int>()
    val out = ArrayList<YouTubeVideoItem>(maxItems)
    for (item in ordered) {
      if (out.size >= maxItems) break
      val chKey = item.channel.trim().lowercase(Locale.US)
      val count = if (chKey.isNotEmpty()) channelCounts[chKey] ?: 0 else 0
      if (chKey.isNotEmpty() && count >= maxPerChannel) continue
      out.add(item)
      if (chKey.isNotEmpty()) channelCounts[chKey] = count + 1
    }
    return out
  }

  fun mixRoundRobin(
    buckets: List<List<YouTubeVideoItem>>,
    excludeVideoId: String,
    excludeTitle: String = "",
    maxItems: Int = 18,
    maxConsecutiveSameChannel: Int = 1,
    maxPerChannel: Int = 2,
    rotateSeed: Int = 0,
  ): List<YouTubeVideoItem> {
    if (buckets.isEmpty() || maxItems <= 0) return emptyList()
    val cleanExcludeTitle = excludeTitle.trim().takeUnless { it.startsWith("YouTube (") }.orEmpty()
    val normalizedExclude = if (cleanExcludeTitle.isNotEmpty()) {
      SongTitleDeduplicator.normalizeSongTitle(cleanExcludeTitle)
    } else {
      ""
    }
    val rotatedBuckets = buckets.mapIndexed { idx, list ->
      val valid = list.filter { item ->
        if (item.videoId.isBlank() || item.videoId == excludeVideoId) return@filter false
        if (normalizedExclude.isNotEmpty() && SongTitleDeduplicator.isSameSong(item.title, cleanExcludeTitle)) {
          return@filter false
        }
        true
      }
      if (valid.size <= 1 || rotateSeed == 0) {
        valid
      } else {
        val shift = ((rotateSeed + idx) % valid.size + valid.size) % valid.size
        valid.drop(shift) + valid.take(shift)
      }
    }

    val seenIds = HashSet<String>()
    if (excludeVideoId.isNotBlank()) seenIds.add(excludeVideoId)
    val channelCounts = HashMap<String, Int>()
    val result = ArrayList<YouTubeVideoItem>(maxItems)
    val deferred = ArrayList<YouTubeVideoItem>()
    val cursors = IntArray(rotatedBuckets.size)

    var lastChannel = ""
    var consecutiveCount = 0

    // Pass 1: Strict round-robin with channel diversity & consecutive cap
    var progress = true
    while (result.size < maxItems && progress) {
      progress = false
      for (b in rotatedBuckets.indices) {
        if (result.size >= maxItems) break
        val bucket = rotatedBuckets[b]
        while (cursors[b] < bucket.size) {
          val candidate = bucket[cursors[b]++]
          if (!seenIds.add(candidate.videoId)) continue
          progress = true
          val chKey = candidate.channel.trim().lowercase(Locale.US)
          val countForChannel = if (chKey.isNotEmpty()) channelCounts[chKey] ?: 0 else 0
          val hitsConsecutiveCap = chKey.isNotEmpty() && chKey == lastChannel && consecutiveCount >= maxConsecutiveSameChannel
          val hitsTotalCap = chKey.isNotEmpty() && countForChannel >= maxPerChannel
          if (hitsConsecutiveCap || hitsTotalCap) {
            deferred.add(candidate)
            continue
          }
          result.add(candidate)
          if (chKey.isNotEmpty()) {
            channelCounts[chKey] = countForChannel + 1
            if (chKey == lastChannel) {
              consecutiveCount++
            } else {
              lastChannel = chKey
              consecutiveCount = 1
            }
          } else {
            lastChannel = ""
            consecutiveCount = 0
          }
          break
        }
      }
    }

    // Pass 2: If pool was small, top up remaining slots from deferred (still respecting dedup)
    if (result.size < maxItems && deferred.isNotEmpty()) {
      for (item in deferred) {
        if (result.size >= maxItems) break
        val chKey = item.channel.trim().lowercase(Locale.US)
        if (chKey.isNotEmpty() && (channelCounts[chKey] ?: 0) >= maxPerChannel) continue
        result.add(item)
        if (chKey.isNotEmpty()) channelCounts[chKey] = (channelCounts[chKey] ?: 0) + 1
      }
    }
    return result
  }
}

/**
 * Pure-JVM song/video title normalizer and strict anti-duplicate filter for the "For You" tab.
 * Rejects the currently playing song, lyrics/slowed/re-upload duplicates, and short/spam clips.
 */
object SongTitleDeduplicator {
  private val BRACKET_CONTENT_REGEX = Regex("""\([^)]*\)|\[[^\]]*\]|\{[^}]*\}""")
  private val SPLIT_DELIM_REGEX = Regex("""[|\-–—:]""")
  private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]+""")
  private val MULTI_SPACE_REGEX = Regex("""\s+""")

  private val NOISE_WORDS = setOf(
    "official", "video", "full", "hd", "4k", "lyrics", "lyrical", "audio",
    "song", "songs", "status", "whatsapp", "slowed", "reverb", "lofi", "8d",
    "remix", "cover", "dj", "karaoke", "ringtone", "unplugged", "live", "shorts",
    "ft", "feat", "featuring", "by", "the", "a", "an", "new", "latest", "hq",
    "music", "mv", "ost", "version", "extended", "bass", "boosted",
  )

  private val SPAM_PHRASES = listOf(
    "whatsapp status",
    "ringtone",
    "#shorts",
    "shorts",
    "status video",
  )

  /**
   * Lowercases text, strips everything inside `(...)` / `[...]`, removes noise words,
   * splits on `|` / `-` / `:`, and returns the normalized core title string.
   */
  fun normalizeSongTitle(title: String): String {
    if (title.isBlank()) return ""
    val stripped = BRACKET_CONTENT_REGEX.replace(title.lowercase(), " ")
    val segments = SPLIT_DELIM_REGEX.split(stripped)
      .map { cleanSegment(it) }
      .filter { it.isNotEmpty() }
    val core = segments.firstOrNull() ?: cleanSegment(stripped)
    return core.trim()
  }

  private fun cleanSegment(segment: String): String {
    val alphaNum = NON_ALNUM_REGEX.replace(segment, " ")
    val words = MULTI_SPACE_REGEX.split(alphaNum.trim())
      .filter { it.isNotEmpty() && it !in NOISE_WORDS }
    return words.joinToString(" ")
  }

  fun coreTokens(title: String): Set<String> {
    val norm = normalizeSongTitle(title)
    if (norm.isEmpty()) return emptySet()
    return norm.split(' ').filter { it.length >= 2 }.toSet()
  }

  /** Parses durations like "4:12", "1:02:05", "LIVE" (returns null for LIVE/unknown). */
  fun parseDurationSeconds(duration: String): Int? {
    val clean = duration.trim()
    if (clean.isEmpty() || clean.equals("LIVE", ignoreCase = true)) return null
    val parts = clean.split(':').mapNotNull { it.trim().toIntOrNull() }
    return when (parts.size) {
      2 -> parts[0] * 60 + parts[1]
      3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
      else -> null
    }
  }

  fun isSpamClip(item: YouTubeVideoItem): Boolean {
    val lowerTitle = item.title.lowercase()
    if (SPAM_PHRASES.any { lowerTitle.contains(it) }) return true
    val durSec = parseDurationSeconds(item.durationText)
    if (durSec != null && durSec in 1 until 45) return true
    return false
  }

  /** Returns true when two titles represent the same core song (>= 60% token overlap or exact match). */
  fun isSameSong(titleA: String, titleB: String): Boolean {
    val normA = normalizeSongTitle(titleA)
    val normB = normalizeSongTitle(titleB)
    if (normA.isEmpty() || normB.isEmpty()) return false
    if (normA == normB) return true
    val tokensA = normA.split(' ').filter { it.length >= 2 }.toSet()
    val tokensB = normB.split(' ').filter { it.length >= 2 }.toSet()
    if (tokensA.isEmpty() || tokensB.isEmpty()) return false
    val overlap = tokensA.intersect(tokensB).size
    val minSize = minOf(tokensA.size, tokensB.size)
    return minSize > 0 && (overlap.toDouble() / minSize.toDouble()) >= 0.60
  }

  /**
   * Filters a batch of candidates for the "For You" tab:
   * - Excludes [currentVideoId] and [seenVideoIds]
   * - Excludes spam/status clips and videos shorter than 45s
   * - Excludes songs matching [currentTitle] or any title in [seenNormalizedTitles]
   * Updates [seenVideoIds] and [seenNormalizedTitles] in place for accepted items.
   */
  fun filterCandidates(
    candidates: List<YouTubeVideoItem>,
    currentVideoId: String,
    currentTitle: String,
    seenVideoIds: MutableSet<String>,
    seenNormalizedTitles: MutableSet<String>,
  ): List<YouTubeVideoItem> {
    val currentNorm = normalizeSongTitle(currentTitle)
    val accepted = ArrayList<YouTubeVideoItem>(candidates.size)
    for (item in candidates) {
      if (item.videoId.isBlank()) continue
      if (item.videoId == currentVideoId) continue
      if (item.videoId in seenVideoIds) continue
      if (isSpamClip(item)) continue

      val norm = normalizeSongTitle(item.title)
      if (norm.isEmpty()) continue
      if (currentNorm.isNotEmpty() && isSameSong(item.title, currentTitle)) continue
      if (norm in seenNormalizedTitles) continue
      if (seenNormalizedTitles.any { isSameSong(item.title, it) }) continue

      seenVideoIds.add(item.videoId)
      seenNormalizedTitles.add(norm)
      accepted.add(item)
    }
    return accepted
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
  data class WebPageLink(val url: String, val host: String) : DetectedSmartLink()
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
    val isHttp = lower.startsWith("https://") || lower.startsWith("http://")
    val looksDirect = isHttp &&
      (lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains(".webm") || lower.contains(".mkv"))
    if (looksDirect && YouTubeUrlParser.isSafeDirectUrl(trimmed)) {
      val tail = trimmed.substringBefore('?').substringAfterLast('/').ifBlank { "Direct Stream" }
      return DetectedSmartLink.DirectMediaLink(url = trimmed, label = tail.take(48))
    }
    if (isHttp && YouTubeUrlParser.isSafeDirectUrl(trimmed)) {
      val host = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').ifBlank { "Website" }
      return DetectedSmartLink.WebPageLink(url = trimmed, host = host.take(40))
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
  private val SIMPLE_TEXT_REGEX = Regex(""""simpleText"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val TEXT_RUNS_REGEX = Regex(""""runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")
  private val LENGTH_SECONDS_REGEX = Regex(""""lengthSeconds"\s*:\s*"?(\d+)"?""")
  private val ISO_DURATION_REGEX = Regex(""""duration"\s*:\s*"(PT[0-9HMS]+)"""")
  private val REJECTED_DURATION_WORDS = listOf(
    "ago", "view", "streamed", "watching", "subscriber", "premier", "upcoming",
    "hour", "minute", "min ", "second", "sec ", "day", "week", "month", "year",
    "now", "new", "short",
  )

  fun isValidVideoId(id: String): Boolean {
    if (id.length != 11) return false
    return id.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' }
  }

  fun formatDurationSeconds(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return ""
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
  }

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
      if (trimmed.all(Char::isDigit)) {
        trimmed.toLongOrNull()?.takeIf { it > 0L }?.let { return formatDurationSeconds(it) }
      }
    }
    return ""
  }

  private fun isClockTimestamp(value: String): Boolean {
    val parts = value.split(':')
    if (parts.size !in 2..3) return false
    if (parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return false
    if (parts.first().length !in 1..3) return false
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
          'H' -> { hours = value; hasAny = true }
          'M' -> { minutes = value; hasAny = true }
          'S' -> { seconds = value; hasAny = true }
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
    val primary = parseRendererBlocks(payload, VIDEO_RENDERER_REGEX, excludeVideoId = null, maxItems = maxItems)
    if (primary.size >= maxItems) return primary
    val compact = parseRendererBlocks(payload, COMPACT_VIDEO_RENDERER_REGEX, excludeVideoId = null, maxItems = maxItems)
    if (compact.isEmpty()) return primary
    val seen = primary.mapTo(HashSet()) { it.videoId }
    val merged = ArrayList<YouTubeVideoItem>(maxItems)
    merged.addAll(primary)
    for (item in compact) {
      if (merged.size >= maxItems) break
      if (seen.add(item.videoId)) merged.add(item)
    }
    return merged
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

      val rawLengthSimple = LENGTH_SIMPLE_REGEX.find(block)?.groupValues?.getOrNull(1)
      val rawLengthRuns = LENGTH_RUNS_REGEX.find(block)?.groupValues?.getOrNull(1)
      val overlayCandidate = extractOverlayDurationText(block)
      val rawLengthSeconds = LENGTH_SECONDS_REGEX.find(block)?.groupValues?.getOrNull(1)
      val rawIsoDuration = ISO_DURATION_REGEX.find(block)?.groupValues?.getOrNull(1)
      val duration = parseRealDurationText(
        rawLengthSimple?.let { unescapeJsonString(it) },
        rawLengthRuns?.let { unescapeJsonString(it) },
        overlayCandidate?.let { unescapeJsonString(it) },
        rawLengthSeconds,
        rawIsoDuration,
      )

      results.add(
        YouTubeVideoItem(
          videoId = videoId,
          title = title,
          channel = channel,
          durationText = duration,
          viewCountText = "",
          publishedText = "",
          viewsAndAge = "",
          isLive = duration.equals("LIVE", ignoreCase = true),
        ),
      )
    }
    return results
  }

  private fun extractOverlayDurationText(block: String): String? {
    val marker = "\"thumbnailOverlayTimeStatusRenderer\""
    val idx = block.indexOf(marker)
    if (idx < 0) return null
    val braceStart = block.indexOf('{', idx + marker.length)
    if (braceStart < 0) return null
    val obj = extractBalancedObject(block, braceStart, maxChars = 1_200) ?: return null
    return SIMPLE_TEXT_REGEX.find(obj)?.groupValues?.getOrNull(1)
      ?: TEXT_RUNS_REGEX.find(obj)?.groupValues?.getOrNull(1)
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
