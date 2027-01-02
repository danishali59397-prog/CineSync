package com.example.cinema

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Immutable

enum class PartnerPresence(val label: String, val emoji: String) {
  WATCHING("Watching", "🎬"),
  TYPING("Typing…", "✍️"),
  SPEAKING("Speaking", "🎙️"),
  IN_PIP("In PiP", "📱"),
}

@Immutable
data class IntermissionState(
  val active: Boolean = false,
  val durationSec: Int = 300,
  val remainingSec: Int = 300,
  val startedBy: String = "",
  val selfReady: Boolean = false,
  val partnerReady: Boolean = false,
) {
  val bothReady: Boolean get() = selfReady && partnerReady
}

@Immutable
data class LivePoll(
  val id: String,
  val question: String,
  val optionA: String,
  val optionB: String,
  val createdBy: String,
  val myVote: Int = -1, // -1 none, 0 optionA, 1 optionB
  val partnerVote: Int = -1,
  val expiresAtMs: Long = 0L,
) {
  val votesA: Int get() = (if (myVote == 0) 1 else 0) + (if (partnerVote == 0) 1 else 0)
  val votesB: Int get() = (if (myVote == 1) 1 else 0) + (if (partnerVote == 1) 1 else 0)
  val totalVotes: Int get() = votesA + votesB
}

/**
 * Pure-Kotlin state machine for Intermission Timer, Mini-Polls, and Polite Nudge cooldown.
 */
object MovieNightFunEngine {
  const val NUDGE_COOLDOWN_MS = 15_000L
  const val POLL_LIFETIME_MS = 15_000L
  val INTERMISSION_PRESETS_MIN = listOf(2, 5, 10)

  fun startIntermission(durationMinutes: Int, startedBy: String): IntermissionState {
    val safeSec = durationMinutes.coerceIn(1, 30) * 60
    return IntermissionState(
      active = true,
      durationSec = safeSec,
      remainingSec = safeSec,
      startedBy = startedBy,
      selfReady = false,
      partnerReady = false,
    )
  }

  fun tickIntermission(state: IntermissionState): IntermissionState {
    if (!state.active) return state
    val nextRem = (state.remainingSec - 1).coerceAtLeast(0)
    return state.copy(remainingSec = nextRem, active = nextRem > 0)
  }

  fun markReady(state: IntermissionState, isSelf: Boolean, ready: Boolean = true): IntermissionState {
    if (!state.active) return state
    val updated = if (isSelf) state.copy(selfReady = ready) else state.copy(partnerReady = ready)
    return if (updated.bothReady) updated.copy(active = false, remainingSec = 0) else updated
  }

  fun formatCountdown(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return String.format(java.util.Locale.US, "%02d:%02d", m, s)
  }

  fun applyPollVote(poll: LivePoll, isSelf: Boolean, optionIndex: Int): LivePoll {
    if (optionIndex !in 0..1) return poll
    return if (isSelf) poll.copy(myVote = optionIndex) else poll.copy(partnerVote = optionIndex)
  }

  fun canSendNudge(lastNudgeSentMs: Long, nowMs: Long): Boolean =
    lastNudgeSentMs <= 0L || (nowMs - lastNudgeSentMs) >= NUDGE_COOLDOWN_MS

  fun nudgeRemainingCooldownSec(lastNudgeSentMs: Long, nowMs: Long): Int {
    if (canSendNudge(lastNudgeSentMs, nowMs)) return 0
    return (((NUDGE_COOLDOWN_MS - (nowMs - lastNudgeSentMs)) + 999L) / 1000L).toInt()
  }

  fun encodePollPayload(poll: LivePoll): String =
    listOf(
      poll.id.replace("|", ""),
      poll.question.replace("|", " ").take(80),
      poll.optionA.replace("|", " ").take(30),
      poll.optionB.replace("|", " ").take(30),
    ).joinToString("|")

  fun decodePollPayload(raw: String, createdBy: String, nowMs: Long): LivePoll? {
    val p = raw.split('|')
    if (p.size < 4 || p[0].isBlank() || p[1].isBlank()) return null
    return LivePoll(
      id = p[0],
      question = p[1],
      optionA = p[2].ifBlank { "Yes" },
      optionB = p[3].ifBlank { "No" },
      createdBy = createdBy,
      expiresAtMs = nowMs + POLL_LIFETIME_MS,
    )
  }
}

/**
 * Lightweight optional tactile haptics for reactions, nudges, and 3-2-1 countdown ticks.
 */
object CinemaHaptics {
  fun pulseSoft(context: Context, enabled: Boolean) {
    if (!enabled) return
    pulseInternal(context, durationMs = 28L, amplitude = 85)
  }

  fun pulseNudge(context: Context, enabled: Boolean) {
    if (!enabled) return
    pulseInternal(context, durationMs = 65L, amplitude = 150)
  }

  fun pulseFxImpact(context: Context, enabled: Boolean) {
    if (!enabled) return
    pulseInternal(context, durationMs = 60L, amplitude = 180)
  }

  /** Double micro-haptic tap (`[0, 50, 70, 50]ms`) for the 👀 Partner Scene Nudge. */
  fun pulseSceneNudge(context: Context, enabled: Boolean) {
    if (!enabled) return
    try {
      val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      } ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createWaveform(SceneNudgeGuard.HAPTIC_PATTERN_MS, -1))
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(SceneNudgeGuard.HAPTIC_PATTERN_MS, -1)
      }
    } catch (_: Throwable) {
    }
  }

  /** Crisp 40ms micro-haptic pulse for 🍅 Tomato Splat impact. */
  fun pulseTomatoSplat(context: Context, enabled: Boolean) {
    if (!enabled) return
    pulseInternal(context, durationMs = LiveCanvasRules.TOMATO_SPLAT_HAPTIC_MS, amplitude = 165)
  }

  /** Double heartbeat haptic (`[0, 45, 65, 45]ms`) when a 💋/❤️ stamp is caught. */
  fun pulseHeartCatch(context: Context, enabled: Boolean) {
    if (!enabled) return
    try {
      val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      } ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createWaveform(LiveCanvasRules.HEART_CATCH_HAPTIC_MS, -1))
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(LiveCanvasRules.HEART_CATCH_HAPTIC_MS, -1)
      }
    } catch (_: Throwable) {
    }
  }

  private fun pulseInternal(context: Context, durationMs: Long, amplitude: Int) {
    try {
      val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      } ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(durationMs)
      }
    } catch (_: Throwable) {
    }
  }
}
