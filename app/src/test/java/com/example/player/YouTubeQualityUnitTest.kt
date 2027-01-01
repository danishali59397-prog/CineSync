package com.example.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeQualityUnitTest {

  @Test
  fun fromKey_mapsAllSupportedPresetsAndFallsBackToAuto() {
    assertEquals(YouTubePlaybackQuality.AUTO, YouTubePlaybackQuality.fromKey("default"))
    assertEquals(YouTubePlaybackQuality.P360, YouTubePlaybackQuality.fromKey("medium"))
    assertEquals(YouTubePlaybackQuality.P480, YouTubePlaybackQuality.fromKey("large"))
    assertEquals(YouTubePlaybackQuality.P720, YouTubePlaybackQuality.fromKey("hd720"))
    assertEquals(YouTubePlaybackQuality.P1080, YouTubePlaybackQuality.fromKey("hd1080"))
    assertEquals(YouTubePlaybackQuality.AUTO, YouTubePlaybackQuality.fromKey("  MEDIUM_BAD  "))
    assertEquals(YouTubePlaybackQuality.AUTO, YouTubePlaybackQuality.fromKey("';alert(1)//"))
    assertEquals(YouTubePlaybackQuality.AUTO, YouTubePlaybackQuality.fromKey(null))
  }

  @Test
  fun buildSetQualityJs_usesSafeEnumKey() {
    assertEquals("csSetQuality('default')", YouTubePlaybackQuality.buildSetQualityJs(YouTubePlaybackQuality.AUTO))
    assertEquals("csSetQuality('medium')", YouTubePlaybackQuality.buildSetQualityJs(YouTubePlaybackQuality.P360))
    assertEquals("csSetQuality('large')", YouTubePlaybackQuality.buildSetQualityJs(YouTubePlaybackQuality.P480))
    assertEquals("csSetQuality('hd720')", YouTubePlaybackQuality.buildSetQualityJs(YouTubePlaybackQuality.P720))
    assertEquals("csSetQuality('hd1080')", YouTubePlaybackQuality.buildSetQualityJs(YouTubePlaybackQuality.P1080))
  }

  @Test
  fun embedHtml_bakesValidatedQualityAndReappliesOnStateChange() {
    val html = buildYouTubeEmbedHtml("dQw4w9WgXcQ", "medium")
    assertTrue(html.contains("var preferredQuality = 'medium';"))
    assertTrue(html.contains("player.setPlaybackQuality(target);"))
    assertTrue(html.contains("player.setPlaybackQualityRange(target, target);"))
    assertTrue(html.contains("function csSetQuality(q)"))
    assertTrue(html.contains("e.data === 3"))
    // Ensure Error-152 fix remains untouched
    assertTrue(html.contains("https://cinesync.app"))
    assertTrue(html.contains("strict-origin-when-cross-origin"))
  }

  @Test
  fun embedHtml_sanitizesInvalidQualityKey() {
    val html = buildYouTubeEmbedHtml("dQw4w9WgXcQ", "invalid'; evil(); //")
    assertTrue(html.contains("var preferredQuality = 'default';"))
  }
}
