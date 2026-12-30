package com.example.player

import androidx.compose.runtime.Immutable

@Immutable
data class SubtitleCue(
  val startMs: Long,
  val endMs: Long,
  val text: String,
)

/**
 * Lightweight pure-Kotlin streaming parser for secondary .SRT and .VTT subtitles
 * enabling simultaneous Dual Subtitles (e.g. English bottom + Urdu/Hindi top).
 * Capped strictly at 8,000 cues so even 4-hour movies use minimal RAM on 4GB phones.
 */
object DualSubtitleEngine {
  const val MAX_CUES = 8_000
  private val TIMESTAMP_REGEX = Regex(
    """(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})""",
  )
  private val HTML_TAG_REGEX = Regex("""<[^>]+>|\{[^}]+\}""")

  fun parse(rawContent: String): List<SubtitleCue> {
    if (rawContent.isBlank()) return emptyList()
    val cues = ArrayList<SubtitleCue>(256)
    val normalized = rawContent.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    val blocks = normalized.split(Regex("""\n{2,}"""))

    for (block in blocks) {
      if (cues.size >= MAX_CUES) break
      val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
      if (lines.isEmpty()) continue
      if (lines[0].startsWith("WEBVTT", ignoreCase = true) ||
        lines[0].startsWith("NOTE", ignoreCase = true)
      ) {
        continue
      }
      val timeLineIdx = lines.indexOfFirst { TIMESTAMP_REGEX.containsMatchIn(it) }
      if (timeLineIdx < 0) continue
      val match = TIMESTAMP_REGEX.find(lines[timeLineIdx]) ?: continue
      val startMs = parseTimestampMs(
        hours = match.groupValues[1],
        minutes = match.groupValues[2],
        seconds = match.groupValues[3],
        millis = match.groupValues[4],
      )
      val endMs = parseTimestampMs(
        hours = match.groupValues[5],
        minutes = match.groupValues[6],
        seconds = match.groupValues[7],
        millis = match.groupValues[8],
      )
      if (endMs <= startMs) continue
      val textLines = lines.drop(timeLineIdx + 1)
      val cleanedText = textLines.joinToString("\n") { line ->
        HTML_TAG_REGEX.replace(line, "").trim()
      }.trim()
      if (cleanedText.isNotEmpty()) {
        cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = cleanedText))
      }
    }
    return cues.sortedBy { it.startMs }
  }

  /**
   * Binary-search lookup returning active cue text at [positionMs] adjusted by [delayMs].
   * Positive delayMs shows subtitles LATER (so we look up an earlier media timestamp).
   */
  fun findCueAt(cues: List<SubtitleCue>, positionMs: Long, delayMs: Long = 0L): String {
    if (cues.isEmpty()) return ""
    val lookupMs = positionMs - delayMs
    if (lookupMs < cues.first().startMs || lookupMs > cues.last().endMs) return ""

    var lo = 0
    var hi = cues.lastIndex
    var candidate = -1
    while (lo <= hi) {
      val mid = (lo + hi) ushr 1
      val cue = cues[mid]
      if (cue.startMs <= lookupMs) {
        candidate = mid
        lo = mid + 1
      } else {
        hi = mid - 1
      }
    }
    if (candidate < 0) return ""
    val cue = cues[candidate]
    return if (lookupMs in cue.startMs..cue.endMs) cue.text else ""
  }

  private fun parseTimestampMs(hours: String, minutes: String, seconds: String, millis: String): Long {
    val h = hours.trimEnd(':').toLongOrNull() ?: 0L
    val m = minutes.toLongOrNull() ?: 0L
    val s = seconds.toLongOrNull() ?: 0L
    val ms = millis.toLongOrNull() ?: 0L
    return (h * 3_600_000L) + (m * 60_000L) + (s * 1_000L) + ms
  }
}
