package com.music.bitchord.desktop

import androidx.compose.runtime.*
import com.music.bitchord.playback.PlaybackPosition

/** Reads the app's live snapshot state, rather than a frame captured before main was hidden. */
internal class DesktopPipSession(
    val presentation: () -> DesktopPipState,
    val position: PlaybackPosition,
    val onPlayPause: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onToggleShuffle: () -> Unit = {},
    val onCycleRepeat: () -> Unit = {},
    val onToggleAutoplay: () -> Unit = {},
    val onToggleAutomix: () -> Unit = {},
    val onVolumeChange: (Float) -> Unit = {},
    val onToggleLike: () -> Unit = {},
    val onJumpToQueue: (Int) -> Unit = {},
    val onRemoveFromQueue: (Int) -> Unit = {},
    val onClearUpcoming: () -> Unit = {},
)

internal class DesktopPipHost(val controller: DesktopPipController = DesktopPipController()) {
    var session by mutableStateOf<DesktopPipSession?>(null)
}

/** Must be a sibling of the main Window: a hidden Window pauses its parent composition. */
@Composable
internal fun DesktopPipHostWindow(host: DesktopPipHost, x11WindowScale: Float?) {
    val session = host.session ?: return
    val open by host.controller.open.collectAsState()
    if (!open) return
    // Engine position samples do not belong in the window presentation.
    val presentation by remember(session) { derivedStateOf { session.presentation() } }
    val liveVolume by DesktopPlayerHost.volumeLevel.collectAsState()
    DesktopPipWindow(
        controller = host.controller,
        presentation = presentation.copy(volume = liveVolume),
        position = session.position,
        onPlayPause = session.onPlayPause,
        onPrevious = session.onPrevious,
        onNext = session.onNext,
        onSeek = session.onSeek,
        x11WindowScale = x11WindowScale,
        onToggleShuffle = session.onToggleShuffle,
        onCycleRepeat = session.onCycleRepeat,
        onToggleAutoplay = session.onToggleAutoplay,
        onToggleAutomix = session.onToggleAutomix,
        onVolumeChange = session.onVolumeChange,
        onToggleLike = session.onToggleLike,
        onJumpToQueue = session.onJumpToQueue,
        onRemoveFromQueue = session.onRemoveFromQueue,
        onClearUpcoming = session.onClearUpcoming,
    )
}
