package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.EqLayout
import com.music.bitchord.playback.manualCurve
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.test.*

class DesktopExclusiveAsioTest {
    private val files = mutableListOf<File>()
    private val engines = mutableListOf<DesktopPlaybackEngine>()

    @AfterTest
    fun cleanup() {
        engines.forEach { it.shutdown() }
        files.forEach { it.delete() }
        DesktopAudioOutputSettings.selectMode(DesktopOutputMode.SHARED)
        DesktopAudioOutputSettings.setBitPerfect(true)
        DesktopAudioOutputSettings.setLockVolume(false)
        DesktopAudioOutputSettings.resetFallbackNotice()
    }

    private fun song(id: String) = Song(id, id, "test", null)

    private fun toneWav(seconds: Int = 4, rate: Int = 44100, amplitude: Short = 12_000): DesktopStream {
        val frames = rate * seconds
        val pcm = ByteArray(frames * 4)
        val lo = (amplitude.toInt() and 0xFF).toByte()
        val hi = ((amplitude.toInt() ushr 8) and 0xFF).toByte()
        var i = 0
        while (i < pcm.size) {
            pcm[i] = lo; pcm[i + 1] = hi
            pcm[i + 2] = lo; pcm[i + 3] = hi
            i += 4
        }
        val wav = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(2); putInt(rate); putInt(rate * 4)
            putShort(4); putShort(16); put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()
        val file = File.createTempFile("bitchord-excl-", ".wav").also { files += it; it.writeBytes(wav) }
        return DesktopStream(file.absolutePath)
    }

    private fun toneWav24(seconds: Int = 8, rate: Int = 48_000): DesktopStream {
        val frames = rate * seconds
        val pcm = ByteArray(frames * 6)
        // 24-bit signed value ~0.35 full scale
        val sample24 = 2_900_000
        val b0 = (sample24 and 0xFF).toByte()
        val b1 = ((sample24 ushr 8) and 0xFF).toByte()
        val b2 = ((sample24 ushr 16) and 0xFF).toByte()
        var i = 0
        while (i < pcm.size) {
            pcm[i] = b0; pcm[i + 1] = b1; pcm[i + 2] = b2
            pcm[i + 3] = b0; pcm[i + 4] = b1; pcm[i + 5] = b2
            i += 6
        }
        val wav = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(2); putInt(rate); putInt(rate * 6)
            putShort(6); putShort(24); put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()
        val file = File.createTempFile("bitchord-excl24-", ".wav").also { files += it; it.writeBytes(wav) }
        return DesktopStream(file.absolutePath)
    }

    private class MockExclusiveOutput(
        var mode: DesktopOutputMode = DesktopOutputMode.WASAPI_EXCLUSIVE,
        var forcedRateHz: Int? = null,
    ) : DesktopAudioOutput {
        override var format = DesktopPcmFormat(44100, 2, 4, isFloat = false, bitDepth = 24)
        @Volatile override var gain = 1f
        @Volatile override var isOpen = false
        override val deviceName = "Mock DAC (Exclusive)"
        override val bufferBytes = 4096
        override var generation = 0L
            private set

        @Volatile var openCount = 0
        @Volatile var closeCount = 0
        @Volatile var writes = 0
        @Volatile var lastPeak = 0f
        @Volatile private var frames = 0L
        var bitPerfectPolicy = true
        var lockVolumePolicy = false

        override val activeState: ActiveOutputState
            get() = ActiveOutputState(
                requestedMode = mode,
                effectiveMode = mode,
                outputApi = mode.displayName(),
                deviceId = "mock-dac",
                deviceName = deviceName,
                sampleRateHz = format.sampleRate,
                channels = format.channels,
                validBits = format.bitDepth ?: 24,
                containerBytes = format.bytesPerSample,
                isFloat = format.isFloat,
                bufferFrames = 1920,
                bufferMs = 40,
                ringMs = 125,
                bitPerfectRequested = bitPerfectPolicy,
                bitPerfectActive = isOpen && mode.isExclusiveHardware && bitPerfectPolicy,
                lockVolumeRequested = lockVolumePolicy,
                lockVolumeActive = isOpen && mode.isExclusiveHardware && lockVolumePolicy,
                isHardwareOpen = isOpen,
            )

        override fun isUsingSelection(id: String) = isOpen

        override fun updatePolicy(bitPerfect: Boolean, lockVolume: Boolean) {
            bitPerfectPolicy = bitPerfect
            lockVolumePolicy = lockVolume
        }

        override fun open(requested: DesktopPcmFormat): Result<DesktopPcmFormat> {
            generation++
            openCount++
            val containerBytes = if (DesktopAudioOutputSettings.currentMode().isExclusiveHardware) 4 else requested.bytesPerSample
            format = requested.copy(
                sampleRate = forcedRateHz ?: requested.sampleRate,
                bytesPerSample = containerBytes,
                isFloat = false,
                bitDepth = requested.bitDepth ?: 24,
            )
            isOpen = true
            return Result.success(format)
        }

        override fun write(samples: FloatArray, count: Int): Int {
            var pk = 0f
            for (idx in 0 until count) {
                val v = abs(samples[idx])
                if (v > pk) pk = v
            }
            lastPeak = pk
            Thread.sleep(5)
            frames += (count / format.channels.coerceAtLeast(1)).toLong()
            writes++
            return count * format.bytesPerSample.coerceAtLeast(2)
        }

        override fun framesPlayed(): Long = frames
        override fun pause() {}
        override fun resume() {}
        override fun flush() {}
        override fun drain() {}
        override fun close() {
            if (isOpen) closeCount++
            isOpen = false
        }
    }

    private fun waitFor(desc: String, cond: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < deadline) {
            if (cond()) return
            Thread.sleep(10)
        }
        error("timed out: $desc")
    }

    @Test
    fun `output format telemetry builds exclusive asio and fallback badges`() {
        val exclusive = DesktopAudioPipeline(
            decodedSampleRateHz = 44_100,
            decodedChannels = 2,
            outputSampleRateHz = 44_100,
            outputChannels = 2,
            outputIsFloat = false,
            outputBytesPerSample = 3,
            outputValidBits = 24,
            outputApi = "WASAPI Exclusive",
            requestedMode = DesktopOutputMode.WASAPI_EXCLUSIVE,
            effectiveMode = DesktopOutputMode.WASAPI_EXCLUSIVE,
            bitPerfectActive = true,
        ).toOutputFormat()
        assertTrue(exclusive.carriesHiRes)
        assertEquals("Exclusive 44.1 kHz 24-bit (Bit-perfect)", exclusive.hardwarePath)
        assertEquals("WASAPI Exclusive · 24-bit PCM · 44.1 kHz · Bit-perfect", exclusive.summary)

        val asio = DesktopAudioPipeline(
            outputSampleRateHz = 96_000,
            outputChannels = 2,
            outputIsFloat = false,
            outputBytesPerSample = 4,
            outputValidBits = 32,
            outputApi = "ASIO",
            requestedMode = DesktopOutputMode.ASIO,
            effectiveMode = DesktopOutputMode.ASIO,
            bitPerfectActive = true,
        ).toOutputFormat()
        assertEquals("ASIO 96 kHz 32-bit (Bit-perfect)", asio.hardwarePath)

        val fallback = DesktopAudioPipeline(
            outputSampleRateHz = 48_000,
            outputIsFloat = true,
            outputBytesPerSample = 4,
            outputApi = "WASAPI Shared",
            requestedMode = DesktopOutputMode.WASAPI_EXCLUSIVE,
            effectiveMode = DesktopOutputMode.SHARED,
            fallbackReason = "device in use",
        ).toOutputFormat()
        assertEquals("Shared (fallback)", fallback.hardwarePath)
    }

    @Test
    fun `bit-perfect verification rejects resampling truncation attenuation channel remix and lossy sources`() {
        val flac1644 = DesktopStreamFormat(codec = "flac", sampleRateHz = 44_100, bitDepth = 16, channels = 2)
        val flac2496 = DesktopStreamFormat(codec = "flac", sampleRateHz = 96_000, bitDepth = 24, channels = 2)
        val opus48 = DesktopStreamFormat(codec = "opus", sampleRateHz = 48_000, bitDepth = null, channels = 2)

        // Exact 44.1 kHz / 16-bit lossless match -> verified bit-perfect
        val exactMatch = DesktopAudioPipeline(
            sourceFormat = flac1644,
            decoderName = "flac",
            decodedSampleRateHz = 44_100,
            decodedChannels = 2,
            outputSampleRateHz = 44_100,
            outputChannels = 2,
            outputIsFloat = false,
            outputBytesPerSample = 2,
            outputValidBits = 16,
            outputApi = "WASAPI Exclusive",
            requestedMode = DesktopOutputMode.WASAPI_EXCLUSIVE,
            effectiveMode = DesktopOutputMode.WASAPI_EXCLUSIVE,
            bitPerfectRequested = true,
            dspBypassActive = true,
            appVolumeGain = 1.0f,
        )
        val verifiedExact = exactMatch.copy(bitPerfectActive = exactMatch.isBitPerfectVerified)
        assertTrue(verifiedExact.bitPerfectActive)
        assertFalse(verifiedExact.bitDepthZeroPadded)
        assertEquals("Exclusive 44.1 kHz 16-bit (Bit-perfect)", verifiedExact.toOutputFormat().hardwarePath)

        // 16-bit FLAC zero-padded to 24-bit container at exact 44.1 kHz -> still bit-perfect lossless
        val padded24 = exactMatch.copy(outputBytesPerSample = 4, outputValidBits = 24)
        val verifiedPadded = padded24.copy(bitPerfectActive = padded24.isBitPerfectVerified)
        assertTrue(verifiedPadded.bitPerfectActive)
        assertTrue(verifiedPadded.bitDepthZeroPadded)
        assertFalse(verifiedPadded.bitDepthTruncated)

        // Realtek ASIO 44.1 kHz -> 48.0 kHz software resampler -> NOT bit-perfect
        val resampledAsio = exactMatch.copy(
            outputSampleRateHz = 48_000,
            outputBytesPerSample = 4,
            outputValidBits = 24,
            outputApi = "ASIO",
            requestedMode = DesktopOutputMode.ASIO,
            effectiveMode = DesktopOutputMode.ASIO,
            deviceName = "Realtek ASIO",
            lockVolumeActive = true,
        )
        val verifiedResampled = resampledAsio.copy(bitPerfectActive = resampledAsio.isBitPerfectVerified)
        assertTrue(verifiedResampled.resampling)
        assertFalse(verifiedResampled.bitPerfectActive)
        assertTrue(verifiedResampled.bitPerfectFailureReasons.any { it.contains("44.1 kHz → 48 kHz") })
        val resampledUi = verifiedResampled.toOutputFormat()
        assertEquals("ASIO 48 kHz 24-bit (Resampled)", resampledUi.hardwarePath)
        assertFalse(resampledUi.summary.contains("Bit-perfect"))

        // 24-bit FLAC truncated to 16-bit hardware -> NOT bit-perfect
        val truncated24 = exactMatch.copy(
            sourceFormat = flac2496,
            decodedSampleRateHz = 96_000,
            outputSampleRateHz = 96_000,
            outputBytesPerSample = 2,
            outputValidBits = 16,
        )
        assertTrue(truncated24.bitDepthTruncated)
        assertFalse(truncated24.isBitPerfectVerified)
        assertEquals("Exclusive 96 kHz 16-bit (Truncated)", truncated24.toOutputFormat().hardwarePath)

        // Software app volume attenuation without Lock Volume -> NOT bit-perfect
        val attenuated = exactMatch.copy(appVolumeGain = 0.65f, lockVolumeActive = false)
        assertFalse(attenuated.unityGain)
        assertFalse(attenuated.isBitPerfectVerified)
        assertEquals("Exclusive 44.1 kHz 16-bit (Attenuated)", attenuated.toOutputFormat().hardwarePath)

        // Channel downmix (stereo -> mono) -> NOT bit-perfect
        val remixed = exactMatch.copy(outputChannels = 1)
        assertTrue(remixed.channelRemixed)
        assertFalse(remixed.isBitPerfectVerified)
        assertEquals("Exclusive 44.1 kHz 16-bit (Remixed)", remixed.toOutputFormat().hardwarePath)

        // Lossy Opus stream -> DSP bypassed, NOT labeled Bit-perfect
        val lossy = exactMatch.copy(
            sourceFormat = opus48,
            decoderName = "opus",
            decodedSampleRateHz = 48_000,
            outputSampleRateHz = 48_000,
            outputBytesPerSample = 4,
            outputValidBits = 24,
        )
        assertFalse(lossy.isBitPerfectVerified)
        assertTrue(lossy.bitPerfectFailureReasons.any { it.contains("Lossy source") })
        assertEquals("Exclusive 48 kHz 24-bit (DSP bypassed)", lossy.toOutputFormat().hardwarePath)
    }

    @Test
    fun `bit-perfect mode bypasses EQ spatial speed and locks exclusive unity gain`() {
        val stream = toneWav(seconds = 10)
        val output = MockExclusiveOutput(DesktopOutputMode.WASAPI_EXCLUSIVE)
        val notices = CopyOnWriteArrayList<String>()
        val engine = DesktopPlaybackEngine(
            onEnded = {},
            onCrossfaded = {},
            sink = output,
            onNotice = { notices += it },
            resolveSource = { _, _, _, _ -> Result.success(DesktopLiveResolution(stream)) },
        ).also { engines += it }

        // Enable heavy DSP attenuation (-12 dB EQ) + 2x speed + Spatial + app volume 0.25 + LockVolume
        val attenuatingCurve = manualCurve(List(EqLayout.MANUAL_COUNT) { -12f })
        engine.setEqualizer(enabled = true, curve = attenuatingCurve, balance = 0f)
        engine.setSpatialAudio(true)
        engine.setSkipSilence(true)
        engine.setPlaybackSpeed(2.0f)
        engine.setVolume(0.25f)
        engine.setOutputMode(DesktopOutputMode.WASAPI_EXCLUSIVE)
        engine.setBitPerfect(true)
        engine.setLockVolume(true)
        output.updatePolicy(bitPerfect = true, lockVolume = true)

        engine.load(song("bp-test"))
        waitFor("exclusive PCM written") { output.writes > 2 }

        // Lock volume holds 1.0f unmuted; EQ/Spatial/Speed show bypassed in pipeline readout.
        assertEquals(1.0f, output.gain)
        val bpPipe = engine.pipeline()
        assertTrue(bpPipe.bitPerfectActive)
        assertFalse(bpPipe.equalizerEnabled)
        assertFalse(bpPipe.spatialEnabled)
        assertFalse(bpPipe.skipSilence)
        assertEquals(1f, bpPipe.playbackSpeed)
        val bitPerfectPeak = output.lastPeak
        assertTrue(bitPerfectPeak > 0.30f, "expected unattenuated bit-perfect amplitude, got $bitPerfectPeak")

        // Muting still mutes even when LockVolume is active; unmuting restores unity 1.0f.
        engine.toggleMute()
        assertEquals(0f, output.gain)
        engine.toggleMute()
        assertEquals(1.0f, output.gain)

        // Turning LockVolume OFF while volume = 0.25f drops bitPerfectActive immediately even with bitPerfect = true
        output.updatePolicy(bitPerfect = true, lockVolume = false)
        engine.setLockVolume(false)
        waitFor("attenuation flagged non-bit-perfect") {
            abs(output.gain - 0.25f) < 0.01f && !engine.pipeline().bitPerfectActive && engine.pipeline().dspBypassActive
        }
        assertFalse(engine.pipeline().unityGain)
        assertTrue(engine.pipeline().bitPerfectFailureReasons.any { it.contains("25%") })

        // Turning Bit-perfect & LockVolume OFF re-engages DSP & app gain immediately,
        // and the -12 dB EQ curve + gain attenuates the peak audibly vs bit-perfect.
        output.updatePolicy(bitPerfect = false, lockVolume = false)
        engine.setBitPerfect(false)
        engine.setLockVolume(false)
        waitFor("DSP engaged") {
            abs(output.gain - 0.25f) < 0.01f &&
                !engine.pipeline().bitPerfectActive &&
                engine.pipeline().equalizerEnabled &&
                engine.pipeline().spatialEnabled
        }
        waitFor("EQ attenuation observed") { output.lastPeak < bitPerfectPeak * 0.6f }
    }

    @Test
    fun `engine marks resampled ASIO hardware as DSP bypassed but not bit-perfect`() {
        val stream = toneWav(seconds = 4, rate = 44_100)
        val output = MockExclusiveOutput(DesktopOutputMode.ASIO, forcedRateHz = 48_000)
        val engine = DesktopPlaybackEngine(
            onEnded = {},
            onCrossfaded = {},
            sink = output,
            onNotice = {},
            resolveSource = { _, _, _, _ -> Result.success(DesktopLiveResolution(stream)) },
        ).also { engines += it }

        DesktopAudioOutputSettings.selectMode(DesktopOutputMode.ASIO)
        engine.setOutputMode(DesktopOutputMode.ASIO)
        engine.setBitPerfect(true)
        engine.setLockVolume(true)
        output.updatePolicy(bitPerfect = true, lockVolume = true)

        engine.load(song("resampled-asio-test"))
        waitFor("resampled ASIO writes") { output.writes > 2 }

        val pipe = engine.pipeline()
        assertEquals(44_100, pipe.decodedSampleRateHz)
        assertEquals(48_000, pipe.outputSampleRateHz)
        assertTrue(pipe.resampling)
        assertTrue(pipe.dspBypassActive)
        assertFalse(pipe.bitPerfectActive)
        assertTrue(pipe.bitPerfectFailureReasons.any { it.contains("44.1 kHz → 48 kHz") })
        assertFalse(pipe.toOutputFormat().summary.contains("Bit-perfect"))
    }

    @Test
    fun `remixInterleavedChannels downmixes mono upmixes multichannel and passes stereo untouched`() {
        val stereo = floatArrayOf(0.8f, 0.2f, -0.4f, -0.6f)
        val scratch = FloatArray(16)

        // Passthrough when counts already match
        val (sameBuf, sameCount) = remixInterleavedChannels(stereo, stereo.size, 2, 2, scratch)
        assertSame(stereo, sameBuf)
        assertEquals(4, sameCount)

        // Stereo -> Mono average
        val (monoBuf, monoCount) = remixInterleavedChannels(stereo, stereo.size, 2, 1, scratch)
        assertEquals(2, monoCount)
        assertEquals(0.5f, monoBuf[0], 1e-5f)
        assertEquals(-0.5f, monoBuf[1], 1e-5f)

        // Mono -> Stereo duplicate
        val monoIn = floatArrayOf(0.3f, -0.7f)
        val (stereoBuf, stereoCount) = remixInterleavedChannels(monoIn, monoIn.size, 1, 2, scratch)
        assertEquals(4, stereoCount)
        assertEquals(0.3f, stereoBuf[0], 1e-5f)
        assertEquals(0.3f, stereoBuf[1], 1e-5f)
        assertEquals(-0.7f, stereoBuf[2], 1e-5f)
        assertEquals(-0.7f, stereoBuf[3], 1e-5f)

        // Stereo -> 4ch zero-padded surround
        val (quadBuf, quadCount) = remixInterleavedChannels(stereo, stereo.size, 2, 4, scratch)
        assertEquals(8, quadCount)
        assertEquals(0.8f, quadBuf[0], 1e-5f)
        assertEquals(0.2f, quadBuf[1], 1e-5f)
        assertEquals(0f, quadBuf[2], 1e-5f)
        assertEquals(0f, quadBuf[3], 1e-5f)
    }

    @Test
    fun `two-phase deferred open when paused and hardware disconnect pause`() {
        val stream = toneWav(seconds = 10)
        val output = MockExclusiveOutput(DesktopOutputMode.ASIO)
        val notices = CopyOnWriteArrayList<String>()
        val engine = DesktopPlaybackEngine(
            onEnded = {},
            onCrossfaded = {},
            sink = output,
            onNotice = { notices += it },
            resolveSource = { _, _, _, _ -> Result.success(DesktopLiveResolution(stream)) },
        ).also { engines += it }

        engine.setOutputMode(DesktopOutputMode.ASIO)
        engine.load(song("deferred-test"), playWhenReady = false)
        waitFor("paused track prepared") {
            !engine.state.value.isLoading && engine.state.value.song?.videoId == "deferred-test"
        }
        assertEquals(0, output.openCount, "hardware must stay released when initially paused")
        assertFalse(output.isOpen)

        engine.play()
        waitFor("hardware opens on play") {
            output.openCount == 1 && output.writes > 0 && engine.state.value.isPlaying
        }

        // Stale generation lost notification must be ignored
        engine.simulateHardwareLostForTest(output.generation + 99, "stale reset")
        Thread.sleep(50)
        assertTrue(output.isOpen)

        // Matching generation hardware disconnect closes hardware and pauses cleanly
        engine.simulateHardwareLostForTest(output.generation, "ASIO reset requested")
        waitFor("hardware paused on lost") {
            !output.isOpen && !engine.state.value.isPlaying && notices.any { it.contains("ASIO reset requested") }
        }
    }

    @Test
    fun `windows JNI bridge handles device enumeration error paths and optional hardware playback cleanly`() {
        if (!DesktopPlatform.isWindows) return
        assertTrue(DesktopWindowsNativeAudio.isAvailable(), "bitchord_audio.dll must load cleanly on Windows")

        val wasapi = DesktopWindowsNativeAudio.wasapiDevices()
        assertNotNull(wasapi)
        val asio = DesktopWindowsNativeAudio.asioDrivers()

        // Non-existent WASAPI / ASIO identifiers must fail cleanly with actionable errors on every host/CI VM.
        val missingWasapi = DesktopWindowsNativeAudio.prepare(
            mode = DesktopOutputMode.WASAPI_EXCLUSIVE,
            deviceId = "wasapi:{0.0.0.00000000}.{ffffffff-ffff-ffff-ffff-ffffffffffff}",
            sampleRate = 48_000,
            channels = 2,
            bitDepth = 24,
            exactRateOnly = false,
            generation = 10L,
        )
        assertTrue(missingWasapi.isFailure)
        assertTrue(DesktopWindowsNativeAudio.lastError().isNotBlank())
        assertFalse(DesktopWindowsNativeAudio.isOpen())

        val missingAsio = DesktopWindowsNativeAudio.prepare(
            mode = DesktopOutputMode.ASIO,
            deviceId = "asio:{ffffffff-ffff-ffff-ffff-ffffffffffff}",
            sampleRate = 48_000,
            channels = 2,
            bitDepth = 24,
            exactRateOnly = false,
            generation = 11L,
        )
        assertTrue(missingAsio.isFailure)
        assertTrue(DesktopWindowsNativeAudio.lastError().isNotBlank())
        assertFalse(DesktopWindowsNativeAudio.isOpen())

        // On hosts with active physical/virtual WASAPI endpoints that permit exclusive mode, run full E2E playback
        // through writePcmFully with 8192-sample blocks (32768 bytes when containerBytes == 4).
        if (wasapi.isNotEmpty()) {
            val prep = DesktopWindowsNativeAudio.prepare(
                mode = DesktopOutputMode.WASAPI_EXCLUSIVE,
                deviceId = "",
                sampleRate = 48_000,
                channels = 2,
                bitDepth = 24,
                exactRateOnly = false,
                generation = 77L,
            )
            if (prep.isSuccess) {
                val neg = prep.getOrThrow()
                val pcmFmt = neg.toPcmFormat()
                assertEquals(DesktopOutputMode.WASAPI_EXCLUSIVE, neg.mode)
                assertEquals(neg.containerBytes, pcmFmt.bytesPerSample)
                assertTrue(neg.sampleRate > 0)
                assertTrue(DesktopWindowsNativeAudio.isOpen())

                val block = FloatArray(8192) { idx ->
                    val f = idx / neg.channels
                    0.001f * kotlin.math.sin(2.0 * Math.PI * 440.0 * f / neg.sampleRate).toFloat()
                }
                val writtenBytes = writePcmFully(
                    samples = block,
                    count = block.size,
                    channels = pcmFmt.channels,
                    bytesPerSample = pcmFmt.bytesPerSample,
                    write = { s, n -> DesktopWindowsNativeAudio.write(s, n, 1.0f) },
                    accepted = {},
                )
                assertEquals(block.size * neg.containerBytes, writtenBytes)
                Thread.sleep(250)
                assertTrue(DesktopWindowsNativeAudio.framesPlayed() > 0L)

                DesktopWindowsNativeAudio.pause()
                DesktopWindowsNativeAudio.resume()
                DesktopWindowsNativeAudio.flush()
                DesktopWindowsNativeAudio.drain()
                DesktopWindowsNativeAudio.close()
                assertFalse(DesktopWindowsNativeAudio.isOpen())
            }
        }

        // On hosts with ASIO drivers installed, probe each cleanly and write 8192-sample blocks via writePcmFully
        // (regression guard for 24-in-32 container stride = 32768 bytes).
        for (driver in asio) {
            val prep = DesktopWindowsNativeAudio.prepare(
                mode = DesktopOutputMode.ASIO,
                deviceId = driver.id,
                sampleRate = 48_000,
                channels = 2,
                bitDepth = 24,
                exactRateOnly = false,
                generation = 88L,
            )
            if (prep.isSuccess) {
                val neg = prep.getOrThrow()
                val pcmFmt = neg.toPcmFormat()
                assertEquals(neg.containerBytes, pcmFmt.bytesPerSample)
                val block = FloatArray(8192) { idx ->
                    val f = idx / neg.channels
                    0.001f * kotlin.math.sin(2.0 * Math.PI * 440.0 * f / neg.sampleRate).toFloat()
                }
                val writtenBytes = writePcmFully(
                    samples = block,
                    count = block.size,
                    channels = pcmFmt.channels,
                    bytesPerSample = pcmFmt.bytesPerSample,
                    write = { s, n -> DesktopWindowsNativeAudio.write(s, n, 1.0f) },
                    accepted = {},
                )
                assertEquals(block.size * neg.containerBytes, writtenBytes)
                DesktopWindowsNativeAudio.start()
                Thread.sleep(250)
                DesktopWindowsNativeAudio.close()
                assertFalse(DesktopWindowsNativeAudio.isOpen())
            }
        }
    }

    @Test
    fun `native negotiated container bytes match writePcmFully across padded ASIO and exclusive formats`() {
        val cases = listOf(
            Triple(16, 2, false) to "I16",
            Triple(24, 3, false) to "I24 packed",
            Triple(24, 4, false) to "I24In32 / ASIO Int32LSB24",
            Triple(20, 4, false) to "ASIO Int32LSB20",
            Triple(18, 4, false) to "ASIO Int32LSB18",
            Triple(16, 4, false) to "ASIO Int32LSB16",
            Triple(32, 4, true) to "F32",
            Triple(64, 8, true) to "ASIO Float64",
        )
        val block = FloatArray(8192) { 0.001f }
        for ((spec, label) in cases) {
            val (validBits, containerBytes, isFloat) = spec
            val neg = NativeNegotiatedFormat(
                mode = DesktopOutputMode.ASIO,
                deviceId = "mock",
                deviceName = label,
                sampleRate = 48_000,
                channels = 2,
                validBits = validBits,
                containerBytes = containerBytes,
                isFloat = isFloat,
                bufferFrames = 512,
                bufferMs = 10,
                ringMs = 125,
                formatLabel = if (isFloat) "$validBits-bit float" else "$validBits-bit",
            )
            val fmt = neg.toPcmFormat()
            assertEquals(containerBytes, fmt.bytesPerSample, "container stride mismatch for $label")
            var framesAccepted = 0
            val written = writePcmFully(
                samples = block,
                count = block.size,
                channels = fmt.channels,
                bytesPerSample = fmt.bytesPerSample,
                write = { _, sampleCount -> sampleCount * containerBytes },
                accepted = { framesAccepted += it },
            )
            assertEquals(block.size * containerBytes, written, "byte count mismatch for $label")
            assertEquals(block.size / 2, framesAccepted, "frame count mismatch for $label")
        }
    }

    @Test
    fun `switching between shared wasapi and asio keeps sink format synchronized with container writes`() {
        if (!DesktopPlatform.isWindows) return
        val sink = DesktopAudioSink()
        val prevAsioId = DesktopAudioOutputSettings.asioDevice.value
        val prevAsioName = DesktopAudioOutputSettings.selectedAsioLabel()
        try {
            val sharedReq = DesktopPcmFormat(48_000, 2, 2, isFloat = false, bitDepth = 16)
            val block = FloatArray(8192) { 0.0005f }

            fun exerciseCurrentSink(label: String) {
                val ch = sink.format.channels.coerceAtLeast(1)
                val count = block.size - (block.size % ch)
                var frames = 0
                val written = writePcmFully(
                    samples = block,
                    count = count,
                    channels = ch,
                    bytesPerSample = sink.format.bytesPerSample,
                    write = sink::write,
                    accepted = { frames += it },
                )
                assertEquals(count * sink.format.bytesPerSample, written, "PCM write mismatch after $label")
                assertEquals(count / ch, frames, "Frame count mismatch after $label")
            }

            DesktopAudioOutputSettings.selectMode(DesktopOutputMode.SHARED)
            if (sink.open(sharedReq).isSuccess) exerciseCurrentSink("SHARED initial")

            DesktopAudioOutputSettings.selectMode(DesktopOutputMode.WASAPI_EXCLUSIVE)
            if (sink.open(sharedReq.copy(bitDepth = 24)).isSuccess) exerciseCurrentSink("WASAPI_EXCLUSIVE 24-bit")

            val drivers = DesktopWindowsNativeAudio.asioDrivers()
            if (drivers.isEmpty()) {
                DesktopAudioOutputSettings.selectMode(DesktopOutputMode.ASIO)
                if (sink.open(sharedReq.copy(bitDepth = 24)).isSuccess) exerciseCurrentSink("ASIO default")
            } else {
                for (driver in drivers) {
                    DesktopAudioOutputSettings.selectAsioDevice(driver.id, driver.name)
                    DesktopAudioOutputSettings.selectMode(DesktopOutputMode.ASIO)
                    if (sink.open(sharedReq.copy(bitDepth = 24)).isSuccess) {
                        exerciseCurrentSink("ASIO ${driver.name}")
                    }
                    DesktopAudioOutputSettings.selectMode(DesktopOutputMode.SHARED)
                    if (sink.open(sharedReq).isSuccess) {
                        exerciseCurrentSink("SHARED after ${driver.name}")
                    }
                }
            }
        } finally {
            sink.close()
            DesktopAudioOutputSettings.selectAsioDevice(prevAsioId, prevAsioName)
        }
    }

    @Test
    fun `live playback engine switches between shared exclusive and asio without interrupting PCM writes`() {
        if (!DesktopPlatform.isWindows) return
        val stream = toneWav24(seconds = 8, rate = 48_000)
        val realSink = DesktopAudioSink()
        val notices = CopyOnWriteArrayList<String>()
        val prevAsioId = DesktopAudioOutputSettings.asioDevice.value
        val prevAsioName = DesktopAudioOutputSettings.selectedAsioLabel()
        val engine = DesktopPlaybackEngine(
            onEnded = {},
            onCrossfaded = {},
            sink = realSink,
            onNotice = { notices += it },
            resolveSource = { _, _, _, _ -> Result.success(DesktopLiveResolution(stream)) },
        ).also { engines += it }

        try {
            DesktopAudioOutputSettings.selectMode(DesktopOutputMode.SHARED)
            engine.load(song("live-switch-test"))
            waitFor("initial playback started") { engine.state.value.isPlaying || engine.state.value.error != null }
            if (engine.state.value.error?.contains("No audio output") == true) {
                return
            }
            assertNull(engine.state.value.error)
            Thread.sleep(200)
            assertNull(engine.state.value.error)

            DesktopAudioOutputSettings.selectMode(DesktopOutputMode.WASAPI_EXCLUSIVE)
            waitFor("reconfigured to WASAPI Exclusive request") {
                engine.pipeline().requestedMode == DesktopOutputMode.WASAPI_EXCLUSIVE
            }
            Thread.sleep(250)
            assertNull(engine.state.value.error, "unexpected error in WASAPI Exclusive: ${engine.state.value.error}")

            val drivers = DesktopWindowsNativeAudio.asioDrivers()
            if (drivers.isEmpty()) {
                DesktopAudioOutputSettings.selectMode(DesktopOutputMode.ASIO)
                waitFor("reconfigured to ASIO request") {
                    engine.pipeline().requestedMode == DesktopOutputMode.ASIO
                }
                Thread.sleep(250)
                assertNull(engine.state.value.error, "unexpected error in ASIO: ${engine.state.value.error}")
            } else {
                for (driver in drivers) {
                    DesktopAudioOutputSettings.selectAsioDevice(driver.id, driver.name)
                    DesktopAudioOutputSettings.selectMode(DesktopOutputMode.ASIO)
                    waitFor("ASIO switch to ${driver.name}") {
                        engine.pipeline().requestedMode == DesktopOutputMode.ASIO
                    }
                    Thread.sleep(250)
                    assertNull(engine.state.value.error, "unexpected error on ASIO (${driver.name}): ${engine.state.value.error}")

                    DesktopAudioOutputSettings.selectMode(DesktopOutputMode.SHARED)
                    waitFor("Shared switch after ${driver.name}") {
                        engine.pipeline().requestedMode == DesktopOutputMode.SHARED
                    }
                    Thread.sleep(200)
                    assertNull(engine.state.value.error, "unexpected error switching back to Shared: ${engine.state.value.error}")
                }
            }
        } finally {
            engine.shutdown()
            DesktopAudioOutputSettings.selectAsioDevice(prevAsioId, prevAsioName)
        }
    }
}
