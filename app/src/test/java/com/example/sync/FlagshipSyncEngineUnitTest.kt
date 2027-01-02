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
  fun syncPause_snapsOnlyWhenDriftExceeds150ms() {
    val engine = FlagshipSyncEngine()
    assertTrue(engine.shouldSnapOnPause(localPosMs = 61_500L, exactPosMs = 60_000L))
    assertTrue(engine.shouldSnapOnPause(localPosMs = 59_849L, exactPosMs = 60_000L))
    assertFalse(engine.shouldSnapOnPause(localPosMs = 60_150L, exactPosMs = 60_000L))
    assertFalse(engine.shouldSnapOnPause(localPosMs = 59_900L, exactPosMs = 60_000L))
  }

  @Test
  fun twoPhaseReadyBarrier_prepareReadyGoAnd3000msFailsafe() {
    val engine = FlagshipSyncEngine()
    val epoch = engine.nextEpoch()
    assertEquals(1L, epoch)

    engine.beginPrepare(epoch = epoch, targetPosMs = 120_000L, mediaRef = "vid123", nowMs = 10_000L)
    assertTrue(engine.recordPeerReady(epoch = epoch, peerId = "host"))
    assertFalse(engine.isBarrierReady(setOf("host", "peer")))
    assertFalse(engine.recordPeerReady(epoch = 999L, peerId = "peer"))
    // Failsafe not expired at +2999ms, expired at +3000ms
    assertFalse(engine.isPrepareExpired(12_999L))
    assertTrue(engine.isPrepareExpired(13_000L))

    // Once peer reports ready, barrier completes and schedules GO at syncedNow + 300ms
    assertTrue(engine.recordPeerReady(epoch = epoch, peerId = "peer"))
    assertTrue(engine.isBarrierReady(setOf("host", "peer")))

    val go = engine.completePrepareAndBuildGo(exactPosMs = 120_000L, localNowMs = 11_000L)
    assertNotNull(go)
    assertEquals(epoch, go!!.epoch)
    assertEquals(120_000L, go.exactPosMs)
    assertEquals(11_300L, go.executeAtSyncedMs)
    assertEquals(300L, engine.computeGoDelayMs(go.executeAtSyncedMs, localNowMs = 11_000L))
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

    engine.clearBufferHold()
    assertNull(engine.bufferHoldState)
    assertFalse(engine.isBufferHoldExpired(30_000L))
  }

  @Test
  fun driftController_playerAwareExoWebAndYouTubeWithSettleGuard() {
    val exo = FlagshipSyncEngine()

    // ExoPlayer/WEB_PAGE <= 250ms -> Hold (1.0f)
    assertEquals(
      FlagshipSyncEngine.DriftAction.Hold,
      exo.evaluateDrift(expectedPosMs = 10_250L, localPosMs = 10_000L, nowMs = 1_000L, useMedianFilter = false),
    )

    // 250..900ms behind -> MicroRate 1.06f
    val catchUp = exo.evaluateDrift(expectedPosMs = 10_500L, localPosMs = 10_000L, nowMs = 2_000L, useMedianFilter = false)
    assertTrue(catchUp is FlagshipSyncEngine.DriftAction.MicroRate)
    assertEquals(1.06f, (catchUp as FlagshipSyncEngine.DriftAction.MicroRate).rate, 0.0001f)

    // Release back to 1.0f once |drift| <= 150ms
    val released = exo.evaluateDrift(expectedPosMs = 10_140L, localPosMs = 10_000L, nowMs = 3_000L, useMedianFilter = false)
    assertTrue(released is FlagshipSyncEngine.DriftAction.MicroRate)
    assertEquals(1.0f, (released as FlagshipSyncEngine.DriftAction.MicroRate).rate, 0.0001f)

    // 250..900ms ahead -> MicroRate 0.94f
    val slowDown = exo.evaluateDrift(expectedPosMs = 10_000L, localPosMs = 10_600L, nowMs = 4_000L, useMedianFilter = false)
    assertTrue(slowDown is FlagshipSyncEngine.DriftAction.MicroRate)
    assertEquals(0.94f, (slowDown as FlagshipSyncEngine.DriftAction.MicroRate).rate, 0.0001f)

    // > 900ms -> Exo HardSeek to expectedPosMs + 120ms lead
    val exoHardSeek = exo.evaluateDrift(
      expectedPosMs = 15_000L,
      localPosMs = 10_000L,
      nowMs = 6_000L,
      supportsSmoothRate = true,
      isYouTube = false,
      useMedianFilter = false,
    )
    assertTrue(exoHardSeek is FlagshipSyncEngine.DriftAction.HardSeek)
    assertEquals(15_120L, (exoHardSeek as FlagshipSyncEngine.DriftAction.HardSeek).targetPosMs)

    // YouTube WebView: discrete rates only (never MicroRate)
    val yt = FlagshipSyncEngine()
    assertEquals(
      FlagshipSyncEngine.DriftAction.Hold,
      yt.evaluateDrift(
        expectedPosMs = 10_700L,
        localPosMs = 10_000L,
        nowMs = 1_000L,
        supportsSmoothRate = false,
        isYouTube = true,
        useMedianFilter = false,
      ),
    )

    // YouTube > 700ms -> HardSeek to expectedPosMs + 220ms lead
    val ytHardSeek = yt.evaluateDrift(
      expectedPosMs = 10_800L,
      localPosMs = 10_000L,
      nowMs = 2_000L,
      supportsSmoothRate = false,
      isYouTube = true,
      useMedianFilter = false,
    )
    assertTrue(ytHardSeek is FlagshipSyncEngine.DriftAction.HardSeek)
    assertEquals(11_020L, (ytHardSeek as FlagshipSyncEngine.DriftAction.HardSeek).targetPosMs)

    // YouTube 3000ms post-seek settle guard holds until 5000ms
    assertEquals(
      FlagshipSyncEngine.DriftAction.Hold,
      yt.evaluateDrift(
        expectedPosMs = 15_000L,
        localPosMs = 10_000L,
        nowMs = 4_900L,
        supportsSmoothRate = false,
        isYouTube = true,
        useMedianFilter = false,
      ),
    )
    val ytAfterSettle = yt.evaluateDrift(
      expectedPosMs = 15_000L,
      localPosMs = 10_000L,
      nowMs = 5_000L,
      supportsSmoothRate = false,
      isYouTube = true,
      useMedianFilter = false,
    )
    assertTrue(ytAfterSettle is FlagshipSyncEngine.DriftAction.HardSeek)
  }

  @Test
  fun medianDriftFilter_rejectsSingleSpikeOutlier() {
    val engine = FlagshipSyncEngine()
    assertEquals(120L, engine.filterDriftSample(120L))
    assertEquals(140L, engine.filterDriftSample(140L))
    // Single spike 2500ms -> median of [120, 140, 2500] = 140ms (no stutter!)
    assertEquals(140L, engine.filterDriftSample(2_500L))
    engine.resetDriftFilter()
    assertEquals(50L, engine.filterDriftSample(50L))
  }

  @Test
  fun monotonicActionOrdering_rejectsStaleEpochAndActionSeq() {
    val engine = FlagshipSyncEngine()
    assertTrue(engine.acceptAction(epoch = 3L, actionSeq = 1L, originPeerId = "host"))
    assertFalse(engine.acceptAction(epoch = 2L, actionSeq = 99L, originPeerId = "host"))
    assertFalse(engine.acceptAction(epoch = 3L, actionSeq = 1L, originPeerId = "host"))
    assertTrue(engine.acceptAction(epoch = 3L, actionSeq = 2L, originPeerId = "host"))
    assertTrue(engine.acceptAction(epoch = 4L, actionSeq = 1L, originPeerId = "peer"))

    val stamp1 = engine.nextActionStamp(bumpEpoch = false)
    val stamp2 = engine.nextActionStamp(bumpEpoch = false)
    assertEquals(4L, stamp1.syncEpoch)
    assertTrue(stamp2.actionSeq > stamp1.actionSeq)
    val bumped = engine.nextActionStamp(bumpEpoch = true)
    assertEquals(5L, bumped.syncEpoch)
    assertEquals(1L, bumped.actionSeq)
  }

  @Test
  fun mqttQosSplit_andReconnectBackoffCapAt10s() {
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_PAUSE))
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_PREPARE))
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_READY))
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_GO))
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_STATE_REQUEST))
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_STATE_SNAPSHOT))
    assertEquals(1, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_BUFFER_HOLD))

    assertEquals(0, FlagshipSyncEngine.mqttQosFor(SyncEventType.SYNC_HEARTBEAT))
    assertEquals(0, FlagshipSyncEngine.mqttQosFor(SyncEventType.CLOCK_PING))
    assertEquals(0, FlagshipSyncEngine.mqttQosFor(SyncEventType.CLOCK_PONG))

    assertEquals(1L, FlagshipSyncEngine.reconnectBackoffSeconds(0))
    assertEquals(2L, FlagshipSyncEngine.reconnectBackoffSeconds(1))
    assertEquals(4L, FlagshipSyncEngine.reconnectBackoffSeconds(2))
    assertEquals(8L, FlagshipSyncEngine.reconnectBackoffSeconds(3))
    assertEquals(10L, FlagshipSyncEngine.reconnectBackoffSeconds(4))
    assertEquals(10L, FlagshipSyncEngine.reconnectBackoffSeconds(99))
  }

  @Test
  fun absoluteSeekClamping_andLiveTimestampFormatting() {
    assertEquals(0L, FlagshipSyncEngine.computeAbsoluteSeekTarget(currentPosMs = 3_000L, deltaMs = -10_000L, durationMs = 120_000L))
    assertEquals(120_000L, FlagshipSyncEngine.computeAbsoluteSeekTarget(currentPosMs = 115_000L, deltaMs = 10_000L, durationMs = 120_000L))
    assertEquals(70_000L, FlagshipSyncEngine.computeAbsoluteSeekTarget(currentPosMs = 60_000L, deltaMs = 10_000L, durationMs = 120_000L))

    assertEquals("00:00", FlagshipSyncEngine.formatMovieTimestamp(0L))
    assertEquals("08:17", FlagshipSyncEngine.formatMovieTimestamp(497_000L))
    assertEquals("1:05:09", FlagshipSyncEngine.formatMovieTimestamp(3_909_000L))
  }

  @Test
  fun webAdRedirectBlocker_blocksDangerousSchemesAndAdsButAllowsMediaAndGoogle() {
    assertTrue(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("intent://evil/#Intent;end"))
    assertTrue(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("market://details?id=ad.app"))
    assertTrue(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("tel:+123456789"))
    assertTrue(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("sms:1234"))
    assertTrue(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("mailto:spam@example.com"))
    assertTrue(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("https://popads.net/popunder"))

    assertFalse(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("https://www.google.com/search?q=movie"))
    assertFalse(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("https://cdn.example.com/movie/master.m3u8"))
    assertFalse(com.example.discovery.WebMovieAdBlocker.shouldBlockNavigation("https://cdn.example.com/movie/file.mp4"))
  }

  @Test
  fun antiEchoGuard_rejectsStaleEpochsAndSuppressesWindow() {
    val engine = FlagshipSyncEngine()
    assertTrue(engine.acceptEpoch(5L))
    assertFalse(engine.acceptEpoch(4L))
    assertTrue(engine.acceptEpoch(5L))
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
  fun syncJson_roundTripsPart3EventsStateSnapshotAndActionSeq() {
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
        actionSeq = 1L,
        originPeerId = "host_1",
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
        actionSeq = 2L,
        originPeerId = "host_1",
        positionMs = 95_000L,
        executeAtMs = 50_300L,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_PAUSE,
        senderId = "peerA",
        senderName = "Peer",
        syncEpoch = 12L,
        actionSeq = 1L,
        originPeerId = "peer_A",
        positionMs = 99_400L,
        watchMode = WatchMode.YOUTUBE,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_STATE_REQUEST,
        senderId = "peerA",
        senderName = "Peer",
        syncEpoch = 12L,
      ),
      SyncEvent(
        type = SyncEventType.SYNC_STATE_SNAPSHOT,
        senderId = "host",
        senderName = "Host",
        syncEpoch = 12L,
        watchMode = WatchMode.WEB_PAGE,
        mediaRef = "https://example.com/movie",
        positionMs = 497_000L,
        isPlaying = true,
        sentAtMs = 1_700_000_000_000L,
        originPeerId = "host_1",
      ),
    )

    events.forEach { original ->
      val decoded = SyncJson.decodeEvent(SyncJson.encodeEvent(original))
      assertNotNull(decoded)
      assertEquals(original.type, decoded!!.type)
      assertEquals(original.syncEpoch, decoded.syncEpoch)
      assertEquals(original.actionSeq, decoded.actionSeq)
      assertEquals(original.originPeerId, decoded.originPeerId)
      assertEquals(original.positionMs, decoded.positionMs)
      assertEquals(original.t2Ms, decoded.t2Ms)
      assertEquals(original.t3Ms, decoded.t3Ms)
      assertEquals(original.t4Ms, decoded.t4Ms)
      assertEquals(original.executeAtMs, decoded.executeAtMs)
      assertEquals(original.isBuffering, decoded.isBuffering)
      assertEquals(original.mediaRef, decoded.mediaRef)
      assertEquals(original.watchMode, decoded.watchMode)
    }
  }

  @Test
  fun youtubeEmbedHtml_containsFlagshipSyncHooksAndPreservesError152Fix() {
    val html = buildYouTubeEmbedHtml("dQw4w9WgXcQ", "default")
    assertTrue(html.contains("250"))
    assertTrue(html.contains("500"))
    assertTrue(html.contains("pauseAndLock"))
    assertTrue(html.contains("cinesyncPlayAt"))
    assertTrue(html.contains("cinesyncPrepareAt"))
    assertTrue(html.contains("cinesyncApplyAbrCap"))
    assertTrue(html.contains("onPlaybackQualityChange"))
    assertTrue(html.contains("getAvailablePlaybackRates"))
    assertTrue(html.contains("csSetBrightness"))
    assertTrue(html.contains("REMOTE_SEEK_IGNORE_MS = 1400"))
    // Error-152 fix preserved verbatim
    assertTrue(html.contains("https://cinesync.app"))
    assertTrue(html.contains("strict-origin-when-cross-origin"))
  }
}
