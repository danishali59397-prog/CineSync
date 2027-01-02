package com.example.sync

import com.example.model.SyncEventType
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
 * 1. Smart MQTT QoS split: QoS 1 for critical commands, QoS 0 for telemetry/NTP.
 * 2. Strict monotonic ordering via (syncEpoch, actionSeq, originPeerId) & 1400ms echo guard.
 * 3. 4-timestamp NTP clock sync with outlier rejection (rtt > 1500ms) & median offset filter.
 * 4. Two-Phase Ready Barrier: SYNC_PREPARE -> SYNC_READY -> SYNC_GO (executeAtSyncedMs = now + 300ms)
 *    with a 3000ms safety failsafe timeout and post-GO verification check at 1500ms.
 * 5. Exact-frame pause snap (> 150ms triggers seek) & buffering hold barrier (6000ms failsafe).
 * 6. Player-aware sub-second drift controller with 3-sample median drift filter:
 *    - ExoPlayer & WEB_PAGE HTML5 <video>: <=250ms Hold, 250..900ms MicroRate (1.06f / 0.94f,
 *      release <=150ms), >900ms HardSeek (+120ms lead).
 *    - YouTube WebView (discrete rates only): <=700ms Hold, >700ms HardSeek (+220ms lead, 3000ms settle).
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

  data class ActionStamp(
    val syncEpoch: Long,
    val actionSeq: Long,
  )

  sealed class DriftAction {
    data object Hold : DriftAction()
    data class MicroRate(val rate: Float, val driftMs: Long) : DriftAction()
    data class HardSeek(val targetPosMs: Long, val driftMs: Long, val exact: Boolean) : DriftAction()
  }

  private val ntpSamples = ArrayList<NtpSample>(MAX_NTP_SAMPLES)
  private val driftWindow = ArrayDeque<Long>(DRIFT_MEDIAN_WINDOW)
  private var localEpoch: Long = 0L
  private var localActionSeq: Long = 0L

  @Volatile var clockOffsetMs: Long = 0L
    private set
  @Volatile var medianRttMs: Long = 0L
    private set
  @Volatile var lastAppliedEpoch: Long = 0L
    private set
  @Volatile var lastAppliedActionSeq: Long = 0L
    private set
  @Volatile var lastAppliedActionTag: String = ""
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
    driftWindow.clear()
    localEpoch = 0L
    localActionSeq = 0L
    clockOffsetMs = 0L
    medianRttMs = 0L
    lastAppliedEpoch = 0L
    lastAppliedActionSeq = 0L
    lastAppliedActionTag = ""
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
    localActionSeq = 0L
    lastAppliedEpoch = next
    lastAppliedActionSeq = 0L
    driftWindow.clear()
    return next
  }

  @Synchronized
  fun nextActionSeq(epoch: Long = maxOf(localEpoch, lastAppliedEpoch)): Long {
    if (epoch > localEpoch) {
      localEpoch = epoch
      localActionSeq = 0L
    }
    val next = maxOf(localActionSeq, if (epoch == lastAppliedEpoch) lastAppliedActionSeq else 0L) + 1L
    localActionSeq = next
    if (epoch == lastAppliedEpoch) {
      lastAppliedActionSeq = next
    } else if (epoch > lastAppliedEpoch) {
      lastAppliedEpoch = epoch
      lastAppliedActionSeq = next
    }
    return next
  }

  @Synchronized
  fun nextActionStamp(bumpEpoch: Boolean): ActionStamp {
    val epoch = if (bumpEpoch) nextEpoch() else maxOf(localEpoch, lastAppliedEpoch).coerceAtLeast(1L)
    if (localEpoch < epoch) localEpoch = epoch
    if (lastAppliedEpoch < epoch) {
      lastAppliedEpoch = epoch
      lastAppliedActionSeq = 0L
    }
    val seq = nextActionSeq(epoch)
    return ActionStamp(syncEpoch = epoch, actionSeq = seq)
  }

  @Synchronized
  fun acceptEpoch(epoch: Long): Boolean {
    if (epoch <= 0L) return true
    if (epoch < lastAppliedEpoch) return false
    if (epoch > lastAppliedEpoch) {
      lastAppliedEpoch = epoch
      lastAppliedActionSeq = 0L
      driftWindow.clear()
    }
    if (epoch > localEpoch) {
      localEpoch = epoch
      localActionSeq = 0L
    }
    return true
  }

  /**
   * Strict monotonic guard: drops stale packets where `epoch < lastAppliedEpoch`
   * or `(epoch == lastAppliedEpoch && actionSeq > 0 && actionSeq <= lastAppliedActionSeq)`.
   */
  @Synchronized
  fun acceptAction(epoch: Long, actionSeq: Long, originPeerId: String = ""): Boolean {
    if (epoch <= 0L && actionSeq <= 0L) return true
    if (epoch > 0L) {
      if (epoch < lastAppliedEpoch) return false
      if (epoch > lastAppliedEpoch) {
        lastAppliedEpoch = epoch
        lastAppliedActionSeq = actionSeq.coerceAtLeast(0L)
        if (epoch > localEpoch) {
          localEpoch = epoch
          localActionSeq = lastAppliedActionSeq
        }
        lastAppliedActionTag = if (originPeerId.isNotBlank()) "$originPeerId:$epoch:$actionSeq" else "$epoch:$actionSeq"
        driftWindow.clear()
        return true
      }
    }
    // Same epoch: enforce strictly increasing actionSeq when provided
    if (actionSeq > 0L && actionSeq <= lastAppliedActionSeq) return false
    if (actionSeq > lastAppliedActionSeq) {
      lastAppliedActionSeq = actionSeq
      if (localEpoch == lastAppliedEpoch && actionSeq > localActionSeq) {
        localActionSeq = actionSeq
      }
    }
    lastAppliedActionTag = if (originPeerId.isNotBlank()) "$originPeerId:$epoch:$actionSeq" else "$epoch:$actionSeq"
    return true
  }

  fun suppressLocalBroadcastFor(
    nowMs: Long,
    durationMs: Long = ANTI_ECHO_SUPPRESS_MS,
    actionTag: String = "",
  ) {
    val until = nowMs + durationMs.coerceAtLeast(0L)
    if (until > suppressLocalBroadcastUntilMs) {
      suppressLocalBroadcastUntilMs = until
    }
    if (actionTag.isNotBlank()) {
      lastAppliedActionTag = actionTag
    }
  }

  fun isLocalBroadcastSuppressed(nowMs: Long): Boolean = nowMs < suppressLocalBroadcastUntilMs

  fun clearLocalBroadcastSuppression() {
    suppressLocalBroadcastUntilMs = 0L
  }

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
    driftWindow.clear()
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
    driftWindow.clear()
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
    driftWindow.clear()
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

  // ---- Sub-Second Player-Aware Drift Controller + 3-Sample Median Filter ----

  @Synchronized
  fun filterDriftSample(rawDriftMs: Long): Long {
    if (driftWindow.size >= DRIFT_MEDIAN_WINDOW) {
      driftWindow.removeFirst()
    }
    driftWindow.addLast(rawDriftMs)
    val sorted = driftWindow.sorted()
    return sorted[sorted.size / 2]
  }

  @Synchronized
  fun resetDriftFilter() {
    driftWindow.clear()
  }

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
    useMedianFilter: Boolean = true,
  ): DriftAction {
    if (!isPlaying || isBuffering) return DriftAction.Hold
    val safeTarget = expectedPosMs.coerceAtLeast(0L)
    val rawDrift = safeTarget - localPosMs.coerceAtLeast(0L)
    val drift = if (useMedianFilter) filterDriftSample(rawDrift) else rawDrift
    val absDrift = abs(drift)

    // YouTube WebView (discrete rates only: no fractional 1.06x/0.94x forcing)
    if (isYouTube || !supportsSmoothRate) {
      val settleMs = if (isYouTube) YOUTUBE_POST_SEEK_SETTLE_MS else HARD_SEEK_COOLDOWN_MS
      val cooldownOk = lastHardSeekAtMs <= 0L || (nowMs - lastHardSeekAtMs) >= settleMs
      if (absDrift > YOUTUBE_DEADZONE_MS) {
        return if (cooldownOk) {
          lastHardSeekAtMs = nowMs
          isMicroRateActive = false
          resetDriftFilter()
          val lead = if (isYouTube) YT_SEEK_LEAD_COMP_MS else EXO_SEEK_LEAD_COMP_MS
          DriftAction.HardSeek(
            targetPosMs = (safeTarget + lead).coerceAtLeast(0L),
            driftMs = drift,
            exact = false,
          )
        } else {
          DriftAction.Hold
        }
      }
      return DriftAction.Hold
    }

    // ExoPlayer & WEB_PAGE HTML5 <video> (continuous playbackRate supported)
    val cooldownOk = lastHardSeekAtMs <= 0L || (nowMs - lastHardSeekAtMs) >= HARD_SEEK_COOLDOWN_MS

    // > 900ms: immediate hard seek to expectedPosMs + 120ms lead
    if (absDrift > EXO_HARD_SEEK_THRESHOLD_MS) {
      return if (cooldownOk) {
        lastHardSeekAtMs = nowMs
        isMicroRateActive = false
        resetDriftFilter()
        DriftAction.HardSeek(
          targetPosMs = (safeTarget + EXO_SEEK_LEAD_COMP_MS).coerceAtLeast(0L),
          driftMs = drift,
          exact = false,
        )
      } else {
        DriftAction.Hold
      }
    }

    // Release active micro-rate back to 1.0f once drift shrinks within 150ms
    if (isMicroRateActive && absDrift <= EXO_MICRO_RATE_RELEASE_MS) {
      isMicroRateActive = false
      return DriftAction.MicroRate(rate = NORMAL_RATE, driftMs = drift)
    }

    // 250ms..900ms: smooth glide (1.06f behind / 0.94f ahead)
    if (absDrift > EXO_DEADZONE_MS || isMicroRateActive) {
      isMicroRateActive = true
      return DriftAction.MicroRate(
        rate = if (drift > 0L) MICRO_CATCH_UP_RATE else MICRO_SLOW_DOWN_RATE,
        driftMs = drift,
      )
    }

    // <= 250ms: locked at 1.0f
    return DriftAction.Hold
  }

  fun markHardSeek(nowMs: Long) {
    lastHardSeekAtMs = nowMs
    isMicroRateActive = false
    resetDriftFilter()
  }

  companion object {
    const val HEARTBEAT_INTERVAL_MS = 1_500L
    const val NTP_BURST_COUNT = 5
    const val NTP_BURST_SPACING_MS = 300L
    const val NTP_REFRESH_INTERVAL_MS = 25_000L
    const val MAX_NTP_RTT_MS = 1_500L
    const val MAX_NTP_SAMPLES = 7
    const val DRIFT_MEDIAN_WINDOW = 3
    const val PREPARE_FAILSAFE_TIMEOUT_MS = 3_000L
    const val GO_SCHEDULE_LEAD_MS = 300L
    const val POST_GO_VERIFY_DELAY_MS = 1_500L
    const val PAUSE_SNAP_THRESHOLD_MS = 150L
    const val BUFFER_DEBOUNCE_MS = 400L
    const val BUFFER_HOLD_FAILSAFE_TIMEOUT_MS = 8_000L

    // WEB_PAGE sync hardening constants
    const val WEB_STARTUP_GRACE_MS = 2_500L
    const val WEB_STEADY_STATE_DEBOUNCE_MS = 450L
    const val WEB_ECHO_SUPPRESS_MS = 1_800L
    const val WEB_STALL_THRESHOLD_MS = 1_200L
    const val WEB_RESUME_ADVANCE_MS = 400L

    // ExoPlayer & WEB_PAGE HTML5 <video> thresholds
    const val EXO_DEADZONE_MS = 250L
    const val EXO_MICRO_RATE_RELEASE_MS = 150L
    const val EXO_HARD_SEEK_THRESHOLD_MS = 900L
    const val EXO_SEEK_LEAD_COMP_MS = 120L

    // YouTube WebView thresholds (discrete playback rates only)
    const val YOUTUBE_DEADZONE_MS = 700L
    const val YOUTUBE_POST_SEEK_SETTLE_MS = 3_000L
    const val YT_SEEK_LEAD_COMP_MS = 220L

    const val HARD_SEEK_COOLDOWN_MS = 1_200L
    const val ANTI_ECHO_SUPPRESS_MS = 1_400L
    const val MICRO_CATCH_UP_RATE = 1.06f
    const val MICRO_SLOW_DOWN_RATE = 0.94f
    const val NORMAL_RATE = 1.0f

    /** Smart MQTT QoS split: QoS 1 for critical commands, QoS 0 for telemetry. */
    fun mqttQosFor(type: SyncEventType): Int = when (type) {
      SyncEventType.SYNC_PAUSE,
      SyncEventType.SYNC_PREPARE,
      SyncEventType.SYNC_READY,
      SyncEventType.SYNC_GO,
      SyncEventType.SYNC_STATE_REQUEST,
      SyncEventType.SYNC_STATE_SNAPSHOT,
      SyncEventType.SYNC_BUFFER_HOLD,
      -> 1
      else -> 0
    }

    /** Compute clamped absolute seek target so relative deltas are never sent over the wire. */
    fun computeAbsoluteSeekTarget(currentPosMs: Long, deltaMs: Long, durationMs: Long): Long {
      val raw = (currentPosMs.coerceAtLeast(0L) + deltaMs).coerceAtLeast(0L)
      return if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
    }

    /** Format movie timestamp as MM:SS (or H:MM:SS when >= 1 hour). */
    fun formatMovieTimestamp(posMs: Long): String {
      val totalSec = (posMs.coerceAtLeast(0L) / 1000L)
      val h = totalSec / 3600L
      val m = (totalSec % 3600L) / 60L
      val s = totalSec % 60L
      return if (h > 0L) {
        "%d:%02d:%02d".format(h, m, s)
      } else {
        "%02d:%02d".format(m, s)
      }
    }

    /** Cap reconnect backoff sequence at 10s (1 -> 2 -> 4 -> 8 -> 10). */
    fun reconnectBackoffSeconds(retryAttempt: Int): Long =
      (1L shl retryAttempt.coerceAtLeast(0).coerceAtMost(4)).coerceAtMost(10L)
  }
}

/**
 * Pure-JVM WEB_PAGE sync guard eliminating startup 0:00->0:01 play/pause flicker,
 * enforcing 1800ms remote-command echo suppression, and tracking real currentTime stalls (>1200ms)
 * even when custom players swallow native `waiting`/`stalled` events.
 */
class WebSyncGuard(
  private val startupGraceMs: Long = FlagshipSyncEngine.WEB_STARTUP_GRACE_MS,
  private val steadyDebounceMs: Long = FlagshipSyncEngine.WEB_STEADY_STATE_DEBOUNCE_MS,
  private val echoSuppressMs: Long = FlagshipSyncEngine.WEB_ECHO_SUPPRESS_MS,
  private val stallThresholdMs: Long = FlagshipSyncEngine.WEB_STALL_THRESHOLD_MS,
  private val resumeAdvanceMs: Long = FlagshipSyncEngine.WEB_RESUME_ADVANCE_MS,
) {
  enum class StallSignal { NONE, ENTER_STALL, RECOVERED }

  private var pageLoadedAtMs: Long = 0L
  private var remoteEchoUntilMs: Long = 0L
  private var pendingStateEvent: String? = null
  private var pendingStateAtMs: Long = 0L

  private var lastVideoTimeMs: Long = -1L
  private var lastAdvancedAtMs: Long = 0L
  private var advancingSinceMs: Long = 0L
  var isStalled: Boolean = false
    private set

  fun onPageLoaded(nowMs: Long) {
    pageLoadedAtMs = nowMs
    remoteEchoUntilMs = 0L
    pendingStateEvent = null
    pendingStateAtMs = 0L
    lastVideoTimeMs = -1L
    lastAdvancedAtMs = nowMs
    advancingSinceMs = 0L
    isStalled = false
  }

  fun onRemoteCommandApplied(nowMs: Long) {
    remoteEchoUntilMs = maxOf(remoteEchoUntilMs, nowMs + echoSuppressMs)
    pendingStateEvent = null
    pendingStateAtMs = 0L
  }

  fun isInStartupGrace(nowMs: Long): Boolean =
    pageLoadedAtMs > 0L && (nowMs - pageLoadedAtMs) < startupGraceMs

  fun isRemoteEchoSuppressed(nowMs: Long): Boolean =
    nowMs < remoteEchoUntilMs

  /**
   * Returns true if a local play/pause toggle should be suppressed (startup grace or remote echo).
   */
  fun shouldSuppressAutomatedStateToggle(nowMs: Long, isUserGesture: Boolean = false): Boolean {
    if (isRemoteEchoSuppressed(nowMs)) return true
    if (!isUserGesture && isInStartupGrace(nowMs)) return true
    return false
  }

  /**
   * Tracks steady-state debounce (450ms) for automated local play/pause events.
   * Returns the event name once steady for [steadyDebounceMs], or null while settling.
   */
  fun evaluateSteadyStateEvent(event: String, nowMs: Long, isUserGesture: Boolean = false): String? {
    if (shouldSuppressAutomatedStateToggle(nowMs, isUserGesture)) {
      pendingStateEvent = null
      pendingStateAtMs = 0L
      return null
    }
    if (isUserGesture) {
      pendingStateEvent = null
      pendingStateAtMs = 0L
      return event
    }
    if (pendingStateEvent != event) {
      pendingStateEvent = event
      pendingStateAtMs = nowMs
      return null
    }
    if ((nowMs - pendingStateAtMs) >= steadyDebounceMs) {
      pendingStateEvent = null
      pendingStateAtMs = 0L
      return event
    }
    return null
  }

  /**
   * Stall watchdog: evaluates whether an unpaused, unended HTML5 video stopped advancing
   * for > 1200ms (triggers ENTER_STALL -> SYNC_BUFFER_HOLD) and recovered by advancing
   * smoothly for >= 400ms (triggers RECOVERED -> SYNC_READY/SYNC_GO).
   */
  fun updateStallWatchdog(
    currentPosMs: Long,
    isPlaying: Boolean,
    isEnded: Boolean,
    nowMs: Long,
  ): StallSignal {
    if (!isPlaying || isEnded) {
      lastVideoTimeMs = currentPosMs
      lastAdvancedAtMs = nowMs
      advancingSinceMs = 0L
      if (isStalled) {
        isStalled = false
        return StallSignal.RECOVERED
      }
      return StallSignal.NONE
    }

    if (lastVideoTimeMs < 0L) {
      lastVideoTimeMs = currentPosMs
      lastAdvancedAtMs = nowMs
      advancingSinceMs = nowMs
      return StallSignal.NONE
    }

    if (currentPosMs > lastVideoTimeMs + 25L) {
      lastVideoTimeMs = currentPosMs
      lastAdvancedAtMs = nowMs
      if (isStalled) {
        if (advancingSinceMs <= 0L) {
          advancingSinceMs = nowMs
        } else if ((nowMs - advancingSinceMs) >= resumeAdvanceMs) {
          isStalled = false
          advancingSinceMs = nowMs
          return StallSignal.RECOVERED
        }
      } else {
        advancingSinceMs = nowMs
      }
      return StallSignal.NONE
    }

    // Time did not advance
    advancingSinceMs = 0L
    if (!isStalled && (nowMs - lastAdvancedAtMs) > stallThresholdMs) {
      isStalled = true
      return StallSignal.ENTER_STALL
    }
    return StallSignal.NONE
  }
}
