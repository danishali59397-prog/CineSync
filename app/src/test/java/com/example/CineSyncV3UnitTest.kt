package com.example

import com.example.cinema.MovieNightFunEngine
import com.example.data.MovieMemory
import com.example.data.MovieMood
import com.example.data.WatchMemoryScrapbook
import com.example.player.DualSubtitleEngine
import com.example.ui.components.PointerRipple
import com.example.ui.components.PureQrEncoder
import com.example.ui.components.ScreenPointerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CineSyncV3UnitTest {

  @Test
  fun screenPointerMath_clampsEncodesDecodesAndCapsAtThree() {
    assertEquals(0f, ScreenPointerMath.clampNormalized(-0.4f), 0.0001f)
    assertEquals(1f, ScreenPointerMath.clampNormalized(1.9f), 0.0001f)
    assertEquals(0.5f, ScreenPointerMath.clampNormalized(Float.NaN), 0.0001f)
    assertEquals(0.5f, ScreenPointerMath.clampNormalized(Float.POSITIVE_INFINITY), 0.0001f)

    val encoded = ScreenPointerMath.encodeCoords(0.25f, 0.75f)
    val decoded = ScreenPointerMath.decodeCoords(encoded)
    assertNotNull(decoded)
    assertEquals(0.25f, decoded!!.first, 0.001f)
    assertEquals(0.75f, decoded.second, 0.001f)
    assertNull(ScreenPointerMath.decodeCoords("bad-payload"))
    assertNull(ScreenPointerMath.decodeCoords("NaN,0.5"))

    var list = emptyList<PointerRipple>()
    for (i in 1..6L) {
      list = ScreenPointerMath.appendCapped(
        list,
        PointerRipple(id = i, xNorm = 0.5f, yNorm = 0.5f, senderName = "P$i"),
      )
    }
    assertEquals(ScreenPointerMath.MAX_CONCURRENT_RIPPLES, list.size)
    assertEquals(listOf(4L, 5L, 6L), list.map { it.id })
  }

  @Test
  fun dualSubtitleEngine_parsesSrtAndVttAndBinarySearchesWithDelay() {
    val srt = """
      1
      00:00:02,000 --> 00:00:05,000
      <i>Hello</i> world!

      2
      00:00:10,500 --> 00:00:13,000
      Second line
    """.trimIndent()
    val cues = DualSubtitleEngine.parse(srt)
    assertEquals(2, cues.size)
    assertEquals("Hello world!", cues[0].text)
    assertEquals("Hello world!", DualSubtitleEngine.findCueAt(cues, 3_000L))
    assertEquals("", DualSubtitleEngine.findCueAt(cues, 6_000L))
    // Positive delay shifts subtitle later: at 6s with +2s delay -> looks up 4s
    assertEquals("Hello world!", DualSubtitleEngine.findCueAt(cues, 6_000L, delayMs = 2_000L))
    // Negative delay shifts subtitle earlier: at 9s with -2s delay -> looks up 11s
    assertEquals("Second line", DualSubtitleEngine.findCueAt(cues, 9_000L, delayMs = -2_000L))

    val vtt = """
      WEBVTT

      00:01.000 --> 00:04.000
      <b>Salam</b> duniya
    """.trimIndent()
    val vttCues = DualSubtitleEngine.parse(vtt)
    assertEquals(1, vttCues.size)
    assertEquals("Salam duniya", vttCues[0].text)
    assertEquals("Salam duniya", DualSubtitleEngine.findCueAt(vttCues, 2_500L))
  }

  @Test
  fun movieNightFunEngine_handlesIntermissionPollsAndNudgeCooldown() {
    var state = MovieNightFunEngine.startIntermission(durationMinutes = 5, startedBy = "Host")
    assertTrue(state.active)
    assertEquals(300, state.remainingSec)
    assertEquals("05:00", MovieNightFunEngine.formatCountdown(state.remainingSec))

    state = MovieNightFunEngine.tickIntermission(state)
    assertEquals(299, state.remainingSec)
    assertEquals("04:59", MovieNightFunEngine.formatCountdown(state.remainingSec))

    state = MovieNightFunEngine.markReady(state, isSelf = true)
    assertTrue(state.active)
    state = MovieNightFunEngine.markReady(state, isSelf = false)
    assertFalse(state.active)
    assertTrue(state.bothReady)

    val poll = MovieNightFunEngine.decodePollPayload("p1|Next episode?|Yes|Tomorrow", "Alex", 1_000L)
    assertNotNull(poll)
    var voted = MovieNightFunEngine.applyPollVote(poll!!, isSelf = true, optionIndex = 0)
    voted = MovieNightFunEngine.applyPollVote(voted, isSelf = false, optionIndex = 0)
    assertEquals(2, voted.votesA)
    assertEquals(0, voted.votesB)
    val reEncoded = MovieNightFunEngine.encodePollPayload(voted)
    assertTrue(reEncoded.startsWith("p1|Next episode?|Yes|Tomorrow"))

    assertTrue(MovieNightFunEngine.canSendNudge(0L, 10_000L))
    assertFalse(MovieNightFunEngine.canSendNudge(10_000L, 15_000L))
    assertEquals(10, MovieNightFunEngine.nudgeRemainingCooldownSec(10_000L, 15_000L))
    assertTrue(MovieNightFunEngine.canSendNudge(10_000L, 25_000L))
  }

  @Test
  fun watchMemoryScrapbook_roundTripsCapsAt50AndAggregatesStats() {
    var list = emptyList<MovieMemory>()
    for (i in 1..60) {
      list = WatchMemoryScrapbook.upsertMemory(
        list,
        MovieMemory(
          id = "m$i",
          title = "Movie $i",
          dateMs = i * 1_000L,
          durationMs = 120 * 60_000L,
          myRating = 5,
          partnerRating = 4,
          myMood = MovieMood.MASTERPIECE,
          partnerMood = MovieMood.COZY,
          note = "Note $i",
          reactionsCount = 10,
          topBookmarkLabel = "Climax",
          topBookmarkMs = 5000L,
        ),
      )
    }
    assertEquals(WatchMemoryScrapbook.MAX_MEMORIES, list.size)

    val stats = WatchMemoryScrapbook.computeStats(list)
    assertEquals(50, stats.totalMovies)
    assertEquals(6_000L, stats.totalMinutes)
    assertEquals(4.5f, stats.averageRating, 0.01f)
    assertEquals(500, stats.totalReactions)

    val encoded = WatchMemoryScrapbook.encodeMemories(list)
    val decoded = WatchMemoryScrapbook.decodeMemories(encoded)
    assertEquals(50, decoded.size)
    assertEquals("Movie 60", decoded.first().title)
    assertEquals(MovieMood.MASTERPIECE, decoded.first().myMood)

    val ratingEncoded = WatchMemoryScrapbook.encodeRatingSync(5, MovieMood.MIND_BLOWN, "What a twist!")
    val ratingDecoded = WatchMemoryScrapbook.decodeRatingSync(ratingEncoded)
    assertNotNull(ratingDecoded)
    assertEquals(5, ratingDecoded!!.first)
    assertEquals(MovieMood.MIND_BLOWN, ratingDecoded.second)
    assertEquals("What a twist!", ratingDecoded.third)
  }

  @Test
  fun pureQrEncoder_generatesValidSquareMatrixWithFinderPatterns() {
    val uri = "cinesync://join?code=AB12CD&pin=9876&ip=192.168.1.42"
    val matrix = PureQrEncoder.encode(uri)
    assertTrue(matrix.isNotEmpty())
    val n = matrix.size
    assertTrue(n >= 21 && n == matrix[0].size)

    // Verify top-left, top-right, and bottom-left 7x7 finder outer dark corners & center dark core
    val origins = listOf(0 to 0, 0 to (n - 7), (n - 7) to 0)
    for ((r0, c0) in origins) {
      assertTrue(matrix[r0][c0])
      assertTrue(matrix[r0][c0 + 6])
      assertTrue(matrix[r0 + 6][c0])
      assertTrue(matrix[r0 + 6][c0 + 6])
      assertTrue(matrix[r0 + 3][c0 + 3])
      assertFalse(matrix[r0 + 1][c0 + 1])
    }
  }
}
