package com.example.cinema

import androidx.compose.runtime.Immutable
import com.example.audio.CinemaAudioPreset
import java.util.Locale

/**
 * Pure-Kotlin state machine for "What Did They Say?" Instant Clarity Rewind:
 * Rewinds playback by 8s, boosts Dialogue Clarity + turns subtitles ON for 10s,
 * then restores the user's previous preset and subtitle enabled state automatically.
 */
@Immutable
data class ClarityRewindState(
  val active: Boolean = false,
  val remainingSec: Int = 0,
  val savedAudioPreset: CinemaAudioPreset = CinemaAudioPreset.ORIGINAL,
  val savedSubtitlesEnabled: Boolean = true,
)

object SmartClarityRewind {
  const val REWIND_MS = 8_000L
  const val BOOST_DURATION_SEC = 10

  fun computeRewindTargetMs(currentPosMs: Long): Long =
    (currentPosMs - REWIND_MS).coerceAtLeast(0L)

  fun activate(
    currentAudioPreset: CinemaAudioPreset,
    currentSubtitlesEnabled: Boolean,
    alreadyActiveState: ClarityRewindState = ClarityRewindState(),
  ): ClarityRewindState {
    // Preserve original settings if user double-taps while boost is already active
    val basePreset = if (alreadyActiveState.active) alreadyActiveState.savedAudioPreset else currentAudioPreset
    val baseSubs = if (alreadyActiveState.active) alreadyActiveState.savedSubtitlesEnabled else currentSubtitlesEnabled
    return ClarityRewindState(
      active = true,
      remainingSec = BOOST_DURATION_SEC,
      savedAudioPreset = basePreset,
      savedSubtitlesEnabled = baseSubs,
    )
  }

  /**
   * Advances countdown by 1 second.
   * Returns pair of (updatedState, shouldRestorePreviousSettings).
   */
  fun tick(state: ClarityRewindState): Pair<ClarityRewindState, Boolean> {
    if (!state.active) return state to false
    val next = (state.remainingSec - 1).coerceAtLeast(0)
    return if (next == 0) {
      state.copy(active = false, remainingSec = 0) to true
    } else {
      state.copy(remainingSec = next) to false
    }
  }
}

enum class SleepTimerMode(val label: String, val minutes: Int) {
  OFF("Off", 0),
  M15("15 min", 15),
  M30("30 min", 30),
  M45("45 min", 45),
  M60("60 min", 60),
  END_OF_EPISODE("End of Episode", -1),
}

@Immutable
data class SleepTimerState(
  val mode: SleepTimerMode = SleepTimerMode.OFF,
  val remainingSec: Int = 0,
  val fadingOut: Boolean = false,
) {
  val isActive: Boolean get() = mode != SleepTimerMode.OFF
}

/**
 * Pure-Kotlin Gentle Cinema Sleep Timer with smooth 10-second volume fade-out curve.
 */
object CinemaSleepTimer {
  const val FADE_WINDOW_SEC = 10

  fun start(mode: SleepTimerMode): SleepTimerState = when (mode) {
    SleepTimerMode.OFF -> SleepTimerState()
    SleepTimerMode.END_OF_EPISODE -> SleepTimerState(mode = mode, remainingSec = -1, fadingOut = false)
    else -> SleepTimerState(mode = mode, remainingSec = mode.minutes * 60, fadingOut = false)
  }

  /**
   * Returns Pair(nextState, shouldPauseNow).
   */
  fun tick(state: SleepTimerState): Pair<SleepTimerState, Boolean> {
    if (state.mode == SleepTimerMode.OFF || state.mode == SleepTimerMode.END_OF_EPISODE) {
      return state to false
    }
    val next = (state.remainingSec - 1).coerceAtLeast(0)
    if (next == 0) {
      return SleepTimerState() to true
    }
    return state.copy(remainingSec = next, fadingOut = next <= FADE_WINDOW_SEC) to false
  }

  /**
   * Smooth quadratic fade-out curve over final 10 seconds (1.0f -> 0.0f).
   */
  fun computeFadeVolume(remainingSec: Int): Float {
    if (remainingSec > FADE_WINDOW_SEC) return 1.0f
    if (remainingSec <= 0) return 0.0f
    val ratio = remainingSec.toFloat() / FADE_WINDOW_SEC.toFloat()
    return (ratio * ratio).coerceIn(0f, 1f)
  }

  fun formatRemaining(state: SleepTimerState): String = when {
    state.mode == SleepTimerMode.OFF -> "Off"
    state.mode == SleepTimerMode.END_OF_EPISODE -> "End Ep"
    else -> {
      val s = state.remainingSec.coerceAtLeast(0)
      val m = s / 60
      val sec = s % 60
      String.format(Locale.US, "%d:%02d", m, sec)
    }
  }
}

/**
 * Pure-Kotlin CRUD codec for customizable 1-Tap Quick-Reply phrases (max 20).
 */
object QuickRepliesCodec {
  const val MAX_PHRASES = 20
  const val MAX_PHRASE_LEN = 36

  val DEFAULTS = listOf(
    "Haha 😂",
    "Wait 1 min ⏸️",
    "Rewind 10s ⏪",
    "OMG 🔥",
    "Best scene 👌",
    "Awaaz sahi hai?",
  )

  fun addPhrase(current: List<String>, raw: String): List<String> {
    val clean = raw.replace("\n", " ").replace("|", " ").trim().take(MAX_PHRASE_LEN)
    if (clean.isEmpty()) return current
    if (current.any { it.equals(clean, ignoreCase = true) }) return current
    return (current + clean).take(MAX_PHRASES)
  }

  fun updatePhrase(current: List<String>, index: Int, raw: String): List<String> {
    if (index !in current.indices) return current
    val clean = raw.replace("\n", " ").replace("|", " ").trim().take(MAX_PHRASE_LEN)
    if (clean.isEmpty()) return current
    return current.toMutableList().also { it[index] = clean }
  }

  fun removePhrase(current: List<String>, index: Int): List<String> {
    if (index !in current.indices) return current
    return current.toMutableList().also { it.removeAt(index) }
  }

  fun encode(list: List<String>): String =
    list.take(MAX_PHRASES).joinToString("\n") { it.replace("\n", " ").trim().take(MAX_PHRASE_LEN) }

  fun decode(raw: String): List<String> {
    if (raw.isBlank()) return DEFAULTS
    val parsed = raw.lines().map { it.trim().take(MAX_PHRASE_LEN) }.filter { it.isNotEmpty() }.take(MAX_PHRASES)
    return if (parsed.isEmpty()) DEFAULTS else parsed
  }
}

/**
 * Zero-overhead Spoiler-Shield wire codec over existing E2E encrypted SyncEventType.CHAT packets.
 */
object SpoilerChatCodec {
  const val PREFIX = "[[SPOILER]]"

  fun wrap(text: String, isSpoiler: Boolean): String {
    val clean = text.trim()
    return if (isSpoiler && !clean.startsWith(PREFIX)) "$PREFIX$clean" else clean
  }

  fun isSpoiler(rawText: String): Boolean = rawText.startsWith(PREFIX)

  fun revealText(rawText: String): String =
    if (isSpoiler(rawText)) rawText.removePrefix(PREFIX).trimStart() else rawText

  fun decode(rawText: String): Pair<Boolean, String> =
    if (isSpoiler(rawText)) true to rawText.removePrefix(PREFIX).trimStart() else false to rawText
}
