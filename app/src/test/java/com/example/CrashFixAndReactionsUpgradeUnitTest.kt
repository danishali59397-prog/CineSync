package com.example

import com.example.cinema.AnimatedFaceEmojiCatalog
import com.example.cinema.EmojiMoodMotion
import com.example.cinema.ReactionComboTracker
import com.example.cinema.SceneNudgeGuard
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.player.WebPageHandle
import com.example.sync.SyncJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CrashFixAndReactionsUpgradeUnitTest {

  @Test
  fun webPageHandle_cachedMetadataIsThreadSafeWithoutTouchingWebView() {
    val handle = WebPageHandle()
    handle.updateCachedUrl("https://prmovies.example/watch/123")
    handle.updateCachedTitle("Test Movie")
    handle.updateCachedUserAgent("CineSyncAgent/1.0")

    val executor = Executors.newSingleThreadExecutor()
    try {
      val result = executor.submit<Triple<String, String, String>> {
        Triple(handle.cachedCurrentUrl(), handle.cachedCurrentTitle(), handle.cachedUserAgent())
      }.get(2, TimeUnit.SECONDS)

      assertEquals("https://prmovies.example/watch/123", result.first)
      assertEquals("Test Movie", result.second)
      assertEquals("CineSyncAgent/1.0", result.third)
      assertEquals("https://prmovies.example/watch/123", handle.currentUrl())
      assertEquals("Test Movie", handle.currentTitle())
    } finally {
      executor.shutdownNow()
    }
  }

  @Test
  fun reactionComboTracker_streaksCapsAndResetsProperly() {
    val tracker = ReactionComboTracker()
    assertEquals(1, tracker.registerTap("😂", 1_000L))
    assertEquals(2, tracker.registerTap("😂", 1_500L))
    assertEquals(3, tracker.registerTap("😂", 2_100L))
    assertEquals(4, tracker.registerTap("😂", 2_700L))
    assertEquals(5, tracker.registerTap("😂", 3_200L))
    assertEquals(6, tracker.registerTap("😂", 3_800L))
    // Strictly capped at 6
    assertEquals(6, tracker.registerTap("😂", 4_200L))

    // Switching emoji resets streak
    assertEquals(1, tracker.registerTap("🔥", 4_400L))
    // Waiting longer than 700ms resets streak
    assertEquals(1, tracker.registerTap("🔥", 5_200L))

    // Particle burst counts & active cap
    assertEquals(18, ReactionComboTracker.MAX_ACTIVE_PARTICLES)
    assertEquals(1, ReactionComboTracker.burstParticleCount(1))
    assertEquals(3, ReactionComboTracker.burstParticleCount(2))
    assertEquals(4, ReactionComboTracker.burstParticleCount(4))
    assertEquals(6, ReactionComboTracker.burstParticleCount(10))

    // Wire encoding round-trip
    assertEquals("", ReactionComboTracker.encodeComboNote(1))
    assertEquals("combo:3", ReactionComboTracker.encodeComboNote(3))
    assertEquals("combo:6", ReactionComboTracker.encodeComboNote(99))
    assertEquals(1, ReactionComboTracker.decodeComboNote(""))
    assertEquals(5, ReactionComboTracker.decodeComboNote("combo:5"))
    assertEquals(6, ReactionComboTracker.decodeComboNote("combo:12"))
  }

  @Test
  fun sceneNudgeGuard_enforcesCooldownAndJsonRoundTrip() {
    val guard = SceneNudgeGuard()
    assertTrue(guard.canSend(10_000L))
    guard.markSent(10_000L)
    assertFalse(guard.canSend(10_001L))
    assertFalse(guard.canSend(13_999L))
    assertEquals(4, guard.remainingCooldownSec(10_000L))
    assertEquals(1, guard.remainingCooldownSec(13_500L))
    assertTrue(guard.canSend(14_000L))
    assertEquals(0, guard.remainingCooldownSec(14_000L))
    assertEquals(1_500L, SceneNudgeGuard.PULSE_DURATION_MS)
    assertTrue(SceneNudgeGuard.HAPTIC_PATTERN_MS.contentEquals(longArrayOf(0L, 50L, 70L, 50L)))

    val event = SyncEvent(
      type = SyncEventType.SCENE_NUDGE,
      senderId = "peerA",
      senderName = "Alex",
      text = "LOOK",
      sentAtMs = 12_345L,
    )
    val decoded = SyncJson.decodeEvent(SyncJson.encodeEvent(event))
    assertEquals(SyncEventType.SCENE_NUDGE, decoded?.type)
    assertEquals("Alex", decoded?.senderName)
    assertEquals("LOOK", decoded?.text)
  }

  @Test
  fun animatedFaceEmojiCatalog_has12DistinctFacesWithMoodMotions() {
    val expected = listOf("🤣", "😍", "🥺", "😡", "🤯", "🥳", "😈", "😭", "🥰", "🫣", "😴", "🤮")
    assertEquals(12, AnimatedFaceEmojiCatalog.FACES.size)
    assertEquals(expected, AnimatedFaceEmojiCatalog.FACES.map { it.emoji })
    assertEquals(12, AnimatedFaceEmojiCatalog.FACES.map { it.emoji }.toSet().size)

    assertEquals(EmojiMoodMotion.SHAKE, AnimatedFaceEmojiCatalog.motionFor("😡"))
    assertEquals(EmojiMoodMotion.HEARTBEAT, AnimatedFaceEmojiCatalog.motionFor("😍"))
    assertEquals(EmojiMoodMotion.HEARTBEAT, AnimatedFaceEmojiCatalog.motionFor("🥰"))
    assertEquals(EmojiMoodMotion.BOUNCE, AnimatedFaceEmojiCatalog.motionFor("🤣"))
    assertEquals(EmojiMoodMotion.BOUNCE, AnimatedFaceEmojiCatalog.motionFor("🥳"))
    assertEquals(EmojiMoodMotion.WOBBLE, AnimatedFaceEmojiCatalog.motionFor("🥺"))
    assertEquals(EmojiMoodMotion.POP, AnimatedFaceEmojiCatalog.motionFor("🤯"))
    assertEquals(EmojiMoodMotion.SWAY, AnimatedFaceEmojiCatalog.motionFor("🫣"))
    assertEquals(EmojiMoodMotion.FLOAT, AnimatedFaceEmojiCatalog.motionFor("😴"))
    assertEquals(EmojiMoodMotion.SHAKE, AnimatedFaceEmojiCatalog.motionFor("🤮"))
    assertEquals(6, AnimatedFaceEmojiCatalog.PRIMARY_ROW_EMOJIS.size)
  }
}
