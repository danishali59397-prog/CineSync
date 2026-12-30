package com.example.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pure-Kotlin payload guard and audio-ducking state machine for Encrypted Push-to-Talk Voice Notes.
 * Kept Android-free so unit tests verify bounds and ducking transitions directly on JVM.
 */
object VoiceNoteRules {
  const val MAX_DURATION_MS = 10_000L
  const val MAX_RAW_AUDIO_BYTES = 35 * 1024 // Strictly <= 35KB raw MPEG-4/AAC
  const val MAX_ENCRYPTED_CHARS = 52 * 1024 // Base64(IV + 35KB + GCM tag) <= ~48KB
  const val SAMPLE_RATE_HZ = 16_000
  const val BIT_RATE_BPS = 24_000

  const val NORMAL_MOVIE_VOLUME = 1.0f
  const val DUCKED_MOVIE_VOLUME = 0.25f

  enum class DuckState {
    NORMAL,
    DUCKING,
    DUCKED,
    RESTORING,
  }

  fun isRawPayloadAllowed(byteCount: Int): Boolean = byteCount in 1..MAX_RAW_AUDIO_BYTES

  fun isEncryptedPayloadAllowed(base64Length: Int): Boolean =
    base64Length in 24..MAX_ENCRYPTED_CHARS

  fun targetVolumeFor(state: DuckState): Float = when (state) {
    DuckState.DUCKING, DuckState.DUCKED -> DUCKED_MOVIE_VOLUME
    DuckState.NORMAL, DuckState.RESTORING -> NORMAL_MOVIE_VOLUME
  }

  fun computeVolumeRamp(from: Float, to: Float, steps: Int = 6): List<Float> {
    if (steps <= 1) return listOf(to.coerceIn(0f, 1f))
    return (1..steps).map { idx ->
      val frac = idx.toFloat() / steps.toFloat()
      (from + (to - from) * frac).coerceIn(0f, 1f)
    }
  }
}

/**
 * Lightweight native Android Push-to-Talk Voice Note engine (zero WebRTC bloat).
 * Records MPEG-4 / AAC_LC mono at 16kHz / 24kbps (max 10s, capped <= 35KB raw).
 * Decrypts incoming notes strictly inside private cacheDir/voice_notes/, ducks movie volume
 * smoothly to 0.25f, restores to 1.0f on completion, and deletes temp files immediately.
 */
class VoiceNoteSyncEngine(
  private val context: Context,
  private val scope: CoroutineScope,
  private val onApplyMovieVolume: (Float) -> Unit,
  private val onDuckStateChanged: (VoiceNoteRules.DuckState) -> Unit,
  private val onPlaybackFinished: () -> Unit = {},
) {
  private var recorder: MediaRecorder? = null
  private var activeRecordFile: File? = null
  private var mediaPlayer: MediaPlayer? = null
  private var activePlayFile: File? = null
  private var rampJob: Job? = null
  private var isRecording = false

  private val voiceCacheDir: File
    get() = File(context.cacheDir, "voice_notes").apply { mkdirs() }

  fun startRecording(): Boolean {
    stopRecordingAndDiscard()
    return try {
      val outFile = File(voiceCacheDir, "rec_${System.currentTimeMillis()}.m4a")
      val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
      rec.apply {
        setAudioSource(MediaRecorder.AudioSource.MIC)
        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setAudioChannels(1)
        setAudioSamplingRate(VoiceNoteRules.SAMPLE_RATE_HZ)
        setAudioEncodingBitRate(VoiceNoteRules.BIT_RATE_BPS)
        setMaxDuration(VoiceNoteRules.MAX_DURATION_MS.toInt())
        setMaxFileSize(VoiceNoteRules.MAX_RAW_AUDIO_BYTES.toLong())
        setOutputFile(outFile.absolutePath)
        prepare()
        start()
      }
      recorder = rec
      activeRecordFile = outFile
      isRecording = true
      true
    } catch (t: Throwable) {
      Log.w(TAG, "Voice recording failed to start: ${t.message}")
      stopRecordingAndDiscard()
      false
    }
  }

  /**
   * Stops recording, returns validated raw MPEG-4/AAC bytes (<= 35KB), and deletes temp file.
   */
  suspend fun stopRecordingAndReadBytes(): ByteArray? = withContext(Dispatchers.IO) {
    if (!isRecording) return@withContext null
    val rec = recorder
    val file = activeRecordFile
    recorder = null
    activeRecordFile = null
    isRecording = false
    try {
      rec?.stop()
    } catch (_: Throwable) {
    } finally {
      try {
        rec?.release()
      } catch (_: Throwable) {
      }
    }
    if (file == null || !file.exists()) return@withContext null
    try {
      val bytes = file.readBytes()
      if (!VoiceNoteRules.isRawPayloadAllowed(bytes.size)) {
        Log.w(TAG, "Voice clip rejected by size guard: ${bytes.size} bytes")
        null
      } else {
        bytes
      }
    } catch (_: Throwable) {
      null
    } finally {
      safeDelete(file)
    }
  }

  fun stopRecordingAndDiscard() {
    val rec = recorder
    val file = activeRecordFile
    recorder = null
    activeRecordFile = null
    isRecording = false
    try {
      if (rec != null) {
        try {
          rec.stop()
        } catch (_: Throwable) {
        }
        rec.release()
      }
    } catch (_: Throwable) {
    }
    safeDelete(file)
  }

  fun playDecryptedVoiceNote(audioBytes: ByteArray) {
    if (!VoiceNoteRules.isRawPayloadAllowed(audioBytes.size)) return
    stopVoicePlayback()
    scope.launch(Dispatchers.IO) {
      val file = File(voiceCacheDir, "in_${System.nanoTime()}.m4a")
      try {
        // Confine strictly inside voiceCacheDir
        val canonicalDir = voiceCacheDir.canonicalPath + File.separator
        if (!file.canonicalPath.startsWith(canonicalDir)) return@launch
        file.writeBytes(audioBytes)
        activePlayFile = file
        withContext(Dispatchers.Main) {
          startDuckingAndPlay(file)
        }
      } catch (t: Throwable) {
        Log.w(TAG, "Failed to write incoming voice note: ${t.message}")
        safeDelete(file)
      }
    }
  }

  private fun startDuckingAndPlay(file: File) {
    animateMovieVolume(
      from = VoiceNoteRules.NORMAL_MOVIE_VOLUME,
      to = VoiceNoteRules.DUCKED_MOVIE_VOLUME,
      transitionState = VoiceNoteRules.DuckState.DUCKING,
      finalState = VoiceNoteRules.DuckState.DUCKED,
    )
    try {
      val mp = MediaPlayer().apply {
        setDataSource(file.absolutePath)
        setVolume(1.0f, 1.0f)
        setOnCompletionListener {
          finishVoicePlayback()
        }
        setOnErrorListener { _, _, _ ->
          finishVoicePlayback()
          true
        }
        prepare()
        start()
      }
      mediaPlayer = mp
    } catch (t: Throwable) {
      Log.w(TAG, "Voice clip playback error: ${t.message}")
      finishVoicePlayback()
    }
  }

  private fun finishVoicePlayback() {
    releaseMediaPlayerOnly()
    safeDelete(activePlayFile)
    activePlayFile = null
    animateMovieVolume(
      from = VoiceNoteRules.DUCKED_MOVIE_VOLUME,
      to = VoiceNoteRules.NORMAL_MOVIE_VOLUME,
      transitionState = VoiceNoteRules.DuckState.RESTORING,
      finalState = VoiceNoteRules.DuckState.NORMAL,
    )
    onPlaybackFinished()
  }

  fun stopVoicePlayback() {
    releaseMediaPlayerOnly()
    safeDelete(activePlayFile)
    activePlayFile = null
    rampJob?.cancel()
    onDuckStateChanged(VoiceNoteRules.DuckState.NORMAL)
    onApplyMovieVolume(VoiceNoteRules.NORMAL_MOVIE_VOLUME)
  }

  fun releaseAll() {
    stopRecordingAndDiscard()
    stopVoicePlayback()
    // Clean any orphaned temp clips in private voice cache
    try {
      voiceCacheDir.listFiles()?.forEach { safeDelete(it) }
    } catch (_: Throwable) {
    }
  }

  private fun releaseMediaPlayerOnly() {
    val mp = mediaPlayer
    mediaPlayer = null
    if (mp != null) {
      try {
        if (mp.isPlaying) mp.stop()
      } catch (_: Throwable) {
      }
      try {
        mp.release()
      } catch (_: Throwable) {
      }
    }
  }

  private fun animateMovieVolume(
    from: Float,
    to: Float,
    transitionState: VoiceNoteRules.DuckState,
    finalState: VoiceNoteRules.DuckState,
  ) {
    rampJob?.cancel()
    rampJob = scope.launch(Dispatchers.Main) {
      onDuckStateChanged(transitionState)
      val steps = VoiceNoteRules.computeVolumeRamp(from, to, steps = 6)
      for (vol in steps) {
        onApplyMovieVolume(vol)
        delay(35L)
      }
      onDuckStateChanged(finalState)
    }
  }

  private fun safeDelete(file: File?) {
    if (file != null) {
      runCatching {
        if (file.exists()) file.delete()
      }
    }
  }

  companion object {
    private const val TAG = "VoiceNoteSyncEngine"
  }
}
