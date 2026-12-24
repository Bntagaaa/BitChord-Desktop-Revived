package com.music.bitchord.data.innertube

import com.music.bitchord.data.model.Song

/**
 * A shared stretch of audio between two cuts of a recording (catalogue song
 * and its official music video), as YouTube Music reports it in `segmentMap`.
 */
data class VersionSegment(
    val fromStartMs: Long,
    val toStartMs: Long,
    val durationMs: Long,
)

/**
 * Maps playback positions between a catalogue song and its paired music video
 * using YouTube Music's `segmentMap`.
 *
 * Inside a shared stretch the mapping is exact. Outside one (a spoken intro,
 * skit between verses, or silent tail) there is no matching moment, so it
 * lands where the shared music picks up again, or at the end past the last
 * stretch.
 */
class VersionTimeMap(segments: List<VersionSegment>) {
    val segments: List<VersionSegment> = segments.sortedBy { it.fromStartMs }

    init {
        require(segments.isNotEmpty()) { "a time map needs at least one segment" }
    }

    fun map(positionMs: Long): Long {
        for (segment in segments) {
            if (positionMs < segment.fromStartMs) return segment.toStartMs
            val into = positionMs - segment.fromStartMs
            if (into < segment.durationMs) return segment.toStartMs + into
        }
        val last = segments.last()
        return last.toStartMs + last.durationMs
    }

    /** The same pairing read from the other cut. */
    fun inverted(): VersionTimeMap =
        VersionTimeMap(
            segments.map {
                VersionSegment(
                    fromStartMs = it.toStartMs,
                    toStartMs = it.fromStartMs,
                    durationMs = it.durationMs,
                )
            },
        )
}

/** What YouTube Music's watch queue reports for a track and its paired cut. */
data class VersionInfo(
    val isVideo: Boolean,
    val self: Song?,
    val official: OfficialVersion?,
)

data class OfficialVersion(
    val song: Song,
    val map: VersionTimeMap?,
)

/** The resolved other cut of a track, with an optional alignment map. */
data class ResolvedVersion(
    val song: Song,
    val isVideo: Boolean,
    val map: VersionTimeMap?,
)
