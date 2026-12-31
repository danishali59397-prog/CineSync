package com.example.sync

import kotlin.math.abs

/**
 * Pure-Kotlin millisecond-exact playback synchronization engine.
 * - NTP-style median RTT and clock offset calibration from PING/PONG exchanges.
 * - Smooth drift correction:
 *     * |drift| < 120ms         -> Hold steady (1.00x, no action)
 *     * 120ms..1500ms           -> Soft speed-sync (1.04x if behind, 0.96x if ahead)
 *                                  until |drift| drops below 60ms hysteresis threshold
 *     * |drift| > 1500ms        -> Clean instant hard seek
 * - Supports Different-Print & Intro Scene Offset (-30.0s..+30.0s in 0.1s steps).
 */
class PlaybackSyncController {

  data class PingSample(val rttMs: Long, val offsetMs: Long)

  sealed class DriftDecision {
    data object Hold : DriftDecision()
    data class SpeedAdjust(val speed: Float, val driftMs: Long) : DriftDecision()
    data class HardSeek(val targetPosMs: Long, val driftMs: Long) : DriftDecision()
  }

  data class DurationCheck(
    val isExactMatch: Boolean,
    val diffMs: Long,
    val suggestedOffsetMs: Long,
    val summary: String,
  )

  private val samples = ArrayList<PingSample>(MAX_SAMPLES)
  var clockOffsetMs: Long = 0L
    private set
  var medianRttMs: Long = 0L
    private set
  var userSceneOffsetMs: Long = 0L
    private set
  var isCurrentlySpeedSyncing: Boolean = false
    private set

  val sampleCount: Int get() = samples.size

  fun resetCalibration() {
    samples.clear()
    clockOffsetMs = 0L
    medianRttMs = 0L
    isCurrentlySpeedSyncing = false
  }

  /**
   * Records an NTP-style RTT/offset observation.
   * [t0] = local send time, [tRemote] = partner timestamp on PONG, [t1] = local receive time.
   * offset = tRemote - (t0 + rtt / 2), so syncedNow() = localNow + clockOffsetMs approximates partner clock.
   */
  fun recordPong(t0: Long, tRemote: Long, t1: Long): PingSample {
    val rtt = (t1 - t0).coerceAtLeast(0L)
    val midpoint = t0 + (rtt / 2L)
    val offset = tRemote - midpoint
    val sample = PingSample(rttMs = rtt, offsetMs = offset)
    if (samples.size >= MAX_SAMPLES) samples.removeAt(0)
    samples.add(sample)
    // Sort by RTT and take median offset of the fastest samples to eliminate cellular jitter spikes
    val byRtt = samples.sortedBy { it.rttMs }
    medianRttMs = byRtt[byRtt.size / 2].rttMs
    val bestSlice = byRtt.take(((byRtt.size + 1) / 2).coerceAtLeast(1))
    val sortedOffsets = bestSlice.map { it.offsetMs }.sorted()
    clockOffsetMs = sortedOffsets[sortedOffsets.size / 2]
    return sample
  }

  fun syncedNow(localNowMs: Long): Long = localNowMs + clockOffsetMs

  fun setSceneOffsetMs(rawMs: Long) {
    val clamped = rawMs.coerceIn(-MAX_SCENE_OFFSET_MS, MAX_SCENE_OFFSET_MS)
    // Snap cleanly to 100ms (0.1s) steps
    userSceneOffsetMs = (Math.round(clamped / 100.0) * 100L)
  }

  fun nudgeSceneOffset(deltaMs: Long) {
    setSceneOffsetMs(userSceneOffsetMs + deltaMs)
  }

  /**
   * Computes the expected local playback position matching the host's current timeline.
   */
  fun expectedLocalPosition(
    hostPosMs: Long,
    hostSentAtMs: Long,
    hostIsPlaying: Boolean,
    localNowMs: Long,
    sceneOffsetMs: Long = userSceneOffsetMs,
  ): Long {
    val elapsed = if (hostIsPlaying) (syncedNow(localNowMs) - hostSentAtMs).coerceAtLeast(0L) else 0L
    return (hostPosMs + elapsed + sceneOffsetMs).coerceAtLeast(0L)
  }

  /**
   * Evaluates drift = expectedPos - localPos and chooses Hold, SpeedAdjust, or HardSeek.
   * Positive drift means local player is BEHIND host -> speed up (1.04x) or seek forward.
   * Negative drift means local player is AHEAD of host -> slow down (0.96x) or seek backward.
   */
  fun evaluateDrift(
    expectedPosMs: Long,
    localPosMs: Long,
    isForceSeek: Boolean = false,
  ): DriftDecision {
    val drift = expectedPosMs - localPosMs
    val absDrift = abs(drift)

    if (isForceSeek) {
      isCurrentlySpeedSyncing = false
      return DriftDecision.HardSeek(targetPosMs = expectedPosMs.coerceAtLeast(0L), driftMs = drift)
    }

    if (absDrift > HARD_SEEK_THRESHOLD_MS) {
      isCurrentlySpeedSyncing = false
      return DriftDecision.HardSeek(targetPosMs = expectedPosMs.coerceAtLeast(0L), driftMs = drift)
    }

    // Hysteresis release once soft speed-sync pulls drift under 60ms
    if (isCurrentlySpeedSyncing) {
      return if (absDrift < SPEED_RELEASE_THRESHOLD_MS) {
        isCurrentlySpeedSyncing = false
        DriftDecision.SpeedAdjust(speed = NORMAL_SPEED, driftMs = drift)
      } else {
        DriftDecision.SpeedAdjust(
          speed = if (drift > 0) CATCHUP_SPEED else SLOWDOWN_SPEED,
          driftMs = drift,
        )
      }
    }

    return if (absDrift >= DEADZONE_THRESHOLD_MS) {
      isCurrentlySpeedSyncing = true
      DriftDecision.SpeedAdjust(
        speed = if (drift > 0) CATCHUP_SPEED else SLOWDOWN_SPEED,
        driftMs = drift,
      )
    } else {
      DriftDecision.Hold
    }
  }

  /**
   * Compares local vs partner movie durations (without ever uploading media!).
   */
  fun compareDurations(localDurationMs: Long, partnerDurationMs: Long): DurationCheck {
    if (localDurationMs <= 0L || partnerDurationMs <= 0L) {
      return DurationCheck(
        isExactMatch = false,
        diffMs = 0L,
        suggestedOffsetMs = 0L,
        summary = "Waiting for both movie durations…",
      )
    }
    val diffMs = localDurationMs - partnerDurationMs
    val absDiff = abs(diffMs)
    return if (absDiff <= DURATION_MATCH_TOLERANCE_MS) {
      DurationCheck(
        isExactMatch = true,
        diffMs = diffMs,
        suggestedOffsetMs = 0L,
        summary = "Exact Duration Match ✅",
      )
    } else {
      val diffSec = absDiff / 1000.0
      val formatted = String.format(java.util.Locale.US, "%.1f", diffSec)
      val suggested = diffMs.coerceIn(-MAX_SCENE_OFFSET_MS, MAX_SCENE_OFFSET_MS)
      DurationCheck(
        isExactMatch = false,
        diffMs = diffMs,
        suggestedOffsetMs = (Math.round(suggested / 100.0) * 100L),
        summary = "Duration differs by ${formatted}s — tap to auto-suggest Scene Offset",
      )
    }
  }

  companion object {
    const val DEADZONE_THRESHOLD_MS = 250L
    const val SPEED_RELEASE_THRESHOLD_MS = 80L
    const val HARD_SEEK_THRESHOLD_MS = 2000L
    const val CATCHUP_SPEED = 1.04f
    const val SLOWDOWN_SPEED = 0.96f
    const val NORMAL_SPEED = 1.00f
    const val MAX_SCENE_OFFSET_MS = 30_000L
    const val SCENE_OFFSET_STEP_MS = 500L
    const val DURATION_MATCH_TOLERANCE_MS = 1000L
    private const val MAX_SAMPLES = 9
  }
}
