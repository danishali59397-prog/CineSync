package com.example

import com.example.flagship.DoodleStickerCodec
import com.example.flagship.MovieRatingCodec
import com.example.flagship.QuickPollCodec
import com.example.flagship.RecentSearchesReducer
import com.example.flagship.SyncPulseCodec
import com.example.flagship.TagSceneCodec
import com.example.flagship.UserMoodCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch2FlagshipUnitTest {

  @Test
  fun recentSearchesReducer_deduplicatesCapsAtEightAndRoundTrips() {
    var list = emptyList<String>()
    for (i in 1..10) {
      list = RecentSearchesReducer.addSearch(list, "query $i")
    }
    assertEquals(8, list.size)
    assertEquals("query 10", list.first())
    assertEquals("query 3", list.last())

    // Case-insensitive dedup moves existing item to front
    list = RecentSearchesReducer.addSearch(list, "QUERY 5")
    assertEquals(8, list.size)
    assertEquals("QUERY 5", list.first())

    val encoded = RecentSearchesReducer.encode(list)
    val decoded = RecentSearchesReducer.decode(encoded)
    assertEquals(list, decoded)

    val removed = RecentSearchesReducer.removeSearch(decoded, "query 5")
    assertEquals(7, removed.size)
  }

  @Test
  fun batch2MqttCodecs_roundTripCleanly() {
    val doodleEnc = DoodleStickerCodec.encode("u1", "iVBORw0KGgo=")
    assertEquals("u1" to "iVBORw0KGgo=", DoodleStickerCodec.decode(doodleEnc))

    val moodEnc = UserMoodCodec.encode("u2", "SNACKING")
    assertEquals("u2" to "SNACKING", UserMoodCodec.decode(moodEnc))

    val tagEnc = TagSceneCodec.encode(404_000L, "Plot Twist")
    val tagDec = TagSceneCodec.decode(tagEnc)
    assertNotNull(tagDec)
    assertEquals(404_000L, tagDec!!.positionMs)
    assertEquals("Plot Twist", tagDec.label)

    val pulseEnc = SyncPulseCodec.encode("u1", 123_456L)
    assertEquals("u1" to 123_456L, SyncPulseCodec.decode(pulseEnc))

    val ratingEnc = MovieRatingCodec.encode("u2", 5)
    assertEquals(MovieRatingCodec.Rating("u2", 5), MovieRatingCodec.decode(ratingEnc))

    val poll = QuickPollCodec.Poll("p1", "Next movie?", "Sci-Fi", "Comedy")
    val pollEnc = QuickPollCodec.encode(poll)
    assertEquals(poll, QuickPollCodec.decode(pollEnc))

    assertTrue(DoodleStickerCodec.decode("OTHER|u1|abc") == null)
  }
}
