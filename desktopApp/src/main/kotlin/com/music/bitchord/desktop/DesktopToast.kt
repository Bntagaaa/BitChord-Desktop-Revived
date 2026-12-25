package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import com.music.bitchord.ui.cursor.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight app-wide pill toast for brief confirmations such as copying a link.
 */
object DesktopToast {
    data class Message(
        val id: Long,
        val text: String,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null,
    )

    private val _current = MutableStateFlow<Message?>(null)
    val current: StateFlow<Message?> = _current.asStateFlow()

    private var nextId = 0L

    fun show(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        _current.value = Message(++nextId, text, actionLabel, onAction)
    }

    fun dismiss(id: Long) {
        if (_current.value?.id == id) {
            _current.value = null
        }
    }
}

private val ToastShape = RoundedCornerShape(percent = 50)
private val ToastBackground = Color(0xFF141414).copy(alpha = 0.94f)
private val ToastBorder = Color.White.copy(alpha = 0.08f)
private const val TOAST_DURATION_MS = 2200L

@Composable
fun DesktopToastHost(
    modifier: Modifier = Modifier,
) {
    val active by DesktopToast.current.collectAsState()
    var lastMessage by remember { mutableStateOf<DesktopToast.Message?>(null) }
    if (active != null) {
        lastMessage = active
    }

    LaunchedEffect(active?.id) {
        val current = active ?: return@LaunchedEffect
        delay(if (current.actionLabel != null) 4500L else TOAST_DURATION_MS)
        DesktopToast.dismiss(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 104.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = active != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
        ) {
            Row(
                modifier = Modifier
                    .shadow(elevation = 12.dp, shape = ToastShape, clip = false)
                    .background(ToastBackground, ToastShape)
                    .border(0.5.dp, ToastBorder, ToastShape)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = lastMessage?.text.orEmpty(),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                val label = lastMessage?.actionLabel
                val action = lastMessage?.onAction
                if (label != null && action != null) {
                    Text(
                        text = label,
                        color = DesktopAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            val id = lastMessage?.id
                            action()
                            if (id != null) DesktopToast.dismiss(id)
                        },
                    )
                }
            }
        }
    }
}
