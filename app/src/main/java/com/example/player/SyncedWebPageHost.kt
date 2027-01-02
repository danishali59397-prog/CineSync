package com.example.player

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Message
import android.view.MotionEvent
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
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Web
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.discovery.WebMovieAdBlocker
import com.example.flagship.DetectedStream
import com.example.flagship.StreamSnifferFilter
import com.example.flagship.WebCinemaLockController
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicReference

class WebPageHandle {
  internal var webView: WebView? = null
  private var lastLoadedUrl: String = ""
  private val cachedUrlRef = AtomicReference("")
  private val cachedTitleRef = AtomicReference("")
  private val cachedUserAgentRef = AtomicReference(MOBILE_CHROME_UA)

  internal fun updateCachedUrl(url: String?) {
    val clean = url?.trim().orEmpty()
    if (clean.isNotEmpty()) {
      cachedUrlRef.set(clean)
      lastLoadedUrl = clean
    }
  }

  internal fun updateCachedTitle(title: String?) {
    val clean = title?.trim().orEmpty()
    if (clean.isNotEmpty()) {
      cachedTitleRef.set(clean)
    }
  }

  internal fun updateCachedUserAgent(ua: String?) {
    val clean = ua?.trim().orEmpty()
    if (clean.isNotEmpty()) {
      cachedUserAgentRef.set(clean)
    }
  }

  /** Thread-safe cached URL readable from Chromium's background `shouldInterceptRequest` thread. */
  fun cachedCurrentUrl(): String = cachedUrlRef.get().ifBlank { lastLoadedUrl }

  /** Thread-safe cached page title readable from background threads. */
  fun cachedCurrentTitle(): String = cachedTitleRef.get()

  /** Thread-safe cached User-Agent readable from background threads. */
  fun cachedUserAgent(): String = cachedUserAgentRef.get().ifBlank { MOBILE_CHROME_UA }

  fun loadUrlIfChanged(url: String) {
    val clean = url.trim()
    if (clean.isEmpty() || clean == lastLoadedUrl) return
    lastLoadedUrl = clean
    cachedUrlRef.set(clean)
    webView?.loadUrl(clean)
  }

  fun forceLoadUrl(url: String) {
    val clean = url.trim()
    if (clean.isEmpty()) return
    lastLoadedUrl = clean
    cachedUrlRef.set(clean)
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

  /** Thread-safe: reads ONLY cached URL; never calls WebView.getUrl() off-main. */
  fun currentUrl(): String = cachedCurrentUrl()

  /** Thread-safe: reads ONLY cached title; never calls WebView.getTitle() off-main. */
  fun currentTitle(): String = cachedCurrentTitle()

  fun setVideoLock(locked: Boolean) {
    webView?.post {
      webView?.evaluateJavascript(
        "if(window.cinesyncSetVideoLock){window.cinesyncSetVideoLock(${if (locked) "true" else "false"});}",
        null,
      )
    }
  }

  fun playVideo() {
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{if(window.cinesyncSuppressEcho){window.cinesyncSuppressEcho(1800);}var v=(window.__csPrimaryVideo&&window.__csPrimaryVideo())||document.querySelector('video');if(v&&v.paused){v.play().catch(function(){});}}catch(_){}})();",
        null,
      )
    }
  }

  fun pauseVideo() {
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{if(window.cinesyncSuppressEcho){window.cinesyncSuppressEcho(1800);}var v=(window.__csPrimaryVideo&&window.__csPrimaryVideo())||document.querySelector('video');if(v&&!v.paused){v.pause();}}catch(_){}})();",
        null,
      )
    }
  }

  fun seekVideoTo(posMs: Long) {
    val targetSec = posMs.coerceAtLeast(0L) / 1000.0
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{if(window.cinesyncSuppressEcho){window.cinesyncSuppressEcho(1800);}var v=(window.__csPrimaryVideo&&window.__csPrimaryVideo())||document.querySelector('video');if(v){v.currentTime=$targetSec;}}catch(_){}})();",
        null,
      )
    }
  }

  fun setPlaybackRate(rate: Float) {
    val safeRate = rate.coerceIn(0.92f, 1.08f)
    webView?.post {
      webView?.evaluateJavascript(
        "(function(){try{var v=(window.__csPrimaryVideo&&window.__csPrimaryVideo())||document.querySelector('video');if(v){v.playbackRate=$safeRate;}}catch(_){}})();",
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
        webView?.evaluateJavascript("if(window.__csStopWebPoll){window.__csStopWebPoll();}", null)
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
  private val onVideoLockState: (locked: Boolean) -> Unit,
) {
  @JavascriptInterface
  fun onEvent(event: String, posMs: Long) {
    onVideoEvent(event, posMs.coerceAtLeast(0L))
  }

  @JavascriptInterface
  fun onLockChanged(locked: Boolean) {
    onVideoLockState(locked)
  }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun SyncedWebPageHost(
  url: String,
  handle: WebPageHandle,
  modifier: Modifier = Modifier,
  showReloadPill: Boolean = true,
  isFullscreen: Boolean = false,
  enableCinemaVideoLock: Boolean = false,
  initialState: Bundle? = null,
  onSaveState: (Bundle) -> Unit = {},
  wipeOnDispose: Boolean = false,
  onToggleFullscreen: (() -> Unit)? = null,
  onCustomFullscreenViewChanged: ((View?, WebChromeClient.CustomViewCallback?) -> Unit)? = null,
  onUrlChanged: (url: String, title: String) -> Unit = { _, _ -> },
  onDirectStreamDetected: (String) -> Unit = {},
  onDirectStreamDetectedMeta: (DetectedStream) -> Unit = {},
  onAdBlocked: () -> Unit = {},
  onVideoSyncEvent: (event: String, posMs: Long) -> Unit = { _, _ -> },
) {
  val context = LocalContext.current
  val hostView = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var progress by remember { mutableIntStateOf(100) }
  var detectedStream by remember { mutableStateOf<DetectedStream?>(null) }
  var lastReportedStream by remember { mutableStateOf("") }
  val lockController = remember { WebCinemaLockController() }
  var isVideoLocked by remember { mutableStateOf(false) }

  var customFullscreenView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  fun exitCustomFullscreen() {
    val cb = customViewCallback
    customFullscreenView = null
    customViewCallback = null
    onCustomFullscreenViewChanged?.invoke(null, null)
    runCatching { cb?.onCustomViewHidden() }
    val activity = context as? Activity
    if (activity != null && !isFullscreen) {
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
      WindowCompat.getInsetsController(activity.window, hostView).show(WindowInsetsCompat.Type.systemBars())
    }
  }

  // System Back exits HTML5 fullscreen cleanly without reloading the movie
  BackHandler(enabled = customFullscreenView != null && onCustomFullscreenViewChanged == null) {
    exitCustomFullscreen()
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> handle.webView?.onResume()
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP,
        -> {
          handle.webView?.evaluateJavascript("if(window.__csStopWebPoll){window.__csStopWebPoll();}", null)
          handle.webView?.onPause()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      if (customFullscreenView != null) {
        exitCustomFullscreen()
      }
      if (!wipeOnDispose) {
        handle.saveStateToBundle()?.let(onSaveState)
      }
      handle.webView?.apply {
        evaluateJavascript("if(window.__csStopWebPoll){window.__csStopWebPoll();}", null)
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
    if (enableCinemaVideoLock) {
      lockController.onPageNavigated()
      isVideoLocked = false
    }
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
          // Nested scroll isolation so dragging inside the player never shifts parent LazyColumn/Box
          setOnTouchListener { v, event ->
            when (event.actionMasked) {
              MotionEvent.ACTION_DOWN,
              MotionEvent.ACTION_MOVE,
              -> v.parent?.requestDisallowInterceptTouchEvent(true)
              MotionEvent.ACTION_UP,
              MotionEvent.ACTION_CANCEL,
              -> v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
          }
          CookieManager.getInstance().setAcceptCookie(true)
          CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
          addJavascriptInterface(
            WebVideoSyncBridge(
              onVideoEvent = { evt, posMs ->
                post {
                  if (enableCinemaVideoLock && (evt == "play" || evt == "playing")) {
                    if (lockController.onActiveVideoStarted(WebCinemaLockController.MIN_VIDEO_WIDTH_PX)) {
                      isVideoLocked = true
                      handle.setVideoLock(true)
                    }
                  }
                  onVideoSyncEvent(evt, posMs)
                }
              },
              onVideoLockState = { locked ->
                post {
                  if (enableCinemaVideoLock && !lockController.userUnlockedPage) {
                    isVideoLocked = locked
                  }
                }
              },
            ),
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
            handle.updateCachedUserAgent(userAgentString)
          }

          webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              progress = newProgress.coerceIn(0, 100)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
              handle.updateCachedTitle(title)
              handle.updateCachedUrl(view?.url)
              onUrlChanged(handle.cachedCurrentUrl(), title.orEmpty())
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
              if (view == null) {
                callback?.onCustomViewHidden()
                return
              }
              if (customFullscreenView != null) {
                callback?.onCustomViewHidden()
                return
              }
              customFullscreenView = view
              customViewCallback = callback
              val activity = context as? Activity
              if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                val controller = WindowCompat.getInsetsController(activity.window, hostView)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
              }
              onCustomFullscreenViewChanged?.invoke(view, callback)
            }

            override fun onHideCustomView() {
              exitCustomFullscreen()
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
              detectedStream = null
              handle.updateCachedUrl(pageUrl)
              handle.updateCachedTitle(view?.title)
              if (enableCinemaVideoLock) {
                lockController.onPageNavigated()
                isVideoLocked = false
              }
              if (!pageUrl.isNullOrBlank()) onUrlChanged(pageUrl, handle.cachedCurrentTitle())
            }

            override fun onPageFinished(view: WebView?, pageUrl: String?) {
              progress = 100
              handle.updateCachedUrl(pageUrl)
              handle.updateCachedTitle(view?.title)
              if (!pageUrl.isNullOrBlank()) onUrlChanged(pageUrl, handle.cachedCurrentTitle())
              val bridgeScript = if (enableCinemaVideoLock) {
                WEB_VIDEO_SYNC_BRIDGE_JS.replace("__CS_AUTO_LOCK__", "true")
              } else {
                WEB_VIDEO_SYNC_BRIDGE_JS.replace("__CS_AUTO_LOCK__", "false")
              }
              view?.evaluateJavascript(bridgeScript, null)
            }

            override fun doUpdateVisitedHistory(view: WebView?, visitedUrl: String?, isReload: Boolean) {
              super.doUpdateVisitedHistory(view, visitedUrl, isReload)
              handle.updateCachedUrl(visitedUrl)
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
                    // Thread-safe reads ONLY — never call any WebView method on ThreadPoolForeg
                    val pageUrl = handle.cachedCurrentUrl().ifBlank { url }
                    val pageTitle = handle.cachedCurrentTitle()
                    val cachedUa = handle.cachedUserAgent()
                    val streamCookie = runCatching {
                      CookieManager.getInstance().getCookie(reqUrl).orEmpty()
                    }.getOrDefault("")
                    val pageCookie = runCatching {
                      CookieManager.getInstance().getCookie(pageUrl).orEmpty()
                    }.getOrDefault("")
                    val mergedCookie = listOf(streamCookie, pageCookie)
                      .filter { it.isNotBlank() }
                      .distinct()
                      .joinToString("; ")
                    val rawHeaders = request?.requestHeaders.orEmpty().toMutableMap()
                    if (rawHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                      rawHeaders["User-Agent"] = cachedUa
                    }
                    val stream = StreamSnifferFilter.inspect(
                      rawUrl = reqUrl,
                      requestHeaders = rawHeaders,
                      pageUrl = pageUrl,
                      pageTitle = pageTitle,
                      cookie = mergedCookie,
                    ) ?: DetectedStream(
                      url = reqUrl,
                      isHls = reqUrl.contains(".m3u8", ignoreCase = true),
                      referer = pageUrl,
                      userAgent = cachedUa,
                      cookie = mergedCookie,
                      title = pageTitle.ifBlank { "Web Stream" },
                      sourcePageUrl = pageUrl,
                    )
                    view?.post {
                      detectedStream = stream
                      onDirectStreamDetected(stream.url)
                      onDirectStreamDetectedMeta(stream)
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
          .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val activeStream = detectedStream
        if (activeStream != null) {
          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(16.dp))
              .background(Color(0xE6059669))
              .border(0.8.dp, Color(0xFF6EE7B7), RoundedCornerShape(16.dp))
              .clickable {
                onDirectStreamDetected(activeStream.url)
                onDirectStreamDetectedMeta(activeStream)
              }
              .padding(horizontal = 9.dp, vertical = 5.dp)
              .testTag("web_play_stream_pill"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              Icons.Filled.PlayArrow,
              contentDescription = "Play stream on both",
              tint = Color.White,
              modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
              "Stream",
              color = Color.White,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (enableCinemaVideoLock) {
          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(16.dp))
              .background(if (isVideoLocked) Color(0xD94F46E5) else Color(0xCC131926))
              .border(
                0.8.dp,
                if (isVideoLocked) Color(0xFFA5B4FC) else Color(0x66818CF8),
                RoundedCornerShape(16.dp),
              )
              .clickable {
                val next = lockController.toggle()
                isVideoLocked = next
                handle.setVideoLock(next)
              }
              .padding(horizontal = 9.dp, vertical = 5.dp)
              .testTag("web_video_lock_pill"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = if (isVideoLocked) Icons.Filled.Web else Icons.Filled.SmartDisplay,
              contentDescription = if (isVideoLocked) "Show full webpage" else "Lock video only",
              tint = Color.White,
              modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
              text = if (isVideoLocked) "Page" else "Video",
              color = Color.White,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
            )
          }
        }

        Row(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xCC131926))
            .border(0.8.dp, Color(0x66818CF8), RoundedCornerShape(16.dp))
            .clickable { handle.reload() }
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("web_reload_pill"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Filled.Refresh,
            contentDescription = "Reload page",
            tint = Color.White,
            modifier = Modifier.size(13.dp),
          )
          Spacer(Modifier.width(2.dp))
          Text(
            "Reload",
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }

        if (onToggleFullscreen != null) {
          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(16.dp))
              .background(if (isFullscreen) Color(0xD94F46E5) else Color(0xCC131926))
              .border(0.8.dp, Color(0x66818CF8), RoundedCornerShape(16.dp))
              .clickable(onClick = onToggleFullscreen)
              .padding(horizontal = 8.dp, vertical = 5.dp)
              .testTag("web_fullscreen_pill"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
              contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen",
              tint = Color.White,
              modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(2.dp))
            Text(
              text = if (isFullscreen) "Exit" else "Full",
              color = Color.White,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }

    // Fallback self-hosted HTML5 custom fullscreen container when caller doesn't host it above toasts
    val fsView = customFullscreenView
    if (fsView != null && onCustomFullscreenViewChanged == null) {
      AndroidView(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black),
        factory = { fsView },
      )
    }
  }
}

private const val MOBILE_CHROME_UA =
  "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

private const val WEB_VIDEO_SYNC_BRIDGE_JS = """
(function(){
  if (window.__csBridgeInstalled) { try { window.__csScanVideos && window.__csScanVideos(); } catch(_){} return; }
  window.__csBridgeInstalled = true;
  var autoLockEnabled = __CS_AUTO_LOCK__;
  var activePoll = null;
  var waitTimer = null;
  var goTimer = null;
  var stateTimer = null;
  var pendingState = null;
  var lastScanAt = 0;

  // Startup bounce filter (2500ms) + remote-command echo suppression (1800ms)
  var bridgeStartMs = Date.now();
  var ignoreEventsUntilMs = 0;
  var userGestureUntilMs = 0;

  // Real currentTime stall watchdog (>1200ms stuck -> 'stall', >=400ms advancing -> 'stall_recovered')
  var lastAdvancedTimeSec = -1;
  var lastAdvancedWallMs = 0;
  var advancingSinceWallMs = 0;
  var stallReported = false;

  // Cinema Video Lock state
  var lockedTargetEl = null;
  var lockedAncestors = [];
  var userUnlocked = false;
  var styleInjected = false;

  function ensureCinemaLockCss() {
    if (styleInjected) return;
    styleInjected = true;
    try {
      var st = document.createElement('style');
      st.id = '__cs_cinema_lock_style';
      st.textContent = '${WebCinemaLockController.CINEMA_LOCK_CSS}';
      (document.head || document.documentElement).appendChild(st);
    } catch (_) {}
  }

  function clearCinemaLock() {
    try {
      document.documentElement && document.documentElement.classList.remove('${WebCinemaLockController.LOCKED_PAGE_CLASS}');
      document.body && document.body.classList.remove('${WebCinemaLockController.LOCKED_PAGE_CLASS}');
      if (lockedTargetEl) {
        lockedTargetEl.classList.remove('${WebCinemaLockController.LOCKED_CLASS}');
        lockedTargetEl = null;
      }
      for (var i = 0; i < lockedAncestors.length; i++) {
        lockedAncestors[i].classList.remove('${WebCinemaLockController.LOCKED_ANCESTOR_CLASS}');
      }
      lockedAncestors = [];
      if (window.CineSyncWebVideo && window.CineSyncWebVideo.onLockChanged) {
        window.CineSyncWebVideo.onLockChanged(false);
      }
    } catch (_) {}
  }

  function findPrimaryIframe() {
    try {
      var frames = document.querySelectorAll('iframe');
      var best = null;
      var bestArea = 0;
      for (var i = 0; i < frames.length; i++) {
        var f = frames[i];
        var src = (f.getAttribute('src') || '').toLowerCase();
        if (src.indexOf('doubleclick') >= 0 || src.indexOf('ad') >= 0 && src.indexOf('player') < 0 && src.indexOf('embed') < 0) continue;
        var r = f.getBoundingClientRect ? f.getBoundingClientRect() : { width: f.clientWidth || 0, height: f.clientHeight || 0 };
        var w = r.width || 0;
        var h = r.height || 0;
        if (w < ${WebCinemaLockController.MIN_VIDEO_WIDTH_PX} || h < 100) continue;
        var area = w * h;
        if (area > bestArea) { bestArea = area; best = f; }
      }
      return best;
    } catch (_) { return null; }
  }

  function applyCinemaLock(el) {
    if (!el) return;
    try {
      ensureCinemaLockCss();
      clearCinemaLock();
      // Promote only if element lives inside main document
      if (el.ownerDocument !== document) {
        var frameEl = null;
        var frames = document.querySelectorAll('iframe');
        for (var j = 0; j < frames.length; j++) {
          try { if (frames[j].contentDocument === el.ownerDocument) { frameEl = frames[j]; break; } } catch (_) {}
        }
        if (frameEl) el = frameEl;
      }
      lockedTargetEl = el;
      el.classList.add('${WebCinemaLockController.LOCKED_CLASS}');
      var p = el.parentElement;
      while (p && p !== document.body && p !== document.documentElement) {
        p.classList.add('${WebCinemaLockController.LOCKED_ANCESTOR_CLASS}');
        lockedAncestors.push(p);
        p = p.parentElement;
      }
      document.documentElement && document.documentElement.classList.add('${WebCinemaLockController.LOCKED_PAGE_CLASS}');
      document.body && document.body.classList.add('${WebCinemaLockController.LOCKED_PAGE_CLASS}');
      if (window.CineSyncWebVideo && window.CineSyncWebVideo.onLockChanged) {
        window.CineSyncWebVideo.onLockChanged(true);
      }
    } catch (_) {}
  }

  window.cinesyncSetVideoLock = function(enabled) {
    if (!enabled) {
      userUnlocked = true;
      clearCinemaLock();
      return;
    }
    userUnlocked = false;
    var target = findPrimaryVideo() || findPrimaryIframe();
    if (target) applyCinemaLock(target);
  };

  window.cinesyncSuppressEcho = function(ms) {
    var dur = Math.max(400, Number(ms) || 1800);
    ignoreEventsUntilMs = Math.max(ignoreEventsUntilMs, Date.now() + dur);
    if (stateTimer) { clearTimeout(stateTimer); stateTimer = null; pendingState = null; }
  };

  try {
    document.addEventListener('pointerdown', function() { userGestureUntilMs = Date.now() + 2500; }, true);
    document.addEventListener('touchstart', function() { userGestureUntilMs = Date.now() + 2500; }, true);
  } catch (_) {}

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

  function shouldIgnoreStateEvent() {
    var now = Date.now();
    if (now < ignoreEventsUntilMs) return true;
    var isUser = now < userGestureUntilMs;
    if (!isUser && (now - bridgeStartMs) < 2500) return true;
    return false;
  }

  function emitStateDebounced(name, v) {
    if (shouldIgnoreStateEvent()) {
      if (stateTimer) { clearTimeout(stateTimer); stateTimer = null; pendingState = null; }
      return;
    }
    if (pendingState === name) return;
    if (stateTimer) { clearTimeout(stateTimer); stateTimer = null; }
    pendingState = name;
    stateTimer = setTimeout(function() {
      stateTimer = null;
      var toSend = pendingState;
      pendingState = null;
      if (!toSend || Date.now() < ignoreEventsUntilMs) return;
      emit(toSend, v);
    }, 450);
  }

  function stopPoll() {
    if (activePoll) { clearInterval(activePoll); activePoll = null; }
    if (waitTimer) { clearTimeout(waitTimer); waitTimer = null; }
    if (stateTimer) { clearTimeout(stateTimer); stateTimer = null; pendingState = null; }
  }

  function startPoll(v) {
    stopPoll();
    lastAdvancedTimeSec = (v && isFinite(v.currentTime)) ? v.currentTime : -1;
    lastAdvancedWallMs = Date.now();
    advancingSinceWallMs = 0;
    activePoll = setInterval(function() {
      try {
        var target = findPrimaryVideo() || v;
        if (!target || target.paused || target.ended) {
          if (stallReported) { stallReported = false; emit('stall_recovered', target || v); }
          stopPoll();
          return;
        }
        var now = Date.now();
        var cur = isFinite(target.currentTime) ? target.currentTime : 0;
        if (lastAdvancedTimeSec < 0 || cur > lastAdvancedTimeSec + 0.025) {
          lastAdvancedTimeSec = cur;
          lastAdvancedWallMs = now;
          if (stallReported) {
            if (advancingSinceWallMs <= 0) {
              advancingSinceWallMs = now;
            } else if ((now - advancingSinceWallMs) >= 400) {
              stallReported = false;
              emit('stall_recovered', target);
            }
          } else {
            advancingSinceWallMs = now;
          }
        } else {
          advancingSinceWallMs = 0;
          if (!stallReported && (now - lastAdvancedWallMs) > 1200) {
            stallReported = true;
            emit('stall', target);
          }
        }
        emit('time', target);
      } catch (_) { stopPoll(); }
    }, 500);
  }

  function hookVideo(v) {
    if (!v || v.__csHooked) return;
    v.__csHooked = true;
    v.addEventListener('play', function() {
      if (v === findPrimaryVideo()) {
        if (autoLockEnabled && !userUnlocked) applyCinemaLock(v);
        emitStateDebounced('play', v);
        startPoll(v);
      }
    });
    v.addEventListener('pause', function() {
      if (v === findPrimaryVideo()) {
        stopPoll();
        emitStateDebounced('pause', v);
      }
    });
    v.addEventListener('seeked', function() {
      if (v === findPrimaryVideo() && Date.now() >= ignoreEventsUntilMs) {
        emit('seeked', v);
      }
    });
    v.addEventListener('waiting', function() {
      if (v !== findPrimaryVideo()) return;
      if (waitTimer) clearTimeout(waitTimer);
      waitTimer = setTimeout(function() {
        if (!v.paused && !v.ended && Date.now() >= ignoreEventsUntilMs) {
          stallReported = true;
          emit('waiting', v);
        }
      }, 400);
    });
    v.addEventListener('playing', function() {
      if (v !== findPrimaryVideo()) return;
      if (waitTimer) { clearTimeout(waitTimer); waitTimer = null; }
      if (autoLockEnabled && !userUnlocked) applyCinemaLock(v);
      if (stallReported) { stallReported = false; emit('stall_recovered', v); }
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
      window.cinesyncSuppressEcho(1800);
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
      window.cinesyncSuppressEcho(1800);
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
      window.cinesyncSuppressEcho(1800);
      var targetMs = Math.max(0, Number(exactMs) || 0);
      var waitMs = Math.max(0, Math.min(2000, Number(delayMs) || 0));
      var startWall = (window.performance && performance.now) ? performance.now() : Date.now();
      var fire = function() {
        goTimer = null;
        try {
          window.cinesyncSuppressEcho(1800);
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
