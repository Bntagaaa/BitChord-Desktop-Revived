package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class PlayerPane { Main, Lyrics, Queue }
private enum class LandscapeSlot { Actions, Artwork, Header, Main, Panes }

internal data class LandscapeColumnGeometry(val artworkSize: Int, val artworkTop: Int, val headerTop: Int)

internal fun landscapeColumnGeometry(width: Int, height: Int, actionsHeight: Int, gap: Int): LandscapeColumnGeometry {
    val artworkArea = (height - actionsHeight - gap).coerceAtLeast(0)
    val size = minOf(width.coerceAtLeast(0), artworkArea)
    val top = (artworkArea - size) / 2
    return LandscapeColumnGeometry(size, top, top)
}

/** One measure pass owns the cover, action row, fixed header, and bounded pane slots. */
@Composable
internal fun LandscapePlayerColumns(
    pane: PlayerPane,
    compact: Boolean,
    gutter: Dp,
    reduceMotion: Boolean,
    artwork: @Composable (Modifier) -> Unit,
    actions: @Composable () -> Unit,
    header: @Composable (active: Boolean) -> Unit,
    mainPane: @Composable () -> Unit,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    boundLyricsToArtwork: Boolean = false,
    showInlineArtwork: Boolean = true,
    showBottomActions: Boolean = true,
    fullBleedWideRightPane: Boolean = false,
    fullBleedArtworkWidth: Dp = 0.dp,
    dockControlsWhenPaneOpen: Boolean = false,
    rightPaneTopInset: Dp = 0.dp,
    rightPaneBottomInset: Dp = 0.dp,
    dockBottomInset: Dp = 24.dp,
    trackKey: String? = null,
) {
    val chrome = remember { LandscapeLyricsChrome() }
    val headerInteraction = remember { MutableInteractionSource() }
    val headerHovered by headerInteraction.collectIsHoveredAsState()
    SideEffect { chrome.headerHovered = headerHovered && pane == PlayerPane.Lyrics }
    var introductoryHeader by remember(pane, boundLyricsToArtwork, trackKey) { mutableStateOf(true) }
    LaunchedEffect(pane, boundLyricsToArtwork, trackKey) {
        if (pane == PlayerPane.Lyrics && boundLyricsToArtwork && !dockControlsWhenPaneOpen) {
            delay(2000)
            introductoryHeader = false
        }
    }
    val isDocked = dockControlsWhenPaneOpen && pane != PlayerPane.Main
    val dockFraction by animateFloatAsState(
        targetValue = if (isDocked) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(440, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "landscapeControlsDock",
    )
    val showHeader = dockControlsWhenPaneOpen || pane != PlayerPane.Lyrics || !boundLyricsToArtwork ||
        introductoryHeader || chrome.bodyActive || headerHovered
    val headerReveal by animateFloatAsState(if (showHeader) 1f else 0f,
        if (reduceMotion || dockControlsWhenPaneOpen) snap() else tween(LANDSCAPE_CHROME_MOTION_MS), label = "landscapeHeaderReveal")
    // This moves the one persistent header between its two real layouts. Song
    // changes only move the text inside it, never the controls or lyric list.
    val panelTransition = updateTransition(pane, label = "landscapeHeaderPosition")
    val lyricsFraction by panelTransition.animateFloat(transitionSpec = {
        if (reduceMotion || initialState == PlayerPane.Queue || targetState == PlayerPane.Queue) snap()
        else tween(360)
    }, label = "lyricsPosition") { if (it == PlayerPane.Lyrics) 1f else 0f }
    val mainAlpha by animateFloatAsState(
        if (dockControlsWhenPaneOpen || pane == PlayerPane.Main) 1f else 0f,
        if (reduceMotion || dockControlsWhenPaneOpen) snap() else tween(120, delayMillis = if (pane == PlayerPane.Main) 240 else 0),
        label = "landscapeMainControls",
    )
    SubcomposeLayout(modifier.testTag("landscape-columns")) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val leftWidth: Int
        val rightWidth: Int
        val inset: Int
        val contentWidth: Int
        val rightStartInset: Int
        val rightEndInset: Int
        val rightContentWidth: Int
        val mainWidthLimit: Int
        if (fullBleedWideRightPane) {
            val bleedPx = fullBleedArtworkWidth.roundToPx().takeIf { it > 0 } ?: (width * 0.56f).roundToInt()
            leftWidth = minOf(width / 2, (bleedPx * 0.88f).roundToInt())
            val rightAvailable = (width - leftWidth).coerceAtLeast(0)
            rightWidth = minOf(rightAvailable, CLASSIC_FULL_BLEED_MAX_RIGHT_WIDTH.roundToPx())
            inset = gutter.roundToPx().coerceAtMost(minOf(leftWidth, rightWidth) / 2)
            contentWidth = (leftWidth - inset * 2).coerceAtLeast(0)
            rightStartInset = gutter.roundToPx().coerceAtMost(rightWidth / 4)
            rightEndInset = (if (compact) gutter else 48.dp).roundToPx().coerceAtMost(rightWidth / 4)
            rightContentWidth = (rightWidth - rightStartInset - rightEndInset).coerceAtLeast(0)
            mainWidthLimit = minOf(rightContentWidth, CLASSIC_FULL_BLEED_MAIN_MAX_WIDTH.roundToPx())
        } else {
            leftWidth = width / 2
            rightWidth = width - leftWidth
            inset = gutter.roundToPx().coerceAtMost(minOf(leftWidth, rightWidth) / 2)
            contentWidth = (leftWidth - inset * 2).coerceAtLeast(0)
            rightStartInset = inset
            rightEndInset = inset
            rightContentWidth = (rightWidth - inset * 2).coerceAtLeast(0)
            mainWidthLimit = rightContentWidth
        }
        // The slot emits the action row, a spacer AND the output caption.
        // A Box overlays those siblings and also reports the wrong artwork area.
        val actionRow = if (showBottomActions) {
            subcompose(LandscapeSlot.Actions) {
                Column(Modifier.testTag("landscape-output-controls")) { actions() }
            }.single()
                .measure(Constraints(maxWidth = contentWidth, maxHeight = height))
        } else null
        val actionHeight = actionRow?.height ?: 0
        val geometry = landscapeColumnGeometry(contentWidth, height, actionHeight,
            (if (compact) 12.dp else 24.dp).roundToPx())
        val floatingWideChrome = !showBottomActions && fullBleedWideRightPane
        val actionTop = if (floatingWideChrome) {
            height
        } else if (boundLyricsToArtwork) {
            val coverBottom = geometry.artworkTop + geometry.artworkSize
            coverBottom + (height - coverBottom - actionHeight) / 2
        } else height - actionHeight
        val headerTopAtLyrics = if (floatingWideChrome) 0 else geometry.headerTop
        val lyricsTopPx = if (floatingWideChrome) 0 else geometry.artworkTop
        val mainMaxBottom = if (boundLyricsToArtwork && showBottomActions) actionTop else height
        val art = if (showInlineArtwork) {
            subcompose(LandscapeSlot.Artwork) {
                Box(Modifier.testTag("landscape-artwork")) { artwork(Modifier.fillMaxSize()) }
            }.single().measure(Constraints.fixed(geometry.artworkSize, geometry.artworkSize))
        } else null
        val rightTopPx = rightPaneTopInset.roundToPx()
        val rightBottomPx = rightPaneBottomInset.roundToPx()
        val dockBottomPx = dockBottomInset.roundToPx()
        val dockStartInset = (if (compact) 16.dp else 28.dp).roundToPx()
        val dockMaxWidth = (leftWidth - dockStartInset - inset).coerceAtLeast(minOf(leftWidth, 240.dp.roundToPx()))
        val dockWidthLimit = minOf(dockMaxWidth, CLASSIC_FULL_BLEED_DOCKED_MAX_WIDTH.roundToPx())
        val controlsWidth = if (dockControlsWhenPaneOpen) {
            (mainWidthLimit + (dockWidthLimit - mainWidthLimit) * dockFraction).roundToInt().coerceAtLeast(0)
        } else {
            mainWidthLimit
        }
        val headerWidth = if (dockControlsWhenPaneOpen) {
            controlsWidth
        } else if (fullBleedWideRightPane && pane == PlayerPane.Main) {
            mainWidthLimit
        } else {
            rightContentWidth
        }
        val metadata = subcompose(LandscapeSlot.Header) {
            val absorbClicks = if (isDocked) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
            } else Modifier
            Box(Modifier.testTag("landscape-track-header").clipToBounds()
                .then(absorbClicks)
                .hoverable(headerInteraction, enabled = !dockControlsWhenPaneOpen && boundLyricsToArtwork && pane == PlayerPane.Lyrics)) {
                Box(Modifier
                    .then(if (showHeader) Modifier else Modifier.clearAndSetSemantics {})
                    .layout { measurable, bounds ->
                        val child = measurable.measure(bounds)
                        layout(child.width, child.height) {
                            if (headerReveal > 0f) child.placeRelativeWithLayer(0, 0) {
                                translationY = -(1f - headerReveal) * child.height
                                alpha = headerReveal
                            }
                        }
                    }) { header(if (dockControlsWhenPaneOpen) true else pane != PlayerPane.Queue) }
            }
        }.single().measure(Constraints(
            minWidth = headerWidth,
            maxWidth = headerWidth,
            maxHeight = height,
        ))
        val headerGap = if (dockControlsWhenPaneOpen) {
            (if (compact || isDocked) 6.dp else 12.dp).roundToPx()
        } else {
            (if (compact) 4.dp else 12.dp).roundToPx()
        }
        val main = subcompose(LandscapeSlot.Main) {
            val absorbClicks = if (isDocked) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
            } else Modifier
            Box(Modifier
                .testTag("landscape-main-controls")
                .then(absorbClicks)
                .then(if (pane == PlayerPane.Main || dockControlsWhenPaneOpen) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer { alpha = mainAlpha }) { mainPane() }
        }.single().measure(Constraints(
            maxWidth = controlsWidth,
            maxHeight = (mainMaxBottom - metadata.height - headerGap).coerceAtLeast(0),
        ))
        val mainStackHeight = metadata.height + headerGap + main.height
        val mainHeaderTop = if (dockControlsWhenPaneOpen) {
            val rightStageHeight = (height - rightTopPx - rightBottomPx).coerceAtLeast(0)
            rightTopPx + ((rightStageHeight - mainStackHeight) / 2).coerceAtLeast(0)
        } else {
            ((height - mainStackHeight) / 2).coerceIn(0,
                (mainMaxBottom - mainStackHeight).coerceAtLeast(0))
        }
        val dockHeaderTop = (height - dockBottomPx - mainStackHeight).coerceAtLeast(rightTopPx)
        val mainX = if (fullBleedWideRightPane) {
            leftWidth + rightStartInset + (rightContentWidth - mainWidthLimit) / 2
        } else {
            leftWidth + (rightWidth - main.width) / 2
        }
        val currentControlsLeft = (mainX + (dockStartInset - mainX) * dockFraction).roundToInt()
        val currentHeaderTop = (mainHeaderTop + (dockHeaderTop - mainHeaderTop) * dockFraction).roundToInt()
        fun headerProgress(): Float =
            if (panelTransition.currentState == PlayerPane.Queue || pane == PlayerPane.Queue) {
                if (pane == PlayerPane.Lyrics) 1f else 0f
            } else lyricsFraction
        fun headerTop(): Int =
            if (dockControlsWhenPaneOpen) currentHeaderTop
            else (mainHeaderTop + (headerTopAtLyrics - mainHeaderTop) * headerProgress()).roundToInt()
        fun headerLeft(): Int = if (dockControlsWhenPaneOpen) {
            currentControlsLeft
        } else if (fullBleedWideRightPane) {
            (mainX + ((leftWidth + rightStartInset) - mainX) * headerProgress()).roundToInt()
        } else {
            leftWidth + rightStartInset
        }
        val bodyTop = (headerTopAtLyrics + metadata.height + headerGap)
            .coerceAtMost(height)
        val topInset = bodyTop.toDp()
        val lyricsBottomInset = if (floatingWideChrome) {
            0.dp
        } else if (boundLyricsToArtwork) {
            (height - geometry.artworkTop - geometry.artworkSize).coerceAtLeast(0).toDp()
        } else 0.dp
        val body = subcompose(LandscapeSlot.Panes) {
          CompositionLocalProvider(LocalLandscapeLyricsChrome provides chrome) {
            AnimatedContent(
                targetState = pane,
                transitionSpec = {
                    if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None else
                        fadeIn(tween(180, delayMillis = 180)) togetherWith fadeOut(tween(100))
                },
                modifier = Modifier.fillMaxSize(),
                label = "landscapePane",
            ) { shown ->
                // The transition container always occupies the complete column. Each pane
                // gets its own inset, so switching Queue never translates an exiting panel.
                val paneTop = when {
                    dockControlsWhenPaneOpen -> rightPaneTopInset
                    shown == PlayerPane.Queue || (shown == PlayerPane.Lyrics && boundLyricsToArtwork) ->
                        if (boundLyricsToArtwork) lyricsTopPx.toDp() else 0.dp
                    else -> topInset
                }
                val paneBottom = when {
                    dockControlsWhenPaneOpen -> rightPaneBottomInset
                    shown != PlayerPane.Main -> lyricsBottomInset
                    else -> 0.dp
                }
                Box(Modifier.fillMaxSize().padding(
                    start = rightStartInset.toDp(), end = rightEndInset.toDp(),
                    top = paneTop,
                    bottom = paneBottom,
                ).testTag(if (shown == PlayerPane.Lyrics) "landscape-lyrics-body" else "landscape-other-pane").then(
                    if (shown == PlayerPane.Lyrics && boundLyricsToArtwork) Modifier.landscapeLyricEdges(
                        top = {
                            if (dockControlsWhenPaneOpen) 0f
                            else (headerTop() + metadata.height - lyricsTopPx).coerceAtLeast(0) * headerReveal
                        },
                        fadeTop = true,
                        fadeBottom = dockControlsWhenPaneOpen,
                    ) else Modifier.drawWithContent {
                        val clipTop = if (!dockControlsWhenPaneOpen && shown == PlayerPane.Lyrics)
                            (headerTop() + metadata.height + headerGap - bodyTop).coerceAtLeast(0).toFloat()
                        else 0f
                        clipRect(top = clipTop.coerceAtMost(size.height)) { this@drawWithContent.drawContent() }
                    }
                )) {
                    when (shown) {
                        PlayerPane.Main -> Unit
                        PlayerPane.Lyrics -> lyricsPane()
                        PlayerPane.Queue -> queuePane()
                    }
                }
            }
          }
        }.single().measure(Constraints.fixed(rightWidth, height))
        layout(width, height) {
            art?.placeRelative(inset + (contentWidth - art.width) / 2, geometry.artworkTop)
            actionRow?.let {
                val actionLeft = if (boundLyricsToArtwork) (width - it.width) / 2
                    else inset + (contentWidth - it.width) / 2
                it.placeRelative(actionLeft, actionTop)
            }
            if (dockControlsWhenPaneOpen) {
                body.placeRelative(leftWidth, 0)
                metadata.placeRelative(currentControlsLeft, currentHeaderTop)
                main.placeRelative(currentControlsLeft, currentHeaderTop + metadata.height + headerGap)
            } else {
                if (mainAlpha > 0f) {
                    main.placeRelative(mainX, mainHeaderTop + metadata.height + headerGap)
                }
                body.placeRelative(leftWidth, 0)
                if (pane != PlayerPane.Queue) metadata.placeRelative(headerLeft(), headerTop())
            }
        }
    }
}
