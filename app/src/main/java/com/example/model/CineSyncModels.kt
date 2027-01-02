package com.example.model

import androidx.compose.runtime.Immutable

enum class WatchMode(val label: String) {
  LOCAL("Local"),
  YOUTUBE("YouTube"),
  DIRECT_URL("Link"),
  WEB_PAGE("Web"),
}

enum class TransportMode(val label: String) {
  CLOUD_WSS("Cloud E2E Sync"),
  LAN_DIRECT("Same-Wi-Fi LAN"),
}

enum class ControlPolicy(val label: String) {
  EVERYONE("Everyone Controls"),
  HOST_ONLY("Host Only"),
}

enum class ConnectionState(val label: String) {
  DISCONNECTED("Offline"),
  CONNECTING("Connecting…"),
  CONNECTED("Encrypted Live"),
  RECONNECTING("Reconnecting…"),
  SOLO("Solo Mode"),
}

enum class VideoResizeOption(val label: String, val scaleFactor: Float) {
  FIT("Fit", 1.0f),
  FILL("Fill", 1.18f),
  CINEMA_ZOOM("Cinema Zoom", 1.35f),
  MAX("Max", 1.5f),
}

enum class HostStreamMode(val label: String) {
  SYNC_ONLY("Both Have File"),
  LAN_HTTP_STREAM("Wi-Fi / Hotspot (0 MB)"),
  REMOTE_P2P_WEBRTC("Remote P2P Stream"),
}

enum class StreamQualityPreset(
  val label: String,
  val maxBitrateKbps: Int,
  val scaleDownBy: Double,
  val approxHeight: Int,
) {
  AUTO("Auto", 650, 1.5, 480),
  LOW_360P("360p Low-Data", 350, 2.0, 360),
  SMOOTH_480P("480p Smooth", 650, 1.5, 480),
  HD_720P("720p HD", 1500, 1.0, 720),
}

enum class SyncEventType {
  JOIN,
  LEAVE,
  PING,
  PONG,
  MEDIA_META,
  READY,
  COUNTDOWN,
  PLAY,
  PAUSE,
  SEEK,
  BUFFERING,
  AUDIO_FOCUS_LOST,
  POLICY,
  CHAT,
  REACTION,
  HEARTBEAT,
  VOICE_NOTE,
  QUEUE_NEXT,
  QUEUE_CANCEL,
  SKIP_INTRO,
  BOOKMARK_ADD,
  BOOKMARK_REMOVE,
  POINTER,
  INTERMISSION_START,
  INTERMISSION_READY,
  POLL_CREATE,
  POLL_VOTE,
  PRESENCE,
  NUDGE,
  RATING_SHARE,
  JOIN_HELLO,
  JOIN_ACK,
  PRESENCE_BEAT,
  LEAVE_BYE,
  ROOM_SYNC_STATE,
  HOST_STREAM_OFFER,
  WEBRTC_OFFER,
  WEBRTC_ANSWER,
  WEBRTC_ICE,
  SYNC_PING,
  SYNC_PONG,
  SMART_HOLD,
  SMART_RESUME,
  SOUNDBOARD,
  CHAT_SEEN,
  CHAT_REACT,
  CHAT_TYPING,
  CHANGE_VIDEO,
  QUEUE_SYNC,
  CHAT_EDIT,
  CHAT_UNSEND,
  CHAT_PIN,
  DOODLE_STICKER,
  USER_MOOD,
  SYNC_PULSE,
  CINEMA_FX,
  SYNC_HEARTBEAT,
  SYNC_STATE,
  CLOCK_PING,
  CLOCK_PONG,
  SYNC_PREPARE,
  SYNC_READY,
  SYNC_GO,
  SYNC_PAUSE,
  SYNC_BUFFER_HOLD,
  SYNC_STATE_REQUEST,
  SYNC_STATE_SNAPSHOT,
  SCENE_NUDGE,
  CANVAS_STROKE,
  CANVAS_STAMP,
  CANVAS_BUBBLE,
  CANVAS_CATCH,
}

@Immutable
data class SyncEvent(
  val type: SyncEventType,
  val senderId: String,
  val senderName: String,
  val isHost: Boolean = false,
  val sentAtMs: Long = 0L,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val isPlaying: Boolean = false,
  val ready: Boolean = false,
  val controlPolicy: ControlPolicy = ControlPolicy.EVERYONE,
  val watchMode: WatchMode = WatchMode.LOCAL,
  val mediaRef: String = "",
  val mediaTitle: String = "",
  val text: String = "",
  val messageId: String = "",
  val pingSeq: Long = 0L,
  val pingOrigMs: Long = 0L,
  val countdownStartAtMs: Long = 0L,
  val note: String = "",
  val seq: Long = 0L,
  val executeAtMs: Long = 0L,
  val replyToMsgId: String? = null,
  val replyToSender: String? = null,
  val replyToText: String? = null,
  val reactionEmoji: String? = null,
  val isTypingFlag: Boolean = false,
  val sceneTimestampMs: Long? = null,
  val effectName: String = "",
  val playbackRate: Float = 1.0f,
  val isBuffering: Boolean = false,
  val syncEpoch: Long = 0L,
  val t2Ms: Long = 0L,
  val t3Ms: Long = 0L,
  val t4Ms: Long = 0L,
  val actionSeq: Long = 0L,
  val originPeerId: String = "",
  val sourcePageUrl: String = "",
)

enum class MessageStatus {
  SENT,
  SEEN,
}

@Immutable
data class SharedQueueItem(
  val id: String,
  val title: String,
  val channel: String = "",
  val durationText: String = "",
  val sourceUrl: String = "",
  val watchMode: WatchMode = WatchMode.YOUTUBE,
  val addedBy: String = "",
) {
  val thumbnailUrl: String
    get() = if (watchMode == WatchMode.YOUTUBE && id.isNotBlank()) {
      "https://i.ytimg.com/vi/$id/mqdefault.jpg"
    } else {
      ""
    }
}

/**
 * Pure-JVM deterministic reducer & compact pipe-safe serializer for the shared Up Next queue.
 * Max 20 items, deduplicates by video/source id, and never loops on advance.
 */
object SharedRoomQueueReducer {
  const val MAX_ITEMS = 20

  fun addItem(queue: List<SharedQueueItem>, item: SharedQueueItem): List<SharedQueueItem> {
    val cleanId = item.id.trim()
    if (cleanId.isEmpty() || queue.size >= MAX_ITEMS) return queue
    if (queue.any { it.id == cleanId }) return queue
    return queue + item.copy(
      id = cleanId,
      title = item.title.trim().ifBlank { cleanId }.take(120),
      channel = item.channel.trim().take(60),
      durationText = item.durationText.trim().take(16),
      sourceUrl = item.sourceUrl.trim().take(512),
      addedBy = item.addedBy.trim().take(32),
    )
  }

  fun removeItem(queue: List<SharedQueueItem>, itemId: String): List<SharedQueueItem> {
    if (itemId.isBlank()) return queue
    return queue.filterNot { it.id == itemId }
  }

  /** Returns (nextItemOrNull, remainingQueue) without looping back to previous items. */
  fun popNext(queue: List<SharedQueueItem>): Pair<SharedQueueItem?, List<SharedQueueItem>> {
    if (queue.isEmpty()) return null to emptyList()
    return queue.first() to queue.drop(1)
  }

  /** Compact ASCII-safe wire encoding (no nested JSON needed inside SyncJson flat objects). */
  fun encodeWire(queue: List<SharedQueueItem>): String {
    return queue.take(MAX_ITEMS).joinToString(separator = "\n") { item ->
      listOf(
        cleanField(item.id),
        cleanField(item.title),
        cleanField(item.channel),
        cleanField(item.durationText),
        cleanField(item.sourceUrl),
        item.watchMode.name,
        cleanField(item.addedBy),
      ).joinToString(separator = "\t")
    }
  }

  fun decodeWire(raw: String): List<SharedQueueItem> {
    if (raw.isBlank()) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<SharedQueueItem>(MAX_ITEMS)
    for (line in raw.split('\n')) {
      if (line.isBlank() || out.size >= MAX_ITEMS) continue
      val parts = line.split('\t')
      val id = parts.getOrNull(0)?.trim().orEmpty()
      if (id.isEmpty() || !seen.add(id)) continue
      val modeName = parts.getOrNull(5)?.trim().orEmpty()
      val mode = WatchMode.entries.firstOrNull { it.name == modeName } ?: WatchMode.YOUTUBE
      out.add(
        SharedQueueItem(
          id = id,
          title = parts.getOrNull(1)?.trim().orEmpty().ifBlank { id },
          channel = parts.getOrNull(2)?.trim().orEmpty(),
          durationText = parts.getOrNull(3)?.trim().orEmpty(),
          sourceUrl = parts.getOrNull(4)?.trim().orEmpty(),
          watchMode = mode,
          addedBy = parts.getOrNull(6)?.trim().orEmpty(),
        ),
      )
    }
    return out
  }

  private fun cleanField(value: String): String =
    value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
}

@Immutable
data class ChatMessage(
  val id: String,
  val senderId: String,
  val senderName: String,
  val text: String,
  val timestampMs: Long,
  val isMine: Boolean,
  val isSystem: Boolean = false,
  val status: MessageStatus = MessageStatus.SENT,
  val replyToMsgId: String? = null,
  val replyToSender: String? = null,
  val replyToText: String? = null,
  val reactions: Map<String, String> = emptyMap(),
  val sceneTimestampMs: Long? = null,
  val isEdited: Boolean = false,
  val isUnsent: Boolean = false,
  val effect: MessageEffect = MessageEffect.NONE,
  val doodleBase64: String? = null,
)

/**
 * Pure-JVM reducer for per-sender chat message reactions (`senderId -> emoji`).
 * Deterministic across devices and handles add, switch, and toggle-off cleanly.
 */
object ChatReactionReducer {
  fun toggleSelfReaction(
    currentReactions: Map<String, String>,
    selfSenderId: String,
    emoji: String,
  ): String? {
    val cleanEmoji = emoji.trim()
    if (cleanEmoji.isEmpty()) return null
    return if (currentReactions[selfSenderId] == cleanEmoji) null else cleanEmoji
  }

  fun applyReaction(
    messages: List<ChatMessage>,
    msgId: String,
    senderId: String,
    emoji: String?,
  ): List<ChatMessage> {
    if (msgId.isBlank() || senderId.isBlank()) return messages
    var changed = false
    val cleanEmoji = emoji?.trim()?.takeIf { it.isNotEmpty() }
    val updated = messages.map { msg ->
      if (msg.id != msgId) {
        msg
      } else {
        val nextMap = msg.reactions.toMutableMap()
        val prev = nextMap[senderId]
        if (cleanEmoji == null) {
          if (prev != null) {
            nextMap.remove(senderId)
            changed = true
            msg.copy(reactions = nextMap.toMap())
          } else {
            msg
          }
        } else if (prev != cleanEmoji) {
          nextMap[senderId] = cleanEmoji
          changed = true
          msg.copy(reactions = nextMap.toMap())
        } else {
          msg
        }
      }
    }
    return if (changed) updated else messages
  }

  /** Groups reactions as ordered (emoji, count) pairs for compact pill display. */
  fun groupReactions(reactions: Map<String, String>): List<Pair<String, Int>> {
    if (reactions.isEmpty()) return emptyList()
    val counts = LinkedHashMap<String, Int>()
    for (emoji in reactions.values) {
      if (emoji.isNotBlank()) counts[emoji] = (counts[emoji] ?: 0) + 1
    }
    return counts.entries
      .sortedByDescending { it.value }
      .map { it.key to it.value }
  }
}

/**
 * Pure-JVM throttle & expiry controller for encrypted CHAT_TYPING packets.
 * Emits at most once every 2500ms while typing, immediately on stop/send,
 * and expires stale partner typing pills after 4000ms.
 */
class ChatTypingThrottler(
  private val throttleMs: Long = THROTTLE_MS,
) {
  private var lastEmittedTyping: Boolean = false
  private var lastTrueEmitMs: Long = 0L

  fun reset() {
    lastEmittedTyping = false
    lastTrueEmitMs = 0L
  }

  fun shouldEmit(isTyping: Boolean, nowMs: Long): Boolean {
    return if (isTyping) {
      val allowed = !lastEmittedTyping || lastTrueEmitMs <= 0L || (nowMs - lastTrueEmitMs) >= throttleMs
      if (allowed) {
        lastEmittedTyping = true
        lastTrueEmitMs = nowMs
      }
      allowed
    } else {
      val allowed = lastEmittedTyping
      lastEmittedTyping = false
      lastTrueEmitMs = 0L
      allowed
    }
  }

  companion object {
    const val THROTTLE_MS = 2_500L
    const val PAUSE_STOP_MS = 3_000L
    const val PARTNER_EXPIRE_MS = 4_000L

    fun isPartnerExpired(lastUpdateMs: Long, nowMs: Long): Boolean {
      return lastUpdateMs <= 0L || (nowMs - lastUpdateMs) >= PARTNER_EXPIRE_MS
    }
  }
}

/**
 * Pure-JVM tracker for chat read receipts (SENT -> SEEN), CHAT_SEEN deduplication,
 * and Fullscreen unread message badge counts.
 */
class ChatStateTracker {
  var lastAckedPartnerMsgId: String = ""
    private set
  var unreadCount: Int = 0
    private set

  fun reset() {
    lastAckedPartnerMsgId = ""
    unreadCount = 0
  }

  /** Returns true only when actively viewing chat and this partner msgId hasn't been acknowledged yet. */
  fun shouldSendSeen(latestPartnerMsgId: String, isActivelyViewingChat: Boolean): Boolean {
    if (!isActivelyViewingChat || latestPartnerMsgId.isBlank()) return false
    return latestPartnerMsgId != lastAckedPartnerMsgId
  }

  fun markAckSent(msgId: String) {
    if (msgId.isNotBlank()) lastAckedPartnerMsgId = msgId
  }

  /** Increments unreadCount only when arriving in Fullscreen while chat overlay is closed. */
  fun onIncomingPartnerMessage(isFullscreenWithChatClosed: Boolean): Int {
    if (isFullscreenWithChatClosed) {
      unreadCount = (unreadCount + 1).coerceAtMost(99)
    }
    return unreadCount
  }

  fun resetUnread(): Int {
    unreadCount = 0
    return 0
  }

  /**
   * Marks sender's outgoing messages as SEEN up to [lastSeenMsgId] and/or with
   * `timestampMs <= seenAtMs` (if provided).
   */
  fun applySeenReceipt(
    messages: List<ChatMessage>,
    lastSeenMsgId: String,
    seenAtMs: Long = 0L,
  ): List<ChatMessage> {
    if (lastSeenMsgId.isBlank() && seenAtMs <= 0L) return messages
    val targetIdx = if (lastSeenMsgId.isNotBlank()) {
      messages.indexOfLast { it.isMine && !it.isSystem && it.id == lastSeenMsgId }
    } else {
      -1
    }
    var changed = false
    val updated = messages.mapIndexed { idx, msg ->
      val coveredById = targetIdx >= 0 && idx <= targetIdx
      val coveredByTime = seenAtMs > 0L && msg.timestampMs > 0L && msg.timestampMs <= seenAtMs
      if ((coveredById || coveredByTime) && msg.isMine && !msg.isSystem && msg.status != MessageStatus.SEEN) {
        changed = true
        msg.copy(status = MessageStatus.SEEN)
      } else {
        msg
      }
    }
    return if (changed) updated else messages
  }

  /**
   * Implicit Seen Guarantee: when ANY incoming partner CHAT arrives, every prior outgoing
   * message with `timestampMs <= incomingTimestampMs` (or all prior if timestamp unavailable)
   * is marked SEEN immediately.
   */
  fun markPriorOwnSeenOnIncoming(
    messages: List<ChatMessage>,
    incomingTimestampMs: Long,
  ): List<ChatMessage> {
    var changed = false
    val updated = messages.map { msg ->
      val isPrior = if (incomingTimestampMs > 0L && msg.timestampMs > 0L) {
        msg.timestampMs <= incomingTimestampMs
      } else {
        true
      }
      if (isPrior && msg.isMine && !msg.isSystem && msg.status != MessageStatus.SEEN) {
        changed = true
        msg.copy(status = MessageStatus.SEEN)
      } else {
        msg
      }
    }
    return if (changed) updated else messages
  }
}

@Immutable
data class ReactionParticle(
  val id: Long = 0L,
  val emoji: String = "",
  val laneFraction: Float = 0.5f,
  val spawnedAtMs: Long = 0L,
  val active: Boolean = false,
  val fontSizeSp: Float = 58f,
  val fanDriftPx: Float = 0f,
  val comboCount: Int = 1,
)

@Immutable
data class RecentRoom(
  val roomCode: String,
  val roomPin: String,
  val title: String,
  val watchMode: WatchMode,
  val isHost: Boolean,
  val transportMode: TransportMode = TransportMode.CLOUD_WSS,
  val lanHostIp: String = "",
  val lastUsedMs: Long = 0L,
)

@Immutable
data class RoomSession(
  val roomCode: String = "",
  val roomPin: String = "",
  val isHost: Boolean = false,
  val isSolo: Boolean = false,
  val transportMode: TransportMode = TransportMode.CLOUD_WSS,
  val lanHostIp: String = "",
  val lanPort: Int = DEFAULT_LAN_PORT,
  val watchMode: WatchMode = WatchMode.LOCAL,
  val mediaRef: String = "",
  val mediaTitle: String = "",
  val controlPolicy: ControlPolicy = ControlPolicy.EVERYONE,
  val hostStreamMode: HostStreamMode = HostStreamMode.SYNC_ONLY,
  val streamQuality: StreamQualityPreset = StreamQualityPreset.SMOOTH_480P,
  val fallbackSourcePageUrl: String = "",
) {
  companion object {
    const val DEFAULT_LAN_PORT = 45454
  }
}

@Immutable
data class TrackItem(
  val id: String,
  val groupIndex: Int,
  val trackIndex: Int,
  val label: String,
  val language: String,
  val isSelected: Boolean,
)

@Immutable
data class SubtitleConfig(
  val enabled: Boolean = true,
  val sizeSp: Float = 18f,
  val delayMs: Long = 0L,
  val externalUri: String = "",
  val externalName: String = "",
)

@Immutable
data class UpdateManifest(
  val versionCode: Int,
  val versionName: String,
  val apkUrl: String,
  val sha256: String,
  val notes: String = "",
)

@Immutable
data class RelayDiagnostics(
  val connectedCount: Int = 0,
  val totalRelays: Int = 0,
  val statusLabel: String = "Relay: Idle",
  val lastEvent: String = "no events",
  val lastError: String = "",
  val perRelaySummary: String = "",
  val channelLabel: String = "",
  val hasError: Boolean = false,
) {
  val isConnected: Boolean get() = connectedCount > 0
  val compactDebugLine: String
    get() = buildString {
      append(statusLabel)
      if (lastEvent.isNotBlank()) {
        append(" • ").append(lastEvent)
      } else if (lastError.isNotBlank() && connectedCount == 0) {
        append(" • ").append(lastError.take(28))
      }
    }
}

@Immutable
data class SyncMetrics(
  val rttMs: Long = 0L,
  val clockOffsetMs: Long = 0L,
  val lastDriftMs: Long = 0L,
  val appliedSpeed: Float = 1.0f,
  val calibrationSamples: Int = 0,
  val localDurationMs: Long = 0L,
  val partnerDurationMs: Long = 0L,
  val userSceneOffsetMs: Long = 0L,
  val activeBroker: String = "",
  val relayDetail: String = "",
  val relayLastEvent: String = "",
)

@Immutable
data class ActiveDialogState(
  val showCreateRoom: Boolean = false,
  val showJoinRoom: Boolean = false,
  val showSoloSetup: Boolean = false,
  val showSettings: Boolean = false,
  val showUpdater: Boolean = false,
  val showOffsetSheet: Boolean = false,
  val showAudioSheet: Boolean = false,
  val showSubtitleSheet: Boolean = false,
  val showAudioEnhancerSheet: Boolean = false,
  val showBookmarksSheet: Boolean = false,
  val showQueueSheet: Boolean = false,
  val showSyncRadar: Boolean = false,
  val showLeaveConfirm: Boolean = false,
  val showChatDrawer: Boolean = false,
  val showIntermissionPicker: Boolean = false,
  val showRatingSheet: Boolean = false,
  val showInviteQrSheet: Boolean = false,
  val showScrapbookSheet: Boolean = false,
  val showPollCreator: Boolean = false,
  val showSleepTimerSheet: Boolean = false,
  val showMoreToolsSheet: Boolean = false,
) {
  val hasBlockingOverlay: Boolean
    get() = showCreateRoom ||
      showJoinRoom ||
      showSoloSetup ||
      showSettings ||
      showUpdater ||
      showOffsetSheet ||
      showAudioSheet ||
      showSubtitleSheet ||
      showAudioEnhancerSheet ||
      showBookmarksSheet ||
      showQueueSheet ||
      showSyncRadar ||
      showLeaveConfirm ||
      showChatDrawer ||
      showIntermissionPicker ||
      showRatingSheet ||
      showInviteQrSheet ||
      showScrapbookSheet ||
      showPollCreator ||
      showSleepTimerSheet ||
      showMoreToolsSheet
}
