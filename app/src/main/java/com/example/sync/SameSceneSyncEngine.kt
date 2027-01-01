package com.example.sync

import kotlin.math.abs

/**
 * Pure-JVM host-authoritative same-scene sync engine shared across
 * YouTube WebView, ExoPlayer, and WEB_PAGE streams.
 *
 * Contract:
 * - Host emits `SYNC_HEARTBEAT` every 2000ms while playing (`retained = false`).
 * - Clock offset is calibrated via `SYNC_PING`/`SYNC_PONG` RTT/2 midpoint estimator
 *   on join and every 30s.
 * - Drift thresholds:
 *     * `abs(driftMs) <= 800ms`          -> Hold (1.0f, zero stutter)
 *     * `800ms < abs(driftMs) <= 3000ms` -> Soft catch-up (1.08f behind / 0.92f ahead,
 *                                           releasing to 1.0f once within 400ms; or
 *                                           gentle seek after cooldown when smooth rate is unavailable)
 *     * `abs(driftMs) > 3000ms`          -> Immediate hard seek (with 1500ms anti-loop cooldown)
 * - Strictly rejects out-of-order packets (`seq <= lastSeq` per sender).
 * - Includes a 6000ms buffering barrier safety timeout.
 */
class SameSceneSyncEngine {

  data class ClockSample(val rttMs: Long, val offsetMs: Long)

  sealed class SyncDecision {
    data object Hold : SyncDecision()
    data class SoftRate(val rate: Float, val driftMs: Long) : SyncDecision()
    data class HardSeek(val targetPosMs: Long, val driftMs: Long) : SyncDecision()
  }

  private val clockSamples = ArrayList<ClockSample>(MAX_CLOCK_SAMPLES)
  private val lastSeqBySender = HashMap<String, Long>()

  @Volatile var clockOffsetMs: Long = 0L
    private set
  @Volatile var medianRttMs: Long = 0L
    private set
  @Volatile var isSoftSyncing: Boolean = false
    private set
  @Volatile var lastHardSeekAtMs: Long = 0L
    private set
  @Volatile var partnerBufferingActive: Boolean = false
    private set
  @Volatile var partnerBufferingStartedAtMs: Long = 0L
    private set
  @Volatile var partnerBufferingPosMs: Long = 0L
    private set

  fun reset() {
    clockSamples.clear()
    lastSeqBySender.clear()
    clockOffsetMs = 0L
    medianRttMs = 0L
    isSoftSyncing = false
    lastHardSeekAtMs = 0L
    clearBufferingBarrier()
  }

  /**
   * NTP-style RTT/2 clock-offset calibration from a `SYNC_PING`/`SYNC_PONG` pair.
   * `t0` = local ping send time, `tRemote` = remote pong timestamp, `t1` = local pong receive time.
   * `offset = tRemote - (t0 + rtt / 2)` so `(localNow + clockOffsetMs)` estimates the remote clock.
   */
  @Synchronized
  fun recordPong(t0: Long, tRemote: Long, t1: Long): ClockSample {
    val rtt = (t1 - t0).coerceAtLeast(0L)
    val midpoint = t0 + (rtt / 2L)
    val offset = tRemote - midpoint
    val sample = ClockSample(rttMs = rtt, offsetMs = offset)
    if (clockSamples.size >= MAX_CLOCK_SAMPLES) clockSamples.removeAt(0)
    clockSamples.add(sample)
    // Prefer the fastest half of samples to filter cellular jitter spikes
    val byRtt = clockSamples.sortedBy { it.rttMs }
    medianRttMs = byRtt[byRtt.size / 2].rttMs
    val fastest = byRtt.take(((byRtt.size + 1) / 2).coerceAtLeast(1))
    val sortedOffsets = fastest.map { it.offsetMs }.sorted()
    clockOffsetMs = sortedOffsets[sortedOffsets.size / 2]
    return sample
  }

  /**
   * Computes the true target host playback position using the exact formula:
   * `expectedHostPosMs = hostPosMs + ((nowMs + clockOffsetMs) - sentAtMs)` when playing.
   */
  fun expectedHostPosMs(
    hostPosMs: Long,
    sentAtMs: Long,
    isPlaying: Boolean,
    nowMs: Long,
    clockOffsetOverrideMs: Long = clockOffsetMs,
    sceneOffsetMs: Long = 0L,
  ): Long = Companion.expectedHostPosMs(
    hostPosMs = hostPosMs,
    sentAtMs = sentAtMs,
    isPlaying = isPlaying,
    nowMs = nowMs,
    clockOffsetMs = clockOffsetOverrideMs,
    sceneOffsetMs = sceneOffsetMs,
  )

  /**
   * Rejects duplicate or out-of-order packets where `seq <= lastSeq` for the given sender.
   * Packets with `seq <= 0` are accepted only when no sequenced packet has been recorded yet.
   */
  @Synchronized
  fun acceptPacketSeq(senderId: String, seq: Long): Boolean {
    val key = senderId.ifBlank { "__unknown__" }
    if (seq <= 0L) {
      return (lastSeqBySender[key] ?: 0L) == 0L
    }
    val prev = lastSeqBySender[key] ?: 0L
    if (seq <= prev) return false
    lastSeqBySender[key] = seq
    return true
  }

  @Synchronized
  fun markSeekExecuted(nowMs: Long) {
    lastHardSeekAtMs = nowMs
    isSoftSyncing = false
  }

  /**
   * Evaluates drift = expectedHostPosMs - localPositionMs and returns the exact correction action.
   * Never ignores large drifts (`> 3000ms`, including `32000ms` like 8:17 vs 7:45!).
   */
  fun evaluateDrift(
    expectedHostPosMs: Long,
    localPositionMs: Long,
    nowMs: Long,
    isPlaying: Boolean = true,
    isBuffering: Boolean = false,
    supportsSmoothRate: Boolean = true,
  ): SyncDecision {
    if (!isPlaying || isBuffering) {
      return SyncDecision.Hold
    }
    val target = expectedHostPosMs.coerceAtLeast(0L)
    val drift = target - localPositionMs.coerceAtLeast(0L)
    val absDrift = abs(drift)
    val cooldownOk = lastHardSeekAtMs <= 0L || (nowMs - lastHardSeekAtMs) >= SEEK_COOLDOWN_MS

    // > 3000ms: HARD IMMEDIATE SEEK (respecting 1500ms anti-loop cooldown)
    if (absDrift > HARD_SEEK_THRESHOLD_MS) {
      return if (cooldownOk) {
        lastHardSeekAtMs = nowMs
        isSoftSyncing = false
        SyncDecision.HardSeek(targetPosMs = target, driftMs = drift)
      } else {
        SyncDecision.Hold
      }
    }

    // Release active soft-sync back to 1.0f once drift shrinks within 400ms
    if (isSoftSyncing && absDrift <= SOFT_SYNC_RELEASE_MS) {
      isSoftSyncing = false
      return SyncDecision.SoftRate(rate = NORMAL_RATE, driftMs = drift)
    }

    // 800ms < |drift| <= 3000ms: soft catch-up (1.08f behind / 0.92f ahead) or gentle seek
    if (absDrift > STEADY_DEADZONE_MS || isSoftSyncing) {
      return if (supportsSmoothRate) {
        isSoftSyncing = true
        val rate = if (drift > 0L) SOFT_CATCH_UP_RATE else SOFT_SLOW_DOWN_RATE
        SyncDecision.SoftRate(rate = rate, driftMs = drift)
      } else if (cooldownOk) {
        lastHardSeekAtMs = nowMs
        isSoftSyncing = false
        SyncDecision.HardSeek(targetPosMs = target, driftMs = drift)
      } else {
        SyncDecision.Hold
      }
    }

    // <= 800ms: In sync — steady 1.0f (zero stutter)
    return SyncDecision.Hold
  }

  fun onPartnerBuffering(posMs: Long, nowMs: Long) {
    partnerBufferingActive = true
    partnerBufferingPosMs = posMs.coerceAtLeast(0L)
    partnerBufferingStartedAtMs = nowMs
  }

  fun clearBufferingBarrier() {
    partnerBufferingActive = false
    partnerBufferingStartedAtMs = 0L
    partnerBufferingPosMs = 0L
  }

  fun isBarrierExpired(nowMs: Long): Boolean {
    if (!partnerBufferingActive || partnerBufferingStartedAtMs <= 0L) return false
    return (nowMs - partnerBufferingStartedAtMs) >= BUFFER_BARRIER_TIMEOUT_MS
  }

  companion object {
    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val FOLLOWER_TICK_MS = 1_500L
    const val PING_INTERVAL_MS = 30_000L
    const val STEADY_DEADZONE_MS = 800L
    const val SOFT_SYNC_RELEASE_MS = 400L
    const val HARD_SEEK_THRESHOLD_MS = 3_000L
    const val SEEK_COOLDOWN_MS = 1_500L
    const val REMOTE_SEEK_ECHO_IGNORE_MS = 1_500L
    const val BUFFER_BARRIER_TIMEOUT_MS = 6_000L
    const val SOFT_CATCH_UP_RATE = 1.08f
    const val SOFT_SLOW_DOWN_RATE = 0.92f
    const val NORMAL_RATE = 1.0f
    private const val MAX_CLOCK_SAMPLES = 7

    /**
     * Computes `expectedHostPosMs = hostPosMs + ((nowMs + clockOffsetMs) - sentAtMs)`
     * when `isPlaying == true`, clamped safely to `>= 0`.
     */
    fun expectedHostPosMs(
      hostPosMs: Long,
      sentAtMs: Long,
      isPlaying: Boolean,
      nowMs: Long,
      clockOffsetMs: Long = 0L,
      sceneOffsetMs: Long = 0L,
    ): Long {
      if (!isPlaying || sentAtMs <= 0L) return (hostPosMs + sceneOffsetMs).coerceAtLeast(0L)
      val adjustedNow = nowMs + clockOffsetMs
      val elapsed = (adjustedNow - sentAtMs).coerceAtLeast(0L)
      return (hostPosMs + elapsed + sceneOffsetMs).coerceAtLeast(0L)
    }

    /**
     * Deterministic host election:
     * keeps the declared room creator if still present, otherwise picks the lowest peerId.
     */
    fun resolveEffectiveHostId(declaredHostId: String?, activePeerIds: Set<String>): String? {
      if (!declaredHostId.isNullOrBlank() && activePeerIds.contains(declaredHostId)) {
        return declaredHostId
      }
      return activePeerIds.filter { it.isNotBlank() }.minOrNull()
    }
  }
}
