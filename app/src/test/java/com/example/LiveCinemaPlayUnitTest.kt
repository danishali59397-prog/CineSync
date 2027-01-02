package com.example

import com.example.cinema.CanvasBubble
import com.example.cinema.CanvasStamp
import com.example.cinema.CanvasStroke
import com.example.cinema.CanvasWireCodec
import com.example.cinema.LiveCanvasRules
import com.example.cinema.LiveCanvasState
import com.example.cinema.NormalizedPoint
import com.example.cinema.NormalizedViewportMath
import com.example.cinema.PlayBubbleCaption
import com.example.cinema.PlayStampType
import com.example.cinema.StrokeSimplifier
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCinemaPlayUnitTest {

  @Test
  fun normalizedCoordinatesMapAccuratelyAcrossScreenSizes() {
    val norm = NormalizedViewportMath.toNormalized(
      x = 540f,
      y = 304f,
      viewportWidth = 1080f,
      viewportHeight = 608f,
    )
    assertEquals(0.5f, norm.nx, 0.001f)
    assertEquals(0.5f, norm.ny, 0.001f)

    // Mapped onto smaller 720x405 phone and larger 1920x1080 landscape screen
    assertEquals(360f, NormalizedViewportMath.toViewportX(norm.nx, 720f), 0.1f)
    assertEquals(202.5f, NormalizedViewportMath.toViewportY(norm.ny, 405f), 0.1f)
    assertEquals(960f, NormalizedViewportMath.toViewportX(norm.nx, 1920f), 0.1f)
    assertEquals(540f, NormalizedViewportMath.toViewportY(norm.ny, 1080f), 0.1f)

    // Clamping outside viewport bounds
    val clamped = NormalizedViewportMath.toNormalized(-40f, 9999f, 1080f, 608f)
    assertEquals(0f, clamped.nx, 0.0001f)
    assertEquals(1f, clamped.ny, 0.0001f)
  }

  @Test
  fun strokeSimplificationFiltersNoiseAndCapsAtFortyPoints() {
    val start = NormalizedPoint(0.1f, 0.1f)
    val tinyNoise = NormalizedPoint(0.103f, 0.104f) // dist = 0.005 < 0.012
    val moved = NormalizedPoint(0.12f, 0.11f) // dist ~ 0.022 >= 0.012

    val afterNoise = StrokeSimplifier.appendSimplified(listOf(start), tinyNoise)
    assertEquals(1, afterNoise.size)

    val afterMove = StrokeSimplifier.appendSimplified(afterNoise, moved)
    assertEquals(2, afterMove.size)

    val rawMany = (0 until 120).map { i ->
      val t = i / 120f
      NormalizedPoint(t, (t * 0.5f))
    }
    val simplified = StrokeSimplifier.simplifyAll(rawMany)
    assertTrue(simplified.size <= StrokeSimplifier.MAX_POINTS_PER_STROKE)
    assertEquals(StrokeSimplifier.MAX_POINTS_PER_STROKE, simplified.size)
  }

  @Test
  fun activeCanvasEvictionCapsEnforced() {
    var state = LiveCanvasState()
    val t = 1_000L
    for (i in 0 until 25) {
      state = LiveCanvasRules.upsertStroke(
        state,
        CanvasStroke(
          id = "s$i",
          senderId = "u1",
          isHostColor = true,
          points = listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.5f, 0.5f)),
          createdAtMs = t + i,
          updatedAtMs = t + i,
          finished = true,
        ),
      )
      state = LiveCanvasRules.addStamp(
        state,
        CanvasStamp(
          id = "st$i",
          nx = 0.5f,
          ny = 0.5f,
          stampType = PlayStampType.TOMATO,
          senderId = "u1",
          isMine = true,
          createdAtMs = t + i,
        ),
      )
      state = LiveCanvasRules.addBubble(
        state,
        CanvasBubble(
          id = "b$i",
          nx = 0.5f,
          ny = 0.5f,
          caption = PlayBubbleCaption.JHOOTA,
          senderId = "u1",
          isMine = true,
          createdAtMs = t + i,
        ),
      )
    }
    assertEquals(LiveCanvasRules.MAX_ACTIVE_STROKES, state.strokes.size)
    assertEquals("s24", state.strokes.last().id)
    assertEquals(LiveCanvasRules.MAX_ACTIVE_STAMPS, state.stamps.size)
    assertEquals("st24", state.stamps.last().id)
    assertEquals(LiveCanvasRules.MAX_ACTIVE_BUBBLES, state.bubbles.size)
    assertEquals("b24", state.bubbles.last().id)
  }

  @Test
  fun wireCodecsAndSyncJsonRoundTripWithinPayloadBudget() {
    val fortyPoints = (0 until StrokeSimplifier.MAX_POINTS_PER_STROKE).map { i ->
      val v = (i / 39f).coerceIn(0f, 1f)
      NormalizedPoint(v, 1f - v)
    }
    val encodedStroke = CanvasWireCodec.encodeStroke(
      CanvasWireCodec.StrokePacket(
        id = "stroke_1234567890",
        isHostColor = true,
        finished = true,
        drawnWhilePaused = false,
        points = fortyPoints,
      ),
    )
    assertTrue("Stroke payload should stay under 1KB, was ${encodedStroke.toByteArray().size} bytes", encodedStroke.toByteArray().size < 1024)
    val decodedStroke = CanvasWireCodec.decodeStroke(encodedStroke)
    assertNotNull(decodedStroke)
    assertEquals(40, decodedStroke!!.points.size)
    assertTrue(decodedStroke.isHostColor)
    assertTrue(decodedStroke.finished)
    assertFalse(decodedStroke.drawnWhilePaused)

    val event = SyncEvent(
      type = SyncEventType.CANVAS_STROKE,
      senderId = "host_1",
      senderName = "Host",
      text = encodedStroke,
      sentAtMs = 50_000L,
    )
    val jsonRoundTrip = SyncJson.decodeEvent(SyncJson.encodeEvent(event))
    assertNotNull(jsonRoundTrip)
    assertEquals(SyncEventType.CANVAS_STROKE, jsonRoundTrip!!.type)
    assertEquals(encodedStroke, jsonRoundTrip.text)

    val stampRaw = CanvasWireCodec.encodeStamp(CanvasWireCodec.StampPacket("st1", 0.333f, 0.777f, PlayStampType.KISS))
    val stampDec = CanvasWireCodec.decodeStamp(stampRaw)
    assertNotNull(stampDec)
    assertEquals(PlayStampType.KISS, stampDec!!.stampType)
    assertEquals(0.333f, stampDec.nx, 0.002f)

    val bubbleRaw = CanvasWireCodec.encodeBubble(CanvasWireCodec.BubblePacket("bb1", 0.25f, 0.75f, PlayBubbleCaption.OSCAR))
    val bubbleDec = CanvasWireCodec.decodeBubble(bubbleRaw)
    assertNotNull(bubbleDec)
    assertEquals(PlayBubbleCaption.OSCAR, bubbleDec!!.caption)

    val catchRaw = CanvasWireCodec.encodeCatch(CanvasWireCodec.CatchPacket("st1", 0.333f, 0.777f))
    val catchDec = CanvasWireCodec.decodeCatch(catchRaw)
    assertNotNull(catchDec)
    assertEquals("st1", catchDec!!.stampId)
  }

  @Test
  fun catchTheKissWindowAndIdempotencyRules() {
    val startMs = 10_000L
    val partnerKiss = CanvasStamp(
      id = "kiss1",
      nx = 0.6f,
      ny = 0.4f,
      stampType = PlayStampType.KISS,
      senderId = "partner",
      isMine = false,
      createdAtMs = startMs,
      catchableUntilMs = startMs + LiveCanvasRules.CATCH_WINDOW_MS,
    )
    val myHeart = CanvasStamp(
      id = "heart_mine",
      nx = 0.4f,
      ny = 0.4f,
      stampType = PlayStampType.HEART,
      senderId = "me",
      isMine = true,
      createdAtMs = startMs,
      catchableUntilMs = startMs + LiveCanvasRules.CATCH_WINDOW_MS,
    )
    val initial = LiveCanvasState(stamps = listOf(partnerKiss, myHeart))

    // Self-sent stamp cannot be caught locally
    assertFalse(LiveCanvasRules.isStampCatchable(myHeart, startMs + 500L))
    val (_, mineBurst) = LiveCanvasRules.attemptCatch(initial, "heart_mine", startMs + 500L, requirePartnerOrigin = true)
    assertNull(mineBurst)

    // Expired after 3501ms
    assertFalse(LiveCanvasRules.isStampCatchable(partnerKiss, startMs + 3_501L))
    val (_, expiredBurst) = LiveCanvasRules.attemptCatch(initial, "kiss1", startMs + 3_501L, requirePartnerOrigin = true)
    assertNull(expiredBurst)

    // Valid catch inside window
    assertTrue(LiveCanvasRules.isStampCatchable(partnerKiss, startMs + 2_000L))
    val (afterCatch, burst) = LiveCanvasRules.attemptCatch(initial, "kiss1", startMs + 2_000L, requirePartnerOrigin = true)
    assertNotNull(burst)
    assertEquals("💋", burst!!.emoji)
    assertFalse(afterCatch.stamps.any { it.id == "kiss1" })
    assertEquals(1, afterCatch.catchBursts.size)

    // Second catch attempt is idempotent (no duplicate burst)
    val (afterSecond, secondBurst) = LiveCanvasRules.attemptCatch(afterCatch, "kiss1", startMs + 2_100L, requirePartnerOrigin = true)
    assertNull(secondBurst)
    assertEquals(1, afterSecond.catchBursts.size)
  }

  @Test
  fun strokeAutoFadeTimingPlayingVsPaused() {
    val startMs = 20_000L
    val playingStroke = CanvasStroke(
      id = "p1",
      senderId = "u1",
      isHostColor = true,
      points = listOf(NormalizedPoint(0.2f, 0.2f), NormalizedPoint(0.4f, 0.4f)),
      createdAtMs = startMs,
      updatedAtMs = startMs,
      finished = true,
      drawnWhilePaused = false,
    )
    assertEquals(1f, LiveCanvasRules.strokeAlpha(playingStroke, startMs + 3_100L, isPlaying = true), 0.001f)
    val midFade = LiveCanvasRules.strokeAlpha(playingStroke, startMs + 3_600L, isPlaying = true)
    assertTrue(midFade in 0.45f..0.55f)
    assertEquals(0f, LiveCanvasRules.strokeAlpha(playingStroke, startMs + 4_000L, isPlaying = true), 0.001f)

    // Paused stroke holds steady while paused (up to 20s) and fades over 1200ms after resume
    val pausedStroke = playingStroke.copy(id = "z1", drawnWhilePaused = true)
    assertEquals(1f, LiveCanvasRules.strokeAlpha(pausedStroke, startMs + 10_000L, isPlaying = false), 0.001f)
    assertEquals(0f, LiveCanvasRules.strokeAlpha(pausedStroke, startMs + 20_001L, isPlaying = false), 0.001f)

    val resumedState = LiveCanvasRules.onPlaybackResumed(LiveCanvasState(strokes = listOf(pausedStroke)), startMs + 5_000L)
    val resumedStroke = resumedState.strokes.first()
    assertEquals(0.5f, LiveCanvasRules.strokeAlpha(resumedStroke, startMs + 5_600L, isPlaying = true), 0.05f)
    assertEquals(0f, LiveCanvasRules.strokeAlpha(resumedStroke, startMs + 6_200L, isPlaying = true), 0.001f)
  }

  @Test
  fun comicBubbleClampsCleanlyInsideViewportEdges() {
    val (leftEdgeX, topEdgeY) = NormalizedViewportMath.clampBubbleTopLeft(
      anchorX = 10f,
      anchorY = 12f,
      bubbleWidth = 180f,
      bubbleHeight = 44f,
      viewportWidth = 400f,
      viewportHeight = 225f,
      marginPx = 8f,
    )
    assertEquals(8f, leftEdgeX, 0.01f)
    assertEquals(8f, topEdgeY, 0.01f)

    val (rightEdgeX, bottomEdgeY) = NormalizedViewportMath.clampBubbleTopLeft(
      anchorX = 398f,
      anchorY = 224f,
      bubbleWidth = 180f,
      bubbleHeight = 44f,
      viewportWidth = 400f,
      viewportHeight = 225f,
      marginPx = 8f,
    )
    assertEquals(212f, rightEdgeX, 0.01f)
    assertTrue(bottomEdgeY + 44f <= 217.01f)
  }
}
