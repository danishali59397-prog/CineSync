package com.example

import com.example.model.CinemaFxCooldownGuard
import com.example.model.CinemaFxProtocol
import com.example.model.CinemaFxType
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.sync.MqttPacketCodec
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaFxUnitTest {

  @Test
  fun cinemaFx_allSixTypes_roundTripThroughSyncJsonWithExactDurations() {
    val expectedDurations = mapOf(
      CinemaFxType.HORROR_FACE to 5000L,
      CinemaFxType.SCREEN_CRACK to 6000L,
      CinemaFxType.ROMANTIC to 4000L,
      CinemaFxType.SAD_RAIN to 5000L,
      CinemaFxType.FUNNY_POP to 3500L,
      CinemaFxType.SHOCK_ACTION to 3000L,
    )
    assertEquals(6, CinemaFxType.entries.size)

    CinemaFxType.entries.forEachIndexed { index, fxType ->
      val expectedDuration = expectedDurations.getValue(fxType)
      assertEquals(expectedDuration, fxType.durationMs)

      val sentAt = 1_700_000_000_000L + index * 10_000L
      val fx = CinemaFxProtocol.buildLocalFx(
        fxId = "fx_$index",
        fxType = fxType,
        senderId = "user_$index",
        nowMs = sentAt,
      )
      val outgoing = CinemaFxProtocol.toSyncEvent(
        fx = fx,
        senderName = "Host",
        isHost = true,
      )
      val wireJson = SyncJson.encodeEvent(outgoing)
      assertTrue("Missing CINEMA_FX type in $wireJson", wireJson.contains("\"t\":\"CINEMA_FX\""))
      assertTrue("Missing fxType ${fxType.name} in $wireJson", wireJson.contains("\"fxType\":\"${fxType.name}\""))

      val decodedEvent = SyncJson.decodeEvent(wireJson)
      assertNotNull("Failed to decode $wireJson", decodedEvent)
      assertEquals(SyncEventType.CINEMA_FX, decodedEvent!!.type)

      val decodedFx = CinemaFxProtocol.fromSyncEvent(decodedEvent)
      assertNotNull("Failed to map FX for ${fxType.name}", decodedFx)
      assertEquals(fxType, decodedFx!!.fxType)
      assertEquals(expectedDuration, decodedFx.durationMs)
      assertEquals("fx_$index", decodedFx.fxId)
      assertEquals("user_$index", decodedFx.senderId)
      assertEquals(sentAt, decodedFx.sentAtMs)
      assertEquals(sentAt + CinemaFxProtocol.SYNC_LEAD_MS, decodedFx.executeAtMs)
    }
  }

  @Test
  fun cinemaFx_invalidFxType_returnsNullSafely() {
    val badEvent = SyncEvent(
      type = SyncEventType.CINEMA_FX,
      senderId = "u1",
      senderName = "Partner",
      sentAtMs = 1_700_000_000_000L,
      durationMs = 4000L,
      effectName = "UNKNOWN_FX",
    )
    assertNull(CinemaFxProtocol.fromSyncEvent(badEvent))
  }

  @Test
  fun cinemaFx_publishPacket_defaultsToNotRetained() {
    val packet = MqttPacketCodec.encodePublish(
      topic = "cinesync/room123",
      payload = "{\"t\":\"CINEMA_FX\"}".toByteArray(),
      qos = 0,
      packetId = 1,
    )
    // MQTT fixed header byte: retain flag is bit 0 (0x01)
    assertEquals(0, packet[0].toInt() and 0x01)
  }

  @Test
  fun cinemaFx_cooldownGuard_blocksSpamAndAllowsAfter7s() {
    val guard = CinemaFxCooldownGuard()
    val t0 = 100_000L

    assertTrue(guard.canTrigger(nowMs = t0, isFxActive = false))
    guard.markTriggered(t0)

    // Blocked while active
    assertFalse(guard.canTrigger(nowMs = t0 + 1_000L, isFxActive = true))
    // Still blocked after FX ends but inside 7s cooldown
    assertFalse(guard.canTrigger(nowMs = t0 + 5_500L, isFxActive = false))
    assertEquals(1_500L, guard.remainingCooldownMs(t0 + 5_500L))
    // Allowed exactly at 7000ms cooldown expiry
    assertTrue(guard.canTrigger(nowMs = t0 + CinemaFxProtocol.COOLDOWN_MS, isFxActive = false))
    assertEquals(0L, guard.remainingCooldownMs(t0 + CinemaFxProtocol.COOLDOWN_MS))
  }

  @Test
  fun cinemaFx_stalePacketRejected() {
    val fx = CinemaFxProtocol.buildLocalFx(
      fxId = "stale1",
      fxType = CinemaFxType.SCREEN_CRACK,
      senderId = "peer",
      nowMs = 1_000_000L,
    )
    assertFalse(CinemaFxProtocol.isStale(fx, nowMs = 1_005_000L))
    assertTrue(CinemaFxProtocol.isStale(fx, nowMs = 1_000_000L + CinemaFxProtocol.MAX_STALE_MS + 1L))
  }
}
