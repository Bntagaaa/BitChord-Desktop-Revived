package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persisted playback & audio parity preferences ported from BitChord Original:
 * - Per-track loudness normalization
 * - Mix album tracks (AutoMix same-album guard)
 * - Sleep timer 30s fade-out
 * - YouTube Premium ~256 kbps Opus preference
 * - Lightweight 2-stem Karaoke fallback option
 */
internal object DesktopAudioExtras {
    private val persistence = DesktopPersistence()

    private const val KEY_LOUDNESS = "audio_loudness_normalization"
    private const val KEY_AUTOMIX_SAME_ALBUM = "automix_same_album"
    private const val KEY_SLEEP_FADE = "sleep_timer_fade_out"
    private const val KEY_YT_PREMIUM = "youtube_premium_audio"
    private const val KEY_KARAOKE_TWO_STEM = "karaoke_two_stem_fallback"

    private val _loudnessNormalization = MutableStateFlow(persistence.boolean(KEY_LOUDNESS, false))
    private val _automixSameAlbum = MutableStateFlow(persistence.boolean(KEY_AUTOMIX_SAME_ALBUM, false))
    private val _sleepTimerFadeOut = MutableStateFlow(persistence.boolean(KEY_SLEEP_FADE, true))
    private val _youtubePremiumAudio = MutableStateFlow(persistence.boolean(KEY_YT_PREMIUM, false))
    private val _karaokeTwoStemFallback = MutableStateFlow(persistence.boolean(KEY_KARAOKE_TWO_STEM, false))

    val loudnessNormalization: StateFlow<Boolean> = _loudnessNormalization.asStateFlow()
    val automixSameAlbum: StateFlow<Boolean> = _automixSameAlbum.asStateFlow()
    val sleepTimerFadeOut: StateFlow<Boolean> = _sleepTimerFadeOut.asStateFlow()
    val youtubePremiumAudio: StateFlow<Boolean> = _youtubePremiumAudio.asStateFlow()
    val karaokeTwoStemFallback: StateFlow<Boolean> = _karaokeTwoStemFallback.asStateFlow()

    fun setLoudnessNormalization(value: Boolean) = write(KEY_LOUDNESS, value, _loudnessNormalization)
    fun setAutomixSameAlbum(value: Boolean) = write(KEY_AUTOMIX_SAME_ALBUM, value, _automixSameAlbum)
    fun setSleepTimerFadeOut(value: Boolean) = write(KEY_SLEEP_FADE, value, _sleepTimerFadeOut)
    fun setYoutubePremiumAudio(value: Boolean) = write(KEY_YT_PREMIUM, value, _youtubePremiumAudio)
    fun setKaraokeTwoStemFallback(value: Boolean) = write(KEY_KARAOKE_TWO_STEM, value, _karaokeTwoStemFallback)

    private fun write(key: String, value: Boolean, target: MutableStateFlow<Boolean>) {
        persistence.saveBoolean(key, value)
        target.value = value
    }
}
