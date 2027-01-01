package com.example.flagship

import android.annotation.SuppressLint
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

private val BLOCKED_MAIN_SCHEMES = listOf("intent://", "market://", "tel:", "mailto:", "sms:", "whatsapp://")
private val BLOCKED_MAIN_AD_HOSTS = listOf("doubleclick.net", "popads.", "popcash.", "propellerads.", "adsterra.", "exoclick.")

/**
 * Main-screen WebView player for `WatchMode.WEB_PAGE` (e.g. https://hdplay4u.net/watch/...).
 * - Blocks ad/tracker/pop-under domains via [WebAdBlocker] while returning `null` for all
 *   normal and media/HLS requests so Chromium streams natively at full speed.
 * - Uses hardware acceleration (`LAYER_TYPE_HARDWARE`), `offscreenPreRaster = true`,
 *   `RenderPriority.HIGH`, `onResume()`, and `resumeTimers()`.
 * - Skips scroll-lock/pinning on Cloudflare/security verification challenge pages.
 * - Shows a thin 2.dp top loading bar (< 100%) and subtle "Loading movie..." pill (< 70%).
 * - Provides a compact 1-tap `↻ Reload` corner pill.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MainWebPagePlayer(
  url: String,
  modifier: Modifier = Modifier,
) {
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var loadedUrl by remember { mutableStateOf<String?>(null) }
  var loadProgress by remember { mutableIntStateOf(0) }
  var customView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  LaunchedEffect(url, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    wv.onResume()
    wv.resumeTimers()
    if (url.isNotBlank() && loadedUrl != url) {
      loadedUrl = url
      loadProgress = 5
      wv.loadUrl(url)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      runCatching { customViewCallback?.onCustomViewHidden() }
      customView = null
      customViewCallback = null
      webViewRef?.apply {
        runCatching {
          stopLoading()
          loadUrl("about:blank")
          clearHistory()
          removeAllViews()
          destroy()
        }
      }
      webViewRef = null
      loadedUrl = null
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(Color.Black),
  ) {
    AndroidView(
      factory = { ctx ->
        WebView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
          setLayerType(View.LAYER_TYPE_HARDWARE, null)
          isClickable = true
          isFocusable = true
          isFocusableInTouchMode = true
          setBackgroundColor(android.graphics.Color.BLACK)
          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            offscreenPreRaster = true
            @Suppress("DEPRECATION")
            setRenderPriority(WebSettings.RenderPriority.HIGH)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            userAgentString = userAgentString.replace("; wv", "")
          }
          CookieManager.getInstance().setAcceptCookie(true)
          CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

          webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              loadProgress = newProgress
            }

            override fun onCreateWindow(
              view: WebView?,
              isDialog: Boolean,
              isUserGesture: Boolean,
              resultMsg: Message?,
            ): Boolean = false

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
              if (customView != null) {
                callback?.onCustomViewHidden()
                return
              }
              customView = view
              customViewCallback = callback
            }

            override fun onHideCustomView() {
              customViewCallback?.onCustomViewHidden()
              customView = null
              customViewCallback = null
            }
          }

          webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): WebResourceResponse? {
              val reqUrl = request?.url?.toString().orEmpty()
              if (WebAdBlocker.shouldBlock(reqUrl)) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
              }
              return null // Native Chromium streaming at full speed
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val reqUrl = request?.url?.toString().orEmpty()
              val lower = reqUrl.lowercase()
              if (BLOCKED_MAIN_SCHEMES.any { lower.startsWith(it) }) return true
              if (BLOCKED_MAIN_AD_HOSTS.any { lower.contains(it) }) return true
              return !(lower.startsWith("http://") || lower.startsWith("https://"))
            }

            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
              super.onPageFinished(view, finishedUrl)
              loadProgress = 100
              val isolateJs = """
                (function(){
                  function isChallengePage(){
                    try {
                      var t = (document.title || '').toLowerCase();
                      var b = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
                      var combined = t + ' ' + b;
                      if (combined.indexOf('performing security verification') !== -1 ||
                          combined.indexOf('just a moment') !== -1 ||
                          combined.indexOf('checking your browser') !== -1 ||
                          combined.indexOf('cf-turnstile') !== -1 ||
                          combined.indexOf('verify you are human') !== -1) {
                        return true;
                      }
                      if (document.querySelector('iframe[src*="challenges.cloudflare.com"], .cf-turnstile, #challenge-form, #cf-wrapper')) {
                        return true;
                      }
                      return false;
                    } catch (e) { return false; }
                  }
                  function removeLockCss(){
                    var old = document.getElementById('cs-lock-scroll-css');
                    if (old && old.parentNode) old.parentNode.removeChild(old);
                  }
                  function isolate(){
                    try {
                      if (isChallengePage()) {
                        removeLockCss();
                        return false;
                      }
                      var el = document.querySelector('video, iframe[src*="player"], iframe[src*="embed"]');
                      if (!el) {
                        var iframes = document.querySelectorAll('iframe');
                        var bestArea = 0;
                        for (var i = 0; i < iframes.length; i++) {
                          var src = (iframes[i].getAttribute('src') || '').toLowerCase();
                          if (src.indexOf('challenges.cloudflare.com') !== -1 || src.indexOf('turnstile') !== -1) continue;
                          var r = iframes[i].getBoundingClientRect();
                          var a = r.width * r.height;
                          if (a > bestArea) { bestArea = a; el = iframes[i]; }
                        }
                      }
                      if (!el) return false;
                      if (el.tagName === 'VIDEO') {
                        el.preload = 'auto';
                      }
                      if (!document.getElementById('cs-lock-scroll-css')) {
                        var st = document.createElement('style');
                        st.id = 'cs-lock-scroll-css';
                        st.textContent = 'html, body { overflow: hidden !important; height: 100vh !important; width: 100vw !important; margin: 0 !important; padding: 0 !important; background: #000 !important; } header, nav, .navbar, .site-header { display: none !important; }';
                        (document.head || document.documentElement).appendChild(st);
                      }
                      var container = el;
                      var p = el.parentElement;
                      while (p && p !== document.body && p !== document.documentElement) {
                        if (p.querySelector && p.querySelector('h1')) break;
                        var pr = p.getBoundingClientRect ? p.getBoundingClientRect() : null;
                        if (pr && pr.height > 0 && pr.height <= window.innerHeight * 0.95) {
                          container = p;
                        }
                        p = p.parentElement;
                      }
                      container.style.setProperty('position', 'fixed', 'important');
                      container.style.setProperty('top', '0', 'important');
                      container.style.setProperty('left', '0', 'important');
                      container.style.setProperty('right', '0', 'important');
                      container.style.setProperty('bottom', '0', 'important');
                      container.style.setProperty('width', '100vw', 'important');
                      container.style.setProperty('height', '100vh', 'important');
                      container.style.setProperty('max-width', '100vw', 'important');
                      container.style.setProperty('max-height', '100vh', 'important');
                      container.style.setProperty('margin', '0', 'important');
                      container.style.setProperty('padding', '0', 'important');
                      container.style.setProperty('z-index', '2147483647', 'important');
                      container.style.setProperty('background', '#000', 'important');
                      container.style.setProperty('pointer-events', 'auto', 'important');
                      if (el.tagName === 'VIDEO') {
                        el.style.setProperty('width', '100%', 'important');
                        el.style.setProperty('height', '100%', 'important');
                        el.style.setProperty('object-fit', 'contain', 'important');
                      }
                      return true;
                    } catch (e) { return false; }
                  }
                  if (!isolate() && window.MutationObserver) {
                    var obs = new MutationObserver(function(){
                      if (isolate()) obs.disconnect();
                    });
                    obs.observe(document.documentElement, { childList: true, subtree: true });
                    setTimeout(function(){ try { obs.disconnect(); } catch(e){} }, 30000);
                  }
                })();
              """.trimIndent()
              runCatching { view?.evaluateJavascript(isolateJs, null) }
            }
          }

          onResume()
          resumeTimers()
          webViewRef = this
          if (url.isNotBlank()) {
            loadedUrl = url
            loadProgress = 5
            loadUrl(url)
          }
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    // Thin non-blocking 2.dp horizontal progress bar along top edge while loading
    if (loadProgress in 1..99) {
      LinearProgressIndicator(
        progress = { loadProgress / 100f },
        color = Color(0xFF6366F1),
        trackColor = Color(0x331E293B),
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .height(2.dp),
      )
    }

    // Subtle non-blocking "Loading movie..." pill until progress >= 70%
    if (loadProgress in 1 until 70) {
      Surface(
        color = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.18f)),
        modifier = Modifier
          .align(Alignment.Center),
      ) {
        Text(
          text = "Loading movie...",
          color = Color.White,
          fontSize = 11.5.sp,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }
    }

    // Compact 1-tap Reload corner pill (TopStart so it never overlaps TopEnd Full pill)
    Surface(
      onClick = {
        loadProgress = 5
        webViewRef?.reload()
      },
      color = Color.Black.copy(alpha = 0.62f),
      shape = RoundedCornerShape(12.dp),
      border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.22f)),
      modifier = Modifier
        .align(Alignment.TopStart)
        .padding(8.dp),
    ) {
      Text(
        text = "↻ Reload",
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
      )
    }

    // Honest non-blocking status pill for cross-origin third-party embeds
    Surface(
      color = Color.Black.copy(alpha = 0.60f),
      shape = RoundedCornerShape(12.dp),
      border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 8.dp, start = 12.dp, end = 12.dp),
    ) {
      Text(
        text = "Embed Mode (Manual Sync) • Paste .m3u8/.mp4 for Auto-Sync",
        color = Color(0xFFE2E8F0),
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      )
    }

    // Render fullscreen custom view if user taps the site player's own fullscreen button
    customView?.let { cv ->
      AndroidView(
        factory = {
          (cv.parent as? ViewGroup)?.removeView(cv)
          cv
        },
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black),
      )
    }
  }
}
