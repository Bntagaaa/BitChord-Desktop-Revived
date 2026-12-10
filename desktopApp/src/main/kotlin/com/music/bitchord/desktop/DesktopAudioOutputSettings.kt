package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean

/** Windows audio output API selection. */
internal enum class DesktopOutputMode(
    val nativeValue: Int,
    val storageValue: String,
) {
    SHARED(0, "SHARED"),
    WASAPI_EXCLUSIVE(1, "WASAPI_EXCLUSIVE"),
    ASIO(2, "ASIO"),
    ;

    val isExclusiveHardware: Boolean
        get() = this == WASAPI_EXCLUSIVE || this == ASIO

    fun displayName(): String = when (this) {
        SHARED -> if (DesktopPlatform.isWindows) "WASAPI Shared" else "Shared"
        WASAPI_EXCLUSIVE -> "WASAPI Exclusive"
        ASIO -> "ASIO"
    }

    companion object {
        fun fromStored(raw: String?): DesktopOutputMode =
            entries.firstOrNull { it.storageValue.equals(raw?.trim(), ignoreCase = true) } ?: SHARED
    }
}

/** Snapshot of the currently negotiated hardware/mixer output path. */
internal data class ActiveOutputState(
    val requestedMode: DesktopOutputMode = DesktopOutputMode.SHARED,
    val effectiveMode: DesktopOutputMode = DesktopOutputMode.SHARED,
    val outputApi: String = if (DesktopPlatform.isWindows) "WASAPI Shared" else "Audio",
    val deviceId: String = "",
    val deviceName: String = "",
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    val validBits: Int = 0,
    val containerBytes: Int = 0,
    val isFloat: Boolean = false,
    val bufferFrames: Int = 0,
    val bufferMs: Int = 0,
    val ringMs: Int = 0,
    val bitPerfectRequested: Boolean = true,
    val bitPerfectActive: Boolean = false,
    val dspBypassActive: Boolean = bitPerfectActive,
    val lockVolumeRequested: Boolean = false,
    val lockVolumeActive: Boolean = false,
    val isHardwareOpen: Boolean = false,
    val opensOnPlayback: Boolean = false,
    val fallbackReason: String? = null,
    val bitPerfectIssue: String? = null,
    val formatLabel: String = "",
) {
    val isFallbackToShared: Boolean
        get() = requestedMode != DesktopOutputMode.SHARED &&
            effectiveMode == DesktopOutputMode.SHARED &&
            !fallbackReason.isNullOrBlank()

    fun bitDepthLabel(): String = when {
        formatLabel.isNotBlank() -> formatLabel
        isFloat -> "32-bit float"
        validBits > 0 -> "$validBits-bit"
        containerBytes > 0 -> "${containerBytes * 8}-bit"
        else -> ""
    }

    fun shortSummary(): String {
        val api = when {
            isFallbackToShared -> "Shared (fallback)"
            effectiveMode == DesktopOutputMode.WASAPI_EXCLUSIVE -> "WASAPI Exclusive"
            effectiveMode == DesktopOutputMode.ASIO -> "ASIO"
            else -> outputApi.ifBlank { "Shared" }
        }
        val parts = buildList {
            add(api)
            if (opensOnPlayback && !isHardwareOpen && requestedMode.isExclusiveHardware) {
                add("opens on playback")
            } else {
                if (sampleRateHz > 0) add(formatRateKhz(sampleRateHz))
                bitDepthLabel().takeIf { it.isNotBlank() }?.let(::add)
                if (bitPerfectActive) {
                    add("Bit-perfect")
                } else if (effectiveMode.isExclusiveHardware && dspBypassActive && !bitPerfectIssue.isNullOrBlank()) {
                    add("Not bit-perfect")
                }
            }
        }
        return parts.joinToString(" · ")
    }

    fun hardwareBadgeText(): String {
        val prefix = when {
            isFallbackToShared -> "Shared (fallback)"
            effectiveMode == DesktopOutputMode.WASAPI_EXCLUSIVE -> "Exclusive"
            effectiveMode == DesktopOutputMode.ASIO -> "ASIO"
            else -> outputApi.ifBlank { "Shared" }
        }
        if (opensOnPlayback && !isHardwareOpen && requestedMode.isExclusiveHardware) {
            return "$prefix (opens on playback)"
        }
        val metrics = buildList {
            if (sampleRateHz > 0) add(formatRateKhz(sampleRateHz))
            bitDepthLabel().takeIf { it.isNotBlank() }?.let(::add)
        }.joinToString(" ")
        val suffix = when {
            bitPerfectActive -> " (Bit-perfect)"
            effectiveMode.isExclusiveHardware && dspBypassActive && bitPerfectIssue?.contains("Resampled", ignoreCase = true) == true -> " (Resampled)"
            effectiveMode.isExclusiveHardware && dspBypassActive && !bitPerfectIssue.isNullOrBlank() -> " (DSP bypassed)"
            else -> ""
        }
        return buildString {
            append(prefix)
            if (metrics.isNotBlank()) append(' ').append(metrics)
            append(suffix)
        }
    }

    companion object {
        fun formatRateKhz(hz: Int): String =
            if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(java.util.Locale.ROOT, hz / 1000.0)
    }
}

/**
 * Persistent preferences and live status for Windows exclusive / ASIO bit-perfect audio output.
 */
internal object DesktopAudioOutputSettings {
    const val KEY_OUTPUT_MODE = "audio_output_mode"
    const val KEY_ASIO_DEVICE = "asio_output_device"
    const val KEY_ASIO_DEVICE_NAME = "asio_output_device_name"
    const val KEY_BIT_PERFECT = "bit_perfect_mode"
    const val KEY_LOCK_VOLUME = "lock_exclusive_volume"

    private val _mode = MutableStateFlow(loadMode())
    val mode: StateFlow<DesktopOutputMode> = _mode

    private val _asioDevice = MutableStateFlow(DesktopPersistence().string(KEY_ASIO_DEVICE))
    val asioDevice: StateFlow<String> = _asioDevice

    private val _asioDeviceName = MutableStateFlow(DesktopPersistence().string(KEY_ASIO_DEVICE_NAME))
    val asioDeviceName: StateFlow<String> = _asioDeviceName

    private val _bitPerfect = MutableStateFlow(DesktopPersistence().boolean(KEY_BIT_PERFECT, true))
    val bitPerfect: StateFlow<Boolean> = _bitPerfect

    private val _lockVolume = MutableStateFlow(DesktopPersistence().boolean(KEY_LOCK_VOLUME, false))
    val lockVolume: StateFlow<Boolean> = _lockVolume

    private val _activeState = MutableStateFlow(idleState())
    val activeState: StateFlow<ActiveOutputState> = _activeState

    private val _retryRevision = MutableStateFlow(0)
    val retryRevision: StateFlow<Int> = _retryRevision

    private val fallbackNotified = AtomicBoolean(false)

    fun currentMode(): DesktopOutputMode =
        if (DesktopPlatform.isWindows) _mode.value else DesktopOutputMode.SHARED

    fun selectMode(mode: DesktopOutputMode) {
        val next = if (DesktopPlatform.isWindows) mode else DesktopOutputMode.SHARED
        DesktopPersistence().saveString(KEY_OUTPUT_MODE, next.storageValue)
        _mode.value = next
        fallbackNotified.set(false)
    }

    fun selectAsioDevice(id: String, name: String) {
        DesktopPersistence().apply {
            saveString(KEY_ASIO_DEVICE, id)
            saveString(KEY_ASIO_DEVICE_NAME, name)
        }
        _asioDevice.value = id
        _asioDeviceName.value = name
        fallbackNotified.set(false)
    }

    fun setBitPerfect(enabled: Boolean) {
        DesktopPersistence().saveBoolean(KEY_BIT_PERFECT, enabled)
        _bitPerfect.value = enabled
    }

    fun setLockVolume(enabled: Boolean) {
        DesktopPersistence().saveBoolean(KEY_LOCK_VOLUME, enabled)
        _lockVolume.value = enabled
    }

    fun resetFallbackNotice() {
        fallbackNotified.set(false)
    }

    fun requestRetry() {
        fallbackNotified.set(false)
        _retryRevision.value = _retryRevision.value + 1
    }

    fun consumeFirstFallbackNotice(): Boolean = fallbackNotified.compareAndSet(false, true)

    fun updateActiveState(state: ActiveOutputState) {
        _activeState.value = state
    }

    fun idleState(
        requestedMode: DesktopOutputMode = currentMode(),
        bitPerfectRequested: Boolean = _bitPerfect.value,
        lockVolumeRequested: Boolean = _lockVolume.value,
        fallbackReason: String? = null,
    ): ActiveOutputState {
        val deviceLabel = when (requestedMode) {
            DesktopOutputMode.ASIO -> selectedAsioLabel()
            DesktopOutputMode.WASAPI_EXCLUSIVE, DesktopOutputMode.SHARED -> DesktopAudioDevices.label()
        }
        val deviceId = when (requestedMode) {
            DesktopOutputMode.ASIO -> _asioDevice.value
            DesktopOutputMode.WASAPI_EXCLUSIVE, DesktopOutputMode.SHARED -> DesktopAudioDevices.selected.value
        }
        val effective = if (!fallbackReason.isNullOrBlank() || !DesktopPlatform.isWindows) {
            DesktopOutputMode.SHARED
        } else {
            requestedMode
        }
        val opensOnPlay = DesktopPlatform.isWindows &&
            effective.isExclusiveHardware &&
            fallbackReason == null
        return ActiveOutputState(
            requestedMode = requestedMode,
            effectiveMode = effective,
            outputApi = effective.displayName(),
            deviceId = deviceId,
            deviceName = deviceLabel,
            bitPerfectRequested = bitPerfectRequested,
            dspBypassActive = effective.isExclusiveHardware && bitPerfectRequested && fallbackReason == null,
            bitPerfectActive = false,
            lockVolumeRequested = lockVolumeRequested,
            lockVolumeActive = effective.isExclusiveHardware && lockVolumeRequested && fallbackReason == null,
            isHardwareOpen = false,
            opensOnPlayback = opensOnPlay,
            fallbackReason = fallbackReason,
        )
    }

    fun selectedAsioLabel(): String {
        val storedId = _asioDevice.value
        val drivers = DesktopWindowsNativeAudio.asioDrivers()
        if (storedId.isBlank()) {
            return drivers.firstOrNull()?.name
                ?: _asioDeviceName.value.ifBlank { "No ASIO driver" }
        }
        return drivers.firstOrNull { it.id.equals(storedId, ignoreCase = true) }?.name
            ?: _asioDeviceName.value.ifBlank { storedId.removePrefix("asio:") }
    }

    fun reloadFromPersistence() {
        _mode.value = loadMode()
        _asioDevice.value = DesktopPersistence().string(KEY_ASIO_DEVICE)
        _asioDeviceName.value = DesktopPersistence().string(KEY_ASIO_DEVICE_NAME)
        _bitPerfect.value = DesktopPersistence().boolean(KEY_BIT_PERFECT, true)
        _lockVolume.value = DesktopPersistence().boolean(KEY_LOCK_VOLUME, false)
        fallbackNotified.set(false)
        _activeState.value = idleState()
    }

    private fun loadMode(): DesktopOutputMode {
        if (!DesktopPlatform.isWindows) return DesktopOutputMode.SHARED
        return DesktopOutputMode.fromStored(DesktopPersistence().string(KEY_OUTPUT_MODE, "SHARED"))
    }
}
