package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The scrobbling arithmetic that is invisible when wrong.
 *
 * A listen submitted under the wrong artist, or at the wrong moment, still
 * looks like a working feature — it just quietly writes the wrong thing to
 * somebody's listening history. Ported alongside Android's `PrimaryArtist`.
 */
class DesktopScrobbleTest {

    @Test
    fun aJointCreditIsCutBackToTheFirstArtist() {
        assertEquals("Kendrick Lamar", "Kendrick Lamar, SZA".primaryArtist())
        assertEquals("Calvin Harris", "Calvin Harris & Dua Lipa".primaryArtist())
        assertEquals("Yoasobi", "Yoasobi ＆ Ikura".primaryArtist())
    }

    @Test
    fun aNameWithNoSeparatorIsLeftAlone() {
        // A slash is not a separator, which is what keeps "AC/DC" whole.
        assertEquals("AC/DC", "AC/DC".primaryArtist())
        assertEquals("Florence + The Machine", "Florence + The Machine".primaryArtist())
    }

    @Test
    fun aBandWhoseOwnNameHoldsASeparatorIsCutToo() {
        // The known cost of the heuristic, and Android's behaviour exactly: it
        // cannot tell a joint credit from a band that has an ampersand in its
        // name. Pinned rather than hidden, so a change here is a decision.
        assertEquals("Simon", "Simon & Garfunkel".primaryArtist())
        assertEquals("Earth", "Earth, Wind & Fire".primaryArtist())
    }

    @Test
    fun anEmptyLeadingCreditFallsBackToTheWholeName() {
        assertEquals(", SZA", ", SZA".primaryArtist())
    }

    @Test
    fun theDefaultsAreAndroidsOwn() {
        assertEquals(30, DesktopScrobbleSettings.DEFAULT_MIN_DURATION)
        assertEquals(0.5f, DesktopScrobbleSettings.DEFAULT_DELAY_PERCENT)
        assertEquals(180, DesktopScrobbleSettings.DEFAULT_DELAY_SECONDS)
    }

    @Test
    fun aFinishedListenIsStampedAtItsStart() {
        val song = Song(
            videoId = "v",
            title = "Track",
            artist = "Artist",
            thumbnailUrl = null,
            durationText = "3:24",
        )
        val start = System.currentTimeMillis() - 200_000L
        val end = start + 204_000L
        val payload = DesktopScrobbling.listenBrainzPayload(song, "single", start, end, 204_000L, "Artist")
        assertEquals("single", payload["listen_type"]!!.jsonPrimitive.content)
        val listen = payload["payload"]!!.jsonArray[0].jsonObject
        assertEquals(start / 1_000L, listen["listened_at"]!!.jsonPrimitive.content.toLong())
        val info = listen["track_metadata"]!!.jsonObject["additional_info"]!!.jsonObject
        assertEquals(start, info["start_ms"]!!.jsonPrimitive.content.toLong())
        assertEquals(end, info["end_ms"]!!.jsonPrimitive.content.toLong())
        assertEquals(204_000L, info["duration_ms"]!!.jsonPrimitive.content.toLong())
        assertEquals("Track", listen["track_metadata"]!!.jsonObject["track_name"]!!.jsonPrimitive.content)
    }

    @Test
    fun playingNowHasNoListenedAt() {
        val song = Song(
            videoId = "v",
            title = "Track",
            artist = "Artist",
            thumbnailUrl = null,
            durationText = "3:24",
        )
        val payload = DesktopScrobbling.listenBrainzPayload(song, "playing_now", 0L, 0L, 204_000L, "Artist")
        val listen = payload["payload"]!!.jsonArray[0].jsonObject
        assertNull(listen["listened_at"])
        val info = listen["track_metadata"]!!.jsonObject["additional_info"]!!.jsonObject
        assertEquals(0L, info["position_ms"]!!.jsonPrimitive.content.toLong())
        assertEquals(204_000L, info["duration_ms"]!!.jsonPrimitive.content.toLong())
    }
}
