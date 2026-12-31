package com.example.cinema

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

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

/**
 * 6 fun synced micro-sounds synthesized mathematically at runtime (0 KB bundled audio!).
 */
enum class CinemaSoundType(val label: String, val emoji: String) {
  APPLAUSE("Applause", "👏"),
  DRAMATIC("Dun-Dun", "🎻"),
  POPCORN("Pop!", "🍿"),
  RIMSHOT("Rimshot", "🥁"),
  GASP("Gasp!", "😱"),
  CHEER_HORN("Cheer!", "🎉"),
}

/**
 * Pure-JVM cooldown guard (3s) + mute toggle for the Cinema Soundboard.
 */
class SoundboardCooldownGuard(private val cooldownMs: Long = COOLDOWN_MS) {
  private var lastPlayedAtMs: Long = -cooldownMs

  fun canPlay(nowMs: Long, isMuted: Boolean): Boolean {
    if (isMuted) return false
    return (nowMs - lastPlayedAtMs) >= cooldownMs
  }

  fun markPlayed(nowMs: Long) {
    lastPlayedAtMs = nowMs
  }

  fun remainingCooldownSec(nowMs: Long): Int {
    val rem = cooldownMs - (nowMs - lastPlayedAtMs)
    return if (rem <= 0L) 0 else ((rem + 999L) / 1000L).toInt()
  }

  companion object {
    const val COOLDOWN_MS = 3_000L
  }
}

/**
 * 0 KB pure-Kotlin procedural PCM synthesizer played via AudioTrack on Dispatchers.Default.
 */
class CinemaSoundboardSynthesizer {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  @Volatile private var activeTrack: AudioTrack? = null

  fun play(type: CinemaSoundType, muted: Boolean) {
    if (muted) return
    scope.launch {
      val pcm = synthesize(type)
      playPcm(pcm)
    }
  }

  fun release() {
    val track = activeTrack
    activeTrack = null
    runCatching {
      track?.stop()
      track?.release()
    }
  }

  private fun playPcm(samples: ShortArray) {
    release()
    val byteCount = samples.size * 2
    val track = runCatching {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        )
        .setBufferSizeInBytes(byteCount.coerceAtLeast(AudioTrack.getMinBufferSize(
          SAMPLE_RATE,
          AudioFormat.CHANNEL_OUT_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
        )))
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()
    }.getOrNull() ?: return

    activeTrack = track
    try {
      track.write(samples, 0, samples.size)
      track.play()
      Thread.sleep((samples.size * 1000L / SAMPLE_RATE) + 120L)
    } catch (_: Throwable) {
    } finally {
      if (activeTrack === track) activeTrack = null
      runCatching {
        track.stop()
        track.release()
      }
    }
  }

  internal fun synthesize(type: CinemaSoundType): ShortArray = when (type) {
    CinemaSoundType.APPLAUSE -> {
      val n = (SAMPLE_RATE * 0.85).toInt()
      val out = ShortArray(n)
      val rng = Random(42)
      for (i in 0 until n) {
        val t = i.toDouble() / SAMPLE_RATE
        val burst = 0.5 + 0.5 * sin(2 * PI * 14.0 * t) * sin(2 * PI * 9.0 * t)
        val env = when {
          t < 0.08 -> t / 0.08
          t > 0.65 -> ((0.85 - t) / 0.20).coerceIn(0.0, 1.0)
          else -> 1.0
        }
        val noise = (rng.nextDouble() * 2.0 - 1.0) * burst * env * 0.36
        out[i] = (noise * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
      }
      out
    }
    CinemaSoundType.DRAMATIC -> {
      // Classic Dun-Dun-Dun!
      val n = (SAMPLE_RATE * 1.15).toInt()
      val out = ShortArray(n)
      val notes = listOf(Triple(0.0, 0.24, 196.0), Triple(0.28, 0.52, 185.0), Triple(0.56, 1.12, 146.83))
      for (i in 0 until n) {
        val t = i.toDouble() / SAMPLE_RATE
        var v = 0.0
        for ((s, e, freq) in notes) {
          if (t in s..e) {
            val lt = t - s
            val env = exp(-lt * 3.8)
            v += (sin(2 * PI * freq * t) + 0.45 * sin(2 * PI * freq * 2 * t) + 0.2 * sin(2 * PI * freq * 3 * t)) * env * 0.35
          }
        }
        out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
      }
      out
    }
    CinemaSoundType.POPCORN -> {
      val n = (SAMPLE_RATE * 0.32).toInt()
      val out = ShortArray(n)
      val pops = listOf(0.02, 0.11, 0.19)
      for (i in 0 until n) {
        val t = i.toDouble() / SAMPLE_RATE
        var v = 0.0
        for (p in pops) {
          val dt = t - p
          if (dt in 0.0..0.06) {
            val freq = 320.0 + (dt / 0.06) * 680.0
            v += sin(2 * PI * freq * dt) * exp(-dt * 55.0) * 0.55
          }
        }
        out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
      }
      out
    }
    CinemaSoundType.RIMSHOT -> {
      // Ba-dum-tss!
      val n = (SAMPLE_RATE * 0.72).toInt()
      val out = ShortArray(n)
      val rng = Random(7)
      for (i in 0 until n) {
        val t = i.toDouble() / SAMPLE_RATE
        var v = 0.0
        if (t in 0.0..0.13) v += sin(2 * PI * (180.0 - t * 600.0) * t) * exp(-t * 25.0) * 0.55
        if (t in 0.15..0.30) {
          val lt = t - 0.15
          v += sin(2 * PI * (135.0 - lt * 350.0) * lt) * exp(-lt * 20.0) * 0.6
        }
        if (t >= 0.32) {
          val lt = t - 0.32
          v += (rng.nextDouble() * 2.0 - 1.0) * exp(-lt * 9.5) * 0.38
        }
        out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
      }
      out
    }
    CinemaSoundType.GASP -> {
      val n = (SAMPLE_RATE * 0.45).toInt()
      val out = ShortArray(n)
      val rng = Random(99)
      for (i in 0 until n) {
        val t = i.toDouble() / SAMPLE_RATE
        val env = if (t < 0.12) t / 0.12 else exp(-(t - 0.12) * 8.0)
        val tone = sin(2 * PI * (500.0 + t * 900.0) * t) * 0.18
        val breath = (rng.nextDouble() * 2.0 - 1.0) * 0.25
        out[i] = ((tone + breath) * env * Short.MAX_VALUE).toInt()
          .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
      }
      out
    }
    CinemaSoundType.CHEER_HORN -> {
      val n = (SAMPLE_RATE * 0.65).toInt()
      val out = ShortArray(n)
      val freqs = listOf(440.0, 554.37, 659.25)
      for (i in 0 until n) {
        val t = i.toDouble() / SAMPLE_RATE
        val env = when {
          t < 0.05 -> t / 0.05
          t > 0.48 -> ((0.65 - t) / 0.17).coerceIn(0.0, 1.0)
          else -> 1.0
        }
        var v = 0.0
        for (f in freqs) {
          v += sin(2 * PI * f * t) + 0.25 * sin(2 * PI * f * 2 * t)
        }
        out[i] = (v * 0.17 * env * Short.MAX_VALUE).toInt()
          .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
      }
      out
    }
  }

  companion object {
    const val SAMPLE_RATE = 22_050
  }
}
