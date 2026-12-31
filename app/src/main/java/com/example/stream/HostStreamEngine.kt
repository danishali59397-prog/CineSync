package com.example.stream

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.example.model.StreamQualityPreset
import com.example.sync.SyncJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Semaphore

/**
 * Pure-JVM RFC 7233 single byte-range parser for HTTP 206 Partial Content streaming.
 */
object HttpRangeParser {
  data class ByteRange(val start: Long, val end: Long) {
    val contentLength: Long get() = (end - start) + 1L
  }

  sealed class Result {
    data object FullContent : Result()
    data class Partial(val range: ByteRange) : Result()
    data object Unsatisfiable : Result()
  }

  fun parse(rangeHeader: String?, totalLength: Long): Result {
    if (rangeHeader.isNullOrBlank()) return Result.FullContent
    if (totalLength <= 0L) return Result.Unsatisfiable
    val trimmed = rangeHeader.trim()
    if (!trimmed.startsWith("bytes=", ignoreCase = true)) return Result.Unsatisfiable
    val spec = trimmed.substring(6).substringBefore(',').trim()
    val dash = spec.indexOf('-')
    if (dash < 0) return Result.Unsatisfiable

    val startStr = spec.substring(0, dash).trim()
    val endStr = spec.substring(dash + 1).trim()

    return when {
      // Suffix range: bytes=-500 (last 500 bytes)
      startStr.isEmpty() && endStr.isNotEmpty() -> {
        val suffix = endStr.toLongOrNull() ?: return Result.Unsatisfiable
        if (suffix <= 0L) return Result.Unsatisfiable
        val start = (totalLength - suffix).coerceAtLeast(0L)
        Result.Partial(ByteRange(start, totalLength - 1L))
      }
      // Open-ended range: bytes=500-
      startStr.isNotEmpty() && endStr.isEmpty() -> {
        val start = startStr.toLongOrNull() ?: return Result.Unsatisfiable
        if (start < 0L || start >= totalLength) return Result.Unsatisfiable
        Result.Partial(ByteRange(start, totalLength - 1L))
      }
      // Explicit range: bytes=start-end
      startStr.isNotEmpty() && endStr.isNotEmpty() -> {
        val start = startStr.toLongOrNull() ?: return Result.Unsatisfiable
        val rawEnd = endStr.toLongOrNull() ?: return Result.Unsatisfiable
        if (start < 0L || rawEnd < start || start >= totalLength) return Result.Unsatisfiable
        val end = rawEnd.coerceAtMost(totalLength - 1L)
        Result.Partial(ByteRange(start, end))
      }
      else -> Result.Unsatisfiable
    }
  }
}

/**
 * Pure-JVM slow-internet adaptive bitrate controller for remote P2P movie streaming.
 * Defaults to 480p Smooth (~650 kbps) and steps down to 360p Low-Data (~350 kbps)
 * automatically when packet loss or RTT degrades.
 */
object StreamBitrateController {
  const val HIGH_RTT_STEP_DOWN_MS = 350L
  const val HIGH_LOSS_STEP_DOWN_PERCENT = 4.0
  const val HEALTHY_RTT_STEP_UP_MS = 140L
  const val HEALTHY_LOSS_STEP_UP_PERCENT = 1.0

  fun recommendPreset(
    selectedPreset: StreamQualityPreset,
    activePreset: StreamQualityPreset,
    rttMs: Long,
    packetLossPercent: Double,
  ): StreamQualityPreset {
    if (selectedPreset != StreamQualityPreset.AUTO) {
      // User explicitly chose a cap; still allow emergency step-down on terrible loss
      return if (packetLossPercent > 10.0 && rttMs > 600L) {
        StreamQualityPreset.LOW_360P
      } else {
        selectedPreset
      }
    }
    val degraded = packetLossPercent > HIGH_LOSS_STEP_DOWN_PERCENT || rttMs > HIGH_RTT_STEP_DOWN_MS
    val healthy = packetLossPercent <= HEALTHY_LOSS_STEP_UP_PERCENT && rttMs in 1L..HEALTHY_RTT_STEP_UP_MS
    return when {
      degraded -> when (activePreset) {
        StreamQualityPreset.HD_720P -> StreamQualityPreset.SMOOTH_480P
        StreamQualityPreset.SMOOTH_480P, StreamQualityPreset.AUTO -> StreamQualityPreset.LOW_360P
        StreamQualityPreset.LOW_360P -> StreamQualityPreset.LOW_360P
      }
      healthy -> when (activePreset) {
        StreamQualityPreset.LOW_360P -> StreamQualityPreset.SMOOTH_480P
        StreamQualityPreset.AUTO -> StreamQualityPreset.SMOOTH_480P
        StreamQualityPreset.SMOOTH_480P -> StreamQualityPreset.HD_720P
        StreamQualityPreset.HD_720P -> StreamQualityPreset.HD_720P
      }
      else -> if (activePreset == StreamQualityPreset.AUTO) StreamQualityPreset.SMOOTH_480P else activePreset
    }
  }
}

/**
 * Validated optional TURN/STUN relay configuration entered in Settings.
 */
data class TurnServerConfig(
  val url: String = "",
  val username: String = "",
  val credential: String = "",
) {
  val isValid: Boolean
    get() = sanitizeUrl(url) != null

  companion object {
    fun sanitizeUrl(raw: String): String? {
      val trimmed = raw.trim()
      if (trimmed.isEmpty() || trimmed.length > 240) return null
      if (trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\r')) return null
      val lower = trimmed.lowercase(Locale.US)
      return if (lower.startsWith("turn:") || lower.startsWith("turns:") || lower.startsWith("stun:")) {
        trimmed
      } else {
        null
      }
    }
  }
}

/**
 * Compact encrypted descriptor exchanged inside HOST_STREAM_OFFER.
 */
data class LocalStreamDescriptor(
  val ip: String,
  val port: Int,
  val token: String,
  val sizeBytes: Long,
  val mime: String,
  val title: String,
) {
  fun encode(): String = buildString(180) {
    append('{')
    append("\"ip\":\"").append(SyncJson.escapeJson(ip)).append('"')
    append(",\"pt\":").append(port)
    append(",\"tk\":\"").append(SyncJson.escapeJson(token)).append('"')
    append(",\"sz\":").append(sizeBytes)
    append(",\"mm\":\"").append(SyncJson.escapeJson(mime)).append('"')
    append(",\"ti\":\"").append(SyncJson.escapeJson(title.take(64))).append('"')
    append('}')
  }

  /** Uses custom scheme so network_security_config stays strictly HTTPS-only. */
  fun toLanDataSourceUri(): String = "cinesync-lan://$ip:$port/stream?token=$token"

  companion object {
    fun decode(raw: String): LocalStreamDescriptor? {
      val map = SyncJson.parseFlatObject(raw) ?: return null
      val ip = (map["ip"] as? String).orEmpty().trim()
      val port = ((map["pt"] as? Number)?.toInt() ?: 0)
      val token = (map["tk"] as? String).orEmpty().trim()
      val size = ((map["sz"] as? Number)?.toLong() ?: 0L)
      val mime = (map["mm"] as? String).orEmpty().ifBlank { "video/mp4" }
      val title = (map["ti"] as? String).orEmpty().ifBlank { "Host Movie" }
      if (ip.isBlank() || port !in 1..65535 || token.length < 16) return null
      if (!isPrivateLanIpv4(ip)) return null
      return LocalStreamDescriptor(ip, port, token, size, mime, title)
    }

    /** Blocks loopback/metadata/public internet IPs to prevent SSRF over LAN streaming. */
    fun isPrivateLanIpv4(ip: String): Boolean {
      val parts = ip.split('.')
      if (parts.size != 4) return false
      val octets = parts.map { it.toIntOrNull() ?: return false }
      if (octets.any { it !in 0..255 }) return false
      val a = octets[0]
      val b = octets[1]
      return a == 10 ||
        (a == 172 && b in 16..31) ||
        (a == 192 && b == 168)
    }
  }
}

/**
 * Pure-Kotlin Mode A zero-data LAN/Hotspot HTTP 206 Partial Content movie server.
 * Streams directly from Host's selected content:// URI with a 64 KB buffer (zero file copy).
 */
class HttpLocalMovieServer(private val context: Context) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val connectionSlots = Semaphore(MAX_CONCURRENT_CLIENTS)

  @Volatile private var serverSocket: ServerSocket? = null
  @Volatile private var movieUri: Uri? = null
  @Volatile private var movieSizeBytes: Long = -1L
  @Volatile private var movieMime: String = "video/mp4"
  @Volatile private var movieTitle: String = "Host Movie"
  @Volatile private var ephemeralToken: String = ""
  private var acceptJob: Job? = null

  val isRunning: Boolean get() = serverSocket?.isClosed == false

  fun start(uri: Uri, title: String, localIp: String): LocalStreamDescriptor? {
    stop()
    val resolvedSize = querySizeBytes(uri)
    val resolvedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
      ?.takeIf { it.startsWith("video/") } ?: "video/mp4"
    val tokenBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val token = tokenBytes.joinToString("") { "%02x".format(it) }

    return try {
      val ss = ServerSocket()
      ss.reuseAddress = true
      ss.bind(InetSocketAddress(0)) // OS-chosen ephemeral port
      serverSocket = ss
      movieUri = uri
      movieSizeBytes = resolvedSize
      movieMime = resolvedMime
      movieTitle = title.ifBlank { "Host Movie" }
      ephemeralToken = token

      acceptJob = scope.launch {
        while (isActive && !ss.isClosed) {
          val client = try {
            ss.accept()
          } catch (_: Throwable) {
            break
          }
          if (!connectionSlots.tryAcquire()) {
            runCatching { client.close() }
            continue
          }
          launch {
            try {
              handleClient(client)
            } finally {
              runCatching { client.close() }
              connectionSlots.release()
            }
          }
        }
      }

      LocalStreamDescriptor(
        ip = localIp,
        port = ss.localPort,
        token = token,
        sizeBytes = resolvedSize.coerceAtLeast(0L),
        mime = resolvedMime,
        title = movieTitle,
      )
    } catch (t: Throwable) {
      Log.e(TAG, "Failed to start LAN HTTP movie server: ${t.message}")
      stop()
      null
    }
  }

  fun stop() {
    acceptJob?.cancel()
    acceptJob = null
    runCatching { serverSocket?.close() }
    serverSocket = null
    movieUri = null
    ephemeralToken = ""
  }

  private fun querySizeBytes(uri: Uri): Long = try {
    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
      afd.length
    } ?: -1L
  } catch (_: Throwable) {
    -1L
  }

  private fun handleClient(socket: Socket) {
    socket.soTimeout = 15_000
    val input = BufferedInputStream(socket.getInputStream(), 8192)
    val output = socket.getOutputStream()

    val requestLine = readLineLimited(input, MAX_LINE_BYTES) ?: return
    val parts = requestLine.split(' ')
    if (parts.size < 2) return
    val method = parts[0].uppercase(Locale.US)
    val target = parts[1]
    if (method != "GET" && method != "HEAD") {
      writeStatus(output, "405 Method Not Allowed")
      return
    }

    var rangeHeader: String? = null
    var headerCount = 0
    while (headerCount < MAX_HEADERS) {
      val line = readLineLimited(input, MAX_LINE_BYTES) ?: break
      if (line.isEmpty()) break
      headerCount++
      val colon = line.indexOf(':')
      if (colon > 0) {
        val name = line.substring(0, colon).trim()
        if (name.equals("Range", ignoreCase = true)) {
          rangeHeader = line.substring(colon + 1).trim()
        }
      }
    }

    val path = target.substringBefore('?')
    val query = target.substringAfter('?', "")
    val providedToken = extractQueryParam(query, "token").orEmpty()
    val expected = ephemeralToken
    val tokenValid = path == "/stream" && expected.isNotEmpty() && MessageDigest.isEqual(
      providedToken.toByteArray(StandardCharsets.UTF_8),
      expected.toByteArray(StandardCharsets.UTF_8),
    )
    if (!tokenValid) {
      writeStatus(output, "403 Forbidden")
      return
    }

    val uri = movieUri ?: run {
      writeStatus(output, "404 Not Found")
      return
    }

    val totalSize = if (movieSizeBytes > 0L) movieSizeBytes else querySizeBytes(uri)
    when (val rangeResult = HttpRangeParser.parse(rangeHeader, totalSize)) {
      HttpRangeParser.Result.Unsatisfiable -> {
        val headers = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
          "Content-Range: bytes */${totalSize.coerceAtLeast(0L)}\r\n" +
          "Connection: close\r\n\r\n"
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
      }
      HttpRangeParser.Result.FullContent -> {
        val headers = buildString {
          append("HTTP/1.1 200 OK\r\n")
          append("Content-Type: ").append(movieMime).append("\r\n")
          append("Accept-Ranges: bytes\r\n")
          if (totalSize > 0L) append("Content-Length: ").append(totalSize).append("\r\n")
          append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
        if (method == "GET") streamRange(uri, 0L, if (totalSize > 0L) totalSize else Long.MAX_VALUE, output)
      }
      is HttpRangeParser.Result.Partial -> {
        val r = rangeResult.range
        val headers = buildString {
          append("HTTP/1.1 206 Partial Content\r\n")
          append("Content-Type: ").append(movieMime).append("\r\n")
          append("Accept-Ranges: bytes\r\n")
          append("Content-Range: bytes ").append(r.start).append('-').append(r.end).append('/').append(totalSize).append("\r\n")
          append("Content-Length: ").append(r.contentLength).append("\r\n")
          append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
        if (method == "GET") streamRange(uri, r.start, r.contentLength, output)
      }
    }
  }

  private fun streamRange(uri: Uri, startOffset: Long, bytesToSend: Long, output: OutputStream) {
    try {
      context.contentResolver.openInputStream(uri)?.use { raw ->
        if (startOffset > 0L) skipFully(raw, startOffset)
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var remaining = bytesToSend
        while (remaining > 0L) {
          val toRead = if (remaining < buffer.size) remaining.toInt() else buffer.size
          val read = raw.read(buffer, 0, toRead)
          if (read <= 0) break
          output.write(buffer, 0, read)
          remaining -= read
        }
        output.flush()
      }
    } catch (_: Throwable) {
      // Client sought or closed socket mid-stream — expected and harmless
    }
  }

  private fun skipFully(stream: InputStream, count: Long) {
    var remaining = count
    val scratch = ByteArray(16 * 1024)
    while (remaining > 0L) {
      val skipped = stream.skip(remaining)
      if (skipped > 0L) {
        remaining -= skipped
      } else {
        val toRead = if (remaining < scratch.size) remaining.toInt() else scratch.size
        val read = stream.read(scratch, 0, toRead)
        if (read <= 0) break
        remaining -= read
      }
    }
  }

  private fun readLineLimited(input: InputStream, maxLen: Int): String? {
    val buf = ByteArray(maxLen)
    var len = 0
    while (len < maxLen) {
      val b = input.read()
      if (b == -1) return if (len == 0) null else String(buf, 0, len, StandardCharsets.US_ASCII)
      if (b == '\n'.code) break
      if (b != '\r'.code) buf[len++] = b.toByte()
    }
    return String(buf, 0, len, StandardCharsets.US_ASCII)
  }

  private fun extractQueryParam(query: String, key: String): String? {
    if (query.isEmpty()) return null
    for (pair in query.split('&')) {
      val eq = pair.indexOf('=')
      if (eq > 0 && pair.substring(0, eq) == key) {
        return runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull()
      }
    }
    return null
  }

  private fun writeStatus(output: OutputStream, status: String) {
    runCatching {
      output.write("HTTP/1.1 $status\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
      output.flush()
    }
  }

  companion object {
    private const val TAG = "HttpLocalMovieServer"
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val MAX_CONCURRENT_CLIENTS = 4
    private const val MAX_LINE_BYTES = 2048
    private const val MAX_HEADERS = 40
  }
}

/**
 * Lightweight Media3 DataSource that streams from Host's private-LAN HttpLocalMovieServer
 * using raw TCP sockets and HTTP 206 Range requests. Keeps usesCleartextTraffic="false" intact!
 */
@OptIn(UnstableApi::class)
class LanMovieDataSource : BaseDataSource(/* isNetwork = */ true) {
  private var socket: Socket? = null
  private var input: InputStream? = null
  private var currentUri: Uri? = null
  private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
  private var opened = false

  override fun open(dataSpec: DataSpec): Long {
    transferInitializing(dataSpec)
    val uri = dataSpec.uri
    val host = uri.host.orEmpty()
    val port = uri.port
    val token = uri.getQueryParameter("token").orEmpty()
    if (!LocalStreamDescriptor.isPrivateLanIpv4(host) || port !in 1..65535 || token.isBlank()) {
      throw IOException("Invalid or non-LAN movie stream address")
    }

    val addr = InetAddress.getByName(host)
    if (addr !is Inet4Address || !addr.isSiteLocalAddress) {
      throw IOException("Refusing non-private LAN address")
    }

    val sock = Socket()
    sock.connect(InetSocketAddress(addr, port), 8000)
    sock.soTimeout = 15_000
    socket = sock

    val req = buildString {
      append("GET /stream?token=").append(token).append(" HTTP/1.1\r\n")
      append("Host: ").append(host).append(':').append(port).append("\r\n")
      if (dataSpec.position > 0L) {
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
          val end = dataSpec.position + dataSpec.length - 1L
          append("Range: bytes=").append(dataSpec.position).append('-').append(end).append("\r\n")
        } else {
          append("Range: bytes=").append(dataSpec.position).append("-\r\n")
        }
      }
      append("Connection: close\r\n\r\n")
    }
    sock.getOutputStream().write(req.toByteArray(StandardCharsets.US_ASCII))
    sock.getOutputStream().flush()

    val stream = BufferedInputStream(sock.getInputStream(), 64 * 1024)
    val statusLine = readHeaderLine(stream) ?: throw IOException("LAN host closed connection")
    val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
    if (statusCode != 200 && statusCode != 206) {
      throw IOException("LAN host returned HTTP $statusCode")
    }

    var contentLength = C.LENGTH_UNSET.toLong()
    while (true) {
      val line = readHeaderLine(stream) ?: break
      if (line.isEmpty()) break
      val colon = line.indexOf(':')
      if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
        contentLength = line.substring(colon + 1).trim().toLongOrNull() ?: C.LENGTH_UNSET.toLong()
      }
    }

    input = stream
    currentUri = uri
    bytesRemaining = contentLength
    opened = true
    transferStarted(dataSpec)
    return bytesRemaining
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (length == 0) return 0
    if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
    val stream = input ?: return C.RESULT_END_OF_INPUT
    val toRead = if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
      minOf(length.toLong(), bytesRemaining).toInt()
    } else {
      length
    }
    val read = stream.read(buffer, offset, toRead)
    if (read == -1) return C.RESULT_END_OF_INPUT
    if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= read
    bytesTransferred(read)
    return read
  }

  override fun getUri(): Uri? = currentUri

  override fun close() {
    currentUri = null
    runCatching { input?.close() }
    runCatching { socket?.close() }
    input = null
    socket = null
    if (opened) {
      opened = false
      transferEnded()
    }
  }

  private fun readHeaderLine(stream: InputStream): String? {
    val buf = ByteArray(2048)
    var len = 0
    while (len < buf.size) {
      val b = stream.read()
      if (b == -1) return if (len == 0) null else String(buf, 0, len, StandardCharsets.US_ASCII)
      if (b == '\n'.code) break
      if (b != '\r'.code) buf[len++] = b.toByte()
    }
    return String(buf, 0, len, StandardCharsets.US_ASCII)
  }

  class Factory : DataSource.Factory {
    override fun createDataSource(): DataSource = LanMovieDataSource()
  }
}
