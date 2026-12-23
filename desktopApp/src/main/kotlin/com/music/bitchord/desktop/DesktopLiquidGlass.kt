package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.music.bitchord.desktop.backdrop.backdrops.LayerBackdrop
import com.music.bitchord.desktop.backdrop.drawBackdrop
import com.music.bitchord.desktop.backdrop.effects.blur
import com.music.bitchord.desktop.backdrop.effects.colorControls
import com.music.bitchord.desktop.backdrop.effects.lens
import com.music.bitchord.desktop.backdrop.effects.runtimeShaderEffect
import com.music.bitchord.desktop.backdrop.highlight.Highlight
import com.music.bitchord.desktop.backdrop.highlight.HighlightStyle
import com.music.bitchord.desktop.backdrop.internal.MicaEdgeGlowShaderString
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import com.music.bitchord.desktop.backdrop.shadow.Shadow

/** Live window backdrop recorded behind floating Liquid Glass surfaces. */
internal val LocalDesktopBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

private const val LIQUID_VIBRANCY = 1f
private const val LIQUID_LENS_HEIGHT = 0.5f
private const val LIQUID_LENS_AMOUNT = 0.5f
private const val LIQUID_RESOLUTION_SCALE = 0.33f

/**
 * Applies mobile BitChord's refractive Liquid Glass surface ([drawBackdrop] + vibrancy +
 * Gaussian blur + optional rounded-rect lens dispersion + subtle directional highlight + shadow)
 * on Compose Desktop via Skiko, falling back cleanly to frosted Haze or solid fills when
 * Liquid Glass or dynamic blur is turned off.
 */
@Composable
internal fun Modifier.desktopLiquidGlass(
    shape: Shape = RectangleShape,
    area: DesktopBlurArea = DesktopBlurArea.APP_CHROME,
    blurRadiusDp: Float = 8f,
    surfaceOpacity: Float = if (DesktopTheme.isDark) 0.40f else 0.48f,
    saturation: Float = 1f + 0.5f * LIQUID_VIBRANCY,
    contrast: Float = 1f,
    brightness: Float = 0f,
    lensMaxDp: Float = 48f,
    useLens: Boolean = true,
    chromaticAberration: Boolean = true,
    fallbackColor: Color = DesktopBarGlass,
    frostedFallbackAlpha: Float = 0.55f,
    frostedBlurRadiusDp: Float = 30f,
    frostedBackdropBlur: Boolean = false,
    backdropScrim: Color = Color.Transparent,
    highlight: (() -> Highlight?)? = {
        val isDark = DesktopTheme.isDark
        Highlight(
            width = 0.5.dp,
            blurRadius = 0.5.dp,
            alpha = if (isDark) 0.18f else 0.36f,
            style = HighlightStyle.Default(color = Color.White, falloff = 1.5f),
        )
    },
    shadow: (() -> Shadow?)? = {
        Shadow.Default.copy(
            radius = 20.dp,
            color = Color.Black.copy(alpha = if (DesktopTheme.isDark) 0.24f else 0.12f),
        )
    },
): Modifier {
    val allowBlur = DesktopAppearanceSettings.blurEnabled(area)
    if (!allowBlur) {
        return this
            .clip(shape)
            .background(fallbackColor, shape)
            .then(if (highlight != null) Modifier.border(0.5.dp, DesktopBarEdge, shape) else Modifier)
    }

    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val backdrop = LocalDesktopBackdrop.current
    if (!liquidGlassEnabled || backdrop == null || !isRuntimeShaderSupported()) {
        if (frostedBackdropBlur && backdrop != null) {
            val density = LocalDensity.current
            val frostedBlurPx = with(density) { frostedBlurRadiusDp.dp.toPx() } * LIQUID_RESOLUTION_SCALE
            return this.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 1.2f)
                    blur(frostedBlurPx)
                },
                highlight = null,
                shadow = shadow,
                onDrawSurface = {
                    drawRect(color = fallbackColor.copy(alpha = frostedFallbackAlpha), size = size)
                },
                backdropScale = LIQUID_RESOLUTION_SCALE,
            )
        }
        return this
            .clip(shape)
            .desktopFrosted(
                opaque = fallbackColor,
                tintAlpha = frostedFallbackAlpha,
                allowBlur = true,
                blurRadius = frostedBlurRadiusDp.dp,
                scrim = backdropScrim,
            )
            .then(if (highlight != null) Modifier.border(0.5.dp, DesktopBarEdge, shape) else Modifier)
    }

    val density = LocalDensity.current
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * LIQUID_RESOLUTION_SCALE
    val lensHeightPx = with(density) { (LIQUID_LENS_HEIGHT * lensMaxDp).dp.toPx() } * LIQUID_RESOLUTION_SCALE
    val lensAmountPx = with(density) { (LIQUID_LENS_AMOUNT * lensMaxDp).dp.toPx() } * LIQUID_RESOLUTION_SCALE
    val isDark = DesktopTheme.isDark
    val surfaceTintColor = if (isDark) Color(0xFF121212) else Color(0xFFFAFAFA)
    val applyLens = useLens && shape is CornerBasedShape

    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(
                brightness = brightness,
                contrast = contrast,
                saturation = saturation,
            )
            blur(blurPx)
            if (applyLens) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = true,
                    chromaticAberration = chromaticAberration,
                )
            }
        },
        highlight = highlight,
        shadow = shadow,
        onDrawSurface = {
            if (backdropScrim.alpha > 0f) {
                drawRect(color = backdropScrim, size = size)
            }
            drawRect(color = surfaceTintColor.copy(alpha = surfaceOpacity), size = size)
        },
        backdropScale = LIQUID_RESOLUTION_SCALE,
    )
}

/**
 * Renders the docked sidebar ambient color bleed independently of the Liquid Glass toggle.
 *
 * The backdrop node stays attached whenever blur and a backdrop exist so toggling Sidebar glow
 * or Liquid Glass never detaches the node or loses its layout coordinates.
 */
@Composable
internal fun Modifier.desktopSidebarGlow(
    fallbackColor: Color,
    area: DesktopBlurArea = DesktopBlurArea.APP_CHROME,
    blurRadiusDp: Float = 140f,
    surfaceOpacity: Float = if (DesktopTheme.isDark) 0.46f else 0.66f,
    saturation: Float = 1.12f,
    contrast: Float = 0.80f,
    brightness: Float = if (DesktopTheme.isDark) -0.03f else 0f,
): Modifier {
    val allowBlur = DesktopAppearanceSettings.blurEnabled(area)
    val backdrop = LocalDesktopBackdrop.current
    if (!allowBlur || backdrop == null || !isRuntimeShaderSupported()) {
        return this.background(fallbackColor)
    }

    val sidebarGlowEnabled by DesktopAppearanceSettings.sidebarGlow.collectAsState()
    val glowActiveState = rememberUpdatedState(sidebarGlowEnabled)
    val fallbackColorState = rememberUpdatedState(fallbackColor)
    val surfaceTintState = rememberUpdatedState(if (DesktopTheme.isDark) Color(0xFF121212) else Color(0xFFFAFAFA))
    val surfaceOpacityState = rememberUpdatedState(surfaceOpacity)
    val onDrawBackdrop = remember<DrawScope.(DrawScope.() -> Unit) -> Unit> {
        { drawBackdrop -> if (glowActiveState.value) drawBackdrop() }
    }
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * LIQUID_RESOLUTION_SCALE

    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { RectangleShape },
        effects = {
            colorControls(
                brightness = brightness,
                contrast = contrast,
                saturation = saturation,
            )
            blur(blurPx)
        },
        highlight = null,
        shadow = null,
        onDrawBackdrop = onDrawBackdrop,
        onDrawSurface = {
            if (glowActiveState.value) {
                drawRect(color = surfaceTintState.value.copy(alpha = surfaceOpacityState.value), size = size)
            } else {
                drawRect(color = fallbackColorState.value, size = size)
            }
        },
        backdropScale = LIQUID_RESOLUTION_SCALE,
    )
}

/**
 * Draws an alpha-masked card edge-bleed glow over an un-darkened Windows 11 DWM Mica sidebar
 * without applying any tinted fill surface over the native Mica material.
 */
@Composable
internal fun Modifier.desktopMicaEdgeGlow(
    area: DesktopBlurArea = DesktopBlurArea.APP_CHROME,
    blurRadiusDp: Float = 140f,
    saturation: Float = 1.12f,
    contrast: Float = 0.80f,
    brightness: Float = if (DesktopTheme.isDark) -0.03f else 0f,
): Modifier {
    if (!DesktopAppearanceSettings.blurEnabled(area)) return this

    // The glow works independently of Liquid Glass, while the backdrop node stays attached
    // when off so it never loses layout coordinates across toggles.
    val sidebarGlowEnabled by DesktopAppearanceSettings.sidebarGlow.collectAsState()
    val glowActiveState = rememberUpdatedState(sidebarGlowEnabled)
    val onDrawBackdrop = remember<DrawScope.(DrawScope.() -> Unit) -> Unit> {
        { drawBackdrop -> if (glowActiveState.value) drawBackdrop() }
    }
    val backdrop = LocalDesktopBackdrop.current
    val density = LocalDensity.current
    val isDark = DesktopTheme.isDark
    if (backdrop == null || !isRuntimeShaderSupported()) return this
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * LIQUID_RESOLUTION_SCALE

    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { RectangleShape },
        effects = {
            colorControls(
                brightness = brightness,
                contrast = contrast,
                saturation = saturation,
            )
            blur(blurPx)
            runtimeShaderEffect("MicaEdgeGlow", MicaEdgeGlowShaderString, "content") {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("offset", -padding, -padding)
                setFloatUniform("isDark", if (isDark) 1f else 0f)
            }
        },
        highlight = null,
        shadow = null,
        onDrawBackdrop = onDrawBackdrop,
        onDrawSurface = null,
        backdropScale = LIQUID_RESOLUTION_SCALE,
    )
}

/**
 * Shared Apple Music-style dark Liquid Glass material for the fullscreen player chrome,
 * matching [DesktopAlbumAppleTopBar]'s dark glass parameters while keeping white icons
 * legible over artwork/mesh/video backdrops regardless of app light/dark theme.
 */
@Composable
internal fun Modifier.desktopApplePlayerLiquidGlass(
    shape: Shape,
): Modifier {
    val allowBlur = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME)
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val backdrop = LocalDesktopBackdrop.current
    if (!allowBlur || !liquidGlassEnabled || backdrop == null || !isRuntimeShaderSupported()) {
        val fillBrush = Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.13f),
            1.0f to Color.White.copy(alpha = 0.06f),
        )
        val rimBrush = Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.26f),
            0.5f to Color.White.copy(alpha = 0.12f),
            1.0f to Color.White.copy(alpha = 0.18f),
        )
        return this
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.16f), shape)
            .background(fillBrush, shape)
            .border(1.dp, rimBrush, shape)
    }

    val edgeColor = Color.White.copy(alpha = 0.08f)
    return this
        .desktopLiquidGlass(
            shape = shape,
            area = DesktopBlurArea.APP_CHROME,
            blurRadiusDp = 8f,
            surfaceOpacity = 0.08f,
            lensMaxDp = 48f,
            useLens = true,
            chromaticAberration = true,
            fallbackColor = Color(0xFF1C1C1E),
            frostedFallbackAlpha = 0.45f,
            frostedBlurRadiusDp = 30f,
            backdropScrim = Color.White.copy(alpha = 0.11f),
            highlight = {
                Highlight(
                    width = 0.5.dp,
                    blurRadius = 0.5.dp,
                    alpha = 0.22f,
                    style = HighlightStyle.Default(color = Color.White, angle = 45f, falloff = 2.5f),
                )
            },
            shadow = {
                Shadow.Default.copy(
                    radius = 12.dp,
                    color = Color.Black.copy(alpha = 0.22f),
                )
            },
        )
        .border(0.5.dp, edgeColor, shape)
}

/**
 * Theme-aware Liquid Glass surface for PiP controls: dark smoky glass in Dark mode
 * and bright frosted glass in Light mode, falling back cleanly when Liquid Glass is off.
 */
@Composable
internal fun Modifier.desktopPipLiquidGlass(
    shape: Shape,
): Modifier {
    val isDark = DesktopTheme.isDark
    val allowBlur = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME)
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val backdrop = LocalDesktopBackdrop.current
    if (!allowBlur || !liquidGlassEnabled || backdrop == null || !isRuntimeShaderSupported()) {
        return if (isDark) {
            val fillBrush = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.08f),
                1.0f to Color.White.copy(alpha = 0.02f),
            )
            this
                .clip(shape)
                .background(Color(0xFF121419).copy(alpha = 0.62f), shape)
                .background(fillBrush, shape)
                .border(0.8.dp, Color.White.copy(alpha = 0.16f), shape)
        } else {
            this
                .clip(shape)
                .background(Color(0xFFF5F5F7).copy(alpha = 0.72f), shape)
                .border(0.8.dp, Color.White.copy(alpha = 0.52f), shape)
        }
    }

    val edgeColor = Color.White.copy(alpha = if (isDark) 0.14f else 0.42f)
    return this
        .desktopLiquidGlass(
            shape = shape,
            area = DesktopBlurArea.APP_CHROME,
            blurRadiusDp = 10f,
            surfaceOpacity = if (isDark) 0.48f else 0.52f,
            lensMaxDp = 44f,
            useLens = true,
            chromaticAberration = true,
            fallbackColor = if (isDark) Color(0xFF14161B) else Color(0xFFF4F4F6),
            frostedFallbackAlpha = if (isDark) 0.62f else 0.72f,
            frostedBlurRadiusDp = 30f,
            backdropScrim = if (isDark) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.14f),
            highlight = {
                Highlight(
                    width = 0.5.dp,
                    blurRadius = 0.5.dp,
                    alpha = if (isDark) 0.24f else 0.48f,
                    style = HighlightStyle.Default(color = Color.White, angle = 45f, falloff = 2.5f),
                )
            },
            shadow = {
                Shadow.Default.copy(
                    radius = 12.dp,
                    color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.14f),
                )
            },
        )
        .border(0.5.dp, edgeColor, shape)
}
