package com.example.sync

import android.util.Log
import com.example.model.ConnectionState
import com.example.model.RoomSession
import com.example.model.SyncEvent
import com.example.model.TransportMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.spec.SecretKeySpec

/**
 * Zero-setup E2E encrypted transport engine supporting:
 * 1) MQTT 3.1.1 over WSS (OkHttp WebSocket) with automatic broker failover:
 *      - Optional custom wss:// broker URL from Settings
 *      - wss://broker.emqx.io:8084/mqtt
 *      - wss://broker.hivemq.com:8884/mqtt
 *    Includes 15-second PINGREQ keepalive and exponential backoff auto-reconnect.
 * 2) Same-Wi-Fi Direct LAN Sync over TCP (still E2E encrypted with AES-256-GCM!).
 */
class SyncTransportEngine {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket stays open indefinitely
    .pingInterval(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()

  private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
  val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

  private val _activeEndpoint = MutableStateFlow("")
  val activeEndpoint: StateFlow<String> = _activeEndpoint.asStateFlow()

  private val _incomingEvents = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 64)
  val incomingEvents: SharedFlow<SyncEvent> = _incomingEvents.asSharedFlow()

  private val running = AtomicBoolean(false)
  private val packetIdCounter = AtomicInteger(1)
  private val lastPongReceivedMs = AtomicLong(0L)

  private var roomCode: String = ""
  private var topic: String = ""
  private var secretKey: SecretKeySpec? = null
  private var selfSenderId: String = ""

  private var webSocket: WebSocket? = null
  private var reconnectJob: Job? = null
  private var keepAliveJob: Job? = null
  private var lanJob: Job? = null
  private var lanServerSocket: ServerSocket? = null
  private var lanClientSocket: Socket? = null
  private var lanWriter: BufferedWriter? = null
  private val lanLock = Any()

  private var streamBuffer = ByteArray(0)
  private var brokerList: List<String> = DEFAULT_BROKERS
  private var brokerIndex = 0
  private var retryAttempt = 0
  private var isLanMode = false

  fun start(
    session: RoomSession,
    secretKey: SecretKeySpec,
    selfSenderId: String,
    customBrokerUrl: String = "",
  ) {
    stop()
    if (session.isSolo) {
      _connectionState.value = ConnectionState.SOLO
      _activeEndpoint.value = "Offline Solo"
      return
    }
    this.roomCode = RoomCrypto.normalizeRoomCode(session.roomCode)
    this.topic = RoomCrypto.deriveTopic(roomCode)
    this.secretKey = secretKey
    this.selfSenderId = selfSenderId
    this.running.set(true)
    this.retryAttempt = 0
    this.brokerIndex = 0
    this.isLanMode = session.transportMode == TransportMode.LAN_DIRECT

    if (isLanMode) {
      startLan(session)
    } else {
      val cleanCustom = sanitizeWssUrl(customBrokerUrl)
      brokerList = buildList {
        if (cleanCustom != null) add(cleanCustom)
        addAll(DEFAULT_BROKERS.filterNot { it == cleanCustom })
      }
      connectNextBroker(initial = true)
    }
  }

  fun sendEvent(event: SyncEvent) {
    val key = secretKey ?: return
    if (!running.get()) return
    scope.launch {
      try {
        val json = SyncJson.encodeEvent(event)
        val encrypted = RoomCrypto.encrypt(json, key, roomCode)
        if (isLanMode) {
          sendLanLine(encrypted)
        } else {
          val ws = webSocket ?: return@launch
          val payload = encrypted.toByteArray(StandardCharsets.UTF_8)
          val frame = MqttPacketCodec.encodePublish(
            topic = topic,
            payload = payload,
            qos = 0,
            packetId = nextPacketId(),
          )
          ws.send(frame.toByteString())
        }
      } catch (t: Throwable) {
        Log.w(TAG, "Failed to send encrypted event: ${t.message}")
      }
    }
  }

  fun stop() {
    running.set(false)
    reconnectJob?.cancel()
    reconnectJob = null
    keepAliveJob?.cancel()
    keepAliveJob = null
    lanJob?.cancel()
    lanJob = null

    try {
      webSocket?.let { ws ->
        ws.send(MqttPacketCodec.encodeDisconnect().toByteString())
        ws.close(1000, "Leaving room")
      }
    } catch (_: Throwable) {
    }
    webSocket = null
    streamBuffer = ByteArray(0)

    synchronized(lanLock) {
      try {
        lanWriter?.close()
      } catch (_: Throwable) {
      }
      lanWriter = null
      try {
        lanClientSocket?.close()
      } catch (_: Throwable) {
      }
      lanClientSocket = null
      try {
        lanServerSocket?.close()
      } catch (_: Throwable) {
      }
      lanServerSocket = null
    }

    secretKey = null
    _connectionState.value = ConnectionState.DISCONNECTED
    _activeEndpoint.value = ""
  }

  private fun connectNextBroker(initial: Boolean) {
    if (!running.get()) return
    val broker = brokerList[brokerIndex % brokerList.size]
    _connectionState.value = if (initial) ConnectionState.CONNECTING else ConnectionState.RECONNECTING
    _activeEndpoint.value = broker

    streamBuffer = ByteArray(0)
    val request = Request.Builder()
      .url(broker)
      .header("Sec-WebSocket-Protocol", "mqtt")
      .build()

    val clientId = "cs_${selfSenderId.take(10)}_${System.currentTimeMillis() % 100_000}"

    webSocket = httpClient.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          if (!running.get() || webSocket !== this@SyncTransportEngine.webSocket) {
            webSocket.close(1000, "Stale")
            return
          }
          val connectFrame = MqttPacketCodec.encodeConnect(
            clientId = clientId,
            keepAliveSeconds = KEEPALIVE_SECONDS,
            cleanSession = true,
          )
          webSocket.send(connectFrame.toByteString())
          lastPongReceivedMs.set(System.currentTimeMillis())
          startKeepAliveLoop(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
          if (!running.get() || webSocket !== this@SyncTransportEngine.webSocket) return
          handleMqttBytes(webSocket, bytes.toByteArray())
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          if (webSocket !== this@SyncTransportEngine.webSocket) return
          Log.w(TAG, "MQTT WSS failure on $broker: ${t.message}")
          this@SyncTransportEngine.webSocket = null
          keepAliveJob?.cancel()
          if (running.get()) scheduleReconnect()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          if (webSocket !== this@SyncTransportEngine.webSocket) return
          this@SyncTransportEngine.webSocket = null
          keepAliveJob?.cancel()
          if (running.get()) scheduleReconnect()
        }
      },
    )
  }

  private fun handleMqttBytes(ws: WebSocket, incoming: ByteArray) {
    if (incoming.size > MAX_PAYLOAD_BYTES) return
    val combined = if (streamBuffer.isEmpty()) incoming else streamBuffer + incoming
    if (combined.size > MAX_PAYLOAD_BYTES * 2) {
      streamBuffer = ByteArray(0)
      return
    }
    val (packets, leftover) = MqttPacketCodec.decodeStream(combined)
    streamBuffer = leftover

    for (packet in packets) {
      when (packet) {
        is MqttPacket.ConnAck -> {
          if (packet.returnCode == 0) {
            retryAttempt = 0
            lastPongReceivedMs.set(System.currentTimeMillis())
            val subFrame = MqttPacketCodec.encodeSubscribe(
              packetId = nextPacketId(),
              topicFilter = topic,
              qos = 0,
            )
            ws.send(subFrame.toByteString())
          } else {
            ws.close(1000, "ConnAck rejected ${packet.returnCode}")
          }
        }
        is MqttPacket.SubAck -> {
          _connectionState.value = ConnectionState.CONNECTED
        }
        is MqttPacket.Publish -> {
          if (packet.qos == 1) {
            ws.send(MqttPacketCodec.encodePubAck(packet.packetId).toByteString())
          }
          if (packet.topic == topic) {
            handleEncryptedEnvelope(String(packet.payload, StandardCharsets.UTF_8))
          }
        }
        is MqttPacket.PingResp -> {
          lastPongReceivedMs.set(System.currentTimeMillis())
        }
        is MqttPacket.PingReq -> {
          // Brokers normally don't send PINGREQ to clients, handled safely
        }
        is MqttPacket.PubAck -> Unit
      }
    }
  }

  private fun startKeepAliveLoop(ws: WebSocket) {
    keepAliveJob?.cancel()
    keepAliveJob = scope.launch {
      while (isActive && running.get() && ws === webSocket) {
        delay(KEEPALIVE_SECONDS * 1000L)
        if (!running.get() || ws !== webSocket) break
        val idleMs = System.currentTimeMillis() - lastPongReceivedMs.get()
        if (idleMs > KEEPALIVE_SECONDS * 3000L) {
          ws.close(1001, "Keepalive timeout")
          break
        }
        try {
          ws.send(MqttPacketCodec.encodePingReq().toByteString())
        } catch (_: Throwable) {
          break
        }
      }
    }
  }

  private fun scheduleReconnect() {
    if (!running.get()) return
    _connectionState.value = ConnectionState.RECONNECTING
    reconnectJob?.cancel()
    reconnectJob = scope.launch {
      val backoffSec = (1L shl retryAttempt.coerceAtMost(4)).coerceAtMost(15L)
      retryAttempt++
      brokerIndex = (brokerIndex + 1) % brokerList.size
      delay(backoffSec * 1000L)
      if (running.get()) connectNextBroker(initial = false)
    }
  }

  private fun startLan(session: RoomSession) {
    lanJob = scope.launch {
      if (session.isHost) {
        val localIp = findLocalWifiIpv4() ?: "Wi-Fi IP"
        _activeEndpoint.value = "LAN Host $localIp:${session.lanPort}"
        _connectionState.value = ConnectionState.CONNECTING
        while (isActive && running.get()) {
          try {
            val server = ServerSocket(session.lanPort).also {
              it.reuseAddress = true
              synchronized(lanLock) { lanServerSocket = it }
            }
            val socket = server.accept()
            synchronized(lanLock) {
              lanClientSocket = socket
              lanWriter = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
            }
            _connectionState.value = ConnectionState.CONNECTED
            readLanSocket(socket)
          } catch (_: Throwable) {
            if (!running.get()) break
            _connectionState.value = ConnectionState.RECONNECTING
            delay(1500L)
          } finally {
            synchronized(lanLock) {
              try {
                lanWriter?.close()
              } catch (_: Throwable) {
              }
              lanWriter = null
              try {
                lanClientSocket?.close()
              } catch (_: Throwable) {
              }
              lanClientSocket = null
              try {
                lanServerSocket?.close()
              } catch (_: Throwable) {
              }
              lanServerSocket = null
            }
          }
        }
      } else {
        val targetIp = session.lanHostIp.trim()
        _activeEndpoint.value = "LAN $targetIp:${session.lanPort}"
        while (isActive && running.get()) {
          _connectionState.value = if (retryAttempt == 0) ConnectionState.CONNECTING else ConnectionState.RECONNECTING
          try {
            val socket = Socket(targetIp, session.lanPort)
            socket.tcpNoDelay = true
            retryAttempt = 0
            synchronized(lanLock) {
              lanClientSocket = socket
              lanWriter = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
            }
            _connectionState.value = ConnectionState.CONNECTED
            readLanSocket(socket)
          } catch (_: Throwable) {
            if (!running.get()) break
            val backoff = (1L shl retryAttempt.coerceAtMost(3)).coerceAtMost(8L)
            retryAttempt++
            delay(backoff * 1000L)
          } finally {
            synchronized(lanLock) {
              try {
                lanWriter?.close()
              } catch (_: Throwable) {
              }
              lanWriter = null
              try {
                lanClientSocket?.close()
              } catch (_: Throwable) {
              }
              lanClientSocket = null
            }
          }
        }
      }
    }
  }

  private fun readLanSocket(socket: Socket) {
    BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).use { reader ->
      while (running.get() && !socket.isClosed) {
        val line = reader.readLine() ?: break
        if (line.length > MAX_PAYLOAD_BYTES) continue
        handleEncryptedEnvelope(line)
      }
    }
  }

  private fun sendLanLine(line: String) {
    synchronized(lanLock) {
      val writer = lanWriter ?: return
      writer.write(line)
      writer.newLine()
      writer.flush()
    }
  }

  private fun handleEncryptedEnvelope(envelope: String) {
    val key = secretKey ?: return
    val plaintext = RoomCrypto.decrypt(envelope, key, roomCode) ?: return
    val event = SyncJson.decodeEvent(plaintext) ?: return
    if (event.senderId == selfSenderId) return
    _incomingEvents.tryEmit(event)
  }

  private fun nextPacketId(): Int {
    val next = packetIdCounter.getAndIncrement()
    return if (next in 1..65535) next else {
      packetIdCounter.set(2)
      1
    }
  }

  companion object {
    private const val TAG = "SyncTransportEngine"
    private const val KEEPALIVE_SECONDS = 15
    private const val MAX_PAYLOAD_BYTES = 128 * 1024

    val DEFAULT_BROKERS = listOf(
      "wss://broker.emqx.io:8084/mqtt",
      "wss://broker.hivemq.com:8884/mqtt",
    )

    fun sanitizeWssUrl(raw: String): String? {
      val trimmed = raw.trim()
      if (trimmed.isEmpty()) return null
      if (!trimmed.startsWith("wss://", ignoreCase = true)) return null
      if (trimmed.length > 240 || trimmed.contains(' ') || trimmed.contains('\n')) return null
      return trimmed
    }

    fun findLocalWifiIpv4(): String? {
      return try {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        while (interfaces.hasMoreElements()) {
          val nif = interfaces.nextElement()
          if (!nif.isUp || nif.isLoopback) continue
          val addrs = nif.inetAddresses
          while (addrs.hasMoreElements()) {
            val addr = addrs.nextElement()
            if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
              return addr.hostAddress
            }
          }
        }
        null
      } catch (_: Throwable) {
        null
      }
    }
  }
}
