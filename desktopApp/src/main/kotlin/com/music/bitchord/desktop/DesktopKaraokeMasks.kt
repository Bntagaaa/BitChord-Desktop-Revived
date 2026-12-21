package com.music.bitchord.desktop

import com.music.bitchord.playback.karaoke.StemSeparator
import com.music.bitchord.playback.karaoke.TrackMasks
import com.music.bitchord.playback.karaoke.TrackMasks.Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Computes [TrackMasks] for the playing track and the next one on a single background
 * thread while Karaoke is enabled.
 */
internal class DesktopKaraokeMasks(
    private val onStateChanged: () -> Unit = {},
) {
    data class Item(
        val id: String,
        val stream: DesktopStream,
        val durationSeconds: Double,
        val cacheIdentity: String,
    )

    private val separator = StemSeparator(
        modelPath = { DesktopKaraokeModels.pathIfReady().orEmpty() },
        threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 8),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var order: List<Pair<String, TrackMasks>> = emptyList()
    private var job: Job? = null

    @Volatile
    var awaitingModel: Boolean = false
        private set

    @Volatile
    private var cancelled: Boolean = false

    @Synchronized
    fun follow(current: Item?, next: Item?): Pair<TrackMasks?, TrackMasks?> {
        DesktopAnalysisRuntime.ensureStarted()
        DesktopAnalysisRuntime.ensureDirectMlLoaded()
        cancelled = false
        val held = order.toMap()
        order = listOfNotNull(current, next).distinctBy { it.id }.map { item ->
            item.id to (held[item.id] ?: TrackMasks { index -> window(item, index) })
        }
        if (job?.isActive != true && order.isNotEmpty()) {
            job = scope.launch {
                while (isActive && !cancelled) {
                    val tracks = synchronized(this@DesktopKaraokeMasks) { order.map { it.second } }
                    if (tracks.isEmpty()) break
                    val progressed = tracks.count { track ->
                        val didStep = track.step()
                        if (didStep) onStateChanged()
                        didStep
                    } > 0
                    if (!progressed) delay(IDLE_MS)
                }
            }
        }
        val byId = order.toMap()
        return current?.let { byId[it.id] } to next?.let { byId[it.id] }
    }

    @Synchronized
    fun stop() {
        cancelled = true
        job?.cancel()
        job = null
        order = emptyList()
        awaitingModel = false
        scope.launch { separator.close() }
    }

    private fun window(item: Item, index: Int): Result {
        val start = index * TrackMasks.STEP_SECONDS
        if (item.durationSeconds > 0 && start >= item.durationSeconds) return Result.PastEnd
        val modelPath = DesktopKaraokeModels.pathIfReady()
        if (modelPath == null) {
            if (!awaitingModel) {
                awaitingModel = true
                onStateChanged()
            }
            DesktopKaraokeModels.download()
            return Result.NotYet
        }
        if (awaitingModel) {
            awaitingModel = false
            onStateChanged()
        }
        if (cancelled) return Result.NotYet

        val end = start + WINDOW_SECONDS
        val region = runCatching {
            desktopLoopRegion(
                stream = item.stream,
                from = start,
                to = end,
                rate = TrackMasks.MODEL_RATE.toInt(),
                cacheIdentity = item.cacheIdentity,
                abort = { cancelled },
            )
        }.getOrNull() ?: return if (cancelled) Result.NotYet else if (index > 0) Result.PastEnd else Result.Failed

        val wanted = ((minOf(end, item.durationSeconds.takeIf { it > 0 } ?: end) - region.start) *
            TrackMasks.MODEL_RATE).toInt().coerceIn(1, StemSeparator.SEGMENT_SAMPLES)
        val left = region.left.fitTo(wanted)
        val right = region.right.fitTo(wanted)
        val result = separator.separate(left, right) ?: return Result.Failed
        return Result.Ready(TrackMasks.Window(region.start, result.stems))
    }

    private fun FloatArray.fitTo(length: Int): FloatArray =
        if (size == length) this else copyOf(length)

    companion object {
        private const val WINDOW_SECONDS = StemSeparator.SEGMENT_SECONDS
        private const val IDLE_MS = 100L
    }
}
