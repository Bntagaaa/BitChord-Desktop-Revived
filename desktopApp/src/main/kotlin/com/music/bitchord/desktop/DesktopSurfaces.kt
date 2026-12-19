package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.handCursor
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable as plainClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.desktop.icons.DesktopIcons
import kotlinx.coroutines.launch
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

// The look every modal card in the app shares.

/** The card fill. */
internal val DesktopCardFill: Color get() = DesktopTheme.palette.cardFill

/** A block inside a card — a settings group — lifted just off the fill. */
internal val DesktopCardInsetFill: Color get() = DesktopTheme.palette.cardInsetFill

/** The hairline that bounds a card, and separates one row from the next. */
internal val DesktopCardEdge: Color get() = DesktopTheme.palette.cardEdge

/** What a row reads at while the pointer is on it. */
internal val DesktopRowHover: Color get() = DesktopTheme.palette.rowHover

/** The scrim a modal card sits on. */
internal val DesktopScrim: Color get() = DesktopTheme.palette.scrim

/** Card, hairline and all. */
internal fun Modifier.desktopCard(shape: Shape): Modifier =
    clip(shape).background(DesktopCardFill).border(0.5.dp, DesktopCardEdge, shape)

/** A block of rows inside a card. */
internal fun Modifier.desktopCardInset(shape: Shape): Modifier =
    clip(shape).background(DesktopCardInsetFill).border(0.5.dp, DesktopCardEdge, shape)

/** A popup card separator. Settings groups supply their own inset dividers. */
@Composable
internal fun DesktopCardRule(modifier: Modifier = Modifier) {
    if (LocalDesktopPanelIsPage.current) return
    HorizontalDivider(modifier, thickness = 0.5.dp, color = DesktopCardEdge)
}

/**
 * Whether the panels drawn here are pages of Settings rather than cards over the page. Provided by
 * the Settings host, so the same screen is a card from the player and a page from Settings.
 */
internal val LocalDesktopPanelIsPage = staticCompositionLocalOf { false }

/** The margin either side of a page of Settings: every title, heading and row starts on it. */
internal val DesktopSettingsPageGutter = 28.dp

/**
 * How wide Settings and its pages run: the width the Settings card had, so a page in a wide window
 * reads as a column of rows rather than rows stretched to the window's edges.
 */
internal val DesktopSettingsPageWidth = 840.dp

internal val LocalDesktopSettingsTitleInsets = staticCompositionLocalOf { 0.dp to 0.dp }

/** A page of Settings: a column down the middle of the page area, as tall as the area. */
@Composable
internal fun DesktopSettingsPageFrame(
    content: @Composable ColumnScope.() -> Unit,
) {
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val gutter = if (maxWidth < 500.dp) 16.dp else DesktopSettingsPageGutter
        val sideSlack = ((maxWidth - DesktopSettingsPageWidth) / 2f).coerceAtLeast(0.dp)
        val extraStart = if (linuxHeaderActive) (linuxImmersive.contentLeadingInset - sideSlack - gutter).coerceAtLeast(0.dp) else 0.dp
        val extraEnd = if (linuxHeaderActive) (linuxImmersive.pageTrailingInset - sideSlack - gutter).coerceAtLeast(0.dp) else 0.dp
        CompositionLocalProvider(LocalDesktopSettingsTitleInsets provides (extraStart to extraEnd)) {
            Column(
                Modifier
                    .widthIn(max = DesktopSettingsPageWidth)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = gutter),
                content = content,
            )
        }
    }
}

/**
 * The part of a panel that scrolls. On a card it stops at [cardMax] so the card stays a card; on a
 * page it takes whatever the page has left below the heading and above the actions, which stay
 * where they are rather than scrolling away with the rows. [fill] gives a page the whole of it even
 * while its rows are few.
 */
@Composable
internal fun ColumnScope.desktopPanelBody(
    cardMax: Dp,
    cardMin: Dp = 0.dp,
    fill: Boolean = false,
): Modifier = if (LocalDesktopPanelIsPage.current) {
    Modifier.weight(1f, fill = fill)
} else {
    Modifier.heightIn(min = cardMin, max = cardMax)
}

/**
 * A panel's own side inset: [card] on a card, none on a page, where the page's gutter is the inset
 * and the rows line up under the title.
 */
@Composable
internal fun panelInset(card: Dp): Dp = if (LocalDesktopPanelIsPage.current) 0.dp else card

/**
 * A row's tap. On a page the row does not light up under the pointer — only its switch, slider or
 * chip does; on a card it keeps the usual wash.
 */
@Composable
internal fun Modifier.desktopRowClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    // Settings, panels and dialog rows all receive the same faint animated hover.
    // The previous page-only exception made much of Settings feel inert.
    val hoverAlpha = if (LocalDesktopPanelIsPage.current) 0.045f else 0.06f
    return this
        .then(if (enabled) Modifier.desktopHoverFill(alpha = hoverAlpha) else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}

/**
 * The dialog shell: the same card the song menu is drawn on — or, inside Settings, a page of it.
 *
 * [popup] keeps it a card even there, for a prompt a page opens over itself.
 */
@Composable
internal fun DesktopDialogPanel(
    onDismiss: () -> Unit,
    maxWidth: Int,
    popup: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    DesktopDialogPanel(onDismiss, maxWidth, popup, dismissOnEscape = false, content = content)
}

/** Opt-in dismissal keeps existing positional callers and unrelated dialog behavior unchanged. */
@Composable
internal fun DesktopDialogPanel(
    onDismiss: () -> Unit,
    maxWidth: Int,
    popup: Boolean = false,
    dismissOnEscape: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!popup && LocalDesktopPanelIsPage.current) {
        DesktopSettingsPageFrame(content = content)
        return
    }
    DesktopMinimalGlassDialogFrame(
        onDismiss = onDismiss,
        maxWidth = maxWidth.dp,
        dismissOnEscape = dismissOnEscape,
        contentPadding = PaddingValues(bottom = 8.dp),
    ) { _ ->
        // A prompt opened from a page is a card, and so is anything it opens in turn.
        CompositionLocalProvider(LocalDesktopPanelIsPage provides false) {
            content()
        }
    }
}

/** Audio Output's visual shell, also used by Quick Search and Keyboard Shortcuts. */
@Composable
internal fun DesktopFlyoutCard(
    modifier: Modifier = Modifier,
    onBackgroundClick: () -> Unit = {},
    /** Quick Search gets its own blur preference; unrelated dialogs remain opaque. */
    frosted: Boolean = false,
    /** Modernized modal dialogs share the New playlist glass shell. */
    glass: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val decoration = when {
        frosted -> modifier.desktopDialogGlass(shape, scrim = DesktopScrim, area = DesktopBlurArea.QUICK_SEARCH)
        glass -> modifier.desktopDialogGlass(shape, scrim = DesktopScrim)
        else -> modifier.desktopCard(shape)
    }
    Box(decoration) {
        // A separate pointer-only sibling: clicking content cannot dismiss the backdrop or leave
        // keyboard focus on a decorative panel that will be removed when the flyout closes.
        Box(
            Modifier.matchParentSize().focusProperties { canFocus = false }
                .plainClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBackgroundClick,
                ),
        )
        content()
    }
}

@Composable
internal fun DesktopFlyoutBackdrop(onDismiss: () -> Unit, blockScroll: Boolean = false) {
    Box(
        Modifier.fillMaxSize().background(DesktopScrim)
            .focusProperties { canFocus = false }
            .plainClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .pointerInput(blockScroll) {
                if (blockScroll) awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.type == PointerEventType.Scroll) event.changes.forEach { it.consume() }
                    }
                }
            },
    )
}

/** Input and results share a focus lifetime, so a row can finish its click. */
internal fun Modifier.desktopSearchFocus(session: DesktopSearchSession<*>): Modifier =
    onFocusChanged { if (!it.hasFocus) session.dismissSuggestions() }.focusGroup()

/** Search captures its landing as a sibling, never the subtree containing this effect. */
@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.desktopSearchGlass(
    haze: HazeState,
    shape: Shape,
    reduceBlur: Boolean,
    samplingScale: Float = 0.5f,
): Modifier {
    val fill = DesktopSearchFill
    val surface = if (reduceBlur) {
        Modifier.background(fill)
    } else {
        // Paint underneath the effect, so an unattached/unsupported source cannot flash clear.
        // The effect still paints its blurred sibling sources over this base.
        Modifier.background(fill).hazeEffect(state = haze) {
            blurEnabled = true
            backgroundColor = fill
            blurRadius = 32.dp
            inputScale = HazeInputScale.FixedVisual(samplingScale)
            tints = listOf(HazeTint(fill.copy(alpha = 0.82f)))
            fallbackTint = HazeTint(fill)
            noiseFactor = 0f
        }
    }
    return clip(shape).then(surface).border(0.5.dp, DesktopBarEdge, shape)
}

/** Shared appearance for desktop dropdown menus; actions retain their existing focus handling. */
@Composable
internal fun DesktopDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.desktopMenuGlass(shape),
        shape = shape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        content = content,
    )
}

/** Compact, consistent rows for desktop dropdowns (sort, language and display-scale choices). */
@Composable
internal fun DesktopDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    androidx.compose.material3.DropdownMenuItem(
        text = {
            ProvideTextStyle(
                MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                content = text,
            )
        },
        onClick = onClick,
        trailingIcon = trailingIcon,
        modifier = Modifier.height(32.dp).handCursor(),
        contentPadding = PaddingValues(horizontal = 10.dp),
    )
}

/**
 * Disables Compose Desktop's extra 60% dialog scrim because [DesktopDialogFrame] already
 * paints its own 50% click-to-dismiss scrim matching [desktopDialogGlass].
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun desktopDialogProperties(
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
): DialogProperties = DialogProperties(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    usePlatformDefaultWidth = false,
    scrimColor = Color.Transparent,
)

/**
 * Shared modal frame matching the modernized "New playlist" dialog style:
 * glass surface, 20.dp rounded corners, and a click-to-dismiss scrim.
 */
@Composable
internal fun DesktopDialogFrame(
    onDismiss: () -> Unit,
    maxWidth: Dp = 368.dp,
    dismissOnEscape: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    DesktopMinimalGlassDialogFrame(
        onDismiss = onDismiss,
        maxWidth = maxWidth,
        dismissOnEscape = dismissOnEscape,
        contentPadding = PaddingValues(bottom = 8.dp),
    ) { _ ->
        content()
    }
}

@Composable
internal fun DesktopDialogHeading(title: String, subtitle: String = "") {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = DesktopForeground,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp),
    )
    if (subtitle.isNotBlank()) {
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = DesktopForeground.copy(alpha = 0.78f),
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 6.dp),
        )
    }
}

@Composable
internal fun DesktopDialogSectionHeading(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = DesktopForeground.copy(alpha = 0.72f),
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
internal fun DesktopDialogError(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = DesktopAccent,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp),
    )
}

/** Filled rounded input field matching the "New playlist" dialog. */
@Composable
internal fun DesktopDialogField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 22.dp,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
) {
    val fieldShape = RoundedCornerShape(12.dp)
    val fieldFill = if (DesktopTheme.isDark) {
        Color.Black.copy(alpha = if (enabled) 0.34f else 0.18f)
    } else {
        DesktopForeground.copy(alpha = if (enabled) 0.08f else 0.04f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .clip(fieldShape)
            .background(fieldFill)
            .border(0.5.dp, DesktopForeground.copy(alpha = 0.18f), fieldShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopForeground.copy(alpha = 0.62f),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = DesktopForeground),
                cursorBrush = SolidColor(DesktopAccent),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty() && enabled) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    DesktopIcons.Actions.Close,
                    DesktopStrings["clear", "Clear"],
                    tint = DesktopForeground.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

internal val LocalDesktopDialogDismiss = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun DesktopDialogButtons(
    busy: Boolean = false,
    confirmLabel: String,
    confirmEnabled: Boolean = true,
    dismissLabel: String? = DesktopStrings["cancel", "Cancel"],
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val animatedDismiss = LocalDesktopDialogDismiss.current ?: onDismiss
    val effectiveConfirm = if (dismissLabel == null) (LocalDesktopDialogDismiss.current ?: onConfirm) else onConfirm
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        DesktopMinimalGlassDialogButtons(
            busy = busy,
            confirmLabel = confirmLabel,
            confirmEnabled = confirmEnabled,
            dismissLabel = dismissLabel,
            destructive = destructive,
            onConfirm = effectiveConfirm,
            onDismiss = animatedDismiss,
        )
    }
}

@Stable
internal class DesktopModalPortalState {
    private val entries = mutableStateMapOf<Any, @Composable () -> Unit>()
    val hasEntries: Boolean get() = entries.isNotEmpty()

    fun set(key: Any, content: @Composable () -> Unit) {
        entries[key] = content
    }

    fun remove(key: Any) {
        entries.remove(key)
    }

    fun openDetached(content: @Composable (dismiss: () -> Unit) -> Unit) {
        val key = Any()
        entries[key] = {
            content { entries.remove(key) }
        }
    }

    @Composable
    fun Content() {
        CompositionLocalProvider(LocalInsideDesktopModalPortal provides true) {
            entries.entries.forEach { (entryKey, content) ->
                key(entryKey) {
                    content()
                }
            }
        }
    }
}

internal val LocalDesktopModalPortal = staticCompositionLocalOf<DesktopModalPortalState?> { null }
internal val LocalInsideDesktopModalPortal = staticCompositionLocalOf { false }

/**
 * Projects modal overlays into the root overlay layer above [appBackdrop] / [playerBackdrop]
 * so in-page dialogs never draw recursively into a recording backdrop or spawn extra AWT Dialogs.
 */
@Composable
internal fun DesktopModalPortal(content: @Composable () -> Unit) {
    val portal = LocalDesktopModalPortal.current
    if (portal == null) {
        content()
        return
    }
    val entryKey = remember { Any() }
    SideEffect { portal.set(entryKey, content) }
    DisposableEffect(portal, entryKey) {
        onDispose { portal.remove(entryKey) }
    }
}

internal val MinimalGlassOpenEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)
internal val MinimalGlassCloseEasing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

/**
 * Compact macOS Tahoe-inspired modal frame using the branch's existing [desktopDialogGlass]
 * surface and a zero-recomposition Minimal Glass scale/fade transition.
 */
@Composable
internal fun DesktopMinimalGlassDialogFrame(
    onDismiss: () -> Unit,
    canDismiss: () -> Boolean = { true },
    maxWidth: Dp = 356.dp,
    dismissOnEscape: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.(requestDismiss: () -> Unit) -> Unit,
) {
    if (LocalDesktopModalPortal.current != null && !LocalInsideDesktopModalPortal.current) {
        DesktopModalPortal {
            DesktopMinimalGlassDialogFrame(
                onDismiss = onDismiss,
                canDismiss = canDismiss,
                maxWidth = maxWidth,
                dismissOnEscape = dismissOnEscape,
                contentPadding = contentPadding,
                content = content,
            )
        }
        return
    }
    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val closingRef = remember { booleanArrayOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            progress.snapTo(1f)
        } else if (!closingRef[0]) {
            progress.animateTo(1f, tween(durationMillis = 240, easing = MinimalGlassOpenEasing))
        }
    }

    val requestDismiss: () -> Unit = {
        if (!closingRef[0] && canDismiss()) {
            if (reduceMotion) {
                onDismiss()
            } else {
                closingRef[0] = true
                scope.launch {
                    progress.animateTo(0f, tween(durationMillis = 160, easing = MinimalGlassCloseEasing))
                    onDismiss()
                }
            }
        }
    }

    DesktopRegisterFlyout(
        layer = DesktopFlyoutLayer.DIALOG,
        onDismiss = if (dismissOnEscape) requestDismiss else null,
    )

    val scrimColor = Color.Black.copy(alpha = 0.54f)
    val panelScrim = Color.Black.copy(alpha = if (DesktopTheme.isDark) 0.48f else 0.14f)
    val panelForegroundTint = if (DesktopTheme.isDark) {
        Color(0xFF232225).copy(alpha = 0.42f)
    } else {
        Color(0xFFF6F7FA).copy(alpha = 0.54f)
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value }
                .background(scrimColor)
                .focusProperties { canFocus = false }
                .plainClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = requestDismiss,
                ),
        )
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .padding(16.dp)
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .graphicsLayer {
                    val v = progress.value
                    val startScale = if (closingRef[0]) 0.97f else 0.965f
                    alpha = v.coerceAtLeast(0.01f)
                    val s = lerp(startScale, 1f, v)
                    scaleX = s
                    scaleY = s
                },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .desktopDialogGlass(shape, scrim = panelScrim)
                    .background(panelForegroundTint, shape),
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .focusProperties { canFocus = false }
                        .plainClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                )
                CompositionLocalProvider(LocalDesktopDialogDismiss provides requestDismiss) {
                    Column(
                        modifier = Modifier.padding(contentPadding),
                        content = { content(requestDismiss) },
                    )
                }
            }
        }
    }
}

/**
 * Equal-width 50/50 borderless capsule action buttons matching the macOS Tahoe alert layout.
 */
@Composable
internal fun DesktopMinimalGlassDialogButtons(
    busy: Boolean = false,
    confirmLabel: String,
    confirmEnabled: Boolean = true,
    dismissLabel: String? = DesktopStrings["cancel", "Cancel"],
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val active = confirmEnabled && !busy
    val confirmFill = when {
        active && destructive -> DesktopDestructive.copy(alpha = 0.24f)
        active -> DesktopAccent.copy(alpha = 0.28f)
        DesktopTheme.isDark -> Color.Black.copy(alpha = 0.26f)
        else -> DesktopForeground.copy(alpha = 0.08f)
    }
    val confirmText = when {
        active && destructive -> DesktopDestructive
        active -> DesktopAccent
        else -> DesktopForeground.copy(alpha = 0.58f)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dismissLabel != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(DesktopForeground.copy(alpha = 0.16f))
                    .alpha(if (busy) 0.5f else 1f)
                    .clickable(enabled = !busy, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    dismissLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopForeground,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(CircleShape)
                .background(confirmFill)
                .clickable(enabled = active, onClick = onConfirm),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        color = if (destructive) DesktopDestructive else DesktopAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    confirmLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = confirmText,
                )
            }
        }
    }
}
