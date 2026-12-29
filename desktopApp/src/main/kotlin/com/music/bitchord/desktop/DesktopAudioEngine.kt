package com.music.bitchord.desktop

import com.music.bitchord.data.innertube.VersionTimeMap
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AutomixPerformanceMode
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.playback.EqCurve
import com.music.bitchord.playback.TransitionFilter
import com.music.bitchord.playback.smart.CrossfadeMode
import com.music.bitchord.playback.smart.TrackAnalysis
import com.music.bitchord.playback.smart.TransitionPlan
import com.music.bitchord.playback.smart.TransitionStyle
import com.music.bitchord.playback.smart.TransitionTrackInfo
import com.music.bitchord.playback.smart.echoTailSeconds
import com.music.bitchord.playback.smart.planTransition
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil

/** Playback, decoded here rather than behind JavaFX. */
/**
 * Interleaved samples the blend has fed the incoming decoder, as that track's own elapsed time.
 *
 * A crossfade plays the incoming track underneath the outgoing one for the whole fade, so by the
 * time it becomes current it is already seconds in. Reporting its start instead left the scrubber
 * and the lyrics a fade-length behind the audio — words arriving late, fixable only by dragging
 * the scrubber.
 */
internal fun blendElapsedUs(samples: Long, channels: Int, sampleRate: Int): Long {
    if (sampleRate <= 0 || channels <= 0 || samples <= 0L) return 0L
    return (samples / channels) * 1_000_000L / sampleRate
}

/**
 * Remixes interleaved float32 PCM between decoded [inChannels] and hardware [outChannels].
 * Returns [samples] and [sampleCount] untouched when channel counts already match.
 */
internal fun remixInterleavedChannels(
    samples: FloatArray,
    sampleCount: Int,
    inChannels: Int,
    outChannels: Int,
    scratch: FloatArray,
): Pair<FloatArray, Int> {
    if (sampleCount <= 0 || inChannels <= 0 || outChannels <= 0 || inChannels == outChannels) {
        return samples to sampleCount
    }
    val frames = sampleCount / inChannels
    if (frames <= 0) return samples to 0
    val needed = frames * outChannels
    val dst = if (scratch.size >= needed) scratch else FloatArray(needed)

    if (outChannels == 1) {
        val scale = 1f / inChannels
        for (f in 0 until frames) {
            val base = f * inChannels
            var sum = 0f
            for (c in 0 until inChannels) sum += samples[base + c]
            dst[f] = sum * scale
        }
    } else if (inChannels == 1) {
        for (f in 0 until frames) {
            val mono = samples[f]
            val outBase = f * outChannels
            dst[outBase] = mono
            dst[outBase + 1] = mono
            for (c in 2 until outChannels) dst[outBase + c] = 0f
        }
    } else {
        val copyCount = minOf(inChannels, outChannels)
        for (f in 0 until frames) {
            val inBase = f * inChannels
            val outBase = f * outChannels
            for (c in 0 until copyCount) dst[outBase + c] = samples[inBase + c]
            for (c in copyCount until outChannels) dst[outBase + c] = 0f
        }
    }
    return dst to needed
}

class DesktopPlaybackEngine internal constructor(
    private val onEnded: (Song) -> Unit,
    private val onCrossfaded: (Song) -> Unit,
    private val sink: DesktopAudioOutput,
    private val analysisSource: ((String) -> TrackAnalysis)? = null,
    private val sourceTimeoutMs: Long = 28_000L,
    private val onNotice: (String) -> Unit = {},
    private val resolveSource: suspend (Song, String, String?, Boolean) -> Result<DesktopLiveResolution>,
) {
    constructor(
        onEnded: (Song) -> Unit,
        onCrossfaded: (Song) -> Unit = {},
        onNotice: (String) -> Unit = { DesktopPlayerHost.showMessage(it) },
    ) : this(
        onEnded,
        onCrossfaded,
        DesktopAudioSink(onNotice = onNotice),
        onNotice = onNotice,
        resolveSource = { song, quality, excluded, race ->
            if (race) DesktopMusicSources.resolveLive(song, quality, excluded)
            else DesktopMusicSources.resolve(song, quality, excluded).map { DesktopLiveResolution(it) }
        },
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(DesktopPlaybackState())
    val state: StateFlow<DesktopPlaybackState> = _state.asStateFlow()


    private fun analysisFor(id: String): TrackAnalysis = analysisSource?.invoke(id) ?: analyzer.playbackAnalysisFor(id)

    /** Automix's evidence. */
    private val analyzerDelegate = lazy {
        DesktopTrackAnalyzer(
            performance = { automixPerformance },
            models = DesktopAutomixModels.manager,
            // Automix is off in a party, so whatever was queued for it before the party began is
            // dropped rather than run to completion.
            stopped = { DesktopListenTogether.state.value.inParty },
        )
    }
    private val analyzer: DesktopTrackAnalyzer get() = analyzerDelegate.value
    private val commands = ConcurrentLinkedQueue<Command>()
    private val running = AtomicBoolean(true)
    /** Invalidates a canceled/obsolete load even if native open work ignores coroutine cancellation. */
    private val loadGeneration = AtomicLong(0)

    // The output sheet changes the persisted mixer directly. Observe that single source of truth
    // here so both the shared main-player sheet and the desktop settings dialog move the live
    // stream, on Windows and Linux alike.
    private var observedOutputDevice = DesktopAudioDevices.selected.value
    private var observedOutputMode = DesktopAudioOutputSettings.currentMode()
    private var observedAsioDevice = DesktopAudioOutputSettings.asioDevice.value
    private var observedBitPerfect = DesktopAudioOutputSettings.bitPerfect.value
    private var observedLockVolume = DesktopAudioOutputSettings.lockVolume.value

    private val outputDeviceJob = scope.launch {
        DesktopAudioDevices.selected.collect { selected ->
            if (selected != observedOutputDevice) {
                observedOutputDevice = selected
                // Native PulseAudio must open the *named* sink, not just change the UI
                // selection. The old stream is kept alive if the new sink fails to open.
                commands += Command.Reconfigure
            }
        }
    }

    init {
        if (DesktopPlatform.isWindows) {
            DesktopWindowsNativeAudio.streamLostListener = { gen, reason ->
                commands += Command.HardwareLost(gen, reason)
            }
            scope.launch {
                DesktopAudioOutputSettings.mode.collect { mode ->
                    if (mode != observedOutputMode) {
                        observedOutputMode = mode
                        outputMode = mode
                        DesktopAudioOutputSettings.resetFallbackNotice()
                        commands += Command.Reconfigure
                    }
                }
            }
            scope.launch {
                DesktopAudioOutputSettings.asioDevice.collect { device ->
                    if (device != observedAsioDevice) {
                        observedAsioDevice = device
                        asioDevice = device
                        DesktopAudioOutputSettings.resetFallbackNotice()
                        if (outputMode == DesktopOutputMode.ASIO) {
                            commands += Command.Reconfigure
                        }
                    }
                }
            }
            scope.launch {
                DesktopAudioOutputSettings.bitPerfect.collect { enabled ->
                    if (enabled != observedBitPerfect) {
                        observedBitPerfect = enabled
                        bitPerfectMode = enabled
                        commands += Command.PolicyChanged
                    }
                }
            }
            scope.launch {
                DesktopAudioOutputSettings.lockVolume.collect { enabled ->
                    if (enabled != observedLockVolume) {
                        observedLockVolume = enabled
                        lockExclusiveVolume = enabled
                        commands += Command.PolicyChanged
                    }
                }
            }
            scope.launch {
                var lastRetry = DesktopAudioOutputSettings.retryRevision.value
                DesktopAudioOutputSettings.retryRevision.collect { rev ->
                    if (rev != lastRetry) {
                        lastRetry = rev
                        commands += Command.Reconfigure
                    }
                }
            }
        }
        // The platform watchers report endpoint changes. In Shared mode on Windows the native sink
        // follows endpoint changes itself; in Exclusive/ASIO mode we re-probe on fallback or when
        // the system default endpoint switches cleanly to a newly connected device.
        scope.launch {
            var lastChangeRev = DesktopAudioDevices.changes.value
            DesktopAudioDevices.changes.collect { rev ->
                if (rev == lastChangeRev) return@collect
                lastChangeRev = rev
                if (DesktopPlatform.isWindows) {
                    if (!outputMode.isExclusiveHardware) return@collect
                    val fallback = sink.activeState.isFallbackToShared
                    val defaultSwitched = outputMode == DesktopOutputMode.WASAPI_EXCLUSIVE &&
                        DesktopAudioDevices.selected.value == DesktopAudioDevices.SYSTEM_DEFAULT &&
                        DesktopWindowsNativeAudio.defaultWasapiDeviceId()
                            ?.let { it != sink.activeState.deviceId } == true
                    val selectedDisappeared = outputMode == DesktopOutputMode.WASAPI_EXCLUSIVE &&
                        DesktopAudioDevices.selected.value != DesktopAudioDevices.SYSTEM_DEFAULT &&
                        DesktopAudioDevices.available().none { it.id == DesktopAudioDevices.selected.value }
                    if (fallback || defaultSwitched || selectedDisappeared) {
                        DesktopAudioOutputSettings.resetFallbackNotice()
                        commands += Command.Reconfigure
                    }
                    return@collect
                }
                observedOutputDevice.let { chosen ->
                    val disappeared = when {
                        chosen == DesktopAudioDevices.SYSTEM_DEFAULT -> false
                        DesktopPlatform.isLinux && chosen.startsWith(DesktopLinuxPulseAudio.PREFIX) ->
                            DesktopLinuxPulseAudio.sinkPresent(chosen) == false
                        else -> DesktopAudioDevices.mixerFor(chosen) == null
                    }
                    if (disappeared) {
                        // The stored device is gone: fall back to the system default rather than
                        // leaving playback pointed at a mixer that no longer exists.
                        DesktopAudioDevices.select(DesktopAudioDevices.SYSTEM_DEFAULT)
                        observedOutputDevice = DesktopAudioDevices.SYSTEM_DEFAULT
                        commands += Command.Reconfigure
                    }
                }
            }
        }
    }

    private val openGate = Mutex()
    private val prefetchGate = Mutex()
    private val nextGeneration = AtomicLong()
    private var resolveJob: Job? = null
    private var upgradeJob: Job? = null
    private var nextResolveJob: Job? = null
    private var recoveryJob: Job? = null
    private var modelRetryJob: Job? = null

    @Volatile private var playbackSpeed = 1f
    @Volatile private var volume = 1f
    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()
    @Volatile private var requestedPlay = false
    val playingOrStarting: Boolean get() = state.value.run { isPlaying || (isLoading && requestedPlay) }
    @Volatile private var paused = true
    // Volatile, every one of them: these are set from the UI thread when a setting changes and read
    // from the audio thread on the next block.
    @Volatile private var audioQuality = "HIGH"
    @Volatile private var crossfadeSeconds = 0
    @Volatile private var automixEnabled = false
    @Volatile private var automixPhraseBars = 0
    @Volatile private var nextSong: Song? = null
    @Volatile private var nextPreparedQuality: String? = null
    private val queuedUpcoming = ConcurrentHashMap.newKeySet<Long>()

    /** [nextSong]'s downloaded file, when it has one, for its analysis. */
    @Volatile private var nextLocalStream: DesktopStream? = null

    /**
     * A [nextSong] an addon may serve, not yet resolved: it is held until the transition into it
     * is close, then armed by [armAddonUpcoming].
     */
    private val awaitingArm = java.util.concurrent.atomic.AtomicReference<Song?>(null)
    private var retryingSongId: String? = null

    /** Owned by the audio thread once handed over; never touched from outside. */
    private class Track(
        val song: Song,
        val decoder: DesktopDecodeAhead,
        val stream: DesktopStream,
        var trace: DesktopPlaybackTrace? = null,
        val openedAtNanos: Long = System.nanoTime(),
        /**
         * Where in this track its first rendered sample sits.
         *
         * A `var` because Automix moves it: cueing the incoming track to a downbeat seeks its
         * decoder, and a position published against an unmoved start is short by the whole cue.
         */
        var startUs: Long,
        /** Consecutive automatic reopen attempts since this deck last produced audible PCM. */
        var recoveryAttempt: Int = 0,
    ) {
        var gain = 1f
        /** Prevents one empty decoder from spawning a recovery on every 100 ms poll. */
        var recoveryRequested = false
        var finished = false
        var tempo: DesktopTempoBuffer? = null
        var preparedTransition: TransitionPlan? = null
        var nextTransitionPlanUs = 0L
        var cachedTransition: TransitionPlan? = null
        var planningNanos = 0L
        var tempoRate = 1.0
        var tempoEaseStep = 0.0
        var tempoEaseEveryFrames = 0L
        var tempoEaseNextFrame = Long.MAX_VALUE
        var tempoOutputFrames = 0L
        /** The stretch has eased out and [tempo] is only playing off what it still held. */
        var tempoDrained = false
        /** Brings this track to the output stream's rate, when the two differ; see [readSource]. */
        var converter: DesktopRateConverter? = null

        /** Back to the decoder at the listener's speed, dropping any beatmatch stretch. */
        private val sourceExpiresAtMs = Regex("(?:[?&])expire=(\\d+)(?:&|$)").find(stream.url)?.groupValues?.get(1)
            ?.toLongOrNull()?.takeIf { it in 0..Long.MAX_VALUE / 1000 }?.times(1000) ?: Long.MAX_VALUE

        fun freshForSelection(): Boolean =
            System.nanoTime() - openedAtNanos < 60_000_000_000L && sourceExpiresAtMs > System.currentTimeMillis() + 5_000

        fun dropTempo() {
            // The converter's history is from before whatever moved the decoder.
            converter = null
            tempo = null
            tempoRate = 1.0
            tempoEaseStep = 0.0
            tempoEaseNextFrame = Long.MAX_VALUE
            tempoDrained = false
        }
    }

    private sealed interface Command {
        class Select(val generation: Long, val song: Song, val playWhenReady: Boolean, val startAtMs: Long, val trace: DesktopPlaybackTrace?, val allowReuse: Boolean,
            val resolve: () -> Unit) : Command
        class Start(val track: Track, val playWhenReady: Boolean, val generation: Long) : Command
        /** Replaces only the playing deck; a quality upgrade must not discard the prepared next deck. */
        class ReplaceCurrent(val track: Track, val playWhenReady: Boolean, val generation: Long) : Command
        /** Switch the media rendition without clearing the queue or starting an independent player. */
        class SwitchVersion(
            val expectedId: String,
            val track: Track,
            val timeMap: VersionTimeMap?,
            val confirmation: CompletableDeferred<Boolean>,
        ) : Command
        class RecoverCurrent(
            val failed: Track,
            val replacement: Track,
            val pendingSubstitute: Deferred<DesktopStream?>?,
        ) : Command
        class RecoveryFailed(val failed: Track, val reason: String) : Command
        class Upcoming(val track: Track, val generation: Long) : Command
        /** A better copy of the incoming track, found after it was opened; see [upgradeIncoming]. */
        class ReplaceUpcoming(val track: Track) : Command
        class SeekTo(val millis: Long) : Command
        data object ClearUpcoming : Command
        data object TransitionSettingsChanged : Command
        data object PolicyChanged : Command
        data object Reconfigure : Command
        class HardwareLost(val generation: Long, val reason: String) : Command
        data object Flush : Command
    }

    private class LoopPlayback(
        val session: com.music.bitchord.playback.loopmix.LoopMixSession,
        val outgoing: Track,
        val incoming: Track,
    ) {
        val incomingStartUs = incoming.startUs
        var rendered = 0L
        var sinkStart = 0L
        val samples = FloatArray(2048)
        val view = desktopLoopView(session, outgoing.song, incoming.song)
    }
    private val loopBuildLock = Any()
    private val pendingLoop = java.util.concurrent.atomic.AtomicReference<LoopPlayback?>(null)
    @Volatile private var loopRuntime: LoopPlayback? = null
    private var loopBuildJob: Job? = null
    private var loopAttemptedPair: Pair<Track, Track>? = null
    private class LoopLyrics(val spans: List<com.music.bitchord.playback.smart.LoopMix.Span>?)
    private val loopLyrics = ConcurrentHashMap<String, LoopLyrics>()
    private val loopLyricsAsked = ConcurrentHashMap.newKeySet<String>()
    private val loopLyricsRevision = AtomicLong()
    private var loopAttemptedEvidence: String? = null

    fun setLoopLyrics(id: String, lines: List<com.music.bitchord.data.lyrics.LyricLine>?) {
        // Like upstream: plain text is not timing evidence, and a completed lookup
        // with no synced words is distinct from a lookup still in flight.
        val spans = lines?.takeIf { found -> found.count { it.timeMs > 0 } >= 4 }?.let { found ->
            com.music.bitchord.playback.smart.LoopMix.sungSpans(found.map { line ->
                com.music.bitchord.playback.smart.LoopMix.Line(line.timeMs,
                    line.sungUntilMs ?: line.words.lastOrNull()?.endMs, line.isGap || line.text.isBlank())
            })
        }
        val previous = loopLyrics.put(id, LoopLyrics(spans))
        loopLyricsAsked += id
        if (previous == null || previous.spans != spans) loopLyricsRevision.incrementAndGet()
        if (loopLyrics.size > 8) loopLyrics.keys.firstOrNull {
            it != id && it != current?.song?.videoId && it != upcoming?.song?.videoId
        }?.let { loopLyrics.remove(it); loopLyricsAsked.remove(it) }
    }

    private fun askLoopLyrics(track: Track) {
        val id = track.song.videoId
        if (loopLyrics.containsKey(id) || !loopLyricsAsked.add(id)) return
        scope.launch {
            val lines = try {
                DesktopLyricsClient.lookup(track.song, (track.decoder.durationUs ?: 0L) / 1000).getOrNull()?.lines
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                DesktopTrackLog.log("automix: lyrics unavailable for '$id': ${failure.message}")
                null
            }
            setLoopLyrics(id, lines)
        }
    }

    private val threadLock = Any()
    @Volatile private var thread: Thread? = null

    private fun ensureAudioThread(): Boolean = synchronized(threadLock) {
        if (!running.get()) return@synchronized false
        if (thread == null) {
            thread = Thread({
                DesktopStartupDiagnostics.once(DesktopStartupDiagnostics.Milestone.AUDIO_READY)
                pump()
            }, "BitChord-Audio").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY + 2
                start()
            }
        }
        true
    }

    // ---- the surface the application uses -------------------------------

    /**
     * Prepare an alternate audio/video rendition while the current audio remains audible.
     * The audio thread validates the expected song before an atomic deck replacement.
     */
    suspend fun switchVersion(expectedId: String, replacement: Song, timeMap: VersionTimeMap? = null): Boolean {
        if (!running.get() || _state.value.song?.videoId != expectedId) return false
        fun landingMs(rawPosMs: Long): Long =
            (timeMap?.map(rawPosMs.coerceAtLeast(0L)) ?: rawPosMs).coerceAtLeast(0L)
        val live = DesktopMusicSources.resolveLive(replacement, audioQuality).getOrElse { return false }
        val prepared = try {
            val snapshot = _state.value
            if (snapshot.song?.videoId != expectedId) return false
            openTrack(replacement, live.stream, landingMs(snapshot.positionMs))
                .getOrElse { return false }
        } finally {
            live.pendingSubstitute?.cancel()
        }
        val latest = _state.value
        if (!running.get() || latest.song?.videoId != expectedId) {
            prepared.decoder.close()
            return false
        }
        val millis = landingMs(latest.positionMs)
        if (kotlin.math.abs(millis - prepared.startUs / 1_000L) > UPGRADE_RESEEK_THRESHOLD_MS) {
            if (!prepared.decoder.seek(millis * 1_000L)) {
                prepared.decoder.close()
                return false
            }
            prepared.startUs = millis * 1_000L
        }
        // Opening a decoder proves only that its headers were accepted, not that the source
        // can deliver audio. Keep the existing deck audible until real PCM has arrived.
        if (!prepared.decoder.awaitBuffered(UPGRADE_PRIME_SAMPLES, UPGRADE_PRIME_TIMEOUT_MS)) {
            DesktopTrackLog.log("version switch rejected: replacement produced no PCM")
            prepared.decoder.close()
            return false
        }
        if (!running.get() || _state.value.song?.videoId != expectedId) {
            prepared.decoder.close()
            return false
        }
        val ack = CompletableDeferred<Boolean>()
        commands += Command.SwitchVersion(expectedId, prepared, timeMap, ack)
        java.util.concurrent.locks.LockSupport.unpark(thread)
        try {
            return ack.await()
        } catch (cancelled: CancellationException) {
            ack.cancel()
            throw cancelled
        }
    }

    fun load(song: Song, playWhenReady: Boolean = true, startAtMs: Long = 0L, requestedAtNanos: Long = System.nanoTime()) {
        retryingSongId = null
        loadInternal(
            song,
            playWhenReady,
            excludedSourceId = refusedSources[song.videoId],
            startAtMs = startAtMs.coerceAtLeast(0L),
            trace = DesktopPlaybackDiagnostics.begin(requestedAtNanos),
        )
    }

    /**
     * Sources that handed over a URL they could not actually serve, by track.
     *
     * Remembered for the session, not just for the retry: without it every play of the same track
     * asks the same dead source again and waits for it to fail before falling back.
     */
    private val refusedSources = ConcurrentHashMap<String, String>()

    private fun loadInternal(
        song: Song,
        playWhenReady: Boolean,
        excludedSourceId: String? = null,
        startAtMs: Long = 0L,
        /** Why the first attempt failed, when this call is the retry. */
        priorFailure: Throwable? = null,
        trace: DesktopPlaybackTrace? = null,
    ) {
        if (!ensureAudioThread()) return
        trace?.mark("engine")
        requestedPlay = playWhenReady
        val requestGeneration = loadGeneration.incrementAndGet()
        nextGeneration.incrementAndGet()
        nextSong = null
        nextLocalStream = null
        awaitingArm.set(null)
        resolveJob?.cancel()
        nextResolveJob?.cancel()
        upgradeJob?.cancel()
        recoveryJob?.cancel()
        recoveryJob = null
        searchingBetterFor = null
        incomingSearchingFor = null
        _state.value = DesktopPlaybackState(song = song, volume = volume, isLoading = true)
        val resolve = { resolveJob = scope.launch {
            if (requestGeneration != loadGeneration.get() || !running.get()) return@launch
            // Only when the file is really there: a download record can outlive the file it names,
            // and handing the decoder a path that is not there fails as "could not open stream"
            // with nothing to say why. A missing one falls through to the sources instead.
            // The plain path, not a file:// URI. FFmpeg does not percent-decode what it is given,
            // so a URI for "Justin Bieber - Peaches (feat. …).m4a" sent it looking for a file
            // literally named "Justin%20Bieber%20-%20…" and it answered ENOENT for a file that was
            // sitting right there.
            val localUrl = DesktopDownloadManager.savedFile(song)?.toAbsolutePath()?.toString()
            val resolved = localUrl?.let { Result.success(DesktopLiveResolution(DesktopStream(it))) }
                ?: resolveForPlayback(song, excludedSourceId, sourceTimeoutMs)
            resolved.fold(
                onSuccess = { live ->
                    currentCoroutineContext()[Job]?.invokeOnCompletion { cause -> if (cause != null) live.pendingSubstitute?.cancel() }
                    trace?.mark("source")
                    val opened = openTrack(song, live.stream, startAtMs, trace = trace)
                    opened.fold(
                        onSuccess = { track ->
                            if (requestGeneration != loadGeneration.get()) {
                                track.decoder.close()
                                live.pendingSubstitute?.cancel()
                            } else {
                                searchingBetterFor = song.videoId.takeIf { live.pendingSubstitute != null }
                                commands += Command.Start(track, playWhenReady, requestGeneration)
                                java.util.concurrent.locks.LockSupport.unpark(thread)
                                live.pendingSubstitute?.let { watchForUpgrade(song, it) }
                            }
                        },
                        onFailure = { failure ->
                            live.pendingSubstitute?.cancel()
                            if (requestGeneration == loadGeneration.get()) {
                                retryAfterFailure(song, playWhenReady, live.stream, failure)
                            }
                        },
                    )
                },
                onFailure = { failure ->
                    if (requestGeneration == loadGeneration.get()) {
                        val reported = priorFailure ?: failure
                        _state.value = DesktopPlaybackState(
                            song = song,
                            volume = volume,
                            error = reported.message ?: "Playback failed",
                        )
                    }
                },
            )
        } }
        val mayReuse = upcoming?.let { it.song == song && startAtMs == 0L && it.freshForSelection() } == true
        commands += Command.Select(requestGeneration, song, playWhenReady, startAtMs, trace, mayReuse,
            if (mayReuse) resolve else ({}))
        if (!mayReuse) resolve() // Source/decoder work overlaps the old output's flush.
        java.util.concurrent.locks.LockSupport.unpark(thread)
    }

    /** Opens a decoder on [stream], off the audio thread, with cancellation-safe ownership. */
    private suspend fun resolveForPlayback(
        song: Song,
        excludedSourceId: String?,
        timeoutMs: Long,
    ): Result<DesktopLiveResolution> {
        var live: DesktopLiveResolution? = null
        try {
            val resolved = withTimeoutOrNull(timeoutMs) {
                resolveSource(song, audioQuality, excludedSourceId, true).also { live = it.getOrNull() }
            }
            if (resolved != null) return resolved
            live?.pendingSubstitute?.cancel()
            return Result.failure(java.io.IOException("Timed out finding a playable stream"))
        } catch (cancelled: CancellationException) {
            live?.pendingSubstitute?.cancel()
            throw cancelled
        } catch (failure: Exception) {
            live?.pendingSubstitute?.cancel()
            return Result.failure(failure)
        }
    }

    private suspend fun openTrack(
        song: Song,
        stream: DesktopStream,
        startAtMs: Long,
        recoveryAttempt: Int = 0,
        prefetch: Boolean = false,
        trace: DesktopPlaybackTrace? = null,
    ): Result<Track> {
        var rawDecoder: DesktopAudioDecoder? = null
        var wrappedDecoder: DesktopDecodeAhead? = null
        return try {
            (if (prefetch) prefetchGate else openGate).withLock { withContext(Dispatchers.IO) {
                currentCoroutineContext().ensureActive()
                val decoder = DesktopAudioDecoder()
                rawDecoder = decoder
                val openingJob = currentCoroutineContext()[Job]
                val opened = runInterruptible { decoder.open(
                    url = stream.url,
                    headers = stream.headers,
                    // Float throughout: the processors work in it and the sink converts once, at the
                    // end.
                    requested = DesktopPcmFormat(44_100, 2, bytesPerSample = 4, isFloat = true),
                    windowed = stream.windowedReads,
                    transport = stream.transport,
                    cacheIdentity = stream.rangeCacheIdentity(song.videoId),
                    cancelled = { openingJob?.isCancelled == true || !running.get() },
                    trace = trace,
                ) }
                val openFailure = opened.exceptionOrNull()
                if (openFailure != null) {
                    // DesktopAudioDecoder.open() owns its failure cleanup.
                    rawDecoder = null
                    Result.failure(openFailure)
                } else {
                    currentCoroutineContext().ensureActive()
                    if (startAtMs > 0 && !decoder.seek(startAtMs * 1_000)) {
                        error("could not seek reopened stream to ${startAtMs}ms")
                    }
                    currentCoroutineContext().ensureActive()

                    // Ownership crosses here: from this point only DesktopDecodeAhead may touch or
                    // close the native decoder.
                    val ahead = DesktopDecodeAhead(
                        source = decoder,
                        outputFormat = decoder.outputFormat,
                        durationUs = decoder.durationUs,
                        measuredFormat = decoder.measuredFormat,
                        aheadSamples = decoder.outputFormat.sampleRate * decoder.outputFormat.channels *
                            when {
                                prefetch && !automixEnabled && crossfadeSeconds == 0 -> 2
                                !automixEnabled && crossfadeSeconds == 0 -> 4
                                else -> 8
                            },
                        name = "BitChord-Decode ${song.title.take(24)}",
                    )
                    wrappedDecoder = ahead
                    rawDecoder = null
                    currentCoroutineContext().ensureActive()
                    Result.success(
                        Track(
                            song = song,
                            decoder = ahead,
                            stream = stream,
                            trace = trace,
                            startUs = startAtMs * 1_000,
                            recoveryAttempt = recoveryAttempt,
                        ),
                    )
                }
            } }
        } catch (cancelled: CancellationException) {
            wrappedDecoder?.close() ?: rawDecoder?.close()
            throw cancelled
        } catch (failure: Throwable) {
            wrappedDecoder?.close() ?: rawDecoder?.close()
            Result.failure(failure)
        }
    }

    /**
     * A source that cannot actually be decoded is struck off and the track asked for again, once.
     */
    private fun retryAfterFailure(song: Song, playWhenReady: Boolean, stream: DesktopStream, failure: Throwable) {
        if (retryingSongId != song.videoId) {
            retryingSongId = song.videoId
            DesktopTrackLog.log("could not decode '${song.title}' from ${DesktopMusicSources.sourceNameFor(stream)}: ${failure.message}")
            stream.sourceId?.let { refusedSources[song.videoId] = it }
            loadInternal(song, playWhenReady, excludedSourceId = stream.sourceId, priorFailure = failure)
        } else {
            _state.value = DesktopPlaybackState(
                song = song,
                volume = volume,
                error = "Could not play this track: ${failure.message}",
            )
        }
    }

    /**
     * The second look: a track that started on YouTube because the other sources were still
     * searching gets swapped once one of them answers.
     */
    private fun watchForUpgrade(song: Song, pending: Deferred<DesktopStream?>) {
        upgradeJob = scope.launch {
            try {
                if (take(song, runCatching { pending.await() }.getOrNull())) return@launch
                // The live race takes the first copy that beats YouTube, so a slower lossless
                // source can still be searching when a lossy one wins — and a source that failed
                // that minute may answer properly now. Android asks again; so does this.
                repeat(LOSSLESS_FOLLOW_UPS) {
                    val current = _state.value
                    if (current.song?.videoId != song.videoId) return@launch
                    if (current.streamFormat?.isLossless == true) return@launch
                    if (current.streamFormat?.isDolbyAtmos == true) return@launch
                    if (DesktopMusicSources.ceiling(null) != DesktopAudioQuality.LOSSLESS) return@launch
                    val playing = DesktopStream(url = "", format = current.streamFormat ?: DesktopStreamFormat(), sourceId = current.streamSourceId)
                    if (take(song, DesktopMusicSources.upgradeFor(
                        song, playing, excludedSourceId = refusedSources[song.videoId],
                    ))) return@launch
                }
                DesktopTrackLog.log("no better copy of '${song.title}' was found")
            } finally {
                // Settled either way: the badge stops saying "upgrading" the moment the search
                // stops, never on a timer.
                // Only this song's: by now the queue may have blended on to another whose own
                // search is still running.
                if (searchingBetterFor == song.videoId) searchingBetterFor = null
                _state.update { if (it.song?.videoId == song.videoId) it.copy(searchingBetter = false) else it }
            }
        }
    }

    /** Swaps [better] in when it is worth the break, and says whether the question is settled. */
    private suspend fun take(song: Song, better: DesktopStream?): Boolean {
        if (better == null) return false
        // A rejected lossless source must not be reintroduced by a pending first-race result.
        if (better.sourceId != null && refusedSources[song.videoId] == better.sourceId) {
            DesktopTrackLog.log("skipping previously stalled source for '${song.title}'")
            return false
        }
        val current = _state.value
        if (current.song?.videoId != song.videoId) return true
        if (!DesktopMusicSources.worthSwapping(better.format, current.streamFormat)) {
            DesktopTrackLog.log(
                "keeping '${song.title}' on what is playing — " +
                    "${DesktopMusicSources.sourceNameFor(better)} offered nothing better",
            )
            return false
        }
        DesktopTrackLog.log(
            "upgrading '${song.title}' to ${better.format.summary.ifBlank { "another rendition" }}" +
                " from ${DesktopMusicSources.sourceNameFor(better)}",
        )
        // The search is not complete until the replacement has produced PCM. Previously this
        // returned true as soon as an asynchronous open was *scheduled*, so a broken FLAC stream
        // stopped all follow-up searches even though the old rendition kept playing.
        return swapStream(song, better, current.positionMs)
    }

    /**
     * Prepares a replacement without interrupting the existing deck.
     *
     * Returns true only when decoded PCM is ready and the replacement has been queued for the
     * audio thread. A failed FLAC header/seek/PCM read returns false, allowing the upgrade search
     * to try the next source rather than silently declaring a failed switch successful.
     */
    private suspend fun swapStream(song: Song, stream: DesktopStream, positionMs: Long): Boolean {
        val generation = loadGeneration.get()
        fun refuseBrokenLossless() {
            if (stream.format.isLossless) {
                stream.sourceId?.let { refusedSources[song.videoId] = it }
            }
        }
        return openTrack(song, stream, positionMs).fold(
            onSuccess = { track ->
                val latest = _state.value
                if (!running.get() || loadGeneration.get() != generation ||
                    latest.song?.videoId != song.videoId
                ) {
                    track.decoder.close()
                    return@fold false
                }
                // Resolving and opening a better rendition can take seconds. Hand it over at the
                // live playhead rather than jumping back to where the request began.
                if (kotlin.math.abs(latest.positionMs - positionMs) >= UPGRADE_RESEEK_THRESHOLD_MS) {
                    if (!track.decoder.seek(latest.positionMs * 1_000)) {
                        DesktopTrackLog.log("quality upgrade rejected: replacement seek failed")
                        track.decoder.close()
                        refuseBrokenLossless()
                        return@fold false
                    }
                    track.startUs = latest.positionMs * 1_000
                }
                // FFmpeg successfully opening a FLAC URL is not proof it can deliver media bytes.
                // Never close the audible decoder until real PCM is already buffered.
                if (!track.decoder.awaitBuffered(UPGRADE_PRIME_SAMPLES, UPGRADE_PRIME_TIMEOUT_MS)) {
                    DesktopTrackLog.log(
                        "quality upgrade rejected: ${DesktopMusicSources.sourceNameFor(stream)} " +
                            "did not supply PCM; continuing the current rendition",
                    )
                    track.decoder.close()
                    refuseBrokenLossless()
                    return@fold false
                }
                val ready = _state.value
                if (!running.get() || loadGeneration.get() != generation ||
                    ready.song?.videoId != song.videoId
                ) {
                    track.decoder.close()
                    return@fold false
                }
                commands += Command.ReplaceCurrent(
                    track, playWhenReady = ready.isPlaying, generation = generation,
                )
                java.util.concurrent.locks.LockSupport.unpark(thread)
                true
            },
            onFailure = { failure ->
                DesktopTrackLog.log(
                    "could not open the copy of '${song.title}' from " +
                        "${DesktopMusicSources.sourceNameFor(stream)}: ${failure.message}; " +
                        "continuing the current rendition",
                )
                refuseBrokenLossless()
                false
            },
        )
    }

    /** Re-opens the current track, keeping the playhead. */
    fun reloadCurrent(forceSourceRefresh: Boolean = false) {
        val current = _state.value
        val song = current.song ?: return
        if (forceSourceRefresh) DesktopAddonSource.clearCompletedTrackCalls()
        upgradeJob?.cancel()
        DesktopTrackLog.log(
            "re-opening '${song.title}' — pinned to the original: " +
                "${DesktopOriginalVersion.isPinned(song.videoId)}",
        )
        scope.launch {
            DesktopMusicSources.resolve(song, audioQuality).fold(
                onSuccess = { stream ->
                    if (_state.value.song?.videoId != song.videoId) return@fold
                    DesktopTrackLog.log("re-opened from ${DesktopMusicSources.sourceNameFor(stream)}")
                    swapStream(song, stream, current.positionMs)
                },
                onFailure = { failure ->
                    DesktopTrackLog.log("could not re-open '${song.title}': ${failure.message}")
                    _state.update { it.copy(
                        error = "Could not switch version: ${failure.message ?: "no source answered"}",
                    ) }
                },
            )
        }
    }

    fun togglePlayPause() {
        if (paused || _state.value.canRetryPlayback()) play() else pause()
    }

    private fun DesktopPlaybackState.canRetryPlayback(): Boolean =
        error != null && !isPlaying && !isLoading

    fun play() {
        val state = _state.value
        val failedSong = state.song
        if (failedSong != null && state.canRetryPlayback()) {
            refusedSources.remove(failedSong.videoId)
            load(failedSong, startAtMs = state.positionMs)
            return
        }
        requestedPlay = true
        paused = false
        _state.update { it.copy(isPlaying = true) }
    }

    fun pause() {
        requestedPlay = false
        paused = true
        _state.update { it.copy(isPlaying = false) }
    }

    fun seekTo(positionMs: Long) {
        // TEMP seek diagnostics: who asked, so a seek undone by a second one shows up.
        DesktopTrackLog.log(
            "seek requested: ${positionMs}ms (at ${_state.value.positionMs}ms) from " +
                Throwable().stackTrace.drop(1).take(6).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" },
        )
        commands += Command.SeekTo(positionMs.coerceAtLeast(0))
    }

    fun setPlaybackSpeed(speed: Float) {
        playbackSpeed = speed.coerceIn(0.25f, 3.0f)
        if (thread != null) commands += Command.TransitionSettingsChanged
    }

    @Synchronized
    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        applyOutputGain()
        _state.update { it.copy(volume = volume) }
    }

    @Synchronized
    fun toggleMute() {
        val muted = !_muted.value
        _muted.value = muted
        applyOutputGain(muted)
    }

    // The playback state and persistence continue to expose the selected level. Muting changes
    // only the sink gain, including when a track starts or the audio device is reopened.
    // When exclusive volume lock is active, app gain stays unity (1.0f) while unmuted so PCM reaches
    // the DAC unmodified.
    @Synchronized
    private fun applyOutputGain(muted: Boolean? = null) {
        val isMuted = muted ?: _muted.value
        sink.gain = when {
            isMuted -> 0f
            isLockVolumeActive() -> 1f
            else -> volume
        }
        if (sink.isOpen && sink.activeState.effectiveMode.isExclusiveHardware) {
            publishActivePipelineNotice()
        }
    }

    /** Sets the source quality ceiling used the next time a track is resolved. */
    fun setAudioQuality(quality: String) {
        audioQuality = quality.uppercase()
    }

    fun setCrossfadeSeconds(seconds: Int) {
        val requested = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS)
        if (crossfadeSeconds == requested) return
        crossfadeSeconds = requested
        if (thread != null) commands += Command.TransitionSettingsChanged
        if (crossfadeSeconds == 0 && !automixEnabled) clearUpcoming()
    }

    /** Enables Android's separate Automix setting. */
    fun setAutomixEnabled(enabled: Boolean) {
        if (automixEnabled == enabled) return
        automixEnabled = enabled
        modelRetryJob?.cancel()
        if (enabled && analysisSource == null) {
            val models = DesktopAutomixModels.manager
            models.download()
            modelRetryJob = scope.launch {
                models.state.collectLatest { state ->
                    if (state is DesktopAutomixModelState.Failed) {
                        delay(120_000)
                        if (automixEnabled) models.download()
                    }
                }
            }
        }
        if (analysisSource == null && (enabled || analyzerDelegate.isInitialized())) analyzer.focusOn(
            if (enabled) _state.value.song?.videoId else null,
            if (enabled) nextSong?.videoId else null,
        )
        if (thread != null) commands += Command.TransitionSettingsChanged
        if (!enabled) {
            DesktopPlayerSettings.automixDetail.value = null
            if (crossfadeSeconds == 0) clearUpcoming()
        }
    }

    /** 0 = adaptive, 8/16 = fixed phrase overlap when the beat grid is reliable. */
    fun setAutomixPhraseBars(bars: Int) {
        val selected = when (bars) { 8, 16 -> bars; else -> 0 }
        if (automixPhraseBars == selected) return
        automixPhraseBars = selected
        // Replan the next handoff without tearing down a mix already in progress.
        if (thread != null) commands += Command.TransitionSettingsChanged
    }

    /** Resolves and prepares the next queue item without starting it. */
    fun prepareNext(song: Song?) {
        // Past the midpoint of a blend the player already shows the incoming song, and the app
        // answers that by asking for the track *after* it — which would clear the upcoming track
        // this blend is still playing. Held until the blend ends, and then carried out.
        synchronized(blendLock) {
            if (displaySwitched) {
                deferredNext = song
                hasDeferredNext = true
                return
            }
        }
        // The same recording may occupy more than one queue entry.
        fun Song?.sameEntry(): Boolean = this != null && song != null &&
            videoId == song.videoId && queueEntryId == song.queueEntryId
        if (nextSong.sameEntry() && nextPreparedQuality == audioQuality) {
            val prepared = upcoming
            if ((prepared != null && prepared.song.sameEntry() &&
                    prepared.decoder.state !in setOf(DesktopDecodeState.FAILED, DesktopDecodeState.CLOSED)) ||
                nextResolveJob?.isActive == true || nextGeneration.get() in queuedUpcoming ||
                awaitingArm.get().sameEntry()) return
        }
        nextGeneration.incrementAndGet()
        nextResolveJob?.cancel()
        clearUpcoming()
        if (song == null || DesktopListenTogether.state.value.inParty || DesktopSleepTimer.afterTrack.value) {
            if (analysisSource == null && (automixEnabled || analyzerDelegate.isInitialized())) {
                analyzer.focusOn(if (automixEnabled) _state.value.song?.videoId else null, null)
            }
            return
        }
        if (!ensureAudioThread()) return
        nextSong = song
        if (analysisSource == null && automixEnabled) analyzer.focusOn(_state.value.song?.videoId, song.videoId)
        nextPreparedQuality = audioQuality
        // A download plays from its file, here as in [loadInternal] — never from whichever source
        // would have answered for it.
        val local = DesktopDownloadManager.savedFile(song)?.toAbsolutePath()?.toString()?.let { DesktopStream(it) }
        nextLocalStream = local
        // Measured on YouTube Opus (or the file) whatever will end up serving it, so Automix has
        // its analysis without anything being fetched from the source that will play it.
        if (analysisSource == null && automixEnabled && !song.isVideoOrigin) {
            analyzer.request(song, local, song.durationText.durationSeconds())
        }
        if (local == null && DesktopMusicSources.mayServeFromAddon(song)) {
            // Android does not read an addon's track ahead; it is asked for a stream only once the
            // track is about to play. Held here and armed shortly before the transition — see
            // [armAddonUpcoming].
            DesktopTrackLog.log("'${song.title}' may come from an addon, so it is not read ahead")
            awaitingArm.set(song)
            return
        }
        resolveUpcoming(song, local)
    }

    /**
     * Resolves [song] (or takes its file) and opens it as the incoming track, off the audio thread.
     *
     * [race] is for a track armed shortly before its transition: the sources ranked above YouTube
     * are raced against it, as when a track is started by hand, so the blend never waits on a slow
     * addon — an addon routinely takes 10-15s to answer, which outlasted the arming lead and left
     * the marker on the scrubber with no transition behind it. Whatever the race was still waiting
     * on is swapped in when it answers; see [upgradeIncoming].
     */
    private fun resolveUpcoming(song: Song, local: DesktopStream? = null, race: Boolean = false) {
        val generation = nextGeneration.get()
        nextResolveJob = scope.launch {
            // Let current playback produce output before speculative I/O; bursts of skips cancel
            // this single job. Existing mix preparation retains its earlier timing.
            if (!automixEnabled && crossfadeSeconds == 0) {
                state.first { !it.isLoading && !it.awaitingAudio && it.isPlaying }
                delay(1_000)
            }
            currentCoroutineContext().ensureActive()
            val askedAt = System.nanoTime()
            val resolved: Result<DesktopLiveResolution> = when {
                local != null -> Result.success(DesktopLiveResolution(local))
                race -> resolveSource(song, audioQuality, null, true)
                else -> resolveSource(song, audioQuality, null, false)
            }
            resolved.fold(
                onSuccess = { live ->
                    currentCoroutineContext()[Job]?.invokeOnCompletion { cause -> if (cause != null) live.pendingSubstitute?.cancel() }
                    openTrack(song, live.stream, startAtMs = 0, prefetch = true).fold(
                        onSuccess = { track ->
                            // A newer [prepareNext] may have asked for another track while this one
                            // was resolving.
                            if (generation != nextGeneration.get() || nextSong?.videoId != song.videoId) {
                                track.decoder.close()
                                live.pendingSubstitute?.cancel()
                                return@fold
                            }
                            DesktopTrackLog.log(
                                "incoming '${song.title}' ready from ${DesktopMusicSources.sourceNameFor(live.stream)}" +
                                    " in ${(System.nanoTime() - askedAt) / 1_000_000}ms",
                            )
                            queuedUpcoming += generation
                            commands += Command.Upcoming(track, generation)
                            live.pendingSubstitute?.let { upgradeIncoming(song, track.stream, it) }
                        },
                        onFailure = { failure ->
                            DesktopTrackLog.log("could not open incoming '${song.title}': ${failure.message}")
                            live.pendingSubstitute?.cancel()
                            if (nextSong?.videoId == song.videoId) nextSong = null
                        },
                    )
                },
                onFailure = { failure ->
                    DesktopTrackLog.log("could not resolve incoming '${song.title}': ${failure.message}")
                    if (nextSong?.videoId == song.videoId) nextSong = null
                },
            )
        }
    }

    /**
     * Swaps in the better copy a raced resolve of the incoming track was still waiting on.
     *
     * Not a child of [nextResolveJob]: the next [prepareNext] cancels that the moment the blend
     * moves the queue on, and by then this answer belongs to the track now playing.
     */
    private fun upgradeIncoming(song: Song, opened: DesktopStream, pending: Deferred<DesktopStream?>) {
        // The player says "upgrading" for this track from the moment it is shown, mid-blend.
        incomingSearchingFor = song.videoId
        scope.launch {
            val better = runCatching { pending.await() }.getOrNull()
                ?.takeIf { DesktopMusicSources.worthSwapping(it.format, opened.format) }
            if (better == null) {
                settleIncomingSearch(song)
                return@launch
            }
            // Not heard yet: the incoming deck itself is replaced, with nothing to interrupt.
            if (upcoming?.song?.videoId == song.videoId && fadeRemaining <= 0 && loopRuntime == null && !displaySwitched) {
                openTrack(song, better, startAtMs = 0).fold(
                    onSuccess = { commands += Command.ReplaceUpcoming(it) },
                    onFailure = { settleIncomingSearch(song) },
                )
                return@launch
            }
            playingUpgrade(song, better)
        }
    }

    /** The incoming track's search is over without anything for the playing-track upgrade. */
    private fun settleIncomingSearch(song: Song) {
        if (incomingSearchingFor != song.videoId) return
        incomingSearchingFor = null
        _state.update { if (it.song?.videoId == song.videoId) it.copy(searchingBetter = false) else it }
    }

    /**
     * Hands a better copy of [song] to the ordinary playing-track upgrade, once the blend into it
     * has finished — [replaceCurrent] refuses anything mid-blend.
     */
    private fun playingUpgrade(song: Song, better: DesktopStream) {
        scope.launch {
            repeat(BLEND_WAIT_POLLS) {
                val playing = _state.value.song?.videoId == song.videoId
                if (playing && !displaySwitched && fadeRemaining <= 0 && loopRuntime == null) {
                    // Handed over: from here the search is the playing track's, and ends with it.
                    searchingBetterFor = song.videoId
                    if (incomingSearchingFor == song.videoId) incomingSearchingFor = null
                    watchForUpgrade(song, kotlinx.coroutines.CompletableDeferred(better))
                    return@launch
                }
                // Skipped past, or never reached.
                if (!playing && upcoming?.song?.videoId != song.videoId) {
                    settleIncomingSearch(song)
                    return@launch
                }
                delay(BLEND_WAIT_POLL_MS)
            }
            settleIncomingSearch(song)
        }
    }

    fun release() {
        if (!running.compareAndSet(true, false)) return
        loopBuildJob?.cancel()
        waveformJob?.cancel()
        DesktopPlayerHost.mixViewOpen = {}
        if (analyzerDelegate.isInitialized()) analyzer.release()
        karaokeMasks.stop()
        resolveJob?.cancel()
        nextResolveJob?.cancel()
        upgradeJob?.cancel()
        recoveryJob?.cancel()
        recoveryJob = null
        loadGeneration.incrementAndGet()
        nextGeneration.incrementAndGet()
        synchronized(threadLock) { thread?.interrupt() }
        scope.cancel()
    }

    /**
     * [release], then waits for the audio thread to close its decoders and the output stream.
     *
     * For quitting. exitProcess tears native libraries down underneath any thread still inside
     * them, and the audio thread is always inside FFmpeg or WASAPI — quitting from the tray
     * mid-song ended in a native crash rather than a clean exit.
     */
    fun shutdown(timeoutMs: Long = 2_000) {
        release()
        runCatching { thread?.join(timeoutMs) }
    }

    private fun clearUpcoming() {
        nextSong = null
        nextLocalStream = null
        awaitingArm.set(null)
        if (thread != null) commands += Command.ClearUpcoming
    }

    private fun transitionSecondsFor(next: Song?): Int = when {
        next == null -> 0
        isBitPerfectPolicyActive() -> 0
        crossfadeSeconds > 0 -> crossfadeSeconds
        automixEnabled -> AUTOMIX_FALLBACK_SECONDS
        else -> 0
    }

    // ---- the audio thread -----------------------------------------------

    private var current: Track? = null
    @Volatile private var upcoming: Track? = null
    private var speedProcessor: DesktopAudioSpeed? = null
    /** One widener per side of a mix, because widening is a property of a track. */
    private var spatial: DesktopSpatialAudio? = null
    private var spatialIncoming: DesktopSpatialAudio? = null

    /**
     * One equaliser over each side of a mix, matching Android's per-player pair.
     *
     * Ahead of the transition filter for the reason Android's chain gives: the equaliser belongs to
     * the listener and the whole session, while the filter belongs to one handoff and has to have
     * the last word on it.
     */
    private var equalizer = DesktopEqualizer()
    private var equalizerIncoming = DesktopEqualizer()
    private val loudness = DesktopLoudnessProcessor()
    private var karaokeProcessor: DesktopKaraokeProcessor? = null
    private val karaokeMasks = DesktopKaraokeMasks(onStateChanged = { refreshKaraokeStatus() })
    @Volatile private var currentKaraokeMasks: com.music.bitchord.playback.karaoke.TrackMasks? = null
    private var silence: DesktopSilenceSkipper? = null

    /** The playing track's heard position, on the sink's played-frame count; see [play]. */
    private val playhead = DesktopPlayhead()
    private var fadeRemaining = 0
    private var fadeTotal = 0
    /** Fade plus any echo tail. [fadeTotal] remains the nominal fader span. */
    private var transitionTotal = 0
    private var transitionEcho: DesktopTransitionEcho? = null
    /** Self-contained equal-power crossfade used when switching audio <-> video cuts. */
    private var versionOutgoing: Track? = null
    private var versionFadeRemaining = 0
    private var versionFadeTotal = 0
    private var versionMixBuffer = FloatArray(0)

    /**
     * Samples of the incoming track already rendered under the outgoing one.
     *
     * A blend plays the next track for the whole length of the fade before it
     * becomes the current one, so at handover it is seconds in — not at its
     * start. Android has no equivalent because it crossfades between two whole
     * players and the session simply moves onto the one already playing; here
     * there is a single sink, so what the incoming track has actually consumed
     * has to be counted to be known.
     */
    private var incomingSourceFrames = 0.0
    private var mixed = FloatArray(0)
    private var endPadding = FloatArray(0)
    private val transitionGains = FloatArray(2)
    private var currentReadCount = 0
    private var incomingReadCount = 0

    /**
     * Output frames handed to the sink, on the same count as [DesktopAudioSink.framesPlayed]:
     * the difference is what is queued but not yet heard. Re-synced wherever the sink drops or
     * restarts its queue.
     */
    private var framesWritten = 0L

    /**
     * Whether the player has already moved to the incoming song. Set halfway through a blend,
     * matching Android: the outgoing song stays on screen while it is the louder of the two, and
     * the incoming one takes over the moment it is. The audio carries on blending to the end.
     */
    @Volatile private var displaySwitched = false
    private val blendLock = Any()
    private var deferredNext: Song? = null
    private var hasDeferredNext = false

    /** One filter over each side of a mix. */
    private val outgoingFilter = TransitionFilter()
    private val incomingFilter = TransitionFilter()

    /** The plan the running fade was started from, for the filter ride. */
    private var activePlan: TransitionPlan? = null
    private var activeSmartTransition = false
    private val visual = DesktopAutoMixVisualFeed { DesktopPlayerHost.autoMixCanvasFrame.value = null }
    private var mixViewKey: String? = null
    private var nextStatsNanos = 0L
    private var waveformJob: kotlinx.coroutines.Job? = null

    init {
        DesktopPlayerHost.autoMixVisual = visual.state
        DesktopPlayerHost.mixViewOpen = mixViewOpen@ { open ->
            waveformJob?.cancel()
            if (open) {
                loopRuntime?.let { DesktopPlayerSettings.smartMixView.value = it.view; return@mixViewOpen }
                val view = DesktopPlayerSettings.smartMixView.value
                val outgoing = current?.stream
                if (view != null && outgoing != null) {
                    if (view.outgoing.low.isNotEmpty() && view.incoming.low.isNotEmpty()) return@mixViewOpen
                    val openKey = mixViewKey
                    val preparedIncoming = upcoming?.stream ?: nextLocalStream
                    val nextTarget = nextSong
                    waveformJob = scope.launch {
                        val result = try { withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val incoming = preparedIncoming ?: nextTarget?.let { song ->
                                val local = DesktopDownloadManager.savedFile(song)?.toAbsolutePath()?.toString()?.let { DesktopStream(it) }
                                local ?: resolveSource(song, audioQuality, null, true).getOrNull()?.stream
                            }
                            val outDeck = if (view.outgoing.low.isNotEmpty()) view.outgoing else desktopMixWaveform(outgoing, view.outgoing)
                            val inDeck = if (view.incoming.low.isNotEmpty() || incoming == null) view.incoming else desktopMixWaveform(incoming, view.incoming)
                            view.withDecks(outDeck, inDeck)
                        } } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { return@launch }
                        val latest = DesktopPlayerSettings.smartMixView.value
                        if (latest === view || (latest != null && openKey != null && mixViewKey == openKey)) {
                            DesktopPlayerSettings.smartMixView.value = result
                        }
                    }
                }
            }
        }
    }


    private fun pump() {
        try {
            while (running.get()) {
                try {
                    step()
                } catch (_: InterruptedException) {
                    break
                } catch (failure: Exception) {
                    visual.cancel()
                    DesktopTrackLog.log("audio thread recovered from: ${failure.message}")
                    // A renderer is stateful: after an output failure its block cannot be replayed.
                    if (loopRuntime != null) runCatching { abortLoop(_state.value.positionMs) }
                }
            }
        } finally {
            closeEverything()
        }
    }

    private fun isExclusiveOrAsioActive(): Boolean =
        sink.isOpen && sink.activeState.effectiveMode.isExclusiveHardware

    private fun isBitPerfectPolicyActive(): Boolean =
        bitPerfectMode && outputMode.isExclusiveHardware && !sink.activeState.isFallbackToShared

    private fun isDspBypassActive(): Boolean =
        isExclusiveOrAsioActive() && bitPerfectMode

    private fun isLockVolumeActive(): Boolean =
        isExclusiveOrAsioActive() && lockExclusiveVolume

    private fun publishActivePipelineNotice() {
        val pipe = pipeline()
        val base = sink.activeState
        val issue = if (base.effectiveMode.isExclusiveHardware && !pipe.bitPerfectActive) {
            pipe.bitPerfectFailureReasons.joinToString(" · ").takeIf { it.isNotBlank() }
        } else {
            null
        }
        DesktopAudioOutputSettings.updateActiveState(
            base.copy(
                bitPerfectRequested = bitPerfectMode,
                dspBypassActive = pipe.dspBypassActive,
                bitPerfectActive = pipe.bitPerfectActive,
                lockVolumeRequested = lockExclusiveVolume,
                lockVolumeActive = pipe.lockVolumeActive,
                bitPerfectIssue = issue,
            ),
        )
    }

    private fun step() {
        drainCommands()
        if (!visualAllowed()) visual.cancel()
        val track = current
        if (track == null || paused) {
            if (paused) {
                sink.pause()
                if (isExclusiveOrAsioActive()) {
                    if (pauseStartedAtMs == 0L) {
                        pauseStartedAtMs = System.currentTimeMillis()
                    } else if (System.currentTimeMillis() - pauseStartedAtMs >= EXCLUSIVE_PAUSE_RELEASE_MS) {
                        releaseExclusiveWhilePaused(track)
                    }
                }
            }
            val loop = loopRuntime
            if (loop != null) loopPosition(loop) else sampleVisual(playing = false)
            if (paused && fadeRemaining > 0) publishBlend(playing = false)
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000L)
            return
        }
        pauseStartedAtMs = 0L
        if (deferredHardwareOpen || !sink.isOpen) {
            reopenHardwareForResume(track)
            if (!sink.isOpen) {
                java.util.concurrent.locks.LockSupport.parkNanos(20_000_000L)
                return
            }
        }
        sink.resume()

        loopRuntime?.let { runtime ->
            if (isDspBypassActive() || !automixEnabled || DesktopListenTogether.state.value.inParty || playbackSpeed != 1f || skipSilenceEnabled || !loopWordsClear(runtime)) {
                val position = _state.value.positionMs
                abortLoop(position)
                return
            }
            renderLoop(runtime)
            return
        }
        sampleVisual(playing = true)
        val block = readCurrent(track)
        val count = currentReadCount
        if (block == null) {
            val decodeState = track.decoder.state
            // A short empty queue is ordinary buffering. The old fix correctly yielded here, but
            // had no way to tell a live worker from one that had died, so a dead decoder could look
            // like "buffering" forever. Keep the timed poll, now against an explicit lifecycle.
            if (decodeState == DesktopDecodeState.RUNNING) {
                val stalledFor = track.decoder.underrunMillis
                if (stalledFor >= BUFFERING_NOTICE_MS && !_state.value.awaitingAudio) {
                    _state.update { it.copy(awaitingAudio = true) }
                }
                if (stalledFor >= DECODE_STALL_RECOVERY_MS) {
                    requestDecoderRecovery(
                        track,
                        "decoder produced no audio for ${stalledFor}ms",
                    )
                }
                Thread.sleep(DECODE_POLL_SLEEP_MS)
                return
            }
            if (fadeRemaining > 0 && upcoming != null) {
                val channels = sink.format.channels.coerceAtLeast(1)
                val wanted = MIX_END_PADDING_FRAMES * channels
                if (endPadding.size < wanted) endPadding = FloatArray(wanted)
                java.util.Arrays.fill(endPadding, 0, wanted, 0f)
                val (blended, blendedCount) = blend(track, endPadding, wanted)
                val (stretched, stretchedCount) = stretch(blended, blendedCount)
                play(track, stretched, stretchedCount)
                completeBlendBlock()
                publishPosition(current ?: track)
                return
            }
            if (decodeState == DesktopDecodeState.FAILED || decodeState == DesktopDecodeState.CLOSED) {
                val failure = track.decoder.failureCause
                val reason = failure?.message?.takeIf { it.isNotBlank() }
                    ?: failure?.javaClass?.simpleName
                    ?: "decoder worker stopped"
                requestDecoderRecovery(track, reason)
                Thread.sleep(DECODE_POLL_SLEEP_MS)
                return
            }
            finishTrack(track)
            return
        }
        if (count == 0) return
        val ready = acceptLoop(track)
        if (ready != null) {
            val startUs = playhead.peek(framesWritten)
            val takeover = (ready.session.plan.out.loopStart * 1_000_000).toLong()
            val prefixFrames = (((takeover - startUs) * sink.format.sampleRate) / 1_000_000).coerceAtLeast(0L)
            if (prefixFrames <= count / 2) {
                val prefix = prefixFrames.toInt() * 2
                if (startLoop(ready)) {
                    if (prefix > 0) {
                        widen(spatial, track, block, prefix)
                        equalise(equalizer, block, prefix)
                        play(track, block, prefix)
                    }
                    ready.sinkStart = framesWritten
                    if (visualAllowed()) {
                        visual.arm(ready.outgoing.song, ready.incoming.song)
                        val clock = ready.session.clock
                        visual.begin(framesWritten, clock.handoffAt, clock.releaseAt, ready.session.sampleRate)
                    }
                    renderLoop(ready)
                    return
                }
            } else if (!pendingLoop.compareAndSet(null, ready)) ready.session.close()
        }

        // Plan against the next submitted frame, then split the decoder block at the seam.
        // The 250 ms UI clock and the device's queued latency cannot schedule musical beats.
        val prefix = maybeStartCrossfade(track, count)
        val mixBlock: FloatArray
        val mixCount: Int
        if (prefix > 0) {
            mixBlock = block.copyOfRange(prefix, count)
            mixCount = count - prefix
            widen(spatial, track, block, prefix)
            equalise(equalizer, block, prefix)
            renderProcessed(track, block, prefix)
        } else {
            mixBlock = block
            mixCount = count
        }
        val (blended, blendedCount) = blend(track, mixBlock, mixCount)
        val (versioned, versionedCount) = mixVersionFade(blended, blendedCount)
        renderProcessed(track, versioned, versionedCount)
        completeBlendBlock()
        publishPosition(current ?: track)
    }

    /** Both sides of a split block use the same listener speed and silence processing. */
    private fun renderProcessed(track: Track, blended: FloatArray, blendedCount: Int) {
        if (isDspBypassActive()) {
            play(track, blended, blendedCount, 0L)
            return
        }
        val quiet = silence?.also { it.enabled = skipSilenceEnabled }
        val skippedBefore = quiet?.skippedFrames ?: 0L
        val trimmed = quiet?.process(blended, blendedCount) ?: blended
        val trimmedCount = quiet?.outputCount ?: blendedCount
        val skipped = (quiet?.skippedFrames ?: 0L) - skippedBefore
        val (stretched, stretchedCount) = stretch(trimmed, trimmedCount)
        play(track, stretched, stretchedCount, skipped)
    }

    /**
     * Hands a block to the sink, first telling [playhead] how it maps onto [track]: at what rate,
     * and how much silence was cut ahead of it. Recorded against the frame it starts on, so it
     * takes effect when that frame is heard rather than a queue's length early.
     */
    private fun play(track: Track, samples: FloatArray, count: Int, skippedFrames: Long = 0L) {
        val rate = sink.format.sampleRate
        if (rate > 0) {
            val deck = deckRate(track)
            playhead.change(
                frame = framesWritten,
                usPerFrame = usPerFrame(track),
                // Cut before the listener's stretch, so it is the deck's time, not the speaker's.
                skippedUs = skippedFrames.coerceAtLeast(0L) * 1_000_000.0 / rate * deck,
            )
        }
        if (count > 0) track.trace?.mark("pcm")
        val written = try {
            writePcmFully(samples, count, sink.format.channels.coerceAtLeast(1),
                sink.format.bytesPerSample, sink::write) { framesWritten += it }
        } catch (failure: IllegalStateException) {
            val pendingLost = commands.firstOrNull { it is Command.HardwareLost } as? Command.HardwareLost
            if (pendingLost != null) {
                commands.remove(pendingLost)
                handleHardwareLost(pendingLost.generation, pendingLost.reason)
                return
            }
            if (sink.isHardwareStreamLost) {
                val reason = DesktopWindowsNativeAudio.lastError().ifBlank { "audio device disconnected" }
                handleHardwareLost(sink.generation, reason)
                return
            }
            paused = true
            _state.update { it.copy(isPlaying = false, error = "Audio output interrupted: ${failure.message}") }
            throw failure
        }
        if (written > 0) track.trace?.submitted(queuedSourceUs())
        if (count > 0) {
            // If a watchdog reopen was in flight but the original worker recovered on its own,
            // keep the healthy stream and make the eventual replacement stale.
            if (track.recoveryRequested && track.decoder.state == DesktopDecodeState.RUNNING) {
                DesktopTrackLog.log("decoder recovered before reopen completed; keeping '${track.song.title}'")
                track.recoveryRequested = false
                recoveryJob?.cancel()
                recoveryJob = null
            }
            // A replacement that has actually produced PCM is healthy; future stalls get a fresh
            // bounded retry budget instead of inheriting a transient failure forever.
            track.recoveryAttempt = 0
            if (_state.value.awaitingAudio) _state.update { it.copy(awaitingAudio = false) }
        }
    }

    /** The beatmatch stretch [track] is actually rendered at — [DesktopTempoBuffer]'s clamp included. */
    private fun deckRate(track: Track): Double =
        if (track.tempo != null && !track.tempoDrained) track.tempoRate.coerceIn(com.music.bitchord.playback.smart.MIN_INCOMING_RATE, com.music.bitchord.playback.smart.MAX_INCOMING_RATE) else 1.0

    /** Source time each output frame of [track] covers: the listener's speed times the deck's. */
    private fun usPerFrame(track: Track): Double {
        val speed = if (isDspBypassActive()) 1f else playbackSpeed
        return 1_000_000.0 / sink.format.sampleRate.coerceAtLeast(1) * speed * deckRate(track)
    }

    /** Starts [playhead] over: what the speakers are playing right now is [positionUs] of [track]. */
    private fun resetPlayhead(track: Track, positionUs: Long) {
        playhead.reset(sink.framesPlayed(), positionUs, usPerFrame(track))
    }

    private fun clearVersionFade() {
        versionOutgoing?.decoder?.close()
        versionOutgoing = null
        versionFadeRemaining = 0
        versionFadeTotal = 0
    }

    /** Equal-power cos/sin crossfade from the previous cut to the new one over [VERSION_FADE_MS]. */
    private fun mixVersionFade(incoming: FloatArray, count: Int): Pair<FloatArray, Int> {
        val outgoing = versionOutgoing
        if (outgoing == null || versionFadeRemaining <= 0 || count <= 0) return incoming to count
        if (versionMixBuffer.size < count) versionMixBuffer = FloatArray(count)
        val other = readIncoming(outgoing, count)
        val read = if (other != null) incomingReadCount else 0
        val total = versionFadeTotal.coerceAtLeast(1)
        val halfPi = (kotlin.math.PI / 2.0)
        var index = 0
        while (index < count) {
            val t = ((total - versionFadeRemaining).toFloat() / total).coerceIn(0f, 1f)
            val fromGain = kotlin.math.cos(t * halfPi).toFloat()
            val toGain = kotlin.math.sin(t * halfPi).toFloat()
            val leaving = if (other != null && index < read) other[index] else 0f
            versionMixBuffer[index] = leaving * fromGain + incoming[index] * toGain
            versionFadeRemaining = (versionFadeRemaining - 1).coerceAtLeast(0)
            index++
        }
        if (versionFadeRemaining <= 0) clearVersionFade()
        return versionMixBuffer to count
    }

    /** Mixes the outgoing track with the one coming in, when a crossfade is running. */
    /** Mixes the outgoing track with the one coming in, filtering each side. */
    private fun blend(track: Track, block: FloatArray, count: Int): Pair<FloatArray, Int> {
        if (isDspBypassActive()) return block to count
        val incoming = upcoming
        // Karaoke cuts vocals first on the outgoing track, before spatial widening and EQ.
        karaoke(track, block, count)
        // Widened first, whether or not a mix is running, then equalised.
        widen(spatial, track, block, count)
        equalise(equalizer, block, count)
        if (fadeRemaining <= 0 || incoming == null) {
            val ch = sink.format.channels.coerceAtLeast(1)
            loudness.enabled = DesktopAudioExtras.loudnessNormalization.value
            loudness.blendTrimTarget = 1f
            if (loudness.enabled) loudness.process(block, count / ch, ch)
            return block to count
        }

        if (mixed.size < count) mixed = FloatArray(count)
        val other = readIncoming(incoming, count)
        val otherCount = incomingReadCount
        if (other == null && incoming.decoder.state == DesktopDecodeState.RUNNING) {
            // Keep playing the outgoing PCM without consuming the fade or dropping FIFO audio.
            // The musical phase is no longer guaranteed after a starvation; say so explicitly.
            if (activeSmartTransition) {
                val old = activePlan
                if (old != null) {
                    val tail = transitionTotal - fadeTotal
                    fadeRemaining = (fadeRemaining - tail).coerceAtLeast(0)
                    transitionTotal = fadeTotal
                    activePlan = old.copy(phaseLock = false, transitionStyle = TransitionStyle.EQUAL_POWER,
                        echoSeconds = 0.0, bassSwap = false, filterSweep = 0.0,
                        policyReasons = old.policyReasons + "incoming-underrun")
                    transitionEcho = null
                    outgoingFilter.open()
                    incomingFilter.open()
                }
            }
            return block to count
        }
        val incomingRate = deckRate(incoming)
        incomingSourceFrames += otherCount.toDouble() / sink.format.channels.coerceAtLeast(1) * incomingRate
        if (other != null) {
            widen(spatialIncoming, incoming, other, otherCount)
            equalise(equalizerIncoming, other, otherCount)
        }
        val channels = sink.format.channels.coerceAtLeast(1)
        val plan = activePlan
        val subBlock = TransitionFilter.GLIDE_FRAMES * channels
        val echo = transitionEcho?.takeIf { plan != null && plan.echoSeconds > 0.0 }
        val echoAt = if (echo != null) DesktopTransitionRide.echoAt(checkNotNull(plan)) else 0f
        val echoFrom = if (echo != null) DesktopTransitionRide.echoFrom(checkNotNull(plan)) else 0f
        val echoKill = if (echo != null) DesktopTransitionRide.echoKill(checkNotNull(plan)) else 1f

        var index = 0
        while (index < count) {
            val progress = ((transitionTotal - fadeRemaining).toFloat() / fadeTotal.coerceAtLeast(1))
            val styleProgress = progress.coerceIn(0f, 1f)
            plan?.let { DesktopTransitionRide.aim(it, styleProgress, outgoingFilter, incomingFilter) }
            outgoingFilter.advance()
            incomingFilter.advance()

            if (plan != null) DesktopTransitionRide.gains(plan, styleProgress, transitionGains)
            val out = if (plan != null) transitionGains[0] else kotlin.math.sqrt(1f - styleProgress)
            val into = if (plan != null) transitionGains[1] else kotlin.math.sqrt(styleProgress)
            // Same equal-power headroom curve as upstream CrossfadeController.headroomFor.
            val outgoingLevel = if (plan != null && plan.echoSeconds > 0.0) {
                DesktopTransitionRide.echoLevel(plan, progress)
            } else {
                out
            }
            val trim = if (activeSmartTransition) {
                com.music.bitchord.playback.smart.overlapHeadroom(outgoingLevel, into)
            } else 1f / kotlin.math.sqrt((outgoingLevel + into).coerceAtLeast(1f))
            val stop = minOf(count, index + subBlock)
            val span = stop - index
            val delay = echo?.takeIf { progress >= echoFrom }
            val send = if (delay == null || progress >= echoAt) 0f
                else ((progress - echoFrom) / (echoAt - echoFrom)).coerceIn(0f, 1f)
            val dry = if (delay == null) 1f else 1f - ((progress - echoAt) / echoKill).coerceIn(0f, 1f)
            while (index < stop) {
                val channel = index % channels
                val filtered = outgoingFilter.filter(channel, block[index])
                val leaving = delay?.process(filtered, send, dry) ?: filtered
                val arriving = if (index < otherCount) {
                    incomingFilter.filter(channel, other!![index])
                } else {
                    0f
                }
                mixed[index] = (leaving * out + arriving * into) * trim
                index++
            }
            fadeRemaining -= span
        }
        if (count > 0) {
            loudness.enabled = DesktopAudioExtras.loudnessNormalization.value
            val midOut = if (plan != null && plan.echoSeconds > 0.0) {
                DesktopTransitionRide.echoLevel(plan, 0.5f)
            } else {
                0.707f
            }
            loudness.updateBlendHeadroom(midOut, 0.707f)
            loudness.process(mixed, count / channels, channels)
        }
        return mixed to count
    }

    /** Publish the handoff only after the block has actually been accepted by the device. */
    private fun completeBlendBlock() {
        if (activePlan == null) return
        val incoming = upcoming ?: return
        val progress = ((transitionTotal - fadeRemaining).toFloat() / fadeTotal.coerceAtLeast(1))
        val handoffAt = activePlan?.let(DesktopTransitionRide::handoffAt) ?: DISPLAY_SWITCH_AT
        if (!displaySwitched && progress >= handoffAt && fadeRemaining > 0) switchDisplay(incoming)
        if (fadeRemaining <= 0) promoteUpcoming() else publishBlend(playing = true)
    }

    /** Reads the playing deck, preserving a tempo buffer inherited from its incoming handoff. */
    private fun readCurrent(track: Track): FloatArray? {
        // An eased-out stretch whose held audio has all been played: back on the decoder itself.
        // Left in place, the stretcher went on windowing the track at 1x until it ended — never
        // quite transparent, and heard as the tempo and the pitch never coming back.
        if (track.tempoDrained && track.tempo?.available == 0) {
            track.tempo = null
            track.tempoDrained = false
        }
        val tempo = track.tempo ?: run {
            val block = readSource(track)
            currentReadCount = if (block == null) 0 else sourceReadCount
            return block
        }
        while (tempo.available == 0) {
            val source = readSource(track)
            if (source == null) {
                if (track.decoder.state == DesktopDecodeState.EOF && !track.tempoDrained) {
                    tempo.finish()
                    track.tempoDrained = true
                    if (tempo.available > 0) break
                }
                currentReadCount = 0
                return null
            }
            tempo.speed = track.tempoRate.toFloat()
            tempo.push(source, sourceReadCount)
        }
        val block = tempo.take(DEFAULT_TEMPO_OUTPUT_SAMPLES)
        currentReadCount = tempo.outputCount
        advanceTempoEase(track, currentReadCount / sink.format.channels.coerceAtLeast(1))
        if (kotlin.math.abs(track.tempoRate - 1.0) < .0001 && !track.tempoDrained) {
            // Nothing more is pushed from here; what the stretcher holds is queued unstretched and
            // the decoder takes over once it has played.
            tempo.finish()
            track.tempoDrained = true
        }
        return block
    }

    /** Supplies exactly one outgoing block of the incoming deck, retaining any stretched surplus. */
    private fun readIncoming(track: Track, wanted: Int): FloatArray? {
        // Always through a buffer, even unstretched. Read raw, the incoming deck gave one decoder
        // block per outgoing block whatever its size: a shorter one (Opus hands over 20ms at a
        // time) left the rest of the mix block silent, and a longer one had its end cut off — the
        // crackle all through an Automix blend. At 1x the buffer is a plain FIFO, and once the
        // track is promoted [readCurrent] drains it and goes back to the decoder.
        val tempo = track.tempo ?: DesktopTempoBuffer(
            sink.format.channels.coerceAtLeast(1),
            sink.format.sampleRate,
        ).also { track.tempo = it }
        while (tempo.available < wanted) {
            val source = readSource(track)
            if (source == null) {
                if (track.decoder.state == DesktopDecodeState.EOF && !track.tempoDrained) {
                    tempo.finish()
                    track.tempoDrained = true
                }
                break
            }
            tempo.speed = track.tempoRate.toFloat()
            tempo.push(source, sourceReadCount)
        }
        if (tempo.available == 0 || (tempo.available < wanted && track.decoder.state == DesktopDecodeState.RUNNING)) {
            incomingReadCount = 0
            return null
        }
        val block = tempo.take(wanted)
        incomingReadCount = tempo.outputCount
        return block
    }

    /** How much of the array [readSource] returned is this block. */
    private var sourceReadCount = 0
    private var channelScratch = FloatArray(0)

    /**
     * The next block of [track], at the output stream's channel count and rate.
     *
     * Usually both match and this returns the decoder block directly; when hardware forces a
     * different channel layout (e.g. mono endpoint) or sample rate, samples are converted once.
     */
    private fun readSource(track: Track): FloatArray? {
        val rawBlock = track.decoder.readSamples(DECODE_POLL_MS) ?: return null
        val rawCount = track.decoder.sampleCount
        val inChannels = track.decoder.outputFormat.channels.coerceAtLeast(1)
        val outChannels = sink.format.channels.coerceAtLeast(1)
        val (block, count) = remixInterleavedChannels(
            rawBlock, rawCount, inChannels, outChannels, channelScratch,
        )
        if (block !== rawBlock && block !== channelScratch) {
            channelScratch = block
        }
        val from = track.decoder.outputFormat.sampleRate
        val to = sink.format.sampleRate
        if (from <= 0 || to <= 0 || from == to) {
            track.converter = null
            sourceReadCount = count
            return block
        }
        val converter = track.converter?.takeIf {
            it.fromRate == from && it.toRate == to && it.channels == outChannels
        } ?: DesktopRateConverter(from, to, outChannels).also {
            DesktopTrackLog.log("converting '${track.song.title}' from $from Hz to the stream's $to Hz")
            track.converter = it
        }
        val converted = converter.process(block, count)
        sourceReadCount = converter.outputCount
        return converted
    }

    /**
     * Re-resolves and reopens a decoder that died, or one that has produced no PCM for too long.
     *
     * The reopen happens off the audio thread and carries the heard playhead forward. [track]
     * stays installed until a replacement is completely open, so Pause/Seek/track changes remain
     * responsive instead of being coupled to network/native work.
     */
    private fun requestDecoderRecovery(track: Track, reason: String) {
        if (current !== track || track.recoveryRequested) return
        if (track.recoveryAttempt >= MAX_DECODE_RECOVERY_ATTEMPTS) {
            failDecoderRecovery(track, reason)
            return
        }

        val attempt = track.recoveryAttempt + 1
        track.recoveryAttempt = attempt
        track.recoveryRequested = true
        val resumeUs = playhead.at(sink.framesPlayed()).coerceAtLeast(track.startUs)
        val resumeMs = (resumeUs / 1_000).coerceAtLeast(0L)
        DesktopTrackLog.log(
            "decoder recovery $attempt/$MAX_DECODE_RECOVERY_ATTEMPTS for '${track.song.title}' " +
                "at ${resumeMs}ms: $reason",
        )
        _state.update { state ->
            if (state.song?.videoId == track.song.videoId) state.copy(awaitingAudio = true, error = null)
            else state
        }

        // If an upgraded lossless source later goes silent, do not reopen the same
        // rendition twice while the player is stuck. Try other configured sources,
        // including YouTube, and remember the broken source for the next selection.
        val brokenLosslessSource = track.stream.sourceId?.takeIf { id ->
            id != "youtube" &&
                (track.stream.format.isLossless || track.decoder.measuredFormat?.isLossless == true)
        }
        if (brokenLosslessSource != null) {
            refusedSources[track.song.videoId] = brokenLosslessSource
            DesktopTrackLog.log("lossless decoder stalled; recovering from another source")
        }
        recoveryJob?.cancel()
        recoveryJob = scope.launch {
            try {
                val resolved = if (track.stream.sourceId == null) {
                    Result.success(DesktopLiveResolution(track.stream))
                } else {
                    resolveForPlayback(track.song, brokenLosslessSource, RECOVERY_SOURCE_TIMEOUT_MS)
                }
                resolved.fold(
                    onSuccess = { live ->
                        currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                            if (cause != null) live.pendingSubstitute?.cancel()
                        }
                        openTrack(
                            song = track.song,
                            stream = live.stream,
                            startAtMs = resumeMs,
                            recoveryAttempt = attempt,
                        ).fold(
                            onSuccess = { replacement ->
                                var queued = false
                                try {
                                    // Verify that the replacement produces PCM before switching decks.
                                    val ready = runInterruptible {
                                        replacement.decoder.awaitBuffered(UPGRADE_PRIME_SAMPLES, UPGRADE_PRIME_TIMEOUT_MS)
                                    }
                                    currentCoroutineContext().ensureActive()
                                    if (ready) {
                                        commands += Command.RecoverCurrent(track, replacement, live.pendingSubstitute)
                                        queued = true
                                    } else {
                                        replacement.stream.sourceId?.let { refusedSources[track.song.videoId] = it }
                                        commands += Command.RecoveryFailed(track, "replacement provided no decoded audio")
                                    }
                                } finally {
                                    if (!queued) {
                                        replacement.decoder.close()
                                        live.pendingSubstitute?.cancel()
                                    }
                                }
                            },
                            onFailure = { failure ->
                                live.pendingSubstitute?.cancel()
                                commands += Command.RecoveryFailed(
                                    track,
                                    failure.message?.takeIf { it.isNotBlank() }
                                        ?: failure.javaClass.simpleName,
                                )
                            },
                        )
                    },
                    onFailure = { failure ->
                        commands += Command.RecoveryFailed(
                            track,
                            failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName,
                        )
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                commands += Command.RecoveryFailed(
                    track,
                    failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName,
                )
            }
        }
    }

    /** Retries a failed reopen once, then fails visibly instead of spinning forever. */
    private fun failDecoderRecovery(track: Track, reason: String) {
        if (current !== track) return
        track.recoveryRequested = false
        recoveryJob = null
        if (track.recoveryAttempt < MAX_DECODE_RECOVERY_ATTEMPTS) {
            requestDecoderRecovery(track, reason)
            return
        }
        paused = true
        sink.pause()
        DesktopTrackLog.log(
            "decoder recovery exhausted for '${track.song.title}' after ${track.recoveryAttempt} attempts: $reason",
        )
        _state.update { state ->
            if (state.song?.videoId == track.song.videoId) {
                state.copy(
                    isPlaying = false,
                    awaitingAudio = false,
                    error = "Playback stalled and could not recover: $reason",
                )
            } else {
                state
            }
        }
    }

    /** Eases a promoted beatmatch stretch back by at most 0.75% on each beat. */
    private fun advanceTempoEase(track: Track, outputFrames: Int) {
        if (track.tempoEaseStep <= 0.0 || outputFrames <= 0) return
        track.tempoOutputFrames += outputFrames
        while (track.tempoOutputFrames >= track.tempoEaseNextFrame && kotlin.math.abs(track.tempoRate - 1.0) > .0001) {
            track.tempoRate = if (track.tempoRate > 1.0) (track.tempoRate - track.tempoEaseStep).coerceAtLeast(1.0)
                else (track.tempoRate + track.tempoEaseStep).coerceAtMost(1.0)
            track.tempoEaseNextFrame += track.tempoEaseEveryFrames
        }
        if (kotlin.math.abs(track.tempoRate - 1.0) < .0001) track.tempoRate = 1.0
    }

    /** Widens one track's samples, unless the audio is Dolby Atmos or bit-perfect mode is active. */
    private fun widen(widener: DesktopSpatialAudio?, track: Track, samples: FloatArray, count: Int) {
        if (isDspBypassActive()) return
        val processor = widener ?: return
        processor.enabled = spatialEnabled && !track.stream.isDolbyAtmos
        processor.process(samples, count)
    }

    /** The listener's own tuning, applied to one side of the mix (bypassed in bit-perfect mode). */
    private fun equalise(processor: DesktopEqualizer, samples: FloatArray, count: Int) {
        if (isDspBypassActive()) return
        processor.setTuning(equalizerEnabled, equalizerCurve, equalizerBalance)
        processor.process(samples, count)
    }

    private fun karaoke(track: Track, samples: FloatArray, count: Int) {
        val processor = karaokeProcessor ?: return
        if (!karaokeEnabled || isDspBypassActive() || sink.format.channels != 2) {
            processor.enabled = false
            return
        }
        val posUs = playhead.peek(framesWritten)
        currentKaraokeMasks?.playheadAt(posUs / 1_000_000.0)
        if (!processor.enabled) {
            val startSample = (posUs * sink.format.sampleRate.coerceAtLeast(1) / 1_000_000L).coerceAtLeast(0L)
            processor.reset(startSample)
            processor.enabled = true
        }
        processor.source = currentKaraokeMasks
        processor.setMix(karaokeMix)
        processor.process(samples, count)
    }

    private fun stretch(samples: FloatArray, count: Int): Pair<FloatArray, Int> {
        if (isDspBypassActive()) return samples to count
        val processor = speedProcessor ?: return samples to count
        processor.speed = playbackSpeed
        val out = processor.process(samples, count)
        return out to processor.outputCount
    }

    /** End of a track. */
    private fun finishTrack(track: Track) {
        // A decoder can report EOF after a crossfade already promoted the
        // incoming track. Finishing that stale deck would run the queue on a
        // second time and book the new track as the one that just ended.
        if (track !== current) return
        val incoming = upcoming
        if (incoming != null && !DesktopSleepTimer.afterTrack.value && !DesktopListenTogether.state.value.inParty) {
            if ((fadeRemaining > 0 || displaySwitched) && !isDspBypassActive()) promoteUpcoming()
            else {
                // A plain handoff has consumed no incoming PCM. Its clock starts at zero at the
                // submitted-frame boundary, not at the crossfade's incoming elapsed position.
                val boundary = framesWritten
                val needReopen = sink.needsReopen(incoming.decoder.outputFormat)
                val sameFormat = !needReopen &&
                    sink.format.sampleRate == incoming.decoder.outputFormat.sampleRate &&
                    sink.format.channels == incoming.decoder.outputFormat.channels
                if (!sameFormat) {
                    sink.drain()
                    if (isExclusiveOrAsioActive()) {
                        sink.close()
                    }
                }
                upcoming = null
                nextSong = null
                startTrack(incoming, !paused)
                if (sameFormat) {
                    framesWritten = boundary
                    playhead.reset(boundary, incoming.startUs, usPerFrame(incoming))
                }
                onCrossfaded(incoming.song)
            }
            return
        }
        track.finished = true
        sink.drain()
        if (isExclusiveOrAsioActive()) {
            sink.close()
        }
        visual.cancel()
        current = null
        track.decoder.close()
        _state.update {
            it.copy(isPlaying = false, positionMs = it.durationMs, positionSampledAtNanos = System.nanoTime())
        }
        onEnded(track.song)
    }

    private fun promoteUpcoming() {
        val incoming = upcoming ?: return
        loopAttemptedPair = null
        activePlan = null
        transitionEcho = null
        outgoingFilter.open()
        incomingFilter.open()
        current?.decoder?.close()
        current = incoming
        incoming.decoder.prepareForPlayback()
        if (incoming.tempo != null && kotlin.math.abs(incoming.tempoRate - 1.0) > .0001) {
            val steps = ceil(kotlin.math.abs(incoming.tempoRate - 1.0) / TEMPO_STEP_PER_BEAT).toInt().coerceAtLeast(1)
            incoming.tempoEaseStep = kotlin.math.abs(incoming.tempoRate - 1.0) / steps
            incoming.tempoEaseEveryFrames = (
                analysisFor(incoming.song.videoId).let { analysis ->
                    analysis.beatInterval.takeIf { it > 0.0 }
                        ?: analysis.bpm.takeIf { it > 0.0 }?.let { 60.0 / it }
                } ?: EASE_FALLBACK_SECONDS
                ).times(sink.format.sampleRate).toLong().coerceAtLeast(1L)
            incoming.tempoEaseNextFrame = incoming.tempoOutputFrames + incoming.tempoEaseEveryFrames
        }
        // The equalisers swap with the tracks they belong to. The incoming one has been filtering
        // this track for the whole crossfade, and its sections — a 60 Hz shelf above all — are
        // ringing with that audio; handing the track over to the other one instead would hand it
        // the outgoing track's history at the seam.
        val promoted = equalizerIncoming
        equalizerIncoming = equalizer
        equalizer = promoted
        // Whichever is now idle starts the next incoming track clean.
        equalizerIncoming.reset()
        upcoming = null
        nextSong = null
        fadeRemaining = 0
        speedProcessor?.reset()
        karaokeProcessor?.reset(0L)
        updateKaraokeState(incoming)
        // Where the incoming track really is, not where it starts. Published as
        // its start left the scrubber and the lyrics a whole fade behind the
        // audio, which only a manual seek could put right.
        // Less what is still queued in the sink: [playhead] restarts from the played-frame count
        // here, so the queued audio — this track's — is counted again as it plays out.
        val handoverUs = incoming.startUs + incomingElapsedUs() - queuedSourceUs(deckRate(incoming))
        resetPlayhead(incoming, handoverUs)
        DesktopTrackLog.log(
            "transition complete: '${incoming.song.title}' resumes at " +
                "${"%.1f".format(handoverUs / 1_000_000.0)}s " +
                "(cued ${"%.1f".format(incoming.startUs / 1_000_000.0)}s " +
                "+ ${"%.1f".format(incomingElapsedUs() / 1_000_000.0)}s blended)",
        )
        publishTrack(incoming, isPlaying = !paused, positionUs = handoverUs)
        incomingSourceFrames = 0.0
        val announced = displaySwitched
        endBlend()
        if (!announced) onCrossfaded(incoming.song)
    }

    /**
     * Moves the player onto the incoming song halfway through the blend: its title, its
     * artwork, its position — and the app's queue, through [onCrossfaded]. The audio is
     * untouched and keeps blending to the end; [promoteUpcoming] then only retires the
     * outgoing decoder.
     */
    private fun switchDisplay(incoming: Track) {
        synchronized(blendLock) { displaySwitched = true }
        val queuedMs = queuedSourceUs() / 1_000
        DesktopTrackLog.log("automix handoff '${incoming.song.title}' queued_ms=$queuedMs")
        publishTrack(incoming, isPlaying = !paused, positionUs = incomingHeardUs(incoming))
        onCrossfaded(incoming.song)
    }

    /**
     * Clears everything a blend leaves behind — the scrubber's beat, the switched display — and
     * carries out a [prepareNext] that arrived while it ran. Called however the blend ended.
     */
    private fun endBlend() {
        waveformJob?.cancel()
        DesktopPlayerSettings.smartMixView.value = null
        DesktopPlayerSettings.smartMixProgress.value = 0f
        mixViewKey = null
        nextStatsNanos = 0L
        DesktopPlayerSettings.automixDetail.value = null
        DesktopPlayerSettings.smartMixBlend.value = null
        var had = false
        var next: Song? = null
        synchronized(blendLock) {
            displaySwitched = false
            had = hasDeferredNext
            next = deferredNext
            hasDeferredNext = false
            deferredNext = null
        }
        if (had) prepareNext(next)
    }

    /** Source time of audio written to the sink but not yet heard. */
    private fun queuedSourceUs(deckRate: Double = 1.0): Long {
        val rate = sink.format.sampleRate
        if (rate <= 0) return 0L
        val queued = (framesWritten - sink.framesPlayed()).coerceAtLeast(0L)
        return (queued * 1_000_000L / rate * playbackSpeed * deckRate).toLong()
    }

    /** Where in the incoming track the listener is right now, mid-blend. */
    private fun incomingHeardUs(incoming: Track): Long =
        (incoming.startUs + incomingElapsedUs() - queuedSourceUs(deckRate(incoming))).coerceAtLeast(incoming.startUs)

    /**
     * Tells the shared scrubber where the blend's beats fall — see Android's
     * `CrossfadeController.publishBlend`, whose rules this follows: the grid of whichever song is
     * the louder, placed against what is heard rather than what is decoded, and only re-sent when
     * it has moved further than a tick's jitter.
     */
    private fun publishBlend(playing: Boolean) {
        DesktopPlayerSettings.smartMixProgress.value = ((transitionTotal - fadeRemaining).toFloat() / fadeTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
        if (!automixEnabled) return
        val track = current ?: return
        val incoming = upcoming ?: return
        activePlan?.let { publishAutoMixStats(track, incoming.song, it, incoming.tempoRate) }
        val last = DesktopPlayerSettings.smartMixBlend.value
        if (last != null && !playing && !last.playing) return
        val listenerSpeed = playbackSpeed.toDouble().takeIf { it > 0.0 } ?: 1.0
        val preferred = if (displaySwitched) incoming else track
        val other = if (displaySwitched) track else incoming
        val preferredGrid = analysisFor(preferred.song.videoId)
        val side = if (preferredGrid.beatInterval > 0.0 || preferredGrid.bpm > 0.0) preferred else other
        val analysis = if (side === preferred) preferredGrid else analysisFor(other.song.videoId)
        var beatMs = 0f
        var anchor = 0L
        if (analysis.beatInterval > 0.0 || analysis.bpm > 0.0) {
            val speed = listenerSpeed * side.tempoRate
            val heardUs = if (side === incoming) incomingHeardUs(incoming) else {
                _state.value.let { state ->
                    if (state.song?.videoId == track.song.videoId) state.positionMs * 1_000 else null
                } ?: outgoingHeardUs()
            }
            val beat = if (analysis.beatInterval > 0.0) analysis.beatInterval else 60.0 / analysis.bpm
            val sinceBeat = ((heardUs / 1_000_000.0 - analysis.firstBeat) % beat + beat) % beat
            beatMs = (beat * 1000.0 / speed).toFloat()
            anchor = System.nanoTime() - (sinceBeat / speed * 1e9).toLong()
        }
        if (last != null && last.playing == playing && sameGrid(last, beatMs, anchor)) return
        DesktopPlayerSettings.smartMixBlend.value = MixBlend(beatMs = beatMs, beatAnchorNanos = anchor, playing = playing)
    }

    private fun visualAllowed(): Boolean =
        automixEnabled && playbackSpeed == 1f && !skipSilenceEnabled &&
            !DesktopListenTogether.state.value.inParty &&
            (DesktopPlayerSettings.automixArtwork.value || DesktopPlayerSettings.automixMiniArtwork.value)

    private fun sampleVisual(playing: Boolean) {
        if ((visual.state.value?.rate ?: 0) > 0) visual.sample(sink.framesPlayed(), framesWritten, playing)
    }

    /** The outgoing track's heard position, from the sink's clock — [publishPosition]'s sum. */
    private fun outgoingHeardUs(): Long = playhead.at(sink.framesPlayed())

    private fun sameGrid(last: MixBlend, beatMs: Float, anchor: Long): Boolean {
        if (beatMs <= 0f || last.beatMs <= 0f) return beatMs <= 0f && last.beatMs <= 0f
        if (kotlin.math.abs(beatMs - last.beatMs) > beatMs * 0.005f) return false
        val beatNanos = (beatMs * 1_000_000.0).toLong().coerceAtLeast(1L)
        val offset = Math.floorMod(anchor - last.beatAnchorNanos, beatNanos)
        return minOf(offset, beatNanos - offset) <= ANCHOR_TOLERANCE_NANOS
    }

    private fun drainCommands() {
        while (true) {
            val command = commands.poll() ?: return
            val wasLoop = loopRuntime != null
            val hadSwitched = displaySwitched
            if (command is Command.Select && command.generation != loadGeneration.get()) continue
            if (command is Command.Start && command.generation != loadGeneration.get()) {
                command.track.decoder.close(); continue
            }
            if (command is Command.Select || command is Command.Start || command is Command.SeekTo || command is Command.Reconfigure || command == Command.Flush || command == Command.ClearUpcoming) {
                if (command == Command.ClearUpcoming && fadeRemaining <= 0 && !wasLoop) visual.cancelArmed()
                else visual.cancel()
                val settle = loopRuntime != null && (command is Command.Reconfigure || command == Command.ClearUpcoming)
                val position = _state.value.positionMs
                discardLoop()
                if (settle) {
                    performSeek(position)
                    if (!hadSwitched) endBlend()
                }
            }
            when (command) {
                is Command.Select -> {
                    val prepared = upcoming?.takeIf {
                        command.allowReuse && command.startAtMs == 0L && it.startUs == 0L && it.song == command.song &&
                            it.freshForSelection() &&
                            it.decoder.state !in setOf(DesktopDecodeState.FAILED, DesktopDecodeState.CLOSED)
                    }
                    current?.decoder?.close()
                    current = null
                    if (upcoming !== prepared) upcoming?.decoder?.close()
                    upcoming = null
                    fadeRemaining = 0
                    sink.flush()
                    framesWritten = sink.framesPlayed()
                    endBlend()
                    if (prepared != null) {
                        prepared.trace = command.trace
                        startTrack(prepared, command.playWhenReady)
                    } else command.resolve()
                }
                is Command.Start -> startTrack(command.track, command.playWhenReady)
                is Command.ReplaceCurrent -> {
                    if (command.generation == loadGeneration.get()) replaceCurrent(command.track, command.playWhenReady)
                    else command.track.decoder.close()
                }
                is Command.SwitchVersion -> {
                    val eligible = running.get() &&
                        current?.song?.videoId == command.expectedId &&
                        _state.value.song?.videoId == command.expectedId &&
                        fadeRemaining <= 0 && loopRuntime == null && !displaySwitched &&
                        !command.confirmation.isCancelled
                    if (!eligible) {
                        command.track.decoder.close()
                        command.confirmation.complete(false)
                    } else {
                        loadGeneration.incrementAndGet()
                        resolveJob?.cancel()
                        upgradeJob?.cancel()
                        recoveryJob?.cancel()
                        recoveryJob = null
                        DesktopPlaybackTracker.onVersionSwapped(
                            command.expectedId, command.track.song.videoId,
                        )
                        DesktopScrobbling.onVersionSwapped(
                            command.expectedId, command.track.song.videoId,
                        )
                        val oldTrack = current
                        if (!paused && oldTrack != null && sink.isOpen) {
                            // The outgoing cut kept playing while the new one primed: re-align if needed.
                            val rawPosMs = (playhead.peek(framesWritten) / 1_000L).coerceAtLeast(0L)
                            val targetMs = (command.timeMap?.map(rawPosMs) ?: rawPosMs).coerceAtLeast(0L)
                            if (kotlin.math.abs(targetMs - command.track.startUs / 1_000L) > UPGRADE_RESEEK_THRESHOLD_MS) {
                                if (command.track.decoder.seek(targetMs * 1_000L)) {
                                    command.track.startUs = targetMs * 1_000L
                                }
                            }
                            clearVersionFade()
                            versionOutgoing = oldTrack
                            current = command.track
                            command.track.decoder.prepareForPlayback()
                            resetPlayhead(command.track, command.track.startUs)
                            val channels = sink.format.channels.coerceAtLeast(1)
                            versionFadeTotal = (sink.format.sampleRate * VERSION_FADE_MS / 1_000L).toInt() * channels
                            versionFadeRemaining = versionFadeTotal
                            _state.update {
                                it.copy(
                                    song = command.track.song,
                                    isPlaying = true,
                                    positionMs = (command.track.startUs / 1_000L).coerceAtLeast(0L),
                                    awaitingAudio = false,
                                )
                            }
                            command.confirmation.complete(true)
                        } else {
                            clearVersionFade()
                            replaceCurrent(command.track, playWhenReady = !paused)
                            command.confirmation.complete(current === command.track)
                        }
                    }
                }
                is Command.RecoverCurrent -> {
                    recoveryJob = null
                    val failed = command.failed
                    if (current !== failed || !failed.recoveryRequested) {
                        command.replacement.decoder.close()
                        command.pendingSubstitute?.cancel()
                    } else {
                        failed.recoveryRequested = false
                        DesktopTrackLog.log(
                            "decoder recovery installed for '${command.replacement.song.title}' " +
                                "at ${command.replacement.startUs / 1_000}ms",
                        )
                        replaceCurrent(command.replacement, playWhenReady = !paused)
                        if (current === command.replacement) {
                            command.pendingSubstitute?.let { watchForUpgrade(command.replacement.song, it) }
                        } else {
                            command.pendingSubstitute?.cancel()
                        }
                    }
                }
                is Command.RecoveryFailed -> {
                    recoveryJob = null
                    if (current === command.failed) {
                        failDecoderRecovery(command.failed, command.reason)
                    }
                }
                is Command.Upcoming -> {
                    queuedUpcoming.remove(command.generation)
                    if (command.generation != nextGeneration.get()) command.track.decoder.close()
                    else {
                        upcoming?.decoder?.close()
                        upcoming = command.track
                    }
                }
                is Command.ReplaceUpcoming -> {
                    val track = command.track
                    if (upcoming?.song?.videoId == track.song.videoId && fadeRemaining <= 0 && loopRuntime == null && !displaySwitched) {
                        DesktopTrackLog.log(
                            "incoming '${track.song.title}' upgraded to " +
                                "${track.stream.format.summary.ifBlank { "another rendition" }} before its transition",
                        )
                        upcoming?.decoder?.close()
                        upcoming = track
                        settleIncomingSearch(track.song)
                    } else {
                        // The blend began while it was opening: it is heard on the playing deck instead.
                        track.decoder.close()
                        playingUpgrade(track.song, track.stream)
                    }
                }
                is Command.SeekTo -> {
                    performSeek(command.millis)
                    if (wasLoop && !hadSwitched) endBlend()
                }
                Command.TransitionSettingsChanged -> {
                    visual.cancelArmed()
                    // An overlap already heard keeps its chosen strategy. Future cues must be
                    // recalculated when Automix or the independent Crossfade setting changes.
                    if (fadeRemaining <= 0) upcoming?.let { incoming ->
                        if (incoming.preparedTransition != null && incoming.startUs > 0) {
                            incoming.decoder.seek(0)
                            incoming.startUs = 0
                            incoming.dropTempo()
                        }
                        incoming.preparedTransition = null
                        incoming.cachedTransition = null
                    }
                }
                Command.PolicyChanged -> {
                    sink.updatePolicy(bitPerfectMode, lockExclusiveVolume)
                    applyOutputGain()
                    if (isBitPerfectPolicyActive()) {
                        visual.cancel()
                        if (fadeRemaining > 0 || loopRuntime != null) {
                            performSeek(_state.value.positionMs)
                        }
                        upcoming?.let { incoming ->
                            if (incoming.preparedTransition != null && incoming.startUs > 0) {
                                incoming.decoder.seek(0)
                                incoming.startUs = 0
                                incoming.dropTempo()
                            }
                            incoming.preparedTransition = null
                            incoming.cachedTransition = null
                        }
                    }
                    publishActivePipelineNotice()
                }
                Command.Reconfigure -> {
                    if (fadeRemaining > 0 || upcoming?.preparedTransition != null) performSeek(_state.value.positionMs)
                    reconfigureSink()
                }
                is Command.HardwareLost -> {
                    handleHardwareLost(command.generation, command.reason)
                }
                Command.ClearUpcoming -> {
                    // Once announced, the incoming song is the queue's current item. Keep it
                    // alive when a queue edit clears what comes after the active handoff.
                    if (displaySwitched && upcoming != null) promoteUpcoming()
                    upcoming?.decoder?.close()
                    upcoming = null
                    val wasBlending = fadeRemaining > 0
                    fadeRemaining = 0
                    activePlan = null
                    transitionEcho = null
                    outgoingFilter.open()
                    incomingFilter.open()
                    if (wasBlending) endBlend()
                }
                Command.Flush -> {
                    current?.decoder?.close()
                    current = null
                    upcoming?.decoder?.close()
                    upcoming = null
                    fadeRemaining = 0
                    deferredHardwareOpen = false
                    reopenNeedsDecoderSeek = false
                    pausedPositionUs = 0L
                    pauseStartedAtMs = 0L
                    sink.flush()
                    if (isExclusiveOrAsioActive()) {
                        sink.close()
                    }
                    framesWritten = sink.framesPlayed()
                    endBlend()
                    publishActivePipelineNotice()
                }
            }
        }
    }

    /**
     * Installs a better rendition without treating it as a new queue item.
     *
     * The old full [Command.Flush] path also closed [upcoming]. Analysis is keyed by song id, so
     * Stats for nerds still said both tracks were measured even though the incoming decoder had
     * vanished; with no incoming deck there could be neither a seekbar marker nor an Automix.
     */
    private fun replaceCurrent(track: Track, playWhenReady: Boolean) {
        // An upgrade that arrives after the handoff has begun is no longer worth interrupting the
        // audible transition. Keep the running pair intact and retire the unused decoder.
        if (fadeRemaining > 0 || loopRuntime != null || displaySwitched) {
            track.decoder.close()
            return
        }
        sink.flush()
        framesWritten = sink.framesPlayed()
        activePlan = null
        transitionEcho = null
        outgoingFilter.open()
        incomingFilter.open()
        startTrack(track, playWhenReady)
    }

    private fun releaseExclusiveWhilePaused(track: Track?) {
        val posUs = if (track != null) playhead.peek(framesWritten) else 0L
        sink.close()
        if (track != null) {
            deferredHardwareOpen = true
            pausedPositionUs = posUs
            reopenNeedsDecoderSeek = true
        }
        pauseStartedAtMs = 0L
        publishActivePipelineNotice()
    }

    private fun handleHardwareLost(lostGen: Long, reason: String) {
        if (sink.generation != 0L && lostGen != sink.generation) return
        val track = current
        val posUs = if (track != null) playhead.peek(framesWritten) else 0L
        val wasPlaying = track != null && !paused
        sink.close()
        pauseStartedAtMs = 0L
        if (track != null) {
            deferredHardwareOpen = true
            pausedPositionUs = posUs
            reopenNeedsDecoderSeek = posUs > 0L
            if (wasPlaying) paused = true
        }
        DesktopAudioOutputSettings.updateActiveState(
            DesktopAudioOutputSettings.idleState(
                requestedMode = outputMode,
                bitPerfectRequested = bitPerfectMode,
                lockVolumeRequested = lockExclusiveVolume,
                fallbackReason = null,
            ),
        )
        onNotice("Audio device lost ($reason) — paused playback")
        if (wasPlaying) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    positionMs = (posUs / 1_000L).coerceAtLeast(0L),
                )
            }
        }
    }

    private fun reopenHardwareForResume(track: Track) {
        val resumeUs = pausedPositionUs.coerceAtLeast(track.startUs)
        if (reopenNeedsDecoderSeek && resumeUs > 0L) {
            track.decoder.seek(resumeUs)
            track.dropTempo()
        }
        val decoded = track.decoder.outputFormat
        val output = sink.open(decoded.copy(bytesPerSample = precisionBytes(), isFloat = preferFloat))
        output.onFailure { failure ->
            paused = true
            deferredHardwareOpen = false
            DesktopTrackLog.log("audio output reopen failed: ${failure.message}")
            _state.update { it.copy(isPlaying = false, error = "No audio output: ${failure.message}") }
            return
        }
        deferredHardwareOpen = false
        reopenNeedsDecoderSeek = false
        applyOutputGain()
        framesWritten = sink.framesPlayed()
        buildChain()
        resetPlayhead(track, resumeUs)
        publishActivePipelineNotice()
    }

    private fun startTrack(track: Track, playWhenReady: Boolean) {
        visual.cancel()
        if (current !== track) clearVersionFade()
        // Never the one being started: a restart of the current track would otherwise close the
        // decoder it is about to read from.
        if (current !== track) current?.decoder?.close()
        current = track
        if (analysisSource == null && automixEnabled) analyzer.focusOn(track.song.videoId, nextSong?.videoId)
        track.decoder.prepareForPlayback()
        fadeRemaining = 0
        pauseStartedAtMs = 0L

        val decoded = track.decoder.outputFormat
        if (!playWhenReady && outputMode.isExclusiveHardware) {
            // Two-phase open: do not seize Exclusive/ASIO DAC while initially paused.
            if (isExclusiveOrAsioActive()) {
                sink.flush()
                sink.close()
            }
            deferredHardwareOpen = true
            reopenNeedsDecoderSeek = false
            pausedPositionUs = track.startUs
            speedProcessor = DesktopAudioSpeed(decoded.channels, decoded.sampleRate)
            spatial = DesktopSpatialAudio(decoded.channels, decoded.sampleRate)
            spatialIncoming = DesktopSpatialAudio(decoded.channels, decoded.sampleRate)
            equalizer.configure(decoded.channels, decoded.sampleRate)
            loudness.configure(decoded.sampleRate)
            equalizerIncoming.configure(decoded.channels, decoded.sampleRate)
            silence = DesktopSilenceSkipper(decoded.channels, decoded.sampleRate)
                .apply { enabled = skipSilenceEnabled }
            karaokeProcessor = DesktopKaraokeProcessor(decoded.channels, decoded.sampleRate).apply {
                setMix(karaokeMix)
                source = currentKaraokeMasks
            }
            updateKaraokeState(track)
            outgoingFilter.configure(decoded.channels, decoded.sampleRate)
            incomingFilter.configure(decoded.channels, decoded.sampleRate)
            playhead.reset(0L, track.startUs, 1_000_000.0 / decoded.sampleRate.coerceAtLeast(1) * deckRate(track))
            paused = true
            publishTrack(track, isPlaying = false)
            DesktopAudioOutputSettings.updateActiveState(
                DesktopAudioOutputSettings.idleState(
                    requestedMode = outputMode,
                    bitPerfectRequested = bitPerfectMode,
                    lockVolumeRequested = lockExclusiveVolume,
                ),
            )
            return
        }

        deferredHardwareOpen = false
        reopenNeedsDecoderSeek = false
        pausedPositionUs = track.startUs

        // Only renegotiate when the device, mode, bit-depth, or rate would actually have to change.
        val output = if (sink.needsReopen(decoded) || !sink.isUsingSelection(DesktopAudioDevices.selected.value)) {
            sink.open(decoded.copy(bytesPerSample = precisionBytes(), isFloat = preferFloat))
        } else {
            Result.success(sink.format)
        }
        output.onFailure { failure ->
            paused = true
            DesktopTrackLog.log("audio output failed: ${failure.message}")
            _state.update { it.copy(isPlaying = false, error = "No audio output: ${failure.message}") }
            return
        }
        applyOutputGain()
        framesWritten = sink.framesPlayed()
        buildChain()
        resetPlayhead(track, track.startUs)
        paused = !requestedPlay
        publishTrack(track, isPlaying = !paused)
        _state.update { it.copy(awaitingAudio = true) }
        publishActivePipelineNotice()
    }

    /** Reopens the output on the current decoder, keeping the track playing (or defers when paused). */
    private fun reconfigureSink() {
        val track = current
        if (track == null) {
            if (isExclusiveOrAsioActive()) {
                sink.close()
            }
            DesktopAudioOutputSettings.updateActiveState(
                DesktopAudioOutputSettings.idleState(
                    requestedMode = outputMode,
                    bitPerfectRequested = bitPerfectMode,
                    lockVolumeRequested = lockExclusiveVolume,
                ),
            )
            return
        }
        val decoded = track.decoder.outputFormat
        val positionUs = if (deferredHardwareOpen && !sink.isOpen) pausedPositionUs else playhead.peek(framesWritten)
        if (paused && outputMode.isExclusiveHardware) {
            if (sink.isOpen) sink.close()
            deferredHardwareOpen = true
            pausedPositionUs = positionUs
            reopenNeedsDecoderSeek = positionUs > 0L
            DesktopAudioOutputSettings.updateActiveState(
                DesktopAudioOutputSettings.idleState(
                    requestedMode = outputMode,
                    bitPerfectRequested = bitPerfectMode,
                    lockVolumeRequested = lockExclusiveVolume,
                ),
            )
            return
        }
        if (positionUs > 0L && (isExclusiveOrAsioActive() || outputMode.isExclusiveHardware)) {
            track.decoder.seek(positionUs)
            track.dropTempo()
        }
        sink.open(decoded.copy(bytesPerSample = precisionBytes(), isFloat = preferFloat))
            .onSuccess {
                deferredHardwareOpen = false
                reopenNeedsDecoderSeek = false
                applyOutputGain()
                framesWritten = sink.framesPlayed()
                buildChain()
                resetPlayhead(track, positionUs)
                publishActivePipelineNotice()
            }
            .onFailure { failure ->
                _state.update { it.copy(error = "No audio output: ${failure.message}") }
            }
    }

    private fun buildChain() {
        speedProcessor = DesktopAudioSpeed(sink.format.channels, sink.format.sampleRate)
        spatial = DesktopSpatialAudio(sink.format.channels, sink.format.sampleRate)
        spatialIncoming = DesktopSpatialAudio(sink.format.channels, sink.format.sampleRate)
        equalizer.configure(sink.format.channels, sink.format.sampleRate)
        loudness.configure(sink.format.sampleRate)
        equalizerIncoming.configure(sink.format.channels, sink.format.sampleRate)
        silence = DesktopSilenceSkipper(sink.format.channels, sink.format.sampleRate)
            .apply { enabled = skipSilenceEnabled }
        karaokeProcessor = DesktopKaraokeProcessor(sink.format.channels, sink.format.sampleRate).apply {
            setMix(karaokeMix)
            source = currentKaraokeMasks
        }
        updateKaraokeState(current)
        outgoingFilter.configure(sink.format.channels, sink.format.sampleRate)
        incomingFilter.configure(sink.format.channels, sink.format.sampleRate)
    }

    /** Asks for a track to be analysed, if Automix is on and there is anything to analyse. */
    private fun requestAnalysis(track: Track) {
        if (!automixEnabled || analysisSource != null) return
        val seconds = (track.decoder.durationUs ?: 0L) / 1_000_000.0
        val known = seconds.takeIf { it > 0 }
            ?: (track.song.durationText.durationSeconds())
        analyzer.request(track.song, track.stream, known)
    }

    /** Measures the pair around the playhead — the playing track first, then the one after it. */
    private fun requestAnalysisAround(track: Track) {
        if (!automixEnabled || analysisSource != null) return
        val next = upcoming
        // A track held back from read-ahead has no decoder yet, but is measured all the same.
        val held = if (next == null) nextSong else null
        if (track.song.isVideoOrigin || next?.song?.isVideoOrigin == true || held?.isVideoOrigin == true) {
            analyzer.focusOn(null, null)
            return
        }
        analyzer.focusOn(track.song.videoId, next?.song?.videoId ?: held?.videoId)
        requestAnalysis(track)
        next?.let(::requestAnalysis)
        held?.let { analyzer.request(it, nextLocalStream, it.durationText.durationSeconds()) }
    }

    private fun performSeek(millis: Long) {
        clearVersionFade()
        // Past the midpoint the listener is looking at — and seeking in — the incoming song, so
        // the blend is finished on the spot and the seek lands on that one.
        if (displaySwitched && upcoming != null) promoteUpcoming()
        val track = current ?: return
        upcoming?.let { incoming ->
            if (incoming.preparedTransition != null || fadeRemaining > 0) {
                incoming.decoder.seek(0)
                incoming.startUs = 0
                incoming.dropTempo()
            }
            incoming.preparedTransition = null
            incoming.cachedTransition = null
        }
        val wasBlending = fadeRemaining > 0
        fadeRemaining = 0
        activePlan = null
        transitionEcho = null
        outgoingFilter.open()
        incomingFilter.open()
        if (wasBlending) endBlend()
        val landed = track.decoder.seek(millis * 1_000)
        // TEMP seek diagnostics.
        DesktopTrackLog.log("seek performed: ${millis}ms on '${track.song.title}' ${if (landed) "ok" else "FAILED"}")
        // The stretcher still holds audio from before the seek, which would play first; and a
        // listener who has moved the playhead is past the handoff, so the ease ends here — as it
        // does on Android.
        track.dropTempo()
        sink.flush()
        framesWritten = sink.framesPlayed()
        speedProcessor?.reset()
        spatial?.reset()
        spatialIncoming?.reset()
        // A seek is not a continuous signal, so the filters are cleared rather than left ringing
        // with the audio from before it — a strong band otherwise rings that state out over the
        // first moments of the new position.
        equalizer.reset()
        loudness.reset()
        equalizerIncoming.reset()
        silence?.reset()
        karaokeProcessor?.reset(millis * sink.format.sampleRate.coerceAtLeast(1) / 1_000L)
        currentKaraokeMasks?.playheadAt(millis / 1_000.0)
        pausedPositionUs = millis * 1_000
        reopenNeedsDecoderSeek = false
        resetPlayhead(track, millis * 1_000)
        // Cleared by [play] once the first of the new position's audio is on its way out.
        _state.update {
            it.copy(
                positionMs = millis,
                mixing = false,
                positionSampledAtNanos = System.nanoTime(),
                seeks = it.seeks + 1,
                awaitingAudio = true,
            )
        }
    }

    /** The track a second look is running for, started as it began playing. */
    @Volatile
    private var searchingBetterFor: String? = null

    /**
     * The incoming track whose raced resolve is still waiting on a better copy — see
     * [upgradeIncoming]. Separate from [searchingBetterFor] because both can be running at once:
     * the playing track's search and the next one's.
     */
    @Volatile
    private var incomingSearchingFor: String? = null

    /** How much of the incoming track the blend has already played, in source time. */
    private fun incomingElapsedUs(): Long =
        (incomingSourceFrames * 1_000_000.0 / sink.format.sampleRate.coerceAtLeast(1)).toLong()

    private fun publishTrack(track: Track, isPlaying: Boolean, positionUs: Long = track.startUs) {
        _state.value = DesktopPlaybackState(
            song = track.song,
            isPlaying = isPlaying,
            volume = volume,
            isLoading = false,
            positionMs = positionUs / 1_000,
            positionSampledAtNanos = System.nanoTime(),
            // A track opened, or the playing one replaced, starts the playhead somewhere new.
            seeks = _state.value.seeks + 1,
            durationMs = (track.decoder.durationUs ?: 0L) / 1_000,
            // What the decoder is actually being fed, falling back to what the source promised only
            // until something has been measured.
            streamFormat = track.decoder.measuredFormat ?: track.stream.format,
            streamSourceId = track.stream.sourceId,
            searchingBetter = track.song.videoId.let { it == searchingBetterFor || it == incomingSearchingFor },
            smartAnalysis = analysisStatus(track),
        )
    }

    /** Position from what the device has actually rendered, not from what has been decoded. */
    private fun publishPosition(track: Track) {
        val format = sink.format
        if (format.sampleRate == 0) return
        if (displaySwitched) {
            val incoming = upcoming ?: return
            val positionMs = incomingHeardUs(incoming) / 1_000
            val sampledAt = System.nanoTime()
            if (_state.value.positionMs / 250 == positionMs / 250) return
            _state.update {
                it.copy(
                    positionMs = positionMs,
                    positionSampledAtNanos = sampledAt,
                    isPlaying = !paused,
                    mixing = isSmartMixInProgress(),
                )
            }
            return
        }
        val latencyMs = (karaokeProcessor?.latencyUs ?: 0L) / 1_000L
        val positionMs = ((playhead.at(sink.framesPlayed()) / 1_000) - latencyMs).coerceAtLeast(0)
        if (karaokeEnabled) {
            currentKaraokeMasks?.playheadAt(positionMs / 1_000.0)
            refreshKaraokeStatus()
        }
        // Taken with the reading, here on the audio thread: see DesktopPlaybackState.
        val sampledAt = System.nanoTime()
        if (_state.value.song?.videoId != track.song.videoId) return
        requestAnalysisAround(track)
        val held = upcoming
        if (!automixEnabled && crossfadeSeconds == 0 && held != null &&
            !held.freshForSelection() &&
            _state.value.durationMs - positionMs in 1..20_000) {
            // Do not depend on an early speculative connection/URL surviving a long track.
            nextGeneration.incrementAndGet()
            nextResolveJob?.cancel()
            upcoming = null
            held.decoder.close()
            resolveUpcoming(held.song, nextLocalStream, race = true)
        }
        val status = analysisStatus(track)
        // Published when the clock moves *or* when Automix's answer does.
        val moved = _state.value.positionMs / 250 != positionMs / 250
        if (!moved && _state.value.smartAnalysis == status) return
        _state.update {
            it.copy(
                positionMs = positionMs,
                positionSampledAtNanos = sampledAt,
                isPlaying = !paused,
                smartAnalysis = status,
                mixing = isSmartMixInProgress(),
            )
        }

    }

    /**
     * Matches Android's Automix signal: a plain equal-power fallback is still a crossfade, but it
     * does not light the Automix animation unless analysis changed the style, cue or tempo.
     */
    private fun isSmartMixInProgress(): Boolean {
        if (loopRuntime != null) return true
        val plan = activePlan ?: return false
        return automixEnabled && fadeRemaining > 0 && (
            plan.transitionStyle == TransitionStyle.DJ_BLEND ||
                plan.transitionStyle == TransitionStyle.DJ_FILTER ||
                plan.incomingCueTime > 0.0 ||
                plan.incomingPlaybackRate != 1.0
            )
    }

    /** Both halves of the next transition, for the player's Automix line. */
    private fun analysisStatus(track: Track): SmartAnalysis = SmartAnalysis(
        current = if (analysisSource != null) TrackAnalysisState.ANALYSED else analyzer.stateFor(track.song.videoId),
        next = if (analysisSource != null) TrackAnalysisState.ANALYSED else analyzer.stateFor(upcoming?.song?.videoId ?: nextSong?.videoId.orEmpty()),
    )

    private fun maybeStartCrossfade(track: Track, count: Int): Int {
        if (karaokeEnabled || fadeRemaining > 0 || loopRuntime != null) return 0
        val positionUs = playhead.peek(framesWritten)
        val positionMs = positionUs / 1_000
        val duration = (track.decoder.durationUs ?: return 0) / 1_000
        if (duration <= 0) return 0
        val incoming = upcoming
        if (incoming == null) {
            val held = nextSong ?: return 0
            val nextMs = (held.durationText.durationSeconds() * 1_000).toLong()
            val plan = transitionPlan(track, held, nextMs, positionMs, duration)
            publishTransitionWindow(track, plan, duration)
            armAddonUpcoming(held, plan, positionMs, duration)
            return 0
        }
        if (isBitPerfectPolicyActive() || (!automixEnabled && crossfadeSeconds <= 0)) return 0
        var plan = incoming.preparedTransition
        if (plan == null) {
            if (incoming.cachedTransition == null || positionUs >= incoming.nextTransitionPlanUs) {
                val planningStarted = System.nanoTime()
                incoming.cachedTransition = transitionPlan(track, incoming.song,
                    (incoming.decoder.durationUs ?: 0L) / 1_000, positionMs, duration)
                incoming.planningNanos = System.nanoTime() - planningStarted
                incoming.nextTransitionPlanUs = positionUs + 250_000
            }
            plan = incoming.cachedTransition ?: return 0
            publishTransitionWindow(track, plan, duration)
            if (plan.blocked || plan.fadeSeconds <= 0) return 0
            if (plan.transitionStart - positionUs / 1_000_000.0 > 3.0) return 0
            if (automixEnabled) plan = com.music.bitchord.playback.smart.lateTransitionFallback(plan, positionUs / 1_000_000.0)
            if (plan.fadeSeconds <= 0) return 0
            // Seek while the outgoing track is still playing, giving both decoder backends
            // runway to fill their queues. Freeze this pair's plan until seek/skip invalidates it.
            val cueUs = (plan.incomingCueTime * 1_000_000).toLong()
            if (cueUs != incoming.startUs) {
                if (!incoming.decoder.seek(cueUs)) return 0
                incoming.dropTempo()
                incoming.startUs = cueUs
            }
            incoming.preparedTransition = plan
            if (visualAllowed()) visual.arm(track.song, incoming.song)
        }
        val channels = sink.format.channels.coerceAtLeast(1)
        val prefixFrames = com.music.bitchord.playback.smart.transitionPrefixFrames(
            plan, positionUs, count / channels, sink.format.sampleRate,
            playbackSpeed.toDouble() * deckRate(track),
        ) ?: return 0
        val seconds = plan.fadeSeconds
        DesktopTrackLog.log(
            "transition into '${incoming.song.title}': ${"%.1f".format(seconds)}s" +
                ", ${plan.transitionStyle}" +
                (if (plan.transitionBeats > 0) ", ${plan.transitionBeats} beats" else "") +
                (if (plan.incomingCueTime > 0) ", cued at ${"%.1f".format(plan.incomingCueTime)}s" else "") +
                " planning_us=${incoming.planningNanos / 1_000} reason=${plan.diagnosticReason() ?: "planned"}",
        )
        fadeTotal = (seconds * sink.format.sampleRate * sink.format.channels).toInt()
        val echoTail = (echoTailSeconds(plan.echoSeconds) * sink.format.sampleRate * sink.format.channels).toInt()
        transitionTotal = fadeTotal + echoTail
        fadeRemaining = transitionTotal
        incomingSourceFrames = 0.0
        activePlan = plan
        activeSmartTransition = automixEnabled
        if (visualAllowed()) {
            visual.arm(track.song, incoming.song)
            visual.begin(framesWritten + prefixFrames, seconds * DesktopTransitionRide.handoffAt(plan),
                seconds, sink.format.sampleRate)
        }
        incoming.tempo = if (kotlin.math.abs(plan.incomingPlaybackRate - 1.0) > .0001) {
            DesktopTempoBuffer(sink.format.channels, sink.format.sampleRate).also {
                it.speed = plan.incomingPlaybackRate.toFloat()
            }
        } else null
        incoming.tempoRate = plan.incomingPlaybackRate.coerceIn(com.music.bitchord.playback.smart.MIN_INCOMING_RATE, com.music.bitchord.playback.smart.MAX_INCOMING_RATE)
        transitionEcho = if (plan.echoSeconds > 0.0) {
            DesktopTransitionEcho(sink.format.sampleRate, sink.format.channels).also { it.configure(plan.echoSeconds) }
        } else null
        outgoingFilter.flush()
        incomingFilter.flush()
        return prefixFrames * channels
    }

    /** The marker on the scrubber, showing where the mix will happen before it happens. */
    private fun prepareLoop(track: Track, positionMs: Long, duration: Long) {
        val incoming = upcoming ?: return
        if (isBitPerfectPolicyActive() || !automixEnabled || automixPhraseBars != 0 || DesktopListenTogether.state.value.inParty || playbackSpeed != 1f ||
            skipSilenceEnabled || fadeRemaining > 0 || loopRuntime != null || sink.format.channels != 2) return
        // Upstream never splices a loop from a YouTube analysis into an unrelated
        // add-on master. Local files are analysed from the same bytes they play.
        fun sameRecording(deck: Track) = deck.stream.isLocalFile || deck.stream.sourceId == "youtube"
        if (!sameRecording(track) || !sameRecording(incoming)) return
        val pair = track to incoming
        val out = analysisFor(track.song.videoId)
        val inn = analysisFor(incoming.song.videoId)
        if (out.headBeats == null || out.tailBeats == null || inn.headBeats == null) return
        askLoopLyrics(track)
        askLoopLyrics(incoming)
        val outLyrics = loopLyrics[track.song.videoId] ?: return
        val inLyrics = loopLyrics[incoming.song.videoId] ?: return
        val evidence = "${System.identityHashCode(out)}/${System.identityHashCode(inn)}/${loopLyricsRevision.get()}"
        if (loopAttemptedPair == pair && loopAttemptedEvidence == evidence) return
        val sampleRate = sink.format.sampleRate
        val incomingDuration = (incoming.decoder.durationUs ?: 0L) / 1_000_000.0
        // A differently cut source cannot safely inherit another recording's loop timestamps.
        if (kotlin.math.abs(out.duration - duration / 1000.0) > .5 || kotlin.math.abs(inn.duration - incomingDuration) > .5) return
        loopAttemptedPair = pair
        loopAttemptedEvidence = evidence
        val planningStarted = System.nanoTime()
        val plan = com.music.bitchord.playback.smart.LoopMix.plan(
            out, duration / 1000.0, inn, incomingDuration, positionMs / 1000.0 + 15.0,
            sungOut = outLyrics.spans, sungIn = inLyrics.spans,
            outVideo = track.song.isVideoOrigin || track.song.isVideo,
            inVideo = incoming.song.isVideoOrigin || incoming.song.isVideo,
        ) ?: return
        val loopPlanUs = (System.nanoTime() - planningStarted) / 1_000
        loopBuildJob?.cancel()
        loopBuildJob = scope.launch {
            val buildStarted = System.nanoTime()
            var prepared: com.music.bitchord.playback.loopmix.LoopMixSession? = null
            try {
                val context = kotlinx.coroutines.currentCoroutineContext()
                prepared = com.music.bitchord.playback.loopmix.LoopMixSession.build(
                    plan, track.song.videoId, incoming.song.videoId, sampleRate, 1f,
                ) { side, from, to ->
                    val deck = if (side == com.music.bitchord.playback.smart.LoopMix.Side.OUT) track else incoming
                    desktopLoopRegion(deck.stream, from, to, sampleRate,
                        cacheIdentity = deck.stream.rangeCacheIdentity(deck.song.videoId)) { !context.isActive }
                } ?: return@launch
                val warmup = FloatArray(2048)
                var frame = prepared.renderer.firstFrame()
                while (frame < 0) {
                    if (!context.isActive) throw kotlinx.coroutines.CancellationException()
                    val count = minOf(1024L, -frame).toInt()
                    prepared.renderer.render(frame, warmup, 0, count)
                    frame += count
                }
                if (!context.isActive) throw kotlinx.coroutines.CancellationException()
                val ready = LoopPlayback(prepared, track, incoming)
                val required = ((prepared.clock.elementTrackTime - prepared.handoverRegion.start) * sampleRate).toInt()
                if (required !in 1 until prepared.handoverRegion.left.size) return@launch
                synchronized(loopBuildLock) {
                    if (context.isActive && pendingLoop.compareAndSet(null, ready)) prepared = null
                } // ownership passes to the audio thread only while this builder is still current
                if (prepared == null) DesktopTrackLog.log(
                    "automix loop ready planning_us=$loopPlanUs setup_ms=${(System.nanoTime() - buildStarted) / 1_000_000}",
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { DesktopTrackLog.log("loop preparation failed: ${error.javaClass.simpleName}") }
            finally { prepared?.close() }
        }
    }

    /** Called on the audio thread only. Builders and decoders never own an active renderer. */
    private fun discardLoop() {
        synchronized(loopBuildLock) {
            loopBuildJob?.cancel()
            pendingLoop.getAndSet(null)?.session?.close()
        }
        loopRuntime?.let { runtime ->
            runtime.session.close()
            if (!displaySwitched && upcoming === runtime.incoming) {
                // Preparation moved the live incoming decoder to the final handover. An aborted
                // mix must leave the ordinary gapless/crossfade path at its original cue.
                runtime.incoming.startUs = runtime.incomingStartUs
                runtime.incoming.decoder.seek(runtime.incomingStartUs)
                runtime.incoming.dropTempo()
            }
        }
        loopRuntime = null
        loopAttemptedPair = null
        _state.update { it.copy(mixing = false) }
        DesktopPlayerSettings.automixDetail.value = null
    }

    private fun abortLoop(positionMs: Long) {
        visual.cancel()
        val hadSwitched = displaySwitched
        discardLoop()
        performSeek(positionMs)
        if (!hadSwitched) endBlend()
    }

    private fun loopWordsClear(ready: LoopPlayback): Boolean {
        fun clear(id: String, pick: com.music.bitchord.playback.smart.LoopMix.Pick): Boolean =
            loopLyrics[id]?.spans.orEmpty().none { it.start < pick.loopEnd + .3 && it.certainUntil > pick.loopStart - .3 }
        return clear(ready.outgoing.song.videoId, ready.session.plan.out) && clear(ready.incoming.song.videoId, ready.session.plan.inn)
    }

    private fun acceptLoop(track: Track): LoopPlayback? {
        val ready = pendingLoop.getAndSet(null) ?: return null
        if (ready.outgoing !== track || ready.incoming !== upcoming || fadeRemaining > 0 ||
            !automixEnabled || automixPhraseBars != 0 || playbackSpeed != 1f || skipSilenceEnabled || DesktopListenTogether.state.value.inParty ||
            sink.format.sampleRate != ready.session.sampleRate || sink.format.channels != 2 || !loopWordsClear(ready) ||
            playhead.peek(framesWritten) > (ready.session.plan.out.loopStart * 1_000_000).toLong()) {
            ready.session.close()
            return null
        }
        return ready
    }

    private fun startLoop(ready: LoopPlayback): Boolean {
        val incoming = ready.incoming
        val cueUs = (ready.session.clock.elementTrackTime * 1_000_000).toLong()
        if (!incoming.decoder.seek(cueUs)) { ready.session.close(); return false }
        incoming.dropTempo()
        incoming.startUs = cueUs
        ready.sinkStart = framesWritten
        incomingSourceFrames = 0.0
        waveformJob?.cancel()
        loopRuntime = ready
        DesktopPlayerSettings.smartMixView.value = ready.view
        nextStatsNanos = 0L
        return true
    }

    private fun loopPosition(runtime: LoopPlayback) {
        val clock = runtime.session.clock
        val played = sink.framesPlayed()
        visual.sample(played, framesWritten, playing = !paused)
        if (played < runtime.sinkStart) {
            val position = playhead.at(played) / 1000
            _state.update { it.copy(positionMs = position, positionSampledAtNanos = System.nanoTime(), mixing = false) }
            return
        }
        val seconds = (played - runtime.sinkStart).toDouble() / runtime.session.sampleRate
        val incoming = seconds >= clock.handoffAt
        if (DesktopPlayerSettings.showNerdStats.value) {
            val beat = clock.beatAt(seconds).first
            val rate = clock.plan.let { plan ->
                val interval = clock.beatTimes.getOrNull(beat + 1)?.minus(clock.beatTimes[beat])
                if (interval != null && interval > 0) plan.fold * plan.inn.beatSec / interval else 1.0
            }
            publishAutoMixStats(runtime.outgoing, runtime.incoming.song, null, rate, runtime)
        }
        if (incoming && !displaySwitched) switchDisplay(runtime.incoming)
        val position = com.music.bitchord.playback.smart.LoopMix.positionAt(clock,
            if (incoming) com.music.bitchord.playback.smart.LoopMix.Side.IN else com.music.bitchord.playback.smart.LoopMix.Side.OUT, seconds)
            ?: if (incoming) clock.elementTrackTime else runtime.session.plan.out.loopStart
        _state.update {
            val millis = (position * 1000).toLong()
            it.copy(positionMs = millis, positionSampledAtNanos = System.nanoTime(),
                seeks = it.seeks + if (millis + 200 < it.positionMs) 1 else 0,
                isPlaying = !paused, mixing = true)
        }
        DesktopPlayerSettings.smartMixProgress.value = (seconds / clock.elementAt).toFloat().coerceIn(0f, 1f)
    }

    private fun renderLoop(runtime: LoopPlayback) {
        val session = runtime.session
        val clock = session.clock
        val sampleRate = session.sampleRate
        val end = (clock.elementAt * sampleRate).toLong()
        val handover = ((clock.elementAt - com.music.bitchord.playback.smart.LoopMix.HANDOVER_SEC) * sampleRate).toLong()
        var frames = minOf(1024L, end - runtime.rendered).toInt()
        if (runtime.rendered < handover && runtime.rendered + frames > handover) frames = (handover - runtime.rendered).toInt()
        if (frames <= 0) return
        val output = runtime.samples
        session.renderer.render(runtime.rendered, output, 0, frames)
        if (runtime.rendered >= handover) {
            val region = session.handoverRegion
            for (i in 0 until frames) {
                val time = (runtime.rendered + i).toDouble() / sampleRate
                val at = ((clock.elementTrackTime - (clock.elementAt - time) - region.start) * sampleRate).toInt()
                if (at in region.left.indices) {
                    val into = ((runtime.rendered + i - handover).toDouble() / (end - handover).coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
                    output[i * 2] = output[i * 2] * (1 - into) + region.left[at] * into
                    output[i * 2 + 1] = output[i * 2 + 1] * (1 - into) + region.right[at] * into
                }
            }
        }
        widen(spatial, runtime.outgoing, output, frames * 2)
        equalise(equalizer, output, frames * 2)
        play(runtime.outgoing, output, frames * 2)
        runtime.rendered += frames
        loopPosition(runtime)
        if (runtime.rendered >= end) {
            // The final native samples crossfade into unprocessed source PCM. The live decoder
            // has been seeking/buffering that exact handover point since this mix started.
            loopRuntime = null
            session.close()
            val outgoingEq = equalizer
            equalizer = equalizerIncoming
            equalizerIncoming = outgoingEq
            promoteUpcoming()
            DesktopPlayerSettings.automixDetail.value = null
        }
    }

    private fun publishTransitionWindow(track: Track, plan: TransitionPlan, duration: Long) {
        if (!plan.blocked) prepareLoop(track, _state.value.positionMs, duration)
        val next = upcoming?.song ?: nextSong
        if (next != null) publishAutoMixStats(track, next, plan)
        if (next != null && !plan.blocked && plan.fadeSeconds > 0) {
            val key = "${track.song.videoId}/${next.videoId}/${plan.transitionStart}/${plan.transitionEnd}"
            if (key != mixViewKey) {
                waveformJob?.cancel()
                mixViewKey = key
                fun deck(song: Song, start: Double, end: Double): com.music.bitchord.data.settings.MixDeck {
                    val analysis = analysisFor(song.videoId)
                    return com.music.bitchord.data.settings.MixDeck(song.title, song.artist, song.thumbnailUrl,
                        analysis.bpm, analysis.key, (song.durationText.durationSeconds() * 1000).toLong(),
                        (start - 2).coerceAtLeast(0.0), end + 2)
                }
                val count = 129
                val out = FloatArray(count); val inn = FloatArray(count); val gains = FloatArray(2)
                repeat(count) { index ->
                    DesktopTransitionRide.gains(plan, index.toFloat() / (count - 1), gains)
                    out[index] = gains[0]; inn[index] = gains[1]
                }
                DesktopPlayerSettings.smartMixView.value = com.music.bitchord.data.settings.MixTransitionView(
                    deck(track.song, plan.transitionStart, plan.transitionEnd),
                    deck(next, plan.incomingCueTime, plan.incomingCueTime + plan.fadeSeconds * plan.incomingPlaybackRate),
                    plan.transitionStart, plan.transitionEnd, plan.incomingCueTime,
                    plan.incomingCueTime + plan.fadeSeconds * plan.incomingPlaybackRate,
                    plan.transitionBeats, FloatArray(plan.transitionBeats.coerceAtLeast(0)) { it.toFloat() / plan.transitionBeats }, out, inn)
            }
        }
        val status = analysisStatus(track)
        val markable = !plan.blocked &&
            plan.markerVisible &&
            status.current == TrackAnalysisState.ANALYSED &&
            status.next in MEASURED_ENOUGH_TO_ENTER_ON
        _state.update {
            it.copy(
                transitionWindow = if (markable) {
                    TransitionWindow(
                        start = (plan.transitionStart * 1_000.0 / duration).toFloat().coerceIn(0f, 1f),
                        end = (plan.transitionEnd * 1_000.0 / duration).toFloat().coerceIn(0f, 1f),
                    )
                } else {
                    null
                },
            )
        }
    }

    /**
     * Resolves the held-back addon track once the transition into it is [ADDON_ARM_LEAD_MS] away —
     * Android's arming, with a longer lead because an addon is slower to answer than a cache.
     *
     * The plan is made on the next song's catalogue length, since it has no decoder yet; the
     * analysis it reads is already there, measured on YouTube Opus. A track that would not blend
     * is armed the same distance before its end, so the hand-over is still gapless.
     */
    private fun armAddonUpcoming(song: Song, plan: TransitionPlan, positionMs: Long, duration: Long) {
        if (awaitingArm.get() !== song) return
        val startMs = if (!plan.blocked && plan.fadeSeconds > 0) {
            (plan.transitionStart * 1_000).toLong()
        } else {
            duration - transitionSecondsFor(song) * 1_000L
        }
        if (startMs - positionMs > (if (DesktopDirectSource.active(song)) 25_000L else ADDON_ARM_LEAD_MS)) return
        // Whichever of this thread and a newer [prepareNext] gets there first owns it.
        if (!awaitingArm.compareAndSet(song, null)) return
        DesktopTrackLog.log(
            "arming '${song.title}' ${"%.1f".format((startMs - positionMs).coerceAtLeast(0) / 1_000.0)}s " +
                "before its transition",
        )
        resolveUpcoming(song, race = true)
    }

    private fun TransitionPlan.diagnosticReason(): String? =
        reason.takeIf(String::isNotBlank) ?: policyReasons.takeIf { it.isNotEmpty() }?.joinToString(", ")

    private fun publishAutoMixStats(
        outgoing: Track,
        incoming: Song,
        plan: TransitionPlan?,
        rate: Double = plan?.incomingPlaybackRate ?: 1.0,
        loop: LoopPlayback? = null,
    ) {
        if (!automixEnabled || !DesktopPlayerSettings.showNerdStats.value) return
        val now = System.nanoTime()
        if (now < nextStatsNanos) return
        nextStatsNanos = now + 500_000_000
        fun number(value: Double, places: Int = 1) = "%.${places}f".format(java.util.Locale.ROOT, value)
        fun describe(id: String, label: String, isIncoming: Boolean): String {
            val analysis = analysisFor(id)
            val state = if (analysisSource != null) TrackAnalysisState.ANALYSED else analyzer.stateFor(id)
            val side = if (isIncoming) analysis.headBeats else analysis.tailBeats
            val bpm = side?.bpm ?: analysis.bpm
            val confidence = side?.confidence ?: analysis.beatConfidence
            val measure = analyzer.measurementFor(id)
            return buildString {
                append("$label ${state.name.lowercase()}")
                if (bpm > 0) append(" ${number(bpm)} BPM (${number(confidence, 2)})")
                if (measure?.cacheHit == true) append(" · cache hit")
                if (measure?.cacheHit == false) append(" · cache miss, ${measure.durationMs} ms")
            }
        }
        val modelStatus = when (DesktopAutomixModels.manager.state.value) {
            DesktopAutomixModelState.Ready -> "ready"
            is DesktopAutomixModelState.Downloading -> "downloading"
            is DesktopAutomixModelState.Failed -> "unavailable"
            DesktopAutomixModelState.NotInstalled -> "missing"
        }
        val mixing = when {
            loop != null -> "Instrumental loop · ${number(loop.session.clock.releaseAt)} s · cue " +
                "${number(loop.session.plan.inn.loopStart)} s"
            plan?.blocked == true -> plan.diagnosticReason() ?: "Waiting for transition"
            plan != null -> "${plan.transitionStyle.name.lowercase().replace('_', ' ')} · " +
                "${number(plan.fadeSeconds)} s · cue ${number(plan.incomingCueTime)} s"
            else -> "Waiting for transition"
        }
        val loopStatus = when {
            loop != null -> "loop playing"
            pendingLoop.get() != null -> "loop ready"
            loopBuildJob?.isActive == true -> "loop preparing"
            else -> "no prepared loop"
        }
        DesktopPlayerSettings.automixDetail.value = buildString {
            appendLine(describe(outgoing.song.videoId, "Current", false))
            append(describe(incoming.videoId, "Next", true))
            append(" · models $modelStatus\n")
            append("$mixing · ×${number(rate, 2)} · $loopStatus")
            if (plan != null && !plan.blocked) {
                append(" · vocal overlap ${(plan.vocalOverlap * 100).toInt()}%")
                plan.diagnosticReason()?.let { append(" · $it") }
            }
        }
    }

    /** What the shared planner makes of this pair. */
    private fun transitionPlan(
        track: Track,
        next: Song,
        nextDurationMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): TransitionPlan {
        val manualSeconds = crossfadeSeconds
        val smart = automixEnabled && playbackSpeed == 1f && !skipSilenceEnabled &&
            kotlin.math.abs(deckRate(track) - 1.0) < .0001
        if (!smart && manualSeconds <= 0 && !automixEnabled) return TransitionPlan()
        val plan = planTransition(
            analysis = analysisFor(track.song.videoId),
            nextAnalysis = analysisFor(next.videoId),
            currentTrack = track.song.transitionInfo(durationMs),
            nextTrack = next.transitionInfo(nextDurationMs),
            currentTime = positionMs / 1_000.0,
            duration = durationMs / 1_000.0,
            fadeSeconds = if (manualSeconds > 0) manualSeconds.toDouble() else AUTOMIX_FALLBACK_SECONDS.toDouble(),
            mode = if (smart) CrossfadeMode.SMART else CrossfadeMode.STANDARD,
            albumSequential = !DesktopAudioExtras.automixSameAlbum.value,
            advanced = smart,
            phraseBars = if (smart) automixPhraseBars else 0,
        )
        return plan
    }

    private fun closeEverything() {
        visual.cancel()
        clearVersionFade()
        discardLoop()
        current?.decoder?.close()
        upcoming?.decoder?.close()
        current = null
        upcoming = null
        while (true) {
            when (val command = commands.poll() ?: break) {
                is Command.Start -> command.track.decoder.close()
                is Command.Upcoming -> command.track.decoder.close()
                is Command.ReplaceCurrent -> command.track.decoder.close()
                is Command.SwitchVersion -> {
                    command.track.decoder.close()
                    command.confirmation.complete(false)
                }
                is Command.ReplaceUpcoming -> command.track.decoder.close()
                is Command.RecoverCurrent -> { command.replacement.decoder.close(); command.pendingSubstitute?.cancel() }
                else -> Unit
            }
        }
        sink.close()
    }

    // ---- output precision ------------------------------------------------

    @Volatile private var preferFloat = false
    @Volatile private var spatialEnabled = false

    @Volatile private var equalizerEnabled = false

    @Volatile private var equalizerCurve: EqCurve = EqCurve.FLAT

    @Volatile private var equalizerBalance = 0f
    @Volatile private var skipSilenceEnabled = false
    @Volatile private var karaokeEnabled = false
    @Volatile private var karaokeMix = com.music.bitchord.ui.player.KaraokeMix()
    private val _karaokeStatus = kotlinx.coroutines.flow.MutableStateFlow(com.music.bitchord.ui.player.KaraokeStatus.Off)
    val karaokeStatus: kotlinx.coroutines.flow.StateFlow<com.music.bitchord.ui.player.KaraokeStatus> = _karaokeStatus.asStateFlow()
    @Volatile private var automixPerformance = AutomixPerformanceMode.BALANCED

    @Volatile private var outputMode = DesktopAudioOutputSettings.currentMode()
    @Volatile private var asioDevice = DesktopAudioOutputSettings.asioDevice.value
    @Volatile private var bitPerfectMode = DesktopAudioOutputSettings.bitPerfect.value
    @Volatile private var lockExclusiveVolume = DesktopAudioOutputSettings.lockVolume.value
    @Volatile private var deferredHardwareOpen = false
    @Volatile private var reopenNeedsDecoderSeek = false
    @Volatile private var pausedPositionUs = 0L
    private var pauseStartedAtMs = 0L

    internal fun setOutputMode(mode: DesktopOutputMode) {
        if (outputMode == mode) return
        outputMode = mode
        DesktopAudioOutputSettings.resetFallbackNotice()
        if (thread != null) commands += Command.Reconfigure
    }

    internal fun setAsioDevice(deviceId: String) {
        if (asioDevice == deviceId) return
        asioDevice = deviceId
        DesktopAudioOutputSettings.resetFallbackNotice()
        if (thread != null && outputMode == DesktopOutputMode.ASIO) {
            commands += Command.Reconfigure
        }
    }

    internal fun setBitPerfect(enabled: Boolean) {
        if (bitPerfectMode == enabled) return
        bitPerfectMode = enabled
        if (thread != null) commands += Command.PolicyChanged
    }

    internal fun setLockVolume(enabled: Boolean) {
        if (lockExclusiveVolume == enabled) return
        lockExclusiveVolume = enabled
        if (thread != null) commands += Command.PolicyChanged
        else applyOutputGain()
    }

    internal fun simulateHardwareLostForTest(generation: Long, reason: String) {
        if (thread != null) {
            commands += Command.HardwareLost(generation, reason)
        } else {
            handleHardwareLost(generation, reason)
        }
    }

    /** Android's "Automix performance": how much CPU background analysis may use. */
    fun setAutomixPerformance(mode: AutomixPerformanceMode) {
        automixPerformance = mode
    }

    /** Android's "Spatial audio". */
    /**
     * Aims the equaliser.
     *
     * The curve is rendered by the caller because working out the make-up attenuation walks the
     * whole response ([EqCurve]), and the audio thread is the one place that must not do that.
     */
    fun setEqualizer(enabled: Boolean, curve: EqCurve, balance: Float) {
        equalizerCurve = curve
        equalizerBalance = balance.coerceIn(-1f, 1f)
        equalizerEnabled = enabled
    }

    fun setSpatialAudio(enabled: Boolean) {
        spatialEnabled = enabled
    }

    /** Android's "Skip silence", on the same terms. */
    fun setSkipSilence(enabled: Boolean) {
        skipSilenceEnabled = enabled
        if (thread != null) commands += Command.TransitionSettingsChanged
        if (!enabled) silence?.reset()
    }

    fun setKaraokeEnabled(enabled: Boolean) {
        if (karaokeEnabled == enabled) return
        karaokeEnabled = enabled
        updateKaraokeState(current)
    }

    fun setKaraokeMix(mix: com.music.bitchord.ui.player.KaraokeMix) {
        karaokeMix = mix
        karaokeProcessor?.setMix(mix)
    }

    private fun updateKaraokeState(track: Track?) {
        if (!karaokeEnabled) {
            karaokeProcessor?.enabled = false
            karaokeProcessor?.source = null
            currentKaraokeMasks = null
            karaokeMasks.stop()
            _karaokeStatus.value = com.music.bitchord.ui.player.KaraokeStatus.Off
            return
        }
        DesktopKaraokeModels.inspect()
        val currentItem = track?.toKaraokeItem()
        val nextItem = upcoming?.toKaraokeItem()
        val (curMasks, _) = karaokeMasks.follow(currentItem, nextItem)
        val posUs = playhead.peek(framesWritten)
        curMasks?.playheadAt(posUs / 1_000_000.0)
        currentKaraokeMasks = curMasks
        karaokeProcessor?.apply {
            source = curMasks
            setMix(karaokeMix)
        }
        refreshKaraokeStatus()
    }

    private fun refreshKaraokeStatus() {
        if (!karaokeEnabled) {
            _karaokeStatus.value = com.music.bitchord.ui.player.KaraokeStatus.Off
            return
        }
        if (isDspBypassActive() || (sink.format.channels > 0 && sink.format.channels != 2)) {
            _karaokeStatus.value = com.music.bitchord.ui.player.KaraokeStatus.NotOnThisOutput
            return
        }
        val modelState = DesktopKaraokeModels.manager.state.value
        val masks = currentKaraokeMasks
        _karaokeStatus.value = when {
            modelState is DesktopAutomixModelState.Failed || masks?.failed == true ->
                com.music.bitchord.ui.player.KaraokeStatus.Failed
            masks?.ready == true ->
                com.music.bitchord.ui.player.KaraokeStatus.Singing
            else ->
                com.music.bitchord.ui.player.KaraokeStatus.Preparing
        }
    }

    private fun Track.toKaraokeItem(): DesktopKaraokeMasks.Item {
        val durationSec = (decoder.durationUs ?: 0L).takeIf { it > 0L }?.div(1_000_000.0)
            ?: song.durationText.durationSeconds()
        return DesktopKaraokeMasks.Item(
            id = song.videoId,
            stream = stream,
            durationSeconds = durationSec,
            cacheIdentity = stream.rangeCacheIdentity(song.videoId),
        )
    }

    private fun precisionBytes(): Int = if (preferFloat) 4 else 2

    /** Android's "Output precision", which is two rungs there and two here. */
    fun setOutputPrecision(mode: String) {
        val wanted = mode.uppercase() == "FLOAT_32"
        if (wanted == preferFloat) return
        preferFloat = wanted
        commands += Command.Reconfigure
    }

    /**
     * The whole signal chain as it stands, for the pipeline readout: what arrived, what decoded it,
     * whether it is being resampled, what is processing it, and what it is being written to.
     */
    internal fun pipeline(): DesktopAudioPipeline {
        val track = current
        val decoded = track?.decoder?.outputFormat
        val measured = track?.decoder?.measuredFormat
        val out = sink.format
        val active = sink.activeState
        val dspBypass = isDspBypassActive()
        val effectiveLossless = measured?.isLossless ?: track?.stream?.format?.isLossless
        val raw = DesktopAudioPipeline(
            sourceFormat = track?.stream?.format ?: measured,
            decoderName = track?.stream?.format?.codec ?: measured?.codec,
            decodedSampleRateHz = decoded?.sampleRate,
            decodedChannels = decoded?.channels,
            sourceBitDepth = measured?.bitDepth ?: track?.stream?.format?.bitDepth ?: decoded?.bitDepth,
            sourceChannels = measured?.channels ?: track?.stream?.format?.channels ?: decoded?.channels,
            sourceIsLossless = effectiveLossless,
            outputSampleRateHz = out.sampleRate.takeIf { sink.isOpen },
            outputChannels = out.channels.takeIf { sink.isOpen },
            outputIsFloat = out.isFloat.takeIf { sink.isOpen },
            outputBytesPerSample = out.bytesPerSample.takeIf { sink.isOpen },
            outputValidBits = active.validBits.takeIf { sink.isOpen && it > 0 },
            deviceName = sink.deviceName ?: active.deviceName.takeIf { it.isNotBlank() },
            bufferBytes = sink.bufferBytes,
            bufferMs = active.bufferMs.takeIf { sink.isOpen } ?: 0,
            ringMs = active.ringMs.takeIf { sink.isOpen } ?: 0,
            outputApi = active.outputApi.takeIf { sink.isOpen || active.requestedMode.isExclusiveHardware },
            requestedMode = active.requestedMode,
            effectiveMode = active.effectiveMode,
            bitPerfectRequested = bitPerfectMode,
            dspBypassActive = dspBypass,
            bitPerfectActive = false,
            lockVolumeActive = isLockVolumeActive(),
            appVolumeGain = sink.gain,
            muted = _muted.value,
            fallbackReason = active.fallbackReason,
            equalizerEnabled = if (dspBypass) false else equalizerEnabled,
            skipSilence = if (dspBypass) false else skipSilenceEnabled,
            spatialEnabled = if (dspBypass) false else spatialEnabled,
            playbackSpeed = if (dspBypass) 1f else playbackSpeed,
        )
        return raw.copy(bitPerfectActive = raw.isBitPerfectVerified)
    }

    /** What the device actually accepted, for the settings screen to report. */
    fun outputSummary(): String {
        if (!sink.isOpen) {
            return if (outputMode.isExclusiveHardware && DesktopPlatform.isWindows) {
                "${outputMode.displayName()} (opens on playback)"
            } else {
                "Not started"
            }
        }
        return sink.activeState.shortSummary()
    }

    companion object {
        /** Keep the audio pump responsive to commands while decoder/network I/O is stalled. */
        private const val DECODE_POLL_MS = 100L
        private const val DECODE_POLL_SLEEP_MS = 10L

        /**
         * Longer than both FFmpeg's 15s rw_timeout and the custom range reader's 20s request
         * timeout: only a worker that outlived its own transport timeout is force-reopened.
         */
        private const val BUFFERING_NOTICE_MS = 600L
        private const val DECODE_STALL_RECOVERY_MS = 13_000L
        private const val RECOVERY_SOURCE_TIMEOUT_MS = 15_000L
        private const val MAX_DECODE_RECOVERY_ATTEMPTS = 2

        /** How many times a lossy substitute is asked to be beaten before the question is closed. */
        private const val LOSSLESS_FOLLOW_UPS = 2

        /** Avoid a decoder seek for sub-tick drift while an upgraded rendition is opening. */
        private const val UPGRADE_RESEEK_THRESHOLD_MS = 250L

        /** Equal-power crossfade duration when switching between audio and video cuts. */
        private const val VERSION_FADE_MS = 1_000L

        /** A few actual frames, not merely an opened URL, before an audible stream replacement. */
        private const val UPGRADE_PRIME_SAMPLES = 2_048
        private const val UPGRADE_PRIME_TIMEOUT_MS = 8_000L

        /** Enough of a measurement on the incoming track to cue into it. */
        val MEASURED_ENOUGH_TO_ENTER_ON = setOf(
            TrackAnalysisState.ANALYSED,
            TrackAnalysisState.REFINING,
        )

        /** Where in a blend the player moves to the incoming song: halfway, as on Android. */
        private const val DISPLAY_SWITCH_AT = 0.5f

        /** Jitter tolerated in a republished beat anchor; see [publishBlend]. */
        private const val ANCHOR_TOLERANCE_NANOS = 25_000_000L

        private const val MIX_END_PADDING_FRAMES = 2_048
        private const val DEFAULT_TEMPO_OUTPUT_SAMPLES = 4_096
        private const val TEMPO_STEP_PER_BEAT = 0.0075
        private const val EASE_FALLBACK_SECONDS = 0.5

        /**
         * How far ahead of its transition a held-back addon track is resolved and opened. Android
         * arms 4s ahead from a disk cache; an addon has a network round trip or two and a fresh
         * stream to open, and an incoming track that is not ready by the transition misses it.
         */
        private const val ADDON_ARM_LEAD_MS = 15_000L

        /** How long a better copy waits for the blend into its track to finish: up to a minute. */
        private const val BLEND_WAIT_POLLS = 300
        private const val BLEND_WAIT_POLL_MS = 200L

        const val MAX_CROSSFADE_SECONDS = 12
        const val AUTOMIX_FALLBACK_SECONDS = 6
        private const val EXCLUSIVE_PAUSE_RELEASE_MS = 5_000L
    }
}
