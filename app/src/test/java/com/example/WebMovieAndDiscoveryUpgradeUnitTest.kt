package com.example

import com.example.discovery.DISCOVERY_CATEGORIES
import com.example.discovery.DiscoveryMixBuilder
import com.example.discovery.YouTubeVideoItem
import com.example.flagship.DetectedStream
import com.example.flagship.PlaybackSourceRouter
import com.example.flagship.StreamSnifferFilter
import com.example.flagship.WebCinemaLockController
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.WatchMode
import com.example.sync.FlagshipSyncEngine
import com.example.sync.SyncJson
import com.example.sync.WebSyncGuard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebMovieAndDiscoveryUpgradeUnitTest {

  @After
  fun tearDown() {
    DiscoveryMixBuilder.clearSessionSeen()
  }

  @Test
  fun playbackSourceRouter_fallsBackOnBadHttpStatusAnd8sBufferTimeout() {
    val sourcePage = "https://prmovies.example/watch/sample-movie"

    // ERROR_CODE_IO_BAD_HTTP_STATUS (2004) falls back when source page exists
    assertTrue(
      PlaybackSourceRouter.shouldFallbackToWebPage(
        errorCode = PlaybackSourceRouter.ERROR_CODE_IO_BAD_HTTP_STATUS,
        fallbackWebPageUrl = sourcePage,
      ),
    )
    assertTrue(
      PlaybackSourceRouter.shouldFallbackToWebPage(
        errorCode = PlaybackSourceRouter.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        fallbackWebPageUrl = sourcePage,
      ),
    )
    assertFalse(
      PlaybackSourceRouter.shouldFallbackToWebPage(
        errorCode = PlaybackSourceRouter.ERROR_CODE_IO_BAD_HTTP_STATUS,
        fallbackWebPageUrl = "",
      ),
    )

    // >8000ms buffer timeout auto-fallback
    assertEquals(8_000L, PlaybackSourceRouter.BUFFER_FALLBACK_TIMEOUT_MS)
    assertFalse(
      PlaybackSourceRouter.shouldAutoFallbackOnBufferTimeout(
        isBuffering = true,
        bufferingElapsedMs = 7_999L,
        fallbackWebPageUrl = sourcePage,
      ),
    )
    assertTrue(
      PlaybackSourceRouter.shouldAutoFallbackOnBufferTimeout(
        isBuffering = true,
        bufferingElapsedMs = 8_000L,
        fallbackWebPageUrl = sourcePage,
      ),
    )
    assertFalse(
      PlaybackSourceRouter.shouldAutoFallbackOnBufferTimeout(
        isBuffering = false,
        bufferingElapsedMs = 12_000L,
        fallbackWebPageUrl = sourcePage,
      ),
    )
  }

  @Test
  fun detectedStream_capturesRefererOriginUserAgentCookieAndSourcePageUrl() {
    val stream = StreamSnifferFilter.inspect(
      rawUrl = "https://cdn.example.net/hls/movie/master.m3u8?token=abc",
      requestHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 CineSyncTest",
      ),
      pageUrl = "https://prmovies.example/watch/action-film",
      pageTitle = "Action Film",
      cookie = "cf_clearance=xyz; sid=123",
    )
    assertNotNull(stream)
    assertEquals("https://prmovies.example/watch/action-film", stream!!.sourcePageUrl)
    val headers = stream.toHttpHeadersMap()
    assertEquals("https://prmovies.example/watch/action-film", headers["Referer"])
    assertEquals("https://prmovies.example", headers["Origin"])
    assertEquals("Mozilla/5.0 CineSyncTest", headers["User-Agent"])
    assertEquals("cf_clearance=xyz; sid=123", headers["Cookie"])
    assertEquals("https://prmovies.example", PlaybackSourceRouter.originFromUrl(stream.sourcePageUrl))

    val explicit = DetectedStream(
      url = "https://cdn.example.net/video.mp4",
      isHls = false,
      referer = "https://embed.host/play/1",
      origin = "https://custom.origin",
      userAgent = "CustomUA/1.0",
      cookie = "k=v",
      title = "Movie",
      sourcePageUrl = "https://main.site/movie",
    )
    assertEquals("https://custom.origin", explicit.toHttpHeadersMap()["Origin"])
  }

  @Test
  fun webSyncGuard_filtersStartupBounceDebouncesSteadyStateAndSuppressesEcho() {
    val guard = WebSyncGuard()
    guard.onPageLoaded(nowMs = 1_000L)

    // Startup grace filter (2500ms)
    assertTrue(guard.isInStartupGrace(3_499L))
    assertFalse(guard.isInStartupGrace(3_500L))
    assertTrue(guard.shouldSuppressAutomatedStateToggle(nowMs = 2_000L, isUserGesture = false))
    assertNull(guard.evaluateSteadyStateEvent("pause", nowMs = 2_200L, isUserGesture = false))
    assertEquals("pause", guard.evaluateSteadyStateEvent("pause", nowMs = 2_200L, isUserGesture = true))

    // Steady-state debounce (450ms) after startup grace ends
    assertNull(guard.evaluateSteadyStateEvent("play", nowMs = 4_000L, isUserGesture = false))
    assertNull(guard.evaluateSteadyStateEvent("play", nowMs = 4_449L, isUserGesture = false))
    assertEquals("play", guard.evaluateSteadyStateEvent("play", nowMs = 4_450L, isUserGesture = false))

    // Remote echo suppression (1800ms)
    guard.onRemoteCommandApplied(nowMs = 5_000L)
    assertTrue(guard.isRemoteEchoSuppressed(6_799L))
    assertFalse(guard.isRemoteEchoSuppressed(6_800L))
    assertNull(guard.evaluateSteadyStateEvent("pause", nowMs = 6_000L, isUserGesture = true))
    assertEquals("pause", guard.evaluateSteadyStateEvent("pause", nowMs = 6_800L, isUserGesture = true))
    assertEquals(1_800L, FlagshipSyncEngine.WEB_ECHO_SUPPRESS_MS)
  }

  @Test
  fun webSyncGuard_stallWatchdogEmitsEnterStallAfter1200msAndRecoversAfter400ms() {
    val guard = WebSyncGuard()
    guard.onPageLoaded(nowMs = 0L)

    // First playing sample initializes baseline
    assertEquals(
      WebSyncGuard.StallSignal.NONE,
      guard.updateStallWatchdog(currentPosMs = 10_000L, isPlaying = true, isEnded = false, nowMs = 1_000L),
    )
    // Stuck at 10_000ms for 1200ms -> still NONE (strictly > 1200ms)
    assertEquals(
      WebSyncGuard.StallSignal.NONE,
      guard.updateStallWatchdog(currentPosMs = 10_000L, isPlaying = true, isEnded = false, nowMs = 2_200L),
    )
    // Stuck at 10_000ms for 1201ms -> ENTER_STALL
    assertEquals(
      WebSyncGuard.StallSignal.ENTER_STALL,
      guard.updateStallWatchdog(currentPosMs = 10_000L, isPlaying = true, isEnded = false, nowMs = 2_201L),
    )
    assertTrue(guard.isStalled)

    // Begins advancing at 3_000ms -> not yet recovered until >= 400ms of smooth advance
    assertEquals(
      WebSyncGuard.StallSignal.NONE,
      guard.updateStallWatchdog(currentPosMs = 10_150L, isPlaying = true, isEnded = false, nowMs = 3_000L),
    )
    assertEquals(
      WebSyncGuard.StallSignal.NONE,
      guard.updateStallWatchdog(currentPosMs = 10_400L, isPlaying = true, isEnded = false, nowMs = 3_399L),
    )
    assertEquals(
      WebSyncGuard.StallSignal.RECOVERED,
      guard.updateStallWatchdog(currentPosMs = 10_550L, isPlaying = true, isEnded = false, nowMs = 3_400L),
    )
    assertFalse(guard.isStalled)
  }

  @Test
  fun webCinemaLockController_autoLocksOnlyLargeVideosAndRespectsManualPageToggle() {
    val controller = WebCinemaLockController()

    // Tiny ad/pixel video (< 180px) must NOT lock
    assertFalse(controller.onActiveVideoStarted(elementWidthPx = 179))
    assertFalse(controller.isVideoLocked)

    // Main player (>= 180px) auto-locks
    assertTrue(controller.onActiveVideoStarted(elementWidthPx = 360))
    assertTrue(controller.isVideoLocked)

    // User toggles back to Page mode -> prevents immediate re-lock
    assertFalse(controller.toggle())
    assertFalse(controller.isVideoLocked)
    assertTrue(controller.userUnlockedPage)
    assertFalse(controller.onActiveVideoStarted(elementWidthPx = 640))

    // User manually re-engages Video lock
    assertTrue(controller.toggle())
    assertTrue(controller.isVideoLocked)
    assertFalse(controller.userUnlockedPage)

    // Navigation resets lock state
    controller.onPageNavigated()
    assertFalse(controller.isVideoLocked)
    assertFalse(controller.userUnlockedPage)

    // Verify Cinema Video Lock CSS isolation constants
    assertTrue(WebCinemaLockController.CINEMA_LOCK_CSS.contains("position:fixed!important"))
    assertTrue(WebCinemaLockController.CINEMA_LOCK_CSS.contains("overflow:hidden!important"))
    assertTrue(WebCinemaLockController.CINEMA_LOCK_CSS.contains("overscroll-behavior:none!important"))
    assertTrue(WebCinemaLockController.CINEMA_LOCK_CSS.contains("z-index:2147483647!important"))
  }

  @Test
  fun discoveryMixBuilder_rotatesAcrossDaysAndRefreshesAndCapsChannelsWithRamOnlySeen() {
    for (category in DISCOVERY_CATEGORIES) {
      val day1 = DiscoveryMixBuilder.selectCategoryQueries(
        category = category,
        seed = DiscoveryMixBuilder.computeSeed(dayOfYear = 10, sessionOpenCount = 0, manualRefreshCount = 0),
        count = 2,
      )
      val day2 = DiscoveryMixBuilder.selectCategoryQueries(
        category = category,
        seed = DiscoveryMixBuilder.computeSeed(dayOfYear = 11, sessionOpenCount = 0, manualRefreshCount = 0),
        count = 2,
      )
      val refreshed = DiscoveryMixBuilder.selectCategoryQueries(
        category = category,
        seed = DiscoveryMixBuilder.computeSeed(dayOfYear = 10, sessionOpenCount = 0, manualRefreshCount = 1),
        count = 2,
      )
      assertEquals(2, day1.size)
      assertEquals(2, day2.size)
      assertEquals(2, refreshed.size)
      assertNotEquals("Expected different queries across days for $category", day1, day2)
      assertNotEquals("Expected different queries on refresh for $category", day1, refreshed)
    }

    // RAM-only sessionSeenVideoIds prioritization + channel cap max 2 + clearSessionSeen wipe
    DiscoveryMixBuilder.clearSessionSeen()
    val candidates = listOf(
      YouTubeVideoItem(videoId = "v1", title = "Seen Song", channel = "ChanA"),
      YouTubeVideoItem(videoId = "v2", title = "Fresh 1", channel = "ChanA"),
      YouTubeVideoItem(videoId = "v3", title = "Fresh 2", channel = "ChanA"),
      YouTubeVideoItem(videoId = "v4", title = "Fresh 3", channel = "ChanB"),
      YouTubeVideoItem(videoId = "v5", title = "Fresh 4", channel = "ChanB"),
      YouTubeVideoItem(videoId = "v6", title = "Fresh 5", channel = "ChanB"),
    )
    DiscoveryMixBuilder.markSessionSeen(listOf("v1"))
    assertTrue("v1" in DiscoveryMixBuilder.snapshotSessionSeen())

    val picked = DiscoveryMixBuilder.prioritizeUnseenAndCapChannels(
      items = candidates,
      maxPerChannel = 2,
      maxItems = 10,
    )
    // Unseen items come before seen ("v1") and each channel appears at most twice
    assertEquals("v2", picked.first().videoId)
    assertTrue(picked.count { it.channel == "ChanA" } <= 2)
    assertTrue(picked.count { it.channel == "ChanB" } <= 2)
    assertEquals(picked.size, picked.map { it.videoId }.toSet().size)

    DiscoveryMixBuilder.clearSessionSeen()
    assertTrue(DiscoveryMixBuilder.snapshotSessionSeen().isEmpty())
  }

  @Test
  fun syncJson_roundTripsSourcePageUrlField() {
    val event = SyncEvent(
      type = SyncEventType.CHANGE_VIDEO,
      senderId = "host_1",
      senderName = "Host",
      watchMode = WatchMode.DIRECT_URL,
      mediaRef = "https://cdn.example.net/movie/master.m3u8",
      mediaTitle = "Sample Movie",
      sourcePageUrl = "https://prmovies.example/watch/sample-movie",
    )
    val encoded = SyncJson.encodeEvent(event)
    assertTrue(encoded.contains("\"spu\""))
    val decoded = SyncJson.decodeEvent(encoded)
    assertNotNull(decoded)
    assertEquals("https://prmovies.example/watch/sample-movie", decoded!!.sourcePageUrl)
  }
}
