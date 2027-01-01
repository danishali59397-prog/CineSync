package com.example.sync

import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.WatchMode
import com.example.player.buildYouTubeEmbedHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlagshipSyncEngineUnitTest {

  @Test
  fun ntp4Timestamp_computesOffsetMedianAndRejectsOutliers_including4sSkew() {
    val engine = FlagshipSyncEngine()

    // Local clock is 4_000ms behind host clock (skew = +4_000ms).
    // Sample 1: rtt = (10_200 - 10_000) - (14_150 - 14_100) = 150ms
    // offset = ((14_100 - 10_000) + (14_150 - 10_200)) / 2 = (4100 + 3950) / 2 = 4025
    val s1 = engine.recordNtpPong(t1 = 10_000L, t2 = 14_100L, t3 = 14_150L, t4 = 10_200L)
    assertNotNull(s1)
    assertEquals(150L, s1!!.rttMs)
    assertEquals(4_025L, s1.offsetMs)

    // Sample 2: exact symmetric +4_000ms offset, rtt = 80ms
    val s2 = engine.recordNtpPong(t1 = 20_000L, t2 = 24_040L, t3 = 24_060L, t4 = 20_100L)
    assertNotNull(s2)
    assertEquals(80L, s2!!.rttMs)
    assertEquals(4_000L, s2.offsetMs)

    // Sample 3: spike outlier with rtt = 1_800ms (> 1_500ms) -> MUST be discarded
    val outlier = engine.recordNtpPong(t1 = 30_000L, t2 = 39_000L, t3 = 39_000L, t4 = 31_800L)
    assertNull(outlier)

    // Sample 4: clean +3_990ms sample -> median of [3990, 4000, 4025] = 4_000ms
    val s4 = engine.recordNtpPong(t1 = 40_000L, t2 = 44_010L, t3 = 44_030L, t4 = 40_060L)
    assertNotNull(s4)
    assertEquals(40L, s4!!.rttMs)
    assertEquals(3_990L, s4.offsetMs)
    assertEquals(4_000L, engine.clockOffsetMs)
    assertEquals(80L, engine.medianRttMs)
    assertEquals(54_000L, engine.syncedNowMs(50_000L))
  }

  @Test
  fun syncPause_snapsOnlyWhenDriftExceeds250ms() {
    val engine = FlagshipSyncEngine()
    // 1.5s ahead -> must snap back to exact pause frame
    assertTrue(engine.shouldSnapOnPause(localPosMs = 61_500L, exactPosMs = 60_000L))
    // 251ms behind -> must snap
    assertTrue(engine.shouldSnapOnPause(localPosMs = 59_749L, exactPosMs = 60_000L))
    // Within 250ms -> no unnecessary seek jitter
    assertFalse(engine.shouldSnapOnPause(localPosMs = 60_200L, exactPosMs = 60_000L))
    assertFalse(engine.shouldSnapOnPause(localPosMs = 60_250L, exactPosMs = 60_000L))
  }

  @Test
  fun twoPhaseReadyBarrier_prepareReadyGoAnd3500msFailsafe() {
    val engine = FlagshipSyncEngine()
    val epoch = engine.nextEpoch()
    assertEquals(1L, epoch)

    engine.beginPrepare(epoch = epoch, targetPosMs = 120_000L, mediaRef = "vid123", nowMs = 10_000L)
    assertTrue(engine.recordPeerReady(epoch = epoch, peerId = "host"))
    // Still waiting for peer
    assertFalse(engine.isBarrierReady(setOf("host", "peer")))
    // Wrong epoch ignored
    assertFalse(engine.recordPeerReady(epoch = 999L, peerId = "peer"))
    // Failsafe not expired at +3499ms, expired at +3500ms
    assertFalse(engine.isPrepareExpired(13_499L))
    assertTrue(engine.isPrepareExpired(13_500L))

    // Once peer reports ready, barrier completes and schedules GO at syncedNow + 350ms
    assertTrue(engine.recordPeerReady(epoch = epoch, peerId = "peer"))
    assertTrue(engine.isBarrierReady(setOf("host", "peer")))

    val go = engine.completePrepareAndBuildGo(exactPosMs = 120_000L, localNowMs = 11_000L)
    assertNotNull(go)
    assertEquals(epoch, go!!.epoch)
    assertEquals(120_000L, go.exactPosMs)
    assertEquals(11_350L, go.executeAtSyncedMs)
    assertEquals(350L, engine.computeGoDelayMs(go.executeAtSyncedMs, localNowMs = 11_000L))
    assertEquals(0L, engine.computeGoDelayMs(go.executeAtSyncedMs, localNowMs = 11_500L))
    assertNull(engine.prepareState)
  }

  @Test
  fun bufferHold_preservesExactHoldPosAndExpiresAt6000ms() {
    val engine = FlagshipSyncEngine()
    engine.enterBufferHold(epoch = 5L, holdPosMs = 245_800L, peerId = "peerB", nowMs = 20_000L)
    assertEquals(245_800L, engine.bufferHoldState?.holdPosMs)
    assertFalse(engine.isBufferHoldExpired(25_999L))
    assertTrue(engine.isBufferHoldExpired(26_000L))

    // Resume clears buffer hold cleanly
    engine.clearBufferHold()
    assertNull(engine.bufferHoldState)
    assertFalse(engine.isBufferHoldExpired(30_000L))
  }

  @Test
  fun driftController_holdMicroRateAndHardSeekWithLeadComp() {
    val engine = FlagshipSyncEngine()

    // <= 350ms -> Hold (locked, 1.0x)
    assertEquals(
      FlagshipSyncEngine.DriftAction.Hold,
      engine.evaluateDrift(expectedPosMs = 10_350L, localPosMs = 10_000L, nowMs = 1_000L),
    )

    // 350..1200ms behind -> MicroRate 1.05x
    val catchUp = engine.evaluateDrift(expectedPosMs = 10_600L, localPosMs = 10_000L, nowMs = 2_000L)
    assertTrue(catchUp is FlagshipSyncEngine.DriftAction.MicroRate)
    assertEquals(1.05f, (catchUp as FlagshipSyncEngine.DriftAction.MicroRate).rate, 0.0001f)

    // Releases back to 1.0f once |drift| <= 200ms
    val released = engine.evaluateDrift(expectedPosMs = 10_180L, localPosMs = 10_000L, nowMs = 3_000L)
    assertTrue(released is FlagshipSyncEngine.DriftAction.MicroRate)
    assertEquals(1.0f, (released as FlagshipSyncEngine.DriftAction.MicroRate).rate, 0.0001f)

    // 350..1200ms ahead -> MicroRate 0.95x
    val slowDown = engine.evaluateDrift(expectedPosMs = 10_000L, localPosMs = 10_700L, nowMs = 4_000L)
    assertTrue(slowDown is FlagshipSyncEngine.DriftAction.MicroRate)
    assertEquals(0.95f, (slowDown as FlagshipSyncEngine.DriftAction.MicroRate).rate, 0.0001f)

    // Unsupported smooth rate (YouTube) > 850ms -> soft seek with +250ms YT lead comp
    val ytSoftSeek = engine.evaluateDrift(
      expectedPosMs = 10_950L,
      localPosMs = 10_000L,
      nowMs = 5_000L,
      supportsSmoothRate = false,
      isYouTube = true,
    )
    assertTrue(ytSoftSeek is FlagshipSyncEngine.DriftAction.HardSeek)
    assertEquals(11_200L, (ytSoftSeek as FlagshipSyncEngine.DriftAction.HardSeek).targetPosMs)

    // Within 1200ms cooldown -> Hold
    assertEquals(
      FlagshipSyncEngine.DriftAction.Hold,
      engine.evaluateDrift(expectedPosMs = 15_000L, localPosMs = 10_000L, nowMs = 5_800L),
    )

    // After 1200ms cooldown -> >1200ms hard seek with +100ms Exo lead comp
    val exoHardSeek = engine.evaluateDrift(
      expectedPosMs = 15_000L,
      localPosMs = 10_000L,
      nowMs = 6_300L,
      supportsSmoothRate = true,
      isYouTube = false,
    )
    assertTrue(exoHardSeek is FlagshipSyncEngine.DriftAction.HardSeek)
    assertEquals(15_100L, (exoHardSeek as FlagshipSyncEngine.DriftAction.HardSeek).targetPosMs)
  }

  @Test
  fun antiEchoGuard_rejectsStaleEpochsAndSuppressesWindow() {
    val engine = FlagshipSyncEngine()
    assertTrue(engine.acceptEpoch(5L))
    assertFalse(engine.acceptEpoch(4L)) // stale epoch rejected
    assertTrue(engine.acceptEpoch(5L))  // same epoch accepted (e.g. READY/GO in same barrier)
    assertTrue(engine.acceptEpoch(6L))

    engine.suppressLocalBroadcastFor(nowMs = 10_000L)
    assertTrue(engine.isLocalBroadcastSuppressed(11_399L))
    assertFalse(engine.isLocalBroadcastSuppressed(11_400L))
  }

  @Test
  fun videoBrightnessBoost_cyclesPresetsAndFormatsCssFilter() {
    var b = VideoBrightnessBoost.NORMAL
    assertEquals("100%", b.label)
    assertEquals("none", b.cssFilter())
    assertFalse(b.isBoosted)

    b = b.next()
    assertEquals(VideoBrightnessBoost.BOOST_125, b)
    assertEquals("brightness(1.25) contrast(1.04)", b.cssFilter())
    assertTrue(b.isBoosted)

    b = b.next()
    assertEquals(VideoBrightnessBoost.BOOST_145, b)
    assertEquals("brightness(1.45) contrast(1.04)", b.cssFilter())

    b = b.next()
    assertEquals(VideoBrightnessBoost.BOOST_165, b)
    assertEquals("brightness(1.65) contrast(1.04)", b.cssFilter())
    assertEquals(1.0f, b.windowBrightness, 0.0001f)

    b = b.next()
    assertEquals(VideoBrightnessBoost.NORMAL, b)
    assertEquals(-1.0f, b.windowBrightness, 0.0001f)
  }

  @Test
  fun syncJson_roundTripsPart2EventsAndNtpTimestamps() {
    val events = listOf(
      SyncEvent(
        type = SyncEventType.CLOCK_PING,
        senderId = "peerA",
        senderName = "Peer",
        pingSeq = 7L,
        pingOrigMs = 10_000L,
      ),
      SyncEvent(
        type = SyncEventType.CLOCK_PONG,
        senderId = "host",
        senderName = "Host",
        pingSeq = 7L,
        pingOrigMs = 10_000L,
        t2Ms = 14_050L,
        t3Ms = 14_055L,
        t4Ms = 10_110L,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_PREPARE,
        senderId = "host",
        senderName = "Host",
        syncEpoch = 11L,
        positionMs = 95_000L,
        mediaRef = "abc",
      ),
      SyncEvent(
        type = SyncEventType.SYNC_READY,
        senderId = "peerA",
        senderName = "Peer",
        syncEpoch = 11L,
        positionMs = 95_000L,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_GO,
        senderId = "host",
        senderName = "Host",
        syncEpoch = 11L,
        positionMs = 95_000L,
        executeAtMs = 50_350L,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_PAUSE,
        senderId = "peerA",
        senderName = "Peer",
        syncEpoch = 12L,
        positionMs = 99_400L,
        watchMode = WatchMode.YOUTUBE,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_BUFFER_HOLD,
        senderId = "peerA",
        senderName = "Peer",
        syncEpoch = 13L,
        positionMs = 102_000L,
        isBuffering = true,
      ),
    )

    events.forEach { original ->
      val decoded = SyncJson.decodeEvent(SyncJson.encodeEvent(original))
      assertNotNull(decoded)
      assertEquals(original.type, decoded!!.type)
      assertEquals(original.syncEpoch, decoded.syncEpoch)
      assertEquals(original.positionMs, decoded.positionMs)
      assertEquals(original.t2Ms, decoded.t2Ms)
      assertEquals(original.t3Ms, decoded.t3Ms)
      assertEquals(original.t4Ms, decoded.t4Ms)
      assertEquals(original.executeAtMs, decoded.executeAtMs)
      assertEquals(original.isBuffering, decoded.isBuffering)
    }
  }

  @Test
  fun youtubeEmbedHtml_containsFlagshipSyncHooksAndPreservesError152Fix() {
    val html = buildYouTubeEmbedHtml("dQw4w9WgXcQ", "default")
    assertTrue(html.contains("250"))
    assertTrue(html.contains("500"))
    assertTrue(html.contains("pauseAndLock"))
    assertTrue(html.contains("csSetBrightness"))
    assertTrue(html.contains("REMOTE_SEEK_IGNORE_MS = 1200"))
    // Error-152 fix preserved verbatim
    assertTrue(html.contains("https://cinesync.app"))
    assertTrue(html.contains("strict-origin-when-cross-origin"))
  }
}
