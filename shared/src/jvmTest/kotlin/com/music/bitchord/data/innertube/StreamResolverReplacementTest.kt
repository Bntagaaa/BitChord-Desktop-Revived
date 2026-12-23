package com.music.bitchord.data.innertube

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamResolverReplacementTest {

    @AfterTest
    fun tearDown() {
        StreamResolver.onSessionChanged()
    }

    @Test
    fun `sameRendition requires identical itag and clen`() {
        val a = "https://rr1.googlevideo.com/videoplayback?itag=251&clen=4096000&ip=1.2.3.4"
        val b = "https://rr2.googlevideo.com/videoplayback?itag=251&clen=4096000&ip=5.6.7.8"
        val diffItag = "https://rr2.googlevideo.com/videoplayback?itag=140&clen=4096000"
        val diffClen = "https://rr2.googlevideo.com/videoplayback?itag=251&clen=4096001"
        val missingClen = "https://rr2.googlevideo.com/videoplayback?itag=251"

        assertTrue(StreamResolver.sameRendition(a, b))
        assertFalse(StreamResolver.sameRendition(a, diffItag))
        assertFalse(StreamResolver.sameRendition(a, diffClen))
        assertFalse(StreamResolver.sameRendition(a, missingClen))
    }

    @Test
    fun `excluding VISIONOS also excludes InnerTubeX catalog VISIONOS_0_1`() {
        val videoId = "test-video-visionos"
        InnerTubeXResolver.exclude(videoId, VisionOsClient.PROFILE_ID)

        val excluded = InnerTubeXResolver.excludedFor(videoId)
        assertTrue(VisionOsClient.PROFILE_ID in excluded)
        assertTrue(InnerTubeXResolver.VISIONOS_CATALOG_PROFILE_ID in excluded)
    }
}
