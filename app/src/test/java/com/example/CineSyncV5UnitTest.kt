package com.example

import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.WatchMode
import com.example.sync.PartnerPresenceTracker
import com.example.sync.RoomCrypto
import com.example.sync.RoomPresenceStatus
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CineSyncV5UnitTest {

  @Test
  fun roomCrypto_singleCodeEncryptionAndTopicPrivacy() {
    val code = "K7M2P9"
    val topic = RoomCrypto.deriveTopic(code)
    assertEquals(topic, RoomCrypto.deriveTopic("k7m2p9"))
    assertTrue(topic.startsWith("cinesync/v1/"))
    assertFalse(topic.contains(code, ignoreCase = true))

    val key = RoomCrypto.deriveKey(code)
    val otherKey = RoomCrypto.deriveKey("Q4W8Z2")
    val plain = """{"t":"JOIN_HELLO","n":"Aisha"}"""
    val cipher = RoomCrypto.encrypt(plain, key, code)

    assertEquals(plain, RoomCrypto.decrypt(cipher, key, code))
    assertNull(RoomCrypto.decrypt(cipher, otherKey, code))
    assertNull(RoomCrypto.decrypt(cipher, key, "Q4W8Z2"))
    val tampered = cipher.dropLast(2) + if (cipher.endsWith("AA")) "BB" else "AA"
    assertNull(RoomCrypto.decrypt(tampered, key, code))
  }

  @Test
  fun roomCrypto_strictHttpsAndCustomDeepLinkParsing() {
    val https = RoomCrypto.buildHttpsInviteLink("AB34CD", "192.168.0.10")
    assertEquals(
      "https://danishali59397-prog.github.io/CineSync/join.html?code=AB34CD&ip=192.168.0.10",
      https,
    )
    val parsedHttps = RoomCrypto.parseDeepLink(https)
    assertNotNull(parsedHttps)
    assertEquals("AB34CD", parsedHttps?.roomCode)
    assertEquals("192.168.0.10", parsedHttps?.lanHostIp)

    // Custom scheme
    val parsedCustom = RoomCrypto.parseDeepLink("cinesync://join?code=xy78kp")
    assertNotNull(parsedCustom)
    assertEquals("XY78KP", parsedCustom?.roomCode)
    assertEquals("", parsedCustom?.lanHostIp)

    // Reject spoofed host, insecure HTTP, or invalid room code
    assertNull(RoomCrypto.parseDeepLink("https://danishali59397-prog.github.io.evil.com/CineSync/join.html?code=AB34CD"))
    assertNull(RoomCrypto.parseDeepLink("http://danishali59397-prog.github.io/CineSync/join.html?code=AB34CD"))
    assertNull(RoomCrypto.parseDeepLink("https://danishali59397-prog.github.io/CineSync/join.html?code=12"))
    assertNull(RoomCrypto.parseDeepLink("cinesync://evil?code=AB34CD"))

    // Extract clickable HTTPS link from full WhatsApp invite text
    val inviteText = RoomCrypto.formatInviteMessage("MN56QR", "Inception", "YouTube")
    assertTrue(inviteText.contains(RoomCrypto.INVITE_HTTPS_BASE))
    val fromInvite = RoomCrypto.parseInvite(inviteText)
    assertNotNull(fromInvite)
    assertEquals("MN56QR", fromInvite?.roomCode)

    // Bare 6-char room code paste
    assertEquals("MN56QR", RoomCrypto.parseInvite("mn56qr")?.roomCode)
  }

  @Test
  fun partnerPresenceTracker_transitionsTimeoutsAndAntiEcho() {
    val tracker = PartnerPresenceTracker(myClientId = "me_123")
    assertEquals(RoomPresenceStatus.WAITING, tracker.snapshot.status)
    assertEquals("1/2", tracker.snapshot.countLabel)

    // Self-echo rejected everywhere
    assertTrue(tracker.isSelfEcho("me_123"))
    assertFalse(tracker.onPartnerPacket("me_123", "Me", nowMs = 1_000L))
    assertEquals(RoomPresenceStatus.WAITING, tracker.snapshot.status)

    // Partner joins -> fires transition ONCE
    assertTrue(tracker.onPartnerPacket("partner_9", "Zara", nowMs = 2_000L))
    assertEquals(RoomPresenceStatus.CONNECTED, tracker.snapshot.status)
    assertEquals("2/2", tracker.snapshot.countLabel)
    assertEquals("Zara", tracker.snapshot.partnerName)
    assertFalse(tracker.onPartnerPacket("partner_9", "Zara", nowMs = 7_000L))

    // Timeout before 22s -> stays connected (last seen at 7_000ms)
    assertFalse(tracker.evaluateTimeout(nowMs = 28_999L))
    assertEquals(RoomPresenceStatus.CONNECTED, tracker.snapshot.status)

    // Timeout at 22s -> transitions CONNECTED -> OFFLINE once
    assertTrue(tracker.evaluateTimeout(nowMs = 29_000L))
    assertEquals(RoomPresenceStatus.OFFLINE, tracker.snapshot.status)
    assertEquals("1/2", tracker.snapshot.countLabel)
    assertFalse(tracker.evaluateTimeout(nowMs = 40_000L))

    // Reconnect and explicit LEAVE_BYE
    assertTrue(tracker.onPartnerPacket("partner_9", "Zara", nowMs = 41_000L))
    assertTrue(tracker.onPartnerLeft("partner_9"))
    assertEquals(RoomPresenceStatus.OFFLINE, tracker.snapshot.status)
    assertFalse(tracker.onPartnerLeft("partner_9"))
  }

  @Test
  fun partnerPresenceTracker_monotonicSeqAndSuppressWindow() {
    val tracker = PartnerPresenceTracker(myClientId = "me_123")
    val s1 = tracker.nextSeq()
    val s2 = tracker.nextSeq()
    assertTrue(s2 > s1)

    // Reject self echo command
    assertFalse(tracker.acceptRemotePlaybackCommand("me_123", 10L))
    // Accept increasing remote seq per sender, drop duplicate/stale seq from same sender
    assertTrue(tracker.acceptRemotePlaybackCommand("peer_1", 5L))
    assertFalse(tracker.acceptRemotePlaybackCommand("peer_1", 5L))
    assertFalse(tracker.acceptRemotePlaybackCommand("peer_1", 3L))
    assertTrue(tracker.acceptRemotePlaybackCommand("peer_1", 6L))
    // A second peer with a lower seq counter MUST still be accepted
    assertTrue(tracker.acceptRemotePlaybackCommand("peer_2", 1L))
    assertFalse(tracker.acceptRemotePlaybackCommand("peer_2", 1L))

    // Suppress window for YouTube/Exo callbacks (1800ms)
    tracker.suppressLocalEventsFor(PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS, nowMs = 10_000L)
    assertTrue(tracker.isLocalEventSuppressed(nowMs = 11_799L))
    assertFalse(tracker.isLocalEventSuppressed(nowMs = 11_800L))
  }

  @Test
  fun syncJson_preservesSeqAndRoomSyncStateFields() {
    val event = SyncEvent(
      type = SyncEventType.ROOM_SYNC_STATE,
      senderId = "host_1",
      senderName = "Host",
      isHost = true,
      sentAtMs = 1_750_000_000L,
      positionMs = 42_000L,
      durationMs = 300_000L,
      isPlaying = true,
      watchMode = WatchMode.YOUTUBE,
      mediaRef = "dQw4w9WgXcQ",
      mediaTitle = "Demo Video",
      seq = 17L,
    )
    val decoded = SyncJson.decodeEvent(SyncJson.encodeEvent(event))
    assertNotNull(decoded)
    assertEquals(event, decoded)
  }
}
