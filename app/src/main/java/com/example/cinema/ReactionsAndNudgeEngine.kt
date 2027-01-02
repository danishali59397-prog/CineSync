package com.example.cinema

/**
 * Pure-JVM engine for Animated Face Emojis, rapid-tap Reaction Combo Bursts,
 * and the lightweight "👀 Look!" Partner Scene Nudge feature.
 * Zero Android dependencies so everything is unit-testable on JVM.
 */

enum class EmojiMoodMotion {
  BOUNCE,
  HEARTBEAT,
  SHAKE,
  POP,
  WOBBLE,
  SWAY,
  FLOAT,
}

data class AnimatedFaceEmoji(
  val emoji: String,
  val label: String,
  val motion: EmojiMoodMotion,
)

object AnimatedFaceEmojiCatalog {
  val PRIMARY_ROW_EMOJIS: List<String> = listOf("😂", "🔥", "❤️", "😱", "👏", "🍿")

  val FACES: List<AnimatedFaceEmoji> = listOf(
    AnimatedFaceEmoji("🤣", "Laughing", EmojiMoodMotion.BOUNCE),
    AnimatedFaceEmoji("😍", "Heart Eyes", EmojiMoodMotion.HEARTBEAT),
    AnimatedFaceEmoji("🥺", "Pleading", EmojiMoodMotion.WOBBLE),
    AnimatedFaceEmoji("😡", "Angry", EmojiMoodMotion.SHAKE),
    AnimatedFaceEmoji("🤯", "Mind Blown", EmojiMoodMotion.POP),
    AnimatedFaceEmoji("🥳", "Party", EmojiMoodMotion.BOUNCE),
    AnimatedFaceEmoji("😈", "Devilish", EmojiMoodMotion.WOBBLE),
    AnimatedFaceEmoji("😭", "Crying", EmojiMoodMotion.WOBBLE),
    AnimatedFaceEmoji("🥰", "Loving", EmojiMoodMotion.HEARTBEAT),
    AnimatedFaceEmoji("🫣", "Peeking", EmojiMoodMotion.SWAY),
    AnimatedFaceEmoji("😴", "Sleepy", EmojiMoodMotion.FLOAT),
    AnimatedFaceEmoji("🤮", "Yuck", EmojiMoodMotion.SHAKE),
  )

  private val motionByEmoji: Map<String, EmojiMoodMotion> = buildMap {
    FACES.forEach { put(it.emoji, it.motion) }
    put("😂", EmojiMoodMotion.BOUNCE)
    put("🔥", EmojiMoodMotion.POP)
    put("❤️", EmojiMoodMotion.HEARTBEAT)
    put("😱", EmojiMoodMotion.SHAKE)
    put("👏", EmojiMoodMotion.BOUNCE)
    put("🍿", EmojiMoodMotion.FLOAT)
  }

  fun motionFor(emoji: String): EmojiMoodMotion =
    motionByEmoji[emoji.trim()] ?: EmojiMoodMotion.BOUNCE

  fun isFaceEmoji(emoji: String): Boolean =
    FACES.any { it.emoji == emoji.trim() }
}

/**
 * Tracks rapid taps on the same emoji within [windowMs] (default 700ms)
 * to emit synced multi-emoji fountain bursts (`x2!`..`x6!`) capped at [MAX_COMBO].
 */
class ReactionComboTracker(
  private val windowMs: Long = COMBO_WINDOW_MS,
  private val maxCombo: Int = MAX_COMBO,
) {
  private var lastEmoji: String = ""
  private var lastTapAtMs: Long = 0L
  private var currentStreak: Int = 0

  fun registerTap(emoji: String, nowMs: Long): Int {
    val clean = emoji.trim()
    if (clean.isEmpty()) return 1
    val withinWindow = lastTapAtMs > 0L && (nowMs - lastTapAtMs) in 0L..windowMs
    currentStreak = if (clean == lastEmoji && withinWindow) {
      (currentStreak + 1).coerceAtMost(maxCombo)
    } else {
      1
    }
    lastEmoji = clean
    lastTapAtMs = nowMs
    return currentStreak
  }

  fun reset() {
    lastEmoji = ""
    lastTapAtMs = 0L
    currentStreak = 0
  }

  companion object {
    const val COMBO_WINDOW_MS = 700L
    const val MAX_COMBO = 6
    const val MAX_ACTIVE_PARTICLES = 18

    fun burstParticleCount(comboStreak: Int): Int =
      if (comboStreak <= 1) 1 else comboStreak.coerceIn(3, MAX_COMBO)

    fun encodeComboNote(comboStreak: Int): String =
      if (comboStreak >= 2) "combo:${comboStreak.coerceIn(2, MAX_COMBO)}" else ""

    fun decodeComboNote(note: String): Int {
      val trimmed = note.trim()
      if (!trimmed.startsWith("combo:")) return 1
      return trimmed.removePrefix("combo:").toIntOrNull()?.coerceIn(1, MAX_COMBO) ?: 1
    }
  }
}

/**
 * Anti-spam 4000ms cooldown guard for the one-tap "👀 Look!" partner scene nudge.
 */
class SceneNudgeGuard(
  private val cooldownMs: Long = COOLDOWN_MS,
) {
  private var lastSentAtMs: Long = -cooldownMs

  fun canSend(nowMs: Long): Boolean =
    (nowMs - lastSentAtMs) >= cooldownMs

  fun markSent(nowMs: Long) {
    lastSentAtMs = nowMs
  }

  fun remainingCooldownSec(nowMs: Long): Int {
    val rem = cooldownMs - (nowMs - lastSentAtMs)
    return if (rem <= 0L) 0 else ((rem + 999L) / 1000L).toInt()
  }

  fun reset() {
    lastSentAtMs = -cooldownMs
  }

  companion object {
    const val COOLDOWN_MS = 4_000L
    const val PULSE_DURATION_MS = 1_500L
    val HAPTIC_PATTERN_MS: LongArray = longArrayOf(0L, 50L, 70L, 50L)
  }
}
