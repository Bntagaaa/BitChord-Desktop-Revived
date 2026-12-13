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
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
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
                val uriHandler = LocalUriHandler.current
                val discordBg = if (DesktopTheme.isLight) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.06f)
                val discordBorder = if (DesktopTheme.isLight) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.12f)
                Row(
                    Modifier
                        .alpha(finishMotion.value)
                        .clip(CircleShape)
                        .background(discordBg)
                        .border(0.75.dp, discordBorder, CircleShape)
                        .clickable(enabled = busy == null && finishMotion.value >= 0.99f, role = Role.Button) {
                            runCatching { uriHandler.openUri(DISCORD_INVITE_URL) }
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
        "M20.317,4.3698C18.7632,3.6566 17.1166,3.1458 15.4319,2.8546C15.4015,2.8489 15.3683,2.8646 15.3534,2.8917C15.1424,3.267 14.9087,3.7565 14.7451,4.1412C12.9004,3.865 11.0651,3.865 9.2583,4.1412C9.0947,3.7479 8.8525,3.267 8.6406,2.8917C8.625,2.8652 8.5924,2.8499 8.5621,2.8547C6.8773,3.1453 5.2305,3.6559 3.6769,4.3697C3.6637,4.3753 3.6523,4.3852 3.6448,4.3974C0.5334,9.0458 -0.319,13.5799 0.0992,18.0578C0.1016,18.0797 0.1131,18.1004 0.1304,18.1139C2.1832,19.6215 4.1717,20.5367 6.1233,21.1433C6.1534,21.1523 6.1885,21.1408 6.2075,21.1157C6.6691,20.4853 7.0806,19.8205 7.4335,19.1215C7.4432,19.1024 7.4443,19.0792 7.4364,19.0593C7.4286,19.0394 7.412,19.0232 7.3919,19.0158C6.7391,18.7682 6.1176,18.4663 5.5197,18.1235C5.498,18.1108 5.4833,18.0868 5.4818,18.0617C5.4803,18.0366 5.4921,18.011 5.5121,17.9958C5.6379,17.9015 5.7638,17.8035 5.8839,17.7044C5.9051,17.6869 5.9364,17.6827 5.9615,17.6939C9.8893,19.4872 14.1415,19.4872 18.0229,17.6939C18.048,17.682 18.0799,17.6858 18.1014,17.7034C18.2216,17.8024 18.3474,17.9015 18.4742,17.9958C18.4943,18.0109 18.5062,18.0363 18.5049,18.0614C18.5036,18.0864 18.4891,18.1105 18.4676,18.1234C17.8698,18.4725 17.2425,18.7711 16.5946,19.0148C16.5745,19.0225 16.558,19.039 16.5504,19.059C16.5427,19.0791 16.544,19.1024 16.5539,19.1215C16.9143,19.8195 17.3258,20.4843 17.7789,21.1147C17.7973,21.1405 17.8328,21.1526 17.8631,21.1433C19.8241,20.5366 21.8126,19.6214 23.8654,18.1139C23.883,18.1011 23.8947,18.0804 23.8967,18.0587C24.3971,12.8817 23.0585,8.3848 20.3482,4.3983C20.3416,4.3855 20.3303,4.3751 20.317,4.3697L20.317,4.3698ZM8.02,15.3312C6.8375,15.3312 5.8631,14.2455 5.8631,12.9122C5.8631,11.579 6.8186,10.4933 8.0201,10.4933C9.2309,10.4933 10.1958,11.5885 10.1769,12.9123C10.1769,14.2455 9.2214,15.3312 8.02,15.3312L8.02,15.3312ZM15.9948,15.3312C14.8123,15.3312 13.8379,14.2455 13.8379,12.9122C13.8379,11.579 14.7933,10.4933 15.9948,10.4933C17.2056,10.4933 18.1705,11.5885 18.1516,12.9123C18.1516,14.2455 17.2056,15.3312 15.9948,15.3312L15.9948,15.3312Z",
    ).toNodes()
    ImageVector.Builder(
        name = "DiscordMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = pathData,
        pathFillType = PathFillType.EvenOdd,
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
