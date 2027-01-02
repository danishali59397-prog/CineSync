package com.example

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

  // 3. Deep-link URI & invite text single-code auto-extractor parser
  @Test
  fun roomCrypto_parsesDeepLinkAndFormattedInvite() {
    val deepLink = RoomCrypto.buildJoinDeepLink("AB34CD", "192.168.1.55")
    assertEquals("cinesync://join?code=AB34CD&ip=192.168.1.55", deepLink)

    val parsedLink = RoomCrypto.parseDeepLink(deepLink)
    assertNotNull(parsedLink)
    assertEquals("AB34CD", parsedLink?.roomCode)
    assertEquals("192.168.1.55", parsedLink?.lanHostIp)

    // Invalid scheme or short code rejected
    assertNull(RoomCrypto.parseDeepLink("https://evil.com/join?code=AB34CD"))
    assertNull(RoomCrypto.parseDeepLink("cinesync://join?code=AB3"))

    val invite = RoomCrypto.formatInviteMessage("ZX98QW", "Dune Part Two", "Local")
    val fromInvite = RoomCrypto.parseInvite(invite)
    assertNotNull(fromInvite)
    assertEquals("ZX98QW", fromInvite?.roomCode)
    assertEquals("", fromInvite?.lanHostIp)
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
