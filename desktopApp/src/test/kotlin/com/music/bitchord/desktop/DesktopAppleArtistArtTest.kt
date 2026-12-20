package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopAppleArtistArtTest {
    private val pageUrl = "https://music.apple.com/gb/artist/ariana-grande/412778295"
    private val image = "https://is1-ssl.mzstatic.com/image/thumb/CfahkqIV7d3iglSrEp6Pcg/{w}x{h}{c}.{f}"

    private fun parse(payload: String): DesktopAppleArtistArt? {
        val method = DesktopAppleArtistArtRepository::class.java
            .getDeclaredMethod("parse", String::class.java, String::class.java)
        method.isAccessible = true
        return method.invoke(DesktopAppleArtistArtRepository, "<script id=\"serialized-server-data\">$payload</script>", pageUrl) as DesktopAppleArtistArt?
    }

    @Test
    fun logoUsesTheWebHeaderAspectInsteadOfTheSourceAspect() {
        val art = assertNotNull(parse("""
            {"artistLogo":{"dictionary":{"url":"$image","width":2880,"height":482}},
             "artwork":{"dictionary":{"url":"$image","width":2000,"height":2000,"bgColor":"252524"}},
             "bio":"Artist biography"}
        """))
        assertEquals(image.replace("{w}", "1600").replace("{h}", "533").replace("{c}", "bb").replace("{f}", "png"), art.logoUrl)
        assertEquals(3f, art.logoAspect)
        assertEquals(0xFF252524.toInt(), art.background)
        assertEquals("Artist biography", art.bio)
        assertEquals(pageUrl, art.pageUrl)
    }

    @Test
    fun wideMotionUsesItsMatchingPreviewAndKeepsTheSquareFallback() {
        val art = assertNotNull(parse("""
            {"artistLogo":null,
             "artwork":{"dictionary":{"url":"$image","width":2000,"height":2000,"bgColor":"252524"}},
             "wideVideoArtwork":{"dictionary":{"motionArtistWide16x9":{
                "video":"$pageUrl?wide.m3u8",
                "previewFrame":{"url":"$image","width":1920,"height":1080,"bgColor":"090907"}}}},
             "videoArtwork":{"dictionary":{"motionArtistSquare1x1":{"video":"$pageUrl?square.m3u8"}}}}
        """))
        assertEquals("$pageUrl?wide.m3u8", art.wideVideoUrl)
        assertEquals("$pageUrl?square.m3u8", art.squareVideoUrl)
        assertEquals(image.replace("{w}", "1920").replace("{h}", "1080").replace("{c}", "bb").replace("{f}", "jpg"), art.heroUrl)
        assertEquals(0xFF090907.toInt(), art.background)
        assertNull(art.logoUrl)
    }

    @Test
    fun artistWithoutMotionOrLogoStillHasAnArtworkHeader() {
        val art = assertNotNull(parse("""
            {"artistLogo":null,
             "artwork":{"dictionary":{"url":"$image","width":2000,"height":2000}}}
        """))
        assertNull(art.logoUrl)
        assertNull(art.wideVideoUrl)
        assertNull(art.squareVideoUrl)
        assertNotNull(art.portraitUrl)
        assertEquals(0xFF1F1F1F.toInt(), art.background)
    }

    @Test
    fun fullscreenMotionWinsOverTheAlternateWideCrop() {
        val art = assertNotNull(parse("""
            {"artistLogo":null,"wideVideoArtwork":{"dictionary":{
             "motionArtistWide16x9":{"video":"$pageUrl?wide.m3u8","previewFrame":{"url":"$image","width":1920,"height":1080}},
             "motionArtistFullscreen16x9":{"video":"$pageUrl?fullscreen.m3u8","previewFrame":{"url":"$image","width":1920,"height":1080,"bgColor":"090907"}}}}}
        """))
        assertEquals("$pageUrl?fullscreen.m3u8", art.wideVideoUrl)
        assertEquals(0xFF090907.toInt(), art.background)
        assertNull(art.portraitUrl)
    }

    @Test
    fun channelSuffixesAreRemovedWithoutDamagingUnicodeNames() {
        assertEquals("Ariana Grande", canonicalAppleArtistName("Ariana Grande - Topic"))
        assertEquals("ArianaGrande", canonicalAppleArtistName("ArianaGrandeVEVO"))
        assertEquals("宇多田ヒカル", canonicalAppleArtistName("宇多田ヒカル - Topic"))
    }

    @Test
    fun anIncidentalNullLogoDoesNotHideTheActualArtistHeader() {
        val art = assertNotNull(parse("""
            {"analytics":{"artistLogo":null},"header":{"artistLogo":{"dictionary":{"url":"$image","width":2880,"height":482}},
             "wideArtwork":{"dictionary":{"url":"$image","width":1920,"height":1080}}}}
        """))
        assertNotNull(art.logoUrl)
        assertNull(art.portraitUrl)
    }

    @Test
    fun catalogArtistParsesEditorialBannerAndMotion() {
        val payload = """
            {
              "data": [
                {
                  "attributes": {
                    "editorialArtwork": {
                      "bannerUber": {"url": "$image", "width": 4320, "height": 1080, "bgColor": "112233", "textColor1": "eeeeee"}
                    },
                    "editorialVideo": {
                      "motionArtistWide16x9": {
                        "video": "https://example.com/wide.m3u8",
                        "previewFrame": {"bgColor": "010203", "textColor1": "ffffff"}
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()
        val art = assertNotNull(DesktopAppleArtistArtRepository.parseCatalogArtist(payload, pageUrl))
        assertEquals(image.replace("{w}", "2048").replace("{h}", "512").replace("{c}", "bb").replace("{f}", "jpg"), art.heroUrl)
        assertEquals(4f, art.heroAspect)
        assertEquals("https://example.com/wide.m3u8", art.wideVideoUrl)
        assertEquals(0xFF010203.toInt(), art.background)
    }

    @Test
    fun heroSourcePrefersMotionThenWideAppleThenWideYoutube() {
        val wideApple = DesktopAppleArtistArt(
            heroUrl = "https://example.com/apple-wide.jpg",
            portraitUrl = null,
            wideVideoUrl = null,
            squareVideoUrl = null,
            logoUrl = null,
            logoAspect = 3f,
            background = 0,
            accent = 0,
            keyColor = null,
            bio = null,
            pageUrl = pageUrl,
            heroAspect = 2f,
        )
        val squareApple = wideApple.copy(heroAspect = 1f, heroCircular = true)
        val withMotion = squareApple.copy(wideVideoUrl = "https://example.com/wide.m3u8")

        assertEquals(
            ArtistHeroSource.APPLE_MOTION,
            selectArtistHeroSource(true, withMotion, null, "https://yt.jpg", HeroDimensions(1920, 1080)),
        )
        assertEquals(
            ArtistHeroSource.APPLE,
            selectArtistHeroSource(true, wideApple, HeroDimensions(1920, 1080), "https://yt.jpg", HeroDimensions(1920, 1080)),
        )
        assertEquals(
            ArtistHeroSource.YOUTUBE,
            selectArtistHeroSource(true, squareApple, HeroDimensions(800, 800), "https://yt.jpg", HeroDimensions(1920, 1080)),
        )
    }

    @Test
    fun youtubeSquareThumbnailUpgradesTo1200() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1200-h1200-l90-rj",
            upgradeSquareYoutubeHero("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj"),
        )
        // Wide rectangular YouTube Music banners must remain untouched.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1440-h600-p-l90-rj",
            upgradeSquareYoutubeHero("https://lh3.googleusercontent.com/abc=w1440-h600-p-l90-rj"),
        )
    }

    @Test
    fun heroVerticalBiasMatchesBitChordPcObjectPosition() {
        // Wider than 1165/604 + 0.05 (~1.979) -> centered (0f).
        assertEquals(0f, artistHeroVerticalBias(HeroDimensions(1440, 600)))
        // Standard 16:9 or square -> biased upward (-0.56f == CSS 22%).
        assertEquals(-0.56f, artistHeroVerticalBias(HeroDimensions(1920, 1080)))
        assertEquals(-0.56f, artistHeroVerticalBias(HeroDimensions(1200, 1200)))
    }
}
