package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Snapshot-backed Undo state for single/bulk queue removals and Clear Queue.
 * Process-local UI helper; never persisted or synced across devices.
 */
internal object DesktopQueueUndo {
    data class Snapshot(
        val token: String,
        val message: String,
        val songs: List<Song>,
        val index: Int,
    )

    private val _pending = MutableStateFlow<Snapshot?>(null)
    val pending: StateFlow<Snapshot?> = _pending.asStateFlow()

    fun record(message: String, queue: DesktopQueue, onUndo: (DesktopQueue) -> Unit) {
        val token = UUID.randomUUID().toString()
        val snapshot = Snapshot(
            token = token,
            message = message,
            songs = queue.songs,
            index = queue.index,
        )
        _pending.value = snapshot
        DesktopToast.show(
            text = message,
            actionLabel = DesktopStrings["queue_undo_action", "Undo"],
            onAction = {
                val active = _pending.value
                if (active != null && active.token == token) {
                    _pending.value = null
                    onUndo(DesktopQueue.restored(active.songs, active.index))
                }
            },
        )
    }

    fun clear() {
        _pending.value = null
    }
}
