package com.music.bitchord.desktop

import com.music.bitchord.data.AppleArtistPhotos
import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.model.TopPick
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Bounded disk cache for Home's "Top Picks for You" row and resolved Apple Music
 * artist photos, scoped by account/profile fingerprint.
 */
internal class DesktopTopPicksCache(private val path: Path) {

    data class Entry(
        val picks: List<TopPick>,
        val photos: Map<String, String>,
        val fresh: Boolean,
        val affinity: Map<String, Double> = emptyMap(),
        val recent: List<String> = emptyList(),
    )

    data class Memory(
        val affinity: Map<String, Double> = emptyMap(),
        val recent: List<String> = emptyList(),
    )

    fun read(identity: DesktopHomeCache.Identity, now: LocalDateTime = LocalDateTime.now()): Entry? = runCatching {
        val content = Files.newInputStream(path).use { it.readNBytes(MAX_BYTES + 1) }
        if (content.size > MAX_BYTES) return null
        val stored = TopPicks.decode(content.decodeToString()) ?: return null
        if (stored.photos.isNotEmpty()) {
            AppleArtistPhotos.seed(stored.photos)
        }
        if (stored.listener != identity.fingerprint()) return null
        Entry(
            picks = stored.picks,
            photos = stored.photos,
            fresh = isFresh(stored.day, now),
            affinity = stored.affinity,
            recent = stored.recent,
        )
    }.getOrNull()

    fun readMemory(identity: DesktopHomeCache.Identity): Memory =
        read(identity)?.let { Memory(it.affinity, it.recent) } ?: Memory()

    fun write(
        identity: DesktopHomeCache.Identity,
        picks: List<TopPick>,
        photos: Map<String, String> = AppleArtistPhotos.snapshot(),
        affinity: Map<String, Double> = emptyMap(),
        recent: List<String> = emptyList(),
        now: LocalDateTime = LocalDateTime.now(),
    ) {
        if (picks.isEmpty() && photos.isEmpty() && affinity.isEmpty()) return
        runCatching {
            val stored = TopPicks.Stored(
                listener = identity.fingerprint(),
                day = hourKey(now),
                picks = picks,
                photos = photos.entries.take(MAX_PHOTOS).associate { it.key to it.value },
                affinity = affinity,
                recent = recent,
            )
            val bytes = TopPicks.encode(stored).encodeToByteArray()
            if (bytes.size > MAX_BYTES) return
            Files.createDirectories(path.parent)
            val partial = Files.createTempFile(path.parent, ".top-picks-", ".tmp")
            try {
                Files.write(partial, bytes)
                Files.move(partial, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(partial)
            }
        }
    }

    companion object {
        private const val MAX_BYTES = 256 * 1024
        private const val MAX_PHOTOS = 512
        private val HOUR_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH")

        internal fun hourKey(now: LocalDateTime): String = now.format(HOUR_FORMAT)

        internal fun isFresh(storedHour: String, now: LocalDateTime = LocalDateTime.now()): Boolean {
            val parsed = runCatching { LocalDateTime.parse(storedHour, HOUR_FORMAT) }.getOrNull() ?: return false
            val hours = java.time.Duration.between(parsed, now).toHours()
            return hours in 0L..1L
        }
    }
}
