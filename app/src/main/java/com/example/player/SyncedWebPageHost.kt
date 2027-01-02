package com.example.player

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.discovery.WebMovieAdBlocker
import java.io.ByteArrayInputStream

class WebPageHandle {
  internal var webView: WebView? = null
  private var lastLoadedUrl: String = ""

  fun loadUrlIfChanged(url: String) {
    val clean = url.trim()
    if (clean.isEmpty() || clean == lastLoadedUrl) return
    lastLoadedUrl = clean
    webView?.loadUrl(clean)
  }

  fun forceLoadUrl(url: String) {
    val clean = url.trim()
    if (clean.isEmpty()) return
    lastLoadedUrl = clean
    webView?.loadUrl(clean)
  }

  fun reload() {
    webView?.reload()
  }

  fun goBack() {
    val wv = webView ?: return
    if (wv.canGoBack()) wv.goBack()
  }

  fun goForward() {
    val wv = webView ?: return
    if (wv.canGoForward()) wv.goForward()
  }

  fun canGoBack(): Boolean = webView?.canGoBack() == true
  fun canGoForward(): Boolean = webView?.canGoForward() == true
  fun currentUrl(): String = webView?.url.orEmpty().ifBlank { lastLoadedUrl }
  fun currentTitle(): String = webView?.title.orEmpty()

  fun playVideo() {
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{var v=document.querySelector('video');if(v&&v.paused){v.play().catch(function(){});}}catch(_){}})();",
        null,
      )
    }
  }

  fun pauseVideo() {
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{var v=document.querySelector('video');if(v&&!v.paused){v.pause();}}catch(_){}})();",
        null,
      )
    }
  }

  fun seekVideoTo(posMs: Long) {
    val targetSec = posMs.coerceAtLeast(0L) / 1000.0
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{var v=document.querySelector('video');if(v){v.currentTime=$targetSec;}}catch(_){}})();",
        null,
      )
    }
  }

  fun setPlaybackRate(rate: Float) {
    val safeRate = rate.coerceIn(0.92f, 1.08f)
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{var v=document.querySelector('video');if(v){v.playbackRate=$safeRate;}}catch(_){}})();",
        null,
      )
    }
  }

  fun pauseAndLockVideo(exactMs: Long) {
    val safeMs = exactMs.coerceAtLeast(0L)
    webView?.post {
      webView?.evaluateJavascript(
        "if(window.cinesyncPauseAt){window.cinesyncPauseAt($safeMs);}else{try{var v=document.querySelector('video');if(v){v.pause();if(Math.abs(v.currentTime*1000-$safeMs)>150){v.currentTime=${safeMs / 1000.0};}}}catch(_){}}",
        null,
      )
    }
  }

  fun prepareVideoAt(exactMs: Long) {
    val safeMs = exactMs.coerceAtLeast(0L)
    webView?.post {
      webView?.evaluateJavascript(
        "if(window.cinesyncPrepareAt){window.cinesyncPrepareAt($safeMs);}else{try{var v=document.querySelector('video');if(v){v.pause();v.currentTime=${safeMs / 1000.0};}}catch(_){}}",
        null,
      )
    }
  }

  fun playVideoAt(exactMs: Long, delayMs: Long) {
    val safeMs = exactMs.coerceAtLeast(0L)
    val safeDelay = delayMs.coerceIn(0L, 2_000L)
    webView?.post {
      webView?.evaluateJavascript(
        "if(window.cinesyncPlayAt){window.cinesyncPlayAt($safeMs,$safeDelay);}else{try{var v=document.querySelector('video');if(v){v.currentTime=${safeMs / 1000.0};v.play().catch(function(){});}}catch(_){}}",
        null,
      )
    }
  }

  fun saveStateToBundle(): Bundle? {
    val wv = webView ?: return null
    val bundle = Bundle()
    return runCatching {
      wv.saveState(bundle)
      bundle
    }.getOrNull()
  }

  fun wipeSessionData() {
    webView?.post {
      runCatching {
        webView?.clearHistory()
        webView?.clearFormData()
      }
    }
  }

  fun setVideoBrightnessFilter(cssFilter: String) {
    val safe = if (cssFilter == "none" || cssFilter.startsWith("brightness(")) {
      cssFilter.replace("'", "")
    } else {
      "none"
    }
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{var list=document.querySelectorAll('video');for(var i=0;i<list.length;i++){list[i].style.filter='$safe';}}catch(_){}})();",
        null,
      )
    }
  }

  fun queryVideoPositionMs(onResult: (Long) -> Unit) {
    val wv = webView ?: return
    wv.post {
      wv.evaluateJavascript(
        "(function(){try{var v=(window.__csPrimaryVideo&&window.__csPrimaryVideo())||document.querySelector('video');if(v&&isFinite(v.currentTime)){return Math.round(v.currentTime*1000);}}catch(_){}return -1;})();",
      ) { raw ->
        val ms = raw?.trim()?.trim('"')?.toLongOrNull() ?: -1L
        if (ms >= 0L) onResult(ms)
      }
    }
  }
}

private class WebVideoSyncBridge(
  private val onVideoEvent: (event: String, posMs: Long) -> Unit,
) {
  @JavascriptInterface
  fun onEvent(event: String, posMs: Long) {
    onVideoEvent(event, posMs.coerceAtLeast(0L))
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SyncedWebPageHost(
  url: String,
  handle: WebPageHandle,
  modifier: Modifier = Modifier,
  showReloadPill: Boolean = true,
  initialState: Bundle? = null,
  onSaveState: (Bundle) -> Unit = {},
  wipeOnDispose: Boolean = false,
  onUrlChanged: (url: String, title: String) -> Unit = { _, _ -> },
  onDirectStreamDetected: (String) -> Unit = {},
  onAdBlocked: () -> Unit = {},
  onVideoSyncEvent: (event: String, posMs: Long) -> Unit = { _, _ -> },
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  var progress by remember { mutableIntStateOf(100) }
  var detectedStreamUrl by remember { mutableStateOf("") }
  var lastReportedStream by remember { mutableStateOf("") }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> handle.webView?.onResume()
        Lifecycle.Event.ON_PAUSE -> {
          handle.webView?.evaluateJavascript("if(window.__csStopWebPoll){window.__csStopWebPoll();}", null)
          handle.webView?.onPause()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      if (!wipeOnDispose) {
        handle.saveStateToBundle()?.let(onSaveState)
      }
      handle.webView?.apply {
        stopLoading()
        if (wipeOnDispose) {
          runCatching {
            clearHistory()
            clearFormData()
          }
        }
        destroy()
      }
      handle.webView = null
    }
  }

  LaunchedEffect(url) {
    handle.loadUrlIfChanged(url)
  }

  Box(modifier = modifier.background(Color.Black)) {
    AndroidView(
      modifier = Modifier.fillMaxSize(),
      factory = { ctx ->
        WebView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
          // Full hardware acceleration & native touch pass-through (Cloudflare / security checkboxes work!)
          setLayerType(View.LAYER_TYPE_HARDWARE, null)
          setBackgroundColor(android.graphics.Color.BLACK)
          isFocusable = true
          isFocusableInTouchMode = true
          CookieManager.getInstance().setAcceptCookie(true)
          CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
          addJavascriptInterface(
            WebVideoSyncBridge { evt, posMs -> post { onVideoSyncEvent(evt, posMs) } },
            "CineSyncWebVideo",
          )

          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportMultipleWindows(false) // Suppress popup ad tabs
            javaScriptCanOpenWindowsAutomatically = false
            @Suppress("DEPRECATION")
            saveFormData = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            userAgentString = MOBILE_CHROME_UA
          }

          webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              progress = newProgress.coerceIn(0, 100)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
              onUrlChanged(view?.url.orEmpty(), title.orEmpty())
            }

            override fun onCreateWindow(
              view: WebView?,
              isDialog: Boolean,
              isUserGesture: Boolean,
              resultMsg: Message?,
            ): Boolean {
              // Block popup/popunder windows
              onAdBlocked()
              return false
            }
          }

          webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
              detectedStreamUrl = ""
              if (!pageUrl.isNullOrBlank()) onUrlChanged(pageUrl, view?.title.orEmpty())
            }

            override fun onPageFinished(view: WebView?, pageUrl: String?) {
              progress = 100
              if (!pageUrl.isNullOrBlank()) onUrlChanged(pageUrl, view?.title.orEmpty())
              // Smart primary HTML5 <video> hook (same-origin iframes, throttled MutationObserver, atomic sync helpers)
              view?.evaluateJavascript(WEB_VIDEO_SYNC_BRIDGE_JS, null)
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val target = request?.url?.toString().orEmpty()
              if (target.isEmpty()) return true
              if (WebMovieAdBlocker.shouldBlockNavigation(target)) {
                onAdBlocked()
                return true
              }
              return false
            }

            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): WebResourceResponse? {
              val reqUrl = request?.url?.toString().orEmpty()
              if (reqUrl.isNotEmpty()) {
                if (WebMovieAdBlocker.isDirectStreamUrl(reqUrl)) {
                  if (reqUrl != lastReportedStream) {
                    lastReportedStream = reqUrl
                    post {
                      detectedStreamUrl = reqUrl
                      onDirectStreamDetected(reqUrl)
                    }
                  }
                  return null
                }
                if (WebMovieAdBlocker.shouldBlockRequest(reqUrl)) {
                  post { onAdBlocked() }
                  return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    ByteArrayInputStream(ByteArray(0)),
                  )
                }
              }
              return null
            }
          }

          handle.webView = this
          val restored = if (initialState != null) {
            runCatching { restoreState(initialState) }.getOrNull() != null
          } else {
            false
          }
          if (!restored && url.isNotBlank()) {
            handle.forceLoadUrl(url)
          }
        }
      },
      update = { webView ->
        handle.webView = webView
      },
    )

    if (progress in 1..99) {
      LinearProgressIndicator(
        progress = { progress / 100f },
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .height(2.dp),
        color = Color(0xFF818CF8),
        trackColor = Color.Transparent,
      )
    }

    if (showReloadPill) {
      Row(
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (detectedStreamUrl.isNotBlank()) {
          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(18.dp))
              .background(Color(0xE6059669))
              .border(0.8.dp, Color(0xFF6EE7B7), RoundedCornerShape(18.dp))
              .clickable { onDirectStreamDetected(detectedStreamUrl) }
              .padding(horizontal = 10.dp, vertical = 6.dp)
              .testTag("web_play_stream_pill"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              Icons.Filled.PlayArrow,
              contentDescription = "Play stream on both",
              tint = Color.White,
              modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
              "Stream",
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Row(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xCC131926))
            .border(0.8.dp, Color(0x66818CF8), RoundedCornerShape(18.dp))
            .clickable { handle.reload() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("web_reload_pill"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Filled.Refresh,
            contentDescription = "Reload page",
            tint = Color.White,
            modifier = Modifier.size(14.dp),
          )
          Spacer(Modifier.width(3.dp))
          Text(
            "Reload",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

private const val MOBILE_CHROME_UA =
  "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

private const val WEB_VIDEO_SYNC_BRIDGE_JS = """
(function(){
  if (window.__csBridgeInstalled) { try { window.__csScanVideos && window.__csScanVideos(); } catch(_){} return; }
  window.__csBridgeInstalled = true;
  var activePoll = null;
  var waitTimer = null;
  var goTimer = null;
  var lastScanAt = 0;

  function collectVideos(doc, out) {
    try {
      var list = doc.querySelectorAll('video');
      for (var i = 0; i < list.length; i++) out.push(list[i]);
      var frames = doc.querySelectorAll('iframe');
      for (var j = 0; j < frames.length; j++) {
        try {
          var sub = frames[j].contentDocument;
          if (sub) collectVideos(sub, out);
        } catch (_) {}
      }
    } catch (_) {}
  }

  function findPrimaryVideo() {
    var all = [];
    collectVideos(document, all);
    var best = null;
    var bestScore = -1;
    for (var i = 0; i < all.length; i++) {
      var v = all[i];
      try {
        var r = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: v.clientWidth || 0, height: v.clientHeight || 0 };
        var w = r.width || 0;
        var h = r.height || 0;
        if (w < 150) continue;
        var dur = v.duration;
        var isLive = isNaN(dur);
        if (!isLive && isFinite(dur) && dur <= 15) continue;
        if (v.muted && w < 240 && !isLive && dur < 60) continue;
        var score = (w * h) + (!v.paused ? 500000 : 0);
        if (score > bestScore) { bestScore = score; best = v; }
      } catch (_) {}
    }
    return best;
  }

  function emit(name, v) {
    try {
      if (window.CineSyncWebVideo && v && isFinite(v.currentTime)) {
        window.CineSyncWebVideo.onEvent(name, Math.round(Math.max(0, v.currentTime) * 1000));
      }
    } catch (_) {}
  }

  function stopPoll() {
    if (activePoll) { clearInterval(activePoll); activePoll = null; }
    if (waitTimer) { clearTimeout(waitTimer); waitTimer = null; }
  }

  function startPoll(v) {
    stopPoll();
    activePoll = setInterval(function() {
      try {
        var target = findPrimaryVideo() || v;
        if (!target || target.paused) { stopPoll(); return; }
        emit('time', target);
      } catch (_) { stopPoll(); }
    }, 500);
  }

  function hookVideo(v) {
    if (!v || v.__csHooked) return;
    v.__csHooked = true;
    v.addEventListener('play', function() {
      if (v === findPrimaryVideo()) { emit('play', v); startPoll(v); }
    });
    v.addEventListener('pause', function() {
      if (v === findPrimaryVideo()) { stopPoll(); emit('pause', v); }
    });
    v.addEventListener('seeked', function() {
      if (v === findPrimaryVideo()) { emit('seeked', v); }
    });
    v.addEventListener('waiting', function() {
      if (v !== findPrimaryVideo()) return;
      if (waitTimer) clearTimeout(waitTimer);
      waitTimer = setTimeout(function() { emit('waiting', v); }, 400);
    });
    v.addEventListener('playing', function() {
      if (v !== findPrimaryVideo()) return;
      if (waitTimer) { clearTimeout(waitTimer); waitTimer = null; }
      emit('playing', v);
      startPoll(v);
    });
  }

  function scanVideos() {
    var now = Date.now();
    if ((now - lastScanAt) < 1500) return;
    lastScanAt = now;
    var all = [];
    collectVideos(document, all);
    for (var i = 0; i < all.length; i++) hookVideo(all[i]);
  }

  window.__csPrimaryVideo = findPrimaryVideo;
  window.__csScanVideos = scanVideos;
  window.__csStopWebPoll = stopPoll;

  window.cinesyncPauseAt = function(exactMs) {
    try {
      if (goTimer) { clearTimeout(goTimer); goTimer = null; }
      stopPoll();
      var v = findPrimaryVideo();
      if (!v) return;
      var targetMs = Math.max(0, Number(exactMs) || 0);
      v.pause();
      if (Math.abs((v.currentTime * 1000) - targetMs) > 150) {
        v.currentTime = targetMs / 1000.0;
      }
    } catch (_) {}
  };

  window.cinesyncPrepareAt = function(exactMs) {
    try {
      if (goTimer) { clearTimeout(goTimer); goTimer = null; }
      stopPoll();
      var v = findPrimaryVideo();
      if (!v) return;
      var targetMs = Math.max(0, Number(exactMs) || 0);
      v.pause();
      v.currentTime = targetMs / 1000.0;
    } catch (_) {}
  };

  window.cinesyncPlayAt = function(exactMs, delayMs) {
    try {
      if (goTimer) { clearTimeout(goTimer); goTimer = null; }
      var targetMs = Math.max(0, Number(exactMs) || 0);
      var waitMs = Math.max(0, Math.min(2000, Number(delayMs) || 0));
      var startWall = (window.performance && performance.now) ? performance.now() : Date.now();
      var fire = function() {
        goTimer = null;
        try {
          var v = findPrimaryVideo();
          if (!v) return;
          if (Math.abs((v.currentTime * 1000) - targetMs) > 180) {
            v.currentTime = targetMs / 1000.0;
          }
          var p = v.play();
          if (p && p.catch) p.catch(function(){});
          startPoll(v);
        } catch (_) {}
      };
      if (waitMs <= 8) {
        fire();
      } else {
        goTimer = setTimeout(function() {
          var elapsed = ((window.performance && performance.now) ? performance.now() : Date.now()) - startWall;
          if (elapsed + 4 < waitMs) {
            goTimer = setTimeout(fire, Math.max(0, waitMs - elapsed));
          } else {
            fire();
          }
        }, Math.max(0, waitMs - 6));
      }
    } catch (_) {}
  };

  scanVideos();
  try {
    var obs = new MutationObserver(function() { scanVideos(); });
    if (document.documentElement) {
      obs.observe(document.documentElement, { childList: true, subtree: true });
    }
  } catch (_) {}
})();
"""

