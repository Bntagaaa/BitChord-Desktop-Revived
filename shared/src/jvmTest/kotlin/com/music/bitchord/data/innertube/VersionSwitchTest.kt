package com.music.bitchord.data.innertube

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VersionSwitchTest {

    @Test
    fun versionTimeMapHandlesIntroSharedStretchAndOutro() {
        val map = VersionTimeMap(
            listOf(
                VersionSegment(fromStartMs = 12_000L, toStartMs = 0L, durationMs = 200_000L),
            ),
        )
        // Before shared audio (spoken video intro): lands at start of song.
        assertEquals(0L, map.map(0L))
        assertEquals(0L, map.map(5_000L))
        // Inside shared stretch: exact offset.
        assertEquals(30_000L, map.map(42_000L))
        // Past last stretch: clamps to end.
        assertEquals(200_000L, map.map(250_000L))

        val inverted = map.inverted()
        assertEquals(12_000L, inverted.map(0L))
        assertEquals(42_000L, inverted.map(30_000L))
        assertEquals(212_000L, inverted.map(220_000L))
    }

    @Test
    fun parseVersionsReadsPrimaryAndCounterpartWithSegmentMap() {
        val json = Json.parseToJsonElement(
            """
            {
              "playlistPanelVideoWrapperRenderer": {
                "primaryRenderer": {
                  "playlistPanelVideoRenderer": {
                    "videoId": "song_id",
                    "title": { "runs": [{ "text": "Track" }] },
                    "longBylineText": { "runs": [{ "text": "Artist" }, { "text": " • " }, { "text": "Album" }] },
                    "navigationEndpoint": {
                      "watchEndpoint": {
                        "videoId": "song_id",
                        "watchEndpointMusicSupportedConfigs": {
                          "watchEndpointMusicConfig": { "musicVideoType": "MUSIC_VIDEO_TYPE_ATV" }
                        }
                      }
                    }
                  }
                },
                "counterpart": [{
                  "segmentMap": {
                    "segment": [{
                      "primaryVideoStartTimeMilliseconds": "0",
                      "counterpartVideoStartTimeMilliseconds": "15000",
                      "durationMilliseconds": "180000"
                    }]
                  },
                  "counterpartRenderer": {
                    "playlistPanelVideoRenderer": {
                      "videoId": "video_id",
                      "title": { "runs": [{ "text": "Track" }] },
                      "longBylineText": { "runs": [{ "text": "Artist" }, { "text": " • " }, { "text": "1M views" }] },
                      "navigationEndpoint": {
                        "watchEndpoint": {
                          "videoId": "video_id",
                          "watchEndpointMusicSupportedConfigs": {
                            "watchEndpointMusicConfig": { "musicVideoType": "MUSIC_VIDEO_TYPE_OMV" }
                          }
                        }
                      }
                    }
                  }
                }]
              }
            }
            """.trimIndent(),
        )

        val fromSong = assertNotNull(InnertubeParser.parseVersions(json, "song_id"))
        assertFalse(fromSong.isVideo)
        assertEquals("video_id", fromSong.official?.song?.videoId)
        assertEquals(25_000L, fromSong.official?.map?.map(10_000L))

        val fromVideo = assertNotNull(InnertubeParser.parseVersions(json, "video_id"))
        assertTrue(fromVideo.isVideo)
        assertEquals("song_id", fromVideo.official?.song?.videoId)
        assertEquals(10_000L, fromVideo.official?.map?.map(25_000L))
    }

    @Test
    fun parseVersionsWithoutPairReturnsSelfKindOnly() {
        val json = Json.parseToJsonElement(
            """
            {
              "playlistPanelVideoRenderer": {
                "videoId": "solo_vid",
                "title": { "runs": [{ "text": "Solo" }] },
                "longBylineText": { "runs": [{ "text": "Artist" }] },
                "navigationEndpoint": {
                  "watchEndpoint": {
                    "videoId": "solo_vid",
                    "watchEndpointMusicSupportedConfigs": {
                      "watchEndpointMusicConfig": { "musicVideoType": "MUSIC_VIDEO_TYPE_OMV" }
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        )

        val info = assertNotNull(InnertubeParser.parseVersions(json, "solo_vid"))
        assertTrue(info.isVideo)
        assertNull(info.official)
    }
}
