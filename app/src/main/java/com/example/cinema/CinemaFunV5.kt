package com.example.cinema

import kotlin.math.abs

/**
 * Pure-JVM "SYNC COMBO!" dual-reaction detector.
 * If BOTH users tap the same emoji within 3.5 seconds, triggers a celebration burst once.
 */
class SyncComboDetector(private val windowMs: Long = COMBO_WINDOW_MS) {
  data class ComboEvent(val emoji: String, val triggeredAtMs: Long)

  private var lastMineEmoji: String = ""
  private var lastMineAtMs: Long = 0L
  private var lastPartnerEmoji: String = ""
  private var lastPartnerAtMs: Long = 0L

  fun onReaction(emoji: String, isMine: Boolean, nowMs: Long): ComboEvent? {
    val clean = emoji.trim()
    if (clean.isEmpty()) return null
    if (isMine) {
      lastMineEmoji = clean
      lastMineAtMs = nowMs
    } else {
      lastPartnerEmoji = clean
      lastPartnerAtMs = nowMs
    }
    val matched = lastMineEmoji.isNotEmpty() &&
      lastMineEmoji == lastPartnerEmoji &&
      lastMineAtMs > 0L &&
      lastPartnerAtMs > 0L &&
      abs(lastMineAtMs - lastPartnerAtMs) <= windowMs

    if (matched) {
      // Consume pair so repeated taps require a fresh match
      lastMineEmoji = ""
      lastPartnerEmoji = ""
      lastMineAtMs = 0L
      lastPartnerAtMs = 0L
      return ComboEvent(emoji = clean, triggeredAtMs = nowMs)
    }
    return null
  }

  fun reset() {
    lastMineEmoji = ""
    lastPartnerEmoji = ""
    lastMineAtMs = 0L
    lastPartnerAtMs = 0L
  }

  companion object {
    const val COMBO_WINDOW_MS = 3_500L
  }
}

/**
 * Pure-JVM "Highlight Sparks" seekbar marker tracker (max 20 golden markers).
 */
data class HighlightSpark(
  val positionMs: Long,
  val intensity: Int = 1,
)

class HighlightSparksTracker(
  private val maxSparks: Int = MAX_SPARKS,
  private val clusterWindowMs: Long = CLUSTER_WINDOW_MS,
) {
  private val sparks = ArrayList<HighlightSpark>(maxSparks)

  fun snapshot(): List<HighlightSpark> = sparks.toList()

  fun recordActivity(positionMs: Long): List<HighlightSpark> {
    val safePos = positionMs.coerceAtLeast(0L)
    val existingIdx = sparks.indexOfFirst { abs(it.positionMs - safePos) <= clusterWindowMs }
    if (existingIdx >= 0) {
      val cur = sparks[existingIdx]
      sparks[existingIdx] = cur.copy(intensity = (cur.intensity + 1).coerceAtMost(99))
    } else {
      if (sparks.size >= maxSparks) {
        val weakestIdx = sparks.indices.minByOrNull { sparks[it].intensity } ?: 0
        sparks.removeAt(weakestIdx)
      }
      sparks.add(HighlightSpark(positionMs = safePos, intensity = 1))
      sparks.sortBy { it.positionMs }
    }
    return sparks.toList()
  }

  fun clear() {
    sparks.clear()
  }

  companion object {
    const val MAX_SPARKS = 20
    const val CLUSTER_WINDOW_MS = 15_000L
  }
}


