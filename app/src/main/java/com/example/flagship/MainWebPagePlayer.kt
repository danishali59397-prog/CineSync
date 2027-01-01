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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView

private val BLOCKED_MAIN_SCHEMES = listOf("intent://", "market://", "tel:", "mailto:", "sms:", "whatsapp://")
private val BLOCKED_MAIN_AD_HOSTS = listOf("doubleclick.net", "popads.", "popcash.", "propellerads.", "adsterra.", "exoclick.")

/**
 * Main-screen WebView player for `WatchMode.WEB_PAGE` (e.g. https://hdplay4u.net/watch/...).
 * - Uses hardware acceleration (`LAYER_TYPE_HARDWARE`), `onResume()`, `resumeTimers()`,
 *   and native Chromium media streaming (`shouldInterceptRequest` returns `null`).
 * - Isolates the movie player container to fill `100vw x 100vh`, locks page scrolling,
 *   and preserves `pointer-events: auto` on all internal buttons (Resume, From start, Play, HIN, CC).
 * - Supports `WebChromeClient.onShowCustomView` / `onHideCustomView`.
 * - Tracks [loadedUrl] so recompositions never reload the page.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MainWebPagePlayer(
  url: String,
  modifier: Modifier = Modifier,
) {
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var loadedUrl by remember { mutableStateOf<String?>(null) }
  var customView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  LaunchedEffect(url, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    wv.onResume()
    wv.resumeTimers()
    if (url.isNotBlank() && loadedUrl != url) {
      loadedUrl = url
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
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            userAgentString = userAgentString.replace("; wv", "")
          }
          CookieManager.getInstance().setAcceptCookie(true)
          CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

          webChromeClient = object : WebChromeClient() {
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
            ): WebResourceResponse? = null // Native Chromium streaming at full speed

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
              // Isolate ONLY the movie player container to 100vw x 100vh, lock scrolling,
              // and preserve pointer-events on all internal controls (Resume, Play, HIN, CC).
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
            loadUrl(url)
          }
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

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
