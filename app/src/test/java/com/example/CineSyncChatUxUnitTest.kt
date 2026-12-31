package com.example

import com.example.model.ChatMessage
import com.example.model.ChatStateTracker
import com.example.model.MessageStatus
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for CHAT_SEEN read receipts, deduplication, and Fullscreen unread counts.
 */
class CineSyncChatUxUnitTest {

  @Test
  fun chatStateTracker_transitionsSentToSeenForTargetAndEarlierOwnMessages() {
    val tracker = ChatStateTracker()
    val messages = listOf(
      ChatMessage(id = "m1", senderId = "me", senderName = "Me", text = "Hi", timestampMs = 1_000L, isMine = true),
      ChatMessage(id = "p1", senderId = "partner", senderName = "Aisha", text = "Hey!", timestampMs = 2_000L, isMine = false),
      ChatMessage(id = "m2", senderId = "me", senderName = "Me", text = "Ready?", timestampMs = 3_000L, isMine = true),
      ChatMessage(id = "m3", senderId = "me", senderName = "Me", text = "Starting soon", timestampMs = 4_000L, isMine = true),
    )

    // Acknowledge m2 -> m1 and m2 become SEEN, m3 stays SENT
    val afterAck = tracker.applySeenReceipt(messages, "m2")
    assertEquals(MessageStatus.SEEN, afterAck[0].status)
    assertEquals(MessageStatus.SENT, afterAck[1].status) // partner message untouched
    assertEquals(MessageStatus.SEEN, afterAck[2].status)
    assertEquals(MessageStatus.SENT, afterAck[3].status)

    // Unknown msgId leaves list unchanged
    val unchanged = tracker.applySeenReceipt(afterAck, "non_existent")
    assertEquals(afterAck, unchanged)

    // Acknowledge m3 -> m3 now becomes SEEN
    val afterFinal = tracker.applySeenReceipt(afterAck, "m3")
    assertEquals(MessageStatus.SEEN, afterFinal[3].status)
  }

  @Test
  fun chatStateTracker_deduplicatesChatSeenAcknowledgements() {
    val tracker = ChatStateTracker()

    // Not actively viewing -> never send
    assertFalse(tracker.shouldSendSeen("p1", isActivelyViewingChat = false))

    // Blank msgId -> never send
    assertFalse(tracker.shouldSendSeen("", isActivelyViewingChat = true))

    // First active view of p1 -> send once
    assertTrue(tracker.shouldSendSeen("p1", isActivelyViewingChat = true))
    tracker.markAckSent("p1")

    // Repeat of p1 -> suppressed
    assertFalse(tracker.shouldSendSeen("p1", isActivelyViewingChat = true))

    // Newer partner message p2 -> send again
    assertTrue(tracker.shouldSendSeen("p2", isActivelyViewingChat = true))
    tracker.markAckSent("p2")
    assertFalse(tracker.shouldSendSeen("p2", isActivelyViewingChat = true))

    // Reset clears dedup state for new room
    tracker.reset()
    assertTrue(tracker.shouldSendSeen("p1", isActivelyViewingChat = true))
  }

  @Test
  fun chatStateTracker_tracksAndResetsFullscreenUnreadCount() {
    val tracker = ChatStateTracker()
    assertEquals(0, tracker.unreadCount)

    // Portrait / chat open does not increment unreadCount
    assertEquals(0, tracker.onIncomingPartnerMessage(isFullscreenWithChatClosed = false))

    // Fullscreen with chat closed increments unreadCount
    assertEquals(1, tracker.onIncomingPartnerMessage(isFullscreenWithChatClosed = true))
    assertEquals(2, tracker.onIncomingPartnerMessage(isFullscreenWithChatClosed = true))
    assertEquals(2, tracker.unreadCount)

    // Opening chat / returning to Portrait resets unreadCount to 0
    assertEquals(0, tracker.resetUnread())
    assertEquals(0, tracker.unreadCount)

    // Caps at 99
    repeat(120) {
      tracker.onIncomingPartnerMessage(isFullscreenWithChatClosed = true)
    }
    assertEquals(99, tracker.unreadCount)
  }

  @Test
  fun syncJson_roundTripsChatSeenPacket() {
    val seenEvent = SyncEvent(
      type = SyncEventType.CHAT_SEEN,
      senderId = "partner_42",
      senderName = "Aisha",
      sentAtMs = 1_700_000_555L,
      messageId = "msg_abc1",
    )
    val encoded = SyncJson.encodeEvent(seenEvent)
    val decoded = SyncJson.decodeEvent(encoded)
    assertNotNull(decoded)
    assertEquals(SyncEventType.CHAT_SEEN, decoded?.type)
    assertEquals("partner_42", decoded?.senderId)
    assertEquals("msg_abc1", decoded?.messageId)
    assertEquals(1_700_000_555L, decoded?.sentAtMs)
  }

  @Test
  fun chatStateTracker_marksPriorOwnSeenByTimestampAndImplicitPartnerReply() {
    val tracker = ChatStateTracker()
    val messages = listOf(
      ChatMessage(id = "m1", senderId = "me", senderName = "Me", text = "One", timestampMs = 1_000L, isMine = true),
      ChatMessage(id = "m2", senderId = "me", senderName = "Me", text = "Two", timestampMs = 2_000L, isMine = true),
      ChatMessage(id = "m3", senderId = "me", senderName = "Me", text = "Three", timestampMs = 5_000L, isMine = true),
    )

    // CHAT_SEEN with seenAtMs=2500 marks m1 & m2 even when ID isn't matched
    val afterTimeSeen = tracker.applySeenReceipt(messages, lastSeenMsgId = "", seenAtMs = 2_500L)
    assertEquals(MessageStatus.SEEN, afterTimeSeen[0].status)
    assertEquals(MessageStatus.SEEN, afterTimeSeen[1].status)
    assertEquals(MessageStatus.SENT, afterTimeSeen[2].status)

    // Implicit seen guarantee on ANY incoming partner message at timestamp 5_100
    val afterIncoming = tracker.markPriorOwnSeenOnIncoming(afterTimeSeen, incomingTimestampMs = 5_100L)
    assertEquals(MessageStatus.SEEN, afterIncoming[2].status)
  }

  @Test
  fun syncJson_roundTripsReplyMetadataAndRemainsBackwardCompatible() {
    val longSnippet = "x".repeat(200)
    val event = SyncEvent(
      type = SyncEventType.CHAT,
      senderId = "u1",
      senderName = "Aisha",
      sentAtMs = 1_700_000_999L,
      text = "Totally agree!",
      messageId = "m_reply",
      replyToMsgId = "m_orig",
      replyToSender = "Kabir",
      replyToText = longSnippet,
    )
    val encoded = SyncJson.encodeEvent(event)
    val decoded = SyncJson.decodeEvent(encoded)
    assertNotNull(decoded)
    assertEquals("m_orig", decoded?.replyToMsgId)
    assertEquals("Kabir", decoded?.replyToSender)
    assertEquals(SyncJson.MAX_REPLY_TEXT_LEN, decoded?.replyToText?.length)

    // Legacy CHAT packet without rid/rs/rt decodes cleanly with null reply fields
    val legacyJson = """{"t":"CHAT","sid":"u2","sn":"Old","h":false,"at":1000,"pos":0,"dur":0,"pl":false,"rdy":false,"pol":"EVERYONE","wm":"YOUTUBE","mr":"","mt":"","tx":"Hi","mid":"m_old","ps":0,"po":0,"cd":0,"nt":"","sq":0}"""
    val legacyDecoded = SyncJson.decodeEvent(legacyJson)
    assertNotNull(legacyDecoded)
    assertEquals(null, legacyDecoded?.replyToMsgId)
    assertEquals(null, legacyDecoded?.replyToSender)
    assertEquals(null, legacyDecoded?.replyToText)
  }
}
