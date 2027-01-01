package com.example

import com.example.cinema.HighlightSparksTracker
import com.example.cinema.SmartMediaBrain
import com.example.cinema.SoundboardCooldownGuard
import com.example.cinema.SyncComboDetector
import com.example.model.StreamQualityPreset
import com.example.stream.HttpRangeParser
import com.example.stream.LocalStreamDescriptor
import com.example.stream.StreamBitrateController
import com.example.stream.TurnServerConfig
import com.example.sync.SmartSyncBrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests covering all V5 Master Upgrade engines (no Robolectric).
 */
class CineSyncV5UpgradeUnitTest {

  @Test
  fun httpRangeParser_handlesFullPartialSuffixOpenEndedAndInvalid() {
    assertEquals(HttpRangeParser.Result.FullContent, HttpRangeParser.parse(null, 1000L))
    assertEquals(HttpRangeParser.Result.FullContent, HttpRangeParser.parse("   ", 1000L))

    val explicit = HttpRangeParser.parse("bytes=0-99", 1000L) as HttpRangeParser.Result.Partial
    assertEquals(0L, explicit.range.start)
    assertEquals(99L, explicit.range.end)
    assertEquals(100L, explicit.range.contentLength)

    val openEnded = HttpRangeParser.parse("bytes=50-", 1000L) as HttpRangeParser.Result.Partial
    assertEquals(50L, openEnded.range.start)
    assertEquals(999L, openEnded.range.end)
    assertEquals(950L, openEnded.range.contentLength)

    val suffix = HttpRangeParser.parse("bytes=-25", 1000L) as HttpRangeParser.Result.Partial
    assertEquals(975L, suffix.range.start)
    assertEquals(999L, suffix.range.end)
    assertEquals(25L, suffix.range.contentLength)

    val clamped = HttpRangeParser.parse("bytes=900-5000", 1000L) as HttpRangeParser.Result.Partial
    assertEquals(900L, clamped.range.start)
    assertEquals(999L, clamped.range.end)
    assertEquals(100L, clamped.range.contentLength)

    assertEquals(HttpRangeParser.Result.Unsatisfiable, HttpRangeParser.parse("bytes=1000-1200", 1000L))
    assertEquals(HttpRangeParser.Result.Unsatisfiable, HttpRangeParser.parse("bytes=500-200", 1000L))
    assertEquals(HttpRangeParser.Result.Unsatisfiable, HttpRangeParser.parse("items=0-10", 1000L))
    assertEquals(HttpRangeParser.Result.Unsatisfiable, HttpRangeParser.parse("bytes=-0", 1000L))
    assertEquals(HttpRangeParser.Result.Unsatisfiable, HttpRangeParser.parse("bytes=0-10", 0L))
  }

  @Test
  fun localStreamDescriptor_roundTripsAndBlocksNonLanAddresses() {
    assertTrue(LocalStreamDescriptor.isPrivateLanIpv4("192.168.1.42"))
    assertTrue(LocalStreamDescriptor.isPrivateLanIpv4("10.0.0.5"))
    assertTrue(LocalStreamDescriptor.isPrivateLanIpv4("172.16.4.9"))
    assertTrue(LocalStreamDescriptor.isPrivateLanIpv4("172.31.255.1"))

    assertFalse(LocalStreamDescriptor.isPrivateLanIpv4("127.0.0.1"))
    assertFalse(LocalStreamDescriptor.isPrivateLanIpv4("169.254.169.254"))
    assertFalse(LocalStreamDescriptor.isPrivateLanIpv4("8.8.8.8"))
    assertFalse(LocalStreamDescriptor.isPrivateLanIpv4("172.32.0.1"))
    assertFalse(LocalStreamDescriptor.isPrivateLanIpv4("not-an-ip"))

    val desc = LocalStreamDescriptor(
      ip = "192.168.43.1",
      port = 41234,
      token = "0123456789abcdef0123456789abcdef",
      sizeBytes = 750_000_000L,
      mime = "video/mp4",
      title = "Movie Night.mp4",
    )
    val decoded = LocalStreamDescriptor.decode(desc.encode())
    assertNotNull(decoded)
    assertEquals(desc, decoded)
    assertEquals("cinesync-lan://192.168.43.1:41234/stream?token=${desc.token}", desc.toLanDataSourceUri())

    val publicRejected = desc.copy(ip = "8.8.8.8")
    assertNull(LocalStreamDescriptor.decode(publicRejected.encode()))
  }

  @Test
  fun turnServerConfig_sanitizesSchemes() {
    assertEquals("turn:relay.example.com:3478", TurnServerConfig.sanitizeUrl("  turn:relay.example.com:3478  "))
    assertEquals("turns:relay.example.com:5349", TurnServerConfig.sanitizeUrl("turns:relay.example.com:5349"))
    assertEquals("stun:stun.l.google.com:19302", TurnServerConfig.sanitizeUrl("stun:stun.l.google.com:19302"))
    assertNull(TurnServerConfig.sanitizeUrl("http://relay.example.com"))
    assertNull(TurnServerConfig.sanitizeUrl("turn:bad host.com"))
    assertNull(TurnServerConfig.sanitizeUrl(""))
  }

  @Test
  fun streamBitrateController_adaptsToLatencyAndLoss() {
    assertEquals(
      StreamQualityPreset.LOW_360P,
      StreamBitrateController.recommendPreset(
        selectedPreset = StreamQualityPreset.AUTO,
        activePreset = StreamQualityPreset.SMOOTH_480P,
        rttMs = 420L,
        packetLossPercent = 1.0,
      ),
    )
    assertEquals(
      StreamQualityPreset.LOW_360P,
      StreamBitrateController.recommendPreset(
        selectedPreset = StreamQualityPreset.AUTO,
        activePreset = StreamQualityPreset.SMOOTH_480P,
        rttMs = 120L,
        packetLossPercent = 6.5,
      ),
    )
    assertEquals(
      StreamQualityPreset.SMOOTH_480P,
      StreamBitrateController.recommendPreset(
        selectedPreset = StreamQualityPreset.AUTO,
        activePreset = StreamQualityPreset.LOW_360P,
        rttMs = 90L,
        packetLossPercent = 0.5,
      ),
    )
    assertEquals(
      StreamQualityPreset.HD_720P,
      StreamBitrateController.recommendPreset(
        selectedPreset = StreamQualityPreset.AUTO,
        activePreset = StreamQualityPreset.SMOOTH_480P,
        rttMs = 80L,
        packetLossPercent = 0.2,
      ),
    )
    assertEquals(
      StreamQualityPreset.HD_720P,
      StreamBitrateController.recommendPreset(
        selectedPreset = StreamQualityPreset.HD_720P,
        activePreset = StreamQualityPreset.HD_720P,
        rttMs = 200L,
        packetLossPercent = 2.0,
      ),
    )
    assertEquals(
      StreamQualityPreset.LOW_360P,
      StreamBitrateController.recommendPreset(
        selectedPreset = StreamQualityPreset.HD_720P,
        activePreset = StreamQualityPreset.HD_720P,
        rttMs = 750L,
        packetLossPercent = 14.0,
      ),
    )
  }

  @Test
  fun smartSyncBrain_rttCompensationDriftThresholdsAndBackoff() {
    val brain = SmartSyncBrain()
    brain.recordRttSample(300L)
    brain.recordRttSample(100L)
    brain.recordRttSample(140L)
    assertEquals(140L, brain.rollingRttMs)

    assertEquals(10_070L, brain.compensatePosition(10_000L, isPlaying = true))
    assertEquals(10_000L, brain.compensatePosition(10_000L, isPlaying = false))

    // ExoPlayer < 180ms -> Hold
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 5_100L, localPosMs = 5_000L, isYouTube = false),
    )

    // ExoPlayer 180..1100ms -> catch-up / slow-down speed nudge
    val catchUp = brain.evaluateDrift(expectedPosMs = 5_500L, localPosMs = 5_000L, isYouTube = false)
    assertTrue(catchUp is SmartSyncBrain.Decision.SpeedNudge)
    assertEquals(1.04f, (catchUp as SmartSyncBrain.Decision.SpeedNudge).speed, 0.001f)

    // Hysteresis keeps nudging at 120ms, releases below 100ms
    val stillNudging = brain.evaluateDrift(expectedPosMs = 5_120L, localPosMs = 5_000L, isYouTube = false)
    assertEquals(1.04f, (stillNudging as SmartSyncBrain.Decision.SpeedNudge).speed, 0.001f)
    val released = brain.evaluateDrift(expectedPosMs = 5_090L, localPosMs = 5_000L, isYouTube = false)
    assertEquals(1.00f, (released as SmartSyncBrain.Decision.SpeedNudge).speed, 0.001f)

    val slowDown = brain.evaluateDrift(expectedPosMs = 4_500L, localPosMs = 5_000L, isYouTube = false)
    assertEquals(0.96f, (slowDown as SmartSyncBrain.Decision.SpeedNudge).speed, 0.001f)

    // ExoPlayer > 1100ms -> single hard seek
    val exoSeek = brain.evaluateDrift(expectedPosMs = 7_000L, localPosMs = 5_000L, isYouTube = false)
    assertTrue(exoSeek is SmartSyncBrain.Decision.HardSeek)
    assertEquals(7_000L, (exoSeek as SmartSyncBrain.Decision.HardSeek).targetPosMs)

    // YouTube only seeks > 1800ms across 2 consecutive ticks with >= 10000ms cooldown (NEVER speed-nudges)
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 6_800L, localPosMs = 5_000L, isYouTube = true, nowMs = 10_000L),
    )
    // First tick > 1800ms holds (requires 2 consecutive ticks)
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 6_801L, localPosMs = 5_000L, isYouTube = true, nowMs = 10_000L),
    )
    // Second consecutive tick > 1800ms triggers HardSeek
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 6_801L, localPosMs = 5_000L, isYouTube = true, nowMs = 12_500L) is SmartSyncBrain.Decision.HardSeek,
    )
    brain.markYouTubeSeek(10_000L)
    // During 10000ms cooldown, even 2 consecutive ticks > 1800ms hold
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 9_500L, localPosMs = 5_000L, isYouTube = true, nowMs = 15_000L),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 9_500L, localPosMs = 5_000L, isYouTube = true, nowMs = 19_999L),
    )
    assertTrue(
      brain.evaluateDrift(expectedPosMs = 9_500L, localPosMs = 5_000L, isYouTube = true, nowMs = 25_000L) is SmartSyncBrain.Decision.HardSeek,
    )

    // Duration mismatch slider (> 8000ms)
    assertFalse(SmartSyncBrain.shouldShowMismatchSlider(120_000L, 127_000L))
    assertTrue(SmartSyncBrain.shouldShowMismatchSlider(120_000L, 130_000L))
    assertFalse(SmartSyncBrain.shouldShowMismatchSlider(0L, 130_000L))

    // Exponential reconnect backoff: 1s -> 2s -> 4s -> 8s
    assertEquals(1_000L, SmartSyncBrain.computeReconnectBackoffMs(0))
    assertEquals(2_000L, SmartSyncBrain.computeReconnectBackoffMs(1))
    assertEquals(4_000L, SmartSyncBrain.computeReconnectBackoffMs(2))
    assertEquals(8_000L, SmartSyncBrain.computeReconnectBackoffMs(3))
    assertEquals(8_000L, SmartSyncBrain.computeReconnectBackoffMs(9))
  }

  @Test
  fun smartMediaBrain_extractsAllYouTubeFormatsAndMapsBlockedErrors() {
    val id = "dQw4w9WgXcQ"
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("https://www.youtube.com/watch?v=$id"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("https://m.youtube.com/watch?feature=share&v=$id&t=42"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("https://youtu.be/$id?si=abc123"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("https://youtube.com/shorts/$id"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("https://www.youtube.com/live/$id"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("https://www.youtube.com/embed/$id"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId("Check this out!! https://youtu.be/$id so good"))
    assertEquals(id, SmartMediaBrain.extractYouTubeVideoId(id))
    assertNull(SmartMediaBrain.extractYouTubeVideoId("https://example.com/video.mp4"))
    assertNull(SmartMediaBrain.extractYouTubeVideoId("   "))

    assertTrue(SmartMediaBrain.isSafeHttpUrl("https://cdn.example.com/movie.mp4"))
    assertTrue(SmartMediaBrain.isSafeHttpUrl("http://192.168.1.2/video.mp4"))
    assertFalse(SmartMediaBrain.isSafeHttpUrl("javascript:alert(1)"))
    assertFalse(SmartMediaBrain.isSafeHttpUrl("file:///etc/passwd"))

    val err101 = SmartMediaBrain.mapYouTubeError(101)
    assertTrue(err101.isBlockedEmbed)
    assertEquals("Uploader blocked external playback", err101.title)
    val err150 = SmartMediaBrain.mapYouTubeError(150)
    assertTrue(err150.isBlockedEmbed)
    assertEquals("Uploader blocked external playback", err150.title)
  }

  @Test
  fun syncComboDetector_triggersOnceWithinWindow() {
    val detector = SyncComboDetector()
    assertNull(detector.onReaction("🔥", isMine = true, nowMs = 1_000L))
    // Different emoji does not trigger
    assertNull(detector.onReaction("❤️", isMine = false, nowMs = 1_500L))
    // Matching emoji within 3.5s triggers once
    val combo = detector.onReaction("🔥", isMine = false, nowMs = 4_200L)
    assertNotNull(combo)
    assertEquals("🔥", combo?.emoji)
    // Pair consumed so immediate repeat does not re-trigger
    assertNull(detector.onReaction("🔥", isMine = true, nowMs = 4_500L))
    // Outside 3.5s window does not trigger
    assertNull(detector.onReaction("😂", isMine = true, nowMs = 10_000L))
    assertNull(detector.onReaction("😂", isMine = false, nowMs = 14_000L))
  }

  @Test
  fun highlightSparksTracker_clustersAndCapsAtTwenty() {
    val tracker = HighlightSparksTracker()
    tracker.recordActivity(10_000L)
    val clustered = tracker.recordActivity(18_000L)
    assertEquals(1, clustered.size)
    assertEquals(2, clustered.first().intensity)

    for (i in 1..25) {
      tracker.recordActivity(i * 30_000L)
    }
    assertEquals(HighlightSparksTracker.MAX_SPARKS, tracker.snapshot().size)
  }

  @Test
  fun soundboardCooldownGuard_enforcesCooldownAndMute() {
    val guard = SoundboardCooldownGuard()
    assertFalse(guard.canPlay(nowMs = 1_000L, isMuted = true))
    assertTrue(guard.canPlay(nowMs = 1_000L, isMuted = false))
    guard.markPlayed(1_000L)
    assertFalse(guard.canPlay(nowMs = 3_999L, isMuted = false))
    assertEquals(1, guard.remainingCooldownSec(3_500L))
    assertTrue(guard.canPlay(nowMs = 4_000L, isMuted = false))
    assertEquals(0, guard.remainingCooldownSec(4_000L))
  }
}
