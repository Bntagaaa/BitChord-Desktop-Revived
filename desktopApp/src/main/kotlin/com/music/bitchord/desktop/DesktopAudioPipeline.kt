package com.music.bitchord.desktop

/**
 * The playback signal chain as it stands right now — what the engine can say about each stage
 * between the stream arriving and the samples reaching the device.
 *
 * Every field is nullable because the chain is only partly built until something is playing.
 */
internal data class DesktopAudioPipeline(
    /** What the engine is actually playing, which the screen's own copy can lag behind. */
    val sourceFormat: DesktopStreamFormat? = null,
    val decoderName: String? = null,
    val decodedSampleRateHz: Int? = null,
    val decodedChannels: Int? = null,
    val sourceBitDepth: Int? = null,
    val sourceChannels: Int? = null,
    val sourceIsLossless: Boolean? = null,
    val outputSampleRateHz: Int? = null,
    val outputChannels: Int? = null,
    val outputIsFloat: Boolean? = null,
    val outputBytesPerSample: Int? = null,
    val outputValidBits: Int? = null,
    val deviceName: String? = null,
    val bufferBytes: Int = 0,
    val bufferMs: Int = 0,
    val ringMs: Int = 0,
    val outputApi: String? = null,
    val requestedMode: DesktopOutputMode = DesktopOutputMode.SHARED,
    val effectiveMode: DesktopOutputMode = DesktopOutputMode.SHARED,
    val bitPerfectRequested: Boolean = false,
    val bitPerfectActive: Boolean = false,
    val dspBypassActive: Boolean = bitPerfectActive,
    val lockVolumeActive: Boolean = false,
    val appVolumeGain: Float = 1f,
    val muted: Boolean = false,
    val fallbackReason: String? = null,
    val equalizerEnabled: Boolean = false,
    val skipSilence: Boolean = false,
    val spatialEnabled: Boolean = false,
    val playbackSpeed: Float = 1f,
) {
    /** The decoder under its usual name, the same one the quality badge shows. */
    val decoderLabel: String?
        get() = decoderName?.let { DesktopStreamFormat(codec = it).codecLabel }

    /** Whether the decoder's rate had to be converted to reach the device. */
    val resampling: Boolean
        get() = decodedSampleRateHz != null && outputSampleRateHz != null &&
            decodedSampleRateHz != outputSampleRateHz

    val effectiveSourceBitDepth: Int?
        get() = sourceBitDepth ?: sourceFormat?.bitDepth

    val effectiveSourceChannels: Int?
        get() = sourceChannels ?: sourceFormat?.channels ?: decodedChannels

    val effectiveSourceIsLossless: Boolean?
        get() = sourceIsLossless ?: sourceFormat?.isLossless

    val effectiveOutputBits: Int?
        get() = outputValidBits?.takeIf { it > 0 } ?: outputBytesPerSample?.takeIf { it > 0 }?.times(8)

    val channelRemixed: Boolean
        get() = outputChannels != null &&
            ((decodedChannels != null && decodedChannels != outputChannels) ||
                (effectiveSourceChannels != null && effectiveSourceChannels != outputChannels))

    val bitDepthTruncated: Boolean
        get() {
            val srcBits = effectiveSourceBitDepth?.takeIf { it > 0 } ?: return false
            val outBits = effectiveOutputBits?.takeIf { it > 0 } ?: return false
            // Engine DSP/transport bus is float32 (24-bit integer significand).
            if (srcBits > 24 && (outputIsFloat != true || outBits < 64)) return true
            return if (outputIsFloat == true) {
                if (outBits >= 64) srcBits > 53 else srcBits > 24
            } else {
                outBits < srcBits
            }
        }

    val bitDepthZeroPadded: Boolean
        get() {
            val srcBits = effectiveSourceBitDepth ?: return false
            return !bitDepthTruncated &&
                srcBits > 0 &&
                outputIsFloat != true &&
                (effectiveOutputBits ?: 0) > srcBits
        }

    val unityGain: Boolean
        get() = !muted && (lockVolumeActive || appVolumeGain >= 0.9999f)

    val bitPerfectFailureReasons: List<String>
        get() = buildList {
            if (!fallbackReason.isNullOrBlank()) {
                add("Using Shared fallback ($fallbackReason)")
                return@buildList
            }
            if (!effectiveMode.isExclusiveHardware) {
                add("Routed through ${outputApi?.ifBlank { "Shared" } ?: "Shared"} mixer")
                return@buildList
            }
            if (!dspBypassActive) add("Bit-perfect DSP bypass is off")
            if (resampling) {
                add(
                    "Software resampler (${formatRateKhz(decodedSampleRateHz!!)} → ${formatRateKhz(outputSampleRateHz!!)})",
                )
            }
            if (channelRemixed) {
                add("Channels changed (${effectiveSourceChannels ?: decodedChannels} ch → $outputChannels ch)")
            }
            if (bitDepthTruncated) {
                val srcBits = effectiveSourceBitDepth ?: 0
                val outDesc = if (srcBits > 24 && (outputIsFloat != true || (effectiveOutputBits ?: 0) < 64)) {
                    "24-bit float32 bus"
                } else {
                    "${effectiveOutputBits}-bit"
                }
                add("Bit depth truncated (${srcBits}-bit → $outDesc)")
            }
            if (!unityGain) {
                if (muted) add("Muted (0%)")
                else add("App volume ${(appVolumeGain * 100).toInt()}% (enable Lock 100%)")
            }
            if (effectiveSourceIsLossless == false) {
                add("Lossy source (${sourceFormat?.codecLabel ?: decoderLabel ?: "compressed"})")
            }
        }

    val isBitPerfectVerified: Boolean
        get() = effectiveMode.isExclusiveHardware &&
            dspBypassActive &&
            bitPerfectFailureReasons.isEmpty()

    companion object {
        private fun formatRateKhz(hz: Int): String =
            if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(java.util.Locale.ROOT, hz / 1000.0)
    }
}
