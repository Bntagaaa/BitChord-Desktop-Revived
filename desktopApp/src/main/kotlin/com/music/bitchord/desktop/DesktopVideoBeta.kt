package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow

/** Music video playback is always enabled on desktop. */
internal object DesktopVideoBeta {
    val enabled = MutableStateFlow(true)
}
