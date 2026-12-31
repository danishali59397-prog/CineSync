package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.abs

/**
 * Self-healing Smart Sync Brain (pure-JVM testable):
 * - Rolling RTT calibration using a trimmed mean / median of the last 5 SYNC_PING / SYNC_PONG samples
 *   so single 4G/5G jitter spikes never skew sync timing.
 * - Synchronized start timestamp lead time capped to [200ms, 900ms]:
 *     executeLeadMs = max(200, min(900, rollingRttMs / 2 + 150))
 * - Zero-stutter micro-drift smoothing:
 *     * ExoPlayer:
 *         - |drift| < 180ms       -> Hold steady (1.00x)
 *         - 180ms .. 1100ms       -> Gentle pitch-preserving speed nudge (1.04x / 0.96x)
 *                                    until |drift| < 100ms hysteresis release
 *         - |drift| > 1100ms      -> Single clean seek + "Synced ⚡" pill
 *     * YouTube IFrame:
 *         - NEVER uses setPlaybackRate nudging.
 *         - Only hard-seeks when |drift| > 1100ms AND >= 7000ms have elapsed since the last seek/scrub/join.
 * - Duration mismatch detector (> 8s triggers Sync Offset Slider).
 * - Exponential network-switch reconnect backoff (1s -> 2s -> 4s -> 8s).
 */
class SmartSyncBrain {

  sealed class Decision {
    data object Hold : Decision()
    data class SpeedNudge(val speed: Float, val driftMs: Long) : Decision()
    data class HardSeek(val targetPosMs: Long, val driftMs: Long) : Decision()
  }

  private val rttWindow = ArrayDeque<Long>(MAX_RTT_SAMPLES)
  var rollingRttMs: Long = 0L
    private set
  var isNudgingSpeed: Boolean = false
    private set
  var lastYouTubeSeekAtMs: Long = 0L
    private set

  fun reset() {
    rttWindow.clear()
    rollingRttMs = 0L
    isNudgingSpeed = false
    lastYouTubeSeekAtMs = 0L
  }

  fun markYouTubeSeek(nowMs: Long) {
    lastYouTubeSeekAtMs = nowMs
  }

  /**
   * Records an RTT sample and computes a trimmed mean / median across the last 5 samples.
   * For >= 3 samples, drops the single lowest and single highest outlier to resist 4G/5G spikes.
   */
  fun recordRttSample(rttMs: Long): Long {
    val clamped = rttMs.coerceIn(0L, 10_000L)
    if (rttWindow.size >= MAX_RTT_SAMPLES) rttWindow.removeFirst()
    rttWindow.addLast(clamped)
    val sorted = rttWindow.sorted()
    rollingRttMs = if (sorted.size >= 3) {
      val trimmed = sorted.subList(1, sorted.size - 1)
      trimmed.sum() / trimmed.size
    } else {
      sorted[sorted.size / 2]
    }
    return rollingRttMs
  }

  /** Compensates a remote playback timestamp by half the rolling round-trip time. */
  fun compensatePosition(positionMs: Long, rttMs: Long = rollingRttMs, isPlaying: Boolean = true): Long {
    if (!isPlaying) return positionMs.coerceAtLeast(0L)
    return (positionMs + (rttMs.coerceAtLeast(0L) / 2L)).coerceAtLeast(0L)
  }

  /** Capped synchronized start lead time for mobile data resilience: [200ms .. 900ms]. */
  fun computeExecuteLeadMs(rttMs: Long = rollingRttMs): Long =
    Companion.computeExecuteLeadMs(rttMs)

  /** Synchronized start timestamp in the shared room clock domain. */
  fun computeExecuteAtMs(nowSyncedMs: Long, rttMs: Long = rollingRttMs): Long =
    nowSyncedMs + Companion.computeExecuteLeadMs(rttMs)

  fun evaluateDrift(
    expectedPosMs: Long,
    localPosMs: Long,
    isYouTube: Boolean,
    nowMs: Long = 0L,
    isPlaying: Boolean = true,
    isBuffering: Boolean = false,
    isSeeking: Boolean = false,
  ): Decision {
    if (!isPlaying || isBuffering || isSeeking) {
      return Decision.Hold
    }
    val drift = expectedPosMs - localPosMs
    val absDrift = abs(drift)

    if (isYouTube) {
      // Strictly never speed-nudge YouTube IFrame; seek at > 1100ms with >= 7000ms cooldown.
      isNudgingSpeed = false
      val cooldownOk = nowMs <= 0L || lastYouTubeSeekAtMs <= 0L || (nowMs - lastYouTubeSeekAtMs) >= YT_SEEK_COOLDOWN_MS
      return if (absDrift > YT_HARD_SEEK_MS && cooldownOk) {
        if (nowMs > 0L) lastYouTubeSeekAtMs = nowMs
        Decision.HardSeek(targetPosMs = expectedPosMs.coerceAtLeast(0L), driftMs = drift)
      } else {
        Decision.Hold
      }
    }

    if (absDrift > EXO_HARD_SEEK_MS) {
      isNudgingSpeed = false
      return Decision.HardSeek(targetPosMs = expectedPosMs.coerceAtLeast(0L), driftMs = drift)
    }

    if (isNudgingSpeed) {
      return if (absDrift < EXO_SPEED_RELEASE_MS) {
        isNudgingSpeed = false
        Decision.SpeedNudge(speed = SPEED_NORMAL, driftMs = drift)
      } else {
        Decision.SpeedNudge(
          speed = if (drift > 0L) SPEED_CATCH_UP else SPEED_SLOW_DOWN,
          driftMs = drift,
        )
      }
    }

    return if (absDrift >= EXO_DEADZONE_MS) {
      isNudgingSpeed = true
      Decision.SpeedNudge(
        speed = if (drift > 0L) SPEED_CATCH_UP else SPEED_SLOW_DOWN,
        driftMs = drift,
      )
    } else {
      Decision.Hold
    }
  }

  fun isInSync(driftMs: Long, isYouTube: Boolean): Boolean {
    val limit = if (isYouTube) YT_HARD_SEEK_MS else EXO_DEADZONE_MS
    return abs(driftMs) <= limit
  }

  companion object {
    const val SYNC_PING_INTERVAL_MS = 12_000L
    const val MIN_EXECUTE_LEAD_MS = 200L
    const val MAX_EXECUTE_LEAD_MS = 900L
    const val EXECUTE_LEAD_PADDING_MS = 150L
    const val EXO_DEADZONE_MS = 180L
    const val EXO_SPEED_RELEASE_MS = 100L
    const val EXO_HARD_SEEK_MS = 1_100L
    const val YT_HARD_SEEK_MS = 1_100L
    const val YT_SEEK_COOLDOWN_MS = 7_000L
    const val SPEED_CATCH_UP = 1.04f
    const val SPEED_SLOW_DOWN = 0.96f
    const val SPEED_NORMAL = 1.00f
    const val DURATION_MISMATCH_SLIDER_THRESHOLD_MS = 8_000L
    const val MAX_RTT_SAMPLES = 5

    /** Computes max(200, min(900, rttMs / 2 + 150)) so mobile data lag spikes never freeze start. */
    fun computeExecuteLeadMs(rttMs: Long): Long =
      (rttMs.coerceAtLeast(0L) / 2L + EXECUTE_LEAD_PADDING_MS)
        .coerceIn(MIN_EXECUTE_LEAD_MS, MAX_EXECUTE_LEAD_MS)

    fun computeExecuteAtMs(nowSyncedMs: Long, rttMs: Long): Long =
      nowSyncedMs + computeExecuteLeadMs(rttMs)

    fun shouldShowMismatchSlider(localDurationMs: Long, partnerDurationMs: Long): Boolean {
      if (localDurationMs <= 0L || partnerDurationMs <= 0L) return false
      return abs(localDurationMs - partnerDurationMs) > DURATION_MISMATCH_SLIDER_THRESHOLD_MS
    }

    /** Exponential backoff for Wi-Fi <-> 4G/5G network switches: 1s -> 2s -> 4s -> 8s. */
    fun computeReconnectBackoffMs(attempt: Int): Long {
      val clamped = attempt.coerceIn(0, 3)
      return 1_000L shl clamped
    }
  }
}

/**
 * Legacy banner state retained for API compatibility (never auto-triggered by audio focus or YouTube buffering).
 */
data class CooperativeHoldState(
  val active: Boolean = false,
  val reason: String = "",
  val message: String = "",
  val dismissedLocally: Boolean = false,
) {
  val isVisible: Boolean get() = active && !dismissedLocally
}

/**
 * Monitors the DEFAULT active network (Wi-Fi <-> 4G/5G handovers) via registerDefaultNetworkCallback.
 * Ignores secondary/background network chatter and debounces transitions so the relay never flaps!
 */
class NetworkSwitchMonitor(
  context: Context,
  private val onNetworkChanged: (networkLabel: String) -> Unit,
) {
  private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
  private val mainHandler = Handler(Looper.getMainLooper())
  private var callback: ConnectivityManager.NetworkCallback? = null
  private var pendingNotify: Runnable? = null
  @Volatile private var lastTransportLabel: String = ""

  fun start() {
    if (callback != null || cm == null) return
    val cb = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        val label = classifyNetwork(network)
        handleTransportChange(label)
      }

      override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
        val label = classifyCaps(caps)
        handleTransportChange(label)
      }
    }
    try {
      cm.registerDefaultNetworkCallback(cb)
      callback = cb
    } catch (t: Throwable) {
      Log.w(TAG, "DefaultNetworkCallback registration failed: ${t.message}")
    }
  }

  private fun handleTransportChange(label: String) {
    if (label == "Network") return
    val prev = lastTransportLabel
    lastTransportLabel = label
    if (prev.isEmpty() || prev == label) return

    pendingNotify?.let { mainHandler.removeCallbacks(it) }
    val task = Runnable {
      Log.d(TAG, "Default network switched: $prev -> $label")
      onNetworkChanged(label)
    }
    pendingNotify = task
    mainHandler.postDelayed(task, SWITCH_DEBOUNCE_MS)
  }

  fun stop() {
    pendingNotify?.let { mainHandler.removeCallbacks(it) }
    pendingNotify = null
    val cb = callback ?: return
    callback = null
    lastTransportLabel = ""
    runCatching { cm?.unregisterNetworkCallback(cb) }
  }

  private fun classifyNetwork(network: Network): String {
    val caps = runCatching { cm?.getNetworkCapabilities(network) }.getOrNull() ?: return "Network"
    return classifyCaps(caps)
  }

  private fun classifyCaps(caps: NetworkCapabilities): String = when {
    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
    else -> "Network"
  }

  companion object {
    private const val TAG = "NetworkSwitchMonitor"
    private const val SWITCH_DEBOUNCE_MS = 1_500L
  }
}
