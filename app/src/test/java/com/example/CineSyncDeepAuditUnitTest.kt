package com.example

import com.example.player.YouTubeSeekMath
import com.example.sync.PartnerPresenceTracker
import com.example.sync.RoomPresenceStatus
import com.example.sync.SmartSyncBrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // Exact boundary: 3500ms holds, 3501ms seeks
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 23_500L, localPosMs = 20_000L, isYouTube = true, nowMs = 100_000L),
    )
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 23_501L, localPosMs = 20_000L, isYouTube = true, nowMs = 100_000L) is SmartSyncBrain.Decision.HardSeek,
    )

    // Cooldown of 8000ms blocks rapid back-to-back seeks
    brain.markYouTubeSeek(100_000L)
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 107_999L),
    )
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 108_000L) is SmartSyncBrain.Decision.HardSeek,
    )

    // Reset clears seek cooldown
    brain.reset()
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 28_000L, localPosMs = 20_000L, isYouTube = true, nowMs = 101_000L) is SmartSyncBrain.Decision.HardSeek,
    )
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
