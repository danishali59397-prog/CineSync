package com.example

import com.example.audio.CinemaAudioPreset
import com.example.cinema.CinemaSleepTimer
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SleepTimerMode
import com.example.cinema.SmartClarityRewind
import com.example.cinema.SpoilerChatCodec
import com.example.perf.LowRamPerformanceGuard
import com.example.perf.TurboLiteMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CineSyncV4UnitTest {

  private fun gib(value: Double): Long = (value * 1024.0 * 1024.0 * 1024.0).toLong()

  @Test
  fun turboLite_decisionMatrixAndCaps() {
    assertTrue(LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.AUTO, false, gib(3.8)))
    assertTrue(LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.AUTO, false, gib(4.5)))
    assertFalse(LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.AUTO, false, gib(6.0)))
    assertTrue(LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.AUTO, true, gib(8.0)))
    assertTrue(LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.ALWAYS_ON, false, gib(12.0)))
    assertFalse(LowRamPerformanceGuard.shouldEnableTurboLite(TurboLiteMode.OFF, true, gib(2.0)))

    assertEquals(5, LowRamPerformanceGuard.maxReactions(true))
    assertEquals(8, LowRamPerformanceGuard.maxReactions(false))
    assertEquals(2, LowRamPerformanceGuard.maxPointerRipples(true))
    assertEquals(3, LowRamPerformanceGuard.maxPointerRipples(false))
  }

  @Test
  fun cacheSweep_deletesOrphansAndRespectsFreshUpdates() {
    val root = Files.createTempDirectory("cinesync_cache_test").toFile()
    try {
      val now = 1_000_000_000L
      val orphanFile = File(root, "voice_temp.aac").apply { writeBytes(ByteArray(100)) }
      val tmpFile = File(root, "cinesync_tmp_123.tmp").apply { writeBytes(ByteArray(50)) }
      val voiceDir = File(root, "voice_notes").apply { mkdirs() }
      val voiceFile = File(voiceDir, "clip1.m4a").apply { writeBytes(ByteArray(200)) }
      val updatesDir = File(root, "updates").apply { mkdirs() }
      val staleApk = File(updatesDir, "old.apk").apply {
        writeBytes(ByteArray(300))
        setLastModified(now - 48L * 60L * 60L * 1000L)
      }
      val freshApk = File(updatesDir, "fresh.apk").apply {
        writeBytes(ByteArray(400))
        setLastModified(now - 1000L)
      }
      val keepFile = File(root, "unrelated.dat").apply { writeBytes(ByteArray(150)) }

      val freedAuto = LowRamPerformanceGuard.sweepOrphanedCache(
        cacheDir = root,
        deleteAllSubCaches = false,
        nowMs = now,
      )
      assertEquals(100L + 50L + 200L + 300L, freedAuto)
      assertFalse(orphanFile.exists())
      assertFalse(tmpFile.exists())
      assertFalse(voiceFile.exists())
      assertFalse(staleApk.exists())
      assertTrue(freshApk.exists())
      assertTrue(keepFile.exists())

      val freedManual = LowRamPerformanceGuard.sweepOrphanedCache(
        cacheDir = root,
        deleteAllSubCaches = true,
        nowMs = now,
      )
      assertEquals(400L, freedManual)
      assertFalse(freshApk.exists())
      assertTrue(keepFile.exists())
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun smartClarityRewind_clampsPreservesAndRestores() {
    assertEquals(0L, SmartClarityRewind.computeRewindTargetMs(3_000L))
    assertEquals(12_000L, SmartClarityRewind.computeRewindTargetMs(20_000L))

    val first = SmartClarityRewind.activate(
      currentAudioPreset = CinemaAudioPreset.NIGHT_MODE,
      currentSubtitlesEnabled = false,
    )
    assertTrue(first.active)
    assertEquals(10, first.remainingSec)
    assertEquals(CinemaAudioPreset.NIGHT_MODE, first.savedAudioPreset)
    assertFalse(first.savedSubtitlesEnabled)

    // Double-tap while active must preserve original saved preset & subtitles state
    val second = SmartClarityRewind.activate(
      currentAudioPreset = CinemaAudioPreset.DIALOGUE,
      currentSubtitlesEnabled = true,
      alreadyActiveState = first,
    )
    assertEquals(CinemaAudioPreset.NIGHT_MODE, second.savedAudioPreset)
    assertFalse(second.savedSubtitlesEnabled)
    assertEquals(10, second.remainingSec)

    var state = second
    var restored = false
    repeat(9) {
      val res = SmartClarityRewind.tick(state)
      state = res.first
      assertFalse(res.second)
      assertTrue(state.active)
    }
    val finalTick = SmartClarityRewind.tick(state)
    state = finalTick.first
    restored = finalTick.second
    assertTrue(restored)
    assertFalse(state.active)
    assertEquals(0, state.remainingSec)
  }

  @Test
  fun quickReplies_crudDedupeCapAndRoundTrip() {
    assertEquals(6, QuickRepliesCodec.DEFAULTS.size)
    assertTrue(QuickRepliesCodec.DEFAULTS.contains("Awaaz sahi hai?"))

    var list = QuickRepliesCodec.addPhrase(QuickRepliesCodec.DEFAULTS, "  Nice shot!  ")
    assertEquals(7, list.size)
    assertEquals("Nice shot!", list.last())

    // Case-insensitive dedupe
    list = QuickRepliesCodec.addPhrase(list, "nice shot!")
    assertEquals(7, list.size)

    list = QuickRepliesCodec.updatePhrase(list, 6, "Super shot!")
    assertEquals("Super shot!", list[6])

    list = QuickRepliesCodec.removePhrase(list, 6)
    assertEquals(6, list.size)

    // Enforce max 20 cap
    var capped = emptyList<String>()
    for (i in 1..25) {
      capped = QuickRepliesCodec.addPhrase(capped, "Phrase $i")
    }
    assertEquals(QuickRepliesCodec.MAX_PHRASES, capped.size)

    val encoded = QuickRepliesCodec.encode(capped)
    val decoded = QuickRepliesCodec.decode(encoded)
    assertEquals(capped, decoded)
    assertEquals(QuickRepliesCodec.DEFAULTS, QuickRepliesCodec.decode(""))
  }

  @Test
  fun spoilerChatCodec_wrapDetectRevealAndDecode() {
    val wrapped = SpoilerChatCodec.wrap("The hero survives!", isSpoiler = true)
    assertTrue(SpoilerChatCodec.isSpoiler(wrapped))
    assertEquals("The hero survives!", SpoilerChatCodec.revealText(wrapped))
    assertEquals(true to "The hero survives!", SpoilerChatCodec.decode(wrapped))

    val doubleWrapped = SpoilerChatCodec.wrap(wrapped, isSpoiler = true)
    assertEquals(wrapped, doubleWrapped)

    val plain = SpoilerChatCodec.wrap("Awesome movie!", isSpoiler = false)
    assertFalse(SpoilerChatCodec.isSpoiler(plain))
    assertEquals(false to "Awesome movie!", SpoilerChatCodec.decode(plain))
  }

  @Test
  fun cinemaSleepTimer_fadeCurveAndEndOfEpisode() {
    assertEquals(1.0f, CinemaSleepTimer.computeFadeVolume(15), 0.001f)
    assertEquals(1.0f, CinemaSleepTimer.computeFadeVolume(10), 0.001f)
    assertEquals(0.25f, CinemaSleepTimer.computeFadeVolume(5), 0.001f)
    assertEquals(0.0f, CinemaSleepTimer.computeFadeVolume(0), 0.001f)

    val endEp = CinemaSleepTimer.start(SleepTimerMode.END_OF_EPISODE)
    assertTrue(endEp.isActive)
    assertEquals("End Ep", CinemaSleepTimer.formatRemaining(endEp))
    val (afterTick, pauseEndEp) = CinemaSleepTimer.tick(endEp)
    assertTrue(afterTick.isActive)
    assertFalse(pauseEndEp)

    val timer = CinemaSleepTimer.start(SleepTimerMode.M15).copy(remainingSec = 11)
    val (at10, pause10) = CinemaSleepTimer.tick(timer)
    assertFalse(pause10)
    assertTrue(at10.fadingOut)
    assertEquals("0:10", CinemaSleepTimer.formatRemaining(at10))

    var cur = at10
    repeat(9) {
      val (next, pause) = CinemaSleepTimer.tick(cur)
      assertFalse(pause)
      cur = next
    }
    val (done, shouldPause) = CinemaSleepTimer.tick(cur)
    assertTrue(shouldPause)
    assertFalse(done.isActive)
  }
}
