package com.example.flagship

/**
 * Pure-JVM Batch 2 flagship models and compact wire codecs for:
 * - Recent Searches (deduplicated, capped at 8)
 * - DOODLE_STICKER (with <= 25KB Base64 size guard)
 * - USER_MOOD (live mood sync without chat spam)
 * - TAG_SCENE (clickable scene timeline markers)
 * - SYNC_PULSE (5s heartbeat match)
 * - MOVIE_RATING (1-5 star side-by-side card)
 * - QUICK_POLL (2-option synced poll card)
 */

object RecentSearchesReducer {
  const val MAX_ITEMS = 8
  private const val DELIM = "\u001F"

  fun addSearch(current: List<String>, rawQuery: String): List<String> {
    val clean = rawQuery.trim()
    if (clean.isEmpty()) return current
    val filtered = current.filterNot { it.equals(clean, ignoreCase = true) }
    return (listOf(clean) + filtered).take(MAX_ITEMS)
  }

  fun removeSearch(current: List<String>, query: String): List<String> =
    current.filterNot { it.equals(query.trim(), ignoreCase = true) }

  fun encode(list: List<String>): String =
    list.take(MAX_ITEMS).joinToString(DELIM) { it.replace(DELIM, " ").trim() }

  fun decode(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    return raw.split(DELIM)
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .take(MAX_ITEMS)
  }
}

object DoodleStickerCodec {
  const val TYPE = "DOODLE_STICKER"
  const val MAX_BASE64_CHARS = 34_000 // ~25KB binary

  fun encode(senderId: String, base64Data: String): String {
    require(base64Data.length <= MAX_BASE64_CHARS) { "Doodle sticker exceeds 25KB limit" }
    return "$TYPE|$senderId|$base64Data"
  }

  fun decode(raw: String): Pair<String, String>? {
    if (!raw.startsWith("$TYPE|")) return null
    val p = raw.split('|', limit = 3)
    if (p.size < 3 || p[2].isBlank()) return null
    return p[1] to p[2]
  }
}

object UserMoodCodec {
  const val TYPE = "USER_MOOD"

  fun encode(senderId: String, moodName: String): String =
    "$TYPE|$senderId|${moodName.trim()}"

  fun decode(raw: String): Pair<String, String>? {
    if (!raw.startsWith("$TYPE|")) return null
    val p = raw.split('|', limit = 3)
    if (p.size < 3) return null
    return p[1] to p[2].trim()
  }
}

object TagSceneCodec {
  const val TYPE = "TAG_SCENE"

  data class SceneTag(val positionMs: Long, val label: String)

  fun encode(positionMs: Long, label: String = "Tagged Moment"): String =
    "$TYPE|${positionMs.coerceAtLeast(0L)}|${label.replace("|", " ").trim().take(48)}"

  fun decode(raw: String): SceneTag? {
    if (!raw.startsWith("$TYPE|")) return null
    val p = raw.split('|', limit = 3)
    if (p.size < 3) return null
    val pos = p[1].toLongOrNull() ?: return null
    return SceneTag(positionMs = pos.coerceAtLeast(0L), label = p[2].ifBlank { "Tagged Moment" })
  }
}

object SyncPulseCodec {
  const val TYPE = "SYNC_PULSE"

  fun encode(senderId: String, sentAtMs: Long): String =
    "$TYPE|$senderId|$sentAtMs"

  fun decode(raw: String): Pair<String, Long>? {
    if (!raw.startsWith("$TYPE|")) return null
    val p = raw.split('|', limit = 3)
    if (p.size < 3) return null
    val ts = p[2].toLongOrNull() ?: return null
    return p[1] to ts
  }
}

object MovieRatingCodec {
  const val TYPE = "MOVIE_RATING"

  data class Rating(val senderId: String, val stars: Int)

  fun encode(senderId: String, stars: Int): String =
    "$TYPE|$senderId|${stars.coerceIn(1, 5)}"

  fun decode(raw: String): Rating? {
    if (!raw.startsWith("$TYPE|")) return null
    val p = raw.split('|', limit = 3)
    if (p.size < 3) return null
    val stars = p[2].toIntOrNull()?.coerceIn(1, 5) ?: return null
    return Rating(senderId = p[1], stars = stars)
  }
}

object QuickPollCodec {
  const val TYPE = "QUICK_POLL"

  data class Poll(
    val id: String,
    val question: String,
    val optionA: String,
    val optionB: String,
  )

  fun encode(poll: Poll): String = listOf(
    TYPE,
    poll.id.replace("|", ""),
    poll.question.replace("|", " ").take(80),
    poll.optionA.replace("|", " ").take(40),
    poll.optionB.replace("|", " ").take(40),
  ).joinToString("|")

  fun decode(raw: String): Poll? {
    if (!raw.startsWith("$TYPE|")) return null
    val p = raw.split('|', limit = 5)
    if (p.size < 5) return null
    return Poll(id = p[1], question = p[2], optionA = p[3], optionB = p[4])
  }
}
