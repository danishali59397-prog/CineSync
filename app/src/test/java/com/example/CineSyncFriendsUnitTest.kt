package com.example

import com.example.friends.DirectMessage
import com.example.friends.FriendCodeCodec
import com.example.friends.FriendEntry
import com.example.friends.FriendsCrypto
import com.example.friends.FriendsHistoryCodec
import com.example.friends.FriendsPacket
import com.example.friends.FriendsPacketCodec
import com.example.friends.FriendsPacketType
import com.example.friends.FriendsRelayController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for CineSync Friends Hub, encrypted DM, and 1-tap Room Invite logic.
 */
class CineSyncFriendsUnitTest {

  @Test
  fun friendCodeCodec_generatesValidNormalizedCodesAndSymmetricTopics() {
    val codeA = FriendCodeCodec.generateFriendCode()
    val codeB = FriendCodeCodec.generateFriendCode()
    assertTrue(codeA.matches(Regex("^CS-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{4}$")))
    assertTrue(FriendCodeCodec.isValid(codeA))
    assertTrue(FriendCodeCodec.isValid(codeA.replace("-", "").lowercase()))
    assertFalse(FriendCodeCodec.isValid("XX-1234"))
    assertFalse(FriendCodeCodec.isValid("CS-00"))

    // 4-char shorthand auto-prefixes CS-
    assertEquals("CS-AB23", FriendCodeCodec.formatDisplay("ab23"))
    assertEquals("CS-AB23", FriendCodeCodec.formatDisplay("cs-ab23"))

    // DM topic hash is identical regardless of parameter order
    val topicAB = FriendCodeCodec.deriveDmTopic(codeA, codeB)
    val topicBA = FriendCodeCodec.deriveDmTopic(codeB, codeA)
    assertEquals(topicAB, topicBA)
    assertTrue(topicAB.startsWith("cinesync/dm/"))

    assertEquals("cinesync/inbox/CS-AB23", FriendCodeCodec.deriveInboxTopic("csab23"))
  }

  @Test
  fun friendsCrypto_roundTripsEncryptDecryptAndRejectsWrongAadOrTamper() {
    val topic = FriendCodeCodec.deriveDmTopic("CS-AB23", "CS-CD45")
    val key = FriendsCrypto.deriveDmKey("CS-AB23", "CS-CD45")
    val otherKey = FriendsCrypto.deriveDmKey("CS-AB23", "CS-EF67")

    val secretText = "Meet in CineSync at 9pm! 🍿"
    val encrypted = FriendsCrypto.encrypt(secretText, key, topic)
    assertFalse(encrypted.contains("Meet in CineSync"))

    assertEquals(secretText, FriendsCrypto.decrypt(encrypted, key, topic))
    assertNull(FriendsCrypto.decrypt(encrypted, key, "cinesync/dm/wrong"))
    assertNull(FriendsCrypto.decrypt(encrypted, otherKey, topic))
    assertNull(FriendsCrypto.decrypt(encrypted.dropLast(2) + "AA", key, topic))
  }

  @Test
  fun friendsPacketCodec_roundTripsDmAndRoomInvitePackets() {
    val dm = FriendsPacket(
      type = FriendsPacketType.DM,
      id = "dm_001",
      senderCode = "CS-AB23",
      senderName = "Aisha",
      sentAtMs = 1_700_000_000L,
      text = "Ready for \"Interstellar\"?\nPopcorn ready!",
    )
    val decodedDm = FriendsPacketCodec.decode(FriendsPacketCodec.encode(dm))
    assertNotNull(decodedDm)
    assertEquals(dm, decodedDm)

    val invite = FriendsPacket(
      type = FriendsPacketType.ROOM_INVITE,
      id = "inv_001",
      senderCode = "CS-AB23",
      senderName = "Aisha",
      sentAtMs = 1_700_000_123L,
      roomCode = "LJET4K",
      mediaTitle = "Dune Part Two",
      watchMode = "YOUTUBE",
    )
    val decodedInv = FriendsPacketCodec.decode(FriendsPacketCodec.encode(invite))
    assertNotNull(decodedInv)
    assertEquals(invite, decodedInv)
  }

  @Test
  fun friendsHistoryCodec_capsMessagesAt100DedupsAndRoundTripsFriends() {
    var list = emptyList<DirectMessage>()
    for (i in 1..125) {
      list = FriendsHistoryCodec.appendMessageCapped(
        list,
        DirectMessage(
          id = "m_$i",
          senderCode = "CS-AB23",
          senderName = "Aisha",
          text = "Message #$i",
          sentAtMs = i * 1_000L,
          isMine = i % 2 == 0,
        ),
      )
    }
    assertEquals(100, list.size)
    assertEquals("m_26", list.first().id)
    assertEquals("m_125", list.last().id)

    // Duplicate ID ignored
    val deduped = FriendsHistoryCodec.appendMessageCapped(list, list.last())
    assertEquals(100, deduped.size)

    val decodedMsgs = FriendsHistoryCodec.decodeMessages(FriendsHistoryCodec.encodeMessages(list))
    assertEquals(100, decodedMsgs.size)
    assertEquals(list.first(), decodedMsgs.first())
    assertEquals(list.last(), decodedMsgs.last())

    val friends = listOf(
      FriendEntry("CS-AB23", "Aisha", addedAtMs = 100L, lastSeenMs = 50_000L, lastMessagePreview = "Hey!", unreadCount = 2),
      FriendEntry("CS-XY89", "Zain", addedAtMs = 200L, lastSeenMs = 0L),
    )
    val decodedFriends = FriendsHistoryCodec.decodeFriends(FriendsHistoryCodec.encodeFriends(friends))
    assertEquals(friends, decodedFriends)
    assertTrue(decodedFriends[0].isOnline(nowMs = 60_000L))
    assertFalse(decodedFriends[0].isOnline(nowMs = 120_000L))
    assertFalse(decodedFriends[1].isOnline(nowMs = 60_000L))
  }

  @Test
  fun encodeUnsubscribe_buildsValidMqtt311UnsubscribeHeader() {
    val packet = FriendsRelayController.encodeUnsubscribe(packetId = 0x0102, topicFilter = "cinesync/dm/abc")
    // Fixed header byte must be 0xA2 (type 10 = UNSUBSCRIBE, flags = 0010)
    assertEquals(0xA2.toByte(), packet[0])
    // Packet ID follows remaining length (1 byte here)
    assertEquals(0x01.toByte(), packet[2])
    assertEquals(0x02.toByte(), packet[3])
    val topicLen = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
    assertEquals("cinesync/dm/abc".length, topicLen)
  }
}
