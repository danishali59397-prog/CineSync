package com.example

import com.example.audio.VoiceNoteRules
import com.example.data.SceneBookmark
import com.example.data.WatchHistoryCodec
import com.example.data.WatchHistoryEntry
import com.example.model.TransportMode
import com.example.model.WatchMode
import com.example.player.EpisodeItem
import com.example.player.SeriesQueueEngine
import com.example.sync.RoomCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CineSyncV2UnitTest {

  // 1. Natural episode filename sorting & SeriesQueueEngine next-episode transitions
  @Test
  fun seriesQueue_naturalSortsEpisodesAndTransitionsCleanly() {
    val unsorted = listOf(
      EpisodeItem("u10", "Show.S01E10.1080p.mkv"),
      EpisodeItem("u2", "Show.S01E02.1080p.mkv"),
      EpisodeItem("u1", "Show.S01E01.1080p.mkv"),
      EpisodeItem("u12", "Show.S01E12.1080p.mkv"),
      EpisodeItem("u3", "Show.S01E03.1080p.mkv"),
    )
    val engine = SeriesQueueEngine()
    engine.setQueue(unsorted)

    assertEquals(
      listOf("Show.S01E01.1080p.mkv", "Show.S01E02.1080p.mkv", "Show.S01E03.1080p.mkv", "Show.S01E10.1080p.mkv", "Show.S01E12.1080p.mkv"),
      engine.episodes.map { it.title },
    )
    assertEquals(0, engine.currentIndex)
    assertTrue(engine.hasNext)
    assertEquals("Show.S01E02.1080p.mkv", engine.nextEpisode?.title)

    // Auto-next trigger only inside final 15 seconds
    assertFalse(engine.shouldOfferAutoNext(positionMs = 1_000_000L, durationMs = 1_200_000L))
    assertTrue(engine.shouldOfferAutoNext(positionMs = 1_190_000L, durationMs = 1_200_000L))

    val next = engine.advanceToNext()
    assertEquals("Show.S01E02.1080p.mkv", next?.title)
    assertEquals(1, engine.currentIndex)

    engine.jumpToIndex(4)
    assertFalse(engine.hasNext)
    assertNull(engine.advanceToNext())

    // Skip intro preset validation
    engine.setSkipIntroPreset(60)
    assertEquals(60, engine.skipIntroSeconds)
    engine.setSkipIntroPreset(999)
    assertEquals(SeriesQueueEngine.DEFAULT_SKIP_INTRO_SECONDS, engine.skipIntroSeconds)
  }

  // 2. VoiceNoteSyncEngine payload size guard (<= 35KB) & audio ducking transitions
  @Test
  fun voiceNoteRules_enforcesPayloadCapAndSmoothDucking() {
    assertFalse(VoiceNoteRules.isRawPayloadAllowed(0))
    assertTrue(VoiceNoteRules.isRawPayloadAllowed(12 * 1024))
    assertTrue(VoiceNoteRules.isRawPayloadAllowed(VoiceNoteRules.MAX_RAW_AUDIO_BYTES))
    assertFalse(VoiceNoteRules.isRawPayloadAllowed(VoiceNoteRules.MAX_RAW_AUDIO_BYTES + 1))

    assertTrue(VoiceNoteRules.isEncryptedPayloadAllowed(40_000))
    assertFalse(VoiceNoteRules.isEncryptedPayloadAllowed(VoiceNoteRules.MAX_ENCRYPTED_CHARS + 1))

    assertEquals(1.0f, VoiceNoteRules.targetVolumeFor(VoiceNoteRules.DuckState.NORMAL), 0.001f)
    assertEquals(0.25f, VoiceNoteRules.targetVolumeFor(VoiceNoteRules.DuckState.DUCKING), 0.001f)
    assertEquals(0.25f, VoiceNoteRules.targetVolumeFor(VoiceNoteRules.DuckState.DUCKED), 0.001f)
    assertEquals(1.0f, VoiceNoteRules.targetVolumeFor(VoiceNoteRules.DuckState.RESTORING), 0.001f)

    val downRamp = VoiceNoteRules.computeVolumeRamp(1.0f, 0.25f, steps = 5)
    assertEquals(5, downRamp.size)
    assertEquals(0.25f, downRamp.last(), 0.001f)
    assertTrue(downRamp.first() < 1.0f)

    val upRamp = VoiceNoteRules.computeVolumeRamp(0.25f, 1.0f, steps = 5)
    assertEquals(1.0f, upRamp.last(), 0.001f)
    assertTrue(upRamp.first() > 0.25f)
  }

  // 3. Deep-link URI & invite text Code + PIN auto-extractor parser
  @Test
  fun roomCrypto_parsesDeepLinkAndFormattedInvite() {
    val deepLink = RoomCrypto.buildJoinDeepLink("AB34CD", "7890", "192.168.1.55")
    assertEquals("cinesync://join?code=AB34CD&pin=7890&ip=192.168.1.55", deepLink)

    val parsedLink = RoomCrypto.parseDeepLink(deepLink)
    assertNotNull(parsedLink)
    assertEquals("AB34CD", parsedLink?.first)
    assertEquals("7890", parsedLink?.second)
    assertEquals("192.168.1.55", parsedLink?.third)

    // Invalid scheme or short pin rejected
    assertNull(RoomCrypto.parseDeepLink("https://evil.com/join?code=AB34CD&pin=7890"))
    assertNull(RoomCrypto.parseDeepLink("cinesync://join?code=AB34CD&pin=12"))

    val invite = RoomCrypto.formatInviteMessage("ZX98QW", "1357", "Dune Part Two", "Local Movie")
    val fromInvite = RoomCrypto.parseInvite(invite)
    assertNotNull(fromInvite)
    assertEquals("ZX98QW", fromInvite?.first)
    assertEquals("1357", fromInvite?.second)
    assertEquals("", fromInvite?.third)
  }

  // 4. Shared Bookmark sorting & Watch History serialization (capped at 30 entries)
  @Test
  fun watchHistoryCodec_sortsBookmarksAndCapsHistoryAt30() {
    val bms = listOf(
      SceneBookmark("b2", 4_360_000L, "Epic fight 🔥", "Ravi", 20L),
      SceneBookmark("b1", 120_000L, "Intro joke", "Aisha", 10L),
    )
    val sorted = WatchHistoryCodec.upsertBookmark(
      bms,
      SceneBookmark("b3", 900_000L, "Plot twist", "Ravi", 30L),
    )
    assertEquals(listOf("b1", "b3", "b2"), sorted.map { it.id })

    val encodedBm = WatchHistoryCodec.encodeBookmarks(sorted)
    val decodedBm = WatchHistoryCodec.decodeBookmarks(encodedBm)
    assertEquals(sorted, decodedBm)

    val afterRemove = WatchHistoryCodec.removeBookmark(decodedBm, "b3")
    assertEquals(listOf("b1", "b2"), afterRemove.map { it.id })

    // History cap at 30, newest first
    var hist = emptyList<WatchHistoryEntry>()
    for (i in 1..38) {
      hist = WatchHistoryCodec.upsertHistory(
        hist,
        WatchHistoryEntry(
          key = "k$i",
          roomCode = "RM$i",
          roomPin = "1234",
          title = "Movie $i",
          mediaRef = "content://video/$i",
          watchMode = WatchMode.LOCAL,
          transportMode = TransportMode.CLOUD_WSS,
          lanHostIp = "",
          isHost = i % 2 == 0,
          lastPositionMs = i * 1000L,
          durationMs = 60_000L,
          sceneOffsetMs = 500L,
          updatedAtMs = i * 100L,
        ),
      )
    }
    assertEquals(WatchHistoryCodec.MAX_HISTORY_ENTRIES, hist.size)
    assertEquals("k38", hist.first().key)

    val roundTrip = WatchHistoryCodec.decodeHistory(WatchHistoryCodec.encodeHistory(hist))
    assertEquals(hist, roundTrip)
  }
}
