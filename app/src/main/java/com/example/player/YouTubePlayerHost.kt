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
  }
}

/** Local-only SharedPreferences store for preferred YouTube quality (never synced). */
object YouTubeQualityPrefs {
  const val PREFS_NAME = "cinesync_prefs"
  const val KEY_PREFERRED_YT_QUALITY = "preferred_yt_quality"

  fun load(context: Context): YouTubePlaybackQuality {
    val raw = runCatching {
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PREFERRED_YT_QUALITY, YouTubePlaybackQuality.AUTO.key)
    }.getOrNull()
    return YouTubePlaybackQuality.fromKey(raw)
  }

  fun save(context: Context, quality: YouTubePlaybackQuality) {
    runCatching {
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PREFERRED_YT_QUALITY, quality.key)
        .apply()
    }
  }
}

class YouTubeBridge(
  private val onReady: () -> Unit,
  private val onState: (stateCode: Int, posMs: Long, durationMs: Long) -> Unit,
  private val onError: (code: Int) -> Unit,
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
      (currentSec * 1000.0).toLong().coerceAtLeast(0L),
      (durationSec * 1000.0).toLong().coerceAtLeast(0L),
    )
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

  fun setPlaybackQuality(quality: YouTubePlaybackQuality) {
    preferredQualityKey = quality.key
    val js = YouTubePlaybackQuality.buildSetQualityJs(quality)
    webView?.post { webView?.evaluateJavascript(js, null) }
  }

  fun setPlaybackQuality(rawKey: String) {
    setPlaybackQuality(YouTubePlaybackQuality.fromKey(rawKey))
  }

  fun play() {
    lastShouldPlay = true
    webView?.post { webView?.evaluateJavascript("csPlay()", null) }
  }

  fun pause() {
    lastShouldPlay = false
    webView?.post { webView?.evaluateJavascript("csPause()", null) }
  }

  /** Always converts ms -> seconds, clamps, passes allowSeekAhead = true, and verifies play after 250ms. */
  fun seekTo(positionMs: Long, shouldPlay: Boolean = false, durationMs: Long = knownDurationMs) {
    lastKnownPosMs = positionMs.coerceAtLeast(0L)
    lastShouldPlay = shouldPlay
    val js = YouTubeSeekMath.buildSyncSeekJs(positionMs, durationMs, shouldPlay)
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
    webView?.post { webView?.evaluateJavascript("csPoll()", null) }
  }

  fun resetLoadedState() {
    loadedVideoId = ""
    isReady = false
    retriedNocookieForVideoId = ""
    lastKnownPosMs = 0L
    lastShouldPlay = false
    knownDurationMs = 0L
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
  modifier: Modifier = Modifier,
) {
  val safeId = remember(videoId) {
    YouTubeUrlParser.extractVideoId(videoId) ?: ""
  }

  // Always read latest callbacks inside WebView JavascriptInterface (zero stale lambdas)
  val latestOnReady by rememberUpdatedState(onReady)
  val latestOnState by rememberUpdatedState(onStateChanged)
  val latestOnError by rememberUpdatedState(onError)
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
          handle.webView?.onResume()
          if (handle.lastShouldPlay) {
            handle.webView?.evaluateJavascript("csStartPollIfPlaying()", null)
          }
        }
        Lifecycle.Event.ON_PAUSE -> {
          if (!latestInPip) {
            handle.webView?.evaluateJavascript("csStopPoll()", null)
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
    onDispose {
      handle.webView?.apply {
        evaluateJavascript("csStopPoll()", null)
        stopLoading()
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
              if (posMs > 0L) handle.lastKnownPosMs = posMs
              if (durMs > 0L) handle.knownDurationMs = durMs
              val isPlaying = code == 1
              val isBuffering = code == 3
              latestOnState(code, isPlaying, isBuffering, posMs, durMs)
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
        html,body,#playerHost,#player,iframe{margin:0;padding:0;width:100%;height:100%;border:0;background:#000;overflow:hidden;display:block;}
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
        var pollTimer = null;
        var seekVerifyTimer = null;
        var APP_ORIGIN = '$origin';
        var ENCODED_ORIGIN = encodeURIComponent(APP_ORIGIN);
        var PRIMARY_HOST = '$primaryHost';
        var NOCOOKIE_HOST = '$nocookieHost';
        var REF_POLICY = '$refPolicy';

        var tag = document.createElement('script');
        tag.src = 'https://www.youtube.com/iframe_api';
        document.head.appendChild(tag);

        function safeEmitState(stateCode) {
          try {
            if (window.CineSyncYT && player) {
              var cur = player.getCurrentTime ? (player.getCurrentTime() || 0) : 0;
              var dur = player.getDuration ? (player.getDuration() || 0) : 0;
              window.CineSyncYT.onPlayerState(stateCode, cur, dur);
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
          pollTimer = setInterval(csPoll, 1000);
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
                  if (e.data === 1) {
                    startPollLoop();
                    applyQualityHint(preferredQuality);
                  } else if (e.data === 3) {
                    csStopPoll();
                    applyQualityHint(preferredQuality);
                  } else {
                    csStopPoll();
                  }
                  safeEmitState(e.data);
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

        function syncSeek(sec, shouldPlay) {
          var target = clampSec(sec);
          pendingStartSec = target;
          pendingShouldPlay = !!shouldPlay;
          if (seekVerifyTimer) { clearTimeout(seekVerifyTimer); seekVerifyTimer = null; }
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

        function csPoll() {
          if (playerReady && player && player.getPlayerState) {
            try {
              safeEmitState(player.getPlayerState());
            } catch (_) {}
          }
        }

        function csStartPollIfPlaying() {
          try {
            if (playerReady && player && player.getPlayerState && player.getPlayerState() === 1) {
              startPollLoop();
            }
          } catch (_) {}
        }

        function applyQualityHint(q) {
          try {
            var target = (typeof q === 'string' && q.length > 0) ? q : preferredQuality;
            if (!target || !player) return;
            if (player.setPlaybackQuality) {
              player.setPlaybackQuality(target);
            }
            if (player.setPlaybackQualityRange) {
              player.setPlaybackQualityRange(target, target);
            }
          } catch (_) {}
        }

        function csSetQuality(q) {
          preferredQuality = (typeof q === 'string' && q.length > 0) ? q : 'default';
          if (playerReady && player) {
            applyQualityHint(preferredQuality);
          }
        }

        function csStopPoll() {
          if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
          if (seekVerifyTimer) { clearTimeout(seekVerifyTimer); seekVerifyTimer = null; }
        }
      </script>
    </body>
    </html>
  """.trimIndent()
}
