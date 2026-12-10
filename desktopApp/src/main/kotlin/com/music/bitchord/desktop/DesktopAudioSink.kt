package com.music.bitchord.desktop

import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/** The engine boundary; tests use a collecting sink while decoding real audio. */
internal interface DesktopAudioOutput {
    val format: DesktopPcmFormat
    var gain: Float
    val isOpen: Boolean
    val deviceName: String?
    val bufferBytes: Int
    val activeState: ActiveOutputState get() = ActiveOutputState()
    val generation: Long get() = 0L
    val isHardwareStreamLost: Boolean get() = false
    fun isUsingSelection(id: String): Boolean
    fun open(requested: DesktopPcmFormat): Result<DesktopPcmFormat>
    fun open(requested: DesktopPcmFormat, exactRateOnly: Boolean): Result<DesktopPcmFormat> = open(requested)
    fun needsReopen(decoded: DesktopPcmFormat): Boolean =
        !isOpen || format.sampleRate != decoded.sampleRate || format.channels != decoded.channels
    fun updatePolicy(bitPerfect: Boolean, lockVolume: Boolean) {}
    fun write(samples: FloatArray, count: Int): Int
    fun framesPlayed(): Long
    fun pause()
    fun resume()
    fun flush()
    fun drain()
    fun close()
}

/** The speakers, and the negotiation to reach them. */
internal class DesktopAudioSink(
    private val onNotice: (String) -> Unit = {},
) : DesktopAudioOutput {

    private var line: SourceDataLine? = null

    /** PipeWire's PulseAudio compatibility server (or native PulseAudio). */
    private var linuxPulse: DesktopLinuxPulseSink? = null

    /** True while the Windows shared-mode sink owns the output instead of Java Sound. */
    private var windowsOutput = false

    /** True while native WASAPI Exclusive or ASIO (`bitchord_audio.dll`) owns the output. */
    private var nativeExclusiveOrAsio = false

    private var windowsBufferBytes = 0

    /** The selection for which [line] or native session was opened. */
    private var openedForSelection: String? = null
    private var openedAsioSelection: String? = null
    private var openedMode: DesktopOutputMode = DesktopOutputMode.SHARED
    private var openedSourceRate: Int? = null
    private var openedSourceChannels: Int? = null
    private var openedSourceDepth: Int? = null
    private var currentBitPerfect: Boolean = DesktopAudioOutputSettings.bitPerfect.value
    private var currentLockVolume: Boolean = DesktopAudioOutputSettings.lockVolume.value

    private val generationSeq = AtomicLong(0L)
    override var generation: Long = 0L
        private set
    override val isHardwareStreamLost: Boolean
        get() = nativeExclusiveOrAsio && DesktopPlatform.isWindows && !DesktopWindowsNativeAudio.isOpen()

    override var activeState: ActiveOutputState = DesktopAudioOutputSettings.idleState()
        private set

    /** Reused conversion buffer; only the playback thread touches it. */
    private var staging = ByteArray(0)
    private var pulsePcm: DesktopNativePcm? = null

    /** Kept short: enough to distinguish real samples from a pipeline producing silence. */
    private var diagnosticBlocks = 0

    /** The format the mixer/hardware accepted, valid once [open] has succeeded. */
    override var format: DesktopPcmFormat = DesktopPcmFormat(44_100, 2, 2)
        private set

    /** Playback gain, applied to the samples rather than to a mixer control. */
    @Volatile
    override var gain: Float = 1f

    override val isOpen: Boolean
        get() = nativeExclusiveOrAsio || windowsOutput || linuxPulse != null || line != null

    /** Whether the live line already belongs to the active mode & device selection. */
    override fun isUsingSelection(id: String): Boolean {
        if (!isOpen) return false
        val targetMode = DesktopAudioOutputSettings.currentMode()
        if (nativeExclusiveOrAsio) {
            if (openedMode != targetMode) return false
            return if (targetMode == DesktopOutputMode.ASIO) {
                openedAsioSelection == DesktopAudioOutputSettings.asioDevice.value
            } else {
                openedForSelection == id
            }
        }
        return if (activeState.isFallbackToShared) {
            false
        } else {
            openedMode == targetMode && openedForSelection == id
        }
    }

    override fun needsReopen(decoded: DesktopPcmFormat): Boolean {
        if (!isOpen) return true
        val targetMode = DesktopAudioOutputSettings.currentMode()
        if (openedMode != targetMode) return true
        val selected = DesktopAudioDevices.selected.value
        val asio = DesktopAudioOutputSettings.asioDevice.value
        if (targetMode == DesktopOutputMode.ASIO && openedAsioSelection != asio) return true
        if (targetMode != DesktopOutputMode.ASIO && openedForSelection != selected) return true
        if (nativeExclusiveOrAsio) {
            if (decoded.sampleRate != openedSourceRate ||
                decoded.channels != openedSourceChannels ||
                decoded.bitDepth != openedSourceDepth
            ) {
                return true
            }
            return false
        }
        if (format.sampleRate != decoded.sampleRate || format.channels != decoded.channels) return true
        return false
    }

    override fun updatePolicy(bitPerfect: Boolean, lockVolume: Boolean) {
        currentBitPerfect = bitPerfect
        currentLockVolume = lockVolume
        val dspBypass = activeState.effectiveMode.isExclusiveHardware && bitPerfect && activeState.fallbackReason == null
        val next = activeState.copy(
            bitPerfectRequested = bitPerfect,
            dspBypassActive = dspBypass,
            bitPerfectActive = activeState.bitPerfectActive && dspBypass,
            lockVolumeRequested = lockVolume,
            lockVolumeActive = activeState.effectiveMode.isExclusiveHardware && lockVolume && activeState.fallbackReason == null,
        )
        activeState = next
        DesktopAudioOutputSettings.updateActiveState(next)
    }

    /** Opens the best line/hardware stream the system will give for [requested]. */
    override fun open(requested: DesktopPcmFormat): Result<DesktopPcmFormat> = open(requested, exactRateOnly = false)

    override fun open(requested: DesktopPcmFormat, exactRateOnly: Boolean): Result<DesktopPcmFormat> = runCatching {
        val selectedDevice = DesktopAudioDevices.selected.value
        val selectedAsio = DesktopAudioOutputSettings.asioDevice.value
        val requestedMode = DesktopAudioOutputSettings.currentMode()
        val bitPerfect = DesktopAudioOutputSettings.bitPerfect.value
        val lockVolume = DesktopAudioOutputSettings.lockVolume.value
        currentBitPerfect = bitPerfect
        currentLockVolume = lockVolume

        // Always close any prior exclusive/ASIO handle before opening a new one (or falling back
        // to Shared) so USB DACs do not keep an exclusive lock across transitions.
        val releasedExclusive = nativeExclusiveOrAsio
        if (releasedExclusive) {
            DesktopWindowsNativeAudio.close()
            nativeExclusiveOrAsio = false
            windowsBufferBytes = 0
        }

        var fallbackReason: String? = null
        if (DesktopPlatform.isWindows && requestedMode.isExclusiveHardware) {
            // Release our own shared WASAPI client first so the same DAC doesn't report AUDCLNT_E_DEVICE_IN_USE.
            if (windowsOutput) {
                DesktopWindowsAudio.close()
                windowsOutput = false
                windowsBufferBytes = 0
            }
            val nextGen = generationSeq.incrementAndGet()
            generation = nextGen
            val targetId = if (requestedMode == DesktopOutputMode.ASIO) selectedAsio else selectedDevice
            val exclusiveResult = DesktopWindowsNativeAudio.prepare(
                mode = requestedMode,
                deviceId = targetId,
                sampleRate = requested.sampleRate,
                channels = requested.channels,
                bitDepth = requested.bitDepth,
                exactRateOnly = exactRateOnly,
                generation = nextGen,
            )
            if (exclusiveResult.isSuccess) {
                val neg = exclusiveResult.getOrThrow()
                val previous = line
                line = null
                closeLine(previous)
                nativeExclusiveOrAsio = true
                windowsOutput = false
                windowsBufferBytes = neg.bufferFrames * neg.channels * neg.containerBytes
                openedOn = null
                openedMode = neg.mode
                openedForSelection = selectedDevice
                openedAsioSelection = selectedAsio
                openedSourceRate = requested.sampleRate
                openedSourceChannels = requested.channels
                openedSourceDepth = requested.bitDepth
                val negotiatedFormat = neg.toPcmFormat()
                format = negotiatedFormat
                diagnosticBlocks = 0
                DesktopAudioOutputSettings.resetFallbackNotice()
                val nextState = ActiveOutputState(
                    requestedMode = requestedMode,
                    effectiveMode = neg.mode,
                    outputApi = neg.mode.displayName(),
                    deviceId = neg.deviceId,
                    deviceName = neg.deviceName,
                    sampleRateHz = neg.sampleRate,
                    channels = neg.channels,
                    validBits = neg.validBits,
                    containerBytes = neg.containerBytes,
                    isFloat = neg.isFloat,
                    bufferFrames = neg.bufferFrames,
                    bufferMs = neg.bufferMs,
                    ringMs = neg.ringMs,
                    bitPerfectRequested = bitPerfect,
                    dspBypassActive = bitPerfect,
                    bitPerfectActive = false,
                    lockVolumeRequested = lockVolume,
                    lockVolumeActive = lockVolume,
                    isHardwareOpen = true,
                    opensOnPlayback = false,
                    fallbackReason = null,
                    formatLabel = neg.formatLabel,
                )
                activeState = nextState
                DesktopAudioOutputSettings.updateActiveState(nextState)
                DesktopTrackLog.log(
                    "audio output opened: ${neg.deviceName} · ${neg.sampleRate} Hz · " +
                        "${neg.channels} ch · ${neg.formatLabel.ifBlank { "${neg.validBits}-bit" }} · " +
                        "${neg.mode.displayName()} (${neg.bufferFrames} frames / ${neg.bufferMs}ms, ring ${neg.ringMs}ms)" +
                        if (bitPerfect) " [DSP bypassed]" else "",
                )
                return@runCatching negotiatedFormat
            }
            fallbackReason = exclusiveResult.exceptionOrNull()?.message
                ?: "${requestedMode.displayName()} is unavailable"
            DesktopTrackLog.log("${requestedMode.displayName()} failed; falling back to Shared: $fallbackReason")
            if (DesktopAudioOutputSettings.consumeFirstFallbackNotice()) {
                onNotice("${requestedMode.displayName()} unavailable ($fallbackReason) — using Shared output")
            }
        }

        if (DesktopPlatform.isWindows) {
            var native = DesktopWindowsAudio.open(selectedDevice, requested)
            if (releasedExclusive && native.isFailure) {
                repeat(3) {
                    if (native.isSuccess) return@repeat
                    Thread.sleep(30)
                    native = DesktopWindowsAudio.open(selectedDevice, requested)
                }
            }
            if (native.isSuccess) {
                val previous = line
                line = null
                windowsOutput = true
                windowsBufferBytes = native.getOrThrow()
                // Read live from the native side instead: it moves the stream itself when the
                // Windows default changes or a chosen device is unplugged.
                openedOn = null
                openedMode = DesktopOutputMode.SHARED
                openedForSelection = selectedDevice
                openedAsioSelection = selectedAsio
                openedSourceRate = requested.sampleRate
                openedSourceChannels = requested.channels
                openedSourceDepth = requested.bitDepth
                format = requested
                diagnosticBlocks = 0
                closeLine(previous)
                val nextState = ActiveOutputState(
                    requestedMode = requestedMode,
                    effectiveMode = DesktopOutputMode.SHARED,
                    outputApi = "WASAPI Shared",
                    deviceId = selectedDevice,
                    deviceName = deviceName ?: "Windows system default",
                    sampleRateHz = requested.sampleRate,
                    channels = requested.channels,
                    validBits = if (requested.isFloat) 32 else requested.bytesPerSample * 8,
                    containerBytes = requested.bytesPerSample,
                    isFloat = requested.isFloat,
                    bitPerfectRequested = bitPerfect,
                    bitPerfectActive = false,
                    lockVolumeRequested = lockVolume,
                    lockVolumeActive = false,
                    isHardwareOpen = true,
                    opensOnPlayback = false,
                    fallbackReason = fallbackReason,
                    formatLabel = if (requested.isFloat) "32-bit float" else "${requested.bytesPerSample * 8}-bit",
                )
                activeState = nextState
                DesktopAudioOutputSettings.updateActiveState(nextState)
                DesktopTrackLog.log(
                    "audio output opened: ${deviceName ?: "Windows system default"} · " +
                        "${requested.sampleRate} Hz · ${requested.channels} ch · WASAPI shared" +
                        (fallbackReason?.let { " (fallback: $it)" } ?: ""),
                )
                return@runCatching requested
            }
            DesktopTrackLog.log("WASAPI output unavailable; trying Java Sound: ${native.exceptionOrNull()?.message}")
        }

        if (DesktopPlatform.isLinux &&
            (selectedDevice.isEmpty() || selectedDevice.startsWith(DesktopLinuxPulseAudio.PREFIX))
        ) {
            val native = DesktopLinuxPulseSink.open(selectedDevice, requested)
            if (native.isSuccess) {
                val opened = native.getOrThrow()
                val previousLine = line
                val previousPulse = linuxPulse
                line = null
                linuxPulse = opened
                pulsePcm = DesktopNativePcm.open(requested)
                openedOn = null
                openedMode = DesktopOutputMode.SHARED
                openedForSelection = selectedDevice
                openedSourceDepth = requested.bitDepth
                format = requested
                diagnosticBlocks = 0
                closeLine(previousLine)
                runCatching { previousPulse?.close() }
                val nextState = ActiveOutputState(
                    requestedMode = DesktopOutputMode.SHARED,
                    effectiveMode = DesktopOutputMode.SHARED,
                    outputApi = "PulseAudio / PipeWire",
                    deviceId = selectedDevice,
                    deviceName = opened.outputName,
                    sampleRateHz = requested.sampleRate,
                    channels = requested.channels,
                    validBits = if (requested.isFloat) 32 else requested.bytesPerSample * 8,
                    containerBytes = requested.bytesPerSample,
                    isFloat = requested.isFloat,
                    isHardwareOpen = true,
                )
                activeState = nextState
                DesktopAudioOutputSettings.updateActiveState(nextState)
                DesktopTrackLog.log(
                    "audio output opened: ${opened.outputName} · " +
                        "${requested.sampleRate} Hz · ${requested.channels} ch · PulseAudio / PipeWire",
                )
                return@runCatching requested
            }
            if (selectedDevice.startsWith(DesktopLinuxPulseAudio.PREFIX)) {
                throw IllegalStateException(
                    "Could not open selected audio output: ${native.exceptionOrNull()?.message}",
                    native.exceptionOrNull(),
                )
            }
            DesktopTrackLog.log(
                "PulseAudio default unavailable, trying Java Sound: " + native.exceptionOrNull()?.message,
            )
        }

        if (windowsOutput) {
            DesktopWindowsAudio.close()
            windowsOutput = false
            windowsBufferBytes = 0
        }
        val ladder = buildList {
            add(requested)
            if (requested.isFloat) add(requested.copy(bytesPerSample = 2, isFloat = false))
            for (rate in intArrayOf(48_000, 44_100)) {
                if (rate != requested.sampleRate) {
                    add(requested.copy(sampleRate = rate))
                    add(requested.copy(sampleRate = rate, bytesPerSample = 2, isFloat = false))
                }
            }
            if (requested.channels != 2) add(requested.copy(channels = 2, bytesPerSample = 2, isFloat = false))
        }

        val mixer = DesktopAudioDevices.mixerFor(selectedDevice)
        val supports: (DesktopPcmFormat) -> Boolean = { candidate ->
            if (mixer == null) {
                AudioSystem.isLineSupported(infoFor(candidate))
            } else {
                runCatching { mixer.isLineSupported(infoFor(candidate)) }.getOrDefault(false)
            }
        }
        val accepted = ladder.firstOrNull(supports)
            ?: error("no audio line for any supported format")

        val opened = if (mixer == null) {
            AudioSystem.getLine(infoFor(accepted)) as SourceDataLine
        } else {
            mixer.getLine(infoFor(accepted)) as SourceDataLine
        }
        try {
            opened.open(accepted.toAudioFormat(), accepted.byteRate / 5)
            opened.start()
        } catch (failure: Throwable) {
            runCatching { opened.close() }
            throw failure
        }

        val previous = line
        val previousPulse = linuxPulse
        linuxPulse = null
        pulsePcm = null
        line = opened
        openedOn = mixer?.mixerInfo?.name
        openedMode = DesktopOutputMode.SHARED
        openedForSelection = selectedDevice
        openedSourceRate = requested.sampleRate
        openedSourceChannels = requested.channels
        openedSourceDepth = requested.bitDepth
        format = accepted
        diagnosticBlocks = 0
        closeLine(previous)
        runCatching { previousPulse?.close() }
        val nextState = ActiveOutputState(
            requestedMode = requestedMode,
            effectiveMode = DesktopOutputMode.SHARED,
            outputApi = "Java Sound",
            deviceId = selectedDevice,
            deviceName = openedOn ?: "System default",
            sampleRateHz = accepted.sampleRate,
            channels = accepted.channels,
            validBits = if (accepted.isFloat) 32 else accepted.bytesPerSample * 8,
            containerBytes = accepted.bytesPerSample,
            isFloat = accepted.isFloat,
            bufferFrames = (opened.bufferSize / accepted.frameBytes).coerceAtLeast(0),
            isHardwareOpen = true,
            fallbackReason = fallbackReason,
        )
        activeState = nextState
        DesktopAudioOutputSettings.updateActiveState(nextState)
        DesktopTrackLog.log(
            "audio output opened: ${deviceName ?: "system default"} · " +
                "${accepted.sampleRate} Hz · ${accepted.channels} ch · " +
                (if (accepted.isFloat) "32-bit float" else "${accepted.bytesPerSample * 8}-bit PCM"),
        )
        accepted
    }

    override val deviceName: String?
        get() = runCatching {
            when {
                nativeExclusiveOrAsio -> DesktopWindowsNativeAudio.deviceName() ?: activeState.deviceName
                windowsOutput -> DesktopWindowsAudio.deviceName()
                linuxPulse != null -> linuxPulse?.outputName
                else -> openedOn ?: line?.lineInfo?.toString()
            }
        }.getOrNull()

    private var openedOn: String? = null

    /** How many bytes the open line or Windows endpoint holds at once. */
    override val bufferBytes: Int
        get() = when {
            nativeExclusiveOrAsio -> windowsBufferBytes
            windowsOutput -> windowsBufferBytes
            linuxPulse != null -> linuxPulse?.bufferBytes ?: 0
            else -> line?.bufferSize ?: 0
        }

    /**
     * Hands [count] float samples to the open line and returns how many bytes it took, having
     * packed them into whatever format [open] settled on.
     */
    override fun write(samples: FloatArray, count: Int): Int {
        if (nativeExclusiveOrAsio) {
            val written = DesktopWindowsNativeAudio.write(samples, count, gain)
            diagnose(samples, count, written)
            return written
        }
        if (windowsOutput) {
            val written = DesktopWindowsAudio.write(samples, count, gain)
            diagnose(samples, count, written)
            return written
        }
        if (count <= 0) return 0
        val pulse = linuxPulse
        val target = line
        if (pulse == null && target == null) return 0
        val wanted = count * format.bytesPerSample
        val direct = if (pulse != null) pulsePcm?.pack(samples, count, gain) else null
        val written = when {
            pulse != null && direct != null -> pulse.writeDirect(direct, wanted)
            pulse != null -> pulse.write(convert(samples, count), wanted)
            else -> target!!.write(convert(samples, count), 0, wanted)
        }
        diagnose(samples, count, written)
        return written
    }

    private fun diagnose(samples: FloatArray, count: Int, written: Int) {
        if (diagnosticBlocks < DIAGNOSTIC_BLOCK_LIMIT) {
            diagnosticBlocks++
            val peak = (0 until minOf(count, samples.size)).maxOfOrNull { kotlin.math.abs(samples[it]) } ?: 0f
            if (peak > AUDIBLE_SIGNAL_FLOOR || diagnosticBlocks == DIAGNOSTIC_BLOCK_LIMIT) {
                DesktopTrackLog.log(
                    "audio output signal: peak=${"%.4f".format(java.util.Locale.ROOT, peak)} " +
                        "gain=${"%.2f".format(java.util.Locale.ROOT, gain)} wrote=$written bytes",
                )
                diagnosticBlocks = DIAGNOSTIC_BLOCK_LIMIT
            }
        }
    }

    /** Floats to whatever the device accepted, scaled by [gain]. */
    private fun convert(samples: FloatArray, count: Int): ByteArray {
        val current = format
        val volume = gain
        val bytes = count * current.bytesPerSample
        if (staging.size < bytes) staging = ByteArray(bytes)
        packDesktopPcm(samples, count, volume, current, staging)
        return staging
    }

    /** Frames the device has actually rendered — the honest playback position. */
    override fun framesPlayed(): Long =
        when {
            nativeExclusiveOrAsio -> DesktopWindowsNativeAudio.framesPlayed()
            windowsOutput -> DesktopWindowsAudio.framesPlayed()
            linuxPulse != null -> linuxPulse?.framesPlayed() ?: 0L
            else -> line?.longFramePosition ?: 0L
        }

    override fun pause() {
        when {
            nativeExclusiveOrAsio -> DesktopWindowsNativeAudio.pause()
            windowsOutput -> DesktopWindowsAudio.pause()
            linuxPulse == null -> line?.stop()
        }
    }

    override fun resume() {
        when {
            nativeExclusiveOrAsio -> DesktopWindowsNativeAudio.resume()
            windowsOutput -> DesktopWindowsAudio.resume()
            linuxPulse == null -> line?.start()
        }
    }

    /** Throws away what is queued, so a seek is heard at once. */
    override fun flush() {
        when {
            nativeExclusiveOrAsio -> DesktopWindowsNativeAudio.flush()
            windowsOutput -> DesktopWindowsAudio.flush()
            linuxPulse != null -> linuxPulse?.flush()
            else -> line?.flush()
        }
    }

    /** Waits for the queue to finish, so the end of a track is not clipped. */
    override fun drain() {
        when {
            nativeExclusiveOrAsio -> DesktopWindowsNativeAudio.drain()
            windowsOutput -> DesktopWindowsAudio.drain()
            linuxPulse != null -> linuxPulse?.drain()
            else -> runCatching { line?.drain() }
        }
    }

    override fun close() {
        if (nativeExclusiveOrAsio) {
            DesktopWindowsNativeAudio.close()
            nativeExclusiveOrAsio = false
            windowsBufferBytes = 0
            openedOn = null
            openedForSelection = null
            openedAsioSelection = null
            openedSourceRate = null
            openedSourceChannels = null
            openedSourceDepth = null
            diagnosticBlocks = 0
            val idle = DesktopAudioOutputSettings.idleState()
            activeState = idle
            DesktopAudioOutputSettings.updateActiveState(idle)
            return
        }
        val pulse = linuxPulse
        if (pulse != null) {
            linuxPulse = null
            pulsePcm = null
            openedOn = null
            openedForSelection = null
            diagnosticBlocks = 0
            pulse.close()
            val idle = DesktopAudioOutputSettings.idleState()
            activeState = idle
            DesktopAudioOutputSettings.updateActiveState(idle)
            return
        }
        if (windowsOutput) {
            DesktopWindowsAudio.close()
            windowsOutput = false
            windowsBufferBytes = 0
            openedOn = null
            openedForSelection = null
            diagnosticBlocks = 0
            val idle = DesktopAudioOutputSettings.idleState()
            activeState = idle
            DesktopAudioOutputSettings.updateActiveState(idle)
            return
        }
        val target = line ?: return
        line = null
        openedOn = null
        openedForSelection = null
        diagnosticBlocks = 0
        closeLine(target)
        val idle = DesktopAudioOutputSettings.idleState()
        activeState = idle
        DesktopAudioOutputSettings.updateActiveState(idle)
    }

    private fun closeLine(target: SourceDataLine?) {
        if (target == null) return
        runCatching {
            target.stop()
            target.flush()
            target.close()
        }
    }

    private fun infoFor(candidate: DesktopPcmFormat) =
        DataLine.Info(SourceDataLine::class.java, candidate.toAudioFormat())

    private companion object {
        const val DIAGNOSTIC_BLOCK_LIMIT = 50
        const val AUDIBLE_SIGNAL_FLOOR = 0.001f
    }
}

/** The same format in JavaSound's vocabulary. */
internal fun DesktopPcmFormat.toAudioFormat(): AudioFormat = AudioFormat(
    if (isFloat) AudioFormat.Encoding.PCM_FLOAT else AudioFormat.Encoding.PCM_SIGNED,
    sampleRate.toFloat(),
    bytesPerSample * 8,
    channels,
    frameBytes,
    sampleRate.toFloat(),
    false,
)
