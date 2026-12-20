package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import com.music.bitchord.ui.cursor.handCursor
import com.music.bitchord.ui.icons.SfStyleIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.karaoke_device_too_slow
import com.music.bitchord.sharedui.resources.karaoke_failed
import com.music.bitchord.sharedui.resources.karaoke_not_on_output
import com.music.bitchord.sharedui.resources.karaoke_preparing
import com.music.bitchord.sharedui.resources.karaoke_start
import com.music.bitchord.sharedui.resources.karaoke_stem_bass
import com.music.bitchord.sharedui.resources.karaoke_stem_drums
import com.music.bitchord.sharedui.resources.karaoke_stem_other
import com.music.bitchord.sharedui.resources.karaoke_stem_vocals
import com.music.bitchord.sharedui.resources.karaoke_stop
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * The lyrics view's buttons, one side at a time. With Karaoke off in Settings it is the
 * layout from before Karaoke: romanization on the left, translation on the right. With it
 * on, the two that change how the words read share the left and the mic has the right.
 */
@Composable
internal fun LyricsToggles(
    translation: LyricsTranslationUi,
    lyrics: List<LyricLine>?,
    karaoke: Boolean,
    left: Boolean,
    enabled: Boolean = true,
    onKaraokeTouch: () -> Unit = {},
) {
    val hasLyrics = enabled && !lyrics.isNullOrEmpty()
    val translate = @Composable {
        TranslationToggleButton(
            state = translation.translationState,
            showingTranslation = translation.showingTranslation,
            enabled = hasLyrics,
            onClick = translation.toggleTranslation,
        )
    }
    when {
        left -> Row(verticalAlignment = Alignment.Top) {
            RomanizationToggleButton(
                state = translation.romanizationState,
                showingRomanization = translation.showingRomanization,
                enabled = hasLyrics,
                onClick = translation.toggleRomanization,
            )
            if (karaoke) {
                Spacer(Modifier.width(8.dp))
                translate()
            }
        }
        karaoke -> KaraokeControl(enabled = enabled, onTouch = onKaraokeTouch)
        else -> translate()
    }
}

/**
 * Karaoke's mic. Tapping it turns Karaoke on and off; while it is on, a column of four
 * discs (vocals, drums, bass, instruments) stands over it on the right, each with its own
 * slider to its left, and tapping a disc mutes that part or brings it back. Offered for
 * every song, timed lyrics or not: the split comes from the audio. What stops it cutting
 * (this output, a song it couldn't read, a phone too slow for it) is said over the column. [onTouch] hears every tap and slide, so the controls around it
 * don't time out while it is being set.
 */
@Composable
internal fun KaraokeControl(enabled: Boolean = true, onTouch: () -> Unit = {}) {
    val settings = PlayerSettings
    val on by settings.karaokeEnabled.collectAsStateWithLifecycle()
    val status by settings.karaokeStatus.collectAsStateWithLifecycle()
    val unsupported by settings.karaokeUnsupported.collectAsStateWithLifecycle()
    val chrome = LocalPlayerChrome.current
    // Why a tap on a phone too slow for it did nothing, said for a few seconds.
    var explaining by remember { mutableStateOf(false) }
    LaunchedEffect(explaining) {
        if (explaining) {
            delay(EXPLAIN_MS)
            explaining = false
        }
    }

    val preparing = on && status == KaraokeStatus.Preparing
    val discAlpha by animateFloatAsState(if (on) 0.34f else 0.18f, label = "karaokeDisc")
    val tint = when {
        !enabled || unsupported -> chromeWhite(0.42f)
        on && status != KaraokeStatus.Singing && !preparing -> chromeWhite(0.42f)
        on -> Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA else 1f)
        else -> chromeWhite(0.78f)
    }
    val description = when {
        !on -> stringResource(Res.string.karaoke_start)
        preparing -> stringResource(Res.string.karaoke_preparing)
        else -> stringResource(Res.string.karaoke_stop)
    }
    val note = when {
        unsupported -> stringResource(Res.string.karaoke_device_too_slow).takeIf { explaining }
        !on -> null
        status == KaraokeStatus.NotOnThisOutput -> stringResource(Res.string.karaoke_not_on_output)
        status == KaraokeStatus.Failed -> stringResource(Res.string.karaoke_failed)
        preparing -> stringResource(Res.string.karaoke_preparing)
        else -> null
    }
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = enabled && (on || note != null)
    Layout(
        content = {
            Box(
                modifier = Modifier
                    .size(DISC)
                    .clip(CircleShape)
                    .handCursor()
                    .additiveChrome(chrome)
                    .background(Color.White.copy(alpha = discAlpha))
                    .clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            onTouch()
                            if (unsupported) explaining = true else settings.setKaraokeEnabled(!on)
                        },
                    )
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                if (preparing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = tint, strokeWidth = 1.7.dp)
                } else {
                    Icon(SfStyleIcons.KaraokeMicExternalOn, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
                }
            }
            // Laid out in-tree above the mic rather than in a Popup: a Popup creates a
            // separate window that ignores parent alpha/translation animations (like closing
            // the player) and detaches to (0, 0) when the hover footer is collapsed.
            Box {
                AnimatedVisibility(
                    visibleState = shown,
                    enter = fadeIn(tween(180)) + expandVertically(
                        animationSpec = tween(200),
                        expandFrom = Alignment.Bottom,
                    ),
                    exit = fadeOut(tween(150)) + shrinkVertically(
                        animationSpec = tween(160),
                        shrinkTowards = Alignment.Bottom,
                    ),
                ) {
                    StemColumn(stems = on && !unsupported, note = note, onTouch = onTouch)
                }
            }
        },
    ) { measurables, constraints ->
        val mic = measurables[0].measure(constraints)
        val overlay = measurables[1].measure(Constraints())
        val gap = (mic.height * 0.3f).roundToInt()
        layout(mic.width, mic.height) {
            mic.placeRelative(0, 0)
            if (overlay.width > 0 && overlay.height > 0) {
                overlay.placeRelative(
                    x = mic.width - overlay.width,
                    y = -gap - overlay.height,
                )
            }
        }
    }
}

/** The four discs with their sliders, and any note, right-aligned over the mic. */
@Composable
private fun StemColumn(stems: Boolean, note: String?, onTouch: () -> Unit) {
    val settings = PlayerSettings
    val saved by settings.karaokeMix.collectAsStateWithLifecycle()
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (note != null) {
            Text(
                note,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        }
        if (stems) {
            for (stem in KaraokeStem.entries) {
                StemRow(stem, saved[stem]) {
                    onTouch()
                    settings.setKaraokeLevel(stem, it)
                }
            }
        }
    }
}

@Composable
private fun StemRow(stem: KaraokeStem, saved: Float, onChange: (Float) -> Unit) {
    var level by remember { mutableFloatStateOf(saved) }
    LaunchedEffect(saved) { level = saved }
    // A muted part's disc brings back the level it had, not full volume.
    var beforeMute by remember { mutableFloatStateOf(1f) }
    var snapSlider by remember { mutableStateOf(false) }
    val animatedLevel by animateFloatAsState(
        targetValue = level,
        animationSpec = if (snapSlider) snap() else spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "karaokeStemLevel",
    )
    val desktop = PlayerPlatform.host.musicVideoFullscreen != null
    val chrome = LocalPlayerChrome.current
    val label = stringResource(stem.label)
    val set = { value: Float ->
        level = value.coerceIn(0f, 1f)
        onChange(level)
    }
    val muted = level <= 0.001f
    Row(verticalAlignment = Alignment.CenterVertically) {
        ThinSlider(
            value = animatedLevel,
            onValueChange = {
                snapSlider = true
                set(it)
            },
            onValueChangeFinished = { snapSlider = false },
            idleHeight = if (desktop) 4.dp else 6.dp,
            activeHeight = if (desktop) 8.dp else 10.dp,
            vibrant = desktopVibrantChromeEnabled(chrome),
            modifier = Modifier
                .width(SLIDER)
                .padding(end = 10.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = "${(level * 100).roundToInt()}%"
                    progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
                    setProgress { set(it); true }
                },
        )
        Box(
            modifier = Modifier
                .size(DISC)
                .clip(CircleShape)
                .handCursor()
                .additiveChrome(chrome)
                .background(Color.White.copy(alpha = if (muted) 0.12f else 0.26f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        snapSlider = false
                        if (muted) {
                            set(beforeMute.takeIf { it > 0.001f } ?: 1f)
                        } else {
                            beforeMute = level
                            set(0f)
                        }
                    },
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                stem.icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (muted) 0.45f else 1f),
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

private val KaraokeStem.label: StringResource
    get() = when (this) {
        KaraokeStem.Vocals -> Res.string.karaoke_stem_vocals
        KaraokeStem.Drums -> Res.string.karaoke_stem_drums
        KaraokeStem.Bass -> Res.string.karaoke_stem_bass
        KaraokeStem.Other -> Res.string.karaoke_stem_other
    }

private val KaraokeStem.icon: ImageVector
    get() = when (this) {
        KaraokeStem.Vocals -> SfStyleIcons.Mic
        KaraokeStem.Drums -> DrumIcon
        KaraokeStem.Bass -> BassIcon
        KaraokeStem.Other -> SfStyleIcons.Piano
    }

/** A snare drum with two sticks over it, drawn in line: Material has no drum. */
private val DrumIcon: ImageVector by lazy {
    lineIcon("KaraokeDrum") {
        // Sticks.
        moveTo(6f, 3f); lineTo(10.5f, 8.2f)
        moveTo(18f, 3f); lineTo(13.5f, 8.2f)
        // Top skin.
        moveTo(4f, 11f)
        arcTo(8f, 2.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 20f, 11f)
        arcTo(8f, 2.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 4f, 11f)
        // Shell and its lower rim.
        moveTo(4f, 11f); lineTo(4f, 17f)
        arcTo(8f, 2.8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 20f, 17f)
        lineTo(20f, 11f)
    }
}

/**
 * An electric bass: a small double-bump body with its two pickups cut out, a long neck and
 * a headstock with all four pegs on one side. Material has no instrument but the piano.
 */
private val BassIcon: ImageVector by lazy {
    ImageVector.Builder("KaraokeBass", 24.dp, 24.dp, 24f, 24f)
        .path(fill = SolidColor(Color.White), pathFillType = PathFillType.EvenOdd) {
            // The body: the outline of two overlapping bouts.
            moveTo(11.29f, 16.69f)
            arcTo(4.1f, 4.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 7.51f, 12.91f)
            arcTo(2.8f, 2.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.29f, 16.69f)
            close()
            // The pickups, across the strings.
            moveTo(6.48f, 14.89f); lineTo(9.31f, 17.72f); lineTo(9.90f, 17.13f); lineTo(7.07f, 14.30f); close()
            moveTo(4.85f, 16.24f); lineTo(7.96f, 19.35f); lineTo(8.56f, 18.75f); lineTo(5.45f, 15.64f); close()
        }
        .path(stroke = SolidColor(Color.White), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
            moveTo(10f, 14.2f); lineTo(19f, 5.2f)
        }
        .path(stroke = SolidColor(Color.White), strokeLineWidth = 2.4f, strokeLineCap = StrokeCap.Round) {
            moveTo(18.9f, 5.3f); lineTo(21.3f, 2.9f)
        }
        .path(fill = SolidColor(Color.White)) {
            circle(20.24f, 6.44f, 0.5f)
            circle(20.86f, 5.82f, 0.5f)
            circle(21.48f, 5.2f, 0.5f)
            circle(22.1f, 4.58f, 0.5f)
        }
        .build()
}

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx + r, cy)
    arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx - r, cy)
    close()
}

private fun lineIcon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = draw,
    ).build()

private val DISC = 34.dp
private val SLIDER = 132.dp
private const val EXPLAIN_MS = 4_000L
