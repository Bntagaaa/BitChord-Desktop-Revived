package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.handCursor
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.ui.screens.appleHeadingText
import com.music.bitchord.ui.components.ArtworkHoverMode
import com.music.bitchord.ui.components.DESKTOP_SECTION_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SHELF_SPACING

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal val DesktopAppleText = Color.White.copy(alpha = 0.92f)
internal val DesktopAppleSecondary = Color(0xFFAAAAAD)

/**
 * Apple's own wash for an artist page, kept dark.
 *
 * The colour the artist record carries is that page's light-mode ground — pure
 * white on a monochrome cover — and this app's artist page lays white ink over
 * it, so only the hue is worth keeping: saturation and lightness are clamped
 * into the range that stays a ground rather than a glare. With nothing to keep,
 * the plain surface comes back.
 */
internal fun appleArtistWash(
    argb: Int?,
    isLightTheme: Boolean = DesktopTheme.isLight,
    fallbackSurface: Color = DesktopSurface,
): Color {
    val darkFallback = if (isLightTheme) Color(0xFF18181A) else fallbackSurface
    if (argb == null) return darkFallback
    val hsl = FloatArray(3).also { com.music.bitchord.ui.graphics.ColorUtils.colorToHSL(argb, it) }
    if (hsl[1] < 0.08f) {
        return if (hsl[2] <= 0.16f && !isLightTheme) Color(argb) else darkFallback
    }
    hsl[1] = hsl[1].coerceIn(0.30f, 0.65f)
    hsl[2] = hsl[2].coerceIn(0.08f, 0.18f)
    return Color(com.music.bitchord.ui.graphics.ColorUtils.HSLToColor(hsl))
}

private fun isChromaticColor(color: Color, minChroma: Float = 24f / 255f): Boolean =
    maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) >= minChroma

private fun hasWashChroma(color: Color): Boolean {
    val hsl = FloatArray(3).also { com.music.bitchord.ui.graphics.ColorUtils.colorToHSL(color.toArgb(), it) }
    return hsl[1] >= 0.08f
}

internal fun needsArtistAccentArtworkSample(appleArt: DesktopAppleArtistArt?): Boolean {
    if (appleArt == null) return false
    val keyUsable = appleArt.keyColor != null && appleArt.keyColor != appleArt.background
    val accentUsable = appleArt.accent != appleArt.background && isChromaticColor(Color(appleArt.accent))
    return !keyUsable && !accentUsable
}

internal fun fitSidebarAccentContrast(
    color: Color,
    onDarkSurface: Boolean,
    minDarkLuminance: Float = 0.22f,
): Color {
    val base = color.copy(alpha = 1f)
    val lum = base.luminance()
    var cur = base
    if (onDarkSurface && lum < minDarkLuminance) {
        var t = 0.15f
        while (t <= 1.001f) {
            cur = lerp(base, Color.White, t.coerceAtMost(1f))
            if (cur.luminance() >= minDarkLuminance) break
            t += 0.10f
        }
    } else if (!onDarkSurface && lum > 0.38f) {
        var t = 0.15f
        while (t <= 1.001f) {
            cur = lerp(base, Color.Black, t.coerceAtMost(1f))
            if (cur.luminance() <= 0.34f) break
            t += 0.10f
        }
    }
    return cur
}

internal fun pickSidebarPageAccentColor(
    rawColor: Color?,
    isDarkTheme: Boolean,
): Color? {
    if (rawColor == null) return null
    val opaque = rawColor.copy(alpha = 1f)
    val lum = opaque.luminance()
    return when {
        isDarkTheme && lum < 0.14f -> fitSidebarAccentContrast(opaque, onDarkSurface = true)
        !isDarkTheme && lum > 0.65f -> fitSidebarAccentContrast(opaque, onDarkSurface = false)
        else -> opaque
    }
}

internal fun resolveArtistSidebarAccentColor(
    appleArt: DesktopAppleArtistArt?,
    artworkPalette: DesktopArtworkPalette?,
    isDarkTheme: Boolean,
): Color? {
    val raw = when {
        appleArt?.keyColor != null && appleArt.keyColor != appleArt.background ->
            Color(appleArt.keyColor)
        appleArt != null && appleArt.accent != appleArt.background && isChromaticColor(Color(appleArt.accent)) ->
            Color(appleArt.accent)
        artworkPalette?.accent != null ->
            artworkPalette.accent
        appleArt != null && hasWashChroma(Color(appleArt.background)) ->
            Color(appleArt.background)
        artworkPalette != null && hasWashChroma(artworkPalette.primary) ->
            artworkPalette.primary
        else -> null
    }
    return pickSidebarPageAccentColor(raw, isDarkTheme)
}

internal fun resolveCollectionSidebarAccentColor(
    artworkPalette: DesktopArtworkPalette?,
    isDarkTheme: Boolean,
): Color? {
    if (artworkPalette == null) return null
    val raw = artworkPalette.accent ?: artworkPalette.primary.takeIf(::hasWashChroma)
    return pickSidebarPageAccentColor(raw, isDarkTheme)
}

@Composable
private fun artistHeaderImage(url: String?): State<Result<ImageBitmap?>?> = produceState(null, url) {
    value = null
    if (url == null) {
        value = Result.success(null)
        return@produceState
    }
    repeat(2) { attempt ->
        val bitmap = withContext(Dispatchers.IO) { DesktopArtworkCache.load(url) }
        if (bitmap != null) {
            value = Result.success(bitmap)
            return@produceState
        }
        if (attempt == 0) delay(400)
    }
    DesktopTrackLog.log("Apple artist: image could not be fetched or decoded")
    value = Result.failure(IllegalStateException("Artist image unavailable"))
}

@Composable
internal fun DesktopAppleArtistHeader(
    name: String,
    fallbackImageUrl: String?,
    art: DesktopAppleArtistArt?,
    favourite: Boolean?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleFavourite: (() -> Unit)?,
    onInfo: () -> Unit,
) {
    val reducedBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val background = appleArtistWash(art?.background)
    val controlColor = art?.keyColor?.let { Color(it) } ?: Color.White
    val heroResult by artistHeaderImage(art?.heroUrl ?: fallbackImageUrl)
    val logoResult by artistHeaderImage(art?.logoUrl)
    val portraitResult by artistHeaderImage(art?.portraitUrl)
    val hero = heroResult?.getOrNull()
    val logo = logoResult?.getOrNull()
    val portrait = portraitResult?.getOrNull()
    var menu by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val headerWidth = maxWidth
        val compact = headerWidth < 650.dp
        val circular = art?.portraitUrl != null
        val headerHeight = if (circular) {
            if (compact) 400.dp else 486.dp
        } else (headerWidth / 2.119f).coerceIn(470.dp, 705.dp)
        Box(Modifier.fillMaxWidth().height(headerHeight).background(background).clip(RoundedCornerShape(0.dp))) {
            if (circular) {
                hero?.let {
                    Image(it, null, Modifier.matchParentSize().blur(if (reducedBlur) 0.dp else 80.dp).graphicsLayer { alpha = 0.45f }, contentScale = ContentScale.Crop)
                }
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(background.copy(alpha = 0.3f), background.copy(alpha = 0.8f)))))
                portrait?.let {
                    Image(it, name, Modifier.align(Alignment.TopCenter).padding(top = if (compact) 40.dp else 94.dp)
                        .size(if (compact) 174.dp else 190.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                }
            } else {
                hero?.let { Image(it, null, Modifier.matchParentSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop) }
                val video = art?.wideVideoUrl ?: art?.squareVideoUrl
                if (video != null) {
                    DesktopContinuedArtistMotionView(
                        url = video,
                        modifier = Modifier.matchParentSize(),
                        fallbackUrl = art?.squareVideoUrl?.takeIf { it != video },
                        maxEdge = 640,
                        publishBackdrop = false,
                    )
                }
                hero?.let { bitmap ->
                    Image(
                        bitmap, null,
                        Modifier.matchParentSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.64f to Color.Transparent, 1f to Color.White), blendMode = BlendMode.DstIn)
                            }
                            .blur(if (reducedBlur) 0.dp else 30.dp),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                    )
                }
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.64f to Color.Transparent,
                    0.8f to background.copy(alpha = 0.1f),
                    1f to background.copy(alpha = 0.92f),
                )))
            }
            val linuxImmersive = LocalDesktopLinuxImmersive.current
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .then(
                        if (linuxImmersive.active) {
                            Modifier
                                .padding(
                                    end = if (linuxImmersive.pageTrailingInset > 0.dp) {
                                        linuxImmersive.pageTrailingInset
                                    } else {
                                        12.dp
                                    },
                                )
                                .height(linuxImmersive.titleBarHeight)
                        } else {
                            Modifier.padding(top = 11.dp, end = 12.dp)
                        },
                    )
                    .registerTitleBarInteractive("artist_more"),
                contentAlignment = Alignment.Center,
            ) {
                DesktopAppleArtistButton(30, "More", onClick = { menu = true }) {
                    Icon(DesktopIcons.Actions.More, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                DesktopDropdownMenu(menu, { menu = false }) {
                    DesktopDropdownMenuItem(text = { Text(DesktopStrings["play", "Play"]) }, onClick = { menu = false; onPlay() })
                    DesktopDropdownMenuItem(text = { Text(DesktopStrings["shuffle", "Shuffle"]) }, onClick = { menu = false; onShuffle() })
                    if (onToggleFavourite != null) {
                        DesktopDropdownMenuItem(text = { Text(if (favourite == true) DesktopStrings["d_remove_from_favourites", "Remove from Favourites"] else DesktopStrings["d_favourite", "Favourite"]) }, onClick = { menu = false; onToggleFavourite() })
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 23.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val mark = logo
                val logoMissing = art?.logoUrl == null || logoResult?.isFailure == true
                val signature by produceState<Result<ImageBitmap?>?>(null, name, logoMissing) {
                    value = if (logoMissing) Result.success(DesktopArtistSignatures.signatureFor(name)) else null
                }
                val ink = signature?.getOrNull()
                if (mark != null) {
                    val aspect = mark.width.toFloat() / mark.height
                    val width = minOf(headerWidth * 0.45f, 282.dp, 94.dp * aspect)
                    Image(mark, name, Modifier.width(width).height(width / aspect), contentScale = ContentScale.Fit)
                } else if (logoMissing && ink != null) {
                    val aspect = ink.width.toFloat() / ink.height
                    val width = minOf(headerWidth * 0.5f, 320.dp, 110.dp * aspect)
                    Image(ink, name, Modifier.width(width).height(width / aspect), contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcIn))
                } else if (logoMissing && signature != null) {
                    Text(canonicalAppleArtistName(name), fontSize = 44.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, maxLines = 2)
                } else {
                    Spacer(Modifier.height(94.dp))
                }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    DesktopAppleArtistButton(36, "Artist information", onClick = onInfo) {
                        Text("i", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = controlColor)
                    }
                    Canvas(
                        Modifier.size(56.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.clip(CircleShape).clickable(onClick = onPlay),
                    ) {
                        drawCircle(controlColor)
                        val triangle = Path().apply {
                            moveTo(size.width * 0.41f, size.height * 0.29f)
                            lineTo(size.width * 0.73f, size.height * 0.5f)
                            lineTo(size.width * 0.41f, size.height * 0.71f)
                            close()
                        }
                        drawPath(triangle, Color.Transparent, blendMode = BlendMode.Clear)
                    }
                    DesktopAppleArtistButton(36, "Favourite artist", enabled = onToggleFavourite != null, onClick = { onToggleFavourite?.invoke() }) {
                        Icon(if (favourite == true) BitChordIcons.StarFilled else BitChordIcons.Star, null, tint = controlColor, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopAppleArtistButton(size: Int, label: String, enabled: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(size.dp).semantics { contentDescription = label }.clip(CircleShape).background(Color.Black.copy(alpha = 0.15f))
            .border(0.67.dp, Color.White.copy(alpha = 0.26f), CircleShape)
            .desktopHoverWash().clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun DesktopAppleHeading(title: String, modifier: Modifier = Modifier, chevron: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            appleHeadingText(title),
            color = DesktopAppleText,
            fontSize = 18.sp,
            fontWeight = FontWeight.W800,
            letterSpacing = 0.25.sp,
        )
        if (chevron) Icon(BitChordIcons.ChevronRight, null, tint = DesktopAppleSecondary, modifier = Modifier.padding(start = 4.dp).size(15.dp))
    }
}

@Composable
internal fun DesktopAppleSongRow(
    song: Song,
    subtitle: String = song.artist,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().height(59.dp).hoverable(interaction).desktopHoverFill()
                .clickable(onClick = onClick).contextClick(onOpenMenu),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopArtwork(
                song.thumbnailUrl,
                Modifier.size(40.dp).clip(RoundedCornerShape(4.dp)),
                px = 160,
                hoverMode = ArtworkHoverMode.DARKEN_AND_PLAY,
                hovered = hovered,
                isPlaying = song.hasActivePlayback(),
            )
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
                Text(song.title, color = DesktopAppleText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = DesktopAppleSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(30.dp)) {
                if (hovered) DesktopToolbarButton(onOpenMenu, size = 30.dp) {
                    Icon(DesktopIcons.Actions.More, "Song menu", tint = DesktopAppleSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.1f))
    }
}

/**
 * Apple's song shelf — "Best New Songs", a chart, an artist's top songs: the
 * tracks read down in short columns, and the columns scroll sideways.
 *
 * Separate from [DesktopAppleSongRow] on purpose. A release's or playlist's own
 * tracks stay one long list read down, which is what opening one is for; this is
 * the shelf that says *here is a run of songs*, where the whole page has to be
 * scanned sideways.
 *
 * Three rows to a column, Apple's own measure: 55 tall in a 298-wide column on a
 * browse page, 50 in a 335-wide one on an artist page.
 */
@Composable
internal fun DesktopAppleSongGrid(
    title: String,
    lines: List<ShelfItem>,
    onPlay: (Int) -> Unit,
    onOpenMenu: (Int) -> Unit,
    chevron: Boolean = false,
    onHeadingClick: (() -> Unit)? = null,
    rowsPerColumn: Int = 3,
    columnWidth: Dp = 298.dp,
    rowHeight: Dp = 55.dp,
) {
    if (lines.isEmpty()) return
    val columns = lines.mapIndexed { index, line -> index to line }.chunked(rowsPerColumn)
    Column(Modifier.padding(top = 6.dp, bottom = DESKTOP_SECTION_BOTTOM_PADDING)) {
        DesktopAppleHeading(
            title,
            Modifier.padding(horizontal = DesktopPageGutter, vertical = 0.dp)
                .padding(bottom = 14.dp)
                .then(
                    if (onHeadingClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onHeadingClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            chevron = chevron,
        )
        DesktopScrollableRow(gutter = DesktopPageGutter, spacing = DESKTOP_SHELF_SPACING) {
            items(columns) { column ->
                Column(Modifier.width(columnWidth)) {
                    column.forEachIndexed { rowIdx, (index, line) ->
                        AppleSongGridLine(
                            title = line.title,
                            subtitle = line.subtitle,
                            artworkUrl = line.thumbnailUrl,
                            isPlaying = line.hasActivePlayback(),
                            height = rowHeight,
                            showTopDivider = rowIdx == 0,
                            showDivider = rowIdx < column.lastIndex,
                            onClick = { onPlay(index) },
                            onOpenMenu = { onOpenMenu(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleSongGridLine(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    isPlaying: Boolean,
    height: Dp,
    showTopDivider: Boolean = false,
    showDivider: Boolean = false,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.11f))
        }
        Row(
            Modifier.fillMaxWidth().height(height).hoverable(interaction).desktopHoverFill()
                .clickable(onClick = onClick).contextClick(onOpenMenu),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopArtwork(
                artworkUrl,
                Modifier.size(40.dp).clip(RoundedCornerShape(5.dp)),
                px = 160,
                hoverMode = ArtworkHoverMode.DARKEN_AND_PLAY,
                hovered = hovered,
                isPlaying = isPlaying,
            )
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text(
                    title,
                    color = DesktopAppleText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(subtitle, color = DesktopAppleSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                DesktopIcons.Actions.More,
                "Song menu",
                tint = DesktopAppleSecondary,
                modifier = Modifier.size(18.dp).clickable(onClick = onOpenMenu),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                Modifier.padding(start = 52.dp),
                thickness = 0.5.dp,
                color = Color.White.copy(alpha = 0.10f),
            )
        }
    }
}

/**
 * An artist's top songs, as Apple lays them out: three rows down, the columns measured to the
 * space they are given rather than to a fixed width that runs off the edge of the page.
 *
 * Apple puts this beside Latest Release, so it is a block rather than a shelf that scrolls
 * sideways — nine songs, which is what fits without clipping the last column.
 */
@Composable
internal fun DesktopAppleTopSongs(
    songs: List<Song>,
    onPlay: (Int) -> Unit,
    onOpenMenu: (Song) -> Unit,
    modifier: Modifier = Modifier,
    rowsPerColumn: Int = 3,
    maxSongs: Int = 9,
) {
    if (songs.isEmpty()) return
    val shown = songs.take(maxSongs)
    val columns = shown.indices.chunked(rowsPerColumn)
    Column(modifier) {
        DesktopAppleHeading("Top Songs", Modifier.padding(bottom = 14.dp), chevron = true)
        BoxWithConstraints {
            val spacing = DESKTOP_SHELF_SPACING
            val columnWidth = ((maxWidth - spacing * (columns.size - 1)) / columns.size)
                .coerceAtLeast(120.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                columns.forEach { column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEachIndexed { rowIdx, index ->
                            val song = shown[index]
                            AppleSongGridLine(
                                title = song.title,
                                subtitle = song.albumName ?: song.artist,
                                artworkUrl = song.thumbnailUrl,
                                isPlaying = song.hasActivePlayback(),
                                height = 52.dp,
                                showTopDivider = rowIdx == 0,
                                showDivider = rowIdx < column.lastIndex,
                                onClick = { onPlay(index) },
                                onOpenMenu = { onOpenMenu(song) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopAppleLatestRelease(item: ShelfItem, onClick: () -> Unit) {
    Column {
        DesktopAppleHeading("Latest Release")
        Row(Modifier.padding(top = 15.dp).desktopQuietClick(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            DesktopArtwork(item.thumbnailUrl, Modifier.size(160.dp).clip(RoundedCornerShape(8.dp)).desktopHoverFill(corner = 8.dp), px = 360)
            Column(Modifier.padding(start = 20.dp, end = 12.dp)) {
                val year = Regex("\\b(?:19|20)\\d{2}\\b").find(item.subtitle)?.value
                if (year != null) Text(year, fontSize = 11.sp, color = DesktopAppleSecondary)
                Text(item.title, fontSize = 15.sp, color = DesktopAppleText, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 5.dp))
                Text(item.subtitle, fontSize = 15.sp, color = DesktopAppleSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun DesktopAppleShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String?) -> Unit,
    onItemMenu: ((ShelfItem) -> Unit)? = null,
    /** The station on air in the radio player, so its tile can be marked. */
    playingRadioKey: String? = null,
    /** Off for a page that already names itself, so the shelf's own title is left out. */
    showHeading: Boolean = true,
) {
    val circles = shelf.items.isNotEmpty() && shelf.items.all { it.browseId?.startsWith("UC") == true }
    val videos = shelf.items.any { it.isVideo }
    val more = shelf.moreBrowseId
    val heading: @Composable () -> Unit = {
        if (showHeading) DesktopAppleHeading(shelf.title, Modifier.padding(horizontal = DesktopPageGutter, vertical = 12.dp)
            .then(if (more != null) Modifier.clickable { onItemClick(ShelfItem(shelf.title, "", null, null, more), shelf.title) } else Modifier), chevron = true)
    }
    // Apple's track grid — the columns of short rows that read down three at a
    // time — is what a *run of songs* looks like on its pages: the charts, a
    // "Best New Songs", an artist's top tracks. The source's other song rows
    // ("Quick picks", "Covers and remixes") are covers, and stay tiles.
    val songGrid = shelf.items.isNotEmpty() && !circles && !videos && shelf.items.all { it.isSongLine() } &&
        (shelf.items.all { it.isAppleSong() } || shelf.isAppleChartShelf() ||
            shelf.title.contains("song", ignoreCase = true) || shelf.title.equals("Listen again", ignoreCase = true))
    if (songGrid) {
        DesktopAppleSongGrid(
            shelf.title,
            shelf.items,
            onPlay = { onItemClick(shelf.items[it], shelf.title) },
            onOpenMenu = { i -> onItemMenu?.invoke(shelf.items[i]) },
            chevron = more != null,
            onHeadingClick = more?.let { id -> { onItemClick(ShelfItem(shelf.title, "", null, null, id), shelf.title) } },
        )
        return
    }
    // Apple's own tile measures: 171 to the square, 219 to a 16:9 video, 97 to a
    // circle, all 20 apart.
    val width = if (circles) 97.dp else if (videos) 219.dp else 171.dp
    Column(Modifier.padding(top = 25.dp, bottom = 5.dp)) {
        heading()
        DesktopScrollableRow(gutter = DesktopPageGutter, spacing = 20.dp) {
            items(shelf.items) { item ->
                val shape = if (circles) CircleShape else RoundedCornerShape(8.dp)
                Column(Modifier.width(width)) {
                    DesktopArtwork(
                        item.thumbnailUrl,
                        Modifier.width(width).aspectRatio(if (item.isVideo) 16f / 9f else 1f).clip(shape)
                            .desktopHoverFill().clickable { onItemClick(item, shelf.title) }
                            .then(if (onItemMenu == null) Modifier else Modifier.contextClick { onItemMenu(item) }),
                        px = if (item.isVideo) null else 400,
                        hoverMode = ArtworkHoverMode.DARKEN_AND_PLAY.takeIf { item.videoId != null },
                        isPlaying = item.hasActivePlayback(),
                    )
                    Text(item.title, fontSize = 13.sp, color = DesktopAppleText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = if (circles) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier.fillMaxWidth().padding(top = 7.dp))
                    if (!circles) Text(item.subtitle, fontSize = 12.sp, color = DesktopAppleSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * The artist's own hand at the foot of their page.
 *
 * The signature is drawn as ink rather than as a picture: the source art carries a paper
 * background, so the image is tinted through its own alpha and laid on the wash at low opacity,
 * the way a page signs itself off. Nothing is drawn when the artist has no signature on file.
 */
@Composable
internal fun DesktopArtistSignature(name: String) {
    val signature by produceState<ImageBitmap?>(null, name) {
        value = DesktopArtistSignatures.signatureFor(name)
    }
    val ink = signature ?: return
    if (ink.width <= 0 || ink.height <= 0) return
    val aspect = ink.width.toFloat() / ink.height
    val width = minOf(300.dp, 96.dp * aspect)
    Column(
        Modifier.fillMaxWidth().padding(start = DesktopPageGutter, end = DesktopPageGutter, top = 40.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            ink,
            null,
            Modifier.width(width).height(width / aspect),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.55f), BlendMode.SrcIn),
        )
        // The hand on its own reads as decoration; the line underneath makes it a credit.
        Text(
            DesktopStrings.format("d_signed_by", name, fallback = "Signed by %1\$s"),
            color = DesktopAppleSecondary.copy(alpha = 0.78f),
            fontSize = 12.sp,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
internal fun DesktopAppleAboutCard(name: String, bio: String?, subscribers: String?, listeners: String?) {
    var expanded by remember(name) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = DesktopPageGutter, vertical = 36.dp)) {
        DesktopAppleHeading(DesktopStrings.format("d_about_named", name, fallback = "About %1\$s"))
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(Modifier.weight(1f)) {
                if (!bio.isNullOrBlank()) {
                    Text(bio, color = DesktopAppleSecondary, fontSize = 14.sp, lineHeight = 21.sp, maxLines = if (expanded) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) DesktopStrings["less", "Less"] else DesktopStrings["more", "More"], color = DesktopAppleText, fontSize = 13.sp) }
                }
            }
            if (subscribers != null || listeners != null) {
                Column(Modifier.width(170.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    subscribers?.let {
                        Text(DesktopStrings["d_subscribers", "SUBSCRIBERS"], fontSize = 10.sp, color = DesktopAppleSecondary)
                        Text(it.substringBefore(' '), fontSize = 17.sp, color = DesktopAppleText)
                    }
                    listeners?.let {
                        Text(DesktopStrings["d_monthly_listeners", "MONTHLY LISTENERS"], fontSize = 10.sp, color = DesktopAppleSecondary)
                        Text(it.substringBefore(' '), fontSize = 17.sp, color = DesktopAppleText)
                    }
                }
            }
        }
    }
}

/** Source-equivalent classification for artist shelves without importing Apple editorial browse. */
private fun ShelfItem.isAppleSong(): Boolean = browseId?.startsWith("apple-song:") == true
private fun ShelfItem.isSongLine(): Boolean = isAppleSong() || (!videoId.isNullOrBlank() && browseId.isNullOrBlank())
private fun HomeShelf.isAppleChartShelf(): Boolean =
    title.contains("trend", true) || title.contains("chart", true) ||
        title.contains("top 100", true) || title.contains("viral", true)
