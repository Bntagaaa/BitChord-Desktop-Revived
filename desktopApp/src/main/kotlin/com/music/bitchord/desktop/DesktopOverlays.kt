package com.music.bitchord.desktop

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/**
 * Which of the app's dialogs, sheets and full-page overlays are showing.
 *
 * One object rather than a score of loose booleans in the app composable. They were nineteen locals
 * that only ever appeared in pairs — a flag and the `if (flag) Dialog(...)` that reads it — and
 * collecting them names the thing they are collectively: what is on top of the page right now.
 */
@Stable
internal class DesktopOverlays {

    /** The signal-chain readout behind the player's quality badge. */
    var pipeline by mutableStateOf(false)

    /** Which device playback is sent to. */
    var audioOutputAnchor by mutableStateOf<Rect?>(null)

    /** The party this device is listening with. */
    var listenTogether by mutableStateOf(false)
    var songMenu by mutableStateOf(false)
    var downloadManager by mutableStateOf(false)
    var replay by mutableStateOf(false)
    var playlistDialog by mutableStateOf(false)
    /** Shared Spotify playlist import modal, reachable from Library and Spotify. */
    var spotifyImport by mutableStateOf(false)
    var rename by mutableStateOf(false)
    var delete by mutableStateOf(false)
    /**
     * The downloaded collection being asked about before it is thrown away, or none. A record and not
     * a flag, because the dialog has to say which playlist is on the block and what it holds.
     */
    var playlistDownloadRemoval by mutableStateOf<DesktopPlaylistDownload?>(null)
    var nowPlaying by mutableStateOf(false)

    /**
     * Which page of Settings fills the page area, or none. A place like any other: it goes into
     * the back history, so back from a sub-page lands on Settings and back from Settings on
     * wherever it was opened from.
     */
    var settingsPage by mutableStateOf<DesktopSettingsPage?>(null)
    var lastfmLogin by mutableStateOf(false)
    var listenBrainzToken by mutableStateOf(false)
    var discordToken by mutableStateOf(false)
    var homeLayout by mutableStateOf(false)
    var accounts by mutableStateOf(false)
    var signIn by mutableStateOf(false)
    var shortcuts by mutableStateOf(false)
    var quickSearch by mutableStateOf(false)

    /** The column beside the page with the lyrics or the queue in it, or none. */
    var sidePanel by mutableStateOf<DesktopSidePanel?>(null)

    /** Opens [panel] in the column, or puts the column away if [panel] is what it already shows. */
    fun toggleSidePanel(panel: DesktopSidePanel) {
        sidePanel = if (sidePanel == panel) null else panel
    }

    /**
     * Opens a Settings page in the underlying page layer, dismissing the expanded Now Playing
     * overlay (and exiting OS fullscreen) when it would otherwise cover Settings.
     * Returns true when a fresh Settings session is starting (previous [settingsPage] was null).
     */
    fun openSettingsPage(page: DesktopSettingsPage, exitFullscreen: () -> Unit): Boolean {
        val startingSession = settingsPage == null
        if (nowPlaying) {
            exitFullscreen()
            nowPlaying = false
        }
        settingsPage = page
        return startingSession
    }
}
