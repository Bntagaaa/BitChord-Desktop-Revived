package com.music.bitchord.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DesktopAppleAlbumInfo(
    val releaseDate: String?,
    val copyright: String?,
    val genre: String?,
)

/**
 * The header Apple Music's artist page draws: a still, the looping clip that replaces it, the
 * artist's stylized name as a transparent logo, Apple's colours for the picture, and the bio.
 *
 * Colours are ARGB ints. [logoAspect] is the logo's width over its height.
 */
data class DesktopAppleArtistArt(
    val heroUrl: String,
    val portraitUrl: String?,
    val wideVideoUrl: String?,
    val squareVideoUrl: String?,
    val logoUrl: String?,
    val logoAspect: Float,
    val background: Int,
    val accent: Int,
    val keyColor: Int?,
    val bio: String?,
    val pageUrl: String,
    val heroAspect: Float = 1f,
    val heroSmall: Boolean = false,
    val heroCircular: Boolean = false,
)

internal const val HERO_BANNER_MIN_ASPECT = 1.35f
internal const val HERO_BANNER_MIN_WIDTH = 640
internal const val HERO_BANNER_MIN_HEIGHT = 240

internal enum class ArtistHeroSource {
    APPLE_MOTION,
    APPLE,
    YOUTUBE,
    NONE,
}

internal data class HeroDimensions(
    val width: Int,
    val height: Int,
)

internal fun isRectangularBannerDimensions(dims: HeroDimensions?): Boolean {
    if (dims == null || dims.width <= 0 || dims.height <= 0) return false
    return dims.width >= HERO_BANNER_MIN_WIDTH &&
        dims.height >= HERO_BANNER_MIN_HEIGHT &&
        dims.width.toFloat() / dims.height.toFloat() >= HERO_BANNER_MIN_ASPECT
}

internal fun selectArtistHeroSource(
    allowMotion: Boolean,
    apple: DesktopAppleArtistArt?,
    appleLoaded: HeroDimensions?,
    youtubeUrl: String?,
    youtubeLoaded: HeroDimensions?,
    youtubeError: Boolean = false,
): ArtistHeroSource {
    val hasMotion = apple != null && (apple.wideVideoUrl != null || apple.squareVideoUrl != null)
    if (allowMotion && hasMotion) {
        return ArtistHeroSource.APPLE_MOTION
    }

    val appleIsNonBanner = apple != null && (apple.heroSmall || apple.heroCircular)
    val appleIsBanner = apple != null &&
        !appleIsNonBanner &&
        if (appleLoaded != null) isRectangularBannerDimensions(appleLoaded) else apple.heroAspect >= HERO_BANNER_MIN_ASPECT

    val hasYoutube = !youtubeUrl.isNullOrBlank() && !youtubeError
    val youtubeIsBanner = hasYoutube && isRectangularBannerDimensions(youtubeLoaded)

    if (appleIsBanner) {
        return ArtistHeroSource.APPLE
    }

    if (apple != null && hasYoutube) {
        if (youtubeIsBanner) return ArtistHeroSource.YOUTUBE
        if (youtubeLoaded == null) return ArtistHeroSource.YOUTUBE
        val appleAspect = if (appleLoaded != null && appleLoaded.height > 0) {
            appleLoaded.width.toFloat() / appleLoaded.height.toFloat()
        } else {
            apple.heroAspect
        }
        val ytAspect = if (youtubeLoaded.height > 0) {
            youtubeLoaded.width.toFloat() / youtubeLoaded.height.toFloat()
        } else {
            1f
        }
        val appleWidth = appleLoaded?.width ?: 0
        val appleTooSmall = apple.heroSmall ||
            (appleLoaded != null && (appleLoaded.width < HERO_BANNER_MIN_WIDTH || appleLoaded.height < HERO_BANNER_MIN_HEIGHT))
        if (appleTooSmall && youtubeLoaded.width >= appleWidth) return ArtistHeroSource.YOUTUBE
        if (ytAspect > appleAspect + 0.15f) return ArtistHeroSource.YOUTUBE
        if (appleLoaded != null && youtubeLoaded.width > appleLoaded.width) return ArtistHeroSource.YOUTUBE
        return ArtistHeroSource.APPLE
    }

    if (apple != null) return ArtistHeroSource.APPLE
    if (hasYoutube) return ArtistHeroSource.YOUTUBE
    return ArtistHeroSource.NONE
}

internal const val HERO_BANNER_ASPECT = 1165f / 604f

internal fun artistHeroVerticalBias(dims: HeroDimensions?): Float {
    val aspect = if (dims != null && dims.height > 0) dims.width.toFloat() / dims.height.toFloat() else null
    // Matches BitChord-PC ArtistPage.tsx: objectPosition '50% 50%' for wider banners, '50% 22%' otherwise.
    return if (aspect != null && aspect > HERO_BANNER_ASPECT + 0.05f) 0f else -0.56f
}

internal fun upgradeSquareYoutubeHero(url: String?): String? {
    if (url.isNullOrBlank()) return null
    if (!url.contains("googleusercontent.com") && !url.contains("ggpht.com")) return url
    return Regex("""=w(\d+)-h\1(?=(?:-[^/=]+)*$)""").replace(url) { match ->
        val size = match.groupValues[1].toIntOrNull() ?: 0
        if (size in 1 until 1200) "=w1200-h1200" else match.value
    }
}

/**
 * Finds [DesktopAppleArtistArt] from an artist's name: the iTunes search turns it into an Apple
 * artist page, whose hydration JSON carries the header. That JSON is not a published API, so any
 * surprise reads as "no art" and the YouTube header stays.
 */
internal object DesktopAppleArtistArtRepository {

    private const val CACHE_SIZE = 96
    private const val HERO_WIDTH = 2048
    private const val LOGO_WIDTH = 1600

    private val EDITORIAL_ARTWORK_KEYS = listOf(
        "bannerUber",
        "storeFlowcase",
        "artistBanner",
        "superHeroWide",
        "centeredFullscreenBackground",
        "subscriptionHero",
        "heroPlaceholder",
        "vip",
    )

    private val WIDE_MOTION_KEYS = listOf(
        "motionArtistFullscreen16x9",
        "motionArtistWide16x9",
        "motionDetailWide",
        "motionArtistWide",
    )

    private val SQUARE_MOTION_KEYS = listOf(
        "motionArtistSquare1x1",
        "motionSquareVideo1x1",
        "motionDetailSquare",
        "motionDetailTall",
    )

    private class Entry(val art: DesktopAppleArtistArt?, val time: Long = System.currentTimeMillis()) {
        fun reusable(): Boolean = art != null || System.currentTimeMillis() - time < 5 * 60 * 1000L
    }

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > CACHE_SIZE
    }

    private val _updates = MutableStateFlow(0)
    val updates: StateFlow<Int> = _updates

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun cached(artistName: String): DesktopAppleArtistArt? =
        synchronized(cache) { cache[artistName.key()] }?.art

    fun isSettled(artistName: String): Boolean =
        synchronized(cache) { cache[artistName.key()]?.reusable() == true }

    private val albumCache = LinkedHashMap<String, DesktopAppleAlbumInfo?>()

    suspend fun albumInfoFor(album: String, artist: String): DesktopAppleAlbumInfo? {
        val albumKey = album.key()
        if (albumKey.isEmpty()) return null
        val artistKey = artist.key()
        val cacheKey = "$artistKey|$albumKey"
        synchronized(albumCache) {
            if (albumCache.containsKey(cacheKey)) return albumCache[cacheKey]
        }
        val info = withContext(Dispatchers.IO) {
            runCatching { lookupAlbumInfo(album, artist, albumKey, artistKey) }.getOrNull()
        }
        synchronized(albumCache) { albumCache[cacheKey] = info }
        return info
    }

    private fun lookupAlbumInfo(
        album: String,
        artist: String,
        albumKey: String,
        artistKey: String,
    ): DesktopAppleAlbumInfo? {
        val query = if (artist.isNotBlank()) "$artist $album" else album
        val raw = canvasGet(
            "https://itunes.apple.com/search?term=" +
                URLEncoder.encode(query, StandardCharsets.UTF_8) +
                "&entity=album&limit=8",
        ) ?: return null
        val results = (json.parseToJsonElement(raw) as? JsonObject)?.get("results") as? JsonArray
            ?: return null
        val match = results.asSequence()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { hit ->
                val hitAlbum = hit.text("collectionName")?.key().orEmpty()
                val hitArtist = hit.text("artistName")?.key().orEmpty()
                val albumMatches = hitAlbum == albumKey || hitAlbum.contains(albumKey) || albumKey.contains(hitAlbum)
                val artistMatches = artistKey.isEmpty() || hitArtist == artistKey || hitArtist.contains(artistKey) || artistKey.contains(hitArtist)
                albumMatches && artistMatches
            } ?: results.firstOrNull() as? JsonObject ?: return null

        val formattedDate = match.text("releaseDate")?.let(::formatIsoReleaseDate)
        val copyright = match.text("copyright")?.takeIf { it.isNotBlank() }
        val genre = match.text("primaryGenreName")?.takeIf { it.isNotBlank() }
        if (formattedDate == null && copyright == null && genre == null) return null
        return DesktopAppleAlbumInfo(releaseDate = formattedDate, copyright = copyright, genre = genre)
    }

    private fun formatIsoReleaseDate(iso: String): String? = runCatching {
        val date = Instant.parse(iso).atZone(ZoneOffset.UTC).toLocalDate()
        DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).format(date)
    }.getOrNull()

    suspend fun artFor(artistName: String): DesktopAppleArtistArt? {
        val key = artistName.key()
        if (key.isEmpty()) return null
        synchronized(cache) { cache[key] }?.let { if (it.reusable()) return it.art }
        val entry = withContext(Dispatchers.IO) {
            runCatching { lookup(canonicalAppleArtistName(artistName), key) }
                .onFailure { DesktopTrackLog.log("Apple artist: lookup failed for $artistName (${it.javaClass.simpleName})") }
                .getOrNull()
        } ?: return null
        synchronized(cache) { cache[key] = entry }
        _updates.value++
        return entry.art
    }

    private data class ArtistRef(val pageUrl: String, val artistId: String?)

    private fun lookup(name: String, key: String): Entry? {
        val storefront = DesktopAppleMusicCanvas.currentStorefront()
        val ref = findArtistRef(name, key, storefront) ?: return Entry(null)
        val html = canvasGet(ref.pageUrl)
        val pageArt = html?.let { parse(it, ref.pageUrl) }

        if (pageArt?.wideVideoUrl != null) {
            return Entry(pageArt)
        }

        val artistId = ref.artistId
            ?: Regex("""/(\d+)(?:$|\?)""").find(ref.pageUrl)?.groupValues?.getOrNull(1)
        if (artistId != null) {
            val catalogArt = runCatching { fetchCatalogArtistArt(artistId, storefront, ref.pageUrl) }.getOrNull()
            if (pageArt != null && catalogArt != null) {
                val pageNonBanner =
                    pageArt.heroAspect < HERO_BANNER_MIN_ASPECT || pageArt.heroSmall || pageArt.heroCircular
                val catalogHasBanner =
                    catalogArt.heroAspect >= HERO_BANNER_MIN_ASPECT && !catalogArt.heroSmall
                val upgradeHero = pageNonBanner && catalogHasBanner
                return Entry(
                    pageArt.copy(
                        heroUrl = if (upgradeHero) catalogArt.heroUrl else pageArt.heroUrl,
                        heroAspect = if (upgradeHero) catalogArt.heroAspect else pageArt.heroAspect,
                        heroSmall = if (upgradeHero) false else pageArt.heroSmall,
                        heroCircular = if (upgradeHero) false else pageArt.heroCircular,
                        portraitUrl = if (upgradeHero) null else pageArt.portraitUrl,
                        wideVideoUrl = pageArt.wideVideoUrl ?: catalogArt.wideVideoUrl,
                        squareVideoUrl = pageArt.squareVideoUrl ?: catalogArt.squareVideoUrl,
                    ),
                )
            }
            if (catalogArt != null) return Entry(catalogArt)
        }

        if (html == null) return null
        return pageArt?.let(::Entry)
    }

    private fun findArtistRef(name: String, key: String, storefront: String): ArtistRef? {
        val search = canvasGet(
            "https://itunes.apple.com/search?term=" +
                URLEncoder.encode(name, StandardCharsets.UTF_8) +
                "&entity=musicArtist&limit=8&country=$storefront",
        )
        if (search != null) {
            val results = (json.parseToJsonElement(search) as? JsonObject)?.get("results") as? JsonArray
            val hit = results?.asSequence()
                ?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { it.text("artistName")?.key() == key }
            if (hit != null) {
                val id = hit.text("artistId")?.takeIf { it.isNotBlank() }
                val link = hit.text("artistLinkUrl")?.substringBefore('?')?.takeIf { it.isNotBlank() }
                val pageUrl = link ?: id?.let { "https://music.apple.com/$storefront/artist/$it" }
                if (pageUrl != null) return ArtistRef(pageUrl = pageUrl, artistId = id)
            }
        }

        val token = DesktopAppleMusicCanvas.webToken() ?: return null
        val catalogSearch = canvasGet(
            "https://amp-api.music.apple.com/v1/catalog/$storefront/search?term=" +
                URLEncoder.encode(name, StandardCharsets.UTF_8) +
                "&types=artists&limit=5&l=en-US",
            mapOf("Authorization" to "Bearer $token"),
        ) ?: return null
        val artists = (json.parseToJsonElement(catalogSearch) as? JsonObject)
            ?.obj("results")
            ?.obj("artists")
            ?.get("data") as? JsonArray
            ?: return null
        val hit = artists.asSequence()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { it.obj("attributes")?.text("name")?.key() == key }
            ?: return null
        val id = hit.text("id")?.takeIf { it.isNotBlank() }
        val pageUrl = hit.obj("attributes")?.text("url")?.substringBefore('?')?.takeIf { it.isNotBlank() }
            ?: id?.let { "https://music.apple.com/$storefront/artist/$it" }
            ?: return null
        return ArtistRef(pageUrl = pageUrl, artistId = id)
    }

    private fun fetchCatalogArtistArt(artistId: String, storefront: String, pageUrl: String): DesktopAppleArtistArt? {
        val token = DesktopAppleMusicCanvas.webToken() ?: return null
        val body = canvasGet(
            "https://amp-api.music.apple.com/v1/catalog/$storefront/artists/$artistId?extend=editorialArtwork,editorialVideo",
            mapOf("Authorization" to "Bearer $token"),
        ) ?: return null
        return parseCatalogArtist(body, pageUrl)
    }

    internal fun parseCatalogArtist(rawJson: String, pageUrl: String): DesktopAppleArtistArt? {
        val root = json.parseToJsonElement(rawJson) as? JsonObject ?: return null
        val record = (root["data"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val attributes = record.obj("attributes") ?: return null
        val editorial = attributes.obj("editorialArtwork")
        var hero: JsonObject? = null
        if (editorial != null) {
            for (artKey in EDITORIAL_ARTWORK_KEYS) {
                val candidate = editorial.obj(artKey)
                val w = candidate?.int("width") ?: 0
                val h = candidate?.int("height") ?: 0
                if (w > 0 && h > 0) {
                    hero = candidate
                    break
                }
            }
        }
        hero = hero ?: attributes.obj("artwork") ?: return null

        val heroW = hero.int("width") ?: 0
        val heroH = hero.int("height") ?: 0
        if (heroW <= 0 || heroH <= 0) return null

        val editorialVideo = attributes.obj("editorialVideo")
        val wideClip = editorialVideo?.let { ev ->
            WIDE_MOTION_KEYS.firstNotNullOfOrNull { ev.obj(it) }
        }
        val squareClip = editorialVideo?.let { ev ->
            SQUARE_MOTION_KEYS.firstNotNullOfOrNull { ev.obj(it) }
        }
        val wideVideo = wideClip?.let { clip ->
            clip.text("video") ?: clip.text("videoUrl") ?: clip.text("hlsUrl") ?: clip.text("url")
        }?.takeIf { it.startsWith("http") }
        val squareVideo = squareClip?.let { clip ->
            clip.text("video") ?: clip.text("videoUrl") ?: clip.text("hlsUrl") ?: clip.text("url")
        }?.takeIf { it.startsWith("http") }

        val previewFrame = wideClip?.obj("previewFrame") ?: squareClip?.obj("previewFrame")
        val colourSource = previewFrame ?: hero
        val heroUrl = hero.image(HERO_WIDTH, "jpg") ?: return null
        val crop = hero.text("crop")?.lowercase(Locale.ROOT).orEmpty()
        val heroSmall = heroW < HERO_BANNER_MIN_WIDTH || heroH < HERO_BANNER_MIN_HEIGHT
        val heroCircular = crop in setOf("sr", "circle", "cc")
        val background = colourSource.text("bgColor")?.toArgb()
            ?: hero.text("bgColor")?.toArgb()
            ?: 0xFF1F1F1F.toInt()
        val accent = colourSource.text("textColor1")?.toArgb()
            ?: hero.text("textColor1")?.toArgb()
            ?: 0xFFFFFFFF.toInt()

        return DesktopAppleArtistArt(
            heroUrl = heroUrl,
            portraitUrl = null,
            wideVideoUrl = wideVideo,
            squareVideoUrl = squareVideo,
            logoUrl = null,
            logoAspect = 3f,
            background = background,
            accent = accent,
            keyColor = null,
            bio = attributes.text("artistBio")?.takeIf { it.isNotBlank() },
            pageUrl = pageUrl,
            heroAspect = heroW.toFloat() / heroH.toFloat(),
            heroSmall = heroSmall,
            heroCircular = heroCircular,
        )
    }

    private fun parse(html: String, pageUrl: String): DesktopAppleArtistArt? {
        val marker = html.indexOf("id=\"serialized-server-data\"")
        if (marker < 0) return null
        val start = html.indexOf('>', marker) + 1
        val end = html.indexOf("</script>", start)
        if (start <= 0 || end < 0) return null
        val header = findHeader(json.parseToJsonElement(html.substring(start, end))) ?: return null

        val expectedId = pageUrl.substringBefore('?').substringAfterLast('/')
        val headerId = header.obj("contentDescriptor")?.obj("identifiers")?.text("storeAdamID")
        if (headerId != null && headerId != expectedId) return null
        val logo = header.dict("artistLogo")
        val wideStill = header.dict("wideArtwork")
        val portrait = header.dict("circleArtwork") ?: header.dict("artwork")
        val still = wideStill ?: portrait ?: header.dict("colorBackdropArtwork")
        val wideClip = header.dict("wideVideoArtwork")?.let {
            it.obj("motionArtistFullscreen16x9") ?: it.obj("motionArtistWide16x9")
        }
        val squareClip = header.dict("videoArtwork")?.obj("motionArtistSquare1x1")
        val wideVideo = wideClip?.text("video")?.takeIf { it.startsWith("http") }
        val squareVideo = squareClip?.text("video")?.takeIf { it.startsWith("http") }

        // A wide header wants the wide clip's own still when there is one; it matches the loop.
        val heroSource = wideClip?.obj("previewFrame")?.takeIf { wideVideo != null }
            ?: still
            ?: squareClip?.obj("previewFrame")
            ?: return null
        val heroW = heroSource.int("width") ?: 0
        val heroH = heroSource.int("height") ?: 0
        val heroAspect = if (heroW > 0 && heroH > 0) heroW.toFloat() / heroH.toFloat() else 1f
        val heroCrop = heroSource.text("crop")?.lowercase(Locale.ROOT).orEmpty()
        val heroSmall = heroW in 1 until HERO_BANNER_MIN_WIDTH || heroH in 1 until HERO_BANNER_MIN_HEIGHT
        val heroCircular = heroCrop in setOf("sr", "circle", "cc")

        val portraitUrl = portrait?.takeIf { wideVideo == null && squareVideo == null && wideStill == null }?.image(380, "jpg")
        val heroUrl = heroSource.image(if (portraitUrl != null) 600 else HERO_WIDTH, "jpg") ?: return null

        val logoW = logo?.int("width") ?: 0
        val logoH = logo?.int("height") ?: 0
        val logoUrl = if (logo != null && logoW > 0 && logoH > 0) logo.image(LOGO_WIDTH, "png", aspect = 3f) else null

        val colours = heroSource
        val background = colours.text("bgColor")?.toArgb() ?: still?.text("bgColor")?.toArgb() ?: 0xFF1F1F1F.toInt()
        val accent = colours.text("textColor1")?.toArgb() ?: 0xFFFFFFFF.toInt()
        return DesktopAppleArtistArt(
            heroUrl = heroUrl,
            portraitUrl = portraitUrl,
            wideVideoUrl = wideVideo,
            squareVideoUrl = squareVideo,
            logoUrl = logoUrl,
            logoAspect = 3f,
            background = background,
            accent = accent,
            keyColor = header.text("keyColor")?.toArgb(),
            bio = header.text("bio")?.takeIf { it.isNotBlank() },
            pageUrl = pageUrl,
            heroAspect = heroAspect,
            heroSmall = heroSmall,
            heroCircular = heroCircular,
        )
    }

    private fun findHeader(node: JsonElement): JsonObject? {
        when (node) {
            is JsonObject -> {
                if (node.containsKey("artistLogo") &&
                    (node.dict("artwork") != null || node.dict("wideArtwork") != null || node.dict("circleArtwork") != null || node.dict("wideVideoArtwork") != null)
                ) return node
                for (child in node.values) findHeader(child)?.let { return it }
            }
            is JsonArray -> for (child in node) findHeader(child)?.let { return it }
            else -> Unit
        }
        return null
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.dict(key: String): JsonObject? = obj(key)?.obj("dictionary")

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.image(width: Int, format: String, aspect: Float? = null): String? {
        val template = text("url")?.takeIf { it.contains("{w}") } ?: return null
        val w = int("width")?.takeIf { it > 0 } ?: return null
        val h = int("height")?.takeIf { it > 0 } ?: return null
        val outW = minOf(width, w)
        val outH = if (aspect != null) (outW / aspect).toInt() else (outW.toLong() * h / w).toInt()
        return template
            .replace("{w}", outW.toString())
            .replace("{h}", outH.toString())
            .replace("{c}", "bb")
            .replace("{f}", format)
    }

    private fun String.toArgb(): Int? =
        takeIf { it.length == 6 }?.toIntOrNull(16)?.let { 0xFF000000.toInt() or it }

    private fun String.key(): String = Normalizer.normalize(canonicalAppleArtistName(this), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
}

internal fun canonicalAppleArtistName(name: String): String = name
    .replace(Regex("""\s*(?:-\s*Topic|VEVO|\s+-\s+Official(?:\s+Channel)?)$""", RegexOption.IGNORE_CASE), "")
    .trim()
