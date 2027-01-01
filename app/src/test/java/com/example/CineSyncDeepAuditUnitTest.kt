package com.example

import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.player.YouTubeSeekMath
import com.example.sync.PartnerPresenceTracker
import com.example.sync.RoomPresenceStatus
import com.example.sync.SmartSyncBrain
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM regression tests for the Deep End-to-End Audit fixes (no Robolectric).
 */
class CineSyncDeepAuditUnitTest {

  @Test
  fun youtubeSeekMath_convertsMsToSecondsAndClampsSafely() {
    // Standard ms -> seconds
    assertEquals(42.5, YouTubeSeekMath.toSafeSeekSeconds(42_500L, 180_000L), 0.0001)

    // Negative position clamps to 0.0
    assertEquals(0.0, YouTubeSeekMath.toSafeSeekSeconds(-5_000L, 120_000L), 0.0001)

    // Position past duration clamps to durationSec - 1.0
    assertEquals(119.0, YouTubeSeekMath.toSafeSeekSeconds(125_000L, 120_000L), 0.0001)
    assertEquals(119.0, YouTubeSeekMath.toSafeSeekSeconds(119_900L, 120_000L), 0.0001)

    // Very short video (< 1s) clamps safely to 0.0
    assertEquals(0.0, YouTubeSeekMath.toSafeSeekSeconds(500L, 800L), 0.0001)

    // Unknown duration (0ms) still converts ms -> seconds without throwing
    assertEquals(15.25, YouTubeSeekMath.toSafeSeekSeconds(15_250L, 0L), 0.0001)

    // JS call format
    assertEquals("syncSeek(30.0, true)", YouTubeSeekMath.buildSyncSeekJs(30_000L, 120_000L, shouldPlay = true))
    assertEquals("syncSeek(119.0, false)", YouTubeSeekMath.buildSyncSeekJs(200_000L, 120_000L, shouldPlay = false))
  }

  @Test
  fun smartSyncBrain_youtubeNeverSpeedNudgesAndEnforcesCalmSeekCooldown() {
    val brain = SmartSyncBrain()
    val testDrifts = listOf(100L, 300L, 800L, 1_500L, 2_200L, 3_400L, 3_500L, 4_000L, 9_000L, -600L, -3_000L, -5_000L)
    for (drift in testDrifts) {
      val decision = brain.evaluateDrift(expectedPosMs = 20_000L + drift, localPosMs = 20_000L, isYouTube = true, nowMs = 50_000L)
      assertFalse(
        "YouTube must never emit SpeedNudge for drift=$drift",
        decision is SmartSyncBrain.Decision.SpeedNudge,
      )
    }

    // Exact boundary: 1800ms holds; 1801ms requires 2 consecutive ticks before seeking
    brain.reset()
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 21_800L, localPosMs = 20_000L, isYouTube = true, nowMs = 100_000L),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 21_801L, localPosMs = 20_000L, isYouTube = true, nowMs = 100_000L),
    )
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 21_801L, localPosMs = 20_000L, isYouTube = true, nowMs = 102_500L) is SmartSyncBrain.Decision.HardSeek,
    )

    // Cooldown of 10000ms blocks rapid back-to-back seeks
    brain.markYouTubeSeek(100_000L)
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 105_000L),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 109_999L),
    )
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 110_000L) is SmartSyncBrain.Decision.HardSeek,
    )

    // User action suppresses auto-seek for 2000ms
    brain.reset()
    brain.markUserAction(200_000L)
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 201_000L),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 201_999L),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 202_000L),
    )
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 204_500L) is SmartSyncBrain.Decision.HardSeek,
    )
  }

  @Test
  fun playbackPacketGuard_dropsDuplicateEventIdsAndStaleReplays() {
    val guard = com.example.sync.PlaybackPacketGuard(maxIds = 100, maxStaleMs = 5_000L)
    // Fresh packet accepted once
    assertTrue(guard.shouldAccept(eventId = "evt_1", sentAtMs = 10_000L, nowMs = 10_500L))
    // Duplicate eventId rejected
    assertFalse(guard.shouldAccept(eventId = "evt_1", sentAtMs = 10_000L, nowMs = 10_800L))
    // Stale MQTT replay (> 5000ms old) rejected
    assertFalse(guard.shouldAccept(eventId = "evt_stale", sentAtMs = 10_000L, nowMs = 15_001L))
    // Exact boundary (5000ms old) still accepted
    assertTrue(guard.shouldAccept(eventId = "evt_edge", sentAtMs = 10_000L, nowMs = 15_000L))

    // Bounded capacity evicts oldest beyond 100
    for (i in 1..105) {
      assertTrue(guard.shouldAccept(eventId = "id_$i", sentAtMs = 20_000L, nowMs = 20_100L))
    }
    assertTrue(guard.shouldAccept(eventId = "id_1", sentAtMs = 20_000L, nowMs = 20_200L))
    assertFalse(guard.shouldAccept(eventId = "id_105", sentAtMs = 20_000L, nowMs = 20_200L))
  }

  @Test
  fun youtubeEmbedConfig_shouldLoadVideoGuardsUnchangedVideoIdAndDisablesLoop() {
    assertFalse(com.example.player.YouTubeEmbedConfig.shouldLoadVideo("dQw4w9WgXcQ", "dQw4w9WgXcQ"))
    assertFalse(
      com.example.player.YouTubeEmbedConfig.shouldLoadVideo(
        "dQw4w9WgXcQ",
        "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      ),
    )
    assertTrue(com.example.player.YouTubeEmbedConfig.shouldLoadVideo("dQw4w9WgXcQ", "9bZkp7q19f0"))
    assertTrue(
      com.example.player.YouTubeEmbedConfig.buildEmbedUrl("dQw4w9WgXcQ", useNocookie = false).contains("loop=0"),
    )
    assertTrue(
      com.example.player.YouTubeEmbedConfig.buildEmbedUrl("dQw4w9WgXcQ", useNocookie = true).contains("loop=0"),
    )
    assertEquals(
      12_500L,
      SmartSyncBrain.projectHostPositionMs(hostPosMs = 10_000L, sentAtMs = 5_000L, nowMs = 7_500L, clockOffsetMs = 0L, isPlaying = true),
    )
    assertEquals(
      10_000L,
      SmartSyncBrain.projectHostPositionMs(hostPosMs = 10_000L, sentAtMs = 5_000L, nowMs = 7_500L, clockOffsetMs = 0L, isPlaying = false),
    )
  }

  @Test
  fun smartSyncBrain_trimmedMeanRttExecuteLeadAndPlaybackGuards() {
    val brain = SmartSyncBrain()
    // 5-sample window drops lowest (80) and highest (900) outlier spike -> mean(90, 95, 100) = 95ms
    listOf(80L, 90L, 95L, 100L, 900L).forEach { brain.recordRttSample(it) }
    assertEquals(95L, brain.rollingRttMs)

    // Capped executeAtMs lead time: max(200, min(850, rttMs / 2 + 140))
    assertEquals(200L, SmartSyncBrain.computeExecuteLeadMs(0L))
    assertEquals(200L, SmartSyncBrain.computeExecuteLeadMs(100L))
    assertEquals(290L, SmartSyncBrain.computeExecuteLeadMs(300L))
    assertEquals(850L, SmartSyncBrain.computeExecuteLeadMs(2_000L))
    assertEquals(10_290L, SmartSyncBrain.computeExecuteAtMs(nowSyncedMs = 10_000L, rttMs = 300L))

    // Guard against drift correction when paused, buffering, or actively seeking
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 25_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 50_000L, isPlaying = false),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 25_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 50_000L, isBuffering = true),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 25_000L, localPosMs = 20_000L, isYouTube = false, isSeeking = true),
    )
  }

  @Test
  fun syncJson_roundTripsExecuteAtMsAndDefaultsMissingField() {
    val event = SyncEvent(
      type = SyncEventType.PLAY,
      senderId = "host_1",
      senderName = "Host",
      isHost = true,
      sentAtMs = 100_000L,
      positionMs = 42_000L,
      isPlaying = true,
      executeAtMs = 100_320L,
    )
    val encoded = SyncJson.encodeEvent(event)
    assertTrue(encoded.contains("\"ex\":100320"))
    val decoded = SyncJson.decodeEvent(encoded)
    assertNotNull(decoded)
    assertEquals(100_320L, decoded?.executeAtMs)

    val noAnchor = SyncJson.encodeEvent(event.copy(executeAtMs = 0L))
    assertFalse(noAnchor.contains("\"ex\":"))
    val decodedNoAnchor = SyncJson.decodeEvent(noAnchor)
    assertEquals(0L, decodedNoAnchor?.executeAtMs)
  }

  @Test
  fun partnerPresenceTracker_dedupsAndDebouncesSystemChatMessages() {
    val tracker = PartnerPresenceTracker(myClientId = "host_a")

    // WAITING never emits chat
    assertFalse(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.WAITING, nowMs = 1_000L))

    // First CONNECTED announces once
    assertTrue(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.CONNECTED, nowMs = 2_000L))
    // Consecutive CONNECTED suppressed
    assertFalse(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.CONNECTED, nowMs = 20_000L))

    // Rapid OFFLINE flap within 6s debounce is suppressed
    assertFalse(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.OFFLINE, nowMs = 7_999L))
    // After 6s debounce, OFFLINE is allowed
    assertTrue(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.OFFLINE, nowMs = 8_000L))
    // Consecutive OFFLINE suppressed
    assertFalse(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.OFFLINE, nowMs = 25_000L))

    // Explicit leave bypasses debounce window immediately
    assertTrue(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.CONNECTED, nowMs = 15_000L))
    assertTrue(tracker.shouldAnnouncePresenceChat(RoomPresenceStatus.OFFLINE, nowMs = 16_000L, isExplicitLeave = true))
  }

  @Test
  fun youtubeEmbedConfig_usesNonYoutubeOriginReferrerAndSingleNocookieRetry() {
    val origin = com.example.player.YouTubeEmbedConfig.APP_ORIGIN
    assertTrue(origin.startsWith("https://"))
    assertFalse(origin.contains("youtube.com"))
    assertEquals("strict-origin-when-cross-origin", com.example.player.YouTubeEmbedConfig.REFERRER_POLICY)

    val primary = com.example.player.YouTubeEmbedConfig.buildEmbedUrl("dQw4w9WgXcQ", useNocookie = false)
    assertTrue(primary.startsWith("https://www.youtube.com/embed/dQw4w9WgXcQ?"))
    assertTrue(primary.contains("enablejsapi=1"))
    assertTrue(primary.contains("controls=0"))
    assertTrue(primary.contains("origin=https%3A%2F%2Fcinesync.app"))

    val fallback = com.example.player.YouTubeEmbedConfig.buildEmbedUrl(
      "dQw4w9WgXcQ",
      useNocookie = true,
      startSeconds = 42.7,
      autoplay = true,
    )
    assertTrue(fallback.startsWith("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?"))
    assertTrue(fallback.contains("enablejsapi=1"))
    assertTrue(fallback.contains("playsinline=1"))
    assertTrue(fallback.contains("controls=0"))
    assertTrue(fallback.contains("rel=0"))
    assertTrue(fallback.contains("origin=https%3A%2F%2Fcinesync.app"))
    assertTrue(fallback.contains("&start=42"))
    assertTrue(fallback.contains("&autoplay=1"))

    // Retry ONLY once for 152 and 153; never retry for unrelated errors
    assertTrue(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(152, alreadyRetried = false))
    assertTrue(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(153, alreadyRetried = false))
    assertFalse(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(152, alreadyRetried = true))
    assertFalse(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(153, alreadyRetried = true))
    assertFalse(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(100, alreadyRetried = false))
    assertFalse(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(101, alreadyRetried = false))
    assertFalse(com.example.player.YouTubeEmbedConfig.shouldRetryWithNocookie(150, alreadyRetried = false))

    val err152 = com.example.cinema.SmartMediaBrain.mapYouTubeError(152)
    assertTrue(err152.isBlockedEmbed)
    assertEquals(152, err152.code)
  }
}
