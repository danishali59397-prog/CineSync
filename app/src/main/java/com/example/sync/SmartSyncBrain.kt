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
 * - Rolling RTT calibration from SYNC_PING / SYNC_PONG every 15s.
 * - Automatic position compensation: compensatedPos = positionMs + (rttMs / 2).
 * - Zero-stutter micro-drift smoothing:
 *     * ExoPlayer:
 *         - |drift| < 200ms       -> Hold steady (1.00x)
 *         - 200ms .. 1800ms       -> Gentle pitch-preserving speed nudge (1.05x / 0.95x)
 *                                    until |drift| < 150ms hysteresis release
 *         - |drift| > 1800ms      -> Single clean seek + "Synced ⚡" pill
 *     * YouTube IFrame:
 *         - NEVER uses setPlaybackRate nudging.
 *         - Only hard-seeks when |drift| > 3500ms AND >= 8000ms have elapsed since the last seek/scrub/join.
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
    nowMs: Long = 0L,
  ): Decision {
    val drift = expectedPosMs - localPosMs
    val absDrift = abs(drift)

    if (isYouTube) {
      // Strictly never speed-nudge YouTube IFrame; calm seek with 3500ms threshold + 8000ms cooldown.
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
    const val SYNC_PING_INTERVAL_MS = 15_000L
    const val EXO_DEADZONE_MS = 200L
    const val EXO_SPEED_RELEASE_MS = 150L
    const val EXO_HARD_SEEK_MS = 1_800L
    const val YT_HARD_SEEK_MS = 3_500L
    const val YT_SEEK_COOLDOWN_MS = 8_000L
    const val SPEED_CATCH_UP = 1.05f
    const val SPEED_SLOW_DOWN = 0.95f
    const val SPEED_NORMAL = 1.00f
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
