package com.example.model

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class MessageEffect(val label: String, val badge: String) {
  NONE("Normal", ""),
  CINEMA_FLOAT("Cinema Float", "🎬"),
  SHOUT("Shout", "🔥"),
  WHISPER("Whisper", "🤫"),
}

enum class LiveMood(val emoji: String, val label: String) {
  SNACKING("🍿", "Snacking"),
  SCARED("😱", "Scared"),
  EMOTIONAL("😭", "Emotional"),
  LAUGHING("🤣", "Laughing"),
  LOVING_IT("❤️", "Loving it"),
  SLEEPY("😴", "Sleepy"),
}

@Immutable
data class TimestampToken(
  val start: Int,
  val end: Int,
  val raw: String,
  val positionMs: Long,
)

@Immutable
data class ProQuickChip(
  val label: String,
  val actionId: String,
)

val PRO_QUICK_CHIPS: List<ProQuickChip> = listOf(
  ProQuickChip("⏪ Rewind 10s", "REWIND_10"),
  ProQuickChip("😱 Plot Twist!", "PLOT_TWIST"),
  ProQuickChip("⏸️ Pause 1 min", "PAUSE_1M"),
  ProQuickChip("🔥 Best Scene", "BEST_SCENE"),
  ProQuickChip("🤣 Dying", "DYING"),
)

const val UNSENT_PLACEHOLDER = "Message unsent"
const val MAX_DOODLE_BYTES = 25 * 1024

/**
 * Pure-JVM parser for `@ MM:SS` and `@ H:MM:SS` timestamp links in chat messages.
 * Uses direct char scanning (zero Regex) for maximum speed and reliability.
 */
object TimestampParser {

  fun formatInsertToken(positionMs: Long): String {
    val totalSec = (positionMs.coerceAtLeast(0L) / 1000L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
      String.format(Locale.US, "@ %d:%02d:%02d ", h, m, s)
    } else {
      String.format(Locale.US, "@ %02d:%02d ", m, s)
    }
  }

  fun parseTimestampMs(rawTime: String): Long? {
    val clean = rawTime.trim()
    val parts = clean.split(':')
    if (parts.size !in 2..3) return null
    if (parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
    val seconds = parts.last().toLongOrNull() ?: return null
    if (seconds !in 0L..59L) return null
    val minutes = parts[parts.size - 2].toLongOrNull() ?: return null
    if (parts.size == 3 && minutes !in 0L..59L) return null
    val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
    return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
  }

  fun findTokens(text: String): List<TimestampToken> {
    if (!text.contains('@') || !text.contains(':')) return emptyList()
    val results = ArrayList<TimestampToken>()
    val len = text.length
    var i = 0
    while (i < len) {
      if (text[i] == '@') {
        var j = i + 1
        while (j < len && text[j] == ' ') j++
        val numStart = j
        while (j < len && (text[j].isDigit() || text[j] == ':')) j++
        if (j > numStart) {
          val candidate = text.substring(numStart, j)
          val ms = parseTimestampMs(candidate)
          if (ms != null) {
            results.add(
              TimestampToken(
                start = i,
                end = j,
                raw = text.substring(i, j),
                positionMs = ms,
              ),
            )
            i = j
            continue
          }
        }
      }
      i++
    }
    return results
  }
}

/**
 * Pure-JVM detector for messages consisting solely of 1–3 emojis.
 * Renders as jumbo 36.sp sticker-style text without a bubble background.
 */
object JumboEmojiDetector {
  fun isJumboEmojiOnly(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.length > 24) return false
    var emojiCount = 0
    var idx = 0
    var inZwj = false
    while (idx < trimmed.length) {
      val cp = trimmed.codePointAt(idx)
      val charCount = Character.charCount(cp)
      when {
        cp == 0x200D -> {
          inZwj = true
        }
        cp == 0xFE0F || cp == 0xFE0E || cp in 0x1F3FB..0x1F3FF -> {
          // Variation selector or skin tone modifier
        }
        cp == 0x20 || cp == 0x09 -> {
          inZwj = false
        }
        isEmojiCodePoint(cp) -> {
          if (!inZwj) emojiCount++
          inZwj = false
        }
        else -> return false
      }
      idx += charCount
    }
    return emojiCount in 1..3
  }

  private fun isEmojiCodePoint(cp: Int): Boolean {
    return cp in 0x1F300..0x1FAFF ||
      cp in 0x2600..0x27BF ||
      cp in 0x2300..0x23FF ||
      cp in 0x2B00..0x2BFF ||
      cp in 0x203C..0x2049 ||
      cp in 0x2190..0x21FF ||
      cp == 0x2764 || cp == 0x2763 || cp == 0x2B50 || cp == 0x2B55 ||
      cp in 0x1F1E6..0x1F1FF
  }
}

/**
 * Deterministic wire codecs for Pro Watch-Together Chat features over the encrypted MQTT relay.
 * Flat string encoding guarantees compatibility with SyncJson without nested JSON issues.
 */
object ProChatWireCodec {
  private const val SEP = "\u001F"

  fun encodeEffect(effect: MessageEffect): String = effect.name
  fun decodeEffect(raw: String?): MessageEffect =
    MessageEffect.entries.firstOrNull { it.name == raw?.trim() } ?: MessageEffect.NONE

  fun encodeUserMood(mood: LiveMood?): String = mood?.name.orEmpty()
  fun decodeUserMood(raw: String?): LiveMood? =
    LiveMood.entries.firstOrNull { it.name == raw?.trim() }

  fun encodeEditPayload(messageId: String, newText: String): String {
    val cleanId = sanitize(messageId)
    val cleanText = newText.trim().take(280)
    return "$cleanId$SEP$cleanText"
  }

  fun decodeEditPayload(raw: String): Pair<String, String>? {
    val idx = raw.indexOf(SEP)
    if (idx <= 0) return null
    val msgId = raw.substring(0, idx).trim()
    val newText = raw.substring(idx + 1).trim()
    if (msgId.isEmpty() || newText.isEmpty()) return null
    return msgId to newText
  }

  fun encodeMovieRating(stars: Int, title: String = ""): String {
    val safeStars = stars.coerceIn(1, 5)
    return "$safeStars$SEP${sanitize(title.take(60))}"
  }

  fun decodeMovieRating(raw: String): Pair<Int, String>? {
    val idx = raw.indexOf(SEP)
    val starsStr = if (idx >= 0) raw.substring(0, idx) else raw
    val stars = starsStr.trim().toIntOrNull()?.takeIf { it in 1..5 } ?: return null
    val title = if (idx >= 0) raw.substring(idx + 1).trim() else ""
    return stars to title
  }

  fun encodeQuickPoll(id: String, question: String, optA: String, optB: String): String {
    return listOf(
      sanitize(id),
      sanitize(question.take(80)),
      sanitize(optA.take(28).ifBlank { "Yes" }),
      sanitize(optB.take(28).ifBlank { "No" }),
    ).joinToString(SEP)
  }

  fun decodeQuickPoll(raw: String): List<String>? {
    val parts = raw.split(SEP)
    if (parts.size < 4 || parts[0].isBlank() || parts[1].isBlank()) return null
    return parts.take(4)
  }

  fun isValidDoodleBase64(base64: String): Boolean {
    val clean = base64.trim()
    if (clean.isEmpty()) return false
    // Base64 overhead is ~4/3 of raw bytes; enforce strict 25KB raw payload ceiling.
    val approxBytes = (clean.length * 3L) / 4L
    return approxBytes in 16L..MAX_DOODLE_BYTES.toLong()
  }

  private fun sanitize(value: String): String =
    value.replace(SEP, " ").replace('\n', ' ').replace('\r', ' ').trim()
}

/**
 * Pure-JVM deterministic reducers for chat edit, unsend, and pin actions.
 */
object ProChatReducer {
  fun applyEdit(
    messages: List<ChatMessage>,
    msgId: String,
    newText: String,
  ): List<ChatMessage> {
    val clean = newText.trim().take(280)
    if (msgId.isBlank() || clean.isEmpty()) return messages
    var changed = false
    val updated = messages.map { msg ->
      if (msg.id == msgId && !msg.isUnsent && !msg.isSystem && msg.text != clean) {
        changed = true
        msg.copy(text = clean, isEdited = true)
      } else {
        msg
      }
    }
    return if (changed) updated else messages
  }

  fun applyUnsend(
    messages: List<ChatMessage>,
    msgId: String,
  ): List<ChatMessage> {
    if (msgId.isBlank()) return messages
    var changed = false
    val updated = messages.map { msg ->
      if (msg.id == msgId && !msg.isUnsent && !msg.isSystem) {
        changed = true
        msg.copy(
          text = UNSENT_PLACEHOLDER,
          isUnsent = true,
          isEdited = false,
          doodleBase64 = null,
          reactions = emptyMap(),
          effect = MessageEffect.NONE,
        )
      } else {
        msg
      }
    }
    return if (changed) updated else messages
  }

  fun findPinnedMessage(messages: List<ChatMessage>, pinnedId: String?): ChatMessage? {
    if (pinnedId.isNullOrBlank()) return null
    return messages.firstOrNull { it.id == pinnedId && !it.isUnsent }
  }
}
