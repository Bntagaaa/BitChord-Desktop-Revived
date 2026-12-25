package com.music.bitchord.desktop

/**
 * Playlist navigation lives in the sidebar on every page. A restored signed-in session must load
 * its library even when Home is selected; only an already-loaded shelf can skip the request.
 */
internal object DesktopLibraryLoadPolicy {
    fun shouldFetch(
        accountChanged: Boolean,
        hasLoadedLibrary: Boolean,
        playlistDialogOpen: Boolean,
        libraryVisible: Boolean,
    ): Boolean = accountChanged || !hasLoadedLibrary || (playlistDialogOpen && !libraryVisible)

    /**
     * Startup loads only the lightweight Playlists shelf for the sidebar. The full 7-feed
     * library (liked/added songs, albums, artists, subscriptions, podcasts) is deferred until
     * Library or the playlist picker needs it, or after an idle startup delay.
     */
    fun shouldFetchFullLibrary(
        accountChanged: Boolean,
        hasLoadedFullLibrary: Boolean,
        playlistDialogOpen: Boolean,
        libraryVisible: Boolean,
    ): Boolean = (libraryVisible && (accountChanged || !hasLoadedFullLibrary)) ||
        (playlistDialogOpen && !hasLoadedFullLibrary)
}
