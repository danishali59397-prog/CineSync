package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlin.math.abs

/**
 * "Khud Samajhdar" self-healing Smart Sync Brain (pure-JVM testable):
 * - Rolling RTT calibration from SYNC_PING / SYNC_PONG every 15s.
 * - Automatic position compensation: compensatedPos = positionMs + (rttMs / 2).
 * - Zero-stutter micro-drift smoothing:
 *     * ExoPlayer:
 *         - |drift| < 200ms       -> Hold steady (1.00x)
 *         - 200ms .. 1800ms       -> Gentle pitch-preserving speed nudge (1.05x / 0.95x)
 *                                    until |drift| < 150ms hysteresis release
 *         - |drift| > 1800ms      -> Single clean seek + "Synced ⚡" pill
 *     * YouTube IFrame:
 *         - Only hard-seek when |drift| > 2200ms (never micro-stutters).
 * - Duration mismatch detector (> 8s triggers Sync Offset Slider).
 * - Cooperative buffering / call hold state helper.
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

  fun reset() {
    rttWindow.clear()
    rollingRttMs = 0L
    isNudgingSpeed = false
  }

  fun recordRttSample(rttMs: Long): Long {
    val clamped = rttMs.coerceIn(0L, 10_000L)
    if (rttWindow.size >= MAX_RTT_SAMPLES) rttWindow.removeFirst()
    rttWindow.addLast(clamped)
    val sorted = rttWindow.sorted()
    rollingRttMs = sorted[sorted.size / 2]
    return rollingRttMs
  }

  /** Compensates a remote playback timestamp by half the rolling round-trip time. */
  fun compensatePosition(positionMs: Long, rttMs: Long = rollingRttMs, isPlaying: Boolean = true): Long {
    if (!isPlaying) return positionMs.coerceAtLeast(0L)
    return (positionMs + (rttMs.coerceAtLeast(0L) / 2L)).coerceAtLeast(0L)
  }

  fun evaluateDrift(
    expectedPosMs: Long,
    localPosMs: Long,
    isYouTube: Boolean,
  ): Decision {
    val drift = expectedPosMs - localPosMs
    val absDrift = abs(drift)

    if (isYouTube) {
      isNudgingSpeed = false
      return if (absDrift > YT_HARD_SEEK_MS) {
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
    const val SYNC_PING_INTERVAL_MS = 15_000L
    const val EXO_DEADZONE_MS = 200L
    const val EXO_SPEED_RELEASE_MS = 150L
    const val EXO_HARD_SEEK_MS = 1_800L
    const val YT_HARD_SEEK_MS = 2_200L
    const val SPEED_CATCH_UP = 1.05f
    const val SPEED_SLOW_DOWN = 0.95f
    const val SPEED_NORMAL = 1.00f
    const val BUFFER_HOLD_TRIGGER_MS = 4_000L
    const val DURATION_MISMATCH_SLIDER_THRESHOLD_MS = 8_000L
    private const val MAX_RTT_SAMPLES = 7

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
 * Cooperative hold banner state ("Partner buffering..." / "Partner on a call...").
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
 * Monitors Wi-Fi <-> 4G/5G handovers via ConnectivityManager.NetworkCallback so
 * switching networks auto-reconnects the relay and resyncs without kicking the user out.
 */
class NetworkSwitchMonitor(
  context: Context,
  private val onNetworkChanged: (networkLabel: String) -> Unit,
) {
  private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
  private var callback: ConnectivityManager.NetworkCallback? = null
  @Volatile private var lastNetworkKey: String = ""

  fun start() {
    if (callback != null || cm == null) return
    val cb = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        val label = classifyNetwork(network)
        val key = "${network.hashCode()}_$label"
        if (lastNetworkKey.isNotEmpty() && lastNetworkKey != key) {
          Log.d(TAG, "Network switched -> $label")
          onNetworkChanged(label)
        }
        lastNetworkKey = key
      }

      override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
        val label = classifyCaps(caps)
        val key = "${network.hashCode()}_$label"
        if (lastNetworkKey.isNotEmpty() && lastNetworkKey != key) {
          onNetworkChanged(label)
        }
        lastNetworkKey = key
      }
    }
    try {
      val req = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
      cm.registerNetworkCallback(req, cb)
      callback = cb
    } catch (t: Throwable) {
      Log.w(TAG, "NetworkCallback registration failed: ${t.message}")
    }
  }

  fun stop() {
    val cb = callback ?: return
    callback = null
    lastNetworkKey = ""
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
  }
}
