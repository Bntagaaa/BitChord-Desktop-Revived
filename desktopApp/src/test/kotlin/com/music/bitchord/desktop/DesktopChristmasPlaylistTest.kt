package com.music.bitchord.desktop

import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID
import java.util.prefs.Preferences

class DesktopChristmasPlaylistTest {

    private val prefs = Preferences.userRoot().node("com.music.bitchord.desktop.test.${UUID.randomUUID()}")
    private val persistence = DesktopPersistence(prefs)

    @After
    fun tearDown() {
        runCatching { prefs.removeNode() }
    }

    private fun song(
        videoId: String,
        sourceId: String? = null,
        tier: QueueTier = QueueTier.CONTEXT,
    ) = Song(
        videoId = videoId,
        title = "Track $videoId",
        artist = "Artist",
        thumbnailUrl = null,
        playbackSourceId = sourceId,
        queueTier = tier,
    )

    @Test
    fun `rotateAfterLastPlayed handles null, middle, last, and missing tracks`() {
        val tracks = listOf(song("a"), song("b"), song("c"), song("d"))

        assertEquals(listOf("a", "b", "c", "d"), DesktopChristmasProgress.rotateAfterLastPlayed(tracks, null).map { it.videoId })
        assertEquals(listOf("c", "d", "a", "b"), DesktopChristmasProgress.rotateAfterLastPlayed(tracks, "b").map { it.videoId })
        assertEquals(listOf("a", "b", "c", "d"), DesktopChristmasProgress.rotateAfterLastPlayed(tracks, "d").map { it.videoId })
        assertEquals(listOf("a", "b", "c", "d"), DesktopChristmasProgress.rotateAfterLastPlayed(tracks, "missing").map { it.videoId })
    }

    @Test
    fun `onTrackBecameCurrent persists only CONTEXT tracks from ordered playlists`() {
        val orderedId = DesktopChristmasProgress.PLAYLISTS.first { !it.shuffle }.browseId
        val shuffledId = DesktopChristmasProgress.PLAYLISTS.first { it.shuffle }.browseId

        DesktopChristmasProgress.onTrackBecameCurrent(persistence, song("v1", sourceId = orderedId, tier = QueueTier.USER_QUEUE))
        DesktopChristmasProgress.onTrackBecameCurrent(persistence, song("v2", sourceId = orderedId, tier = QueueTier.AUTOPLAY))
        DesktopChristmasProgress.onTrackBecameCurrent(persistence, song("v3", sourceId = shuffledId, tier = QueueTier.CONTEXT))
        DesktopChristmasProgress.onTrackBecameCurrent(persistence, song("", sourceId = orderedId, tier = QueueTier.CONTEXT))
        assertNull(DesktopChristmasProgress.lastPlayed(persistence, orderedId))
        assertNull(DesktopChristmasProgress.lastPlayed(persistence, shuffledId))

        DesktopChristmasProgress.onTrackBecameCurrent(persistence, song("v4", sourceId = orderedId, tier = QueueTier.CONTEXT))
        assertEquals("v4", DesktopChristmasProgress.lastPlayed(persistence, orderedId))
    }
}
