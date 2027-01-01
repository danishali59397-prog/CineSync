package com.example

import com.example.flagship.AmbilightColorClamp
import com.example.flagship.AudioDuckingController
import com.example.flagship.MediaChunkTransfer
import com.example.flagship.PlaybackSpeedSync
import com.example.flagship.ReconnectBackoff
import com.example.flagship.SrtSubtitleParser
import com.example.flagship.StreamSnifferFilter
import com.example.flagship.ViewOnceMediaState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingFlagshipUnitTest {

  @Test
  fun streamSniffer_detectsHlsAndMp4WithHeadersAndRejectsAdsAndSegments() {
    val hls = StreamSnifferFilter.inspect(
      rawUrl = "https://cdn.example.com/movie/master.m3u8?token=abc",
      requestHeaders = mapOf("Referer" to "https://site.example.com/watch", "User-Agent" to "CineSyncAgent/1.0"),
      pageTitle = "Interstellar",
    )
    assertNotNull(hls)
    assertTrue(hls!!.isHls)
    assertEquals("https://site.example.com/watch", hls.referer)
    assertEquals("CineSyncAgent/1.0", hls.userAgent)
    assertEquals("Interstellar", hls.title)

    assertNotNull(StreamSnifferFilter.inspect("https://cdn.example.com/video.mp4"))
    assertNotNull(StreamSnifferFilter.inspect("https://cdn.example.com/hls/720p/stream"))
    assertNotNull(StreamSnifferFilter.inspect("https://cdn.example.com/api/master?id=42"))
    assertNull(StreamSnifferFilter.inspect("https://cdn.example.com/seg_001.ts"))
    assertNull(StreamSnifferFilter.inspect("https://doubleclick.net/ad.mp4"))
  }

  @Test
  fun srtParser_parsesTimestampsAndAppliesTimingNudge() {
    val srt = """
      1
      00:00:10,000 --> 00:00:14,500
      Hello world

      2
      00:01:02,250 --> 00:01:05,000
      Second line
      continued
    """.trimIndent()
    val cues = SrtSubtitleParser.parse(srt)
    assertEquals(2, cues.size)
    assertEquals("Hello world", SrtSubtitleParser.findActiveCue(cues, 12_000L)?.text)
    // +500ms timing nudge brings 9.6s into cue 1
    assertEquals("Hello world", SrtSubtitleParser.findActiveCue(cues, 9_600L, offsetMs = 500L)?.text)
    assertEquals("Second line\ncontinued", SrtSubtitleParser.findActiveCue(cues, 63_000L)?.text)
  }

  @Test
  fun mediaChunkTransfer_enforcesLimitsAndReassemblesWithChecksum() {
    assertEquals("cinesync/room1/media", MediaChunkTransfer.mediaSubTopic("cinesync/room1"))

    val photo = ByteArray(40 * 1024) { (it % 127).toByte() }
    val chunks = MediaChunkTransfer.split("tx-1", "PHOTO", photo, viewOnce = true).getOrThrow()
    assertTrue(chunks.all { it.payload.size <= MediaChunkTransfer.MAX_CHUNK_BYTES })
    val rebuilt = MediaChunkTransfer.reassemble(chunks.reversed()).getOrThrow()
    assertArrayEquals(photo, rebuilt)

    val oversizedPhoto = ByteArray(MediaChunkTransfer.MAX_PHOTO_BYTES + 10)
    assertTrue(MediaChunkTransfer.split("tx-2", "PHOTO", oversizedPhoto).isFailure)
    val oversizedVoice = ByteArray(MediaChunkTransfer.MAX_VOICE_BYTES + 10)
    assertTrue(MediaChunkTransfer.split("tx-3", "VOICE", oversizedVoice).isFailure)
  }

  @Test
  fun viewOnceMediaState_wipesBytesAndMarksOpened() {
    val secret = byteArrayOf(1, 2, 3, 4, 5)
    val state = ViewOnceMediaState(secret)
    assertEquals("🔒 View-Once Photo", state.statusLabel)
    assertNotNull(state.peek())
    state.markOpenedAndWipe()
    assertEquals("Opened", state.statusLabel)
    assertNull(state.peek())
    assertTrue(secret.all { it == 0.toByte() })
  }

  @Test
  fun ambilightSpeedReconnectAndDucking_workDeterministically() {
    val brightWhite = 0xFFFFFFFF.toInt()
    val clamped = AmbilightColorClamp.clampDarkSafeRgb(brightWhite)
    val lum = AmbilightColorClamp.luminance(clamped)
    assertTrue("Expected dark-safe luminance, got $lum", lum in 0.12f..0.38f)

    assertEquals(1.25f, PlaybackSpeedSync.nextSpeed(1.0f), 0.001f)
    assertEquals(0.75f, PlaybackSpeedSync.nextSpeed(2.0f), 0.001f)
    assertEquals("1.5x", PlaybackSpeedSync.formatLabel(1.5f))

    assertEquals(1_000L, ReconnectBackoff.delayForAttempt(0))
    assertEquals(2_000L, ReconnectBackoff.delayForAttempt(1))
    assertEquals(4_000L, ReconnectBackoff.delayForAttempt(2))
    assertEquals(4_000L, ReconnectBackoff.delayForAttempt(9))

    assertEquals(25, AudioDuckingController.youtubeVolumeFor(voiceNotePlaying = true))
    assertEquals(100, AudioDuckingController.youtubeVolumeFor(voiceNotePlaying = false))
    assertEquals(0.25f, AudioDuckingController.exoVolumeFor(voiceNotePlaying = true), 0.001f)
    assertEquals(1.0f, AudioDuckingController.exoVolumeFor(voiceNotePlaying = false), 0.001f)
  }

  @Test
  fun playbackSourceRouter_routesHtmlToWebPageAndHandlesFallback() {
    val htmlUrl = "https://hdplay4u.net/watch/tt40919730"
    assertTrue(com.example.flagship.PlaybackSourceRouter.isHtmlWatchUrl(htmlUrl))
    assertEquals("WEB_PAGE", com.example.flagship.PlaybackSourceRouter.resolveSourceType(htmlUrl))
    assertNull(com.example.flagship.PlaybackSourceRouter.classifyMimeType(htmlUrl))

    val hlsUrl = "https://cdn.example.com/hls/720p/master.m3u8"
    assertEquals("DIRECT_STREAM", com.example.flagship.PlaybackSourceRouter.resolveSourceType(hlsUrl))
    assertEquals("application/x-mpegURL", com.example.flagship.PlaybackSourceRouter.classifyMimeType(hlsUrl))

    assertTrue(
      com.example.flagship.PlaybackSourceRouter.shouldFallbackToWebPage(
        errorCode = com.example.flagship.PlaybackSourceRouter.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        fallbackWebPageUrl = htmlUrl,
      ),
    )
    assertTrue(
      !com.example.flagship.PlaybackSourceRouter.shouldFallbackToWebPage(
        errorCode = com.example.flagship.PlaybackSourceRouter.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        fallbackWebPageUrl = "",
      ),
    )
  }

  @Test
  fun webAdBlocker_blocksAdsAndAllowsVideoAndMovieSites() {
    assertTrue(com.example.flagship.WebAdBlocker.shouldBlock("https://doubleclick.net/ads/banner.js"))
    assertTrue(com.example.flagship.WebAdBlocker.shouldBlock("https://popads.net/pop.js"))
    assertTrue(com.example.flagship.WebAdBlocker.shouldBlock("https://www.google-analytics.com/analytics.js"))
    assertTrue(com.example.flagship.WebAdBlocker.shouldBlock("https://www.facebook.net/tr?id=123"))

    assertTrue(!com.example.flagship.WebAdBlocker.shouldBlock("https://hdplay4u.net/watch/tt40919730"))
    assertTrue(!com.example.flagship.WebAdBlocker.shouldBlock("https://hdhub4u.tv/movie/123"))
    assertTrue(!com.example.flagship.WebAdBlocker.shouldBlock("https://cdn.example.com/hls/master.m3u8"))
    assertTrue(!com.example.flagship.WebAdBlocker.shouldBlock("https://cdn.example.com/hls/seg_001.ts"))
    assertTrue(!com.example.flagship.WebAdBlocker.shouldBlock("https://cdn.example.com/video.mp4"))
  }

  @Test
  fun roomSyncMathAndGuards_workDeterministically() {
    val playing = com.example.flagship.RoomSyncState(
      videoUrl = "https://youtu.be/dQw4w9WgXcQ",
      videoType = "YOUTUBE",
      isPlaying = true,
      anchorTimeMs = 10_000L,
      updatedAtMs = 1_000L,
      updatedBy = "host",
    )
    assertEquals(13_500L, com.example.flagship.RoomSyncMath.computeExpectedTimeMs(playing, nowMs = 4_000L, clockOffsetMs = 500L))

    val paused = playing.copy(isPlaying = false)
    assertEquals(10_000L, com.example.flagship.RoomSyncMath.computeExpectedTimeMs(paused, nowMs = 9_000L))

    assertTrue(!com.example.flagship.RoomSyncMath.shouldCorrectDrift(10_800L, 10_000L))
    assertTrue(com.example.flagship.RoomSyncMath.shouldCorrectDrift(11_200L, 10_000L))

    val lock = com.example.flagship.RemoteSyncLock(debounceMs = 400L)
    lock.engage(nowMs = 1_000L)
    assertTrue(lock.isLocked(nowMs = 1_300L))
    assertTrue(!lock.isLocked(nowMs = 1_450L))

    val retry = com.example.flagship.RoomStateRetryController(intervalMs = 2_000L, maxRetries = 5)
    repeat(5) { assertTrue(retry.shouldRetry(hasVideoPayload = false)) }
    assertTrue(!retry.shouldRetry(hasVideoPayload = false))
    assertTrue(!retry.shouldRetry(hasVideoPayload = true))
  }

  @Test
  fun flagshipSyncChatAndReactions_workDeterministically() {
    // Two-tier drift correction
    assertTrue(com.example.flagship.TwoTierDriftSync.evaluate(10_000L, 10_200L) is com.example.flagship.DriftAction.None)
    val catchUp = com.example.flagship.TwoTierDriftSync.evaluate(10_000L, 10_800L)
    assertEquals(1.06f, (catchUp as com.example.flagship.DriftAction.SoftRate).rate, 0.001f)
    val slowDown = com.example.flagship.TwoTierDriftSync.evaluate(10_800L, 10_000L)
    assertEquals(0.94f, (slowDown as com.example.flagship.DriftAction.SoftRate).rate, 0.001f)
    val restore = com.example.flagship.TwoTierDriftSync.evaluate(10_000L, 10_050L, currentlySoftSyncing = true)
    assertEquals(1.0f, (restore as com.example.flagship.DriftAction.SoftRate).rate, 0.001f)
    val hard = com.example.flagship.TwoTierDriftSync.evaluate(10_000L, 12_500L)
    assertEquals(12_500L, (hard as com.example.flagship.DriftAction.HardSeek).targetPosMs)

    // Rapid ±10s seek coalescer
    val coalescer = com.example.flagship.RapidSeekCoalescer()
    assertEquals(20_000L, coalescer.registerTap(10_000L, 10_000L))
    assertEquals(30_000L, coalescer.registerTap(20_000L, 10_000L))
    assertEquals(40_000L, coalescer.registerTap(30_000L, 10_000L))
    val flushed = coalescer.flush()
    assertNotNull(flushed)
    assertEquals(40_000L, flushed!!.first)
    assertEquals(1L, flushed.second)
    assertNull(coalescer.flush())

    // Clickable chat timestamps
    val matches = com.example.flagship.ChatTimestampParser.findAll("Watch 12:45 and 1:05:20!")
    assertEquals(2, matches.size)
    assertEquals(765_000L, matches[0].positionMs)
    assertEquals(3_920_000L, matches[1].positionMs)

    // Jumbo emoji detector
    assertTrue(com.example.flagship.JumboEmojiDetector.isJumboEmojiOnly("❤️"))
    assertTrue(com.example.flagship.JumboEmojiDetector.isJumboEmojiOnly("😂🔥👍"))
    assertTrue(!com.example.flagship.JumboEmojiDetector.isJumboEmojiOnly("😂🔥👍❤️"))
    assertTrue(!com.example.flagship.JumboEmojiDetector.isJumboEmojiOnly("Nice 😂"))

    // Floating reaction cap (max 12)
    var list = emptyList<Int>()
    repeat(20) { list = com.example.flagship.FloatingReactionCap.addCapped(list, it) }
    assertEquals(12, list.size)

    // Soundboard popup cap (max 4)
    var popups = emptyList<String>()
    repeat(8) { popups = com.example.flagship.SoundboardPopupCap.addCapped(popups, "p$it") }
    assertEquals(4, popups.size)

    // Sync Pulse 5s heartbeat window
    val pulse = com.example.flagship.SyncPulseWindow(windowMs = 5_000L)
    assertTrue(!pulse.onPartnerTap(1_000L))
    pulse.onInitiate(1_000L)
    assertTrue(pulse.onPartnerTap(4_500L))
    pulse.onInitiate(1_000L)
    assertTrue(!pulse.onPartnerTap(7_000L))
  }
}
