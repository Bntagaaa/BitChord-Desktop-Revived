package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopBucketMathTest {

    @Test
    fun `plus and minus preserve counters and drop zeroed tracks`() {
        val a = StoredBucket(
            month = "2026-12",
            tracks = listOf(TrackEntry(id = "v1", title = "Song 1", artist = "Artist", ms = 10_000L, plays = 2)),
            hours = List(24) { if (it == 10) 10_000L else 0L },
            days = mapOf(5 to 10_000L),
        )
        val b = StoredBucket(
            month = "2026-12",
            tracks = listOf(
                TrackEntry(id = "v1", title = "Song 1", artist = "Artist", ms = 5_000L, plays = 1),
                TrackEntry(id = "v2", title = "Song 2", artist = "Artist", ms = 3_000L, plays = 1),
            ),
            hours = List(24) { if (it == 10) 5_000L else if (it == 11) 3_000L else 0L },
            days = mapOf(5 to 8_000L),
        )

        val sum = DesktopBucketMath.plus(a, b)
        assertEquals(2, sum.tracks.size)
        assertEquals(15_000L, sum.tracks.first { it.id == "v1" }.ms)
        assertEquals(15_000L, sum.hours[10])
        assertEquals(3_000L, sum.hours[11])
        assertEquals(18_000L, sum.days[5])

        val diff = DesktopBucketMath.minus(sum, a)
        assertEquals(listOf("v1", "v2"), diff.tracks.map { it.id })
        assertEquals(5_000L, diff.tracks.first { it.id == "v1" }.ms)
        assertEquals(5_000L, diff.hours[10])
        assertEquals(8_000L, diff.days[5])

        val empty = DesktopBucketMath.minus(a, a)
        assertTrue(DesktopBucketMath.isEmpty(empty))
    }

    @Test
    fun `canonicalBytes and decode round-trip deterministically`() {
        val bucket = StoredBucket(
            month = "2026-12",
            tracks = listOf(TrackEntry(id = "v1", title = "Hello", artist = "World", ms = 1234L, plays = 1)),
        )
        val bytes = DesktopBucketMath.canonicalBytes(bucket)
        val decoded = DesktopBucketMath.decode(bytes)
        assertEquals(bucket, decoded)
        assertFalse(DesktopBucketMath.isEmpty(decoded))
        assertEquals(64, DesktopBucketMath.hash(bytes).length)
    }
}
