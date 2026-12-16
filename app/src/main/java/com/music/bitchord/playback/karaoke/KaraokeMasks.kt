package com.music.bitchord.playback.karaoke

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.util.Log
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.smart.AudioDecoder
import com.music.bitchord.playback.smart.AutomixModels
import com.music.bitchord.playback.smart.LocalAudioSource
import com.music.bitchord.playback.smart.MelSpectrogram
import com.music.bitchord.playback.smart.VocalTracker
import com.music.bitchord.playback.karaoke.TrackMasks.Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * [TrackMasks] for the playing track and the next one, their stems worked out on one
 * background thread while Karaoke is on.
 *
 * Read from the very copy the player is reading: the cached rendition its URI resolves to,
 * or the local file. Automix may measure a lighter sibling rendition, but a mask is only any
 * use lined up sample for sample with the audio it is applied to, and another encode (let
 * alone another cut) is not that. Only bytes already on disk are read; a window the player
 * hasn't downloaded yet waits for it.
 */
class KaraokeMasks(context: Context) {
    data class Item(val id: String, val uri: Uri, val durationSeconds: Double)

    private val resolver = context.applicationContext.contentResolver
    private val xnnpackThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    private val configureXnnpack: (ai.onnxruntime.OrtSession.SessionOptions) -> Unit = { options ->
        options.addXnnpack(mapOf("intra_op_num_threads" to xnnpackThreads.toString()))
        options.addConfigEntry("session.intra_op.allow_spinning", "0")
    }
    private val separator = StemSeparator(
        modelPath = { AutomixModels.path(AutomixModels.STEMS) },
        threads = xnnpackThreads,
        configureSession = configureXnnpack,
    )
    private val vocalTracker = VocalTracker(
        modelPath = { AutomixModels.path(AutomixModels.VOCALS) },
        inferenceThreads = { xnnpackThreads },
        configureSession = configureXnnpack,
    )
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var order: List<Pair<String, TrackMasks>> = emptyList()
    private var job: Job? = null
    private var lastVocalOnly = AppSettings.karaokeVocalOnly.value
    private val lastPartialPrefix = HashMap<Pair<String, Int>, Long>()

    /** True while the stem model is still downloading. */
    @Volatile var awaitingModel = false
        private set

    /** Masks for [current] and [next], current worked first; any other track's are let go. */
    @Synchronized
    fun follow(current: Item?, next: Item?): Pair<TrackMasks?, TrackMasks?> {
        val vocalOnly = AppSettings.karaokeVocalOnly.value
        if (vocalOnly != lastVocalOnly) {
            lastVocalOnly = vocalOnly
            order = emptyList()
            lastPartialPrefix.clear()
        }
        val activeModel = if (vocalOnly) AutomixModels.VOCALS else AutomixModels.STEMS
        if (runCatching { AutomixModels.path(activeModel) }.isFailure) {
            awaitingModel = true
            AutomixModels.downloadKaraoke()
        }
        val held = order.toMap()
        order = listOfNotNull(current, next).distinctBy { it.id }.map { item ->
            item.id to (held[item.id] ?: TrackMasks { index -> window(item, index, vocalOnly) })
        }
        if (job?.isActive != true) job = scope.launch {
            while (isActive) {
                val tracks = synchronized(this@KaraokeMasks) { order.map { it.second } }
                if (tracks.isEmpty()) break
                if (tracks.none { it.step() }) delay(IDLE_MS)
            }
        }
        val byId = order.toMap()
        return current?.let { byId[it.id] } to next?.let { byId[it.id] }
    }

    /** Karaoke is off: stop working and let every mask go, and the model with its memory. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        order = emptyList()
        lastPartialPrefix.clear()
        // On the same single thread, so after any segment still running.
        scope.launch {
            separator.close()
            vocalTracker.close()
        }
    }

    private fun window(item: Item, index: Int, vocalOnly: Boolean): Result = try {
        val start = index * TrackMasks.STEP_SECONDS
        if (item.durationSeconds > 0 && start >= item.durationSeconds) return Result.PastEnd
        val activeModel = if (vocalOnly) AutomixModels.VOCALS else AutomixModels.STEMS
        if (runCatching { AutomixModels.path(activeModel) }.isFailure) {
            if (AutomixModels.state.value is AutomixModels.State.Failed) {
                awaitingModel = false
                return Result.Failed
            }
            awaitingModel = true
            AutomixModels.downloadKaraoke()
            return Result.NotYet
        }
        awaitingModel = false
        val copy = copyOf(item.uri) ?: return Result.NotYet
        val began = System.currentTimeMillis()
        val end = start + WINDOW_SECONDS
        val decoded = copy.open()?.use { AudioDecoder.decodeRegionStereo(it, start, end) }
            // A whole copy that won't decode here: past its end, unless it's the first window.
            ?: return if (!copy.complete) Result.NotYet else if (index > 0) Result.PastEnd else Result.Failed
        val (pcm, realStart) = decoded
        val decodedAt = System.currentTimeMillis() // TEMP-TIMING
        val left = MelSpectrogram.resample(pcm.left, pcm.sampleRate, TrackMasks.MODEL_RATE) ?: return Result.Failed
        val right = MelSpectrogram.resample(pcm.right, pcm.sampleRate, TrackMasks.MODEL_RATE) ?: return Result.Failed
        Log.i(TAG, "TEMP-TIMING decode ${decodedAt - began} ms, resample ${System.currentTimeMillis() - decodedAt} ms at ${pcm.sampleRate}")
        val wanted = ((minOf(end, item.durationSeconds.takeIf { it > 0 } ?: end) - realStart) *
            TrackMasks.MODEL_RATE).toInt()
        // Short of what was asked for with more still to download: wait only while bytes are still arriving.
        if (!copy.complete && left.size < (wanted * 0.90).toInt()) {
            val prefixKey = item.id to index
            val prev = lastPartialPrefix.put(prefixKey, copy.cachedPrefix)
            if (prev == null || copy.cachedPrefix > prev) return Result.NotYet
        }
        val samples = minOf(left.size, StemSeparator.SEGMENT_SAMPLES)
        if (samples == 0) return if (index > 0) Result.PastEnd else Result.Failed
        val stems = if (vocalOnly) {
            val mask = vocalTracker.mask(left.copyOf(samples), right.copyOf(samples), TrackMasks.MODEL_RATE)
                ?: return Result.Failed.also { Log.w(TAG, "No vocal mask for ${item.id} window $index") }
            toStems(mask)
        } else {
            separator.separate(left.copyOf(samples), right.copyOf(samples))?.stems
                ?: return Result.Failed.also { Log.w(TAG, "No stems for ${item.id} window $index") }
        }
        if (samples >= StemSeparator.SEGMENT_SAMPLES * 0.9) {
            KaraokeDevice.record(TrackMasks.STEP_SECONDS, System.currentTimeMillis() - began)
        }
        Result.Ready(TrackMasks.Window(realStart, stems))
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Log.w(TAG, "Karaoke window $index failed for ${item.id}", t)
        Result.Failed
    }

    private fun toStems(mask: VocalTracker.VocalMask): StemSeparator.Stems {
        val frames = mask.frames
        val bins = minOf(mask.bins, StemSeparator.BINS)
        val out = ByteArray(StemSeparator.STEMS * StemSeparator.CHANNELS * StemSeparator.BINS * frames)
        val channelStride = StemSeparator.BINS * frames
        val vocalBase = StemSeparator.VOCALS * StemSeparator.CHANNELS * channelStride
        val otherBase = StemSeparator.OTHER * StemSeparator.CHANNELS * channelStride
        for (c in 0 until StemSeparator.CHANNELS) {
            for (b in 0 until bins) {
                val srcRow = (c * mask.bins + b) * frames
                val dstOffset = c * channelStride + b * frames
                for (f in 0 until frames) {
                    val v = mask.values[srcRow + f].toInt() and 0xFF
                    out[vocalBase + dstOffset + f] = v.toByte()
                    out[otherBase + dstOffset + f] = (255 - v).toByte()
                }
            }
        }
        return StemSeparator.Stems(out, frames)
    }

    private class Copy(val complete: Boolean, val cachedPrefix: Long, val open: () -> MediaDataSource?)

    private fun copyOf(uri: Uri): Copy? {
        if (LocalAudioSource.isLocal(uri)) return Copy(complete = true, cachedPrefix = Long.MAX_VALUE) {
            LocalAudioSource.open(resolver, uri)
        }
        val key = AudioCache.cacheKeyOf(uri)
        val rendition = AudioCache.renditionForKey(key)
            ?: AudioCache.renditionsOf(uri).firstOrNull { it.key == key }
            ?: AudioCache.renditionsOf(uri).firstOrNull { it.isComplete }
            ?: return null
        return Copy(rendition.isComplete, rendition.cachedPrefix) { AudioCache.renditionDataSource(uri, rendition) }
    }

    companion object {
        private const val TAG = "KaraokeMasks"
        private const val IDLE_MS = 250L
        private const val WINDOW_SECONDS = StemSeparator.SEGMENT_SECONDS
    }
}
