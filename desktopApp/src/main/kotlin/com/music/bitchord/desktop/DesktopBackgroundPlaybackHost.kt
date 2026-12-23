package com.music.bitchord.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import bitchord.desktopapp.generated.resources.Res
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import kotlin.system.exitProcess

/**
 * A composition owned by application{}, OUTSIDE the main Window.
 *
 * Tray, PiP and platform media controls remain independent of whether the main
 * Window is visible. Its Compose UI now remains mounted while hidden; process-owned
 * callbacks must still not depend on a specific page or window lifetime.
 */
@Composable
internal fun DesktopBackgroundPlaybackHost(
    service: DesktopPlaybackService,
    pipHost: DesktopPipHost,
) {
    val playbackPresentation = remember(service.engine) { service.engine.state.presentationStates() }
    val playback by playbackPresentation.collectAsState(initial = service.engine.state.value)
    val trayEnabled by DesktopWindowVisibility.trayEnabled.collectAsState()
    val icon by DesktopAppIconSettings.selected.collectAsState()
    val shuffle by service.shuffleState
    val repeatMode by service.repeatState
    val rate by service.rateState

    val tray = remember(service) {
        DesktopStatusNotifierController(
            onActivate = DesktopWindowVisibility::show,
            onPlayPause = service::togglePlayPause,
        )
    }
    DisposableEffect(tray, trayEnabled) {
        if (trayEnabled) tray.start()
        onDispose { tray.stop() }
    }
    LaunchedEffect(tray, icon, trayEnabled) {
        if (!trayEnabled) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching { Res.readBytes(icon.svgPath) }.onSuccess(tray::setIcon)
        }
    }

    val mpris = remember(service) {
        DesktopMprisController(
            onRaise = DesktopWindowVisibility::raise,
            onPlay = service::play,
            onPause = service::pause,
            onPlayPause = service::togglePlayPause,
            onNext = service::next,
            onPrevious = service::previous,
            onShuffleChanged = service::shuffle,
            onLoopStatusChanged = service::loopStatus,
            onRateChanged = service::rate,
            onVolumeChanged = service::volume,
            onSeek = service::seek,
        )
    }
    DisposableEffect(mpris) {
        mpris.start()
        onDispose { mpris.stop() }
    }
    DisposableEffect(service) {
        DesktopConnectHost.attach(service)
        onDispose { DesktopConnectHost.detach(service) }
    }

    // Preserve the player's clock, metadata and lyrics while the main UI is hidden.
    LaunchedEffect(service) {
        service.engine.state.collect { state ->
            service.pipPlayback.value = state
            if (!PhoneConnectController.remote.value.active) {
                service.position.report(
                    positionMs = state.positionMs,
                    sampledAtNanos = state.positionSampledAtNanos,
                    isPlaying = state.isPlaying,
                    seekIdentity = state.seeks,
                    advancing = !state.awaitingAudio,
                )
                DesktopPlayerHost.videoClock.value = state
            }
        }
    }
    // Keep Desktop's music-video decoder clocked to Phone playback while Cross Control is active.
    LaunchedEffect(service) {
        var remoteSeeks = 0
        var lastRemoteTrackId: String? = null
        var lastRemotePosMs = 0L
        var lastRemoteAtNanos = 0L
        var lastRemotePlaying = false
        var wasRemoteActive = false
        PhoneConnectController.remote.collect { remote ->
            if (remote.active) {
                val nowMs = System.currentTimeMillis()
                val nowNanos = System.nanoTime()
                val estPos = remote.estimatedPositionMs(nowMs)
                val expectedPos = if (wasRemoteActive && lastRemotePlaying && lastRemoteAtNanos > 0L) {
                    lastRemotePosMs + ((nowNanos - lastRemoteAtNanos) / 1_000_000L)
                } else {
                    lastRemotePosMs
                }
                if (!wasRemoteActive ||
                    remote.track?.videoId != lastRemoteTrackId ||
                    kotlin.math.abs(estPos - expectedPos) > 1_500L
                ) {
                    remoteSeeks++
                }
                DesktopPlayerHost.videoClock.value = remote.toVideoClockState(remoteSeeks, nowMs, nowNanos)
                wasRemoteActive = true
                lastRemoteTrackId = remote.track?.videoId
                lastRemotePosMs = estPos
                lastRemoteAtNanos = nowNanos
                lastRemotePlaying = remote.isPlaying && !remote.isLoading && !remote.buffering
            } else if (wasRemoteActive) {
                DesktopPlayerHost.videoClock.value = service.engine.state.value
                wasRemoteActive = false
                lastRemoteTrackId = null
                lastRemoteAtNanos = 0L
                lastRemotePlaying = false
            }
        }
    }
    LaunchedEffect(service) {
        service.lyricsSession.follow(
            snapshotFlow {
                val settings = service.lyricsSettings.value
                val song = service.selectedSong.value
                val state = service.pipPlayback.value
                settings.copy(
                    song = song,
                    durationMs = state.durationMs.takeIf { state.song?.videoId == song?.videoId } ?: 0L,
                    videoBeta = DesktopVideoBeta.enabled.value,
                )
            },
            currentTrack = { service.selectedSong.value?.videoId },
            onLoaded = { id, result -> service.engine.setLoopLyrics(id, result.lines) },
        )
    }
    LaunchedEffect(service) {
        while (isActive) {
            delay(1_000L)
            if (DesktopSleepTimer.isExpired()) {
                DesktopSleepTimer.cancel()
                service.engine.pause()
            }
        }
    }
    LaunchedEffect(
        playback.song?.videoId, playback.isPlaying, playback.isLoading, playback.awaitingAudio,
        playback.durationMs, playback.seeks, playback.volume, playback.error,
        shuffle, repeatMode, rate, DesktopPlayerHost.volumeLevel.collectAsState().value,
    ) {
        mpris.update(
            playback = service.engine.state.value,
            shuffle = shuffle,
            loopStatus = when (repeatMode) {
                "ONE" -> "Track"
                "ALL" -> "Playlist"
                else -> "None"
            },
            rate = rate.toDouble(),
        )
        DesktopConnectHost.onPlaybackChanged()
    }
    val liveQueue by service.liveQueue
    LaunchedEffect(liveQueue) {
        DesktopConnectHost.onQueueChanged()
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying, playback.durationMs) {
        val state = service.engine.state.value
        DesktopScrobbling.onPlaybackStateChanged(state)
        DesktopWindowsMedia.publish(state)
    }
    val listenTogetherState by DesktopListenTogether.state.collectAsState()
    val selectedSong by service.selectedSong
    LaunchedEffect(
        selectedSong?.videoId,
        playback.song?.videoId,
        playback.isPlaying,
        liveQueue,
        listenTogetherState.controlsLocked,
    ) {
        val song = selectedSong ?: playback.song
        val hasTrack = song != null
        val controlsLocked = listenTogetherState.controlsLocked
        DesktopWindowsTaskbarControls.publish(
            isPlaying = playback.isPlaying,
            canPrevious = liveQueue.hasPrevious && !controlsLocked,
            canPlayPause = hasTrack && !controlsLocked,
            canNext = hasTrack && !controlsLocked,
        )
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying) {
        val title = service.selectedSong.value?.let { "${it.title} — ${it.artist}" }
            ?: playback.song?.let { "${it.title} — ${it.artist}" }
        tray.update(title, playback.isPlaying)
        DesktopTrayMenu.publish(title, playback.isPlaying)
    }

    // Start Windows SMTC on IO so DLL loading and WinRT pump startup never block the EDT.
    LaunchedEffect(service) {
        withContext(Dispatchers.IO) {
            DesktopWindowsMedia.start(
                DesktopWindowsMedia.Controller(
                    onPlay = service::play,
                    onPause = service::pause,
                    onNext = service::next,
                    onPrevious = service::previous,
                    onStop = service::pause,
                ),
            )
        }
    }

    DisposableEffect(service, pipHost) {
        val session = DesktopPipSession(
            presentation = {
                val state = service.pipPlayback.value
                val lyrics = service.lyricsSession.state
                val song = service.selectedSong.value ?: state.song
                val queue = service.liveQueue.value
                DesktopPipState(
                    song = song,
                    playing = state.isPlaying,
                    loading = state.isLoading,
                    buffering = state.awaitingAudio,
                    durationMs = state.durationMs,
                    previous = queue.hasPrevious,
                    next = song != null,
                    controlsLocked = DesktopListenTogether.state.value.controlsLocked,
                    lyricsTrack = lyrics.trackId,
                    lyrics = lyrics.result?.lines,
                    lyricsLoading = lyrics.loading,
                    lyricsError = lyrics.error,
                    shuffle = service.shuffleState.value,
                    repeatMode = service.repeatState.value,
                    autoplay = service.autoplayState.value,
                    automix = service.automixState.value,
                    volume = DesktopPlayerHost.volumeLevel.value,
                    isLiked = song != null && song.videoId in service.likedIds.value,
                    canLike = song != null,
                    streamFormat = state.streamFormat,
                    queueSongs = queue.songs,
                    queueIndex = queue.index,
                    historySongs = service.history.value,
                )
            },
            position = service.position,
            onPlayPause = service::togglePlayPause,
            onPrevious = service::previous,
            onNext = service::next,
            onSeek = service::seek,
            onToggleShuffle = { service.shuffle(!service.shuffleState.value) },
            onCycleRepeat = {
                val nextStatus = when (service.repeatState.value) {
                    "OFF" -> "Playlist"
                    "ALL" -> "Track"
                    else -> "None"
                }
                service.loopStatus(nextStatus)
            },
            onToggleAutoplay = { service.setAutoplay(!service.autoplayState.value) },
            onToggleAutomix = { service.setAutomix(!service.automixState.value) },
            onVolumeChange = { value -> service.volume(value.toDouble()) },
            onToggleLike = {
                (service.selectedSong.value ?: service.pipPlayback.value.song)?.let(service::toggleLike)
            },
            onJumpToQueue = service::jumpToQueueIndex,
            onRemoveFromQueue = service::removeFromQueue,
            onClearUpcoming = service::clearUpcoming,
        )
        pipHost.session = session
        DesktopWindowVisibility.onMainShown = pipHost.controller::mainShown
        DesktopWindowVisibility.onClosedToTray = {
            if (DesktopWindowVisibility.keepRunningWhenClosed &&
                DesktopPipSettings.state.value.onClose) {
                pipHost.controller.show()
            }
        }
        DesktopTrayMenu.bind(
            onPlayPause = service::togglePlayPause,
            onNext = service::next,
            onPrevious = service::previous,
            onOpenPlayer = DesktopWindowVisibility::show,
            onOpenSettings = DesktopWindowVisibility::showSettings,
            onQuit = {
                // Quit is different from closing to tray: explicitly release the audio thread.
                DesktopApplicationResources.owner.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    DesktopPlaybackWrites.flush()
                    service.close()
                    DesktopWindowsMedia.stop()
                    DesktopWindowsTaskbarControls.stop()
                    exitProcess(0)
                }
            },
        )
        DesktopWindowsTaskbarControls.start(
            DesktopWindowsTaskbarControls.Controller(
                onPrevious = service::previous,
                onPlayPause = service::togglePlayPause,
                onNext = service::next,
            ),
        )
        DesktopStartupDiagnostics.once(DesktopStartupDiagnostics.Milestone.BACKGROUND_STARTED)
        onDispose {
            if (pipHost.session === session) pipHost.session = null
            DesktopWindowVisibility.onMainShown = {}
            DesktopWindowVisibility.onClosedToTray = {}
            pipHost.controller.dispose()
            DesktopApplicationResources.owner.scope.launch(Dispatchers.IO) {
                DesktopWindowsMedia.stop()
            }
            DesktopWindowsTaskbarControls.stop()
        }
    }
}
