package com.music.bitchord.desktop

import com.music.bitchord.data.scrobbling.ScrobbleStore
import java.nio.file.Files
import java.nio.file.Path

/**
 * Persistent file-backed [ScrobbleStore] so failed Last.fm / ListenBrainz / Resonance scrobbles
 * survive restarts and drain automatically when connectivity returns.
 */
internal object DesktopScrobbleStore : ScrobbleStore {
    private val file: Path get() = DesktopMediaCache.directory.resolve("scrobble-outbox-v1.json")

    override fun read(): String? = runCatching {
        if (Files.isRegularFile(file)) Files.readString(file) else null
    }.getOrNull()

    override fun write(text: String) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, text)
        }
    }
}
