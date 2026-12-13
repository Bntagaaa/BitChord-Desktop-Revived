package com.music.bitchord.desktop

import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopMusicOnlyTest {
    private val addonA = DesktopSourceConfig(
        id = "addon-a",
        kind = DesktopSourceKind.ADDON,
        label = "Addon A",
        baseUrl = "https://addon-a.example",
    )
    private val addonB = DesktopSourceConfig(
        id = "addon-b",
        kind = DesktopSourceKind.ADDON,
        label = "Addon B",
        baseUrl = "https://addon-b.example",
    )

    private fun song(id: String, title: String, artist: String, duration: String, isVideo: Boolean = false) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = duration,
        isVideo = isVideo,
    )

    @Test
    fun addonAudioLookupAcceptsLongerVideoRuntimeAndIgnoresVideoCandidates() = runBlocking {
        val target = TrackMatcher.Target(
            title = "Echolalia",
            artist = "Yves Tumor",
            durationSec = 420,
            isVideo = true,
        )
        val videoCandidate = song("addon-video", "Echolalia", "Yves Tumor", "4:00", isVideo = true)
        val audioCandidate = song("addon-audio", "Echolalia", "Yves Tumor", "4:00", isVideo = false)

        val picked = DesktopSourceRegistry.audioTrackAcross(listOf(addonA), target) { _, _ ->
            listOf(videoCandidate, audioCandidate)
        }
        assertEquals(audioCandidate, picked)
    }

    @Test
    fun addonAudioLookupWaitsForSecondAddonWhenFirstHasNoMatch() = runBlocking {
        val target = TrackMatcher.Target(title = "Track", artist = "Artist", durationSec = 180, isVideo = true)
        val audio = song("holder", "Track", "Artist", "3:00")

        val picked = DesktopSourceRegistry.audioTrackAcross(listOf(addonA, addonB), target) { cfg, _ ->
            if (cfg.id == addonA.id) emptyList()
            else {
                delay(25)
                listOf(audio)
            }
        }
        assertEquals(audio, picked)
    }

    @Test
    fun resolveAudioTrackForVideoPrefersFastAddonAndRemembersMatch() = runBlocking {
        val video = song("vid-1", "Track", "Artist", "4:10", isVideo = true)
        val addonAudio = song("addon-1", "Track", "Artist", "3:50")
        val ytAudio = song("yt-1", "Track", "Artist", "3:50")
        var remembered: Pair<String, Song>? = null

        val chosen = resolveAudioTrackForVideo(
            video = video,
            hasAddons = true,
            addonLookup = {
                delay(30)
                addonAudio
            },
            youtubeLookup = { ytAudio },
            rememberAddonMatch = { id, s -> remembered = id to s },
            cachedAudio = { null },
        )

        assertEquals(addonAudio, chosen)
        assertEquals("vid-1" to addonAudio, remembered)
    }

    @Test
    fun resolveAudioTrackForVideoFallsBackToYoutubeWhenAddonTooSlow() = runBlocking {
        val video = song("vid-2", "Track", "Artist", "4:10", isVideo = true)
        val addonAudio = song("addon-2", "Track", "Artist", "3:50")
        val ytAudio = song("yt-2", "Track", "Artist", "3:50")
        var remembered = false

        val chosen = resolveAudioTrackForVideo(
            video = video,
            hasAddons = true,
            addonLookup = {
                delay(ADDON_MUSIC_ONLY_PREFERENCE_WINDOW_MS + 250L)
                addonAudio
            },
            youtubeLookup = { ytAudio },
            rememberAddonMatch = { _, _ -> remembered = true },
            cachedAudio = { null },
        )

        assertEquals(ytAudio, chosen)
        assertEquals(false, remembered)
    }

    @Test
    fun resolveAudioTrackForVideoReturnsNullWhenNeitherMatches() = runBlocking {
        val video = song("vid-3", "Track", "Artist", "4:10", isVideo = true)
        val chosen = resolveAudioTrackForVideo(
            video = video,
            hasAddons = true,
            addonLookup = { null },
            youtubeLookup = { null },
            rememberAddonMatch = { _, _ -> },
            cachedAudio = { null },
        )
        assertNull(chosen)
    }

    @Test
    fun asMusicOnlyOfPreservesVideoMetadataOnBareAddonRow() {
        val video = song("vid-4", "Track", "Artist", "4:00", isVideo = true).copy(
            thumbnailUrl = "video-art",
            artistId = "artist-id",
            artists = listOf(ArtistRef("Artist", "artist-id")),
            albumId = "album-id",
            albumName = "Album",
            isExplicit = true,
            setVideoId = "set-video",
            feedbackToken = "feedback",
            queueTier = QueueTier.USER_QUEUE,
            queueEntryId = "qe-1",
            radioName = "Radio",
            playbackSource = "Album",
            playbackSourceType = PlaybackSourceType.BROWSE,
            playbackSourceId = "PL1",
        )
        val bareAudio = Song(videoId = "addon-4", title = "Track", artist = "Artist", thumbnailUrl = null)
        val converted = bareAudio.asMusicOnlyOf(video)

        assertEquals("video-art", converted.thumbnailUrl)
        assertEquals("4:00", converted.durationText)
        assertEquals("artist-id", converted.artistId)
        assertEquals(video.artists, converted.artists)
        assertEquals("album-id", converted.albumId)
        assertEquals("Album", converted.albumName)
        assertEquals(true, converted.isExplicit)
        assertEquals("set-video", converted.setVideoId)
        assertEquals("feedback", converted.feedbackToken)
        assertEquals("qe-1", converted.queueEntryId)
        assertEquals("PL1", converted.playbackSourceId)
    }
}
