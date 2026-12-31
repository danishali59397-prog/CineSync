package com.example

import com.example.model.ChatMessage
import com.example.model.ChatReactionReducer
import com.example.model.ChatTypingThrottler
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM verification for CineSync chat social upgrades:
 * 1. CHAT_REACT add/switch/toggle-off serialization & per-sender reducer
 * 2. CHAT_TYPING throttling (2500ms) & partner auto-expiry (4000ms)
 * 3. sceneTimestampMs ("sts") metadata serialization & legacy backward compatibility
 */
class ChatSocialUpgradeUnitTest {

  private fun baseMsg(id: String = "m1", reactions: Map<String, String> = emptyMap()): ChatMessage =
    ChatMessage(
      id = id,
      senderId = "alice",
      senderName = "Alice",
      text = "Watch this part!",
      timestampMs = 1_700_000_000_000L,
      isMine = false,
      reactions = reactions,
    )

  @Test
  fun reactionReducer_addSwitchAndToggleOffPerSender() {
    val initial = listOf(baseMsg("m1"))

    // Alice adds ❤️
    val afterAliceAdd = ChatReactionReducer.applyReaction(initial, "m1", "alice", "❤️")
    assertEquals(mapOf("alice" to "❤️"), afterAliceAdd.first().reactions)

    // Bob adds ❤️ -> grouped count is 2
    val afterBobAdd = ChatReactionReducer.applyReaction(afterAliceAdd, "m1", "bob", "❤️")
    assertEquals(listOf("❤️" to 2), ChatReactionReducer.groupReactions(afterBobAdd.first().reactions))

    // Bob switches to 😂 via toggle helper
    val bobSwitch = ChatReactionReducer.toggleSelfReaction(afterBobAdd.first().reactions, "bob", "😂")
    assertEquals("😂", bobSwitch)
    val afterBobSwitch = ChatReactionReducer.applyReaction(afterBobAdd, "m1", "bob", bobSwitch)
    assertEquals(
      mapOf("alice" to "❤️", "bob" to "😂"),
      afterBobSwitch.first().reactions,
    )

    // Bob taps 😂 again -> toggle helper returns null (toggle-off)
    val bobRemove = ChatReactionReducer.toggleSelfReaction(afterBobSwitch.first().reactions, "bob", "😂")
    assertNull(bobRemove)
    val afterBobRemove = ChatReactionReducer.applyReaction(afterBobSwitch, "m1", "bob", bobRemove)
    assertEquals(mapOf("alice" to "❤️"), afterBobRemove.first().reactions)
  }

  @Test
  fun chatReact_serializationPreservesExplicitRemovalNull() {
    val addEvent = SyncEvent(
      type = SyncEventType.CHAT_REACT,
      senderId = "alice",
      senderName = "Alice",
      sentAtMs = 10_000L,
      messageId = "msg-42",
      reactionEmoji = "🔥",
    )
    val encodedAdd = SyncJson.encodeEvent(addEvent)
    val decodedAdd = SyncJson.decodeEvent(encodedAdd)
    assertNotNull(decodedAdd)
    assertEquals(SyncEventType.CHAT_REACT, decodedAdd?.type)
    assertEquals("msg-42", decodedAdd?.messageId)
    assertEquals("🔥", decodedAdd?.reactionEmoji)

    val removeEvent = addEvent.copy(seq = 2L, reactionEmoji = null)
    val encodedRemove = SyncJson.encodeEvent(removeEvent)
    assertTrue("Explicit removal should serialize null reaction field", encodedRemove.contains("\"re\":null"))
    val decodedRemove = SyncJson.decodeEvent(encodedRemove)
    assertNotNull(decodedRemove)
    assertEquals(SyncEventType.CHAT_REACT, decodedRemove?.type)
    assertNull(decodedRemove?.reactionEmoji)
  }

  @Test
  fun chatTyping_throttlesAt2500msAndExpiresAt4000ms() {
    val throttler = ChatTypingThrottler(ChatTypingThrottler.THROTTLE_MS)

    // First typing pulse emits immediately
    assertTrue(throttler.shouldEmit(true, nowMs = 1_000L))
    // Rapid keystrokes within 2500ms are suppressed
    assertFalse(throttler.shouldEmit(true, nowMs = 1_200L))
    assertFalse(throttler.shouldEmit(true, nowMs = 3_499L))
    // Once 2500ms elapses, emits again
    assertTrue(throttler.shouldEmit(true, nowMs = 3_500L))
    // Stopping emits immediately once, then suppresses duplicate false
    assertTrue(throttler.shouldEmit(false, nowMs = 4_000L))
    assertFalse(throttler.shouldEmit(false, nowMs = 4_200L))

    // Partner expiry check at 4000ms threshold
    assertFalse(ChatTypingThrottler.isPartnerExpired(lastUpdateMs = 10_000L, nowMs = 13_999L))
    assertTrue(ChatTypingThrottler.isPartnerExpired(lastUpdateMs = 10_000L, nowMs = 14_000L))
    assertTrue(ChatTypingThrottler.isPartnerExpired(lastUpdateMs = 0L, nowMs = 14_000L))
  }

  @Test
  fun chatTyping_serializationRoundTrip() {
    val event = SyncEvent(
      type = SyncEventType.CHAT_TYPING,
      senderId = "bob",
      senderName = "Bob",
      sentAtMs = 5_000L,
      isTypingFlag = true,
    )
    val decoded = SyncJson.decodeEvent(SyncJson.encodeEvent(event))
    assertNotNull(decoded)
    assertEquals(SyncEventType.CHAT_TYPING, decoded?.type)
    assertTrue(decoded?.isTypingFlag == true)
  }

  @Test
  fun sceneBookmark_serializationAndLegacyCompatibility() {
    val taggedChat = SyncEvent(
      type = SyncEventType.CHAT,
      senderId = "alice",
      senderName = "Alice",
      sentAtMs = 8_000L,
      messageId = "m-scene",
      text = "Look at that plot twist!",
      sceneTimestampMs = 4_508_000L, // 1:15:08
    )
    val decoded = SyncJson.decodeEvent(SyncJson.encodeEvent(taggedChat))
    assertNotNull(decoded)
    assertEquals(SyncEventType.CHAT, decoded?.type)
    assertEquals(4_508_000L, decoded?.sceneTimestampMs)

    // Legacy CHAT JSON without "re", "ty", or "sts" must decode cleanly with safe defaults
    val legacyJson = """{"t":"CHAT","sid":"alice","sn":"Alice","at":1000,"mid":"m-old","tx":"Hey!"}"""
    val legacyDecoded = SyncJson.decodeEvent(legacyJson)
    assertNotNull(legacyDecoded)
    assertEquals("Hey!", legacyDecoded?.text)
    assertNull(legacyDecoded?.sceneTimestampMs)
    assertNull(legacyDecoded?.reactionEmoji)
    assertFalse(legacyDecoded?.isTypingFlag == true)
  }
}
