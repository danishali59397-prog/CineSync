package com.example.audio

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import androidx.compose.runtime.Immutable

enum class CinemaAudioPreset(val label: String, val subtitle: String) {
  ORIGINAL("Original", "Balanced untouched sound"),
  DIALOGUE("Dialogue Clarity", "Boost voices & whispers"),
  CINEMA_BASS("Cinema Bass", "Rich theater low-end"),
  NIGHT_MODE("Night Mode", "Gentle loudness for low speakers"),
}

enum class SubtitleColorChoice(val label: String, val argb: Int) {
  WHITE("White", 0xFFFFFFFF.toInt()),
  WARM_YELLOW("Warm Yellow", 0xFFFFE082.toInt()),
  CYAN("Cyan", 0xFF67E8F9.toInt()),
}

@Immutable
data class CinemaSubtitleStyle(
  val enabled: Boolean = true,
  val sizeSp: Float = 18f,
  val colorChoice: SubtitleColorChoice = SubtitleColorChoice.WHITE,
  val bgOpacity: Float = 0.0f, // 0f..0.85f
  val bottomMarginFraction: Float = 0.07f, // 0.02f..0.20f
  val delayMs: Long = 0L, // -5000..+5000 in 100ms steps
  val externalUri: String = "",
  val externalName: String = "",
)

/**
 * Zero-CPU hardware audio enhancer lazily attached to ExoPlayer's audioSessionId.
 * All native calls are wrapped in try/catch (Throwable) so budget devices with quirks never crash.
 */
class CinemaAudioFxController {
  private var attachedSessionId: Int = 0
  private var loudnessEnhancer: LoudnessEnhancer? = null
  private var equalizer: Equalizer? = null
  private var currentPreset: CinemaAudioPreset = CinemaAudioPreset.ORIGINAL

  fun applyPreset(audioSessionId: Int, preset: CinemaAudioPreset): Boolean {
    currentPreset = preset
    if (preset == CinemaAudioPreset.ORIGINAL) {
      disableEffectsSafely()
      return true
    }
    if (audioSessionId <= 0) return false
    if (audioSessionId != attachedSessionId) {
      release()
      attachedSessionId = audioSessionId
    }
    return try {
      val le = loudnessEnhancer ?: LoudnessEnhancer(audioSessionId).also { loudnessEnhancer = it }
      val eq = equalizer ?: runCatching { Equalizer(0, audioSessionId) }.getOrNull()?.also { equalizer = it }

      when (preset) {
        CinemaAudioPreset.ORIGINAL -> Unit
        CinemaAudioPreset.DIALOGUE -> {
          le.setTargetGain(350) // +3.5 dB subtle vocal clarity
          le.enabled = true
          applyEqProfile(eq, lowMb = -200, midMb = 450, highMb = 200)
        }
        CinemaAudioPreset.CINEMA_BASS -> {
          le.setTargetGain(150)
          le.enabled = true
          applyEqProfile(eq, lowMb = 550, midMb = 0, highMb = 150)
        }
        CinemaAudioPreset.NIGHT_MODE -> {
          le.setTargetGain(650) // +6.5 dB lift so quiet voices stay clear at low speaker volume
          le.enabled = true
          applyEqProfile(eq, lowMb = -400, midMb = 500, highMb = 100)
        }
      }
      true
    } catch (t: Throwable) {
      Log.w(TAG, "AudioFx unavailable on this device: ${t.message}")
      release()
      false
    }
  }

  private fun applyEqProfile(eq: Equalizer?, lowMb: Int, midMb: Int, highMb: Int) {
    if (eq == null) return
    try {
      val numBands = eq.numberOfBands.toInt()
      if (numBands <= 0) return
      val range = eq.bandLevelRange
      val minLevel = range[0].toInt()
      val maxLevel = range[1].toInt()
      for (band in 0 until numBands) {
        val ratio = if (numBands == 1) 0.5f else band.toFloat() / (numBands - 1).toFloat()
        val desired = when {
          ratio < 0.30f -> lowMb
          ratio < 0.72f -> midMb
          else -> highMb
        }
        val clamped = desired.coerceIn(minLevel, maxLevel).toShort()
        eq.setBandLevel(band.toShort(), clamped)
      }
      eq.enabled = true
    } catch (_: Throwable) {
    }
  }

  private fun disableEffectsSafely() {
    runCatching { loudnessEnhancer?.enabled = false }
    runCatching { equalizer?.enabled = false }
  }

  fun release() {
    runCatching { loudnessEnhancer?.release() }
    loudnessEnhancer = null
    runCatching { equalizer?.release() }
    equalizer = null
    attachedSessionId = 0
  }

  companion object {
    private const val TAG = "CinemaAudioFx"
  }
}
