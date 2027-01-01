package com.example.flagship

import android.annotation.SuppressLint
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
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
 * - Uses Mobile Chrome User-Agent without "; wv".
 * - Allows direct touch pass-through so users can tap Play / Resume / HIN audio inside the player.
 * - Smoothly scrolls the primary <video> element into view after page load.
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

  LaunchedEffect(url, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (url.isNotBlank() && loadedUrl != url) {
      loadedUrl = url
      wv.loadUrl(url)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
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
          isClickable = true
          isFocusable = true
          isFocusableInTouchMode = true
          setBackgroundColor(android.graphics.Color.BLACK)
          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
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
          }

          webViewClient = object : WebViewClient() {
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
              // Non-destructive cleanup: hide top website chrome/search bar and frame the movie player
              val frameJs = """
                (function(){
                  try {
                    if (!document.getElementById('cs-web-clean-css')) {
                      var style = document.createElement('style');
                      style.id = 'cs-web-clean-css';
                      style.textContent = 'header, nav, .navbar, .site-header { display: none !important; } body { margin: 0 !important; padding: 0 !important; background: #000 !important; }';
                      document.head && document.head.appendChild(style);
                    }
                    var target = document.querySelector('video, iframe[src*="player"], iframe[src*="embed"]');
                    if (!target) {
                      var iframes = document.querySelectorAll('iframe');
                      var bestArea = 0;
                      for (var i = 0; i < iframes.length; i++) {
                        var r = iframes[i].getBoundingClientRect();
                        var area = r.width * r.height;
                        if (area > bestArea) { bestArea = area; target = iframes[i]; }
                      }
                    }
                    if (target && target.scrollIntoView) {
                      target.scrollIntoView({ behavior: 'smooth', block: 'start' });
                    }
                  } catch (e) {}
                })();
              """.trimIndent()
              runCatching { view?.evaluateJavascript(frameJs, null) }
            }
          }

          webViewRef = this
          if (url.isNotBlank()) {
            loadedUrl = url
            loadUrl(url)
          }
        }
      },
      modifier = Modifier.fillMaxSize(),
    )
  }
}
