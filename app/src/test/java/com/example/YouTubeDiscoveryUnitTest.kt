package com.example

import com.example.discovery.ChangeVideoDedupGuard
import com.example.discovery.DetectedSmartLink
import com.example.discovery.DiscoverySmartLink
import com.example.discovery.SharedQueueItem
import com.example.discovery.SharedQueueReducer
import com.example.discovery.YouTubeDiscoveryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeDiscoveryUnitTest {

  @Test
  fun parseAutocompleteJson_extractsUpToFiveSuggestions() {
    val raw = """["lofi",["lofi hip hop","lofi beats","lofi study","lofi rain","lofi chill","lofi extra"],[],{}]"""
    val parsed = YouTubeDiscoveryParser.parseAutocompleteJson(raw, maxItems = 5)
    assertEquals(
      listOf("lofi hip hop", "lofi beats", "lofi study", "lofi rain", "lofi chill"),
      parsed,
    )
  }

  @Test
  fun parseAutocompleteJson_handlesMalformedGracefully() {
    assertTrue(YouTubeDiscoveryParser.parseAutocompleteJson("").isEmpty())
    assertTrue(YouTubeDiscoveryParser.parseAutocompleteJson("not json").isEmpty())
    assertTrue(YouTubeDiscoveryParser.parseAutocompleteJson("""["q"]""").isEmpty())
  }

  @Test
  fun parseSearchResultsHtml_extractsVideoFieldsCleanly() {
    val html = """
      <html><script>var ytInitialData = {"contents":{"items":[
        {"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"runs":[{"text":"Never Gonna Give You Up"}]},"ownerText":{"runs":[{"text":"Rick Astley"}]},"lengthText":{"simpleText":"3:33"}}},
        {"videoRenderer":{"videoId":"jfKfPfyJRdk","title":{"runs":[{"text":"lofi hip hop radio \u0026 chill"}]},"longBylineText":{"runs":[{"text":"Lofi Girl"}]},"lengthText":{"simpleText":"LIVE"}}}
      ]}};</script></html>
    """.trimIndent()
    val results = YouTubeDiscoveryParser.parseSearchResultsHtml(html)
    assertEquals(2, results.size)
    assertEquals("dQw4w9WgXcQ", results[0].videoId)
    assertEquals("Never Gonna Give You Up", results[0].title)
    assertEquals("Rick Astley", results[0].channel)
    assertEquals("3:33", results[0].duration)
    assertEquals("jfKfPfyJRdk", results[1].videoId)
    assertEquals("lofi hip hop radio & chill", results[1].title)
    assertEquals("Lofi Girl", results[1].channel)
    assertEquals("LIVE", results[1].duration)
  }

  @Test
  fun parseRelatedVideosHtml_excludesCurrentVideoIdAndHandlesEmpty() {
    val html = """
      <script>var ytInitialData = {"secondary":[
        {"compactVideoRenderer":{"videoId":"aaaaaaaaaaa","title":{"simpleText":"Current Video"},"shortBylineText":{"runs":[{"text":"Self"}]},"lengthText":{"simpleText":"1:00"}}},
        {"compactVideoRenderer":{"videoId":"bbbbbbbbbbb","title":{"simpleText":"Next Related Song"},"shortBylineText":{"runs":[{"text":"Artist"}]},"lengthText":{"simpleText":"4:12"}}}
      ]};</script>
    """.trimIndent()
    val related = YouTubeDiscoveryParser.parseRelatedVideosHtml(html, excludeVideoId = "aaaaaaaaaaa")
    assertEquals(1, related.size)
    assertEquals("bbbbbbbbbbb", related[0].videoId)
    assertEquals("Next Related Song", related[0].title)
    assertEquals("Artist", related[0].channel)
    assertEquals("4:12", related[0].duration)

    assertTrue(YouTubeDiscoveryParser.parseRelatedVideosHtml("").isEmpty())
    assertTrue(YouTubeDiscoveryParser.parseRelatedVideosHtml("<html>broken{{{</html>").isEmpty())
  }

  @Test
  fun smartLinkDetection_recognizesYouTubeAndDirectUrls() {
    val yt = DiscoverySmartLink.detect("https://youtu.be/dQw4w9WgXcQ")
    assertTrue(yt is DetectedSmartLink.YouTubeLink)
    assertEquals("dQw4w9WgXcQ", (yt as DetectedSmartLink.YouTubeLink).videoId)

    val mp4 = DiscoverySmartLink.detect("https://example.com/movies/sample.mp4")
    assertTrue(mp4 is DetectedSmartLink.DirectMediaLink)
    assertEquals("sample.mp4", (mp4 as DetectedSmartLink.DirectMediaLink).label)

    val webPage = DiscoverySmartLink.detect("https://hdplay4u.net/watch/tt40919730")
    assertTrue(webPage is DetectedSmartLink.WebPageLink)
    assertEquals("hdplay4u.net", (webPage as DetectedSmartLink.WebPageLink).host)

    assertNull(DiscoverySmartLink.detect("hello world search"))
  }

  @Test
  fun changeVideoDedupGuard_blocksDuplicateEventIds() {
    val guard = ChangeVideoDedupGuard(maxTracked = 4)
    assertTrue(guard.shouldProcess("evt-1"))
    assertFalse(guard.shouldProcess("evt-1"))
    assertTrue(guard.shouldProcess("evt-2"))
    guard.markProcessed("evt-3")
    assertFalse(guard.shouldProcess("evt-3"))
  }

  @Test
  fun sharedQueueReducer_addRemoveAdvanceAndCodecWorkDeterministically() {
    val item1 = SharedQueueItem(id = "q1", videoId = "dQw4w9WgXcQ", title = "Song One", channel = "Ch1", duration = "3:33", addedBy = "Ali")
    val item2 = SharedQueueItem(id = "q2", videoId = "jfKfPfyJRdk", title = "Song Two", channel = "Ch2", duration = "4:12", addedBy = "Sara")

    var q = SharedQueueReducer.addItem(emptyList(), item1)
    q = SharedQueueReducer.addItem(q, item1) // duplicate ignored
    assertEquals(1, q.size)
    q = SharedQueueReducer.addItem(q, item2)
    assertEquals(2, q.size)

    val encoded = SharedQueueReducer.encodeQueue(q)
    val decoded = SharedQueueReducer.decodeQueue(encoded)
    assertEquals(2, decoded.size)
    assertEquals("dQw4w9WgXcQ", decoded[0].videoId)
    assertEquals("Song Two", decoded[1].title)

    val (next, remaining) = SharedQueueReducer.advance(decoded)
    assertNotNull(next)
    assertEquals("q1", next!!.id)
    assertEquals(1, remaining.size)

    val afterRemove = SharedQueueReducer.removeItem(remaining, "q2")
    assertTrue(afterRemove.isEmpty())
  }

  @Test
  fun normalizeSongTitle_stripsBracketsNoiseAndSeparators() {
    assertEquals(
      "kesariya",
      com.example.discovery.SongTitleDeduplicator.normalizeSongTitle(
        "Kesariya (Official Video) [4K HD] | Brahmastra - Arijit Singh",
      ),
    )
    assertEquals(
      "tum hi ho",
      com.example.discovery.SongTitleDeduplicator.normalizeSongTitle(
        "Tum Hi Ho {Bonus} - Slowed + Reverb | Lyrics Video",
      ),
    )
  }

  @Test
  fun filterCandidates_rejectsDuplicatesCurrentSongAndSpamClips() {
    val currentId = "cur12345678"
    val currentTitle = "Kesariya (Official Video) | Arijit Singh"
    val candidates = listOf(
      com.example.discovery.YouTubeVideoItem(videoId = currentId, title = currentTitle, durationText = "4:28"),
      com.example.discovery.YouTubeVideoItem(videoId = "dup11111111", title = "Kesariya Lyrics [Slowed + Reverb]", durationText = "4:45"),
      com.example.discovery.YouTubeVideoItem(videoId = "dup22222222", title = "Kesariya Full Audio HD - Reupload", durationText = "4:30"),
      com.example.discovery.YouTubeVideoItem(videoId = "sp111111111", title = "Best Romantic WhatsApp Status", durationText = "0:30"),
      com.example.discovery.YouTubeVideoItem(videoId = "sp222222222", title = "Short Clip", durationText = "0:25"),
      com.example.discovery.YouTubeVideoItem(videoId = "ok111111111", title = "Apna Bana Le (Official Video) | Bhediya", durationText = "4:21"),
      com.example.discovery.YouTubeVideoItem(videoId = "ok222222222", title = "Apna Bana Le - Lyrics Video", durationText = "4:20"),
      com.example.discovery.YouTubeVideoItem(videoId = "ok333333333", title = "Raataan Lambiyan (Full Video)", durationText = "3:50"),
    )
    val seenIds = LinkedHashSet<String>()
    val seenTitles = LinkedHashSet<String>()
    val filtered = com.example.discovery.SongTitleDeduplicator.filterCandidates(
      candidates = candidates,
      currentVideoId = currentId,
      currentTitle = currentTitle,
      seenVideoIds = seenIds,
      seenNormalizedTitles = seenTitles,
    )
    assertEquals(listOf("ok111111111", "ok333333333"), filtered.map { it.videoId })
  }
}
