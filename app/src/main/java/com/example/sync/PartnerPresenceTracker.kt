package com.example.sync

import androidx.compose.runtime.Immutable

enum class RoomPresenceStatus {
  WAITING,   // Alone in room (1/2) — never saw partner yet
  CONNECTED, // Partner alive within 22s (2/2)
  OFFLINE,   // Partner left or timed out (>22s silence) (1/2)
}

@Immutable
data class PartnerPresenceSnapshot(
  val status: RoomPresenceStatus = RoomPresenceStatus.WAITING,
  val partnerName: String = "",
  val partnerClientId: String = "",
  val lastSeenAtMs: Long = 0L,
  val everJoined: Boolean = false,
) {
  val isPartnerOnline: Boolean get() = status == RoomPresenceStatus.CONNECTED
  val countLabel: String get() = if (isPartnerOnline) "2/2" else "1/2"
}

/**
 * Pure-Kotlin state machine for:
 *  1) Live Partner Join / Leave / Heartbeat presence (5s beat, 22s grace timeout, 6s debounce)
 *  2) Deduplicated presence chat system messages (zero joined/offline spam on quick reconnects)
 *  3) Strict self-echo rejection via unique per-session clientId
 *  4) Per-sender monotonically increasing seq guard + 1800ms suppressLocalEventsUntilMs echo killer
 */
class PartnerPresenceTracker(
  private val myClientId: String,
) {
  var snapshot: PartnerPresenceSnapshot = PartnerPresenceSnapshot()
    private set

  private var localSeq: Long = 0L
  private val lastRemoteSeqBySender = HashMap<String, Long>()
  private var suppressLocalEventsUntilMs: Long = 0L
  private var lastAnnouncedState: RoomPresenceStatus = RoomPresenceStatus.WAITING
  private var lastStateAnnouncedAtMs: Long = 0L

  fun nextSeq(): Long {
    localSeq += 1L
    return localSeq
  }

  fun isSelfEcho(senderId: String): Boolean =
    senderId.isNotBlank() && senderId == myClientId

  fun suppressLocalEventsFor(durationMs: Long = REMOTE_SYNC_SUPPRESS_MS, nowMs: Long) {
    val target = nowMs + durationMs.coerceAtLeast(0L)
    if (target > suppressLocalEventsUntilMs) {
      suppressLocalEventsUntilMs = target
    }
  }

  fun isLocalEventSuppressed(nowMs: Long): Boolean = nowMs < suppressLocalEventsUntilMs

  /**
   * Returns true if this incoming playback command (PLAY/PAUSE/SEEK) is fresh and should apply.
   * Drops self-echoes and older/duplicate seq packets per sender.
   */
  fun acceptRemotePlaybackCommand(senderId: String, seq: Long): Boolean {
    if (isSelfEcho(senderId)) return false
    val key = senderId.ifBlank { "__unknown__" }
    if (seq > 0L) {
      val prev = lastRemoteSeqBySender[key] ?: 0L
      if (seq <= prev) return false
      lastRemoteSeqBySender[key] = seq
    }
    return true
  }

  fun resetForNewRoom() {
    snapshot = PartnerPresenceSnapshot()
    localSeq = 0L
    lastRemoteSeqBySender.clear()
    suppressLocalEventsUntilMs = 0L
    lastAnnouncedState = RoomPresenceStatus.WAITING
    lastStateAnnouncedAtMs = 0L
  }

  /**
   * Marks partner as seen on any valid non-self incoming packet.
   * Returns true ONLY on transition into CONNECTED (so UI can fire "Partner joined!" once).
   */
  fun onPartnerPacket(senderId: String, senderName: String, nowMs: Long): Boolean {
    if (isSelfEcho(senderId)) return false
    val wasOnline = snapshot.status == RoomPresenceStatus.CONNECTED
    val resolvedName = senderName.trim().ifBlank { snapshot.partnerName }.ifBlank { "Partner" }
    snapshot = PartnerPresenceSnapshot(
      status = RoomPresenceStatus.CONNECTED,
      partnerName = resolvedName,
      partnerClientId = senderId.ifBlank { snapshot.partnerClientId },
      lastSeenAtMs = nowMs,
      everJoined = true,
    )
    return !wasOnline
  }

  /**
   * Returns true if a chat system message should be appended for a transition to [newStatus].
   * Suppresses duplicate consecutive messages and enforces a 6-second debounce on rapid flaps.
   */
  fun shouldAnnouncePresenceChat(newStatus: RoomPresenceStatus, nowMs: Long, isExplicitLeave: Boolean = false): Boolean {
    if (newStatus == RoomPresenceStatus.WAITING) return false
    if (lastAnnouncedState == newStatus) return false
    if (!isExplicitLeave && lastStateAnnouncedAtMs > 0L && (nowMs - lastStateAnnouncedAtMs) < PRESENCE_DEBOUNCE_MS) {
      return false
    }
    lastAnnouncedState = newStatus
    lastStateAnnouncedAtMs = nowMs
    return true
  }

  /**
   * Marks partner explicitly offline on LEAVE_BYE / LEAVE.
   * Returns true ONLY on transition out of CONNECTED.
   */
  fun onPartnerLeft(senderId: String): Boolean {
    if (isSelfEcho(senderId)) return false
    val wasOnline = snapshot.status == RoomPresenceStatus.CONNECTED
    snapshot = snapshot.copy(
      status = if (snapshot.everJoined) RoomPresenceStatus.OFFLINE else RoomPresenceStatus.WAITING,
      lastSeenAtMs = 0L,
    )
    return wasOnline
  }

  /**
   * Checks whether 22 seconds have passed without a heartbeat/packet from partner.
   * Returns true ONLY on transition CONNECTED -> OFFLINE.
   */
  fun evaluateTimeout(nowMs: Long): Boolean {
    if (snapshot.status != RoomPresenceStatus.CONNECTED) return false
    if (snapshot.lastSeenAtMs <= 0L) return false
    return if (nowMs - snapshot.lastSeenAtMs >= PARTNER_TIMEOUT_MS) {
      snapshot = snapshot.copy(status = RoomPresenceStatus.OFFLINE)
      true
    } else {
      false
    }
  }

  companion object {
    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val PARTNER_TIMEOUT_MS = 22_000L
    const val PRESENCE_DEBOUNCE_MS = 6_000L
    const val REMOTE_SYNC_SUPPRESS_MS = 2_000L
    const val EXO_SUPPRESS_MS = 2_000L
    const val YT_SUPPRESS_MS = 2_000L
    const val YT_HARD_SEEK_THRESHOLD_MS = 1_800L
    const val YT_SEEK_COOLDOWN_MS = 10_000L
    const val EXO_SPEED_DEADZONE_MS = 180L
    const val EXO_HARD_SEEK_THRESHOLD_MS = 1_500L
  }
}
