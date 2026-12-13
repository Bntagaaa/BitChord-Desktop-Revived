package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong
import java.util.prefs.Preferences

/** Desktop equivalent of Android's elapsed-realtime sleep timer. */
object DesktopSleepTimer {
    private const val KEY_FADE_OUT = "sleep_timer_fade_out"
    private val prefs: Preferences by lazy { Preferences.userRoot().node("com.music.bitchord.desktop") }
    private val deadlineNs = AtomicLong(0L)

    /** Duration of the volume fade-out before playback pauses (30 seconds). */
    const val FADE_OUT_DURATION_MS = 30_000L

    val minutes = MutableStateFlow<Int?>(null)
    val afterTrack = MutableStateFlow(false)
    private val _fadeOutEnabled = MutableStateFlow(prefs.getBoolean(KEY_FADE_OUT, true))
    val fadeOutEnabled: StateFlow<Boolean> = _fadeOutEnabled.asStateFlow()

    fun setFadeOutEnabled(enabled: Boolean) {
        _fadeOutEnabled.value = enabled
        prefs.putBoolean(KEY_FADE_OUT, enabled)
    }

    fun customMinutes(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 5..720 }

    val presets = listOf(15, 30, 45, 60)

    fun start(minutes: Int) {
        require(minutes > 0) { "Sleep timer duration must be positive" }
        afterTrack.value = false
        this.minutes.value = minutes
        deadlineNs.set(System.nanoTime() + minutes * 60L * 1_000_000_000L)
    }

    fun startAfterTrack() {
        minutes.value = null
        deadlineNs.set(0L)
        afterTrack.value = true
    }

    fun cancel() {
        minutes.value = null
        deadlineNs.set(0L)
        afterTrack.value = false
    }

    fun remainingMs(): Long? = deadlineNs.get().takeIf { it != 0L }
        ?.let { (it - System.nanoTime()).coerceAtLeast(0L) / 1_000_000L }

    fun isExpired(): Boolean = deadlineNs.get() != 0L && remainingMs() == 0L

    /**
     * Volume multiplier (0f..1f) for [remainingMs] milliseconds before deadline.
     * Linearly lowers volume to 0 over the final [fadeDurationMs] when [fadeOutEnabled] is true.
     */
    fun calculateFadeVolume(
        remainingMs: Long,
        fadeDurationMs: Long = FADE_OUT_DURATION_MS,
        fadeOutEnabled: Boolean = true,
    ): Float {
        if (!fadeOutEnabled || remainingMs >= fadeDurationMs) return 1f
        if (remainingMs <= 0L || fadeDurationMs <= 0L) return 0f
        return (remainingMs.toFloat() / fadeDurationMs.toFloat()).coerceIn(0f, 1f)
    }

    /** Active sleep-timer volume multiplier, returning `1f` when outside the fade window. */
    fun currentFadeMultiplier(): Float {
        if (!fadeOutEnabled.value) return 1f
        val remaining = remainingMs() ?: return 1f
        return calculateFadeVolume(remaining, FADE_OUT_DURATION_MS, fadeOutEnabled = true)
    }
}
