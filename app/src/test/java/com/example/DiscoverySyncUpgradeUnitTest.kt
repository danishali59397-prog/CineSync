package com.example

import com.example.discovery.WebMovieAdBlocker
import com.example.discovery.YouTubeDiscoveryParser
import com.example.model.SharedQueueItem
import com.example.model.SharedRoomQueueReducer
import com.example.model.WatchMode
import com.example.sync.PartnerPresenceTracker
import com.example.sync.PlaybackPacketGuard
import com.example.sync.SmartSyncBrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverySyncUpgradeUnitTest {

  @Test
  fun syncExecuteLeadAndThresholdsAreTightened() {
    assertEquals(200L, SmartSyncBrain.computeExecuteLeadMs(0L))
    assertEquals(200L, SmartSyncBrain.computeExecuteLeadMs(100L))
    assertEquals(290L, SmartSyncBrain.computeExecuteLeadMs(300L))
    assertEquals(850L, SmartSyncBrain.computeExecuteLeadMs(2_000L))
    assertEquals(10_290L, SmartSyncBrain.computeExecuteAtMs(10_000L, 300L))

    assertEquals(180L, SmartSyncBrain.EXO_DEADZONE_MS)
    assertEquals(1_500L, SmartSyncBrain.EXO_HARD_SEEK_MS)
    assertEquals(1_800L, SmartSyncBrain.YT_HARD_SEEK_MS)
    assertEquals(10_000L, SmartSyncBrain.YT_SEEK_COOLDOWN_MS)
    assertEquals(5_000L, SmartSyncBrain.MAX_STALE_PLAYBACK_PACKET_MS)
    assertEquals(2_000L, PartnerPresenceTracker.REMOTE_SYNC_SUPPRESS_MS)
  }

  @Test
  fun exoPlayerNudgesBetween180And1500AndHardSeeksAbove1500() {
    val brain = SmartSyncBrain()
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 10_150L, localPosMs = 10_000L, isYouTube = false, nowMs = 5_000L),
    )
    val nudge = brain.evaluateDrift(
      expectedPosMs = 10_700L,
      localPosMs = 10_000L,
      isYouTube = false,
      nowMs = 6_000L,
    )
    assertTrue(nudge is SmartSyncBrain.Decision.SpeedNudge)
    val seek = brain.evaluateDrift(
      expectedPosMs = 12_000L,
      localPosMs = 10_000L,
      isYouTube = false,
      nowMs = 7_000L,
    )
    assertTrue(seek is SmartSyncBrain.Decision.HardSeek)
  }

  @Test
  fun youtubeHardSeekRequiresTwoConsecutiveTicksAnd10sCooldown() {
    val brain = SmartSyncBrain()
    // First tick > 1800ms -> Hold (wait for confirmation)
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 12_500L, localPosMs = 10_000L, isYouTube = true, nowMs = 15_000L),
    )
    // Second consecutive tick > 1800ms -> HardSeek
    val seek = brain.evaluateDrift(
      expectedPosMs = 12_500L,
      localPosMs = 10_000L,
      isYouTube = true,
      nowMs = 17_500L,
    )
    assertTrue(seek is SmartSyncBrain.Decision.HardSeek)

    // Inside 10s cooldown -> Hold
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 20_000L, localPosMs = 10_000L, isYouTube = true, nowMs = 22_000L),
    )
    assertEquals(
      SmartSyncBrain.Decision.Hold,
      brain.evaluateDrift(expectedPosMs = 20_000L, localPosMs = 10_000L, isYouTube = true, nowMs = 24_500L),
    )
  }

  @Test
  fun playbackPacketGuardDropsDuplicatesAndStalePackets() {
    val guard = PlaybackPacketGuard(maxIds = 100, maxStaleMs = SmartSyncBrain.MAX_STALE_PLAYBACK_PACKET_MS)
    val now = 100_000L
    assertTrue(guard.shouldAccept("evt-1", sentAtMs = now - 200L, nowMs = now, clockOffsetMs = 0L))
    // Duplicate rejected
    assertFalse(guard.shouldAccept("evt-1", sentAtMs = now - 100L, nowMs = now, clockOffsetMs = 0L))
    // Stale > 5000ms rejected
    assertFalse(guard.shouldAccept("evt-2", sentAtMs = now - 6_000L, nowMs = now, clockOffsetMs = 0L))
  }

  @Test
  fun realDurationParserAcceptsClockIsoLiveAndRejectsAgoStrings() {
    assertEquals("4:12", YouTubeDiscoveryParser.parseRealDurationText("4:12"))
    assertEquals("1:02:03", YouTubeDiscoveryParser.parseRealDurationText("1:02:03"))
    assertEquals("LIVE", YouTubeDiscoveryParser.parseRealDurationText("live"))
    assertEquals("1:02:03", YouTubeDiscoveryParser.parseRealDurationText("PT1H2M3S"))
    assertEquals("4:12", YouTubeDiscoveryParser.parseRealDurationText("PT4M12S"))
    assertEquals("0:45", YouTubeDiscoveryParser.parseRealDurationText("PT45S"))

    // Strictly reject relative timestamps & view text
    assertEquals("", YouTubeDiscoveryParser.parseRealDurationText("5h ago", "3mo ago", "1.2M views"))
    assertEquals("3:25", YouTubeDiscoveryParser.parseRealDurationText("5h ago", "3:25"))
  }

  @Test
  fun autocompleteParserExtractsUpToFiveUniqueSuggestions() {
    val raw = """["lofi",["lofi hip hop","lofi beats","lofi hip hop","lofi study","lofi rain","lofi chill","extra"]]"""
    val suggestions = YouTubeDiscoveryParser.parseAutocompleteJson(raw, maxItems = 5)
    assertEquals(
      listOf("lofi hip hop", "lofi beats", "lofi study", "lofi rain", "lofi chill"),
      suggestions,
    )
    assertEquals(emptyList<String>(), YouTubeDiscoveryParser.parseAutocompleteJson("{bad json"))
  }

  @Test
  fun initialDataParserExtractsSearchAndRelatedVideosSafely() {
    val html = """
      <html><script>var ytInitialData = {
        "contents": {
          "list": [
            {
              "videoRenderer": {
                "videoId": "dQw4w9WgXcQ",
                "title": {"runs": [{"text": "Rick Astley - Never Gonna Give You Up"}]},
                "ownerText": {"runs": [{"text": "Rick Astley"}]},
                "lengthText": {"simpleText": "3:33"},
                "shortViewCountText": {"simpleText": "1.5B views"},
                "publishedTimeText": {"simpleText": "15 years ago"}
              }
            },
            {
              "compactVideoRenderer": {
                "videoId": "abcDEF12345",
                "title": {"simpleText": "Second Track"},
                "longBylineText": {"runs": [{"text": "Music Channel"}]},
                "thumbnailOverlays": [
                  {"thumbnailOverlayTimeStatusRenderer": {"text": {"simpleText": "5h ago"}}}
                ],
                "publishedTimeText": {"simpleText": "5h ago"}
              }
            }
          ]
        }
      };</script></html>
    """.trimIndent()

    val search = YouTubeDiscoveryParser.parseSearchResultsHtml(html, maxItems = 15)
    assertEquals(2, search.size)
    assertEquals("dQw4w9WgXcQ", search[0].videoId)
    assertEquals("3:33", search[0].durationText)
    assertEquals("Rick Astley", search[0].channel)
    // "5h ago" MUST be rejected from durationText
    assertEquals("", search[1].durationText)

    val related = YouTubeDiscoveryParser.parseRelatedVideosHtml(html, excludeVideoId = "dQw4w9WgXcQ")
    assertEquals(1, related.size)
    assertEquals("abcDEF12345", related[0].videoId)

    // Empty / malformed HTML never throws
    assertEquals(emptyList<Any>(), YouTubeDiscoveryParser.parseSearchResultsHtml(""))
    assertEquals(emptyList<Any>(), YouTubeDiscoveryParser.parseSearchResultsHtml("<html>no data</html>"))
  }

  @Test
  fun sharedRoomQueueReducerRoundTripsAndCapsAtTwenty() {
    val item1 = SharedQueueItem(
      id = "vid11111111",
      title = "First Movie",
      channel = "Studio",
      durationText = "1:45:00",
      watchMode = WatchMode.YOUTUBE,
    )
    val item2 = SharedQueueItem(
      id = "https://example.com/movie.m3u8",
      title = "Stream Movie",
      channel = "Stream",
      durationText = "",
      sourceUrl = "https://example.com/movie.m3u8",
      watchMode = WatchMode.DIRECT_URL,
    )
    var q = SharedRoomQueueReducer.addItem(emptyList(), item1)
    q = SharedRoomQueueReducer.addItem(q, item2)
    assertEquals(2, q.size)

    val wire = SharedRoomQueueReducer.encodeWire(q)
    val decoded = SharedRoomQueueReducer.decodeWire(wire)
    assertEquals(2, decoded.size)
    assertEquals("First Movie", decoded[0].title)
    assertEquals(WatchMode.DIRECT_URL, decoded[1].watchMode)

    val (popped, rest) = SharedRoomQueueReducer.popNext(decoded)
    assertEquals("vid11111111", popped?.id)
    assertEquals(1, rest.size)
    assertEquals(emptyList<SharedQueueItem>(), SharedRoomQueueReducer.removeItem(rest, item2.id))
  }

  @Test
  fun webMovieAdBlockerBlocksAdsButNeverBlocksMediaStreams() {
    assertTrue(WebMovieAdBlocker.shouldBlockRequest("https://googleads.g.doubleclick.net/pagead/ads"))
    assertTrue(WebMovieAdBlocker.shouldBlockRequest("https://cdn.popads.net/pop.js"))
    assertTrue(WebMovieAdBlocker.shouldBlockRequest("https://site.example/popunder.js"))

    // Hard safety guarantee: never block video/subtitle manifests or segments
    assertFalse(WebMovieAdBlocker.shouldBlockRequest("https://cdn.doubleclick.net/video/master.m3u8?token=1"))
    assertFalse(WebMovieAdBlocker.shouldBlockRequest("https://stream.example.com/movie.mp4?sig=abc"))
    assertFalse(WebMovieAdBlocker.shouldBlockRequest("https://stream.example.com/seg_001.ts"))
    assertFalse(WebMovieAdBlocker.shouldBlockRequest("https://stream.example.com/clip.webm"))
    assertFalse(WebMovieAdBlocker.shouldBlockRequest("https://stream.example.com/subs.vtt"))

    assertTrue(WebMovieAdBlocker.isDirectStreamUrl("https://cdn.example.com/live/index.m3u8?k=v"))
    assertTrue(WebMovieAdBlocker.isDirectStreamUrl("https://cdn.example.com/file.mp4"))
    assertFalse(WebMovieAdBlocker.isDirectStreamUrl("https://cdn.example.com/page.html"))
  }
}
