package com.example

import com.example.model.RelayDiagnostics
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.sync.RoomCrypto
import com.example.sync.SyncEventDeduplicator
import com.example.sync.SyncTransportEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CineSyncV6RelayUnitTest {

  private fun sampleEvent(
    type: SyncEventType = SyncEventType.PLAY,
    senderId: String = "peer-b",
    seq: Long = 1L,
    sentAtMs: Long = 1000L,
    positionMs: Long = 5000L,
    isPlaying: Boolean = true,
    messageId: String = "",
  ) = SyncEvent(
    type = type,
    senderId = senderId,
    senderName = "Partner",
    seq = seq,
    sentAtMs = sentAtMs,
    positionMs = positionMs,
    isPlaying = isPlaying,
    messageId = messageId,
  )

  @Test
  fun deduplicator_rejectsDuplicateAcrossRelays() {
    val dedup = SyncEventDeduplicator(maxEntries = 16)
    val ev = sampleEvent(type = SyncEventType.JOIN_HELLO, seq = 7L, sentAtMs = 42_000L)
    assertTrue(dedup.markAndCheckNew(ev))
    assertFalse(dedup.markAndCheckNew(ev.copy()))
  }

  @Test
  fun deduplicator_acceptsDistinctEvents() {
    val dedup = SyncEventDeduplicator(maxEntries = 16)
    val e1 = sampleEvent(seq = 1L, sentAtMs = 1000L, positionMs = 1000L)
    val e2 = sampleEvent(seq = 2L, sentAtMs = 1000L, positionMs = 1000L)
    val e3 = sampleEvent(type = SyncEventType.PAUSE, seq = 2L, sentAtMs = 1000L, positionMs = 1000L)
    val e4 = sampleEvent(type = SyncEventType.PAUSE, seq = 2L, sentAtMs = 1001L, positionMs = 1000L)
    assertTrue(dedup.markAndCheckNew(e1))
    assertTrue(dedup.markAndCheckNew(e2))
    assertTrue(dedup.markAndCheckNew(e3))
    assertTrue(dedup.markAndCheckNew(e4))
  }

  @Test
  fun deduplicator_evictsOldestPastCapacityAndClears() {
    val dedup = SyncEventDeduplicator(maxEntries = 3)
    val e1 = sampleEvent(seq = 1L)
    val e2 = sampleEvent(seq = 2L)
    val e3 = sampleEvent(seq = 3L)
    val e4 = sampleEvent(seq = 4L)
    assertTrue(dedup.markAndCheckNew(e1))
    assertTrue(dedup.markAndCheckNew(e2))
    assertTrue(dedup.markAndCheckNew(e3))
    assertTrue(dedup.markAndCheckNew(e4)) // evicts e1
    assertFalse(dedup.markAndCheckNew(e2))
    assertTrue(dedup.markAndCheckNew(e1)) // evicted earlier, so accepted again

    dedup.clear()
    assertTrue(dedup.markAndCheckNew(e4))
  }

  @Test
  fun defaultBrokers_usesMirroredReliableRelaysIncludingPort443() {
    val brokers = SyncTransportEngine.DEFAULT_BROKERS
    assertTrue(brokers.size >= 3)
    assertTrue(brokers.any { it.contains("broker.emqx.io") })
    assertTrue(brokers.any { it.contains("test.mosquitto.org") })
    assertTrue(brokers.any { it.contains("mqtt.eclipseprojects.io:443/mqtt") })
    assertFalse(brokers.any { it.contains("broker.hivemq.com:8884") })
    assertTrue(brokers.all { it.startsWith("wss://") })
  }

  @Test
  fun sanitizeWssUrl_enforcesTlsOnlyAndNoWhitespace() {
    assertEquals(
      "wss://custom.example.com:8084/mqtt",
      SyncTransportEngine.sanitizeWssUrl("  wss://custom.example.com:8084/mqtt  "),
    )
    assertNull(SyncTransportEngine.sanitizeWssUrl(""))
    assertNull(SyncTransportEngine.sanitizeWssUrl("   "))
    assertNull(SyncTransportEngine.sanitizeWssUrl("ws://broker.example.com:8083/mqtt"))
    assertNull(SyncTransportEngine.sanitizeWssUrl("http://broker.example.com/mqtt"))
    assertNull(SyncTransportEngine.sanitizeWssUrl("https://broker.example.com/mqtt"))
    assertNull(SyncTransportEngine.sanitizeWssUrl("wss://bad host.com/mqtt"))
    assertNull(SyncTransportEngine.sanitizeWssUrl("wss://bad.com/\nmqtt"))
  }

  @Test
  fun shortBrokerName_mapsKnownAndCustomHosts() {
    assertEquals("emqx", SyncTransportEngine.shortBrokerName("wss://broker.emqx.io:8084/mqtt"))
    assertEquals("mosq", SyncTransportEngine.shortBrokerName("wss://test.mosquitto.org:8081/mqtt"))
    assertEquals("ecl443", SyncTransportEngine.shortBrokerName("wss://mqtt.eclipseprojects.io:443/mqtt"))
    assertEquals("custom.i", SyncTransportEngine.shortBrokerName("wss://custom.io:443/mqtt"))
  }

  @Test
  fun relayDiagnostics_formatsCompactDebugLine() {
    val connected = RelayDiagnostics(
      connectedCount = 2,
      totalRelays = 3,
      statusLabel = "Relay: Connected (2/3)",
      lastEvent = "rx JOIN_HELLO (emqx)",
    )
    assertTrue(connected.isConnected)
    assertEquals("Relay: Connected (2/3) • rx JOIN_HELLO (emqx)", connected.compactDebugLine)

    val errored = RelayDiagnostics(
      connectedCount = 0,
      totalRelays = 3,
      statusLabel = "Relay: Error",
      lastEvent = "",
      lastError = "timeout connecting to broker",
      hasError = true,
    )
    assertFalse(errored.isConnected)
    assertEquals("Relay: Error • timeout connecting to broker", errored.compactDebugLine)
  }

  @Test
  fun roomCrypto_normalizesRoomCodeAndMatchesTopicAcrossDevices() {
    val normalized = RoomCrypto.normalizeRoomCode("  ljet4k  ")
    assertEquals("LJET4K", normalized)
    assertEquals(RoomCrypto.deriveTopic("  ljet4k  "), RoomCrypto.deriveTopic("LJET4K"))
    assertNotEquals(RoomCrypto.deriveTopic("LJET4K"), RoomCrypto.deriveTopic("OTHER1"))
  }
}
