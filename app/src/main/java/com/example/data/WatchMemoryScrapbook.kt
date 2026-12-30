package com.example.data

import androidx.compose.runtime.Immutable

enum class MovieMood(val label: String, val emoji: String) {
  MIND_BLOWN("Mind-Blown", "🤯"),
  HILARIOUS("Hilarious", "😂"),
  EMOTIONAL("Emotional", "😭"),
  COZY("Cozy", "❤️"),
  MASTERPIECE("Masterpiece", "🏆"),
}

@Immutable
data class MovieMemory(
  val id: String,
  val title: String,
  val dateMs: Long,
  val durationMs: Long,
  val myRating: Int = 0, // 1..5
  val partnerRating: Int = 0, // 0 if partner hasn't rated yet
  val myMood: MovieMood = MovieMood.COZY,
  val partnerMood: MovieMood? = null,
  val note: String = "",
  val reactionsCount: Int = 0,
  val topBookmarkLabel: String = "",
  val topBookmarkMs: Long = 0L,
)

@Immutable
data class ScrapbookStats(
  val totalMovies: Int = 0,
  val totalMinutes: Long = 0L,
  val averageRating: Float = 0f,
  val totalReactions: Int = 0,
)

/**
 * Pure-Kotlin codec & aggregator for CineSync's "Our Scrapbook" Movie Night memories.
 * Strictly capped at 50 saved memories for minimal storage/RAM footprint.
 */
object WatchMemoryScrapbook {
  const val MAX_MEMORIES = 50

  fun upsertMemory(list: List<MovieMemory>, memory: MovieMemory): List<MovieMemory> {
    return (listOf(memory) + list.filterNot { it.id == memory.id })
      .sortedByDescending { it.dateMs }
      .take(MAX_MEMORIES)
  }

  fun computeStats(list: List<MovieMemory>): ScrapbookStats {
    if (list.isEmpty()) return ScrapbookStats()
    val totalMin = list.sumOf { (it.durationMs / 60_000L).coerceAtLeast(0L) }
    val ratings = list.flatMap { m ->
      listOfNotNull(
        m.myRating.takeIf { it in 1..5 },
        m.partnerRating.takeIf { it in 1..5 },
      )
    }
    val avg = if (ratings.isNotEmpty()) ratings.average().toFloat() else 0f
    val totalReact = list.sumOf { it.reactionsCount.coerceAtLeast(0) }
    return ScrapbookStats(
      totalMovies = list.size,
      totalMinutes = totalMin,
      averageRating = avg,
      totalReactions = totalReact,
    )
  }

  fun encodeMemories(list: List<MovieMemory>): String =
    list.take(MAX_MEMORIES).joinToString("\n") { m ->
      listOf(
        clean(m.id, 32),
        clean(m.title, 60),
        m.dateMs.toString(),
        m.durationMs.toString(),
        m.myRating.coerceIn(0, 5).toString(),
        m.partnerRating.coerceIn(0, 5).toString(),
        m.myMood.name,
        m.partnerMood?.name.orEmpty(),
        clean(m.note, 100),
        m.reactionsCount.coerceAtLeast(0).toString(),
        clean(m.topBookmarkLabel, 40),
        m.topBookmarkMs.coerceAtLeast(0L).toString(),
      ).joinToString("|")
    }

  fun decodeMemories(raw: String): List<MovieMemory> {
    if (raw.isBlank()) return emptyList()
    return raw.lines().mapNotNull { line ->
      val p = line.split('|')
      if (p.size < 12) return@mapNotNull null
      MovieMemory(
        id = p[0],
        title = p[1],
        dateMs = p[2].toLongOrNull() ?: 0L,
        durationMs = p[3].toLongOrNull() ?: 0L,
        myRating = p[4].toIntOrNull()?.coerceIn(0, 5) ?: 0,
        partnerRating = p[5].toIntOrNull()?.coerceIn(0, 5) ?: 0,
        myMood = MovieMood.entries.firstOrNull { it.name == p[6] } ?: MovieMood.COZY,
        partnerMood = MovieMood.entries.firstOrNull { it.name == p[7] },
        note = p[8],
        reactionsCount = p[9].toIntOrNull() ?: 0,
        topBookmarkLabel = p[10],
        topBookmarkMs = p[11].toLongOrNull() ?: 0L,
      )
    }.sortedByDescending { it.dateMs }.take(MAX_MEMORIES)
  }

  fun encodeRatingSync(rating: Int, mood: MovieMood, note: String): String =
    "${rating.coerceIn(1, 5)}|${mood.name}|${clean(note, 100)}"

  fun decodeRatingSync(raw: String): Triple<Int, MovieMood, String>? {
    val p = raw.split('|')
    if (p.size < 2) return null
    val r = p[0].toIntOrNull()?.coerceIn(1, 5) ?: return null
    val mood = MovieMood.entries.firstOrNull { it.name == p[1] } ?: MovieMood.COZY
    val note = p.getOrNull(2).orEmpty()
    return Triple(r, mood, note)
  }

  private fun clean(value: String, maxLen: Int): String =
    value.replace("|", " ").replace("\n", " ").replace("\r", " ").take(maxLen)
}
