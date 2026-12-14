package com.music.bitchord.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.desktop.icons.DesktopIcons
import java.awt.Window
import java.nio.file.Files
import java.nio.file.Path as NioPath
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal enum class LinuxWindowControlButton {
    MINIMIZE,
    MAXIMIZE,
    CLOSE,
}

internal enum class LinuxWindowControlStyle {
    GNOME,
    KDE_BREEZE,
}

internal data class LinuxWindowControlLayout(
    val leading: List<LinuxWindowControlButton>,
    val trailing: List<LinuxWindowControlButton>,
) {
    val hasLeading: Boolean get() = leading.isNotEmpty()
    val hasTrailing: Boolean get() = trailing.isNotEmpty()
    val isEmpty: Boolean get() = leading.isEmpty() && trailing.isEmpty()

    companion object {
        val EMPTY = LinuxWindowControlLayout(emptyList(), emptyList())
        val DEFAULT_GNOME = LinuxWindowControlLayout(
            leading = emptyList(),
            trailing = listOf(
                LinuxWindowControlButton.MINIMIZE,
                LinuxWindowControlButton.MAXIMIZE,
                LinuxWindowControlButton.CLOSE,
            ),
        )
        val DEFAULT_KDE = LinuxWindowControlLayout(
            leading = emptyList(),
            trailing = listOf(
                LinuxWindowControlButton.MINIMIZE,
                LinuxWindowControlButton.MAXIMIZE,
                LinuxWindowControlButton.CLOSE,
            ),
        )
    }
}

internal val DEFAULT_KDE_CLOSE_COLOR = Color(0xFFDA4453)

internal data class LinuxWindowControlTheme(
    val style: LinuxWindowControlStyle,
    val layout: LinuxWindowControlLayout,
    val kdeCloseHoverColor: Color = DEFAULT_KDE_CLOSE_COLOR,
) {
    companion object {
        val DEFAULT = LinuxWindowControlTheme(
            style = LinuxWindowControlStyle.GNOME,
            layout = LinuxWindowControlLayout.DEFAULT_GNOME,
        )
    }
}

internal data class DesktopLinuxImmersiveState(
    val active: Boolean,
    val legacyTopBar: Boolean,
    val theme: LinuxWindowControlTheme,
    val titleBarHeight: Dp,
    val leadingInset: Dp,
    val trailingInset: Dp,
    val contentLeadingInset: Dp,
    val pageTrailingInset: Dp,
) {
    companion object {
        val INACTIVE = DesktopLinuxImmersiveState(
            active = false,
            legacyTopBar = false,
            theme = LinuxWindowControlTheme.DEFAULT,
            titleBarHeight = 0.dp,
            leadingInset = 0.dp,
            trailingInset = 0.dp,
            contentLeadingInset = 0.dp,
            pageTrailingInset = 0.dp,
        )
    }
}

internal val LocalDesktopNativeWindow = compositionLocalOf<Window?> { null }

internal val LocalDesktopLinuxImmersive = compositionLocalOf { DesktopLinuxImmersiveState.INACTIVE }

internal object DesktopLinuxCaptionMetrics {
    val TITLE_BAR_HEIGHT: Dp = 48.dp
    val EDGE_PADDING: Dp = 10.dp
    val CLEARANCE_GAP: Dp = 8.dp
    val BUTTON_HIT_SIZE: Dp = 28.dp
    val GNOME_BUTTON_DIAMETER: Dp = 24.dp
    val GNOME_BUTTON_GAP: Dp = 6.dp
    val KDE_BUTTON_DIAMETER: Dp = 22.dp
    val KDE_BUTTON_GAP: Dp = 4.dp

    fun titleBarHeight(uiScalePercent: Int = 100): Dp =
        TITLE_BAR_HEIGHT * (100f / uiScalePercent.coerceAtLeast(1))

    fun buttonGap(style: LinuxWindowControlStyle): Dp =
        if (style == LinuxWindowControlStyle.KDE_BREEZE) KDE_BUTTON_GAP else GNOME_BUTTON_GAP

    fun sideInset(
        buttonCount: Int,
        style: LinuxWindowControlStyle,
        uiScalePercent: Int = 100,
    ): Dp {
        if (buttonCount <= 0) return 0.dp
        val gap = buttonGap(style)
        val raw = EDGE_PADDING + BUTTON_HIT_SIZE * buttonCount + gap * (buttonCount - 1) + CLEARANCE_GAP
        return raw * (100f / uiScalePercent.coerceAtLeast(1))
    }
}

internal fun detectLinuxWindowControlStyle(
    currentDesktop: String? = System.getenv("XDG_CURRENT_DESKTOP"),
    sessionDesktop: String? = System.getenv("XDG_SESSION_DESKTOP"),
    desktopSession: String? = System.getenv("DESKTOP_SESSION"),
    kdeFullSession: String? = System.getenv("KDE_FULL_SESSION"),
    styleOverride: String? = System.getenv("BITCHORD_LINUX_WINDOW_STYLE"),
): LinuxWindowControlStyle {
    when (styleOverride?.trim()?.lowercase()) {
        "kde", "breeze", "kde_breeze" -> return LinuxWindowControlStyle.KDE_BREEZE
        "gnome", "adwaita", "gtk" -> return LinuxWindowControlStyle.GNOME
    }
    if (isKdeDesktop(currentDesktop, kdeFullSession)) return LinuxWindowControlStyle.KDE_BREEZE
    val combined = listOfNotNull(currentDesktop, sessionDesktop, desktopSession)
        .joinToString(":")
        .lowercase()
    if (combined.contains("plasma") || combined.contains("kde")) {
        return LinuxWindowControlStyle.KDE_BREEZE
    }
    return LinuxWindowControlStyle.GNOME
}

internal fun isTilingWindowManager(
    currentDesktop: String? = System.getenv("XDG_CURRENT_DESKTOP"),
    sessionDesktop: String? = System.getenv("XDG_SESSION_DESKTOP"),
    desktopSession: String? = System.getenv("DESKTOP_SESSION"),
): Boolean {
    val tokens = listOfNotNull(currentDesktop, sessionDesktop, desktopSession)
        .flatMap { it.split(':', ',', ';', ' ') }
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
    val tilingWms = setOf("niri", "hyprland", "sway", "i3", "river", "bspwm", "awesome", "dwm", "qtile")
    return tokens.any { it in tilingWms }
}

internal fun parseGtkButtonLayout(raw: String): LinuxWindowControlLayout {
    val cleaned = raw.trim().trim('\'', '"').trim()
    if (cleaned.isEmpty()) return LinuxWindowControlLayout.EMPTY
    val colon = cleaned.indexOf(':')
    val leftRaw = if (colon >= 0) cleaned.substring(0, colon) else cleaned
    val rightRaw = if (colon >= 0) cleaned.substring(colon + 1) else ""

    fun parseSide(side: String): List<LinuxWindowControlButton> = side
        .split(',')
        .mapNotNull { token ->
            when (token.trim().lowercase()) {
                "minimize" -> LinuxWindowControlButton.MINIMIZE
                "maximize" -> LinuxWindowControlButton.MAXIMIZE
                "close" -> LinuxWindowControlButton.CLOSE
                else -> null
            }
        }
        .distinct()

    return LinuxWindowControlLayout(
        leading = parseSide(leftRaw),
        trailing = parseSide(rightRaw),
    )
}

internal fun parseKwinButtonLayout(kwinrc: String?): LinuxWindowControlLayout {
    val leftEntry = kdeIniEntry(kwinrc, "org.kde.kdecoration2", "ButtonsOnLeft")
    val rightEntry = kdeIniEntry(kwinrc, "org.kde.kdecoration2", "ButtonsOnRight")
    val leftRaw = leftEntry ?: "M"
    val rightRaw = rightEntry ?: "IAX"

    fun parseChars(chars: String): List<LinuxWindowControlButton> = chars
        .mapNotNull { ch ->
            when (ch) {
                'I' -> LinuxWindowControlButton.MINIMIZE
                'A' -> LinuxWindowControlButton.MAXIMIZE
                'X' -> LinuxWindowControlButton.CLOSE
                else -> null
            }
        }
        .distinct()

    return LinuxWindowControlLayout(
        leading = parseChars(leftRaw),
        trailing = parseChars(rightRaw),
    )
}

internal fun parseXfwmButtonLayout(raw: String): LinuxWindowControlLayout {
    val cleaned = raw.trim().trim('\'', '"').trim()
    if (cleaned.isEmpty()) return LinuxWindowControlLayout.EMPTY
    val bar = cleaned.indexOf('|')
    val leftRaw = if (bar >= 0) cleaned.substring(0, bar) else cleaned
    val rightRaw = if (bar >= 0) cleaned.substring(bar + 1) else ""

    fun parseSide(side: String): List<LinuxWindowControlButton> = side
        .mapNotNull { ch ->
            when (ch.uppercaseChar()) {
                'H' -> LinuxWindowControlButton.MINIMIZE
                'M' -> LinuxWindowControlButton.MAXIMIZE
                'C' -> LinuxWindowControlButton.CLOSE
                else -> null
            }
        }
        .distinct()

    return LinuxWindowControlLayout(
        leading = parseSide(leftRaw),
        trailing = parseSide(rightRaw),
    )
}

internal fun parseKdeNegativeColor(kdeglobals: String?): Color? {
    val raw = kdeIniEntry(kdeglobals, "Colors:Window", "ForegroundNegative") ?: return null
    val parts = raw.split(',').mapNotNull { it.trim().toIntOrNull() }
    if (parts.size != 3 || parts.any { it !in 0..255 }) return null
    return Color(parts[0] / 255f, parts[1] / 255f, parts[2] / 255f)
}

internal fun parseIniEntry(contents: String?, section: String, key: String): String? =
    kdeIniEntry(contents, section, key)

private fun kdeIniEntry(contents: String?, group: String, key: String): String? {
    var inGroup = false
    var result: String? = null
    contents?.lineSequence()?.forEach { raw ->
        val line = raw.trim().removePrefix("\uFEFF")
        if (line.startsWith('[')) {
            inGroup = line == "[$group]" || line == "[$group][\$i]"
        } else if (inGroup && !line.startsWith('#') && !line.startsWith(';')) {
            val separator = line.indexOf('=')
            if (separator >= 0 && line.substring(0, separator).trim().removeSuffix("[\$i]") == key) {
                result = line.substring(separator + 1).trim()
            }
        }
    }
    return result
}

internal object DesktopLinuxWindowControlsConfig {
    fun probe(): LinuxWindowControlTheme {
        if (!DesktopPlatform.isLinux) return LinuxWindowControlTheme.DEFAULT
        val style = detectLinuxWindowControlStyle()
        val configDir = resolveConfigDirectory()
        val kdeGlobals = readConfigFile(configDir?.resolve("kdeglobals"))
        val kdeCloseColor = parseKdeNegativeColor(kdeGlobals) ?: DEFAULT_KDE_CLOSE_COLOR

        val layoutOverride = System.getenv("BITCHORD_LINUX_BUTTON_LAYOUT")?.trim()
        if (!layoutOverride.isNullOrEmpty()) {
            val layout = when {
                layoutOverride.contains('|') -> parseXfwmButtonLayout(layoutOverride)
                else -> parseGtkButtonLayout(layoutOverride)
            }
            return LinuxWindowControlTheme(style = style, layout = layout, kdeCloseHoverColor = kdeCloseColor)
        }

        val layout = when (style) {
            LinuxWindowControlStyle.KDE_BREEZE -> probeKdeLayout(configDir)
            LinuxWindowControlStyle.GNOME -> probeGtkDesktopLayout(configDir)
        }
        return LinuxWindowControlTheme(
            style = style,
            layout = layout,
            kdeCloseHoverColor = kdeCloseColor,
        )
    }

    private fun resolveConfigDirectory(): NioPath? {
        fun absolutePath(raw: String?): NioPath? = runCatching {
            raw?.takeIf { it.isNotBlank() }?.let(NioPath::of)?.takeIf { it.isAbsolute }
        }.getOrNull()

        absolutePath(System.getenv("XDG_CONFIG_HOME"))?.let { return it }
        // Prefer $HOME over -Duser.home so isolated dev profiles still reflect the user's desktop layout.
        val home = absolutePath(System.getenv("HOME")) ?: absolutePath(System.getProperty("user.home"))
        return home?.resolve(".config")
    }

    private fun readConfigFile(path: NioPath?): String? = runCatching {
        if (path != null && Files.isRegularFile(path)) Files.readString(path) else null
    }.getOrNull()

    private fun probeKdeLayout(configDir: NioPath?): LinuxWindowControlLayout {
        val kwinrc = readConfigFile(configDir?.resolve("kwinrc"))
        val hasLeft = kdeIniEntry(kwinrc, "org.kde.kdecoration2", "ButtonsOnLeft") != null
        val hasRight = kdeIniEntry(kwinrc, "org.kde.kdecoration2", "ButtonsOnRight") != null
        if (hasLeft || hasRight) return parseKwinButtonLayout(kwinrc)

        val kread = listOf("kreadconfig6", "kreadconfig5")
        for (tool in kread) {
            val left = command(tool, "--file", "kwinrc", "--group", "org.kde.kdecoration2", "--key", "ButtonsOnLeft")
            val right = command(tool, "--file", "kwinrc", "--group", "org.kde.kdecoration2", "--key", "ButtonsOnRight")
            if (left != null || right != null) {
                val synthesized = buildString {
                    appendLine("[org.kde.kdecoration2]")
                    left?.let { appendLine("ButtonsOnLeft=${it.trim()}") }
                    right?.let { appendLine("ButtonsOnRight=${it.trim()}") }
                }
                return parseKwinButtonLayout(synthesized)
            }
        }
        return LinuxWindowControlLayout.DEFAULT_KDE
    }

    private fun probeGtkDesktopLayout(configDir: NioPath?): LinuxWindowControlLayout {
        val desktopTokens = listOfNotNull(
            System.getenv("XDG_CURRENT_DESKTOP"),
            System.getenv("XDG_SESSION_DESKTOP"),
            System.getenv("DESKTOP_SESSION"),
        ).joinToString(":").lowercase()

        when {
            desktopTokens.contains("cinnamon") -> {
                command("gsettings", "get", "org.cinnamon.desktop.wm.preferences", "button-layout")
                    ?.let { return parseGtkButtonLayout(it) }
            }
            desktopTokens.contains("mate") -> {
                command("gsettings", "get", "org.mate.Marco.general", "button-layout")
                    ?.let { return parseGtkButtonLayout(it) }
            }
            desktopTokens.contains("xfce") -> {
                command("xfconf-query", "-c", "xfwm4", "-p", "/general/button_layout")
                    ?.let { return parseXfwmButtonLayout(it) }
            }
            else -> {
                command("gsettings", "get", "org.gnome.desktop.wm.preferences", "button-layout")
                    ?.let { return parseGtkButtonLayout(it) }
            }
        }

        val gtk4 = readConfigFile(configDir?.resolve("gtk-4.0/settings.ini"))
        parseIniEntry(gtk4, "Settings", "gtk-decoration-layout")?.let { return parseGtkButtonLayout(it) }

        val gtk3 = readConfigFile(configDir?.resolve("gtk-3.0/settings.ini"))
        parseIniEntry(gtk3, "Settings", "gtk-decoration-layout")?.let { return parseGtkButtonLayout(it) }

        if (isTilingWindowManager()) return LinuxWindowControlLayout.EMPTY
        return LinuxWindowControlLayout.DEFAULT_GNOME
    }

    private fun command(vararg args: String): String? = runCatching {
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        if (!process.waitFor(1200, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            null
        } else if (process.exitValue() != 0) {
            null
        } else {
            process.inputStream.bufferedReader().use { it.readText() }
        }
    }.getOrNull()
}

@Composable
internal fun rememberLinuxWindowControlTheme(
    visible: Boolean,
    windowFocused: Boolean,
): LinuxWindowControlTheme {
    var theme by remember { mutableStateOf(LinuxWindowControlTheme.DEFAULT) }
    LaunchedEffect(visible, windowFocused) {
        if (!DesktopPlatform.isLinux || !visible) return@LaunchedEffect
        theme = withContext(Dispatchers.IO) { DesktopLinuxWindowControlsConfig.probe() }
        while (true) {
            delay(10_000)
            theme = withContext(Dispatchers.IO) { DesktopLinuxWindowControlsConfig.probe() }
        }
    }
    return theme
}

@Composable
internal fun DesktopLinuxCaptionButtonCluster(
    buttons: List<LinuxWindowControlButton>,
    style: LinuxWindowControlStyle,
    isMaximized: Boolean,
    isLeading: Boolean,
    forceLightContent: Boolean,
    kdeCloseHoverColor: Color,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (buttons.isEmpty()) return
    val registry = LocalDesktopTitleBarHitTestRegistry.current
    val captionDensity = LocalDesktopSystemDensity.current ?: LocalDensity.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val isDark = forceLightContent || DesktopTheme.isDark
    val foreground = if (forceLightContent) Color.White else DesktopForeground
    val gap = DesktopLinuxCaptionMetrics.buttonGap(style)
    val startPad = if (isLeading) DesktopLinuxCaptionMetrics.EDGE_PADDING else 0.dp
    val endPad = if (isLeading) 0.dp else DesktopLinuxCaptionMetrics.EDGE_PADDING

    CompositionLocalProvider(LocalDensity provides captionDensity) {
        Row(
            modifier = modifier
                .height(DesktopLinuxCaptionMetrics.TITLE_BAR_HEIGHT)
                .padding(start = startPad, end = endPad),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            buttons.forEachIndexed { index, button ->
                val hitKey = "linux_caption_${if (isLeading) "lead" else "trail"}_$index"
                val label = when (button) {
                    LinuxWindowControlButton.MINIMIZE -> "Minimize"
                    LinuxWindowControlButton.MAXIMIZE -> if (isMaximized) "Restore" else "Maximize"
                    LinuxWindowControlButton.CLOSE -> DesktopStrings["close", "Close"]
                }
                val onClick = when (button) {
                    LinuxWindowControlButton.MINIMIZE -> onMinimize
                    LinuxWindowControlButton.MAXIMIZE -> onToggleMaximize
                    LinuxWindowControlButton.CLOSE -> onClose
                }
                when (style) {
                    LinuxWindowControlStyle.GNOME -> GnomeCaptionButton(
                        button = button,
                        isMaximized = isMaximized,
                        isDark = isDark,
                        windowFocused = windowFocused,
                        label = label,
                        onClick = onClick,
                        modifier = Modifier.registerLinuxCaptionHitTarget(registry, hitKey),
                    )
                    LinuxWindowControlStyle.KDE_BREEZE -> KdeBreezeCaptionButton(
                        button = button,
                        isMaximized = isMaximized,
                        isDark = isDark,
                        foreground = foreground,
                        windowFocused = windowFocused,
                        closeHoverColor = kdeCloseHoverColor,
                        label = label,
                        onClick = onClick,
                        modifier = Modifier.registerLinuxCaptionHitTarget(registry, hitKey),
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.registerLinuxCaptionHitTarget(
    registry: DesktopTitleBarHitTestRegistry?,
    key: String,
): Modifier {
    if (registry == null) return this
    androidx.compose.runtime.DisposableEffect(registry, key) {
        onDispose { registry.interactiveRects.remove(key) }
    }
    return this.onGloballyPositioned { coords ->
        registry.interactiveRects[key] = coords.boundsInWindow()
    }
}

@Composable
private fun GnomeCaptionButton(
    button: LinuxWindowControlButton,
    isMaximized: Boolean,
    isDark: Boolean,
    windowFocused: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    // GNOME Adwaita / libadwaita circular headerbar buttons.
    val targetBg = when {
        pressed -> if (isDark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.21f)
        hovered -> if (isDark) Color.White.copy(alpha = 0.19f) else Color.Black.copy(alpha = 0.14f)
        windowFocused -> if (isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)
        else -> if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)
    }
    val background by animateColorAsState(targetBg, tween(durationMillis = 120), label = "gnomeCaptionBg")
    val iconColor = if (isDark) {
        Color.White.copy(alpha = if (windowFocused) 0.92f else 0.48f)
    } else {
        Color(0xFF2E3436).copy(alpha = if (windowFocused) 0.90f else 0.45f)
    }

    Box(
        modifier = modifier
            .size(DesktopLinuxCaptionMetrics.BUTTON_HIT_SIZE)
            .pointerHoverIcon(PointerIcon.Default)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(DesktopLinuxCaptionMetrics.GNOME_BUTTON_DIAMETER)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(12.dp)) {
                val stroke = 1.5.dp.toPx()
                when (button) {
                    LinuxWindowControlButton.MINIMIZE -> {
                        val y = size.height * 0.72f
                        drawLine(
                            color = iconColor,
                            start = Offset(size.width * 0.22f, y),
                            end = Offset(size.width * 0.78f, y),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Butt,
                        )
                    }
                    LinuxWindowControlButton.MAXIMIZE -> {
                        val inset = if (isMaximized) size.width * 0.28f else size.width * 0.21f
                        val side = size.width - inset * 2f
                        drawRect(
                            color = iconColor,
                            topLeft = Offset(inset, inset),
                            size = Size(side, side),
                            style = Stroke(width = stroke, join = StrokeJoin.Miter),
                        )
                    }
                    LinuxWindowControlButton.CLOSE -> {
                        val start = size.width * 0.25f
                        val end = size.width * 0.75f
                        drawLine(
                            color = iconColor,
                            start = Offset(start, start),
                            end = Offset(end, end),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = iconColor,
                            start = Offset(end, start),
                            end = Offset(start, end),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KdeBreezeCaptionButton(
    button: LinuxWindowControlButton,
    isMaximized: Boolean,
    isDark: Boolean,
    foreground: Color,
    windowFocused: Boolean,
    closeHoverColor: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    val baseInk = foreground.copy(alpha = if (windowFocused) 0.92f else 0.45f)
    val closePressedColor = Color(
        red = (closeHoverColor.red * 0.85f).coerceIn(0f, 1f),
        green = (closeHoverColor.green * 0.85f).coerceIn(0f, 1f),
        blue = (closeHoverColor.blue * 0.85f).coerceIn(0f, 1f),
    )

    // KDE Breeze: transparent at rest, solid circular highlight on hover/press with inverted glyph.
    val targetBg = when {
        button == LinuxWindowControlButton.CLOSE && pressed -> closePressedColor
        button == LinuxWindowControlButton.CLOSE && hovered -> closeHoverColor
        pressed -> foreground.copy(alpha = 0.80f)
        hovered -> foreground.copy(alpha = 0.92f)
        else -> Color.Transparent
    }
    val background by animateColorAsState(targetBg, tween(durationMillis = 100), label = "breezeCaptionBg")
    val iconColor = when {
        button == LinuxWindowControlButton.CLOSE && (hovered || pressed) -> Color.White
        hovered || pressed -> if (isDark) Color(0xFF1E1E1E) else Color.White
        else -> baseInk
    }

    Box(
        modifier = modifier
            .size(DesktopLinuxCaptionMetrics.BUTTON_HIT_SIZE)
            .pointerHoverIcon(PointerIcon.Default)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(DesktopLinuxCaptionMetrics.KDE_BUTTON_DIAMETER)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(11.dp)) {
                val stroke = 1.35.dp.toPx()
                when (button) {
                    LinuxWindowControlButton.MINIMIZE -> {
                        val path = Path().apply {
                            moveTo(size.width * 0.16f, size.height * 0.34f)
                            lineTo(size.width * 0.50f, size.height * 0.68f)
                            lineTo(size.width * 0.84f, size.height * 0.34f)
                        }
                        drawPath(
                            path = path,
                            color = iconColor,
                            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    LinuxWindowControlButton.MAXIMIZE -> {
                        if (isMaximized) {
                            val path = Path().apply {
                                moveTo(size.width * 0.50f, size.height * 0.14f)
                                lineTo(size.width * 0.86f, size.height * 0.50f)
                                lineTo(size.width * 0.50f, size.height * 0.86f)
                                lineTo(size.width * 0.14f, size.height * 0.50f)
                                close()
                            }
                            drawPath(
                                path = path,
                                color = iconColor,
                                style = Stroke(width = stroke, join = StrokeJoin.Round),
                            )
                        } else {
                            val path = Path().apply {
                                moveTo(size.width * 0.16f, size.height * 0.66f)
                                lineTo(size.width * 0.50f, size.height * 0.32f)
                                lineTo(size.width * 0.84f, size.height * 0.66f)
                            }
                            drawPath(
                                path = path,
                                color = iconColor,
                                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                    LinuxWindowControlButton.CLOSE -> {
                        val start = size.width * 0.24f
                        val end = size.width * 0.76f
                        drawLine(
                            color = iconColor,
                            start = Offset(start, start),
                            end = Offset(end, end),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = iconColor,
                            start = Offset(end, start),
                            end = Offset(start, end),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared top header band used on Linux desktop pages when immersive titlebar controls are active,
 * keeping every page title aligned horizontally with the window controls and shifted clear of them.
 */
@Composable
internal fun DesktopImmersivePageHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val immersive = LocalDesktopLinuxImmersive.current
    val headerHeight = if (immersive.active) immersive.titleBarHeight else 48.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .padding(
                start = DesktopPageGutter + immersive.contentLeadingInset,
                end = DesktopPageGutter + immersive.pageTrailingInset,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(34.dp)
                    .registerTitleBarInteractive("header_back"),
            ) {
                Icon(
                    DesktopIcons.Navigation.ArrowBack,
                    contentDescription = DesktopStrings["back", "Back"],
                    tint = DesktopForeground,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Row(
            modifier = Modifier.registerTitleBarInteractive("header_actions"),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
}
