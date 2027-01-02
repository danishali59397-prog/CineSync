package com.example.flagship

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CinemaCoral
import java.net.URLEncoder

private const val DEFAULT_HOME_URL = "https://www.google.com"
private val BrowserBg = Color(0xFF0B0F1A)
private val ToolbarBg = Color(0xFF101624)
private val AddressBg = Color(0xFF172033)
private val IndigoAccent = Color(0xFF6366F1)

private val BLOCKED_REDIRECT_SCHEMES = listOf("intent://", "market://", "tel:", "mailto:", "sms:", "whatsapp://")
private val POPUP_AD_HOSTS = listOf("doubleclick.net", "popads.", "popcash.", "propellerads.", "adsterra.", "exoclick.")

/**
 * Pure helper to convert user input into either a valid HTTPS URL or a Google search URL.
 */
internal fun resolveBrowserUrl(rawInput: String): String {
  val trimmed = rawInput.trim()
  if (trimmed.isEmpty()) return DEFAULT_HOME_URL
  val lower = trimmed.lowercase()
  if (lower.startsWith("http://") || lower.startsWith("https://")) return trimmed
  val looksLikeDomain = !trimmed.contains(' ') && trimmed.contains('.')
  return if (looksLikeDomain) {
    "https://$trimmed"
  } else {
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    "https://www.google.com/search?q=$encoded"
  }
}

/**
 * Chrome-style isolated in-app movie browser and video stream sniffer.
 * - Auto-loads https://www.google.com so the screen is never blank/black.
 * - Detects `.m3u8`, `.mp4`, `.mkv`, and `.webm` streams with Referer, User-Agent, and Cookie headers.
 * - Strictly destroys its WebView (`stopLoading()`, `loadUrl("about:blank")`, `clearHistory()`,
 *   `removeAllViews()`, `destroy()`) on close or before starting ExoPlayer.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebStreamSnifferSheet(
  visible: Boolean,
  initialUrl: String = DEFAULT_HOME_URL,
  isExpanded: Boolean = false,
  onToggleExpand: () -> Unit = {},
  onPlayStream: (DetectedStream) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return

  val startUrl = initialUrl.takeIf { it.isNotBlank() } ?: DEFAULT_HOME_URL
  var addressField by remember(startUrl) { mutableStateOf(TextFieldValue(startUrl)) }
  var currentPageUrl by remember(startUrl) { mutableStateOf(startUrl) }
  var currentPageTitle by remember { mutableStateOf("") }
  var loadProgress by remember { mutableIntStateOf(0) }
  var isPageLoading by remember { mutableStateOf(false) }
  var canGoBack by remember { mutableStateOf(false) }
  var canGoForward by remember { mutableStateOf(false) }
  var showStreamPicker by remember { mutableStateOf(false) }
  var html5VideoActive by remember { mutableStateOf(false) }

  val detectedStreams = remember { mutableStateListOf<DetectedStream>() }
  var snifferWebView by remember { mutableStateOf<WebView?>(null) }
  val keyboardController = LocalSoftwareKeyboardController.current

  fun recordDetectedStream(stream: DetectedStream) {
    if (detectedStreams.none { it.url == stream.url }) {
      detectedStreams.add(0, stream)
    }
  }

  fun destroySnifferWebView() {
    snifferWebView?.apply {
      runCatching {
        stopLoading()
        loadUrl("about:blank")
        clearHistory()
        removeAllViews()
        destroy()
      }
    }
    snifferWebView = null
  }

  BackHandler {
    val wv = snifferWebView
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else {
      destroySnifferWebView()
      onDismiss()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      destroySnifferWebView()
    }
  }

  fun navigate(rawInput: String) {
    val target = resolveBrowserUrl(rawInput)
    addressField = TextFieldValue(target)
    currentPageUrl = target
    detectedStreams.clear()
    showStreamPicker = false
    snifferWebView?.loadUrl(target)
  }

  fun inspectDomForVideos(view: WebView?) {
    if (view == null) return
    val js = """
      (function(){
        var urls = [];
        document.querySelectorAll('video, source').forEach(function(el){
          var s = el.currentSrc || el.src || el.getAttribute('src');
          if (s && s.indexOf('http') === 0) urls.push(s);
        });
        return urls.join('\n');
      })();
    """.trimIndent()
    runCatching {
      view.evaluateJavascript(js) { raw ->
        val cleaned = raw?.trim()?.trim('"')?.replace("\\n", "\n")?.replace("\\u003d", "=")?.replace("\\u0026", "&").orEmpty()
        if (cleaned.isNotBlank() && cleaned != "null") {
          val ua = runCatching { view.settings.userAgentString }.getOrDefault("")
          cleaned.lines().map { it.trim() }.filter { it.startsWith("http") }.forEach { url ->
            val streamCookie = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
            val pageCookie = runCatching { CookieManager.getInstance().getCookie(currentPageUrl).orEmpty() }.getOrDefault("")
            val mergedCookie = listOf(streamCookie, pageCookie).filter { it.isNotBlank() }.distinct().joinToString("; ")
            val hit = StreamSnifferFilter.inspect(
              rawUrl = url,
              requestHeaders = buildMap {
                if (ua.isNotBlank()) put("User-Agent", ua)
                if (currentPageUrl.isNotBlank()) put("Referer", currentPageUrl)
                val origin = PlaybackSourceRouter.originFromUrl(currentPageUrl)
                if (origin.isNotBlank()) put("Origin", origin)
              },
              pageUrl = currentPageUrl,
              pageTitle = currentPageTitle,
              cookie = mergedCookie,
            )
            if (hit != null) {
              recordDetectedStream(hit)
            }
          }
        }
      }
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(BrowserBg),
  ) {
    // Compact Chrome-style Browser Toolbar (40.dp height)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(40.dp)
        .background(ToolbarBg)
        .padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = { snifferWebView?.goBack() },
        enabled = canGoBack,
        modifier = Modifier.size(30.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Back",
          tint = if (canGoBack) Color.White else Color(0xFF475569),
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(
        onClick = { snifferWebView?.goForward() },
        enabled = canGoForward,
        modifier = Modifier.size(30.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
          contentDescription = "Forward",
          tint = if (canGoForward) Color.White else Color(0xFF475569),
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(
        onClick = {
          if (isPageLoading) snifferWebView?.stopLoading() else snifferWebView?.reload()
        },
        modifier = Modifier.size(30.dp),
      ) {
        Icon(
          imageVector = if (isPageLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
          contentDescription = if (isPageLoading) "Stop" else "Reload",
          tint = Color(0xFFE2E8F0),
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(
        onClick = { navigate(DEFAULT_HOME_URL) },
        modifier = Modifier.size(30.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Home,
          contentDescription = "Home",
          tint = Color(0xFFE2E8F0),
          modifier = Modifier.size(16.dp),
        )
      }

      // Smart URL / Google Search bar (local state, zero cursor jump)
      Row(
        modifier = Modifier
          .weight(1f)
          .height(32.dp)
          .clip(RoundedCornerShape(9.dp))
          .background(AddressBg)
          .border(0.7.dp, Color(0x406366F1), RoundedCornerShape(9.dp))
          .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
          if (addressField.text.isEmpty()) {
            Text(
              text = "Search Google or enter website URL...",
              color = Color(0xFF94A3B8),
              fontSize = 11.5.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          BasicTextField(
            value = addressField,
            onValueChange = { addressField = it },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
            cursorBrush = SolidColor(IndigoAccent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(
              onGo = {
                keyboardController?.hide()
                navigate(addressField.text)
              },
            ),
            modifier = Modifier.fillMaxWidth(),
          )
        }
        if (addressField.text.isNotEmpty()) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Clear URL",
            tint = Color(0xFF94A3B8),
            modifier = Modifier
              .size(14.dp)
              .clickable { addressField = TextFieldValue("") },
          )
        }
      }

      IconButton(
        onClick = {
          val pageUrl = currentPageUrl.ifBlank { startUrl }
          val pageTitle = currentPageTitle.ifBlank { pageUrl.substringAfter("://").substringBefore('/') }
          destroySnifferWebView()
          onPlayStream(DetectedStream(url = pageUrl, isHls = false, referer = pageUrl, title = pageTitle))
          onDismiss()
        },
        modifier = Modifier.size(30.dp),
      ) {
        Text("🎬", fontSize = 14.sp)
      }
      IconButton(
        onClick = onToggleExpand,
        modifier = Modifier.size(30.dp),
      ) {
        Icon(
          imageVector = if (isExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
          contentDescription = if (isExpanded) "Collapse Browser" else "Expand Browser",
          tint = Color(0xFFA5B4FC),
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(
        onClick = {
          destroySnifferWebView()
          onDismiss()
        },
        modifier = Modifier.size(30.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = "Close Web Browser",
          tint = Color.White,
          modifier = Modifier.size(16.dp),
        )
      }
    }

    // Slim 2.dp horizontal indigo progress bar
    if (isPageLoading && loadProgress in 1..99) {
      LinearProgressIndicator(
        progress = { loadProgress / 100f },
        color = IndigoAccent,
        trackColor = Color(0xFF172033),
        modifier = Modifier
          .fillMaxWidth()
          .height(2.dp),
      )
    } else {
      HorizontalDivider(color = Color(0x226366F1), thickness = 0.6.dp)
    }

    // Properly bounded visible WebView container
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .background(BrowserBg),
    ) {
      AndroidView(
        factory = { ctx ->
          WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.WHITE)
            settings.apply {
              javaScriptEnabled = true
              domStorageEnabled = true
              databaseEnabled = true
              loadWithOverviewMode = true
              useWideViewPort = true
              mediaPlaybackRequiresUserGesture = true
              mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
              setSupportMultipleWindows(false)
              javaScriptCanOpenWindowsAutomatically = false
              cacheMode = WebSettings.LOAD_DEFAULT
              // Strip "; wv" so websites treat this as standard Mobile Chrome
              userAgentString = userAgentString.replace("; wv", "")
            }
            val cachedUaRef = java.util.concurrent.atomic.AtomicReference(settings.userAgentString.orEmpty())
            val cachedUrlRef = java.util.concurrent.atomic.AtomicReference(startUrl)
            val cachedTitleRef = java.util.concurrent.atomic.AtomicReference("")
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
              override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
                isPageLoading = newProgress in 1..99
              }

              override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                  cachedTitleRef.set(title)
                  currentPageTitle = title
                }
              }

              override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
              ): Boolean = false // Block pop-up ad windows
            }

            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
              ): Boolean {
                val url = request?.url?.toString().orEmpty()
                val lower = url.lowercase()
                if (BLOCKED_REDIRECT_SCHEMES.any { lower.startsWith(it) }) return true
                if (POPUP_AD_HOSTS.any { lower.contains(it) }) return true
                return !(lower.startsWith("http://") || lower.startsWith("https://"))
              }

              override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                isPageLoading = true
                if (!url.isNullOrBlank() && url != "about:blank") {
                  cachedUrlRef.set(url)
                  currentPageUrl = url
                  addressField = TextFieldValue(url)
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
              }

              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isPageLoading = false
                loadProgress = 100
                if (!url.isNullOrBlank() && url != "about:blank") {
                  cachedUrlRef.set(url)
                  currentPageUrl = url
                  addressField = TextFieldValue(url)
                }
                val title = view?.title.orEmpty()
                if (title.isNotBlank()) {
                  cachedTitleRef.set(title)
                  currentPageTitle = title
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
                inspectDomForVideos(view)
              }

              override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (!url.isNullOrBlank() && url != "about:blank") {
                  cachedUrlRef.set(url)
                }
              }

              override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
              ): WebResourceResponse? {
                val reqUrl = request?.url?.toString().orEmpty()
                val safePageUrl = cachedUrlRef.get().ifBlank { startUrl }
                val safePageTitle = cachedTitleRef.get()
                val safeUa = cachedUaRef.get()
                val streamCookie = runCatching { CookieManager.getInstance().getCookie(reqUrl).orEmpty() }.getOrDefault("")
                val pageCookie = runCatching { CookieManager.getInstance().getCookie(safePageUrl).orEmpty() }.getOrDefault("")
                val mergedCookie = listOf(streamCookie, pageCookie).filter { it.isNotBlank() }.distinct().joinToString("; ")
                val reqHeaders = request?.requestHeaders.orEmpty().toMutableMap()
                if (reqHeaders.keys.none { it.equals("Referer", ignoreCase = true) } && safePageUrl.isNotBlank()) {
                  reqHeaders["Referer"] = safePageUrl
                }
                if (reqHeaders.keys.none { it.equals("Origin", ignoreCase = true) }) {
                  val origin = PlaybackSourceRouter.originFromUrl(safePageUrl)
                  if (origin.isNotBlank()) reqHeaders["Origin"] = origin
                }
                if (reqHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) } && safeUa.isNotBlank()) {
                  reqHeaders["User-Agent"] = safeUa
                }
                val hit = StreamSnifferFilter.inspect(
                  rawUrl = reqUrl,
                  requestHeaders = reqHeaders,
                  pageUrl = safePageUrl,
                  pageTitle = safePageTitle,
                  cookie = mergedCookie,
                )
                if (hit != null) {
                  view?.post { recordDetectedStream(hit) }
                }
                return super.shouldInterceptRequest(view, request)
              }
            }

            addJavascriptInterface(
              object {
                @android.webkit.JavascriptInterface
                fun onStreamDetected(url: String, title: String) {
                  val cookie = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
                  val hit = StreamSnifferFilter.inspect(
                    rawUrl = url,
                    requestHeaders = mapOf("Referer" to currentPageUrl),
                    pageUrl = currentPageUrl,
                    pageTitle = title.ifBlank { currentPageTitle },
                    cookie = cookie,
                  )
                  if (hit != null) {
                    post { recordDetectedStream(hit) }
                  }
                }

                @android.webkit.JavascriptInterface
                fun onVideoActive() {
                  post { html5VideoActive = true }
                }
              },
              "CineSyncSniffer",
            )

            snifferWebView = this
            loadUrl(startUrl)
          }
        },
        modifier = Modifier.fillMaxSize(),
      )

      // Stream picker list when multiple streams are detected
      if (showStreamPicker && detectedStreams.size > 1) {
        Surface(
          color = Color(0xF5101624),
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(0.8.dp, IndigoAccent),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 12.dp, end = 12.dp, bottom = 58.dp)
            .fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(8.dp)) {
            detectedStreams.take(5).forEachIndexed { idx, stream ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(8.dp))
                  .clickable {
                    showStreamPicker = false
                    destroySnifferWebView()
                    onPlayStream(stream)
                    onDismiss()
                  }
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = CinemaCoral, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "${if (stream.isHls) "HLS" else "VIDEO"} • ${stream.title}",
                  color = Color.White,
                  fontSize = 12.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              }
              if (idx < minOf(detectedStreams.lastIndex, 4)) {
                HorizontalDivider(color = Color(0x1FFFFFFF), thickness = 0.5.dp)
              }
            }
          }
        }
      }

      // Floating "Play Stream on Both" pill
      if (detectedStreams.isNotEmpty()) {
        val topStream = detectedStreams.first()
        Surface(
          color = Color(0xF0131926),
          shape = RoundedCornerShape(999.dp),
          border = BorderStroke(1.dp, CinemaCoral),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
            .clickable {
              if (detectedStreams.size > 1) {
                showStreamPicker = !showStreamPicker
              } else {
                destroySnifferWebView()
                onPlayStream(topStream)
                onDismiss()
              }
            },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Bolt,
              contentDescription = null,
              tint = CinemaCoral,
              modifier = Modifier.size(17.dp),
            )
            Text(
              text = if (detectedStreams.size > 1) {
                "Play Stream on Both (${detectedStreams.size} found)"
              } else {
                "Play Stream on Both (${if (topStream.isHls) "HLS" else "MP4"})"
              },
              color = Color.White,
              fontSize = 12.5.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
