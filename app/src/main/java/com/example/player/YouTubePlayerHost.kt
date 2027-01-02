package com.example.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.net.URLEncoder

/**
 * Safe YouTube video ID extractor supporting watch, youtu.be, shorts, live, and embed URLs.
 */
object YouTubeUrlParser {
  fun extractVideoId(raw: String): String? =
    com.example.cinema.SmartMediaBrain.extractYouTubeVideoId(raw)

  fun isSafeDirectUrl(raw: String): Boolean =
    com.example.cinema.SmartMediaBrain.isSafeHttpUrl(raw)
}

/**
 * Pure-JVM embed origin, URL builder, and error 152/153 fallback policy.
 * Base URL and playerVars.origin MUST match a valid non-YouTube HTTPS origin
 * so YouTube accepts the WebView Referer without throwing error 152.
 */
object YouTubeEmbedConfig {
  const val APP_ORIGIN = "https://cinesync.app"
  const val REFERRER_POLICY = "strict-origin-when-cross-origin"
  const val PRIMARY_HOST = "https://www.youtube.com"
  const val NOCOOKIE_HOST = "https://www.youtube-nocookie.com"

  private val ENCODED_ORIGIN: String = URLEncoder.encode(APP_ORIGIN, "UTF-8")

  fun shouldRetryWithNocookie(errorCode: Int, alreadyRetried: Boolean): Boolean =
    (errorCode == 152 || errorCode == 153) && !alreadyRetried

  fun buildEmbedUrl(
    videoId: String,
    useNocookie: Boolean,
    startSeconds: Double = 0.0,
    autoplay: Boolean = false,
  ): String {
    val host = if (useNocookie) NOCOOKIE_HOST else PRIMARY_HOST
    val startParam = if (startSeconds >= 1.0) "&start=${startSeconds.toLong()}" else ""
    val autoplayParam = if (autoplay) "&autoplay=1" else ""
    return if (useNocookie) {
      "$host/embed/$videoId?enablejsapi=1&playsinline=1&controls=0&rel=0&loop=0&origin=$ENCODED_ORIGIN$startParam$autoplayParam"
    } else {
      "$host/embed/$videoId?enablejsapi=1&playsinline=1&controls=0&disablekb=1&fs=0&rel=0&loop=0&iv_load_policy=3&modestbranding=1&origin=$ENCODED_ORIGIN$startParam$autoplayParam"
    }
  }

  /** Strict loadVideoById guard: only trigger load when videoId genuinely changes. */
  fun shouldLoadVideo(currentlyLoadedVideoId: String, newVideoId: String): Boolean {
    val safeNew = YouTubeUrlParser.extractVideoId(newVideoId) ?: return false
    return safeNew != currentlyLoadedVideoId.trim()
  }
}

/**
 * Pure-JVM YouTube seek & JS call builder.
 * ALWAYS converts milliseconds -> floating-point seconds, clamps to [0.0, max(0.0, durationSec - 1.0)],
 * and ALWAYS passes allowSeekAhead = true.
 */
object YouTubeSeekMath {
  fun toSafeSeekSeconds(positionMs: Long, durationMs: Long = 0L): Double {
    val rawSec = (positionMs.coerceAtLeast(0L)) / 1000.0
    if (durationMs <= 0L) return rawSec.coerceAtLeast(0.0)
    val maxSec = ((durationMs / 1000.0) - 1.0).coerceAtLeast(0.0)
    return rawSec.coerceIn(0.0, maxSec)
  }

  fun buildSyncSeekJs(positionMs: Long, durationMs: Long, shouldPlay: Boolean): String {
    val sec = toSafeSeekSeconds(positionMs, durationMs)
    return "syncSeek($sec, $shouldPlay)"
  }
}

/**
 * Per-device YouTube IFrame playback quality hint presets.
 * Keys match the YouTube IFrame Player API values.
 */
enum class YouTubePlaybackQuality(
  val key: String,
  val label: String,
  val pillLabel: String,
  val hint: String,
) {
  AUTO(key = "default", label = "Auto", pillLabel = "Auto", hint = "Adaptive"),
  P360(key = "medium", label = "360p", pillLabel = "360p", hint = "Slow net / songs"),
  P480(key = "large", label = "480p", pillLabel = "480p", hint = "Balanced"),
  P720(key = "hd720", label = "720p", pillLabel = "HD", hint = "Clear HD"),
  P1080(key = "hd1080", label = "1080p", pillLabel = "1080p", hint = "Full HD");

  companion object {
    fun fromKey(raw: String?): YouTubePlaybackQuality {
      val clean = raw?.trim()?.lowercase().orEmpty()
      return entries.firstOrNull { it.key == clean } ?: AUTO
    }

    fun buildSetQualityJs(quality: YouTubePlaybackQuality): String = "csSetQuality('${quality.key}')"

    /**
     * ABR viewport-box cap applied inside YouTube WebView for lower quality tiers so YouTube's
     * ABR reliably drops down to the selected tier. Scaled back to fill 100% via CSS transform.
     */
    fun abrViewportBox(quality: YouTubePlaybackQuality): Pair<Int, Int>? = when (quality) {
      P360 -> 320 to 180
      P480 -> 480 to 270
      AUTO, P720, P1080 -> null
    }

    /** ExoPlayer TrackSelectionParameters max video size (width x height). Null = unconstrained. */
    fun exoMaxVideoSize(quality: YouTubePlaybackQuality): Pair<Int, Int>? = when (quality) {
      AUTO -> null
      P360 -> 640 to 360
      P480 -> 854 to 480
      P720 -> 1280 to 720
      P1080 -> 1920 to 1080
    }

    /** Maps YouTube IFrame quality keys (from getPlaybackQuality/onPlaybackQualityChange) to short UI label. */
    fun qualityKeyToLabel(raw: String?): String = when (raw?.trim()?.lowercase().orEmpty()) {
      "tiny" -> "144p"
      "small" -> "240p"
      "medium" -> "360p"
      "large" -> "480p"
      "hd720" -> "720p"
      "hd1080" -> "1080p"
      "hd1440" -> "1440p"
      "hd2160", "highres" -> "4K"
      else -> ""
    }

    /** Formats UI pill label: e.g. "Auto • 720p" when active resolution is known, else "Auto" / "360p". */
    fun formatQualityBadge(selected: YouTubePlaybackQuality, activeRaw: String?): String {
      val resolved = qualityKeyToLabel(activeRaw)
      return when {
        selected == AUTO && resolved.isNotEmpty() -> "Auto • $resolved"
        selected == AUTO -> "Auto"
        resolved.isNotEmpty() && !resolved.equals(selected.label, ignoreCase = true) -> "${selected.pillLabel} • $resolved"
        else -> selected.pillLabel
      }
    }
  }
}

/** Local-only SharedPreferences store for preferred video quality (never synced). */
object YouTubeQualityPrefs {
  const val PREFS_NAME = "cinesync_prefs"
  const val KEY_PREFERRED_VIDEO_QUALITY = "preferred_video_quality"
  const val KEY_PREFERRED_YT_QUALITY = "preferred_yt_quality"

  fun load(context: Context): YouTubePlaybackQuality {
    val raw = runCatching {
      val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      sp.getString(KEY_PREFERRED_VIDEO_QUALITY, null)
        ?: sp.getString(KEY_PREFERRED_YT_QUALITY, YouTubePlaybackQuality.AUTO.key)
    }.getOrNull()
    return YouTubePlaybackQuality.fromKey(raw)
  }

  fun save(context: Context, quality: YouTubePlaybackQuality) {
    runCatching {
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PREFERRED_VIDEO_QUALITY, quality.key)
        .apply()
    }
  }
}

class YouTubeBridge(
  private val onReady: () -> Unit,
  private val onState: (stateCode: Int, posMs: Long, durationMs: Long) -> Unit,
  private val onError: (code: Int) -> Unit,
  private val onQuality: (rawQuality: String) -> Unit = {},
) {
  @JavascriptInterface
  fun onPlayerReady(durationSec: Double) {
    onReady()
    onState(-1, 0L, (durationSec * 1000.0).toLong().coerceAtLeast(0L))
  }

  @JavascriptInterface
  fun onPlayerState(state: Int, currentSec: Double, durationSec: Double) {
    onState(
      state,
      Math.round(currentSec * 1000.0).coerceAtLeast(0L),
      Math.round(durationSec * 1000.0).coerceAtLeast(0L),
    )
  }

  @JavascriptInterface
  fun onPlayerStateMs(state: Int, currentMs: Long, durationMs: Long) {
    onState(
      state,
      currentMs.coerceAtLeast(0L),
      durationMs.coerceAtLeast(0L),
    )
  }

  @JavascriptInterface
  fun onActiveQuality(rawQuality: String) {
    onQuality(rawQuality)
  }

  @JavascriptInterface
  fun onPlayerError(code: Int) {
    onError(code)
  }
}

class YouTubePlayerHandle {
  internal var webView: WebView? = null
  internal var loadedVideoId: String = ""
  internal var isReady: Boolean = false
  internal var retriedNocookieForVideoId: String = ""
  internal var lastKnownPosMs: Long = 0L
  internal var lastShouldPlay: Boolean = false
  @Volatile internal var knownDurationMs: Long = 0L
  @Volatile internal var preferredQualityKey: String = YouTubePlaybackQuality.AUTO.key
  @Volatile internal var isAttachedAndActive: Boolean = false
  @Volatile internal var lastRemoteSeekAtMs: Long = 0L
  @Volatile internal var lastRemoteSeekTargetMs: Long = -1L

  fun setPlaybackQuality(quality: YouTubePlaybackQuality) {
    preferredQualityKey = quality.key
    val js = YouTubePlaybackQuality.buildSetQualityJs(quality)
    webView?.post { webView?.evaluateJavascript(js, null) }
  }

  fun setPlaybackQuality(rawKey: String) {
    setPlaybackQuality(YouTubePlaybackQuality.fromKey(rawKey))
  }

  fun setPlaybackRate(rate: Float) {
    val safeRate = rate.coerceIn(0.92f, 1.08f)
    webView?.post { webView?.evaluateJavascript("csSetRate($safeRate)", null) }
  }

  fun isWithinRemoteSeekGuard(nowMs: Long = System.currentTimeMillis()): Boolean {
    return lastRemoteSeekAtMs > 0L && (nowMs - lastRemoteSeekAtMs) < 1_500L
  }

  fun play() {
    lastShouldPlay = true
    webView?.post { webView?.evaluateJavascript("csPlay()", null) }
  }

  fun pause() {
    lastShouldPlay = false
    webView?.post { webView?.evaluateJavascript("csPause()", null) }
  }

  /** Atomically pauses and snaps to [exactMs] in JS while suppressing echo callbacks for 1400ms. */
  fun pauseAndLock(exactMs: Long) {
    val safePos = exactMs.coerceAtLeast(0L)
    lastShouldPlay = false
    lastKnownPosMs = safePos
    lastRemoteSeekAtMs = System.currentTimeMillis()
    lastRemoteSeekTargetMs = safePos
    webView?.post { webView?.evaluateJavascript("pauseAndLock($safePos)", null) }
  }

  /** Two-phase prepare: seeks to [exactMs] and holds paused. */
  fun prepareAt(exactMs: Long) {
    val safePos = exactMs.coerceAtLeast(0L)
    lastShouldPlay = false
    lastKnownPosMs = safePos
    lastRemoteSeekAtMs = System.currentTimeMillis()
    lastRemoteSeekTargetMs = safePos
    webView?.post { webView?.evaluateJavascript("cinesyncPrepareAt($safePos)", null) }
  }

  /** Precision in-JS scheduled start using performance.now() + setTimeout. */
  fun playAt(exactMs: Long, delayMs: Long) {
    val safePos = exactMs.coerceAtLeast(0L)
    val safeDelay = delayMs.coerceIn(0L, 2_000L)
    lastShouldPlay = true
    lastKnownPosMs = safePos
    lastRemoteSeekAtMs = System.currentTimeMillis()
    lastRemoteSeekTargetMs = safePos
    webView?.post { webView?.evaluateJavascript("cinesyncPlayAt($safePos, $safeDelay)", null) }
  }

  fun wipeSessionData() {
    webView?.post {
      runCatching {
        webView?.clearHistory()
        webView?.clearFormData()
      }
    }
  }

  /** Applies GPU-accelerated CSS brightness filter strictly on #player inside the WebView. */
  fun setBrightnessFilter(cssFilter: String) {
    val safe = if (cssFilter == "none" || cssFilter.startsWith("brightness(")) {
      cssFilter.replace("'", "")
    } else {
      "none"
    }
    webView?.post { webView?.evaluateJavascript("csSetBrightness('$safe')", null) }
  }

  /** Always converts ms -> seconds, clamps, passes allowSeekAhead = true, and verifies play after 250ms. */
  fun seekTo(
    positionMs: Long,
    shouldPlay: Boolean = false,
    durationMs: Long = knownDurationMs,
    isRemoteSeek: Boolean = false,
  ) {
    val safePos = positionMs.coerceAtLeast(0L)
    lastKnownPosMs = safePos
    lastShouldPlay = shouldPlay
    if (isRemoteSeek) {
      lastRemoteSeekAtMs = System.currentTimeMillis()
      lastRemoteSeekTargetMs = safePos
    }
    val js = YouTubeSeekMath.buildSyncSeekJs(safePos, durationMs, shouldPlay)
    webView?.post { webView?.evaluateJavascript(js, null) }
  }

  fun loadVideo(videoId: String, startSeconds: Double = 0.0, shouldPlay: Boolean = false) {
    val safeId = YouTubeUrlParser.extractVideoId(videoId) ?: return
    val clampedStart = startSeconds.coerceAtLeast(0.0)
    if (!YouTubeEmbedConfig.shouldLoadVideo(loadedVideoId, safeId)) {
      // Never reload the same videoId (even during chat, zoom, theme, or pre-ready recompositions!)
      if (isReady && (clampedStart > 0.0 || shouldPlay)) {
        lastShouldPlay = shouldPlay
        val js = "syncSeek($clampedStart, $shouldPlay)"
        webView?.post { webView?.evaluateJavascript(js, null) }
      }
      return
    }
    loadedVideoId = safeId
    retriedNocookieForVideoId = ""
    lastKnownPosMs = (clampedStart * 1000.0).toLong().coerceAtLeast(0L)
    lastShouldPlay = shouldPlay
    webView?.post {
      webView?.evaluateJavascript("csLoad('$safeId', $clampedStart, $shouldPlay)", null)
    }
  }

  internal fun retryWithNocookie(videoId: String, startSeconds: Double, shouldPlay: Boolean) {
    val safeId = YouTubeUrlParser.extractVideoId(videoId) ?: return
    retriedNocookieForVideoId = safeId
    isReady = false
    val clampedStart = startSeconds.coerceAtLeast(0.0)
    webView?.post {
      webView?.evaluateJavascript("csRetryNocookie('$safeId', $clampedStart, $shouldPlay)", null)
    }
  }

  fun requestPoll() {
    if (!isAttachedAndActive) return
    webView?.post { webView?.evaluateJavascript("csPoll()", null) }
  }

  fun resetLoadedState() {
    loadedVideoId = ""
    isReady = false
    retriedNocookieForVideoId = ""
    lastKnownPosMs = 0L
    lastShouldPlay = false
    knownDurationMs = 0L
    isAttachedAndActive = false
    lastRemoteSeekAtMs = 0L
    lastRemoteSeekTargetMs = -1L
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerHost(
  videoId: String,
  handle: YouTubePlayerHandle,
  inPipMode: Boolean = false,
  initialQuality: YouTubePlaybackQuality = YouTubePlaybackQuality.AUTO,
  onReady: () -> Unit,
  onStateChanged: (stateCode: Int, isPlaying: Boolean, isBuffering: Boolean, posMs: Long, durationMs: Long) -> Unit,
  onError: (Int) -> Unit,
  onQualityChanged: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val safeId = remember(videoId) {
    YouTubeUrlParser.extractVideoId(videoId) ?: ""
  }

  // Always read latest callbacks inside WebView JavascriptInterface (zero stale lambdas)
  val latestOnReady by rememberUpdatedState(onReady)
  val latestOnState by rememberUpdatedState(onStateChanged)
  val latestOnError by rememberUpdatedState(onError)
  val latestOnQuality by rememberUpdatedState(onQualityChanged)
  val latestInPip by rememberUpdatedState(inPipMode)

  // Track the exact initial videoId baked into HTML so loadDataWithBaseURL runs EXACTLY ONCE
  val initialVideoId = remember { safeId }
  val initialQualityKey = remember {
    handle.preferredQualityKey = initialQuality.key
    initialQuality.key
  }
  val html = remember {
    buildYouTubeEmbedHtml(initialVideoId, initialQualityKey)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          handle.isAttachedAndActive = true
          handle.webView?.onResume()
          handle.webView?.evaluateJavascript("csSetActive(true)", null)
          if (handle.lastShouldPlay) {
            handle.webView?.evaluateJavascript("csStartPollIfPlaying()", null)
          }
        }
        Lifecycle.Event.ON_PAUSE -> {
          if (!latestInPip) {
            handle.isAttachedAndActive = false
            handle.webView?.evaluateJavascript("csSetActive(false)", null)
            handle.webView?.onPause()
          }
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  DisposableEffect(Unit) {
    handle.isAttachedAndActive = true
    onDispose {
      handle.isAttachedAndActive = false
      handle.webView?.apply {
        evaluateJavascript("csSetActive(false)", null)
        stopLoading()
        runCatching {
          clearHistory()
          clearFormData()
        }
        removeJavascriptInterface("CineSyncYT")
        destroy()
      }
      handle.webView = null
      handle.resetLoadedState()
    }
  }

  AndroidView(
    modifier = modifier,
    factory = { ctx ->
      WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.BLACK)
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          mediaPlaybackRequiresUserGesture = false
          allowFileAccess = false
          allowContentAccess = false
          mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
          cacheMode = WebSettings.LOAD_DEFAULT
          @Suppress("DEPRECATION")
          saveFormData = false
          // Keep standard Android Chrome WebView User-Agent (do NOT override)
        }
        // Enable cookies + third-party cookies required by YouTube embedded players
        runCatching {
          val cookieManager = CookieManager.getInstance()
          cookieManager.setAcceptCookie(true)
          cookieManager.setAcceptThirdPartyCookies(this, true)
        }
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
          override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            // Keep top-level navigation locked inside the player without blocking iframe embeds
            return request?.isForMainFrame == true
          }

          @Deprecated("Deprecated in Java")
          override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
            return true
          }
        }
        val bridge = YouTubeBridge(
          onReady = {
            post {
              handle.isReady = true
              latestOnReady()
            }
          },
          onState = { code, posMs, durMs ->
            post {
              // Never let a stale pre-seek currentTime overwrite a newer remote seek target
              val inSeekGuard = handle.isWithinRemoteSeekGuard()
              val staleVsTarget = inSeekGuard &&
                handle.lastRemoteSeekTargetMs >= 0L &&
                kotlin.math.abs(posMs - handle.lastRemoteSeekTargetMs) > 3_000L
              if (!staleVsTarget && posMs > 0L) {
                handle.lastKnownPosMs = posMs
              }
              if (durMs > 0L) handle.knownDurationMs = durMs
              val effectivePosMs = if (staleVsTarget) handle.lastRemoteSeekTargetMs else posMs
              val isPlaying = code == 1
              val isBuffering = code == 3
              latestOnState(code, isPlaying, isBuffering, effectivePosMs, durMs)
            }
          },
          onError = { code ->
            post {
              val currentId = handle.loadedVideoId
              val alreadyRetried = currentId.isNotEmpty() && handle.retriedNocookieForVideoId == currentId
              if (currentId.isNotEmpty() && YouTubeEmbedConfig.shouldRetryWithNocookie(code, alreadyRetried)) {
                val resumeSec = YouTubeSeekMath.toSafeSeekSeconds(handle.lastKnownPosMs, handle.knownDurationMs)
                handle.retryWithNocookie(currentId, resumeSec, handle.lastShouldPlay)
              } else {
                latestOnError(code)
              }
            }
          },
          onQuality = { rawQ ->
            post {
              latestOnQuality(rawQ)
            }
          },
        )
        addJavascriptInterface(bridge, "CineSyncYT")
        handle.webView = this
        handle.loadedVideoId = initialVideoId
        loadDataWithBaseURL(YouTubeEmbedConfig.APP_ORIGIN, html, "text/html", "UTF-8", null)
      }
    },
    update = { webView ->
      handle.webView = webView
    },
  )

  // Only switch videos if videoId genuinely CHANGES after initial load (never double-loads initial ID)
  LaunchedEffect(safeId) {
    if (safeId.isNotEmpty() && safeId != handle.loadedVideoId) {
      handle.loadVideo(safeId, 0.0, shouldPlay = false)
    }
  }
}

internal fun buildYouTubeEmbedHtml(
  initialVideoId: String,
  initialQualityKey: String = YouTubePlaybackQuality.AUTO.key,
): String {
  val safeInitialId = YouTubeUrlParser.extractVideoId(initialVideoId).orEmpty()
  val safeQualityKey = YouTubePlaybackQuality.fromKey(initialQualityKey).key
  val initialIframeSrc = if (safeInitialId.isNotEmpty()) {
    YouTubeEmbedConfig.buildEmbedUrl(safeInitialId, useNocookie = false, startSeconds = 0.0, autoplay = false)
  } else {
    ""
  }
  val origin = YouTubeEmbedConfig.APP_ORIGIN
  val refPolicy = YouTubeEmbedConfig.REFERRER_POLICY
  val primaryHost = YouTubeEmbedConfig.PRIMARY_HOST
  val nocookieHost = YouTubeEmbedConfig.NOCOOKIE_HOST

  return """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
      <meta name="referrer" content="$refPolicy">
      <style>
        html,body,#playerHost{margin:0;padding:0;width:100%;height:100%;border:0;background:#000;overflow:hidden;position:relative;}
        #player,iframe{margin:0;padding:0;width:100%;height:100%;border:0;background:#000;overflow:hidden;display:block;position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);transform-origin:center center;}
      </style>
    </head>
    <body>
      <div id="playerHost">${
        if (initialIframeSrc.isNotEmpty()) {
          """<iframe id="player" src="$initialIframeSrc" referrerpolicy="$refPolicy" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; fullscreen" allowfullscreen frameborder="0"></iframe>"""
        } else {
          """<div id="player"></div>"""
        }
      }</div>
      <script>
        var player = null;
        var playerReady = false;
        var apiReady = false;
        var pendingVideoId = '$safeInitialId';
        var pendingStartSec = 0;
        var pendingShouldPlay = false;
        var currentUseNocookie = false;
        var preferredQuality = '$safeQualityKey';
        var hostActive = true;
        var lastRemoteSeekAtMs = 0;
        var lastRemoteSeekTargetSec = -1;
        var REMOTE_SEEK_IGNORE_MS = 1400;
        var lastBridgeEmitAtMs = 0;
        var lastReportedQuality = '';
        var currentBrightnessFilter = 'none';
        var pollTimer = null;
        var seekVerifyTimer = null;
        var scheduledGoTimer = null;
        var APP_ORIGIN = '$origin';
        var ENCODED_ORIGIN = encodeURIComponent(APP_ORIGIN);
        var PRIMARY_HOST = '$primaryHost';
        var NOCOOKIE_HOST = '$nocookieHost';
        var REF_POLICY = '$refPolicy';

        var tag = document.createElement('script');
        tag.src = 'https://www.youtube.com/iframe_api';
        document.head.appendChild(tag);

        function safeEmitState(stateCode) {
          if (!hostActive) return;
          try {
            if (window.CineSyncYT && player) {
              var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : 0;
              var dur = player.getDuration ? (player.getDuration() || 0) : 0;
              var sinceSeek = lastRemoteSeekAtMs > 0 ? (Date.now() - lastRemoteSeekAtMs) : 999999;
              if (sinceSeek < REMOTE_SEEK_IGNORE_MS && lastRemoteSeekTargetSec >= 0) {
                if (Math.abs(cur - lastRemoteSeekTargetSec) > 3.0) {
                  // Ignore stale pre-seek currentTime during the 1500ms remote seek guard
                  return;
                }
              }
              var curMs = Math.round(Math.max(0, cur) * 1000);
              var durMs = Math.round(Math.max(0, dur) * 1000);
              if (window.CineSyncYT.onPlayerStateMs) {
                window.CineSyncYT.onPlayerStateMs(stateCode, curMs, durMs);
              } else {
                window.CineSyncYT.onPlayerState(stateCode, cur, dur);
              }
            }
          } catch (_) {}
        }

        function clampSec(rawSec) {
          var s = Number(rawSec);
          if (!isFinite(s) || s < 0) s = 0;
          try {
            var dur = player && player.getDuration ? (player.getDuration() || 0) : 0;
            if (dur > 1.0 && s > dur - 1.0) s = dur - 1.0;
          } catch (_) {}
          return s;
        }

        function startPollLoop() {
          if (pollTimer) clearInterval(pollTimer);
          // Poll player.getCurrentTime() every 250ms while playing; push integer ms to Kotlin every 500ms
          pollTimer = setInterval(function() {
            if (!hostActive || !playerReady || !player || !player.getCurrentTime) return;
            try {
              var cur = player.getCurrentTime() || 0;
              var nowMs = Date.now();
              if ((nowMs - lastBridgeEmitAtMs) >= 500) {
                lastBridgeEmitAtMs = nowMs;
                safeEmitState(player.getPlayerState ? player.getPlayerState() : 1);
              }
            } catch (_) {}
          }, 250);
        }

        function buildEmbedSrc(id, useNocookie, startSec, autoplay) {
          var host = useNocookie ? NOCOOKIE_HOST : PRIMARY_HOST;
          var startParam = startSec >= 1.0 ? ('&start=' + Math.floor(startSec)) : '';
          var autoParam = autoplay ? '&autoplay=1' : '';
          if (useNocookie) {
            return host + '/embed/' + encodeURIComponent(id) +
              '?enablejsapi=1&playsinline=1&controls=0&rel=0&loop=0&origin=' + ENCODED_ORIGIN + startParam + autoParam;
          }
          return host + '/embed/' + encodeURIComponent(id) +
            '?enablejsapi=1&playsinline=1&controls=0&disablekb=1&fs=0&rel=0&loop=0&iv_load_policy=3&modestbranding=1&origin=' +
            ENCODED_ORIGIN + startParam + autoParam;
        }

        function bindYtPlayerToExistingIframe() {
          if (!apiReady) return;
          var iframe = document.getElementById('player');
          if (!iframe || iframe.tagName !== 'IFRAME') return;
          playerReady = false;
          try {
            player = new YT.Player('player', {
              events: {
                onReady: function() {
                  playerReady = true;
                  try {
                    applyQualityHint(preferredQuality);
                    if (pendingStartSec > 0) {
                      syncSeek(pendingStartSec, pendingShouldPlay);
                    } else if (pendingShouldPlay && player.playVideo) {
                      player.playVideo();
                    }
                    if (window.CineSyncYT) {
                      window.CineSyncYT.onPlayerReady((player.getDuration && player.getDuration()) || 0);
                    }
                  } catch (_) {}
                },
                onStateChange: function(e) {
                  var sinceSeek = lastRemoteSeekAtMs > 0 ? (Date.now() - lastRemoteSeekAtMs) : 999999;
                  if (e.data === 1) {
                    if (hostActive) startPollLoop();
                    applyQualityHint(preferredQuality, false);
                    reportActiveQuality();
                  } else if (e.data === 3) {
                    csStopPoll();
                    applyQualityHint(preferredQuality, false);
                    if (sinceSeek < REMOTE_SEEK_IGNORE_MS) return;
                  } else {
                    csStopPoll();
                    if (sinceSeek < REMOTE_SEEK_IGNORE_MS && (e.data === 2 || e.data === -1)) return;
                  }
                  safeEmitState(e.data);
                },
                onPlaybackQualityChange: function(e) {
                  if (e && typeof e.data === 'string' && e.data.length > 0) {
                    emitQualityIfChanged(e.data);
                  } else {
                    reportActiveQuality();
                  }
                },
                onError: function(e) {
                  try {
                    if (window.CineSyncYT) window.CineSyncYT.onPlayerError(e.data || -1);
                  } catch (_) {}
                }
              }
            });
          } catch (_) {}
        }

        function mountFreshIframe(id, startSec, shouldPlay, useNocookie) {
          csStopPoll();
          playerReady = false;
          if (player && player.destroy) {
            try { player.destroy(); } catch (_) {}
          }
          player = null;
          pendingVideoId = id;
          pendingStartSec = startSec || 0;
          pendingShouldPlay = !!shouldPlay;
          currentUseNocookie = !!useNocookie;

          var host = document.getElementById('playerHost');
          if (!host) return;
          var iframe = document.createElement('iframe');
          iframe.id = 'player';
          iframe.setAttribute('referrerpolicy', REF_POLICY);
          iframe.setAttribute('allow', 'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; fullscreen');
          iframe.setAttribute('allowfullscreen', 'allowfullscreen');
          iframe.setAttribute('frameborder', '0');
          iframe.src = buildEmbedSrc(id, currentUseNocookie, pendingStartSec, pendingShouldPlay);
          host.innerHTML = '';
          iframe.style.filter = currentBrightnessFilter;
          host.appendChild(iframe);
          bindYtPlayerToExistingIframe();
        }

        function onYouTubeIframeAPIReady() {
          apiReady = true;
          if (pendingVideoId) {
            var existing = document.getElementById('player');
            if (existing && existing.tagName === 'IFRAME') {
              bindYtPlayerToExistingIframe();
            } else {
              mountFreshIframe(pendingVideoId, pendingStartSec, pendingShouldPlay, currentUseNocookie);
            }
          }
        }

        function csLoad(id, startSec, shouldPlay) {
          pendingVideoId = id;
          pendingStartSec = startSec || 0;
          pendingShouldPlay = !!shouldPlay;
          currentUseNocookie = false;
          if (playerReady && player && document.getElementById('player')) {
            try {
              var safeStart = clampSec(pendingStartSec);
              if (pendingShouldPlay && player.loadVideoById) {
                player.loadVideoById({ videoId: id, startSeconds: safeStart });
                return;
              } else if (player.cueVideoById) {
                player.cueVideoById({ videoId: id, startSeconds: safeStart });
                return;
              }
            } catch (_) {}
          }
          mountFreshIframe(id, pendingStartSec, pendingShouldPlay, false);
        }

        function csRetryNocookie(id, startSec, shouldPlay) {
          mountFreshIframe(id, startSec, shouldPlay, true);
        }

        function csPlay() {
          pendingShouldPlay = true;
          if (playerReady && player && player.playVideo) {
            try { player.playVideo(); } catch (_) {}
          }
        }

        function csPause() {
          pendingShouldPlay = false;
          if (seekVerifyTimer) { clearTimeout(seekVerifyTimer); seekVerifyTimer = null; }
          if (playerReady && player && player.pauseVideo) {
            try { player.pauseVideo(); } catch (_) {}
          }
        }

        function emitQualityIfChanged(q) {
          if (!q || typeof q !== 'string' || q === lastReportedQuality) return;
          lastReportedQuality = q;
          try {
            if (window.CineSyncYT && window.CineSyncYT.onActiveQuality) {
              window.CineSyncYT.onActiveQuality(q);
            }
          } catch (_) {}
        }

        function reportActiveQuality() {
          try {
            if (player && player.getPlaybackQuality) {
              var q = player.getPlaybackQuality();
              if (q && q !== 'unknown') emitQualityIfChanged(q);
            }
          } catch (_) {}
        }

        function cinesyncApplyAbrCap(q) {
          try {
            var host = document.getElementById('playerHost');
            var el = document.getElementById('player');
            if (!host || !el) return;
            var box = null;
            if (q === 'medium') box = { w: 320, h: 180 };
            else if (q === 'large') box = { w: 480, h: 270 };
            if (!box) {
              el.style.width = '100%';
              el.style.height = '100%';
              el.style.transform = 'translate(-50%, -50%) scale(1)';
              return;
            }
            var hw = host.clientWidth || window.innerWidth || box.w;
            var hh = host.clientHeight || window.innerHeight || box.h;
            var scaleX = hw / box.w;
            var scaleY = hh / box.h;
            var scale = Math.max(scaleX, scaleY);
            if (!isFinite(scale) || scale <= 0) scale = 1;
            el.style.width = box.w + 'px';
            el.style.height = box.h + 'px';
            el.style.transform = 'translate(-50%, -50%) scale(' + scale.toFixed(4) + ')';
          } catch (_) {}
        }

        window.addEventListener('resize', function() {
          cinesyncApplyAbrCap(preferredQuality);
        });

        function clearScheduledTimers() {
          if (seekVerifyTimer) { clearTimeout(seekVerifyTimer); seekVerifyTimer = null; }
          if (scheduledGoTimer) { clearTimeout(scheduledGoTimer); scheduledGoTimer = null; }
        }

        function pauseAndLock(exactMs) {
          var targetMs = Math.max(0, Number(exactMs) || 0);
          var targetSec = clampSec(targetMs / 1000.0);
          pendingShouldPlay = false;
          pendingStartSec = targetSec;
          lastRemoteSeekAtMs = Date.now();
          lastRemoteSeekTargetSec = targetSec;
          clearScheduledTimers();
          csStopPoll();
          if (playerReady && player) {
            try {
              if (player.pauseVideo) player.pauseVideo();
              var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : targetSec;
              if (Math.abs((cur * 1000.0) - targetMs) > 150 && player.seekTo) {
                player.seekTo(targetSec, true);
              }
            } catch (_) {}
          }
        }

        function cinesyncPauseAt(exactMs) {
          pauseAndLock(exactMs);
        }

        function cinesyncPrepareAt(exactMs) {
          var targetMs = Math.max(0, Number(exactMs) || 0);
          var targetSec = clampSec(targetMs / 1000.0);
          pendingShouldPlay = false;
          pendingStartSec = targetSec;
          lastRemoteSeekAtMs = Date.now();
          lastRemoteSeekTargetSec = targetSec;
          clearScheduledTimers();
          csStopPoll();
          if (playerReady && player) {
            try {
              if (player.pauseVideo) player.pauseVideo();
              if (player.seekTo) player.seekTo(targetSec, true);
            } catch (_) {}
          }
        }

        function cinesyncPlayAt(exactMs, delayMs) {
          var targetMs = Math.max(0, Number(exactMs) || 0);
          var targetSec = clampSec(targetMs / 1000.0);
          var waitMs = Math.max(0, Math.min(2000, Number(delayMs) || 0));
          pendingShouldPlay = true;
          pendingStartSec = targetSec;
          lastRemoteSeekAtMs = Date.now();
          lastRemoteSeekTargetSec = targetSec;
          clearScheduledTimers();
          var startWall = (window.performance && performance.now) ? performance.now() : Date.now();
          var fire = function() {
            scheduledGoTimer = null;
            if (!playerReady || !player) return;
            try {
              var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : targetSec;
              if (Math.abs((cur * 1000.0) - targetMs) > 180 && player.seekTo) {
                player.seekTo(targetSec, true);
              }
              if (player.playVideo) player.playVideo();
            } catch (_) {}
          };
          if (waitMs <= 8) {
            fire();
          } else {
            scheduledGoTimer = setTimeout(function() {
              var elapsed = ((window.performance && performance.now) ? performance.now() : Date.now()) - startWall;
              if (elapsed + 4 < waitMs) {
                scheduledGoTimer = setTimeout(fire, Math.max(0, waitMs - elapsed));
              } else {
                fire();
              }
            }, Math.max(0, waitMs - 6));
          }
        }

        function csSetBrightness(cssFilter) {
          currentBrightnessFilter = (typeof cssFilter === 'string' && cssFilter.length > 0) ? cssFilter : 'none';
          try {
            var el = document.getElementById('player');
            if (el) el.style.filter = currentBrightnessFilter;
          } catch (_) {}
        }

        function syncSeek(sec, shouldPlay) {
          var target = clampSec(sec);
          pendingStartSec = target;
          pendingShouldPlay = !!shouldPlay;
          lastRemoteSeekAtMs = Date.now();
          lastRemoteSeekTargetSec = target;
          clearScheduledTimers();
          if (playerReady && player && player.seekTo) {
            try {
              player.seekTo(target, true);
              if (shouldPlay) {
                seekVerifyTimer = setTimeout(function() {
                  try {
                    if (player && player.getPlayerState && player.getPlayerState() !== 1) {
                      player.playVideo();
                    }
                  } catch (_) {}
                }, 250);
              }
            } catch (_) {}
          }
        }

        function csSeek(s) {
          syncSeek(s, pendingShouldPlay);
        }

        function csSetRate(rate) {
          try {
            var r = Number(rate);
            if (!isFinite(r)) r = 1.0;
            r = Math.max(0.25, Math.min(2.0, r));
            if (playerReady && player && player.setPlaybackRate) {
              var avail = player.getAvailablePlaybackRates ? player.getAvailablePlaybackRates() : null;
              if (avail && avail.length > 0) {
                var supported = false;
                for (var i = 0; i < avail.length; i++) {
                  if (Math.abs(avail[i] - r) < 0.005) { supported = true; break; }
                }
                if (!supported) return;
              }
              player.setPlaybackRate(r);
            }
          } catch (_) {}
        }

        function csSetActive(active) {
          hostActive = !!active;
          if (!hostActive) {
            csStopPoll();
          } else {
            csStartPollIfPlaying();
          }
        }

        function csPoll() {
          if (!hostActive) return;
          if (playerReady && player && player.getPlayerState) {
            try {
              reportActiveQuality();
              safeEmitState(player.getPlayerState());
            } catch (_) {}
          }
        }

        function csStartPollIfPlaying() {
          if (!hostActive) return;
          try {
            if (playerReady && player && player.getPlayerState && player.getPlayerState() === 1) {
              startPollLoop();
            }
          } catch (_) {}
        }

        function applyQualityHint(q, flushBuffer) {
          try {
            var target = (typeof q === 'string' && q.length > 0) ? q : preferredQuality;
            if (!target) return;
            cinesyncApplyAbrCap(target);
            if (!player) return;
            if (player.setPlaybackQualityRange) {
              player.setPlaybackQualityRange(target, target);
            }
            if (player.setPlaybackQuality) {
              player.setPlaybackQuality(target);
            }
            if (flushBuffer && player.getCurrentTime && player.seekTo) {
              lastRemoteSeekAtMs = Date.now();
              var cur = player.getCurrentTime() || 0;
              lastRemoteSeekTargetSec = cur;
              player.seekTo(cur, true);
            }
            setTimeout(reportActiveQuality, 450);
          } catch (_) {}
        }

        function csSetQuality(q) {
          preferredQuality = (typeof q === 'string' && q.length > 0) ? q : 'default';
          cinesyncApplyAbrCap(preferredQuality);
          if (playerReady && player) {
            applyQualityHint(preferredQuality, true);
          }
        }

        function csStopPoll() {
          if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
          clearScheduledTimers();
        }
      </script>
    </body>
    </html>
  """.trimIndent()
}
