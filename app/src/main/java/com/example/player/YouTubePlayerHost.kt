package com.example.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Safe YouTube video ID extractor supporting watch, youtu.be, shorts, live, and embed URLs.
 */
object YouTubeUrlParser {
  private val VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")

  fun extractVideoId(raw: String): String? {
    val input = raw.trim()
    if (input.isEmpty()) return null
    if (VIDEO_ID_REGEX.matches(input)) return input

    val patterns = listOf(
      Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
      Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
      Regex("""youtube\.com/embed/([A-Za-z0-9_-]{11})"""),
      Regex("""youtube\.com/shorts/([A-Za-z0-9_-]{11})"""),
      Regex("""youtube\.com/live/([A-Za-z0-9_-]{11})"""),
    )
    for (p in patterns) {
      val match = p.find(input)
      if (match != null) return match.groupValues[1]
    }
    return null
  }

  fun isSafeDirectUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    return (trimmed.startsWith("https://", ignoreCase = true) ||
      trimmed.startsWith("http://", ignoreCase = true)) &&
      !trimmed.contains(' ')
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

  fun play() {
    webView?.post { webView?.evaluateJavascript("csPlay()", null) }
  }

  fun pause() {
    webView?.post { webView?.evaluateJavascript("csPause()", null) }
  }

  fun seekTo(positionMs: Long) {
    val sec = (positionMs / 1000.0).coerceAtLeast(0.0)
    webView?.post { webView?.evaluateJavascript("csSeek($sec)", null) }
  }

  fun loadVideo(videoId: String, startSeconds: Double = 0.0) {
    val safeId = YouTubeUrlParser.extractVideoId(videoId) ?: return
    webView?.post { webView?.evaluateJavascript("csLoad('$safeId', ${startSeconds.coerceAtLeast(0.0)})", null) }
  }

  fun setPlaybackRate(rate: Float) {
    val clamped = rate.coerceIn(0.90f, 1.15f)
    webView?.post { webView?.evaluateJavascript("csRate($clamped)", null) }
  }

  fun requestPoll() {
    webView?.post { webView?.evaluateJavascript("csPoll()", null) }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerHost(
  videoId: String,
  handle: YouTubePlayerHandle,
  onReady: () -> Unit,
  onStateChanged: (isPlaying: Boolean, isBuffering: Boolean, posMs: Long, durationMs: Long) -> Unit,
  onError: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val safeId = remember(videoId) {
    YouTubeUrlParser.extractVideoId(videoId) ?: ""
  }

  val html = remember {
    """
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
        var pendingVideoId = '$safeId';
        var pendingStartSec = 0;
        var pollTimer = null;
        var tag = document.createElement('script');
        tag.src = 'https://www.youtube.com/iframe_api';
        document.head.appendChild(tag);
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
              controls: 0,
              rel: 0,
              modestbranding: 1,
              playsinline: 1,
              fs: 0,
              iv_load_policy: 3
            },
            events: {
              onReady: function() {
                playerReady = true;
                startPollLoop();
                if (pendingVideoId && (!player.getVideoData || !player.getVideoData().video_id)) {
                  player.loadVideoById({ videoId: pendingVideoId, startSeconds: pendingStartSec });
                }
                if (window.CineSyncYT) {
                  window.CineSyncYT.onPlayerReady(player.getDuration() || 0);
                }
              },
              onStateChange: function(e) {
                if (window.CineSyncYT && player) {
                  window.CineSyncYT.onPlayerState(e.data, player.getCurrentTime() || 0, player.getDuration() || 0);
                }
              },
              onError: function(e) {
                if (window.CineSyncYT) {
                  window.CineSyncYT.onPlayerError(e.data || -1);
                }
              }
            }
          });
        }
        function csLoad(id, startSec) {
          pendingVideoId = id;
          pendingStartSec = startSec || 0;
          if (playerReady && player && player.loadVideoById) {
            player.loadVideoById({ videoId: id, startSeconds: pendingStartSec });
          }
        }
        function csPlay() { if (playerReady && player && player.playVideo) player.playVideo(); }
        function csPause() { if (playerReady && player && player.pauseVideo) player.pauseVideo(); }
        function csSeek(s) { if (playerReady && player && player.seekTo) player.seekTo(s, true); }
        function csRate(r) { if (playerReady && player && player.setPlaybackRate) player.setPlaybackRate(r); }
        function csPoll() {
          if (playerReady && player && player.getPlayerState && window.CineSyncYT) {
            window.CineSyncYT.onPlayerState(
              player.getPlayerState(),
              player.getCurrentTime() || 0,
              player.getDuration() || 0
            );
          }
        }
        function csStopPoll() {
          if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
        }
      </script>
    </body>
    </html>
    """.trimIndent()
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
          override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
            return true // Keep navigation locked inside player
          }
        }
        val bridge = YouTubeBridge(
          onReady = { post(onReady) },
          onState = { code, posMs, durMs ->
            post {
              val isPlaying = code == 1
              val isBuffering = code == 3
              onStateChanged(isPlaying, isBuffering, posMs, durMs)
            }
          },
          onError = { code -> post { onError(code) } },
        )
        addJavascriptInterface(bridge, "CineSyncYT")
        handle.webView = this
        loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "UTF-8", null)
      }
    },
    update = { webView ->
      handle.webView = webView
    },
  )

  LaunchedEffect(safeId) {
    if (safeId.isNotEmpty()) {
      handle.loadVideo(safeId, 0.0)
    }
  }
}
