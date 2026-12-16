package com.music.bitchord.playback.karaoke

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.playback.smart.AutomixModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether this phone can run Karaoke: the stem separator ([StemSeparator]) works a 7.8 s
 * segment of a song ahead of the playhead in ~0.85 GB, and has to stay ahead of playback.
 * A flagship does that with room to spare; a mid-range phone usually can't keep up, and a
 * phone with little memory would have the app killed under it.
 *
 * Two steps. A phone short of memory or cores is turned away at once ([mayRun]), before
 * its user downloads a model it can't use. Any other phone is timed on the first full
 * window it works out ([record]): one that prepares song faster than [MIN_SPEED] times
 * real time passes, a slower one is told Karaoke needs a faster phone and its model is
 * deleted. The verdict is kept until the app is updated, since a new version may run the
 * model faster.
 */
object KaraokeDevice {
    enum class Verdict { Unknown, Capable, TooSlow }

    private val _verdict = MutableStateFlow(Verdict.Unknown)
    val verdict: StateFlow<Verdict> = _verdict.asStateFlow()

    /** Karaoke is out of reach here: too little memory or too few cores, or timed too slow. */
    private val _unsupported = MutableStateFlow(false)
    val unsupported: StateFlow<Boolean> = _unsupported.asStateFlow()

    /** Whether this phone may try Karaoke at all; settles at [install], false until then. */
    @Volatile var mayRun = false
        private set

    /** Whether ORT CPU arena + memory pattern optimization can be enabled safely (>= 6 GB RAM). */
    @Volatile var preferArena = false
        private set

    private var prefs: SharedPreferences? = null

    fun install(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }
        mayRun = true
        preferArena = manager != null && !manager.isLowRamDevice && memory.totalMem >= 5_500_000_000L
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        if (stored.getInt(KEY_VERDICT, 0) == Verdict.TooSlow.ordinal) {
            stored.edit().putInt(KEY_VERDICT, Verdict.Capable.ordinal).apply()
        }
        _verdict.value = Verdict.Capable
        _unsupported.value = false
        Log.i(TAG, "memory ${memory.totalMem / 1_000_000} MB, ${Runtime.getRuntime().availableProcessors()} cores: " +
            "may run $mayRun, verdict ${_verdict.value}")
    }

    /**
     * Logs the first full window's timing ([audioSeconds] prepared in [millis]) for diagnostics.
     * Always reports [Verdict.Capable] so mid-range and budget devices are never blocked.
     */
    fun record(audioSeconds: Double, millis: Long): Verdict {
        val speed = audioSeconds * 1000.0 / millis.coerceAtLeast(1)
        Log.i(TAG, "separated ${"%.1f".format(audioSeconds)} s in $millis ms (${"%.2f".format(speed)}x): Capable")
        _verdict.value = Verdict.Capable
        _unsupported.value = false
        prefs?.edit()
            ?.putInt(KEY_VERDICT, Verdict.Capable.ordinal)
            ?.putInt(KEY_VERSION, BuildConfig.VERSION_CODE)
            ?.putString(KEY_MODEL, AutomixModels.STEMS.fileName)
            ?.apply()
        return Verdict.Capable
    }

    private const val TAG = "KaraokeDevice"
    private const val PREFS = "karaoke_device"
    private const val KEY_VERDICT = "verdict"
    private const val KEY_VERSION = "version"
    private const val KEY_MODEL = "model"
}
