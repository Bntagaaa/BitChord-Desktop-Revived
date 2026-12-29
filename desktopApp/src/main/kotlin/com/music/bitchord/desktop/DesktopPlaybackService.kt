package com.music.bitchord.desktop

import androidx.compose.runtime.mutableStateOf
import com.music.bitchord.data.connect.ConnectTrack
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import java.awt.EventQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-owned playback session, deliberately independent of the main Compose window.
 *
 * The main Window stays composed but may be hidden in the tray or while PiP is open.
 * This service still owns the audio engine independently of window visibility and
 * supports background transport whenever UI callbacks are temporarily unavailable.
 */
internal class DesktopPlaybackService(
    private val persistence: DesktopPersistence = DesktopPersistence(),
) {
    data class UiCallbacks(
        val onEnded: (Song) -> Unit,
        val onCrossfaded: (Song) -> Unit,
        val onPlay: () -> Unit,
        val onPause: () -> Unit,
        val onPlayPause: () -> Unit,
        val onNext: () -> Unit,
        val onPrevious: () -> Unit,
        val onSeek: (Long) -> Unit,
        val onShuffleChanged: (Boolean) -> Unit,
        val onLoopStatusChanged: (String) -> Unit,
        val onRateChanged: (Double) -> Unit,
        val onVolumeChanged: (Double) -> Unit,
        val onPartyAutoplay: () -> Unit = {},
        val onAutoplayChanged: ((Boolean) -> Unit)? = null,
        val onAutomixChanged: ((Boolean) -> Unit)? = null,
        val onLoadRemoteQueue: ((List<ConnectTrack>, Int, Long, Boolean, String?) -> Unit)? = null,
        val onUpdateRemoteUpcoming: ((List<ConnectTrack>) -> Unit)? = null,
        val onJumpToRemote: ((String, Int?, Long, Boolean) -> Unit)? = null,
        val onSwapRemoteVersion: ((ConnectTrack?, Boolean?) -> Unit)? = null,
        val onToggleLike: ((Song) -> Unit)? = null,
        val onJumpToQueueIndex: ((Int) -> Unit)? = null,
        val onRemoveFromQueue: ((Int) -> Unit)? = null,
        val onClearUpcoming: (() -> Unit)? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val selectedSong = mutableStateOf<Song?>(null)
    val liveQueue = mutableStateOf(DesktopQueue())
    val history = mutableStateOf<List<Song>>(emptyList())
    val likedIds = mutableStateOf<Set<String>>(emptySet())
    private val pendingActions = ArrayDeque<() -> Unit>()  // AWT event thread
    private var restored = false
    val position = PlaybackPosition()
    val pipPlayback = mutableStateOf(DesktopPlaybackState())
    val shuffleState = mutableStateOf(persistence.boolean("shuffle", false))
    val repeatState = mutableStateOf(persistence.string("repeat_mode", "OFF"))
    val autoplayState = mutableStateOf(persistence.boolean("autoplay", true))
    val automixState = mutableStateOf(persistence.boolean("automix", false))
    val automixUnavailableReason = mutableStateOf<String?>(null)
    val rateState = mutableStateOf(persistence.string("playback_speed", "1.0").toFloatOrNull() ?: 1f)
    val lyricsSession = DesktopLyricsSession()
    val lyricsSettings = mutableStateOf(
        DesktopLyricsRequest(
            song = null,
            durationMs = 0L,
            enabled = persistence.boolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, true),
            videoBeta = DesktopVideoBeta.enabled.value,
            prioritizeSyllables = persistence.boolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false),
            sources = persistence.lyricsEnabledSources(),
            order = persistence.lyricsSourceOrder(),
            only = null,
        ),
    )

    @Volatile private var activeUi: UiCallbacks? = null
    private val closed = AtomicBoolean(false)

    val engine = DesktopPlaybackEngine(
        onEnded = { song -> activeUi?.onEnded?.invoke(song) ?: afterEndedHeadless(song) },
        onCrossfaded = { song ->
            activeUi?.onCrossfaded?.invoke(song) ?: afterCrossfadeHeadless(song)
        },
    )

    private var personalQueueStash: DesktopQueue? = null
    private var personalPositionStash = 0L
    private var personalPlayingStash = false

    /** Listener-group clock/queue reconciliation is background work, not a screen effect. */
    val partySync = DesktopPartySync(
        scope = scope,
        engine = engine,
        playTrack = { shared, at ->
            val songs = DesktopQueue.adopt(liveQueue.value.songs, shared.map { it.toDesktopSong() })
            liveQueue.value = DesktopQueue(songs, at.coerceIn(songs.indices)).trimmed()
            liveQueue.value.current?.let { song ->
                selectedSong.value = song
                engine.load(song, playWhenReady = false)
            }
        },
        localQueue = { liveQueue.value.songs to liveQueue.value.index },
        applyPartyUpcoming = { upcoming ->
            liveQueue.value = liveQueue.value.withPartyUpcoming(upcoming.map { it.toDesktopSong() })
        },
        applyPartyAutoplay = { activeUi?.onPartyAutoplay?.invoke() },
        onEnteredParty = {
            if (personalQueueStash == null) {
                personalQueueStash = liveQueue.value
                personalPositionStash = engine.state.value.positionMs
                personalPlayingStash = engine.state.value.isPlaying
            }
        },
        onLeftParty = {
            personalQueueStash?.let { original ->
                liveQueue.value = original
                selectedSong.value = original.current
                original.current?.let { engine.load(it, personalPlayingStash, personalPositionStash) }
                persistQueue()
            }
            personalQueueStash = null
        },
    )

    private data class RestoredSession(
        val queue: DesktopQueue,
        val history: List<Song>,
        val likedIds: Set<String>,
    )

    private val restoration = scope.async(Dispatchers.Swing, start = CoroutineStart.LAZY) {
        val started = System.nanoTime()
        val restoredSession = try {
            withContext(Dispatchers.IO) {
                RestoredSession(
                    queue = DesktopQueue.restored(
                        persistence.queue(),
                        persistence.string("queue_index", "0").toIntOrNull() ?: 0,
                    ),
                    history = persistence.history(),
                    likedIds = persistence.likedIds(),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DesktopTrackLog.log("playback restoration failed: ${failure.javaClass.simpleName}")
            null
        }
        if (closed.get()) return@async
        restoredSession?.let { session ->
            liveQueue.value = session.queue
            history.value = session.history
            if (likedIds.value.isEmpty() && session.likedIds.isNotEmpty()) {
                likedIds.value = session.likedIds
            }
        }
        restored = true
        partySync.start()
        DesktopLinuxAudioWatcher.ensureStarted()
        DesktopStartupDiagnostics.record(
            DesktopStartupDiagnostics.Milestone.PLAYBACK_RESTORED,
            "Queue entries: ${liveQueue.value.songs.size}, history entries: ${history.value.size}",
            durationNanos = System.nanoTime() - started,
        )
        while (!closed.get() && pendingActions.isNotEmpty()) pendingActions.removeFirst().invoke()
    }

    fun startRestoring() { restoration.start() }

    suspend fun awaitRestored() { restoration.await() }

    /** UI queue mutations must see the real saved timeline before applying or persisting edits. */
    fun deferUntilRestored(action: () -> Unit): Boolean {
        if (closed.get()) return true
        if (restored) return false
        pendingActions.addLast(action)
        startRestoring()
        return true
    }

    /** Native media callbacks can arrive from D-Bus, SMTC or the Swing tray. */
    private fun transport(action: () -> Unit) {
        if (!EventQueue.isDispatchThread()) {
            EventQueue.invokeLater { transport(action) }
        } else if (!deferUntilRestored(action)) {
            action()
        }
    }

    fun attach(callbacks: UiCallbacks) { activeUi = callbacks }
    fun detach(callbacks: UiCallbacks) {
        if (activeUi === callbacks) activeUi = null
    }

    private fun persistQueue() {
        if (DesktopListenTogether.state.value.inParty) return
        persistence.saveQueue(liveQueue.value.songs, liveQueue.value.index)
    }

    private fun adopt(song: Song, playWhenReady: Boolean = true) {
        selectedSong.value = song
        history.value = (listOf(song) + history.value.filterNot { it.videoId == song.videoId }).take(50)
        persistQueue()
        persistence.saveHistory(history.value)
        engine.load(song, playWhenReady)
        scope.launch { DesktopScrobbling.updateNowPlaying(song) }
    }

    private fun afterEndedHeadless(endedSong: Song) {
        DesktopScrobbling.onPlaybackEnded(endedSong)
        if (DesktopSleepTimer.afterTrack.value) {
            DesktopSleepTimer.cancel()
            return
        }
        if (persistence.string("repeat_mode", "OFF") == "ONE") {
            liveQueue.value.current?.let(::adopt)
        } else {
            nextHeadless()
        }
    }

    private fun afterCrossfadeHeadless(song: Song) {
        DesktopScrobbling.onTrackHandoff()
        liveQueue.value = liveQueue.value.afterHandoffTo(song.videoId)
        selectedSong.value = song
        history.value = (listOf(song) + history.value.filterNot { it.videoId == song.videoId }).take(50)
        persistQueue()
        persistence.saveHistory(history.value)
        scope.launch { DesktopScrobbling.updateNowPlaying(song) }
        partySync.onLocalIntent()
    }

    private fun nextHeadless() {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val current = liveQueue.value
        when {
            current.hasNext -> {
                liveQueue.value = current.next()
                liveQueue.value.current?.let(::adopt)
            }
            persistence.string("repeat_mode", "OFF") == "ALL" && current.songs.isNotEmpty() -> {
                liveQueue.value = current.copy(index = 0)
                liveQueue.value.current?.let(::adopt)
            }
            // AutoPlay is a UI-level network queue-builder; do not run it without UI callbacks.
            // Existing queued songs continue, and the player never spontaneously stops mid-song.
        }
    }

    private fun previousHeadless() {
        if (DesktopListenTogether.state.value.controlsLocked) return
        if (engine.state.value.positionMs > 10_000L) {
            engine.seekTo(0L)
            return
        }
        val current = liveQueue.value
        if (current.hasPrevious) {
            liveQueue.value = current.previous()
            liveQueue.value.current?.let(::adopt)
        }
    }

    fun play() = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        if (PhoneConnectController.remote.value.active) return@transport PhoneConnectController.play()
        activeUi?.onPlay?.invoke() ?: playHeadless(toggle = false)
        DesktopConnectHost.onPlaybackChanged()
    }

    fun pause() = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        if (PhoneConnectController.remote.value.active) return@transport PhoneConnectController.pause()
        activeUi?.onPause?.invoke() ?: engine.pause()
        DesktopConnectHost.onPlaybackChanged()
    }

    fun togglePlayPause() = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        if (PhoneConnectController.remote.value.active) return@transport PhoneConnectController.togglePlayPause()
        activeUi?.onPlayPause?.invoke() ?: playHeadless(toggle = true)
    }

    private fun playHeadless(toggle: Boolean) {
        if (engine.state.value.song == null) {
            liveQueue.value.current?.let { adopt(it) }
        } else if (toggle) {
            engine.togglePlayPause()
        } else {
            engine.play()
        }
    }

    fun next() = transport {
        if (PhoneConnectController.remote.value.active) return@transport PhoneConnectController.next()
        activeUi?.onNext?.invoke() ?: nextHeadless()
    }
    fun previous() = transport {
        if (PhoneConnectController.remote.value.active) return@transport PhoneConnectController.previous()
        activeUi?.onPrevious?.invoke() ?: previousHeadless()
    }

    fun seek(positionMs: Long) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        if (PhoneConnectController.remote.value.active) return@transport PhoneConnectController.seek(positionMs)
        activeUi?.onSeek?.invoke(positionMs) ?: engine.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun shuffle(enabled: Boolean) = transport {
        val cb = activeUi
        if (cb != null) cb.onShuffleChanged(enabled)
        else {
            persistence.saveBoolean("shuffle", enabled)
            shuffleState.value = enabled
        }
        DesktopConnectHost.onPlaybackChanged()
    }

    fun setAutoplay(enabled: Boolean) = transport {
        val cb = activeUi?.onAutoplayChanged
        if (cb != null) cb(enabled)
        else {
            persistence.saveBoolean("autoplay", enabled)
            autoplayState.value = enabled
        }
        DesktopConnectHost.onPlaybackChanged()
    }

    fun setAutomix(enabled: Boolean) = transport {
        val cb = activeUi?.onAutomixChanged
        if (cb != null) cb(enabled)
        else {
            persistence.saveBoolean("automix", enabled)
            automixState.value = enabled
        }
        DesktopConnectHost.onPlaybackChanged()
    }

    fun loopStatus(status: String) {
        val cb = activeUi
        if (cb != null) cb.onLoopStatusChanged(status)
        else {
            repeatState.value = when (status) {
                "Track" -> "ONE"
                "Playlist" -> "ALL"
                else -> "OFF"
            }
            persistence.saveString("repeat_mode", repeatState.value)
        }
        DesktopConnectHost.onPlaybackChanged()
    }

    fun rate(value: Double) {
        val cb = activeUi
        if (cb != null) cb.onRateChanged(value)
        else {
            val rate = value.toFloat().coerceIn(0.25f, 3f)
            rateState.value = rate
            persistence.saveString("playback_speed", rate.toString())
            engine.setPlaybackSpeed(rate)
        }
    }

    fun volume(value: Double) = transport {
        val volume = value.toFloat().coerceIn(0f, 1f)
        DesktopPlayerHost.volumeLevel.value = volume
        val cb = activeUi
        if (cb != null) cb.onVolumeChanged(volume.toDouble())
        else {
            persistence.saveString("volume", volume.toString())
            engine.setVolume(volume)
        }
    }

    fun toggleLike(song: Song) = transport {
        val cb = activeUi?.onToggleLike
        if (cb != null) cb(song)
        else {
            val next = if (song.videoId in likedIds.value) {
                likedIds.value - song.videoId
            } else {
                likedIds.value + song.videoId
            }
            likedIds.value = next
            persistence.saveLikedIds(next)
        }
    }

    fun jumpToQueueIndex(index: Int) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onJumpToQueueIndex
        if (cb != null) cb(index)
        else {
            val current = liveQueue.value
            if (index !in current.songs.indices) return@transport
            liveQueue.value = current.jumpTo(index)
            liveQueue.value.current?.let(::adopt)
        }
    }

    fun removeFromQueue(index: Int) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onRemoveFromQueue
        if (cb != null) cb(index)
        else {
            val edited = liveQueue.value.removeAt(index)
            if (edited !== liveQueue.value) {
                liveQueue.value = edited
                persistQueue()
            }
        }
    }

    fun clearUpcoming() = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onClearUpcoming
        if (cb != null) cb()
        else {
            val current = liveQueue.value
            val trimmed = current.copy(songs = current.songs.take((current.index + 1).coerceAtLeast(0)))
            if (trimmed.songs.size != current.songs.size) {
                liveQueue.value = trimmed
                persistQueue()
            }
        }
    }

    /** Replaces the queue and starts playback at [index] / [positionMs] from a paired LAN remote. */
    fun loadRemoteQueue(
        tracks: List<ConnectTrack>,
        index: Int,
        positionMs: Long,
        play: Boolean,
        repeatMode: String?,
    ) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onLoadRemoteQueue
        if (cb != null) {
            cb(tracks, index, positionMs, play, repeatMode)
            DesktopConnectHost.onPlaybackChanged()
            return@transport
        }
        val songs = DesktopQueue.adopt(liveQueue.value.songs, tracks.map(ConnectTrack::toDesktopConnectSong))
        if (songs.isEmpty()) return@transport
        val safeIndex = index.coerceIn(songs.indices)
        liveQueue.value = DesktopQueue(songs, safeIndex).trimmed()
        repeatMode?.let { mode ->
            val normalized = when (mode.uppercase()) {
                "ONE" -> "ONE"
                "ALL" -> "ALL"
                else -> "OFF"
            }
            repeatState.value = normalized
            persistence.saveString("repeat_mode", normalized)
        }
        val target = liveQueue.value.current ?: return@transport
        selectedSong.value = target
        history.value = (listOf(target) + history.value.filterNot { it.videoId == target.videoId }).take(50)
        persistQueue()
        persistence.saveHistory(history.value)
        engine.load(target, playWhenReady = play, startAtMs = positionMs.coerceAtLeast(0L))
        DesktopConnectHost.onPlaybackChanged()
        scope.launch { DesktopScrobbling.updateNowPlaying(target) }
    }

    /** Updates upcoming tracks after the playing song from a paired LAN remote. */
    fun updateRemoteUpcoming(tracks: List<ConnectTrack>) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onUpdateRemoteUpcoming
        if (cb != null) {
            cb(tracks)
            return@transport
        }
        val updated = liveQueue.value.withPartyUpcoming(tracks.map(ConnectTrack::toDesktopConnectSong))
        if (updated !== liveQueue.value) {
            liveQueue.value = updated
            persistQueue()
        }
    }

    /** Jumps to an existing queue track requested by a paired LAN remote. */
    fun jumpToRemote(videoId: String, index: Int?, positionMs: Long, play: Boolean) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onJumpToRemote
        if (cb != null) {
            cb(videoId, index, positionMs, play)
            return@transport
        }
        val current = liveQueue.value
        val targetIndex = index?.takeIf { it in current.songs.indices && current.songs[it].videoId == videoId }
            ?: current.songs.indices.firstOrNull { current.songs[it].videoId == videoId }
            ?: return@transport
        liveQueue.value = current.copy(index = targetIndex)
        val song = liveQueue.value.current ?: return@transport
        selectedSong.value = song
        persistQueue()
        engine.load(song, playWhenReady = play, startAtMs = positionMs.coerceAtLeast(0L))
    }

    /** Switches the current track between audio and music video as requested by a paired LAN remote. */
    fun swapRemoteVersion(track: ConnectTrack?, isVideo: Boolean?) = transport {
        if (DesktopListenTogether.state.value.controlsLocked) return@transport
        val cb = activeUi?.onSwapRemoteVersion
        if (cb != null) {
            cb(track, isVideo)
            return@transport
        }
        val current = liveQueue.value
        val original = current.current ?: return@transport
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                if (track != null) {
                    track.toDesktopConnectSong()
                } else {
                    val wantVideo = isVideo ?: return@withContext null
                    if (original.isVideo == wantVideo) return@withContext null
                    runCatching {
                        if (wantVideo) YtMusicRepository.resolveVideo(original)
                        else YtMusicRepository.resolveAudio(original)
                    }.getOrNull()
                }
            } ?: return@launch
            if (resolved.videoId == original.videoId && resolved.isVideo == original.isVideo) return@launch
            val updated = liveQueue.value.withMediaVersion(original, resolved) ?: return@launch
            val replacement = updated.current ?: return@launch
            val changed = withContext(Dispatchers.IO) {
                engine.switchVersion(original.videoId, replacement)
            }
            if (!changed) return@launch
            withContext(Dispatchers.Swing) {
                if (replacement.isVideo) {
                    DesktopContentPreferences.markManualVideo(replacement)
                } else {
                    DesktopContentPreferences.clearManualVideo(replacement, original.videoId)
                }
                liveQueue.value = updated
                selectedSong.value = replacement
                history.value = history.value.map { if (it.videoId == original.videoId) replacement else it }.distinctBy { it.videoId }
                persistQueue()
                persistence.saveHistory(history.value)
                DesktopConnectHost.onQueueChanged()
                DesktopConnectHost.onPlaybackChanged()
            }
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        activeUi = null
        partySync.stop()
        scope.cancel()
        engine.shutdown()
    }
}
