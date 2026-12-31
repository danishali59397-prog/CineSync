package com.example.stream

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.StreamQualityPreset
import com.example.sync.SyncJson
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.roundToInt

/**
 * Zero-bloat WebRTC P2P engine powered by Android's built-in Chromium RTCPeerConnection.
 * - NO native libwebrtc bloat (0 KB added to APK, ideal for 4GB RAM / 64GB phones).
 * - Host's selected content:// movie is served strictly to its own WebView origin via
 *   shouldInterceptRequest with HTTP 206 Partial Content + constant-time ephemeral token.
 * - Signaling (SDP Offer/Answer + ICE) travels exclusively over CineSync's AES-256-GCM relay.
 * - Zero video bytes ever touch the public MQTT broker!
 * - Enforces Slow-Net quality caps via RTCRtpSender.setParameters() and reports 10s NAT blocks.
 */
class WebRtcP2pHandle {
  internal var webView: WebView? = null
  internal var localToken: String = ""
  internal var activeHostMovieUri: Uri? = null

  fun startHostOffer(quality: StreamQualityPreset) {
    val bitrateBps = quality.maxBitrateKbps * 1000
    val scale = quality.scaleDownBy
    webView?.post {
      webView?.evaluateJavascript("csStartHost($bitrateBps, $scale)", null)
    }
  }

  fun applyRemoteOffer(sdp: String, quality: StreamQualityPreset) {
    val escaped = SyncJson.escapeJson(sdp)
    webView?.post {
      webView?.evaluateJavascript("csHandleOffer(\"$escaped\")", null)
    }
  }

  fun applyRemoteAnswer(sdp: String) {
    val escaped = SyncJson.escapeJson(sdp)
    webView?.post {
      webView?.evaluateJavascript("csHandleAnswer(\"$escaped\")", null)
    }
  }

  fun addIceCandidate(candidateJson: String) {
    val escaped = SyncJson.escapeJson(candidateJson)
    webView?.post {
      webView?.evaluateJavascript("csAddIce(\"$escaped\")", null)
    }
  }

  fun setQuality(quality: StreamQualityPreset) {
    val bitrateBps = quality.maxBitrateKbps * 1000
    val scale = quality.scaleDownBy
    webView?.post {
      webView?.evaluateJavascript("csSetQuality($bitrateBps, $scale)", null)
    }
  }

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

  fun release() {
    webView?.post {
      webView?.apply {
        evaluateJavascript("csDestroy()", null)
        stopLoading()
        removeJavascriptInterface("CineSyncP2P")
        destroy()
      }
      webView = null
      activeHostMovieUri = null
      localToken = ""
    }
  }
}

private class WebRtcJsBridge(
  private val onSignal: (kind: String, payload: String) -> Unit,
  private val onState: (state: String, posMs: Long, durMs: Long) -> Unit,
  private val onStats: (rttMs: Long, lossPercent: Double) -> Unit,
  private val onNatBlocked: () -> Unit,
) {
  @JavascriptInterface
  fun onSignalEvent(kind: String, payload: String) {
    onSignal(kind, payload)
  }

  @JavascriptInterface
  fun onPlaybackState(state: String, currentSec: Double, durationSec: Double) {
    onState(
      state,
      (currentSec * 1000.0).roundToInt().toLong().coerceAtLeast(0L),
      (durationSec * 1000.0).roundToInt().toLong().coerceAtLeast(0L),
    )
  }

  @JavascriptInterface
  fun onNetworkStats(rttMs: Double, lossPercent: Double) {
    onStats(rttMs.toLong().coerceAtLeast(0L), lossPercent.coerceIn(0.0, 100.0))
  }

  @JavascriptInterface
  fun onNatTimeout() {
    onNatBlocked()
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebRtcP2pVideoHost(
  isHost: Boolean,
  hostMovieUri: String,
  qualityPreset: StreamQualityPreset,
  turnConfig: TurnServerConfig,
  handle: WebRtcP2pHandle,
  onSignal: (kind: String, payload: String) -> Unit,
  onPlaybackState: (state: String, posMs: Long, durMs: Long) -> Unit,
  onNetworkStats: (rttMs: Long, lossPercent: Double) -> Unit,
  onNatBlocked: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestOnSignal by rememberUpdatedState(onSignal)
  val latestOnPlaybackState by rememberUpdatedState(onPlaybackState)
  val latestOnNetworkStats by rememberUpdatedState(onNetworkStats)
  val latestOnNatBlocked by rememberUpdatedState(onNatBlocked)

  DisposableEffect(Unit) {
    onDispose {
      handle.release()
    }
  }

  AndroidView(
    modifier = modifier,
    factory = { ctx ->
      val token = ByteArray(16).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }
      handle.localToken = token
      handle.activeHostMovieUri = if (isHost && hostMovieUri.isNotBlank()) {
        runCatching { Uri.parse(hostMovieUri) }.getOrNull()
      } else {
        null
      }

      val iceJson = buildIceServersJson(turnConfig)
      val hasTurn = turnConfig.isValid && turnConfig.url.lowercase().startsWith("turn")
      val html = buildWebRtcHtml(
        isHost = isHost,
        localMovieToken = token,
        iceServersJson = iceJson,
        hasTurn = hasTurn,
        initialBitrateBps = qualityPreset.maxBitrateKbps * 1000,
        initialScaleDown = qualityPreset.scaleDownBy,
      )

      WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.BLACK)
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = false
          mediaPlaybackRequiresUserGesture = false
          allowFileAccess = false
          allowContentAccess = false
          mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
          cacheMode = WebSettings.LOAD_NO_CACHE
        }
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
          override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true

          override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
          ): WebResourceResponse? {
            val reqUri = request?.url ?: return null
            if (reqUri.host != VIRTUAL_HOST || reqUri.path != "/movie") return null
            val providedToken = reqUri.getQueryParameter("token").orEmpty()
            val expected = handle.localToken
            val valid = expected.isNotEmpty() && MessageDigest.isEqual(
              providedToken.toByteArray(Charsets.UTF_8),
              expected.toByteArray(Charsets.UTF_8),
            )
            val movieUri = handle.activeHostMovieUri
            if (!valid || movieUri == null) {
              return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
            }
            return serveContentUriRange(ctx, movieUri, request.requestHeaders["Range"] ?: request.requestHeaders["range"])
          }
        }
        val bridge = WebRtcJsBridge(
          onSignal = { k, p -> post { latestOnSignal(k, p) } },
          onState = { st, pos, dur -> post { latestOnPlaybackState(st, pos, dur) } },
          onStats = { rtt, loss -> post { latestOnNetworkStats(rtt, loss) } },
          onNatBlocked = { post { latestOnNatBlocked() } },
        )
        addJavascriptInterface(bridge, "CineSyncP2P")
        handle.webView = this
        loadDataWithBaseURL("https://$VIRTUAL_HOST/", html, "text/html", "UTF-8", null)
      }
    },
    update = { webView ->
      handle.webView = webView
      if (isHost && hostMovieUri.isNotBlank()) {
        handle.activeHostMovieUri = runCatching { Uri.parse(hostMovieUri) }.getOrNull()
      }
    },
  )
}

private const val VIRTUAL_HOST = "local.cinesync.invalid"

private fun serveContentUriRange(
  context: Context,
  uri: Uri,
  rangeHeader: String?,
): WebResourceResponse {
  return try {
    val mime = context.contentResolver.getType(uri)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
    val totalSize = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    val parsed = HttpRangeParser.parse(rangeHeader, totalSize)
    val rawStream = context.contentResolver.openInputStream(uri)
      ?: return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), null)

    when (parsed) {
      HttpRangeParser.Result.Unsatisfiable -> {
        rawStream.close()
        WebResourceResponse(
          "text/plain",
          "UTF-8",
          416,
          "Range Not Satisfiable",
          mapOf("Content-Range" to "bytes */${totalSize.coerceAtLeast(0L)}"),
          null,
        )
      }
      HttpRangeParser.Result.FullContent -> {
        val headers = LinkedHashMap<String, String>()
        headers["Accept-Ranges"] = "bytes"
        if (totalSize > 0L) headers["Content-Length"] = totalSize.toString()
        WebResourceResponse(mime, null, 200, "OK", headers, rawStream)
      }
      is HttpRangeParser.Result.Partial -> {
        val r = parsed.range
        skipStreamBytes(rawStream, r.start)
        val headers = mapOf(
          "Accept-Ranges" to "bytes",
          "Content-Range" to "bytes ${r.start}-${r.end}/$totalSize",
          "Content-Length" to r.contentLength.toString(),
        )
        WebResourceResponse(mime, null, 206, "Partial Content", headers, rawStream)
      }
    }
  } catch (_: Throwable) {
    WebResourceResponse("text/plain", "UTF-8", 500, "Stream Error", emptyMap(), null)
  }
}

private fun skipStreamBytes(stream: InputStream, count: Long) {
  var rem = count
  val scratch = ByteArray(16 * 1024)
  while (rem > 0L) {
    val skipped = stream.skip(rem)
    if (skipped > 0L) {
      rem -= skipped
    } else {
      val read = stream.read(scratch, 0, minOf(rem, scratch.size.toLong()).toInt())
      if (read <= 0) break
      rem -= read
    }
  }
}

private fun buildIceServersJson(turn: TurnServerConfig): String {
  val list = StringBuilder("[{\"urls\":\"stun:stun.l.google.com:19302\"}")
  val safeUrl = TurnServerConfig.sanitizeUrl(turn.url)
  if (safeUrl != null) {
    list.append(",{\"urls\":\"").append(SyncJson.escapeJson(safeUrl)).append('"')
    if (turn.username.isNotBlank()) {
      list.append(",\"username\":\"").append(SyncJson.escapeJson(turn.username)).append('"')
    }
    if (turn.credential.isNotBlank()) {
      list.append(",\"credential\":\"").append(SyncJson.escapeJson(turn.credential)).append('"')
    }
    list.append('}')
  }
  list.append(']')
  return list.toString()
}

private fun buildWebRtcHtml(
  isHost: Boolean,
  localMovieToken: String,
  iceServersJson: String,
  hasTurn: Boolean,
  initialBitrateBps: Int,
  initialScaleDown: Double,
): String {
  val videoSrc = if (isHost) "https://$VIRTUAL_HOST/movie?token=$localMovieToken" else ""
  return """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
      <style>
        html,body,video{margin:0;padding:0;width:100%;height:100%;background:#000;object-fit:contain;overflow:hidden;display:block;}
      </style>
    </head>
    <body>
      <video id="v" playsinline ${if (isHost) "src=\"$videoSrc\" preload=\"metadata\"" else "autoplay"}></video>
      <script>
        var v = document.getElementById('v');
        var pc = null;
        var hasTurn = $hasTurn;
        var natTimer = null;
        var statsTimer = null;
        var iceSent = 0;
        var prevPacketsSent = 0;
        var prevPacketsLost = 0;
        var iceConfig = { iceServers: $iceServersJson };

        function clearNatTimer() {
          if (natTimer) { clearTimeout(natTimer); natTimer = null; }
        }
        function startNatTimer() {
          clearNatTimer();
          natTimer = setTimeout(function() {
            if (pc && pc.iceConnectionState !== 'connected' && pc.iceConnectionState !== 'completed') {
              if (!hasTurn && window.CineSyncP2P) {
                window.CineSyncP2P.onNatTimeout();
              }
            }
          }, 10000);
        }
        function ensurePc() {
          if (pc) return pc;
          pc = new RTCPeerConnection(iceConfig);
          iceSent = 0;
          pc.onicecandidate = function(e) {
            if (e.candidate && iceSent < 22 && window.CineSyncP2P) {
              iceSent++;
              window.CineSyncP2P.onSignalEvent('ice', JSON.stringify(e.candidate));
            }
          };
          pc.oniceconnectionstatechange = function() {
            var st = pc.iceConnectionState;
            if (window.CineSyncP2P) window.CineSyncP2P.onPlaybackState('ice_' + st, v.currentTime || 0, v.duration || 0);
            if (st === 'connected' || st === 'completed') {
              clearNatTimer();
              startStatsLoop();
            } else if (st === 'failed' && !hasTurn) {
              clearNatTimer();
              if (window.CineSyncP2P) window.CineSyncP2P.onNatTimeout();
            }
          };
          pc.ontrack = function(e) {
            if (!$isHost && e.streams && e.streams[0]) {
              v.srcObject = e.streams[0];
              v.play().catch(function(){});
            }
          };
          startNatTimer();
          return pc;
        }
        function applyQualityParams(bitrateBps, scaleDown) {
          if (!pc) return;
          pc.getSenders().forEach(function(sender) {
            if (sender.track && sender.track.kind === 'video') {
              try {
                var params = sender.getParameters() || {};
                if (!params.encodings || !params.encodings.length) params.encodings = [{}];
                params.encodings[0].maxBitrate = bitrateBps;
                params.encodings[0].scaleResolutionDownBy = scaleDown;
                sender.setParameters(params).catch(function(){});
              } catch (_) {}
            }
          });
        }
        function startStatsLoop() {
          if (statsTimer) clearInterval(statsTimer);
          statsTimer = setInterval(function() {
            if (!pc) return;
            pc.getStats().then(function(report) {
              var rttMs = 0;
              var lossPct = 0;
              report.forEach(function(s) {
                if (s.type === 'candidate-pair' && s.state === 'succeeded' && s.currentRoundTripTime) {
                  rttMs = s.currentRoundTripTime * 1000;
                }
                if (s.type === 'outbound-rtp' && s.kind === 'video' && s.packetsSent >= 0) {
                  var dSent = Math.max(0, s.packetsSent - prevPacketsSent);
                  prevPacketsSent = s.packetsSent;
                  if (dSent > 0 && s.retransmittedPacketsSent >= 0) {
                    lossPct = Math.min(100, (s.retransmittedPacketsSent / Math.max(1, s.packetsSent)) * 100);
                  }
                }
                if (s.type === 'remote-inbound-rtp' && s.kind === 'video' && s.packetsLost >= 0) {
                  var dLost = Math.max(0, s.packetsLost - prevPacketsLost);
                  prevPacketsLost = s.packetsLost;
                  if (dLost > 0) lossPct = Math.max(lossPct, Math.min(100, dLost * 4));
                }
              });
              if (window.CineSyncP2P) window.CineSyncP2P.onNetworkStats(rttMs, lossPct);
            }).catch(function(){});
          }, 3000);
        }
        function csStartHost(bitrateBps, scaleDown) {
          var peer = ensurePc();
          try {
            var capture = v.captureStream ? v.captureStream() : (v.mozCaptureStream ? v.mozCaptureStream() : null);
            if (!capture) {
              if (window.CineSyncP2P) window.CineSyncP2P.onNatTimeout();
              return;
            }
            capture.getTracks().forEach(function(t) { peer.addTrack(t, capture); });
            applyQualityParams(bitrateBps || $initialBitrateBps, scaleDown || $initialScaleDown);
            peer.createOffer().then(function(offer) {
              return peer.setLocalDescription(offer).then(function() {
                if (window.CineSyncP2P) window.CineSyncP2P.onSignalEvent('offer', offer.sdp);
              });
            }).catch(function() {
              if (window.CineSyncP2P) window.CineSyncP2P.onNatTimeout();
            });
          } catch (_) {
            if (window.CineSyncP2P) window.CineSyncP2P.onNatTimeout();
          }
        }
        function csHandleOffer(sdp) {
          var peer = ensurePc();
          peer.setRemoteDescription({ type: 'offer', sdp: sdp }).then(function() {
            return peer.createAnswer();
          }).then(function(answer) {
            return peer.setLocalDescription(answer).then(function() {
              if (window.CineSyncP2P) window.CineSyncP2P.onSignalEvent('answer', answer.sdp);
            });
          }).catch(function(){});
        }
        function csHandleAnswer(sdp) {
          if (!pc) return;
          pc.setRemoteDescription({ type: 'answer', sdp: sdp }).catch(function(){});
        }
        function csAddIce(candidateJson) {
          if (!pc) return;
          try {
            var obj = JSON.parse(candidateJson);
            pc.addIceCandidate(new RTCIceCandidate(obj)).catch(function(){});
          } catch (_) {}
        }
        function csSetQuality(bitrateBps, scaleDown) { applyQualityParams(bitrateBps, scaleDown); }
        function csPlay() { v.play().catch(function(){}); }
        function csPause() { v.pause(); }
        function csSeek(sec) { if ($isHost && isFinite(sec)) v.currentTime = sec; }
        function csDestroy() {
          clearNatTimer();
          if (statsTimer) { clearInterval(statsTimer); statsTimer = null; }
          if (pc) { try { pc.close(); } catch (_) {} pc = null; }
          try { v.pause(); v.removeAttribute('src'); v.load(); } catch (_) {}
        }
        v.ontimeupdate = function() {
          if (window.CineSyncP2P) {
            window.CineSyncP2P.onPlaybackState(v.paused ? 'paused' : 'playing', v.currentTime || 0, v.duration || 0);
          }
        };
      </script>
    </body>
    </html>
  """.trimIndent()
}
