package com.example.sync

import android.util.Log
import com.example.model.ConnectionState
import com.example.model.RelayDiagnostics
import com.example.model.RoomSession
import com.example.model.SyncEvent
import com.example.model.SyncEventType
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
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.spec.SecretKeySpec

/**
 * Bounded FIFO ring deduplicator so receiving the same encrypted packet across
 * multiple redundant MQTT-over-WSS relays delivers it to the UI exactly once.
 */
class SyncEventDeduplicator(private val maxEntries: Int = 128) {
  private val seenSet = HashSet<String>(maxEntries * 2)
  private val order = ArrayDeque<String>(maxEntries)
  private val lock = Any()

  fun eventKey(event: SyncEvent): String =
    "${event.senderId}|${event.type.name}|${event.syncEpoch}|${event.actionSeq}|${event.seq}|${event.messageId}|${event.sentAtMs}|${event.positionMs}|${event.isPlaying}"

  /** Returns true if this event is NEW and should be processed; false if duplicate. */
  fun markAndCheckNew(event: SyncEvent): Boolean {
    val key = eventKey(event)
    synchronized(lock) {
      if (!seenSet.add(key)) return false
      order.addLast(key)
      while (order.size > maxEntries) {
        val oldest = order.removeFirst()
        seenSet.remove(oldest)
      }
      return true
    }
  }

  fun clear() {
    synchronized(lock) {
      seenSet.clear()
      order.clear()
    }
  }
}

/**
 * Zero-setup E2E encrypted transport engine supporting:
 * 1) Multi-Relay MQTT 3.1.1 over WSS (OkHttp WebSocket) with ZERO split-brain:
 *      - Connects concurrently to:
 *          * wss://broker.emqx.io:8084/mqtt         (EMQX public cluster)
 *          * wss://test.mosquitto.org:8081/mqtt     (Eclipse Mosquitto public broker)
 *          * wss://mqtt.eclipseprojects.io:443/mqtt (Eclipse IoT on standard port 443!)
 *      - Publishes to every subscribed relay and deduplicates incoming packets so
 *        even if Phone A and Phone B live behind different firewalls/carriers,
 *        they connect 2/2 over whichever relay overlaps!
 *      - Strict ConnAck + SubAck validation (rejects 0x80 instead of faking CONNECTED).
 *      - Auto-retries without Sec-WebSocket-Protocol if a broker rejects subprotocol negotiation.
 *      - Buffers outgoing packets while connecting and flushes on first SubAck.
 *      - Exposes live RelayDiagnostics for immediate on-screen troubleshooting.
 * 2) Same-Wi-Fi Direct LAN Sync over TCP (still E2E encrypted with AES-256-GCM!).
 */
class SyncTransportEngine {

  private class RelaySlot(
    val shortName: String,
    val url: String,
    @Volatile var webSocket: WebSocket? = null,
    @Volatile var subscribed: Boolean = false,
    @Volatile var useMqttSubprotocol: Boolean = true,
    @Volatile var statusText: String = "Idle",
    @Volatile var lastError: String = "",
    var streamBuffer: ByteArray = ByteArray(0),
    var keepAliveJob: Job? = null,
    var reconnectJob: Job? = null,
    var retryAttempt: Int = 0,
    val lastPongReceivedMs: AtomicLong = AtomicLong(0L),
    val bufferLock: Any = Any(),
  )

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

  private val _relayDiagnostics = MutableStateFlow(RelayDiagnostics())
  val relayDiagnostics: StateFlow<RelayDiagnostics> = _relayDiagnostics.asStateFlow()

  private val _incomingEvents = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 64)
  val incomingEvents: SharedFlow<SyncEvent> = _incomingEvents.asSharedFlow()

  private val running = AtomicBoolean(false)
  private val packetIdCounter = AtomicInteger(1)
  private val deduplicator = SyncEventDeduplicator(maxEntries = 128)
  private val pendingOutgoing = ArrayDeque<Pair<String, Int>>(MAX_PENDING_EVENTS)
  private val pendingLock = Any()

  private var roomCode: String = ""
  private var topic: String = ""
  private var secretKey: SecretKeySpec? = null
  private var selfSenderId: String = ""
  private var relaySlots: List<RelaySlot> = emptyList()
  private var lastEventLabel: String = "no events"
  private var lastGlobalError: String = ""

  private var lanJob: Job? = null
  private var lanServerSocket: ServerSocket? = null
  private var lanClientSocket: Socket? = null
  private var lanWriter: BufferedWriter? = null
  private val lanLock = Any()
  private var lanRetryAttempt = 0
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
      _relayDiagnostics.value = RelayDiagnostics(
        statusLabel = "Solo Offline",
        lastEvent = "",
        channelLabel = "SOLO",
      )
      return
    }
    this.roomCode = RoomCrypto.normalizeRoomCode(session.roomCode)
    this.topic = RoomCrypto.deriveTopic(roomCode)
    this.secretKey = secretKey
    this.selfSenderId = selfSenderId
    this.running.set(true)
    this.lanRetryAttempt = 0
    this.lastEventLabel = "no events"
    this.lastGlobalError = ""
    this.deduplicator.clear()
    synchronized(pendingLock) { pendingOutgoing.clear() }
    this.isLanMode = session.transportMode == TransportMode.LAN_DIRECT

    if (isLanMode) {
      relaySlots = emptyList()
      startLan(session)
    } else {
      val cleanCustom = sanitizeWssUrl(customBrokerUrl)
      val urls = buildList {
        if (cleanCustom != null) add(cleanCustom)
        addAll(DEFAULT_BROKERS.filterNot { it == cleanCustom })
      }.take(MAX_CONCURRENT_RELAYS)

      relaySlots = urls.map { url -> RelaySlot(shortName = shortBrokerName(url), url = url) }
      _connectionState.value = ConnectionState.CONNECTING
      publishDiagnostics()
      relaySlots.forEach { slot -> connectRelay(slot, initial = true) }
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
          recordEventLabel("tx ${event.type.name}")
          return@launch
        }
        val qos = when (event.type) {
          SyncEventType.CANVAS_STROKE -> 0
          SyncEventType.SCENE_NUDGE,
          SyncEventType.CANVAS_STAMP,
          SyncEventType.CANVAS_BUBBLE,
          SyncEventType.CANVAS_CATCH,
          -> 1
          else -> FlagshipSyncEngine.mqttQosFor(event.type)
        }
        val payload = encrypted.toByteArray(StandardCharsets.UTF_8)
        var sentCount = 0
        for (slot in relaySlots) {
          val ws = slot.webSocket
          if (ws != null && slot.subscribed) {
            val frame = MqttPacketCodec.encodePublish(
              topic = topic,
              payload = payload,
              qos = qos,
              packetId = nextPacketId(),
              retain = false,
            )
            if (ws.send(frame.toByteString())) {
              sentCount++
            }
          }
        }
        if (sentCount > 0) {
          recordEventLabel("tx ${event.type.name}")
        } else {
          // Buffer briefly so early JOIN_HELLO or QoS 1 commands aren't lost while SubAck is in flight
          synchronized(pendingLock) {
            while (pendingOutgoing.size >= MAX_PENDING_EVENTS) pendingOutgoing.removeFirst()
            pendingOutgoing.addLast(encrypted to qos)
          }
          recordEventLabel("queued ${event.type.name}")
        }
      } catch (t: Throwable) {
        lastGlobalError = "tx err: ${t.message?.take(28) ?: "unknown"}"
        publishDiagnostics()
        Log.w(TAG, "Failed to send encrypted event: ${t.message}")
      }
    }
  }

  fun stop() {
    running.set(false)
    for (slot in relaySlots) {
      slot.reconnectJob?.cancel()
      slot.reconnectJob = null
      slot.keepAliveJob?.cancel()
      slot.keepAliveJob = null
      slot.subscribed = false
      try {
        slot.webSocket?.let { ws ->
          ws.send(MqttPacketCodec.encodeDisconnect().toByteString())
          ws.close(1000, "Leaving room")
        }
      } catch (_: Throwable) {
      }
      slot.webSocket = null
      synchronized(slot.bufferLock) { slot.streamBuffer = ByteArray(0) }
    }
    relaySlots = emptyList()
    synchronized(pendingLock) { pendingOutgoing.clear() }
    deduplicator.clear()

    lanJob?.cancel()
    lanJob = null
    synchronized(lanLock) {
      try { lanWriter?.close() } catch (_: Throwable) {}
      lanWriter = null
      try { lanClientSocket?.close() } catch (_: Throwable) {}
      lanClientSocket = null
      try { lanServerSocket?.close() } catch (_: Throwable) {}
      lanServerSocket = null
    }

    secretKey = null
    _connectionState.value = ConnectionState.DISCONNECTED
    _activeEndpoint.value = ""
    _relayDiagnostics.value = RelayDiagnostics()
  }

  private fun connectRelay(slot: RelaySlot, initial: Boolean) {
    if (!running.get()) return
    // Clean up any stale socket before opening a new one (prevents duplicate MQTT callbacks/subscriptions)
    slot.keepAliveJob?.cancel()
    slot.keepAliveJob = null
    val previousSocket = slot.webSocket
    slot.webSocket = null
    if (previousSocket != null) {
      runCatching { previousSocket.close(1000, "Reconnect") }
    }
    slot.subscribed = false
    slot.statusText = if (initial) "Connecting…" else "Retrying…"
    synchronized(slot.bufferLock) { slot.streamBuffer = ByteArray(0) }
    publishDiagnostics()

    val reqBuilder = Request.Builder().url(slot.url)
    if (slot.useMqttSubprotocol) {
      reqBuilder.header("Sec-WebSocket-Protocol", "mqtt")
    }
    val request = reqBuilder.build()

    // Unique per-relay client ID (<= 23 chars for strict MQTT 3.1.1 brokers)
    val suffix = slot.shortName.take(2)
    val clientId = "cs${suffix}_${selfSenderId.take(7)}_${(System.currentTimeMillis() % 10_000)}"

    val socket = httpClient.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          if (!running.get() || webSocket !== slot.webSocket) {
            webSocket.close(1000, "Stale")
            return
          }
          slot.statusText = "MQTT auth…"
          val connectFrame = MqttPacketCodec.encodeConnect(
            clientId = clientId,
            keepAliveSeconds = KEEPALIVE_SECONDS,
            cleanSession = true,
          )
          webSocket.send(connectFrame.toByteString())
          slot.lastPongReceivedMs.set(System.currentTimeMillis())
          startKeepAliveLoop(slot, webSocket)
          publishDiagnostics()
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
          if (!running.get() || webSocket !== slot.webSocket) return
          handleMqttBytes(slot, webSocket, bytes.toByteArray())
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          if (webSocket !== slot.webSocket) return
          val msg = buildString {
            if (response != null) append("HTTP ${response.code} ")
            append(t.message?.take(42) ?: t.javaClass.simpleName)
          }.trim()
          Log.w(TAG, "Relay ${slot.shortName} failure (${slot.url}): $msg")

          // If broker rejected Sec-WebSocket-Protocol negotiation, toggle header for next retry
          if (msg.contains("protocol", ignoreCase = true) || response?.code == 400) {
            slot.useMqttSubprotocol = !slot.useMqttSubprotocol
          }
          slot.subscribed = false
          slot.webSocket = null
          slot.statusText = "Error"
          slot.lastError = msg
          lastGlobalError = "${slot.shortName}: $msg"
          slot.keepAliveJob?.cancel()
          publishDiagnostics()
          if (running.get()) scheduleRelayReconnect(slot)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          if (webSocket !== slot.webSocket) return
          slot.subscribed = false
          slot.webSocket = null
          slot.statusText = "Closed ($code)"
          if (code != 1000) {
            slot.lastError = reason.ifBlank { "Closed $code" }.take(36)
          }
          slot.keepAliveJob?.cancel()
          publishDiagnostics()
          if (running.get()) scheduleRelayReconnect(slot)
        }
      },
    )
    slot.webSocket = socket
  }

  private fun handleMqttBytes(slot: RelaySlot, ws: WebSocket, incoming: ByteArray) {
    if (incoming.size > MAX_PAYLOAD_BYTES) return
    val packets = synchronized(slot.bufferLock) {
      val combined = if (slot.streamBuffer.isEmpty()) incoming else slot.streamBuffer + incoming
      if (combined.size > MAX_PAYLOAD_BYTES * 2) {
        slot.streamBuffer = ByteArray(0)
        return
      }
      val (decoded, leftover) = MqttPacketCodec.decodeStream(combined)
      slot.streamBuffer = leftover
      decoded
    }

    for (packet in packets) {
      when (packet) {
        is MqttPacket.ConnAck -> {
          if (packet.returnCode == 0) {
            slot.retryAttempt = 0
            slot.lastError = ""
            slot.statusText = "Subscribing…"
            slot.lastPongReceivedMs.set(System.currentTimeMillis())
            val subFrame = MqttPacketCodec.encodeSubscribe(
              packetId = nextPacketId(),
              topicFilter = topic,
              qos = 0,
            )
            ws.send(subFrame.toByteString())
            publishDiagnostics()
          } else {
            val err = "ConnAck code ${packet.returnCode}"
            slot.lastError = err
            slot.statusText = err
            lastGlobalError = "${slot.shortName}: $err"
            publishDiagnostics()
            ws.close(1000, err)
          }
        }
        is MqttPacket.SubAck -> {
          val rejected = packet.returnCodes.any { it == 0x80 }
          if (rejected) {
            val err = "SubAck rejected (0x80)"
            slot.subscribed = false
            slot.lastError = err
            slot.statusText = err
            lastGlobalError = "${slot.shortName}: $err"
            publishDiagnostics()
            ws.close(1000, err)
          } else {
            val wasAnyConnected = relaySlots.any { it.subscribed }
            slot.reconnectJob?.cancel()
            slot.reconnectJob = null
            slot.subscribed = true
            slot.statusText = "Connected"
            slot.lastError = ""
            publishDiagnostics()
            flushPendingOutgoing(slot, ws)
            if (!wasAnyConnected) {
              _connectionState.value = ConnectionState.CONNECTED
            }
          }
        }
        is MqttPacket.Publish -> {
          if (packet.qos == 1) {
            ws.send(MqttPacketCodec.encodePubAck(packet.packetId).toByteString())
          }
          if (packet.topic == topic) {
            handleEncryptedEnvelope(String(packet.payload, StandardCharsets.UTF_8), slot.shortName)
          }
        }
        is MqttPacket.PingResp -> {
          slot.lastPongReceivedMs.set(System.currentTimeMillis())
        }
        is MqttPacket.PingReq -> Unit
        is MqttPacket.PubAck -> Unit
      }
    }
  }

  private fun flushPendingOutgoing(slot: RelaySlot, ws: WebSocket) {
    val queued = synchronized(pendingLock) {
      if (pendingOutgoing.isEmpty()) return
      ArrayList(pendingOutgoing).also { pendingOutgoing.clear() }
    }
    for ((encrypted, qos) in queued) {
      val frame = MqttPacketCodec.encodePublish(
        topic = topic,
        payload = encrypted.toByteArray(StandardCharsets.UTF_8),
        qos = qos,
        packetId = nextPacketId(),
        retain = false,
      )
      ws.send(frame.toByteString())
    }
  }

  private fun startKeepAliveLoop(slot: RelaySlot, ws: WebSocket) {
    slot.keepAliveJob?.cancel()
    slot.keepAliveJob = scope.launch {
      while (isActive && running.get() && ws === slot.webSocket) {
        delay(KEEPALIVE_SECONDS * 1000L)
        if (!running.get() || ws !== slot.webSocket) break
        val idleMs = System.currentTimeMillis() - slot.lastPongReceivedMs.get()
        if (idleMs > KEEPALIVE_SECONDS * 3000L) {
          slot.lastError = "Ping timeout"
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

  private fun scheduleRelayReconnect(slot: RelaySlot) {
    if (!running.get()) return
    slot.reconnectJob?.cancel()
    slot.reconnectJob = scope.launch {
      val backoffSec = FlagshipSyncEngine.reconnectBackoffSeconds(slot.retryAttempt)
      slot.retryAttempt++
      delay(backoffSec * 1000L)
      if (running.get()) connectRelay(slot, initial = false)
    }
  }

  private fun publishDiagnostics() {
    if (isLanMode) return
    val slots = relaySlots
    val total = slots.size
    val connected = slots.count { it.subscribed }
    val activeList = slots.filter { it.subscribed }.joinToString(", ") { it.shortName }
    val summary = slots.joinToString(" • ") { s ->
      val icon = when {
        s.subscribed -> "✓"
        s.lastError.isNotBlank() -> "✕"
        else -> "…"
      }
      "${s.shortName} $icon"
    }
    val statusLabel = when {
      connected > 0 -> "Relay: Connected ($connected/$total)"
      slots.any { it.lastError.isNotBlank() } && slots.none { it.statusText == "Connecting…" } ->
        "Relay: Error (0/$total)"
      else -> "Relay: Connecting (0/$total)…"
    }

    _activeEndpoint.value = if (connected > 0) activeList else (slots.firstOrNull()?.shortName ?: "Relay")
    _connectionState.value = when {
      !running.get() -> ConnectionState.DISCONNECTED
      connected > 0 -> ConnectionState.CONNECTED
      slots.any { it.retryAttempt > 0 } -> ConnectionState.RECONNECTING
      else -> ConnectionState.CONNECTING
    }
    _relayDiagnostics.value = RelayDiagnostics(
      connectedCount = connected,
      totalRelays = total,
      statusLabel = statusLabel,
      lastEvent = lastEventLabel,
      lastError = lastGlobalError,
      perRelaySummary = summary,
      channelLabel = "room:$roomCode (${topic.takeLast(8)})",
      hasError = connected == 0 && lastGlobalError.isNotBlank(),
    )
  }

  private fun recordEventLabel(label: String) {
    lastEventLabel = label
    if (isLanMode) {
      _relayDiagnostics.value = _relayDiagnostics.value.copy(lastEvent = label)
    } else {
      publishDiagnostics()
    }
  }

  private fun startLan(session: RoomSession) {
    lanJob = scope.launch {
      if (session.isHost) {
        val localIp = findLocalWifiIpv4() ?: "Wi-Fi IP"
        _activeEndpoint.value = "LAN Host $localIp:${session.lanPort}"
        _connectionState.value = ConnectionState.CONNECTING
        _relayDiagnostics.value = RelayDiagnostics(
          connectedCount = 0,
          totalRelays = 1,
          statusLabel = "LAN: Waiting on $localIp",
          lastEvent = lastEventLabel,
          channelLabel = "LAN:$roomCode",
        )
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
            _relayDiagnostics.value = RelayDiagnostics(
              connectedCount = 1,
              totalRelays = 1,
              statusLabel = "LAN: Connected",
              lastEvent = "peer accepted",
              channelLabel = "LAN:$roomCode",
            )
            readLanSocket(socket)
          } catch (t: Throwable) {
            if (!running.get()) break
            _connectionState.value = ConnectionState.RECONNECTING
            _relayDiagnostics.value = RelayDiagnostics(
              connectedCount = 0,
              totalRelays = 1,
              statusLabel = "LAN: Error",
              lastError = t.message?.take(32) ?: "Accept failed",
              hasError = true,
              channelLabel = "LAN:$roomCode",
            )
            delay(1500L)
          } finally {
            synchronized(lanLock) {
              try { lanWriter?.close() } catch (_: Throwable) {}
              lanWriter = null
              try { lanClientSocket?.close() } catch (_: Throwable) {}
              lanClientSocket = null
              try { lanServerSocket?.close() } catch (_: Throwable) {}
              lanServerSocket = null
            }
          }
        }
      } else {
        val targetIp = session.lanHostIp.trim()
        _activeEndpoint.value = "LAN $targetIp:${session.lanPort}"
        while (isActive && running.get()) {
          _connectionState.value = if (lanRetryAttempt == 0) ConnectionState.CONNECTING else ConnectionState.RECONNECTING
          _relayDiagnostics.value = RelayDiagnostics(
            connectedCount = 0,
            totalRelays = 1,
            statusLabel = "LAN: Connecting $targetIp…",
            lastEvent = lastEventLabel,
            channelLabel = "LAN:$roomCode",
          )
          try {
            val socket = Socket(targetIp, session.lanPort)
            socket.tcpNoDelay = true
            lanRetryAttempt = 0
            synchronized(lanLock) {
              lanClientSocket = socket
              lanWriter = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
            }
            _connectionState.value = ConnectionState.CONNECTED
            _relayDiagnostics.value = RelayDiagnostics(
              connectedCount = 1,
              totalRelays = 1,
              statusLabel = "LAN: Connected",
              lastEvent = "socket open",
              channelLabel = "LAN:$roomCode",
            )
            readLanSocket(socket)
          } catch (t: Throwable) {
            if (!running.get()) break
            val backoff = (1L shl lanRetryAttempt.coerceAtMost(3)).coerceAtMost(8L)
            lanRetryAttempt++
            _relayDiagnostics.value = RelayDiagnostics(
              connectedCount = 0,
              totalRelays = 1,
              statusLabel = "LAN: Error",
              lastError = t.message?.take(32) ?: "Connect failed",
              hasError = true,
              channelLabel = "LAN:$roomCode",
            )
            delay(backoff * 1000L)
          } finally {
            synchronized(lanLock) {
              try { lanWriter?.close() } catch (_: Throwable) {}
              lanWriter = null
              try { lanClientSocket?.close() } catch (_: Throwable) {}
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
        handleEncryptedEnvelope(line, "lan")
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

  private fun handleEncryptedEnvelope(envelope: String, sourceRelay: String) {
    val key = secretKey ?: return
    val plaintext = try {
      RoomCrypto.decrypt(envelope, key, roomCode)
    } catch (_: Throwable) {
      null
    }
    if (plaintext == null) {
      lastGlobalError = "$sourceRelay: decrypt mismatch"
      recordEventLabel("rx decrypt err")
      return
    }
    val event = try {
      SyncJson.decodeEvent(plaintext)
    } catch (_: Throwable) {
      null
    }
    if (event == null) {
      lastGlobalError = "$sourceRelay: json err"
      recordEventLabel("rx json err")
      return
    }
    if (event.senderId == selfSenderId) return
    if (!deduplicator.markAndCheckNew(event)) return
    recordEventLabel("rx ${event.type.name} ($sourceRelay)")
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
    private const val MAX_CONCURRENT_RELAYS = 3
    private const val MAX_PENDING_EVENTS = 12

    // Three independent public MQTT-over-WSS relays mirrored simultaneously (NO split-brain!):
    // Includes standard port 443 to penetrate strict mobile carrier & Wi-Fi firewalls.
    val DEFAULT_BROKERS = listOf(
      "wss://broker.emqx.io:8084/mqtt",
      "wss://test.mosquitto.org:8081/mqtt",
      "wss://mqtt.eclipseprojects.io:443/mqtt",
    )

    fun shortBrokerName(url: String): String = when {
      url.contains("emqx", ignoreCase = true) -> "emqx"
      url.contains("mosquitto", ignoreCase = true) -> "mosq"
      url.contains("eclipse", ignoreCase = true) -> "ecl443"
      url.contains("hivemq", ignoreCase = true) -> "hive"
      else -> url.removePrefix("wss://").substringBefore('/').substringBefore(':').take(8).ifBlank { "wss" }
    }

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
