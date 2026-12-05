package com.music.bitchord.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Locale

/** Daily-level listening for a single track or artist. */
@Serializable
data class DayStats(
    var ms: Long = 0L,
    var plays: Int = 0,
)

/** One track's totals inside a bucket. */
@Serializable
data class TrackEntry(
    val id: String,
    val title: String = "",
    val artist: String = "",
    var album: String? = null,
    var albumId: String? = null,
    var artistId: String? = null,
    var art: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    var last: Long = 0L,
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: TrackEntry) {
        ms += other.ms
        plays += other.plays
        last = maxOf(last, other.last)
        if (album == null) album = other.album
        if (albumId == null) albumId = other.albumId
        if (artistId == null) artistId = other.artistId
        if (art == null) art = other.art
        if (other.days.isNotEmpty()) {
            other.days.forEach { (dateKey, stats) ->
                days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                    existing.ms += stats.ms
                    existing.plays += stats.plays
                }
            }
        }
    }
}

/** One artist's or album's totals, matching Android's `StoredBucket` JSON schema. */
@Serializable
data class NameEntry(
    val name: String = "",
    val sub: String? = null,
    var art: String? = null,
    var id: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    val key: String? = null,
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: NameEntry) {
        ms += other.ms
        plays += other.plays
        if (art == null) art = other.art
        if (id == null) id = other.id
        if (other.days.isNotEmpty()) {
            other.days.forEach { (dateKey, stats) ->
                days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                    existing.ms += stats.ms
                    existing.plays += stats.plays
                }
            }
        }
    }
}

/** One calendar month on disk, wire-compatible with Android's `StoredBucket`. */
@Serializable
data class StoredBucket(
    val version: Int = 1,
    val month: String,
    val tracks: List<TrackEntry> = emptyList(),
    val artists: List<NameEntry> = emptyList(),
    val albums: List<NameEntry> = emptyList(),
    val hours: List<Long> = List(24) { 0L },
    val days: Map<Int, Long> = emptyMap(),
    val trackDays: Map<String, DayStats>? = null,
    val artistDays: Map<String, DayStats>? = null,
    val albumDays: Map<String, DayStats>? = null,
)

/**
 * Arithmetic and canonical serialization on [StoredBucket]s for cross-device sync
 * and backup export/import.
 */
internal object DesktopBucketMath {

    private val canonical = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun plus(a: StoredBucket, b: StoredBucket): StoredBucket {
        require(a.month == b.month) { "Can't add ${a.month} to ${b.month}" }
        val tracks = LinkedHashMap<String, TrackEntry>()
        (a.tracks + b.tracks).forEach { entry ->
            tracks.merge(entry.id, entry.deepCopy()) { x, y -> x.also { it.absorb(y) } }
        }
        val artists = LinkedHashMap<String, NameEntry>()
        (a.artists + b.artists).forEach { entry ->
            artists.merge(artistKey(entry), entry.deepCopy()) { x, y -> x.also { it.absorb(y) } }
        }
        val albums = LinkedHashMap<String, NameEntry>()
        (a.albums + b.albums).forEach { entry ->
            albums.merge(albumKey(entry), entry.deepCopy()) { x, y -> x.also { it.absorb(y) } }
        }
        return StoredBucket(
            version = maxOf(a.version, b.version),
            month = a.month,
            tracks = tracks.values.toList(),
            artists = artists.values.toList(),
            albums = albums.values.toList(),
            hours = List(24) { a.hours.getOrElse(it) { 0L } + b.hours.getOrElse(it) { 0L } },
            days = addMaps(a.days, b.days) { x, y -> x + y },
            trackDays = addDayMaps(a.trackDays, b.trackDays),
            artistDays = addDayMaps(a.artistDays, b.artistDays),
            albumDays = addDayMaps(a.albumDays, b.albumDays),
        )
    }

    fun minus(a: StoredBucket, b: StoredBucket): StoredBucket {
        require(a.month == b.month) { "Can't subtract ${b.month} from ${a.month}" }
        val oldTracks = b.tracks.associateBy { it.id }
        val oldArtists = b.artists.associateBy(::artistKey)
        val oldAlbums = b.albums.associateBy(::albumKey)
        return StoredBucket(
            version = a.version,
            month = a.month,
            tracks = a.tracks.mapNotNull { entry ->
                val old = oldTracks[entry.id] ?: return@mapNotNull entry.deepCopy()
                entry.deepCopy().apply {
                    ms = (ms - old.ms).coerceAtLeast(0)
                    plays = (plays - old.plays).coerceAtLeast(0)
                    days = subtractDays(days, old.days)
                }.takeIf { it.ms > 0 || it.plays > 0 }
            },
            artists = a.artists.mapNotNull { it.minus(oldArtists[artistKey(it)]) },
            albums = a.albums.mapNotNull { it.minus(oldAlbums[albumKey(it)]) },
            hours = List(24) { (a.hours.getOrElse(it) { 0L } - b.hours.getOrElse(it) { 0L }).coerceAtLeast(0) },
            days = a.days.mapNotNull { (day, ms) ->
                val left = ms - (b.days[day] ?: 0L)
                if (left > 0) day to left else null
            }.toMap(),
            trackDays = a.trackDays?.let { subtractDays(it.toMutableMap(), b.trackDays.orEmpty()) },
            artistDays = a.artistDays?.let { subtractDays(it.toMutableMap(), b.artistDays.orEmpty()) },
            albumDays = a.albumDays?.let { subtractDays(it.toMutableMap(), b.albumDays.orEmpty()) },
        )
    }

    fun isEmpty(bucket: StoredBucket): Boolean =
        bucket.tracks.isEmpty() && bucket.hours.all { it == 0L } && bucket.days.values.all { it == 0L }

    fun canonicalBytes(bucket: StoredBucket): ByteArray =
        canonical.encodeToString(StoredBucket.serializer(), bucket).toByteArray()

    fun decode(bytes: ByteArray): StoredBucket =
        canonical.decodeFromString(StoredBucket.serializer(), bytes.decodeToString())

    fun hash(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun artistKey(entry: NameEntry): String =
        DesktopListeningStats.primaryArtist(entry.name).lowercase(Locale.ROOT)

    private fun albumKey(entry: NameEntry): String =
        entry.id ?: (entry.name.lowercase(Locale.ROOT) + SEPARATOR + entry.sub.orEmpty().lowercase(Locale.ROOT))

    private val SEPARATOR = Char(31).toString()

    private fun TrackEntry.deepCopy() = copy(days = days.mapValuesTo(mutableMapOf()) { it.value.copy() })

    private fun NameEntry.deepCopy() = copy(days = days.mapValuesTo(mutableMapOf()) { it.value.copy() })

    private fun NameEntry.minus(old: NameEntry?): NameEntry? {
        if (old == null) return deepCopy()
        return deepCopy().apply {
            ms = (ms - old.ms).coerceAtLeast(0)
            plays = (plays - old.plays).coerceAtLeast(0)
            days = subtractDays(days, old.days)
        }.takeIf { it.ms > 0 || it.plays > 0 }
    }

    private fun subtractDays(
        from: MutableMap<String, DayStats>,
        take: Map<String, DayStats>,
    ): MutableMap<String, DayStats> {
        val out = mutableMapOf<String, DayStats>()
        from.forEach { (day, stats) ->
            val old = take[day]
            val left = DayStats(
                ms = (stats.ms - (old?.ms ?: 0L)).coerceAtLeast(0),
                plays = (stats.plays - (old?.plays ?: 0)).coerceAtLeast(0),
            )
            if (left.ms > 0 || left.plays > 0) out[day] = left
        }
        return out
    }

    private fun addDayMaps(a: Map<String, DayStats>?, b: Map<String, DayStats>?): Map<String, DayStats>? {
        if (a == null && b == null) return null
        val out = LinkedHashMap<String, DayStats>()
        a?.forEach { (k, v) -> out[k] = v.copy() }
        b?.forEach { (k, v) ->
            out.merge(k, v.copy()) { x, y -> DayStats(ms = x.ms + y.ms, plays = x.plays + y.plays) }
        }
        return out
    }

    private fun <K, V : Any> addMaps(a: Map<K, V>, b: Map<K, V>, add: (V, V) -> V): Map<K, V> {
        val out = LinkedHashMap(a)
        b.forEach { (k, v) -> out.merge(k, v, add) }
        return out
    }
}
