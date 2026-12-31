package com.example.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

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
  @Volatile internal var knownDurationMs: Long = 0L

  fun play() {
    webView?.post { webView?.evaluateJavascript("csPlay()", null) }
  }

  fun pause() {
    webView?.post { webView?.evaluateJavascript("csPause()", null) }
  }

  /** Always converts ms -> seconds, clamps, passes allowSeekAhead = true, and verifies play after 250ms. */
  fun seekTo(positionMs: Long, shouldPlay: Boolean = false, durationMs: Long = knownDurationMs) {
    val js = YouTubeSeekMath.buildSyncSeekJs(positionMs, durationMs, shouldPlay)
    webView?.post { webView?.evaluateJavascript(js, null) }
  }

  fun loadVideo(videoId: String, startSeconds: Double = 0.0, shouldPlay: Boolean = false) {
    val safeId = YouTubeUrlParser.extractVideoId(videoId) ?: return
    val clampedStart = startSeconds.coerceAtLeast(0.0)
    if (loadedVideoId == safeId && isReady) {
      // Never reload the same videoId unnecessarily!
      if (clampedStart > 0.0 || shouldPlay) {
        val js = "syncSeek($clampedStart, $shouldPlay)"
        webView?.post { webView?.evaluateJavascript(js, null) }
      }
      return
    }
    loadedVideoId = safeId
    webView?.post {
      webView?.evaluateJavascript("csLoad('$safeId', $clampedStart, $shouldPlay)", null)
    }
  }

  fun requestPoll() {
    webView?.post { webView?.evaluateJavascript("csPoll()", null) }
  }

  fun resetLoadedState() {
    loadedVideoId = ""
    isReady = false
    knownDurationMs = 0L
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerHost(
  videoId: String,
  handle: YouTubePlayerHandle,
  inPipMode: Boolean = false,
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
  val html = remember {
    buildYouTubeEmbedHtml(initialVideoId)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> handle.webView?.onResume()
        Lifecycle.Event.ON_PAUSE -> {
          if (!latestInPip) handle.webView?.onPause()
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
          mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
          cacheMode = WebSettings.LOAD_DEFAULT
        }
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
          @Deprecated("Deprecated in Java")
          override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
            return true // Keep navigation strictly locked inside player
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
              if (durMs > 0L) handle.knownDurationMs = durMs
              val isPlaying = code == 1
              val isBuffering = code == 3
              latestOnState(code, isPlaying, isBuffering, posMs, durMs)
            }
          },
          onError = { code -> post { latestOnError(code) } },
        )
        addJavascriptInterface(bridge, "CineSyncYT")
        handle.webView = this
        handle.loadedVideoId = initialVideoId
        loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null)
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

internal fun buildYouTubeEmbedHtml(initialVideoId: String): String = """
  <!DOCTYPE html>
  <html>
  <head>
    <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
    <style>
      html,body,#player,iframe{margin:0;padding:0;width:100%;height:100%;border:0;background:#000;overflow:hidden;display:block;}
    </style>
  </head>
  <body>
    <div id="player"></div>
    <script>
      var player = null;
      var playerReady = false;
      var pendingVideoId = '$initialVideoId';
      var pendingStartSec = 0;
      var pendingShouldPlay = false;
      var pollTimer = null;
      var seekVerifyTimer = null;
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

      function onYouTubeIframeAPIReady() {
        player = new YT.Player('player', {
          width: '100%',
          height: '100%',
          videoId: pendingVideoId || undefined,
          playerVars: {
            autoplay: 0,
            playsinline: 1,
            enablejsapi: 1,
            controls: 0,
            disablekb: 1,
            fs: 0,
            rel: 0,
            iv_load_policy: 3,
            modestbranding: 1,
            origin: 'https://www.youtube.com'
          },
          events: {
            onReady: function() {
              playerReady = true;
              startPollLoop();
              try {
                if (pendingVideoId) {
                  var currentVid = (player.getVideoData && player.getVideoData().video_id) || '';
                  if (!currentVid || currentVid !== pendingVideoId) {
                    if (pendingShouldPlay) {
                      player.loadVideoById({ videoId: pendingVideoId, startSeconds: clampSec(pendingStartSec) });
                    } else {
                      player.cueVideoById({ videoId: pendingVideoId, startSeconds: clampSec(pendingStartSec) });
                    }
                  } else if (pendingStartSec > 0) {
                    syncSeek(pendingStartSec, pendingShouldPlay);
                  } else if (pendingShouldPlay) {
                    player.playVideo();
                  }
                }
                if (window.CineSyncYT) {
                  window.CineSyncYT.onPlayerReady(player.getDuration() || 0);
                }
              } catch (_) {}
            },
            onStateChange: function(e) {
              safeEmitState(e.data);
            },
            onError: function(e) {
              try {
                if (window.CineSyncYT) window.CineSyncYT.onPlayerError(e.data || -1);
              } catch (_) {}
            }
          }
        });
      }

      function csLoad(id, startSec, shouldPlay) {
        pendingVideoId = id;
        pendingStartSec = startSec || 0;
        pendingShouldPlay = !!shouldPlay;
        if (playerReady && player) {
          try {
            var safeStart = clampSec(pendingStartSec);
            if (pendingShouldPlay && player.loadVideoById) {
              player.loadVideoById({ videoId: id, startSeconds: safeStart });
            } else if (player.cueVideoById) {
              player.cueVideoById({ videoId: id, startSeconds: safeStart });
            }
          } catch (_) {}
        }
      }

      function csPlay() {
        if (playerReady && player && player.playVideo) {
          try { player.playVideo(); } catch (_) {}
        }
      }

      function csPause() {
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

      function csStopPoll() {
        if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
        if (seekVerifyTimer) { clearTimeout(seekVerifyTimer); seekVerifyTimer = null; }
      }
    </script>
  </body>
  </html>
""".trimIndent()
