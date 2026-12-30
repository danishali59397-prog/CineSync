package com.example.player

import androidx.compose.runtime.Immutable

@Immutable
data class EpisodeItem(
  val uri: String,
  val title: String,
  val episodeNumber: Int = 0,
)

/**
 * Natural episode sorter & binge-watch queue engine (pure Kotlin, JVM testable).
 * Correctly orders "E01, E02, E10", "S01E02", "Episode 2" before "Episode 10".
 */
class SeriesQueueEngine {

  private val _episodes = ArrayList<EpisodeItem>()
  val episodes: List<EpisodeItem> get() = _episodes.toList()

  var currentIndex: Int = 0
    private set

  var skipIntroSeconds: Int = DEFAULT_SKIP_INTRO_SECONDS
    private set

  val currentEpisode: EpisodeItem?
    get() = _episodes.getOrNull(currentIndex)

  val nextEpisode: EpisodeItem?
    get() = _episodes.getOrNull(currentIndex + 1)

  val hasNext: Boolean
    get() = currentIndex + 1 < _episodes.size

  fun setQueue(items: List<EpisodeItem>, startAtIndex: Int = 0) {
    _episodes.clear()
    _episodes.addAll(sortNaturally(items))
    currentIndex = if (_episodes.isEmpty()) 0 else startAtIndex.coerceIn(0, _episodes.lastIndex)
  }

  fun clear() {
    _episodes.clear()
    currentIndex = 0
  }

  fun advanceToNext(): EpisodeItem? {
    if (!hasNext) return null
    currentIndex++
    return currentEpisode
  }

  fun jumpToIndex(index: Int): EpisodeItem? {
    if (index !in _episodes.indices) return null
    currentIndex = index
    return currentEpisode
  }

  fun setSkipIntroPreset(seconds: Int) {
    skipIntroSeconds = if (seconds in SKIP_INTRO_PRESETS) seconds else DEFAULT_SKIP_INTRO_SECONDS
  }

  /**
   * Returns true when playback enters the final 15 seconds and another episode follows.
   */
  fun shouldOfferAutoNext(positionMs: Long, durationMs: Long): Boolean {
    if (!hasNext || durationMs <= AUTO_NEXT_THRESHOLD_MS) return false
    return (durationMs - positionMs) in 0L..AUTO_NEXT_THRESHOLD_MS
  }

  companion object {
    const val DEFAULT_SKIP_INTRO_SECONDS = 85
    const val AUTO_NEXT_THRESHOLD_MS = 15_000L
    const val AUTO_NEXT_COUNTDOWN_SEC = 10
    val SKIP_INTRO_PRESETS = listOf(30, 60, 85, 90)

    private val EPISODE_VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v")
    private val TOKEN_REGEX = Regex("""(\d+|\D+)""")
    private val EP_NUM_REGEX = Regex("""(?:S\d{1,2}\s*E|EP?|EPISODE\s*)(\d{1,4})""", RegexOption.IGNORE_CASE)

    fun isSupportedVideoName(name: String): Boolean {
      val ext = name.substringAfterLast('.', "").lowercase()
      return ext in EPISODE_VIDEO_EXTENSIONS
    }

    fun extractEpisodeNumber(title: String): Int {
      val epMatch = EP_NUM_REGEX.find(title)
      if (epMatch != null) return epMatch.groupValues[1].toIntOrNull() ?: 0
      val firstNum = Regex("""\d+""").find(title)
      return firstNum?.value?.toIntOrNull() ?: 0
    }

    fun sortNaturally(items: List<EpisodeItem>): List<EpisodeItem> {
      return items
        .map { item ->
          if (item.episodeNumber > 0) item else item.copy(episodeNumber = extractEpisodeNumber(item.title))
        }
        .sortedWith { a, b -> compareNaturalStrings(a.title, b.title) }
    }

    fun compareNaturalStrings(a: String, b: String): Int {
      val tokensA = TOKEN_REGEX.findAll(a.lowercase()).map { it.value }.toList()
      val tokensB = TOKEN_REGEX.findAll(b.lowercase()).map { it.value }.toList()
      val limit = minOf(tokensA.size, tokensB.size)
      for (i in 0 until limit) {
        val ta = tokensA[i]
        val tb = tokensB[i]
        val na = ta.toLongOrNull()
        val nb = tb.toLongOrNull()
        val cmp = if (na != null && nb != null) {
          val numCmp = na.compareTo(nb)
          if (numCmp != 0) numCmp else ta.length.compareTo(tb.length)
        } else {
          ta.compareTo(tb)
        }
        if (cmp != 0) return cmp
      }
      return tokensA.size.compareTo(tokensB.size)
    }
  }
}
