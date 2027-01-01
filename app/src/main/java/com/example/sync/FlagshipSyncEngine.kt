package com.example.sync

import kotlin.math.abs

/**
 * Per-device movie-area-only brightness boost preset (local only; never synced to partner).
 */
enum class VideoBrightnessBoost(
  val factor: Float,
  val label: String,
  val windowBrightness: Float,
  val chatDimVeilAlpha: Float,
) {
  NORMAL(factor = 1.0f, label = "100%", windowBrightness = -1.0f, chatDimVeilAlpha = 0f),
  BOOST_125(factor = 1.25f, label = "125%", windowBrightness = 0.78f, chatDimVeilAlpha = 0.18f),
  BOOST_145(factor = 1.45f, label = "145%", windowBrightness = 0.89f, chatDimVeilAlpha = 0.28f),
  BOOST_165(factor = 1.65f, label = "165%", windowBrightness = 1.0f, chatDimVeilAlpha = 0.36f);

  fun next(): VideoBrightnessBoost {
    val all = entries
    return all[(ordinal + 1) % all.size]
  }

  /** GPU-accelerated CSS filter applied strictly to the video/<video>/#player element. */
  fun cssFilter(): String =
    if (this == NORMAL) "none" else "brightness($factor) contrast(1.04)"

  val isBoosted: Boolean get() = this != NORMAL
}

/**
 * Flagship sub-second (< 1.0s) host-authoritative synchronization engine (pure-JVM).
 *
 * Covers:
 * 1. 4-timestamp NTP clock sync: rtt = (t4 - t1) - (t3 - t2), offset = ((t2 - t1) + (t3 - t4)) / 2
 *    with outlier rejection (rtt > 1500ms) and median clockOffsetMs filter.
 * 2. Two-Phase Ready Barrier: SYNC_PREPARE -> SYNC_READY -> SYNC_GO (executeAtSyncedMs = now + 350ms)
 *    with a 3500ms safety failsafe timeout.
 * 3. Exact-frame pause snap (> 250ms triggers seek) & buffering hold barrier (6000ms failsafe).
 * 4. Sub-second continuous drift controller (<=350ms Hold, 350..1200ms micro-rate 1.05x/0.95x
 *    or soft-seek >850ms if rate unsupported, >1200ms immediate hard seek + lead compensation).
 * 5. Anti-echo guard (1400ms suppress window + strict epoch monotonic check).
 */
class FlagshipSyncEngine {

  data class NtpSample(val rttMs: Long, val offsetMs: Long)

  data class PrepareState(
    val epoch: Long,
    val targetPosMs: Long,
    val mediaRef: String,
    val startedAtMs: Long,
    val readyPeers: MutableSet<String> = LinkedHashSet(),
  )

  data class BufferHoldState(
    val epoch: Long,
    val holdPosMs: Long,
    val peerId: String,
    val startedAtMs: Long,
  )

  data class GoCommand(
    val epoch: Long,
    val exactPosMs: Long,
    val executeAtSyncedMs: Long,
  )

  sealed class DriftAction {
    data object Hold : DriftAction()
    data class MicroRate(val rate: Float, val driftMs: Long) : DriftAction()
    data class HardSeek(val targetPosMs: Long, val driftMs: Long, val exact: Boolean) : DriftAction()
  }

  private val ntpSamples = ArrayList<NtpSample>(MAX_NTP_SAMPLES)
  private var localEpoch: Long = 0L

  @Volatile var clockOffsetMs: Long = 0L
    private set
  @Volatile var medianRttMs: Long = 0L
    private set
  @Volatile var lastAppliedEpoch: Long = 0L
    private set
  @Volatile var suppressLocalBroadcastUntilMs: Long = 0L
    private set
  @Volatile var isMicroRateActive: Boolean = false
    private set
  @Volatile var lastHardSeekAtMs: Long = 0L
    private set
  @Volatile var prepareState: PrepareState? = null
    private set
  @Volatile var bufferHoldState: BufferHoldState? = null
    private set

  @Synchronized
  fun reset() {
    ntpSamples.clear()
    localEpoch = 0L
    clockOffsetMs = 0L
    medianRttMs = 0L
    lastAppliedEpoch = 0L
    suppressLocalBroadcastUntilMs = 0L
    isMicroRateActive = false
    lastHardSeekAtMs = 0L
    prepareState = null
    bufferHoldState = null
  }

  @Synchronized
  fun nextEpoch(): Long {
    val next = maxOf(localEpoch, lastAppliedEpoch) + 1L
    localEpoch = next
    lastAppliedEpoch = next
    return next
  }

  @Synchronized
  fun acceptEpoch(epoch: Long): Boolean {
    if (epoch <= 0L) return true
    if (epoch < lastAppliedEpoch) return false
    lastAppliedEpoch = epoch
    if (epoch > localEpoch) localEpoch = epoch
    return true
  }

  fun suppressLocalBroadcastFor(nowMs: Long, durationMs: Long = ANTI_ECHO_SUPPRESS_MS) {
    val until = nowMs + durationMs.coerceAtLeast(0L)
    if (until > suppressLocalBroadcastUntilMs) {
      suppressLocalBroadcastUntilMs = until
    }
  }

  fun isLocalBroadcastSuppressed(nowMs: Long): Boolean = nowMs < suppressLocalBroadcastUntilMs

  fun syncedNowMs(localNowMs: Long): Long = localNowMs + clockOffsetMs

  /**
   * 4-timestamp NTP handshake:
   * - `rttMs = (t4 - t1) - (t3 - t2)`
   * - `offsetMs = ((t2 - t1) + (t3 - t4)) / 2`
   * Rejects outliers with `rttMs > 1500ms` (or negative invalid RTT).
   */
  @Synchronized
  fun recordNtpPong(t1: Long, t2: Long, t3: Long, t4: Long): NtpSample? {
    val rtt = (t4 - t1) - (t3 - t2)
    if (rtt < 0L || rtt > MAX_NTP_RTT_MS) return null
    val offset = ((t2 - t1) + (t3 - t4)) / 2L
    val sample = NtpSample(rttMs = rtt, offsetMs = offset)
    if (ntpSamples.size >= MAX_NTP_SAMPLES) ntpSamples.removeAt(0)
    ntpSamples.add(sample)
    val sortedOffsets = ntpSamples.map { it.offsetMs }.sorted()
    clockOffsetMs = sortedOffsets[sortedOffsets.size / 2]
    val sortedRtts = ntpSamples.map { it.rttMs }.sorted()
    medianRttMs = sortedRtts[sortedRtts.size / 2]
    return sample
  }

  // ---- Two-Phase Ready Barrier (SYNC_PREPARE -> SYNC_READY -> SYNC_GO) ----

  @Synchronized
  fun beginPrepare(epoch: Long, targetPosMs: Long, mediaRef: String, nowMs: Long) {
    prepareState = PrepareState(
      epoch = epoch,
      targetPosMs = targetPosMs.coerceAtLeast(0L),
      mediaRef = mediaRef,
      startedAtMs = nowMs,
    )
    isMicroRateActive = false
  }

  /**
   * Marks [peerId] ready for [epoch]. Returns true if this peer belongs to the active prepare epoch.
   */
  @Synchronized
  fun recordPeerReady(epoch: Long, peerId: String): Boolean {
    val state = prepareState ?: return false
    if (state.epoch != epoch || peerId.isBlank()) return false
    state.readyPeers.add(peerId)
    return true
  }

  @Synchronized
  fun isBarrierReady(expectedPeers: Set<String>): Boolean {
    val state = prepareState ?: return false
    if (expectedPeers.isEmpty()) return state.readyPeers.isNotEmpty()
    return expectedPeers.all { it in state.readyPeers }
  }

  @Synchronized
  fun isPrepareExpired(nowMs: Long): Boolean {
    val state = prepareState ?: return false
    return (nowMs - state.startedAtMs) >= PREPARE_FAILSAFE_TIMEOUT_MS
  }

  @Synchronized
  fun completePrepareAndBuildGo(exactPosMs: Long, localNowMs: Long): GoCommand? {
    val state = prepareState ?: return null
    val epoch = state.epoch
    prepareState = null
    return GoCommand(
      epoch = epoch,
      exactPosMs = exactPosMs.coerceAtLeast(0L),
      executeAtSyncedMs = syncedNowMs(localNowMs) + GO_SCHEDULE_LEAD_MS,
    )
  }

  @Synchronized
  fun clearPrepare() {
    prepareState = null
  }

  fun computeGoDelayMs(executeAtSyncedMs: Long, localNowMs: Long): Long =
    (executeAtSyncedMs - syncedNowMs(localNowMs)).coerceIn(0L, 2_000L)

  // ---- Exact-Frame Pause & Buffering Hold ----

  fun shouldSnapOnPause(localPosMs: Long, exactPosMs: Long): Boolean =
    abs(localPosMs.coerceAtLeast(0L) - exactPosMs.coerceAtLeast(0L)) > PAUSE_SNAP_THRESHOLD_MS

  @Synchronized
  fun enterBufferHold(epoch: Long, holdPosMs: Long, peerId: String, nowMs: Long) {
    bufferHoldState = BufferHoldState(
      epoch = epoch,
      holdPosMs = holdPosMs.coerceAtLeast(0L),
      peerId = peerId,
      startedAtMs = nowMs,
    )
    isMicroRateActive = false
  }

  @Synchronized
  fun clearBufferHold() {
    bufferHoldState = null
  }

  @Synchronized
  fun isBufferHoldExpired(nowMs: Long): Boolean {
    val state = bufferHoldState ?: return false
    return (nowMs - state.startedAtMs) >= BUFFER_HOLD_FAILSAFE_TIMEOUT_MS
  }

  // ---- Sub-Second Continuous Drift Controller ----

  fun expectedPosMs(
    exactPosMs: Long,
    sentAtSyncedMs: Long,
    isPlaying: Boolean,
    localNowMs: Long,
    sceneOffsetMs: Long = 0L,
  ): Long {
    if (!isPlaying || sentAtSyncedMs <= 0L) return (exactPosMs + sceneOffsetMs).coerceAtLeast(0L)
    val elapsed = (syncedNowMs(localNowMs) - sentAtSyncedMs).coerceAtLeast(0L)
    return (exactPosMs + elapsed + sceneOffsetMs).coerceAtLeast(0L)
  }

  fun evaluateDrift(
    expectedPosMs: Long,
    localPosMs: Long,
    nowMs: Long,
    isPlaying: Boolean = true,
    isBuffering: Boolean = false,
    supportsSmoothRate: Boolean = true,
    isYouTube: Boolean = false,
  ): DriftAction {
    if (!isPlaying || isBuffering) return DriftAction.Hold
    val safeTarget = expectedPosMs.coerceAtLeast(0L)
    val drift = safeTarget - localPosMs.coerceAtLeast(0L)
    val absDrift = abs(drift)
    val cooldownOk = lastHardSeekAtMs <= 0L || (nowMs - lastHardSeekAtMs) >= HARD_SEEK_COOLDOWN_MS

    // > 1200ms: HARD IMMEDIATE SEEK with player-specific lead compensation
    if (absDrift > HARD_SEEK_THRESHOLD_MS) {
      return if (cooldownOk) {
        val lead = if (isYouTube) YT_SEEK_LEAD_COMP_MS else EXO_SEEK_LEAD_COMP_MS
        lastHardSeekAtMs = nowMs
        isMicroRateActive = false
        DriftAction.HardSeek(
          targetPosMs = (safeTarget + lead).coerceAtLeast(0L),
          driftMs = drift,
          exact = false,
        )
      } else {
        DriftAction.Hold
      }
    }

    // Release active micro-rate back to 1.0f once drift shrinks within 200ms
    if (isMicroRateActive && absDrift <= MICRO_RATE_RELEASE_MS) {
      isMicroRateActive = false
      return DriftAction.MicroRate(rate = NORMAL_RATE, driftMs = drift)
    }

    // 350ms < |drift| <= 1200ms: micro playback rate (1.05x / 0.95x) or soft-seek > 850ms if unsupported
    if (absDrift > LOCKED_DEADZONE_MS || isMicroRateActive) {
      return if (supportsSmoothRate) {
        isMicroRateActive = true
        DriftAction.MicroRate(
          rate = if (drift > 0L) MICRO_CATCH_UP_RATE else MICRO_SLOW_DOWN_RATE,
          driftMs = drift,
        )
      } else if (absDrift > UNSUPPORTED_RATE_SOFT_SEEK_MS && cooldownOk) {
        lastHardSeekAtMs = nowMs
        isMicroRateActive = false
        DriftAction.HardSeek(
          targetPosMs = (safeTarget + if (isYouTube) YT_SEEK_LEAD_COMP_MS else EXO_SEEK_LEAD_COMP_MS).coerceAtLeast(0L),
          driftMs = drift,
          exact = false,
        )
      } else {
        DriftAction.Hold
      }
    }

    // <= 350ms: Locked (1.0f, zero stutter)
    return DriftAction.Hold
  }

  fun markHardSeek(nowMs: Long) {
    lastHardSeekAtMs = nowMs
    isMicroRateActive = false
  }

  companion object {
    const val HEARTBEAT_INTERVAL_MS = 1_500L
    const val NTP_BURST_COUNT = 5
    const val NTP_BURST_SPACING_MS = 300L
    const val NTP_REFRESH_INTERVAL_MS = 25_000L
    const val MAX_NTP_RTT_MS = 1_500L
    const val MAX_NTP_SAMPLES = 7
    const val PREPARE_FAILSAFE_TIMEOUT_MS = 3_500L
    const val GO_SCHEDULE_LEAD_MS = 350L
    const val PAUSE_SNAP_THRESHOLD_MS = 250L
    const val BUFFER_DEBOUNCE_MS = 400L
    const val BUFFER_HOLD_FAILSAFE_TIMEOUT_MS = 6_000L
    const val LOCKED_DEADZONE_MS = 350L
    const val MICRO_RATE_RELEASE_MS = 200L
    const val UNSUPPORTED_RATE_SOFT_SEEK_MS = 850L
    const val HARD_SEEK_THRESHOLD_MS = 1_200L
    const val HARD_SEEK_COOLDOWN_MS = 1_200L
    const val ANTI_ECHO_SUPPRESS_MS = 1_400L
    const val YT_SEEK_LEAD_COMP_MS = 250L
    const val EXO_SEEK_LEAD_COMP_MS = 100L
    const val MICRO_CATCH_UP_RATE = 1.05f
    const val MICRO_SLOW_DOWN_RATE = 0.95f
    const val NORMAL_RATE = 1.0f
  }
}
