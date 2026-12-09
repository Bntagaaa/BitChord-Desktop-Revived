package com.music.bitchord.desktop

import com.music.bitchord.data.AppleArtistPhotos
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import java.nio.file.Files
import java.time.LocalDateTime
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopTopPicksCacheTest {
    @Test fun roundTripsPerIdentityAndSeedsPhotos() {
        val directory = createTempDirectory("bit-chord-top-picks-cache")
        val path = directory.resolve("top-picks.json")
        try {
            val cache = DesktopTopPicksCache(path)
            val identity = DesktopHomeCache.Identity("account-1", "profile-1")
            val other = identity.copy(profileId = "profile-2")
            val now = LocalDateTime.of(2026, 12, 7, 10, 15)
            val picks = listOf(
                TopPick(kind = TopPickKind.MOOD, mood = TopPickMood.ENERGY),
                TopPick(
                    kind = TopPickKind.LATEST_RELEASE,
                    title = "Keabadian",
                    subtitle = "Single · 2026",
                    artistName = "Reza Artamevia",
                    browseId = "MPREb_test",
                ),
            )
            val photoUrl = "https://is1-ssl.mzstatic.com/image/thumb/AMCArtistImages221/v4/aa/bb/cc/artist.jpg/1000x1000cc.jpg"
            cache.write(identity, picks, photos = mapOf("v2|rezaartamevia" to photoUrl), now = now)

            val hit = cache.read(identity, now = now.plusMinutes(30))
            assertNotNull(hit)
            assertEquals(picks, hit.picks)
            assertTrue(hit.fresh)
            assertEquals(photoUrl, AppleArtistPhotos.snapshot()["v2|rezaartamevia"])

            val stale = cache.read(identity, now = now.plusHours(3))
            assertNotNull(stale)
            assertEquals(picks, stale.picks)
            assertFalse(stale.fresh)

            assertNull(cache.read(other, now = now))

            Files.writeString(path, "{corrupt")
            assertNull(cache.read(identity, now = now))
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(directory)
        }
    }
}
