package com.example

import com.example.model.ChatMessage
import com.example.model.JumboEmojiDetector
import com.example.model.LiveMood
import com.example.model.MAX_DOODLE_BYTES
import com.example.model.MessageEffect
import com.example.model.ProChatReducer
import com.example.model.ProChatWireCodec
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.TimestampParser
import com.example.model.UNSENT_PLACEHOLDER
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProChatFeaturesUnitTest {

  @Test
  fun timestampParser_formatsAndParsesMmSsAndHMmSs() {
    assertEquals("@ 14:22 ", TimestampParser.formatInsertToken(862_000L))
    assertEquals("@ 1:02:05 ", TimestampParser.formatInsertToken(3_725_000L))
    assertEquals(862_000L, TimestampParser.parseTimestampMs("14:22"))
    assertEquals(3_725_000L, TimestampParser.parseTimestampMs("1:02:05"))
    assertNull(TimestampParser.parseTimestampMs("12:99"))
    assertNull(TimestampParser.parseTimestampMs("abc"))

    val tokens = TimestampParser.findTokens("Look at @ 14:22 and also @ 1:02:05!")
    assertEquals(2, tokens.size)
    assertEquals("@ 14:22", tokens[0].raw)
    assertEquals(862_000L, tokens[0].positionMs)
    assertEquals("@ 1:02:05", tokens[1].raw)
    assertEquals(3_725_000L, tokens[1].positionMs)
  }

  @Test
  fun timestampParser_ignoresInvalidTokens() {
    assertTrue(TimestampParser.findTokens("Hello world").isEmpty())
    assertTrue(TimestampParser.findTokens("email@domain.com").isEmpty())
    assertTrue(TimestampParser.findTokens("@ 12:75").isEmpty())
  }

  @Test
  fun jumboEmojiDetector_acceptsOneToThreeEmojisOnly() {
    assertTrue(JumboEmojiDetector.isJumboEmojiOnly("🔥"))
    assertTrue(JumboEmojiDetector.isJumboEmojiOnly("😂🔥"))
    assertTrue(JumboEmojiDetector.isJumboEmojiOnly("❤️ 😍 🍿"))
    assertFalse(JumboEmojiDetector.isJumboEmojiOnly("😂🔥❤️🍿"))
    assertFalse(JumboEmojiDetector.isJumboEmojiOnly("Hello 🔥"))
    assertFalse(JumboEmojiDetector.isJumboEmojiOnly("   "))
    assertFalse(JumboEmojiDetector.isJumboEmojiOnly("123"))
  }

  @Test
  fun proChatReducer_editUnsendAndPinWorkDeterministically() {
    val msg1 = ChatMessage(id = "m1", senderId = "u1", senderName = "Me", text = "First", timestampMs = 1L, isMine = true)
    val msg2 = ChatMessage(
      id = "m2",
      senderId = "u1",
      senderName = "Me",
      text = "Second",
      timestampMs = 2L,
      isMine = true,
      reactions = mapOf("u2" to "❤️"),
      effect = MessageEffect.SHOUT,
    )

    val edited = ProChatReducer.applyEdit(listOf(msg1, msg2), "m1", "First edited")
    assertEquals("First edited", edited[0].text)
    assertTrue(edited[0].isEdited)
    assertEquals("Second", edited[1].text)
    assertFalse(edited[1].isEdited)

    val unsent = ProChatReducer.applyUnsend(edited, "m2")
    assertEquals(UNSENT_PLACEHOLDER, unsent[1].text)
    assertTrue(unsent[1].isUnsent)
    assertFalse(unsent[1].isEdited)
    assertNull(unsent[1].doodleBase64)
    assertTrue(unsent[1].reactions.isEmpty())
    assertEquals(MessageEffect.NONE, unsent[1].effect)

    // Cannot edit an unsent message
    val editAfterUnsend = ProChatReducer.applyEdit(unsent, "m2", "Should ignore")
    assertEquals(UNSENT_PLACEHOLDER, editAfterUnsend[1].text)

    // Pinned lookup ignores unsent messages
    assertEquals("m1", ProChatReducer.findPinnedMessage(unsent, "m1")?.id)
    assertNull(ProChatReducer.findPinnedMessage(unsent, "m2"))
    assertNull(ProChatReducer.findPinnedMessage(unsent, null))
  }

  @Test
  fun proChatWireCodec_roundTripsAndValidatesDoodleSize() {
    assertEquals(MessageEffect.CINEMA_FLOAT, ProChatWireCodec.decodeEffect(ProChatWireCodec.encodeEffect(MessageEffect.CINEMA_FLOAT)))
    assertEquals(MessageEffect.NONE, ProChatWireCodec.decodeEffect("UNKNOWN"))

    assertEquals(LiveMood.SCARED, ProChatWireCodec.decodeUserMood(ProChatWireCodec.encodeUserMood(LiveMood.SCARED)))
    assertNull(ProChatWireCodec.decodeUserMood(""))

    val editPayload = ProChatWireCodec.encodeEditPayload("m1", "Updated line")
    val decodedEdit = ProChatWireCodec.decodeEditPayload(editPayload)
    assertNotNull(decodedEdit)
    assertEquals("m1", decodedEdit!!.first)
    assertEquals("Updated line", decodedEdit.second)

    val ratingPayload = ProChatWireCodec.encodeMovieRating(5, "Interstellar")
    val decodedRating = ProChatWireCodec.decodeMovieRating(ratingPayload)
    assertNotNull(decodedRating)
    assertEquals(5, decodedRating!!.first)
    assertEquals("Interstellar", decodedRating.second)

    val pollPayload = ProChatWireCodec.encodeQuickPoll("p1", "Next ep?", "Yes", "Later")
    val decodedPoll = ProChatWireCodec.decodeQuickPoll(pollPayload)
    assertEquals(listOf("p1", "Next ep?", "Yes", "Later"), decodedPoll)

    // Doodle base64 ceiling check (<= 25KB raw)
    assertFalse(ProChatWireCodec.isValidDoodleBase64(""))
    assertFalse(ProChatWireCodec.isValidDoodleBase64("tiny"))
    val validB64 = "A".repeat(200)
    assertTrue(ProChatWireCodec.isValidDoodleBase64(validB64))
    val oversizedB64 = "A".repeat(((MAX_DOODLE_BYTES + 100) * 4) / 3)
    assertFalse(ProChatWireCodec.isValidDoodleBase64(oversizedB64))
  }

  @Test
  fun syncJson_roundTripsProChatEventsAndEffectName() {
    val chatEvent = SyncEvent(
      type = SyncEventType.CHAT,
      senderId = "u1",
      senderName = "Host",
      text = "Watch this!",
      messageId = "m100",
      effectName = MessageEffect.CINEMA_FLOAT.name,
    )
    val chatJson = SyncJson.encodeEvent(chatEvent)
    val decodedChat = SyncJson.decodeEvent(chatJson)
    assertNotNull(decodedChat)
    assertEquals(SyncEventType.CHAT, decodedChat!!.type)
    assertEquals(MessageEffect.CINEMA_FLOAT.name, decodedChat.effectName)

    val events = listOf(
      SyncEvent(type = SyncEventType.CHAT_EDIT, senderId = "u1", senderName = "Host", messageId = "m1", text = ProChatWireCodec.encodeEditPayload("m1", "Hi!")),
      SyncEvent(type = SyncEventType.CHAT_UNSEND, senderId = "u1", senderName = "Host", messageId = "m1"),
      SyncEvent(type = SyncEventType.CHAT_PIN, senderId = "u1", senderName = "Host", messageId = "m2"),
      SyncEvent(type = SyncEventType.DOODLE_STICKER, senderId = "u1", senderName = "Host", messageId = "d1", text = "A".repeat(120)),
      SyncEvent(type = SyncEventType.USER_MOOD, senderId = "u1", senderName = "Host", text = LiveMood.LAUGHING.name),
      SyncEvent(type = SyncEventType.SYNC_PULSE, senderId = "u1", senderName = "Host"),
    )
    events.forEach { ev ->
      val round = SyncJson.decodeEvent(SyncJson.encodeEvent(ev))
      assertNotNull(round)
      assertEquals(ev.type, round!!.type)
      assertEquals(ev.messageId, round.messageId)
      assertEquals(ev.text, round.text)
    }
  }
}
