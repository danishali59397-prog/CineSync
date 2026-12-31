package com.example.friends

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.sync.MqttPacket
import com.example.sync.MqttPacketCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.spec.SecretKeySpec

/**
 * Persistent SharedPreferences store for the user's personal Friend Code (`CS-XXXX`),
 * display name, saved Friends List, and bounded DM history (last 100 messages/friend).
 */
class FriendsStore(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun getOrCreateMyFriendCode(): String {
    val existing = prefs.getString(KEY_MY_CODE, null)
    if (!existing.isNullOrBlank() && FriendCodeCodec.isValid(existing)) {
      return FriendCodeCodec.formatDisplay(existing)
    }
    val generated = FriendCodeCodec.generateFriendCode()
    prefs.edit().putString(KEY_MY_CODE, generated).apply()
    return generated
  }

  fun getDisplayName(fallback: String): String {
    val saved = prefs.getString(KEY_MY_NAME, null)
    return if (!saved.isNullOrBlank()) saved else fallback.ifBlank { "Cinema Fan" }
  }

  fun saveDisplayName(name: String) {
    val clean = name.trim().take(24).ifBlank { "Cinema Fan" }
    prefs.edit().putString(KEY_MY_NAME, clean).apply()
  }

  fun loadFriends(): List<FriendEntry> =
    FriendsHistoryCodec.decodeFriends(prefs.getString(KEY_FRIENDS, "").orEmpty())

  fun saveFriends(friends: List<FriendEntry>) {
    prefs.edit().putString(KEY_FRIENDS, FriendsHistoryCodec.encodeFriends(friends)).apply()
  }

  fun loadMessages(friendCode: String): List<DirectMessage> {
    val key = dmKey(friendCode)
    return FriendsHistoryCodec.decodeMessages(prefs.getString(key, "").orEmpty())
  }

  fun saveMessages(friendCode: String, messages: List<DirectMessage>) {
    val capped = messages.takeLast(FriendsHistoryCodec.MAX_MESSAGES_PER_FRIEND)
    prefs.edit().putString(dmKey(friendCode), FriendsHistoryCodec.encodeMessages(capped)).apply()
  }

  fun deleteMessages(friendCode: String) {
    prefs.edit().remove(dmKey(friendCode)).apply()
  }

  private fun dmKey(friendCode: String): String =
    KEY_DM_PREFIX + FriendCodeCodec.normalizeRaw(friendCode)

  companion object {
    private const val PREFS_NAME = "cinesync_friends_prefs"
    private const val KEY_MY_CODE = "my_friend_code"
    private const val KEY_MY_NAME = "my_display_name"
    private const val KEY_FRIENDS = "friends_list_v1"
    private const val KEY_DM_PREFIX = "dm_hist_v1_"
  }
}

enum class FriendsRelayStatus {
  DISCONNECTED,
  CONNECTING,
  CONNECTED,
}

/**
 * Lightweight, isolated MQTT-over-WSS controller reusing the existing EMQX public broker
 * (`wss://broker.emqx.io:8084/mqtt`) with pure-Kotlin `MqttPacketCodec` and OkHttp WebSocket.
 *
 * - Keeps personal inbox topic (`cinesync/inbox/{myCode}`) subscribed while app is active
 *   so incoming encrypted `ROOM_INVITE` and presence packets arrive in real time.
 * - Subscribes to `cinesync/dm/{sortedPairHash}` ONLY while a specific 1-on-1 chat is open,
 *   and cleanly sends MQTT UNSUBSCRIBE when leaving the screen.
 * - Zero Firebase, zero extra SDKs, zero impact on room playback/sync relay.
 */
class FriendsRelayController(context: Context) {
  private val store = FriendsStore(context)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .pingInterval(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()

  val myCode: String = store.getOrCreateMyFriendCode()
  private val myInboxTopic: String = FriendCodeCodec.deriveInboxTopic(myCode)

  private val _myDisplayName = MutableStateFlow(store.getDisplayName("Cinema Fan"))
  val myDisplayName: StateFlow<String> = _myDisplayName.asStateFlow()

  private val _friends = MutableStateFlow(store.loadFriends())
  val friends: StateFlow<List<FriendEntry>> = _friends.asStateFlow()

  private val _activeChatFriendCode = MutableStateFlow<String?>(null)
  val activeChatFriendCode: StateFlow<String?> = _activeChatFriendCode.asStateFlow()

  private val _activeChatMessages = MutableStateFlow<List<DirectMessage>>(emptyList())
  val activeChatMessages: StateFlow<List<DirectMessage>> = _activeChatMessages.asStateFlow()

  private val _pendingInvite = MutableStateFlow<RoomInvitePayload?>(null)
  val pendingInvite: StateFlow<RoomInvitePayload?> = _pendingInvite.asStateFlow()

  private val _relayStatus = MutableStateFlow(FriendsRelayStatus.DISCONNECTED)
  val relayStatus: StateFlow<FriendsRelayStatus> = _relayStatus.asStateFlow()

  private val _statusToast = MutableStateFlow<String?>(null)
  val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

  private val running = AtomicBoolean(false)
  private val subscribed = AtomicBoolean(false)
  private val packetIdCounter = AtomicInteger(1)
  private val bufferLock = Any()
  private var streamBuffer = ByteArray(0)
  private var webSocket: WebSocket? = null
  private var keepAliveJob: Job? = null
  private var reconnectJob: Job? = null
  private var presenceJob: Job? = null
  private var retryAttempt = 0
  private var useMqttSubprotocol = true
  private var lastPongMs = 0L

  @Volatile private var activeDmTopic: String? = null
  @Volatile private var activeDmPeerCode: String? = null

  private val keyCache = ConcurrentHashMap<String, SecretKeySpec>()
  private val seenIds = ArrayDeque<String>(MAX_SEEN_IDS)
  private val seenSet = HashSet<String>(MAX_SEEN_IDS * 2)
  private val seenLock = Any()

  fun syncMyDisplayName(name: String) {
    val clean = name.trim().take(24).ifBlank { return }
    if (_myDisplayName.value != clean) {
      _myDisplayName.value = clean
      store.saveDisplayName(clean)
    }
  }

  fun start() {
    if (running.getAndSet(true)) return
    connect(initial = true)
    startPresenceLoop()
  }

  fun stop() {
    running.set(false)
    subscribed.set(false)
    reconnectJob?.cancel()
    reconnectJob = null
    keepAliveJob?.cancel()
    keepAliveJob = null
    presenceJob?.cancel()
    presenceJob = null
    val ws = webSocket
    webSocket = null
    if (ws != null) {
      runCatching {
        activeDmTopic?.let { dm ->
          ws.send(encodeUnsubscribe(nextPacketId(), dm).toByteString())
        }
        ws.send(encodeUnsubscribe(nextPacketId(), myInboxTopic).toByteString())
        ws.send(MqttPacketCodec.encodeDisconnect().toByteString())
        ws.close(1000, "FriendsRelay stop")
      }
    }
    synchronized(bufferLock) { streamBuffer = ByteArray(0) }
    _relayStatus.value = FriendsRelayStatus.DISCONNECTED
  }

  fun dispose() {
    unsubscribeActiveDm()
    stop()
    keyCache.clear()
    scope.cancel()
  }

  fun clearToast() {
    _statusToast.value = null
  }

  fun dismissPendingInvite() {
    _pendingInvite.value = null
  }

  /**
   * Validates and adds a friend by their `CS-XXXX` code. Returns an error message or null on success.
   */
  fun addFriend(rawCode: String, rawNickname: String): String? {
    if (!FriendCodeCodec.isValid(rawCode)) {
      return "Enter a valid code like CS-AB12"
    }
    val formatted = FriendCodeCodec.formatDisplay(rawCode)
    if (formatted == myCode) {
      return "That's your own friend code!"
    }
    if (_friends.value.any { it.code == formatted }) {
      return "Friend already in your list"
    }
    val name = rawNickname.trim().take(24).ifBlank { formatted }
    val entry = FriendEntry(
      code = formatted,
      displayName = name,
      addedAtMs = System.currentTimeMillis(),
    )
    val updated = (_friends.value + entry).take(FriendsHistoryCodec.MAX_FRIENDS)
    _friends.value = updated
    store.saveFriends(updated)
    pingFriendPresence(formatted)
    return null
  }

  fun removeFriend(friendCode: String) {
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    if (activeDmPeerCode == norm) {
      unsubscribeActiveDm()
    }
    val updated = _friends.value.filterNot { it.code == norm }
    _friends.value = updated
    store.saveFriends(updated)
    store.deleteMessages(norm)
    keyCache.remove("dm:$norm")
    keyCache.remove("inbox:$norm")
  }

  /** Subscribes to `cinesync/dm/{sortedPairHash}` and loads last 100 local messages. */
  fun openFriendChat(friendCode: String) {
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    val prevTopic = activeDmTopic
    val newTopic = FriendCodeCodec.deriveDmTopic(myCode, norm)
    if (prevTopic != null && prevTopic != newTopic) {
      sendUnsubscribe(prevTopic)
    }
    activeDmPeerCode = norm
    activeDmTopic = newTopic
    _activeChatFriendCode.value = norm
    _activeChatMessages.value = store.loadMessages(norm)
    markFriendRead(norm)
    if (subscribed.get()) {
      sendSubscribe(newTopic)
    }
    pingFriendPresence(norm)
  }

  /** Cleanly unsubscribes from active DM topic when leaving the chat screen. */
  fun unsubscribeActiveDm() {
    val oldTopic = activeDmTopic
    activeDmTopic = null
    activeDmPeerCode = null
    _activeChatFriendCode.value = null
    _activeChatMessages.value = emptyList()
    if (oldTopic != null) {
      sendUnsubscribe(oldTopic)
    }
  }

  fun sendDirectMessage(friendCode: String, rawText: String): Boolean {
    val text = rawText.trim().take(FriendsPacketCodec.MAX_DM_LENGTH)
    if (text.isEmpty()) return false
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    val now = System.currentTimeMillis()
    val id = UUID.randomUUID().toString().take(12)
    val msg = DirectMessage(
      id = id,
      senderCode = myCode,
      senderName = _myDisplayName.value,
      text = text,
      sentAtMs = now,
      isMine = true,
    )
    persistMessage(norm, msg)
    updateFriendPreview(norm, text, incrementUnread = false)

    val packet = FriendsPacket(
      type = FriendsPacketType.DM,
      id = id,
      senderCode = myCode,
      senderName = _myDisplayName.value,
      sentAtMs = now,
      text = text,
    )
    val dmTopic = FriendCodeCodec.deriveDmTopic(myCode, norm)
    scope.launch {
      publishEncrypted(
        topic = dmTopic,
        packet = packet,
        key = dmKeyFor(norm),
        aad = dmTopic,
      )
    }
    return true
  }

  /** Sends a tiny encrypted `ROOM_INVITE` packet to the friend's personal inbox topic. */
  fun sendRoomInvite(
    friendCode: String,
    roomCode: String,
    mediaTitle: String,
    watchMode: String = "LOCAL",
  ): Boolean {
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    if (!FriendCodeCodec.isValid(norm) || roomCode.isBlank()) return false
    val now = System.currentTimeMillis()
    val id = UUID.randomUUID().toString().take(12)
    val cleanTitle = mediaTitle.trim().ifBlank { "a movie" }.take(64)
    val packet = FriendsPacket(
      type = FriendsPacketType.ROOM_INVITE,
      id = id,
      senderCode = myCode,
      senderName = _myDisplayName.value,
      sentAtMs = now,
      roomCode = roomCode.uppercase().trim(),
      mediaTitle = cleanTitle,
      watchMode = watchMode.ifBlank { "LOCAL" },
    )
    val inboxTopic = FriendCodeCodec.deriveInboxTopic(norm)
    scope.launch {
      val ok = publishEncrypted(
        topic = inboxTopic,
        packet = packet,
        key = inboxKeyFor(norm),
        aad = inboxTopic,
      )
      val friendName = _friends.value.firstOrNull { it.code == norm }?.displayName ?: norm
      _statusToast.value = if (ok) "Invite sent to $friendName!" else "Connecting relay — try again in a moment"
    }
    return true
  }

  fun pingAllFriendsPresence() {
    val list = _friends.value
    if (list.isEmpty() || !subscribed.get()) return
    list.forEach { friend -> pingFriendPresence(friend.code) }
  }

  private fun pingFriendPresence(friendCode: String) {
    if (!subscribed.get()) return
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    val topic = FriendCodeCodec.deriveInboxTopic(norm)
    val packet = FriendsPacket(
      type = FriendsPacketType.PRESENCE_PING,
      id = UUID.randomUUID().toString().take(10),
      senderCode = myCode,
      senderName = _myDisplayName.value,
      sentAtMs = System.currentTimeMillis(),
    )
    scope.launch {
      publishEncrypted(topic = topic, packet = packet, key = inboxKeyFor(norm), aad = topic)
    }
  }

  private fun sendPresencePong(friendCode: String) {
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    val topic = FriendCodeCodec.deriveInboxTopic(norm)
    val packet = FriendsPacket(
      type = FriendsPacketType.PRESENCE_PONG,
      id = UUID.randomUUID().toString().take(10),
      senderCode = myCode,
      senderName = _myDisplayName.value,
      sentAtMs = System.currentTimeMillis(),
    )
    scope.launch {
      publishEncrypted(topic = topic, packet = packet, key = inboxKeyFor(norm), aad = topic)
    }
  }

  private fun startPresenceLoop() {
    presenceJob?.cancel()
    presenceJob = scope.launch {
      delay(2_000L)
      while (isActive && running.get()) {
        if (subscribed.get()) pingAllFriendsPresence()
        delay(PRESENCE_INTERVAL_MS)
      }
    }
  }

  private fun connect(initial: Boolean) {
    if (!running.get()) return
    keepAliveJob?.cancel()
    val prev = webSocket
    webSocket = null
    if (prev != null) runCatching { prev.close(1000, "Reconnect") }
    subscribed.set(false)
    synchronized(bufferLock) { streamBuffer = ByteArray(0) }
    _relayStatus.value = FriendsRelayStatus.CONNECTING

    val reqBuilder = Request.Builder().url(EMQX_WSS_URL)
    if (useMqttSubprotocol) {
      reqBuilder.header("Sec-WebSocket-Protocol", "mqtt")
    }
    val clientId = "csf_${FriendCodeCodec.normalizeRaw(myCode)}_${System.currentTimeMillis() % 10_000}"

    val ws = httpClient.newWebSocket(
      reqBuilder.build(),
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          if (!running.get() || webSocket !== this@FriendsRelayController.webSocket) {
            webSocket.close(1000, "Stale")
            return
          }
          val connectFrame = MqttPacketCodec.encodeConnect(
            clientId = clientId,
            keepAliveSeconds = KEEPALIVE_SECONDS,
            cleanSession = true,
          )
          webSocket.send(connectFrame.toByteString())
          lastPongMs = System.currentTimeMillis()
          startKeepAlive(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
          if (!running.get() || webSocket !== this@FriendsRelayController.webSocket) return
          handleMqttBytes(webSocket, bytes.toByteArray())
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          if (webSocket !== this@FriendsRelayController.webSocket) return
          val msg = t.message.orEmpty()
          if (msg.contains("protocol", ignoreCase = true) || response?.code == 400) {
            useMqttSubprotocol = !useMqttSubprotocol
          }
          Log.w(TAG, "Friends EMQX relay failure: $msg")
          subscribed.set(false)
          this@FriendsRelayController.webSocket = null
          keepAliveJob?.cancel()
          _relayStatus.value = FriendsRelayStatus.DISCONNECTED
          if (running.get()) scheduleReconnect()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          if (webSocket !== this@FriendsRelayController.webSocket) return
          subscribed.set(false)
          this@FriendsRelayController.webSocket = null
          keepAliveJob?.cancel()
          _relayStatus.value = FriendsRelayStatus.DISCONNECTED
          if (running.get()) scheduleReconnect()
        }
      },
    )
    this.webSocket = ws
    if (initial) {
      _relayStatus.value = FriendsRelayStatus.CONNECTING
    }
  }

  private fun handleMqttBytes(ws: WebSocket, incoming: ByteArray) {
    if (incoming.size > MAX_PAYLOAD_BYTES) return
    val packets = synchronized(bufferLock) {
      val combined = if (streamBuffer.isEmpty()) incoming else streamBuffer + incoming
      if (combined.size > MAX_PAYLOAD_BYTES * 2) {
        streamBuffer = ByteArray(0)
        return
      }
      val (decoded, leftover) = MqttPacketCodec.decodeStream(combined)
      streamBuffer = leftover
      decoded
    }

    for (packet in packets) {
      when (packet) {
        is MqttPacket.ConnAck -> {
          if (packet.returnCode == 0) {
            retryAttempt = 0
            lastPongMs = System.currentTimeMillis()
            sendSubscribe(myInboxTopic, ws)
            activeDmTopic?.let { sendSubscribe(it, ws) }
          } else {
            ws.close(1000, "ConnAck ${packet.returnCode}")
          }
        }
        is MqttPacket.SubAck -> {
          if (packet.returnCodes.none { it == 0x80 }) {
            val wasSub = subscribed.getAndSet(true)
            _relayStatus.value = FriendsRelayStatus.CONNECTED
            if (!wasSub) pingAllFriendsPresence()
          }
        }
        is MqttPacket.Publish -> {
          if (packet.qos == 1) {
            ws.send(MqttPacketCodec.encodePubAck(packet.packetId).toByteString())
          }
          handleIncomingPublish(packet.topic, String(packet.payload, StandardCharsets.UTF_8))
        }
        is MqttPacket.PingResp -> lastPongMs = System.currentTimeMillis()
        is MqttPacket.PingReq, is MqttPacket.PubAck -> Unit
      }
    }
  }

  private fun handleIncomingPublish(topic: String, envelope: String) {
    val (key, aad) = when {
      topic == myInboxTopic -> inboxKeyFor(myCode) to myInboxTopic
      topic == activeDmTopic -> {
        val peer = activeDmPeerCode ?: return
        dmKeyFor(peer) to topic
      }
      else -> return
    }
    val plaintext = FriendsCrypto.decrypt(envelope, key, aad) ?: return
    val packet = FriendsPacketCodec.decode(plaintext) ?: return
    if (packet.senderCode == myCode) return
    if (!markNewId(packet.id)) return

    when (packet.type) {
      FriendsPacketType.DM -> {
        val peer = packet.senderCode
        val msg = DirectMessage(
          id = packet.id,
          senderCode = peer,
          senderName = packet.senderName,
          text = packet.text,
          sentAtMs = packet.sentAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
          isMine = false,
        )
        persistMessage(peer, msg)
        val isOpen = _activeChatFriendCode.value == peer
        updateFriendSeenAndName(peer, packet.senderName)
        updateFriendPreview(peer, packet.text, incrementUnread = !isOpen)
      }
      FriendsPacketType.ROOM_INVITE -> {
        if (packet.roomCode.isNotBlank()) {
          updateFriendSeenAndName(packet.senderCode, packet.senderName)
          _pendingInvite.value = RoomInvitePayload(
            roomCode = packet.roomCode,
            hostName = packet.senderName,
            hostCode = packet.senderCode,
            mediaTitle = packet.mediaTitle.ifBlank { "a movie" },
            watchMode = packet.watchMode,
            sentAtMs = packet.sentAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
          )
        }
      }
      FriendsPacketType.PRESENCE_PING -> {
        updateFriendSeenAndName(packet.senderCode, packet.senderName)
        sendPresencePong(packet.senderCode)
      }
      FriendsPacketType.PRESENCE_PONG -> {
        updateFriendSeenAndName(packet.senderCode, packet.senderName)
      }
    }
  }

  private fun publishEncrypted(
    topic: String,
    packet: FriendsPacket,
    key: SecretKeySpec,
    aad: String,
  ): Boolean {
    val ws = webSocket ?: return false
    if (!subscribed.get()) return false
    return try {
      val json = FriendsPacketCodec.encode(packet)
      val encrypted = FriendsCrypto.encrypt(json, key, aad)
      val frame = MqttPacketCodec.encodePublish(
        topic = topic,
        payload = encrypted.toByteArray(StandardCharsets.UTF_8),
        qos = 0,
        packetId = nextPacketId(),
      )
      ws.send(frame.toByteString())
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to publish packet: ${t.message}")
      false
    }
  }

  private fun sendSubscribe(topicFilter: String, targetWs: WebSocket? = webSocket) {
    val ws = targetWs ?: return
    val frame = MqttPacketCodec.encodeSubscribe(
      packetId = nextPacketId(),
      topicFilter = topicFilter,
      qos = 0,
    )
    runCatching { ws.send(frame.toByteString()) }
  }

  private fun sendUnsubscribe(topicFilter: String) {
    val ws = webSocket ?: return
    runCatching { ws.send(encodeUnsubscribe(nextPacketId(), topicFilter).toByteString()) }
  }

  private fun startKeepAlive(ws: WebSocket) {
    keepAliveJob?.cancel()
    keepAliveJob = scope.launch {
      while (isActive && running.get() && ws === webSocket) {
        delay(KEEPALIVE_SECONDS * 1000L)
        if (!running.get() || ws !== webSocket) break
        if (System.currentTimeMillis() - lastPongMs > KEEPALIVE_SECONDS * 3000L) {
          ws.close(1001, "Keepalive timeout")
          break
        }
        runCatching { ws.send(MqttPacketCodec.encodePingReq().toByteString()) }
      }
    }
  }

  private fun scheduleReconnect() {
    if (!running.get()) return
    reconnectJob?.cancel()
    reconnectJob = scope.launch {
      val backoffSec = (2L shl retryAttempt.coerceAtMost(3)).coerceAtMost(15L)
      retryAttempt++
      delay(backoffSec * 1000L)
      if (running.get()) connect(initial = false)
    }
  }

  private fun persistMessage(friendCode: String, msg: DirectMessage) {
    val existing = if (_activeChatFriendCode.value == friendCode) {
      _activeChatMessages.value
    } else {
      store.loadMessages(friendCode)
    }
    val updated = FriendsHistoryCodec.appendMessageCapped(existing, msg)
    store.saveMessages(friendCode, updated)
    if (_activeChatFriendCode.value == friendCode) {
      _activeChatMessages.value = updated
    }
  }

  private fun updateFriendSeenAndName(friendCode: String, remoteName: String) {
    val now = System.currentTimeMillis()
    _friends.update { list ->
      val idx = list.indexOfFirst { it.code == friendCode }
      if (idx < 0) return@update list
      val current = list[idx]
      val nextName = if (current.displayName == current.code && remoteName.isNotBlank()) remoteName else current.displayName
      val updated = list.toMutableList()
      updated[idx] = current.copy(displayName = nextName, lastSeenMs = now)
      store.saveFriends(updated)
      updated
    }
  }

  private fun updateFriendPreview(friendCode: String, preview: String, incrementUnread: Boolean) {
    _friends.update { list ->
      val idx = list.indexOfFirst { it.code == friendCode }
      if (idx < 0) return@update list
      val current = list[idx]
      val updated = list.toMutableList()
      updated[idx] = current.copy(
        lastMessagePreview = preview.take(64),
        unreadCount = if (incrementUnread) current.unreadCount + 1 else current.unreadCount,
      )
      store.saveFriends(updated)
      updated
    }
  }

  private fun markFriendRead(friendCode: String) {
    _friends.update { list ->
      val idx = list.indexOfFirst { it.code == friendCode }
      if (idx < 0 || list[idx].unreadCount == 0) return@update list
      val updated = list.toMutableList()
      updated[idx] = list[idx].copy(unreadCount = 0)
      store.saveFriends(updated)
      updated
    }
  }

  private fun dmKeyFor(friendCode: String): SecretKeySpec =
    keyCache.getOrPut("dm:$friendCode") { FriendsCrypto.deriveDmKey(myCode, friendCode) }

  private fun inboxKeyFor(friendCode: String): SecretKeySpec =
    keyCache.getOrPut("inbox:$friendCode") { FriendsCrypto.deriveInboxKey(friendCode) }

  private fun markNewId(id: String): Boolean = synchronized(seenLock) {
    if (!seenSet.add(id)) return false
    seenIds.addLast(id)
    while (seenIds.size > MAX_SEEN_IDS) {
      seenSet.remove(seenIds.removeFirst())
    }
    true
  }

  private fun nextPacketId(): Int {
    val next = packetIdCounter.getAndIncrement()
    return if (next in 1..65535) next else {
      packetIdCounter.set(2)
      1
    }
  }

  companion object {
    private const val TAG = "FriendsRelay"
    const val EMQX_WSS_URL = "wss://broker.emqx.io:8084/mqtt"
    private const val KEEPALIVE_SECONDS = 20
    private const val PRESENCE_INTERVAL_MS = 25_000L
    private const val MAX_PAYLOAD_BYTES = 32 * 1024
    private const val MAX_SEEN_IDS = 128

    /** Pure-Kotlin MQTT 3.1.1 UNSUBSCRIBE packet (type 10, flags 0010 = 0xA2). */
    fun encodeUnsubscribe(packetId: Int, topicFilter: String): ByteArray {
      val topicBytes = topicFilter.toByteArray(StandardCharsets.UTF_8)
      val body = ByteArrayOutputStream(topicBytes.size + 4)
      body.write((packetId shr 8) and 0xFF)
      body.write(packetId and 0xFF)
      body.write((topicBytes.size shr 8) and 0xFF)
      body.write(topicBytes.size and 0xFF)
      body.write(topicBytes)
      val bodyBytes = body.toByteArray()
      val remLen = MqttPacketCodec.encodeRemainingLength(bodyBytes.size)
      val out = ByteArray(1 + remLen.size + bodyBytes.size)
      out[0] = ((10 shl 4) or 0x02).toByte()
      System.arraycopy(remLen, 0, out, 1, remLen.size)
      System.arraycopy(bodyBytes, 0, out, 1 + remLen.size, bodyBytes.size)
      return out
    }
  }
}
