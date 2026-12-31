package com.example.flagship

import android.annotation.SuppressLint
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CinemaCoral

/**
 * Isolated on-demand Web Movie Sniffer sheet.
 * Detects playable `.m3u8` / `.mp4` streams via [StreamSnifferFilter] and strictly destroys
 * its temporary WebView (`stopLoading()`, `loadUrl("about:blank")`, `destroy()`) on close or
 * before starting ExoPlayer so 4GB devices never hold two WebViews in RAM.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebStreamSnifferSheet(
  visible: Boolean,
  onPlayStream: (DetectedStream) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return
  BackHandler(onBack = onDismiss)

  var addressText by remember { mutableStateOf("https://") }
  var currentPageUrl by remember { mutableStateOf("") }
  var currentPageTitle by remember { mutableStateOf("") }
  var detectedStream by remember { mutableStateOf<DetectedStream?>(null) }
  var snifferWebView by remember { mutableStateOf<WebView?>(null) }
  val keyboardController = LocalSoftwareKeyboardController.current

  fun destroySnifferWebView() {
    snifferWebView?.apply {
      runCatching {
        stopLoading()
        loadUrl("about:blank")
        clearHistory()
        destroy()
      }
    }
    snifferWebView = null
  }

  DisposableEffect(Unit) {
    onDispose {
      destroySnifferWebView()
    }
  }

  fun navigateTo(raw: String) {
    val clean = raw.trim()
    if (clean.isEmpty()) return
    val url = if (clean.startsWith("http://") || clean.startsWith("https://")) clean else "https://$clean"
    detectedStream = null
    currentPageUrl = url
    snifferWebView?.loadUrl(url)
  }

  Surface(
    color = Color(0xF20C111C),
    modifier = modifier.fillMaxSize(),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top address bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Rounded.Language,
          contentDescription = null,
          tint = Color(0xFF94A3B8),
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Row(
          modifier = Modifier
            .weight(1f)
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF141B2B))
            .border(0.8.dp, Color(0x336366F1), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          BasicTextField(
            value = addressText,
            onValueChange = { addressText = it },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
            cursorBrush = SolidColor(Color(0xFF6366F1)),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(
              onGo = {
                keyboardController?.hide()
                navigateTo(addressText)
              },
            ),
            modifier = Modifier.fillMaxWidth(),
          )
        }
        Spacer(Modifier.width(4.dp))
        IconButton(
          onClick = {
            destroySnifferWebView()
            onDismiss()
          },
          modifier = Modifier.size(34.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close Web Sniffer",
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      // Isolated sniffer WebView
      Box(modifier = Modifier.weight(1f)) {
        AndroidView(
          factory = { ctx ->
            WebView(ctx).apply {
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.mediaPlaybackRequiresUserGesture = true
              settings.cacheMode = WebSettings.LOAD_DEFAULT
              webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                  super.onPageFinished(view, url)
                  if (!url.isNullOrBlank() && url != "about:blank") {
                    currentPageUrl = url
                    currentPageTitle = view?.title.orEmpty()
                  }
                }

                override fun shouldInterceptRequest(
                  view: WebView?,
                  request: WebResourceRequest?,
                ): WebResourceResponse? {
                  val reqUrl = request?.url?.toString().orEmpty()
                  val hit = StreamSnifferFilter.inspect(
                    rawUrl = reqUrl,
                    requestHeaders = request?.requestHeaders.orEmpty(),
                    pageUrl = currentPageUrl,
                    pageTitle = currentPageTitle,
                  )
                  if (hit != null) {
                    view?.post { detectedStream = hit }
                  }
                  return super.shouldInterceptRequest(view, request)
                }
              }
              snifferWebView = this
            }
          },
          modifier = Modifier.fillMaxSize(),
        )

        // Sleek "Play Stream on Both" pill when a playable stream is detected
        detectedStream?.let { stream ->
          Surface(
            color = Color(0xE6131926),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, CinemaCoral),
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
              .clickable {
                destroySnifferWebView()
                onPlayStream(stream)
                onDismiss()
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = CinemaCoral,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Play Stream on Both (${if (stream.isHls) "HLS" else "MP4"})",
                color = Color.White,
                fontSize = 13.sp,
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
}
