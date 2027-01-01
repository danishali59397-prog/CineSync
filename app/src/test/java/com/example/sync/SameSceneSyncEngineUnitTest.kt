package com.example.sync

import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.WatchMode
import com.example.player.buildYouTubeEmbedHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SameSceneSyncEngineUnitTest {

  @Test
  fun expectedHostPosMs_accountsForClockOffsetAndRttLatency() {
    val engine = SameSceneSyncEngine()
    // Local clock is 4_000ms behind host clock; RTT = 200ms (100ms one-way)
    // t0 = 10_000, tRemote = 14_100, t1 = 10_200 -> midpoint = 10_100 -> offset = +4_000ms
    val sample = engine.recordPong(t0 = 10_000L, tRemote = 14_100L, t1 = 10_200L)
    assertEquals(200L, sample.rttMs)
    assertEquals(4_000L, sample.offsetMs)
    assertEquals(4_000L, engine.clockOffsetMs)

    // Host sent position 497_000ms (8:17) at host clock 15_000ms.
    // Follower receives at local now = 11_300ms -> adjustedNow = 15_300ms -> elapsed = 300ms
    val expectedPlaying = engine.expectedHostPosMs(
      hostPosMs = 497_000L,
      sentAtMs = 15_000L,
      isPlaying = true,
      nowMs = 11_300L,
    )
    assertEquals(497_300L, expectedPlaying)

    // While paused, elapsed time must NOT advance
    val expectedPaused = engine.expectedHostPosMs(
      hostPosMs = 497_000L,
      sentAtMs = 15_000L,
      isPlaying = false,
      nowMs = 11_300L,
    )
    assertEquals(497_000L, expectedPaused)
  }

  @Test
  fun expectedHostPosMs_withNegativeClockOffset() {
    val engine = SameSceneSyncEngine()
    // Local clock is 2_500ms ahead of host clock; RTT = 100ms
    engine.recordPong(t0 = 20_000L, tRemote = 17_550L, t1 = 20_100L)
    assertEquals(-2_500L, engine.clockOffsetMs)

    val expected = engine.expectedHostPosMs(
      hostPosMs = 100_000L,
      sentAtMs = 18_000L,
      isPlaying = true,
      nowMs = 20_750L, // adjustedNow = 18_250 -> elapsed = 250ms
    )
    assertEquals(100_250L, expected)
  }

  @Test
  fun driftDecisionTable_steadySoftSyncAndHardSeekFor32sDrift() {
    val engine = SameSceneSyncEngine()

    // 1. <= 800ms -> Hold steady (1.0f, zero stutter)
    assertEquals(
      SameSceneSyncEngine.SyncDecision.Hold,
      engine.evaluateDrift(expectedHostPosMs = 60_800L, localPositionMs = 60_000L, nowMs = 1_000L),
    )
    assertEquals(
      SameSceneSyncEngine.SyncDecision.Hold,
      engine.evaluateDrift(expectedHostPosMs = 60_000L, localPositionMs = 60_800L, nowMs = 2_000L),
    )

    // 2. 800ms < |drift| <= 3000ms -> Soft catch-up (1.08f behind / 0.92f ahead)
    val catchUp = engine.evaluateDrift(expectedHostPosMs = 61_500L, localPositionMs = 60_000L, nowMs = 3_000L)
    assertTrue(catchUp is SameSceneSyncEngine.SyncDecision.SoftRate)
    assertEquals(1.08f, (catchUp as SameSceneSyncEngine.SyncDecision.SoftRate).rate, 0.0001f)
    assertEquals(1_500L, catchUp.driftMs)

    // Hysteresis stays engaged at 550ms until within 400ms
    val stillSoft = engine.evaluateDrift(expectedHostPosMs = 60_550L, localPositionMs = 60_000L, nowMs = 4_000L)
    assertTrue(stillSoft is SameSceneSyncEngine.SyncDecision.SoftRate)
    assertEquals(1.08f, (stillSoft as SameSceneSyncEngine.SyncDecision.SoftRate).rate, 0.0001f)

    // Releases back to 1.0f once |drift| <= 400ms
    val released = engine.evaluateDrift(expectedHostPosMs = 60_350L, localPositionMs = 60_000L, nowMs = 5_000L)
    assertTrue(released is SameSceneSyncEngine.SyncDecision.SoftRate)
    assertEquals(1.0f, (released as SameSceneSyncEngine.SyncDecision.SoftRate).rate, 0.0001f)

    // Ahead by 1_800ms -> slow down to 0.92f
    val slowDown = engine.evaluateDrift(expectedHostPosMs = 60_000L, localPositionMs = 61_800L, nowMs = 6_000L)
    assertTrue(slowDown is SameSceneSyncEngine.SyncDecision.SoftRate)
    assertEquals(0.92f, (slowDown as SameSceneSyncEngine.SyncDecision.SoftRate).rate, 0.0001f)

    // 3. REAL BUG CASE: 32_000ms drift (Phone A at 8:17 = 497_000ms vs Phone B at 7:45 = 465_000ms)
    val hardSeek = engine.evaluateDrift(
      expectedHostPosMs = 497_000L,
      localPositionMs = 465_000L,
      nowMs = 10_000L,
      supportsSmoothRate = false,
    )
    assertTrue(hardSeek is SameSceneSyncEngine.SyncDecision.HardSeek)
    assertEquals(497_000L, (hardSeek as SameSceneSyncEngine.SyncDecision.HardSeek).targetPosMs)
    assertEquals(32_000L, hardSeek.driftMs)

    // 1500ms anti-loop cooldown suppresses immediate duplicate seek
    assertEquals(
      SameSceneSyncEngine.SyncDecision.Hold,
      engine.evaluateDrift(expectedHostPosMs = 497_500L, localPositionMs = 465_000L, nowMs = 11_000L),
    )

    // After 1500ms cooldown expires, large drift STILL triggers hard seek (never ignored!)
    val hardSeekAfterCooldown = engine.evaluateDrift(
      expectedHostPosMs = 498_600L,
      localPositionMs = 465_000L,
      nowMs = 11_600L,
    )
    assertTrue(hardSeekAfterCooldown is SameSceneSyncEngine.SyncDecision.HardSeek)
    assertEquals(498_600L, (hardSeekAfterCooldown as SameSceneSyncEngine.SyncDecision.HardSeek).targetPosMs)
  }

  @Test
  fun driftDecision_withoutSmoothRate_usesGentleSeek() {
    val engine = SameSceneSyncEngine()
    val decision = engine.evaluateDrift(
      expectedHostPosMs = 121_500L,
      localPositionMs = 120_000L,
      nowMs = 5_000L,
      supportsSmoothRate = false,
    )
    assertTrue(decision is SameSceneSyncEngine.SyncDecision.HardSeek)
    assertEquals(121_500L, (decision as SameSceneSyncEngine.SyncDecision.HardSeek).targetPosMs)
  }

  @Test
  fun acceptPacketSeq_rejectsOutOfOrderAndDuplicatePackets() {
    val engine = SameSceneSyncEngine()
    assertTrue(engine.acceptPacketSeq("hostA", 1L))
    assertTrue(engine.acceptPacketSeq("hostA", 5L))
    assertFalse(engine.acceptPacketSeq("hostA", 5L)) // duplicate
    assertFalse(engine.acceptPacketSeq("hostA", 3L)) // out-of-order stale
    assertFalse(engine.acceptPacketSeq("hostA", 0L)) // unsequenced after sequenced
    assertTrue(engine.acceptPacketSeq("hostA", 6L))  // strictly newer

    // Independent per sender
    assertTrue(engine.acceptPacketSeq("peerB", 2L))
    assertFalse(engine.acceptPacketSeq("peerB", 1L))
  }

  @Test
  fun resolveEffectiveHostId_keepsCreatorOrFallsBackToLowestPeerId() {
    assertEquals(
      "peer_z",
      SameSceneSyncEngine.resolveEffectiveHostId("peer_z", setOf("peer_z", "peer_a", "peer_m")),
    )
    assertEquals(
      "peer_a",
      SameSceneSyncEngine.resolveEffectiveHostId("peer_z", setOf("peer_a", "peer_m")),
    )
  }

  @Test
  fun bufferingBarrier_expiresAfter6000msSafetyTimeout() {
    val engine = SameSceneSyncEngine()
    engine.onPartnerBuffering(posMs = 120_000L, nowMs = 10_000L)
    assertTrue(engine.partnerBufferingActive)
    assertFalse(engine.isBarrierExpired(15_999L))
    assertTrue(engine.isBarrierExpired(16_000L))
    engine.clearBufferingBarrier()
    assertFalse(engine.partnerBufferingActive)
  }

  @Test
  fun syncJson_roundTripsSyncHeartbeatSyncStateAndBuffering() {
    val hb = SyncEvent(
      type = SyncEventType.SYNC_HEARTBEAT,
      senderId = "host1",
      senderName = "Host",
      isHost = true,
      sentAtMs = 123_456L,
      positionMs = 497_000L,
      isPlaying = true,
      watchMode = WatchMode.YOUTUBE,
      mediaRef = "dQw4w9WgXcQ",
      seq = 42L,
      playbackRate = 1.0f,
    )
    val decodedHb = SyncJson.decodeEvent(SyncJson.encodeEvent(hb))!!
    assertEquals(SyncEventType.SYNC_HEARTBEAT, decodedHb.type)
    assertEquals(497_000L, decodedHb.positionMs)
    assertEquals(42L, decodedHb.seq)
    assertEquals(1.0f, decodedHb.playbackRate, 0.001f)
    assertEquals("dQw4w9WgXcQ", decodedHb.mediaRef)

    val buf = SyncEvent(
      type = SyncEventType.BUFFERING,
      senderId = "peer2",
      senderName = "Peer",
      positionMs = 200_000L,
      isBuffering = true,
      seq = 43L,
    )
    val decodedBuf = SyncJson.decodeEvent(SyncJson.encodeEvent(buf))!!
    assertEquals(SyncEventType.BUFFERING, decodedBuf.type)
    assertTrue(decodedBuf.isBuffering)
    assertEquals(200_000L, decodedBuf.positionMs)
  }

  @Test
  fun youtubeEmbedHtml_usesIntegerMsSeekGuardAndPreservesError152Fix() {
    val html = buildYouTubeEmbedHtml("dQw4w9WgXcQ", "default")
    assertTrue(html.contains("Math.round(Math.max(0, cur) * 1000)"))
    assertTrue(html.contains("onPlayerStateMs"))
    assertTrue(html.contains("player.seekTo(target, true)"))
    assertTrue(html.contains("REMOTE_SEEK_IGNORE_MS = 1200"))
    assertTrue(html.contains("function csSetActive(active)"))
    assertTrue(html.contains("function csSetRate(rate)"))
    // Error-152 fix untouched
    assertTrue(html.contains("https://cinesync.app"))
    assertTrue(html.contains("strict-origin-when-cross-origin"))
  }
}
