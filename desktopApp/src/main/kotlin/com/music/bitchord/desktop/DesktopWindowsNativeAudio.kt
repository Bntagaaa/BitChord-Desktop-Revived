package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Window
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class NativeNegotiatedFormat(
    val mode: DesktopOutputMode,
    val deviceId: String,
    val deviceName: String,
    val sampleRate: Int,
    val channels: Int,
    val validBits: Int,
    val containerBytes: Int,
    val isFloat: Boolean,
    val bufferFrames: Int,
    val bufferMs: Int,
    val ringMs: Int,
    val formatLabel: String,
) {
    fun toPcmFormat(): DesktopPcmFormat = DesktopPcmFormat(
        sampleRate = sampleRate,
        channels = channels,
        // Native JNI write returns `pushed_samples * container_bytes`, which differs from
        // `validBits / 8` for padded 24-in-32 / 16..20-in-32 and 64-bit float streams.
        bytesPerSample = containerBytes.coerceAtLeast(1),
        isFloat = isFloat,
        bitDepth = validBits.takeIf { !isFloat && it > 0 },
    )
}

/**
 * Windows native exclusive / ASIO playback bridge backed by `bitchord_audio.dll`.
 *
 * All heavy real-time buffering, lock-free SPSC ring transfers, WASAPI Exclusive event-driven
 * rendering, and Steinberg ASIO COM STA pumping live inside the C++ native engine so JVM garbage
 * collection never stalls the audio DAC.
 */
internal object DesktopWindowsNativeAudio {

    private const val LIBRARY = "bitchord_audio"
    private const val INITIAL_DIRECT_FLOATS = 32_768

    private val available: Boolean by lazy {
        DesktopPlatform.isWindows &&
            runCatching { DesktopAnalysisRuntime.loadNative(LIBRARY) }
                .onFailure { DesktopTrackLog.log("native exclusive audio unavailable: ${it.message}") }
                .isSuccess
    }

    @Volatile
    var streamLostListener: ((Long, String) -> Unit)? = null

    private var stagingDirect: ByteBuffer? = null

    fun isAvailable(): Boolean = available

    /** Preloads `bitchord_audio.dll` off the UI thread so window attachment never stalls the EDT. */
    fun preload(): Boolean = available

    fun attachWindow(window: Window): Boolean {
        if (!available || !window.isDisplayable) return false
        val ptr = runCatching { Native.getWindowPointer(window) }.getOrNull()
            ?.let { Pointer.nativeValue(it) }
            ?.takeIf { it != 0L } ?: return false
        runCatching { nativeSetHwnd(ptr) }
        return true
    }

    fun setHwnd(hwndPtr: Long) {
        if (available && hwndPtr != 0L) {
            runCatching { nativeSetHwnd(hwndPtr) }
        }
    }

    fun wasapiDevices(): List<DesktopAudioDevice>? {
        if (!available) return null
        return runCatching {
            nativeListWasapiDevices()
                .toList()
                .chunked(2)
                .map { (id, name) ->
                    val rawId = id.removePrefix("wasapi:")
                    DesktopAudioDevice(rawId, name.ifBlank { rawId }, "")
                }
        }.getOrNull()
    }

    fun defaultWasapiDeviceId(): String? {
        if (!available) return null
        return runCatching { nativeDefaultWasapiDeviceId().takeIf(String::isNotBlank) }.getOrNull()
    }

    fun asioDrivers(): List<DesktopAudioDevice> {
        if (!available) return emptyList()
        return runCatching {
            nativeListAsioDrivers()
                .toList()
                .chunked(2)
                .map { (id, name) ->
                    DesktopAudioDevice(id, name.ifBlank { id.removePrefix("asio:") }, "")
                }
        }.getOrDefault(emptyList())
    }

    fun openAsioPanel(deviceId: String): Result<Unit> = runCatching {
        check(available) { "native Windows audio engine is unavailable" }
        val ok = nativeOpenAsioPanel(deviceId)
        check(ok) { nativeLastError().ifBlank { "Unable to open the ASIO control panel" } }
    }

    fun prepare(
        mode: DesktopOutputMode,
        deviceId: String,
        sampleRate: Int,
        channels: Int,
        bitDepth: Int?,
        exactRateOnly: Boolean,
        generation: Long,
    ): Result<NativeNegotiatedFormat> = runCatching {
        check(available) { "native Windows audio engine is unavailable" }
        check(mode.isExclusiveHardware) { "Native exclusive audio requires WASAPI Exclusive or ASIO" }
        val info = nativePrepare(
            mode.nativeValue,
            deviceId,
            sampleRate.coerceAtLeast(8000),
            channels.coerceAtLeast(1),
            bitDepth ?: 0,
            exactRateOnly,
            generation,
        )
        check(info.size >= 10 && info[0] == 1) {
            nativeLastError().ifBlank { "Unable to initialize ${mode.displayName()}" }
        }
        val negMode = when (info[1]) {
            DesktopOutputMode.ASIO.nativeValue -> DesktopOutputMode.ASIO
            else -> DesktopOutputMode.WASAPI_EXCLUSIVE
        }
        NativeNegotiatedFormat(
            mode = negMode,
            deviceId = nativeDeviceId(),
            deviceName = nativeDeviceName().ifBlank { mode.displayName() },
            sampleRate = info[2],
            channels = info[3],
            validBits = info[4],
            containerBytes = info[5],
            isFloat = info[6] != 0,
            bufferFrames = info[7],
            bufferMs = info[8],
            ringMs = info[9],
            formatLabel = nativeFormatLabel(),
        )
    }

    fun start(): Boolean = if (available) nativeStart() else false

    fun write(samples: FloatArray, count: Int, gain: Float): Int {
        if (!available || count <= 0) return 0
        val safeCount = minOf(count, samples.size)
        if (safeCount <= 0) return 0
        val neededBytes = safeCount * 4
        var direct = stagingDirect
        if (direct == null || direct.capacity() < neededBytes) {
            val allocSamples = maxOf(INITIAL_DIRECT_FLOATS, safeCount)
            direct = ByteBuffer.allocateDirect(allocSamples * 4).order(ByteOrder.nativeOrder())
            stagingDirect = direct
        }
        direct.clear()
        val floatView = direct.asFloatBuffer()
        floatView.put(samples, 0, safeCount)
        return nativeWriteDirect(direct, safeCount, gain)
    }

    fun setGain(gain: Float) {
        if (available) nativeSetGain(gain)
    }

    fun framesPlayed(): Long = if (available) nativeFramesPlayed() else 0L

    fun pause() {
        if (available) nativePause()
    }

    fun resume() {
        if (available) nativeResume()
    }

    fun flush() {
        if (available) nativeFlush()
    }

    fun drain() {
        if (available) nativeDrain()
    }

    fun close() {
        if (available) nativeClose()
    }

    fun isOpen(): Boolean = if (available) nativeIsOpen() else false

    fun deviceName(): String? = if (available) nativeDeviceName().takeIf(String::isNotBlank) else null

    fun lastError(): String = if (available) nativeLastError() else "native audio unavailable"

    /** Invoked from `audio_jni.cpp` on a non-RT dispatcher thread when hardware/driver disconnects. */
    @JvmStatic
    fun onStreamLost(generation: Long, reason: String) {
        DesktopTrackLog.log("audio stream lost (gen=$generation): $reason")
        streamLostListener?.invoke(generation, reason)
    }

    @JvmStatic private external fun nativeSetHwnd(hwndPtr: Long)
    @JvmStatic private external fun nativeListWasapiDevices(): Array<String>
    @JvmStatic private external fun nativeDefaultWasapiDeviceId(): String
    @JvmStatic private external fun nativeListAsioDrivers(): Array<String>
    @JvmStatic private external fun nativeOpenAsioPanel(deviceId: String): Boolean
    @JvmStatic private external fun nativePrepare(
        mode: Int,
        deviceId: String,
        sampleRate: Int,
        channels: Int,
        bitDepth: Int,
        exactRateOnly: Boolean,
        generation: Long,
    ): IntArray
    @JvmStatic private external fun nativeStart(): Boolean
    @JvmStatic private external fun nativeWriteDirect(buffer: ByteBuffer, sampleCount: Int, gain: Float): Int
    @JvmStatic private external fun nativeWrite(samples: FloatArray, sampleCount: Int, gain: Float): Int
    @JvmStatic private external fun nativeSetGain(gain: Float)
    @JvmStatic private external fun nativeFramesPlayed(): Long
    @JvmStatic private external fun nativePause()
    @JvmStatic private external fun nativeResume()
    @JvmStatic private external fun nativeFlush()
    @JvmStatic private external fun nativeDrain()
    @JvmStatic private external fun nativeClose()
    @JvmStatic private external fun nativeIsOpen(): Boolean
    @JvmStatic private external fun nativeDeviceId(): String
    @JvmStatic private external fun nativeDeviceName(): String
    @JvmStatic private external fun nativeFormatLabel(): String
    @JvmStatic private external fun nativeLastError(): String
}
