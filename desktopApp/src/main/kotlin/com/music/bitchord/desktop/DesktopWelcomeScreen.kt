package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.bitchord_logo_original
import bitchord.desktopapp.generated.resources.logo
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.math.cos
import kotlin.math.sin

internal const val DISCORD_INVITE_URL = "https://discord.gg/YqCYWg4aMx"

/**
 * First-run intro: one continuous logo move, then title, subtitle and staggered actions.
 * All surfaces and buttons reuse the desktop's existing Compose components and theme.
 */
@Composable
internal fun DesktopWelcomeScreen(
    youtubeConnected: Boolean,
    spotifyConnected: Boolean,
    busy: String?,
    error: String?,
    onYouTube: () -> Unit,
    onSpotify: () -> Unit,
    onFinish: () -> Unit,
) {
    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val logoMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val glowMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val titleMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val subtitleMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val youtubeMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val spotifyMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val finishMotion = remember { Animatable(if (reduceMotion) 1f else 0f) }
    var glowTimeSec by remember { mutableFloatStateOf(0f) }
    val ease = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            listOf(logoMotion, glowMotion, titleMotion, subtitleMotion, youtubeMotion, spotifyMotion, finishMotion)
                .forEach { it.snapTo(1f) }
        } else {
            // Keep the continuous sinusoidal glow running so its fade-in has zero jump.
            launch {
                val startNanos = withFrameNanos { it }
                while (isActive) {
                    withFrameNanos { now ->
                        glowTimeSec = (now - startNanos) / 1_000_000_000f
                    }
                }
            }
            // The BitChord mark stands alone first, then shrinks and rises in *one* motion.
            delay(1200)
            launch { logoMotion.animateTo(1f, tween(1550, easing = ease)) }
            launch { glowMotion.animateTo(1f, tween(1100, easing = ease)) }
            delay(1220)
            launch { titleMotion.animateTo(1f, tween(740, easing = ease)) }
            delay(170)
            launch { subtitleMotion.animateTo(1f, tween(740, easing = ease)) }
            delay(160)
            launch { youtubeMotion.animateTo(1f, tween(740, easing = ease)) }
            delay(130)
            launch { spotifyMotion.animateTo(1f, tween(740, easing = ease)) }
            delay(130)
            launch { finishMotion.animateTo(1f, tween(740, easing = ease)) }
        }
    }

    // Use existing modal chrome. The intro can only be dismissed via its action, never by
    // clicking outside or pressing Escape, so a new listener doesn't accidentally miss it.
    DesktopDialogPanel(onDismiss = {}, maxWidth = 460) {
        Box(Modifier.fillMaxWidth().heightIn(min = 445.dp).clipToBounds(), contentAlignment = Alignment.TopCenter) {
            val isLight = DesktopTheme.isLight
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = glowMotion.value },
            ) {
                drawWelcomeTopGlow(glowTimeSec, isLight)
            }
            Image(
                // The new dark app icon keeps the white mark visible on light surfaces.
                // Dark mode keeps the original white waveform used by the approved prototype.
                painter = painterResource(
                    if (DesktopTheme.isLight) Res.drawable.logo else Res.drawable.bitchord_logo_original
                ),
                contentDescription = "BitChord",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 22.dp)
                    .size(width = 130.dp, height = 95.dp)
                    .graphicsLayer {
                        val progress = logoMotion.value
                        val scale = 1f - 0.57f * progress
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - progress) * 155.dp.toPx()
                    },
            )
            Column(
                Modifier.fillMaxWidth()
                    .padding(start = 26.dp, end = 26.dp, top = 113.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Welcome to BitChord",
                    style = MaterialTheme.typography.headlineMedium,
                    color = DesktopForeground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .alpha(titleMotion.value)
                        .graphicsLayer { translationY = (1f - titleMotion.value) * 17.dp.toPx() },
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    "Your music, your way. Let's get you connected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .alpha(subtitleMotion.value)
                        .graphicsLayer { translationY = (1f - subtitleMotion.value) * 14.dp.toPx() },
                )
                Spacer(Modifier.height(33.dp))
                WelcomeAction(
                    text = when {
                        youtubeConnected -> "✓  YouTube Music Connected"
                        busy == "youtube" -> "Connecting YouTube Music…"
                        else -> "Connect YouTube Music"
                    },
                    connected = youtubeConnected,
                    enabled = busy == null && !youtubeConnected && youtubeMotion.value >= 0.99f,
                    progress = youtubeMotion.value,
                    onClick = onYouTube,
                )
                Spacer(Modifier.height(12.dp))
                WelcomeAction(
                    text = when {
                        spotifyConnected -> "✓  Spotify Connected"
                        busy == "spotify" -> "Connecting Spotify…"
                        else -> "Connect Spotify"
                    },
                    connected = spotifyConnected,
                    enabled = busy == null && !spotifyConnected && spotifyMotion.value >= 0.99f,
                    progress = spotifyMotion.value,
                    onClick = onSpotify,
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.fillMaxWidth()
                        .alpha(finishMotion.value)
                        .graphicsLayer { translationY = (1f - finishMotion.value) * 16.dp.toPx() },
                ) {
                    OutlinedButton(
                        onClick = onFinish,
                        enabled = busy == null && finishMotion.value >= 0.99f,
                        modifier = Modifier.fillMaxWidth().height(49.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(if (youtubeConnected || spotifyConnected) "Start Listening" else "Skip For Now")
                    }
                }
                Spacer(Modifier.height(13.dp))
                when {
                    busy != null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = DesktopForeground,
                        )
                        Text(
                            "Finish signing in in the browser window",
                            color = DesktopSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    error != null -> Text(
                        error,
                        color = DesktopDestructive,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                    else -> Text(
                        "You can connect both accounts later in Settings.",
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.alpha(finishMotion.value),
                    )
                }
                Spacer(Modifier.height(10.dp))
                val discordBg = if (DesktopTheme.isLight) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.06f)
                val discordBorder = if (DesktopTheme.isLight) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.12f)
                Row(
                    Modifier
                        .alpha(finishMotion.value)
                        .clip(CircleShape)
                        .background(discordBg)
                        .border(0.75.dp, discordBorder, CircleShape)
                        .clickable(enabled = busy == null && finishMotion.value >= 0.99f, role = Role.Button) {
                            DesktopExternalLinks.open(DISCORD_INVITE_URL)
                        }
                        .testTag("welcome-discord-pill")
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = DiscordMarkVector,
                        contentDescription = null,
                        tint = Color(0xFF5865F2),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        "Join our Discord server",
                        color = DesktopForeground.copy(alpha = 0.88f),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawWelcomeTopGlow(t: Float, isLight: Boolean) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val ampX = w * 0.27f
    val ampY = h * 0.07f

    val c1 = Offset(w * 0.50f + sin(t * 0.55f) * ampX, h * 0.10f + cos(t * 0.42f) * ampY)
    val r1 = w * (0.44f + sin(t * 0.37f) * 0.05f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFA2D48).copy(alpha = if (isLight) 0.22f else 0.36f),
                Color(0xFFEC4899).copy(alpha = if (isLight) 0.10f else 0.16f),
                Color.Transparent,
            ),
            center = c1,
            radius = r1,
        ),
        radius = r1,
        center = c1,
    )

    val c2 = Offset(w * 0.50f + cos(t * 0.46f + 1.1f) * ampX, h * 0.14f + sin(t * 0.38f + 0.6f) * ampY)
    val r2 = w * (0.44f + cos(t * 0.41f) * 0.05f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF38BDF8).copy(alpha = if (isLight) 0.20f else 0.30f),
                Color(0xFF6366F1).copy(alpha = if (isLight) 0.13f else 0.20f),
                Color.Transparent,
            ),
            center = c2,
            radius = r2,
        ),
        radius = r2,
        center = c2,
    )

    val c3 = Offset(w * 0.50f + sin(t * 0.63f + 2.3f) * (w * 0.19f), h * 0.18f + cos(t * 0.51f + 1.5f) * ampY)
    val r3 = w * (0.40f + sin(t * 0.44f) * 0.04f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFA855F7).copy(alpha = if (isLight) 0.17f else 0.28f),
                Color.Transparent,
            ),
            center = c3,
            radius = r3,
        ),
        radius = r3,
        center = c3,
    )
}

private val DiscordMarkVector: ImageVector by lazy {
    val pathData = PathParser().parsePathString(
        "M20.317 4.37a19.791 19.791 0 0 0-4.885-1.515.074.074 0 0 0-.079.037c-.21.375-.444.864-.608 1.25a18.27 18.27 0 0 0-5.487 0 12.64 12.64 0 0 0-.617-1.25.077.077 0 0 0-.079-.037A19.736 19.736 0 0 0 3.677 4.37a.07.07 0 0 0-.032.027C.533 9.046-.32 13.58.099 18.057a.082.082 0 0 0 .031.057 19.9 19.9 0 0 0 5.993 3.03.078.078 0 0 0 .084-.028c.462-.63.874-1.295 1.226-1.994.021-.041.001-.09-.041-.106a13.107 13.107 0 0 1-1.872-.892.077.077 0 0 1-.008-.128 10.2 10.2 0 0 0 .372-.292.074.074 0 0 1 .077-.01c3.928 1.793 8.18 1.793 12.061 0a.074.074 0 0 1 .078.01c.12.098.246.198.373.292a.077.077 0 0 1-.006.127 12.299 12.299 0 0 1-1.873.892.077.077 0 0 0-.041.107c.36.698.772 1.362 1.225 1.993a.076.076 0 0 0 .084.028 19.839 19.839 0 0 0 6.002-3.03.077.077 0 0 0 .032-.054c.5-5.177-.838-9.674-3.549-13.66a.061.061 0 0 0-.031-.028z",
    ).toNodes()
    ImageVector.Builder(
        name = "DiscordMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = pathData,
        fill = androidx.compose.ui.graphics.SolidColor(Color.White),
    ).build()
}

@Composable
private fun WelcomeAction(
    text: String,
    connected: Boolean,
    enabled: Boolean,
    progress: Float,
    onClick: () -> Unit,
) {
    val light = DesktopTheme.isLight
    val connectedBackground = if (light) Color(0xFFE3F3E8) else Color(0xFF254A37)
    val connectedForeground = if (light) Color(0xFF1D653E) else Color(0xFFB8F4CF)
    Box(
        Modifier.fillMaxWidth()
            .alpha(progress)
            .graphicsLayer { translationY = (1f - progress) * 20.dp.toPx() },
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(49.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (connected) connectedBackground else DesktopAccent,
                contentColor = if (connected) connectedForeground else DesktopOnAccent,
                disabledContainerColor = if (connected) connectedBackground else DesktopTheme.palette.surfaceRaised,
                disabledContentColor = if (connected) connectedForeground else DesktopSecondary,
            ),
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}
