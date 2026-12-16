package com.music.bitchord.playback.connect

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.applyRemoteDurationToTimeline
import com.music.bitchord.playback.cast.CastSink
import com.music.bitchord.playback.cast.RemoteSpeaker
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.isLocalOnlySong
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.toAndroidSong
import com.music.bitchord.playback.connect.DesktopConnectPlayback.Companion.toConnectTrack
import com.music.bitchord.playback.notifyRemoteDurationChange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class DesktopConnectPlaybackTest {

    @Test
    fun queueLoadKeepsPlayIntentWhileReceiverBuffers() {
        val intent = RemotePlayIntent()
        intent.wanted = true
        intent.update(playing = false, buffering = true)
        assertTrue(intent.wanted)
        assertTrue(intent.isPlaying(active = true))
        assertFalse(intent.isPlaying(active = false))
        intent.update(playing = false, buffering = false)
        assertFalse(intent.isPlaying(active = true))
    }

    @Test
    fun localResumeRequiresFlushedPauseAndClosedSocket() = kotlinx.coroutines.runBlocking {
        val events = mutableListOf<String>()
        suspend fun transfer(receipt: Boolean) {
            val confirmed = com.music.bitchord.data.connect.confirmHandoff(
                pauseAndFlush = {
                    events += "pause"
                    check(receipt)
                    events += "flushed"
                },
                close = { events += "closed" },
            )
            if (confirmed) events += "local play"
        }
        transfer(false)
        transfer(true)
        assertEquals(listOf("pause", "pause", "flushed", "closed", "local play"), events)
    }

    @Test
    fun trackConversionRoundTripsMetadata() {
        val song = Song(
            videoId = "dQw4w9WgXcQ",
            title = "Never Gonna Give You Up",
            artist = "Rick Astley",
            albumName = "Whenever You Need Somebody",
            thumbnailUrl = "https://example.com/art.jpg",
            durationText = "3:33",
            isVideo = true,
            queueTier = QueueTier.AUTOPLAY,
        )
        val wire = song.toConnectTrack()
        assertEquals("dQw4w9WgXcQ", wire.videoId)
        assertEquals(213_000L, wire.durationMs)
        assertTrue(wire.isVideo)
        assertTrue(wire.fromAutoplay)

        val restored = wire.toAndroidSong()
        assertEquals(song.videoId, restored.videoId)
        assertEquals(song.title, restored.title)
        assertEquals(song.artist, restored.artist)
        assertEquals("3:33", restored.durationText)
        assertEquals(QueueTier.AUTOPLAY, restored.queueTier)
    }

    @Test
    fun localOnlySongsAreDetected() {
        val localFile = Song(
            videoId = "local:1234",
            title = "Voice Memo",
            artist = "Unknown",
            thumbnailUrl = null,
            localUri = "content://media/external/audio/media/1234",
        )
        val downloadedYoutube = Song(
            videoId = "dQw4w9WgXcQ",
            title = "Downloaded Song",
            artist = "Artist",
            thumbnailUrl = null,
            localPath = "/data/downloads/dQw4w9WgXcQ.m4a",
        )
        assertTrue(isLocalOnlySong(localFile))
        assertFalse(isLocalOnlySong(downloadedYoutube))
    }

    @Test
    fun repeatModeMapsToWireProtocol() {
        assertEquals(ConnectProtocol.REPEAT_OFF, DesktopConnectPlayback.toWireRepeat(Player.REPEAT_MODE_OFF))
        assertEquals(ConnectProtocol.REPEAT_ONE, DesktopConnectPlayback.toWireRepeat(Player.REPEAT_MODE_ONE))
        assertEquals(ConnectProtocol.REPEAT_ALL, DesktopConnectPlayback.toWireRepeat(Player.REPEAT_MODE_ALL))
    }

    @Test
    fun remoteDurationTimelineExposesActiveSpeakerDuration() {
        val raw = UnsetDurationTimeline(count = 2)
        val speaker = FakeRemoteSpeaker(active = true, durationMs = 213_000L)

        val wrapped = applyRemoteDurationToTimeline(
            timeline = raw,
            cast = speaker,
            currentMediaItemIndex = 1,
            currentPeriodIndex = 1,
        )

        val currentWindow = wrapped.getWindow(1, Timeline.Window())
        assertEquals(213_000L, currentWindow.durationMs)
        val currentPeriod = wrapped.getPeriod(1, Timeline.Period())
        assertEquals(Util.msToUs(213_000L), currentPeriod.durationUs)

        // Other windows/periods stay untouched.
        assertEquals(C.TIME_UNSET, wrapped.getWindow(0, Timeline.Window()).durationMs)
        assertEquals(C.TIME_UNSET, wrapped.getPeriod(0, Timeline.Period()).durationUs)

        // Inactive speaker or unset duration leaves timeline unchanged.
        speaker.active = false
        val inactive = applyRemoteDurationToTimeline(raw, speaker, 1, 1)
        assertEquals(C.TIME_UNSET, inactive.getWindow(1, Timeline.Window()).durationMs)

        speaker.active = true
        speaker.durationMs = C.TIME_UNSET
        val unset = applyRemoteDurationToTimeline(raw, speaker, 1, 1)
        assertEquals(C.TIME_UNSET, unset.getWindow(1, Timeline.Window()).durationMs)
    }

    @Test
    fun remoteDurationChangeEmitsTimelineChangedEvent() {
        val raw = UnsetDurationTimeline(count = 1)
        val speaker = FakeRemoteSpeaker(active = true, durationMs = 213_000L)
        val timelineEvents = mutableListOf<Pair<Long, Int>>()
        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                timelineEvents += timeline.getWindow(0, Timeline.Window()).durationMs to reason
            }
        }

        // First duration update from C.TIME_UNSET -> 213_000L triggers EVENT_TIMELINE_CHANGED.
        val flags1 = mutableListOf<Int>()
        var reported = notifyRemoteDurationChange(
            previousDurationMs = C.TIME_UNSET,
            currentDurationMs = speaker.durationMs,
            addEventFlag = { flags1 += it },
            timelineProvider = { applyRemoteDurationToTimeline(raw, speaker, 0, 0) },
            listeners = listOf(listener),
        )
        assertEquals(213_000L, reported)
        assertTrue(Player.EVENT_TIMELINE_CHANGED in flags1)
        assertEquals(listOf(213_000L to Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE), timelineEvents)

        // Same duration again does not emit a duplicate event.
        val flags2 = mutableListOf<Int>()
        reported = notifyRemoteDurationChange(
            previousDurationMs = reported,
            currentDurationMs = speaker.durationMs,
            addEventFlag = { flags2 += it },
            timelineProvider = { applyRemoteDurationToTimeline(raw, speaker, 0, 0) },
            listeners = listOf(listener),
        )
        assertEquals(213_000L, reported)
        assertFalse(Player.EVENT_TIMELINE_CHANGED in flags2)
        assertEquals(1, timelineEvents.size)

        // Switching to a track with a new duration emits EVENT_TIMELINE_CHANGED again.
        speaker.durationMs = 185_000L
        val flags3 = mutableListOf<Int>()
        reported = notifyRemoteDurationChange(
            previousDurationMs = reported,
            currentDurationMs = speaker.durationMs,
            addEventFlag = { flags3 += it },
            timelineProvider = { applyRemoteDurationToTimeline(raw, speaker, 0, 0) },
            listeners = listOf(listener),
        )
        assertEquals(185_000L, reported)
        assertTrue(Player.EVENT_TIMELINE_CHANGED in flags3)
        assertEquals(2, timelineEvents.size)
        assertEquals(185_000L to Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE, timelineEvents.last())
    }

    @Test
    fun onWelcomeMainSendsClaimOutputWhenControlsPeerAndNoQueueLoad() {
        val sentFrames = mutableListOf<ConnectClientFrame>()
        val playback = DesktopConnectPlayback(
            scope = CoroutineScope(Dispatchers.Unconfined),
            localPlayer = { null },
            onChanged = {},
            say = {},
        ).apply {
            controlSenderOverride = { sentFrames += it }
        }
        val device = SavedDesktopDevice(
            deviceId = "pc-1",
            name = "My PC",
            host = "192.168.1.10",
            port = ConnectProtocol.DEFAULT_PORT,
            token = "tok",
        )
        val frame = ConnectServerFrame(
            type = ConnectProtocol.FRAME_WELCOME,
            deviceId = device.deviceId,
            deviceName = device.name,
            controlsPeer = true,
            state = ConnectPlaybackState(
                seq = 1L,
                track = ConnectTrack(videoId = "vid1", title = "Track", artist = "Artist", durationMs = 213_000L),
                isPlaying = false,
                positionMs = 12_000L,
                durationMs = 213_000L,
            ),
        )

        playback.onWelcomeMain(device, frame)

        assertEquals(listOf(ConnectProtocol.ACTION_CLAIM_OUTPUT), sentFrames.map { it.action })
        assertFalse(sentFrames.any { it.action == ConnectProtocol.ACTION_LOAD_QUEUE })
        assertEquals(213_000L, playback.durationMs)
    }

    @Test
    fun onWelcomeMainSkipsClaimOutputWhenControlsPeerIsFalse() {
        val sentFrames = mutableListOf<ConnectClientFrame>()
        val playback = DesktopConnectPlayback(
            scope = CoroutineScope(Dispatchers.Unconfined),
            localPlayer = { null },
            onChanged = {},
            say = {},
        ).apply {
            controlSenderOverride = { sentFrames += it }
        }
        val device = SavedDesktopDevice(
            deviceId = "pc-2",
            name = "My PC",
            host = "192.168.1.11",
            port = ConnectProtocol.DEFAULT_PORT,
            token = "tok",
        )
        val frame = ConnectServerFrame(
            type = ConnectProtocol.FRAME_WELCOME,
            deviceId = device.deviceId,
            deviceName = device.name,
            controlsPeer = false,
            state = ConnectPlaybackState(
                seq = 1L,
                track = ConnectTrack(videoId = "vid2", title = "Track 2", artist = "Artist", durationMs = 180_000L),
                isPlaying = false,
            ),
        )

        playback.onWelcomeMain(device, frame)

        assertTrue(sentFrames.isEmpty())
    }

    private class UnsetDurationTimeline(private val count: Int) : Timeline() {
        override fun getWindowCount(): Int = count
        override fun getPeriodCount(): Int = count

        override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window =
            window.set(
                windowIndex,
                MediaItem.Builder().setMediaId("track-$windowIndex").build(),
                null,
                C.TIME_UNSET,
                C.TIME_UNSET,
                C.TIME_UNSET,
                false,
                false,
                null,
                0L,
                C.TIME_UNSET,
                windowIndex,
                windowIndex,
                0L,
            )

        override fun getPeriod(periodIndex: Int, period: Period, setIds: Boolean): Period =
            period.set(periodIndex, periodIndex, periodIndex, C.TIME_UNSET, 0L)

        override fun getIndexOfPeriod(uid: Any): Int = (uid as? Int) ?: C.INDEX_UNSET
        override fun getUidOfPeriod(periodIndex: Int): Any = periodIndex
    }

    private class FakeRemoteSpeaker(
        override var active: Boolean,
        override var durationMs: Long,
    ) : RemoteSpeaker {
        override var sink: CastSink? = null
        override val playWhenReady: Boolean = false
        override val isPlaying: Boolean = false
        override val playbackState: Int = Player.STATE_READY
        override val positionMs: Long = 0L
        override val deviceVolume: Int = 50
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setVolume(fraction: Float) = Unit
        override fun onLocalTransition(item: MediaItem?, reason: Int) = Unit
        override fun onLocalQueueChanged() = Unit
        override fun onLocalRepeatChanged(repeatMode: Int) = Unit
        override fun onLocalStartedPlaying(player: Player) = Unit
    }
}

