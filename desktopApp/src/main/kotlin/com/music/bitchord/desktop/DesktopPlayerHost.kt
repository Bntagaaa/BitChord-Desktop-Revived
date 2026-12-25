package com.music.bitchord.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import com.music.bitchord.desktop.backdrop.backdrops.layerBackdrop
import com.music.bitchord.desktop.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.connect.ConnectKaraokeState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.lyrics.LyricsTranslation
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.PlayerLayout
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.ui.player.AudioOutputDevice
import com.music.bitchord.ui.player.AudioOutputKind
import com.music.bitchord.ui.player.BluetoothForm
import com.music.bitchord.ui.player.CanvasVideoSpec
import com.music.bitchord.ui.player.KaraokeMix
import com.music.bitchord.ui.player.KaraokeStatus
import com.music.bitchord.ui.player.KaraokeStem
import com.music.bitchord.ui.player.LyricsRomanizationResult
import com.music.bitchord.ui.player.LyricsTranslationResult
import com.music.bitchord.ui.player.MAX_LYRICS_OFFSET_MS
import com.music.bitchord.ui.player.MIN_LYRICS_OFFSET_MS
import com.music.bitchord.ui.player.OutputFormatUi
import com.music.bitchord.ui.player.PartyUi
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerSettingsSource
import com.music.bitchord.ui.player.SystemVolume
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * The desktop's answers to the shared player's [PlayerHost].
 *
 * The player itself is the phone's, line for line; this is only what sits
 * under it here — the desktop's settings, its FFmpeg Canvas decoder, its mixers
 * as outputs, its party, its translation client. The window keeps the few
 * pieces of live state it owns ([volumeLevel], [pipelineDialog]) up to date.
 */
internal object DesktopPlayerHost : PlayerHost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val settings: DesktopPlayerSettings = DesktopPlayerSettings
    override val mobileTextChrome: Boolean = true
    override val appleLiquidGlassPlayerChrome: Boolean = true

    @Composable
    override fun appleLiquidGlassPlayerChromeEnabled(): Boolean =
        !DesktopAppearanceSettings.useOldFullscreenControls.collectAsState().value
    override val desktopOutputLabels: Boolean = true
    override val automixDetailMaxLines: Int = 5

    @Composable
    override fun ProvidePlayerGlassBackdrop(
        content: @Composable (captureModifier: Modifier) -> Unit,
    ) {
        val allowBlur = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME)
        val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
        if (allowBlur && liquidGlassEnabled && isRuntimeShaderSupported()) {
            val backdrop = rememberLayerBackdrop()
            CompositionLocalProvider(LocalDesktopBackdrop provides backdrop) {
                content(Modifier.layerBackdrop(backdrop))
            }
        } else {
            CompositionLocalProvider(LocalDesktopBackdrop provides null) {
                content(Modifier)
            }
        }
    }

    @Composable
    override fun playerLiquidGlassModifier(shape: Shape): Modifier =
        Modifier.desktopApplePlayerLiquidGlass(shape)

    var autoMixVisual: StateFlow<DesktopAutoMixVisualSample?> = MutableStateFlow(null)
    val autoMixCanvasFrame = MutableStateFlow<AutoMixCanvasFrame?>(null)

    @Composable
    override fun AutoMixArtwork(song: Song, canvasVisible: Boolean, modifier: Modifier) {
        DesktopAutoMixOverlay(song, modifier, com.music.bitchord.data.model.PLAYER_ART_PX,
            mini = false, canvasVisible = canvasVisible)
    }

    @Composable
    override fun AutoMixAmbient(song: Song, theme: PlayerTheme, modifier: Modifier) {
        DesktopAutoMixAmbient(song, theme, modifier)
    }

    var mixViewOpen: (Boolean) -> Unit = {}
    override fun onMixViewOpen(open: Boolean) = mixViewOpen(open)
    val videoClock get() = DesktopMusicVideo.clock
    var videoSpeed: Float
        get() = DesktopMusicVideo.speed
        set(value) { DesktopMusicVideo.speed = value }
    override val musicVideoSupported = true
    override val musicVideoEnabled = DesktopVideoBeta.enabled
    override val musicVideoFullscreen = DesktopWindowMode.fullScreen
    override fun setMusicVideoFullscreen(fullscreen: Boolean) {
        if (fullscreen != DesktopWindowMode.fullScreen.value) DesktopWindowMode.toggle()
    }
    override val musicVideoAspect = DesktopMusicVideo.aspect
    override val musicVideoQuality = DesktopMusicVideo.quality
    override fun setMusicVideoQuality(height: Int?) { DesktopMusicVideo.setQuality(height) }
    @Composable
    override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) {
        DesktopMusicVideoSurface(videoId, fit, onRenderedChanged, modifier)
    }
    override fun isMusicVideoRendered(videoId: String): Boolean =
        DesktopMusicVideo.presentation.value?.id == videoId

    override fun cachedCanvas(song: Song): CanvasArtwork? =
        DesktopCanvasClient.cached(song)
            ?.takeUnless { it.source == DesktopCanvasSource.SPOTIFY }
            ?.toShared()

    override suspend fun canvasFor(song: Song): CanvasArtwork? =
        withContext(Dispatchers.IO) { DesktopCanvasClient.lookup(song) }
            ?.takeUnless { it.source == DesktopCanvasSource.SPOTIFY }
            ?.toShared()

    @Composable
    override fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) = DesktopCanvasVideo(spec, modifier)

    // Local files carry their art on the row already; there is no remote store to ask.
    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl

    /** The player's volume, 0..1, as the window holds it. */
    val volumeLevel = MutableStateFlow(1f)

    /** Where a drag on the player's volume bar goes — set by the window. */
    @Volatile
    var onVolumeChange: (Float) -> Unit = { volumeLevel.value = it }

    override val volume: SystemVolume = object : SystemVolume {
        override val level: StateFlow<Float> = volumeLevel.asStateFlow()
        override fun set(level: Float) = onVolumeChange(level.coerceIn(0f, 1f))
        override fun refresh() = Unit
    }

    /** The last list handed to the drawer, for turning a row's id back into a mixer. */
    @Volatile
    private var listed: List<String> = emptyList()

    // Both the floating and fullscreen players observe this list. Enumerate only
    // once per device-change event, off the UI thread (pactl may be slow).
    private val outputDevices by lazy {
        DesktopAudioDevices.changes
            .map { withContext(Dispatchers.IO) { DesktopAudioDevices.available() } }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }

    @Composable
    override fun rememberAudioOutputs(): List<AudioOutputDevice> {
        val selected by DesktopAudioDevices.selected.collectAsState()
        val devices by outputDevices.collectAsState()
        return remember(selected, devices) {
            val defaultId = DesktopAudioDevices.SYSTEM_DEFAULT
            val ids = listOf(defaultId) + devices.map { it.id }
            // An unavailable saved mixer already falls back to the system default.
            val activeId = selected.takeIf { it in ids } ?: defaultId
            listed = ids
            ids.mapIndexed { index, id ->
                val name = if (id == defaultId) {
                    DesktopStrings["d_system_default", "System default"]
                } else {
                    devices.first { it.id == id }.name
                }
                val (kind, form) = classifyDesktopAudioOutput(id, name)
                AudioOutputDevice(
                    id = index,
                    name = name,
                    kind = kind,
                    isActive = id == activeId,
                    form = form,
                )
            }
        }
    }

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = onOpen

    @Composable
    override fun PlatformAudioOutputMenu(
        anchor: Rect?,
        onDismiss: () -> Unit,
        onOpenPipeline: () -> Unit,
        onOpenCast: () -> Unit,
    ): Boolean {
        DesktopAudioOutputMenu(
            onDismiss = onDismiss,
            anchor = anchor,
            onOpenPipeline = onOpenPipeline,
            onOpenCast = onOpenCast,
        )
        return true
    }

    override fun selectAudioOutput(id: Int?) {
        val device = id?.let { listed.getOrNull(it) } ?: DesktopAudioDevices.SYSTEM_DEFAULT
        DesktopAudioDevices.select(device)
    }

    /** The engine's output stage, kept current by the window. */
    val pipeline = MutableStateFlow(DesktopAudioPipeline())

    override val outputFormat: StateFlow<OutputFormatUi> = pipeline
        .map { it.toOutputFormat() }
        .stateIn(scope, SharingStarted.Eagerly, OutputFormatUi())

    override val party: StateFlow<PartyUi> = DesktopListenTogether.state
        .map {
            PartyUi(
                inParty = it.inParty,
                controlsLocked = it.controlsLocked,
                members = it.members,
                you = it.you,
                code = it.code,
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, PartyUi())

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult =
        when (val result = LyricsTranslation.translate(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.Result.Translated -> LyricsTranslationResult.Translated(result.lines)
            is LyricsTranslation.Result.SameLanguage -> LyricsTranslationResult.SameLanguage(result.language)
            LyricsTranslation.Result.Unavailable -> LyricsTranslationResult.Unavailable
        }

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult =
        when (val result = LyricsTranslation.romanize(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.RomanizationResult.Romanized -> LyricsRomanizationResult.Romanized(result.lines)
            LyricsTranslation.RomanizationResult.AlreadyRomanized -> LyricsRomanizationResult.AlreadyRomanized
            LyricsTranslation.RomanizationResult.Unavailable -> LyricsRomanizationResult.Unavailable
        }

    /** The newest notice, for the window to show and clear. */
    val messages = MutableStateFlow<String?>(null)

    override fun showMessage(message: String) {
        messages.value = message
    }

    /** Opens the LAN Connect pairing panel from anywhere in the shared player chrome. */
    @Volatile
    var onOpenConnect: (() -> Unit)? = null

    /** The desktop's signal-chain readout, supplied by the window that has the engine. */
    @Volatile
    var pipelineDialog: (@Composable (onDismiss: () -> Unit) -> Unit)? = null

    @Composable
    override fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) {
        pipelineDialog?.invoke(onDismiss)
    }
}

/**
 * The shared player's settings, as flows the desktop window feeds from its own
 * state. What the desktop has no setting for keeps the phone's default.
 */
internal object DesktopPlayerSettings : PlayerSettingsSource {
    private val persistence by lazy { DesktopPersistence() }

    override val animatedCanvas = MutableStateFlow(true)
    override val audioQualityCellular = MutableStateFlow(AudioQuality.LOSSLESS)
    override val audioQualityWifi = MutableStateFlow(AudioQuality.LOSSLESS)
    override val canvasOverCellular = MutableStateFlow(true)
    override val fullBleedArtwork = MutableStateFlow(false)
    override val showTotalDuration = DesktopAppearanceSettings.showTotalDuration
    override val hideSongStatus = MutableStateFlow(false)
    override val hideLyricsPreview = DesktopAppearanceSettings.hideLyricsPreview
    override val hideVolumeBar = DesktopAppearanceSettings.hideVolumeBar
    override val showQueueHistory = DesktopAppearanceSettings.showQueueHistory
    override val lastPlayerScreen = MutableStateFlow(
        runCatching { LastPlayerScreen.valueOf(persistence.string(KEY_LAST_SCREEN, "MAIN")) }
            .getOrDefault(LastPlayerScreen.MAIN),
    )
    override val legacyMeshGradient = MutableStateFlow(false)
    override val playerTheme = DesktopPlayerThemeSettings.theme
    override val playerLayout = DesktopPlayerLayoutSettings.layout
    override val lyricsBlur = MutableStateFlow(true)
    override val lyricsOffsetMs = MutableStateFlow(
        persistence.int(KEY_LYRICS_OFFSET, 0).coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS),
    )
    override val lyricsSourceOrder = MutableStateFlow<List<LyricsSource>>(LyricsSource.offered)

    // A desktop is never on a metered link as far as this app can tell.
    override val meteredConnection = MutableStateFlow<Boolean?>(false)
    override val preferUsbDac = MutableStateFlow(false)
    override val disableSpotifyCanvas = DesktopAppearanceSettings.disableSpotifyCanvas
    override val prioritizeSpotifyCanvas = MutableStateFlow(false)
    override val reduceAnimation = DesktopAppearanceSettings.reduceAnimation
    override val reduceDynamicBlur = DesktopAppearanceSettings.reduceDynamicBlur
    override val disableBlendEffects = DesktopAppearanceSettings.disableBlendEffects
    override val showNerdStats = MutableStateFlow(false)
    override val smartAnalysis = MutableStateFlow(SmartAnalysis())
    override val smartFadeEnabled = MutableStateFlow(false)
    override val smartMixInProgress = MutableStateFlow(false)
    override val automixDetail = MutableStateFlow<String?>(null)
    val automixArtwork = MutableStateFlow(false)
    val automixMiniArtwork = MutableStateFlow(false)
    @Volatile var skipArtworkThrough = 0L
    @Volatile var skipMiniArtworkThrough = 0L
    override val smartMixView = MutableStateFlow<com.music.bitchord.data.settings.MixTransitionView?>(null)
    override val smartMixProgress = MutableStateFlow(0f)
    override val smartMixBlend = MutableStateFlow<MixBlend?>(null)
    override val smartTransitionWindow = MutableStateFlow<TransitionWindow?>(null)
    override val spotifyCanvasAutoHide = MutableStateFlow(true)
    override val syncedLyrics = MutableStateFlow(true)
    override val translationLanguage: StateFlow<String> = DesktopTranslationSetting.language
    override val versionAlignmentInProgress = MutableStateFlow(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val localKaraokeFeature = MutableStateFlow(persistence.boolean(KEY_KARAOKE_FEATURE, true))
    val localKaraokeEnabled = MutableStateFlow(false)
    val localKaraokeMix = MutableStateFlow(
        KaraokeMix(
            vocals = persistence.float(KEY_KARAOKE_VOCALS, 0.2f).coerceIn(0f, 1f),
            drums = persistence.float(KEY_KARAOKE_DRUMS, 1f).coerceIn(0f, 1f),
            bass = persistence.float(KEY_KARAOKE_BASS, 1f).coerceIn(0f, 1f),
            other = persistence.float(KEY_KARAOKE_OTHER, 1f).coerceIn(0f, 1f),
        ),
    )
    val localKaraokeStatus = MutableStateFlow(KaraokeStatus.Off)

    override val karaokeFeature: StateFlow<Boolean> = combine(
        PhoneConnectController.remote,
        localKaraokeFeature,
    ) { remote, local ->
        if (remote.active) local || remote.karaoke != null else local
    }.stateIn(scope, SharingStarted.Eagerly, localKaraokeFeature.value)

    override val karaokeEnabled: StateFlow<Boolean> = combine(
        PhoneConnectController.remote,
        localKaraokeEnabled,
    ) { remote, local ->
        if (remote.active) remote.karaoke?.enabled ?: false else local
    }.stateIn(scope, SharingStarted.Eagerly, localKaraokeEnabled.value)

    override val karaokeMix: StateFlow<KaraokeMix> = combine(
        PhoneConnectController.remote,
        localKaraokeMix,
    ) { remote, local ->
        if (remote.active) remote.karaoke?.toKaraokeMix() ?: local else local
    }.stateIn(scope, SharingStarted.Eagerly, localKaraokeMix.value)

    override val karaokeStatus: StateFlow<KaraokeStatus> = combine(
        PhoneConnectController.remote,
        localKaraokeStatus,
    ) { remote, local ->
        if (remote.active) remote.karaoke?.status?.toKaraokeStatus() ?: KaraokeStatus.Off else local
    }.stateIn(scope, SharingStarted.Eagerly, localKaraokeStatus.value)

    override val karaokeUnsupported = MutableStateFlow(false)

    override fun setLastPlayerScreen(value: LastPlayerScreen) {
        lastPlayerScreen.value = value
        persistence.saveString(KEY_LAST_SCREEN, value.name)
    }

    override fun setLyricsOffsetMs(value: Int) {
        val clamped = value.coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        lyricsOffsetMs.value = clamped
        persistence.saveInt(KEY_LYRICS_OFFSET, clamped)
    }

    override fun setKaraokeEnabled(on: Boolean) {
        if (PhoneConnectController.remote.value.active) {
            if (on) {
                if (!localKaraokeFeature.value) {
                    DesktopPlayerHost.showMessage("Enable Karaoke Mode in Desktop Settings first")
                    return
                }
                if (PhoneConnectController.remote.value.karaoke?.featureEnabled == false) {
                    val phoneName = PhoneConnectController.remote.value.deviceName
                        ?.takeIf { it.isNotBlank() } ?: "your phone"
                    DesktopPlayerHost.showMessage("Enable Karaoke Mode in Settings on $phoneName first")
                    return
                }
            }
            PhoneConnectController.setKaraokeEnabled(on)
            return
        }
        localKaraokeEnabled.value = on && localKaraokeFeature.value
        if (!localKaraokeEnabled.value) localKaraokeStatus.value = KaraokeStatus.Off
    }

    override fun setKaraokeLevel(stem: KaraokeStem, value: Float) {
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.setKaraokeLevel(stem, value)
            return
        }
        setLocalKaraokeLevel(stem, value)
    }

    private fun setLocalKaraokeLevel(stem: KaraokeStem, value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        localKaraokeMix.value = localKaraokeMix.value.with(stem, clamped)
        val key = when (stem) {
            KaraokeStem.Vocals -> KEY_KARAOKE_VOCALS
            KaraokeStem.Drums -> KEY_KARAOKE_DRUMS
            KaraokeStem.Bass -> KEY_KARAOKE_BASS
            KaraokeStem.Other -> KEY_KARAOKE_OTHER
        }
        persistence.saveFloat(key, clamped)
    }

    fun applyLocalKaraoke(state: ConnectKaraokeState) {
        val clean = state.sanitized()
        setLocalKaraokeLevel(KaraokeStem.Vocals, clean.vocals)
        setLocalKaraokeLevel(KaraokeStem.Drums, clean.drums)
        setLocalKaraokeLevel(KaraokeStem.Bass, clean.bass)
        setLocalKaraokeLevel(KaraokeStem.Other, clean.other)
        localKaraokeEnabled.value = clean.enabled && localKaraokeFeature.value
        if (!localKaraokeEnabled.value) localKaraokeStatus.value = KaraokeStatus.Off
    }

    fun snapshotLocalKaraoke(): ConnectKaraokeState {
        val mix = localKaraokeMix.value
        return ConnectKaraokeState(
            enabled = localKaraokeEnabled.value,
            vocals = mix.vocals,
            drums = mix.drums,
            bass = mix.bass,
            other = mix.other,
            status = localKaraokeStatus.value.toWireStatus(),
            featureEnabled = localKaraokeFeature.value,
        )
    }

    fun setKaraokeFeature(on: Boolean) {
        localKaraokeFeature.value = on
        persistence.saveBoolean(KEY_KARAOKE_FEATURE, on)
        if (!on) {
            localKaraokeEnabled.value = false
            localKaraokeStatus.value = KaraokeStatus.Off
        }
        DesktopConnectHost.onPlaybackChanged()
    }

    private const val KEY_LAST_SCREEN = "last_player_screen"
    private const val KEY_LYRICS_OFFSET = "lyrics_offset_ms"
    private const val KEY_KARAOKE_FEATURE = "karaoke_feature"
    private const val KEY_KARAOKE_VOCALS = "karaoke_vocals"
    private const val KEY_KARAOKE_DRUMS = "karaoke_drums"
    private const val KEY_KARAOKE_BASS = "karaoke_bass"
    private const val KEY_KARAOKE_OTHER = "karaoke_other"
}

internal fun KaraokeStatus.toWireStatus(): String = when (this) {
    KaraokeStatus.Off -> ConnectProtocol.KARAOKE_OFF
    KaraokeStatus.Preparing -> ConnectProtocol.KARAOKE_PREPARING
    KaraokeStatus.Singing -> ConnectProtocol.KARAOKE_SINGING
    KaraokeStatus.NotOnThisOutput -> ConnectProtocol.KARAOKE_NOT_ON_THIS_OUTPUT
    KaraokeStatus.Failed -> ConnectProtocol.KARAOKE_FAILED
}

internal fun String.toKaraokeStatus(): KaraokeStatus = when (trim().uppercase()) {
    ConnectProtocol.KARAOKE_PREPARING -> KaraokeStatus.Preparing
    ConnectProtocol.KARAOKE_SINGING -> KaraokeStatus.Singing
    ConnectProtocol.KARAOKE_NOT_ON_THIS_OUTPUT -> KaraokeStatus.NotOnThisOutput
    ConnectProtocol.KARAOKE_FAILED -> KaraokeStatus.Failed
    else -> KaraokeStatus.Off
}

internal fun ConnectKaraokeState.toKaraokeMix(): KaraokeMix = KaraokeMix(
    vocals = vocals.coerceIn(0f, 1f),
    drums = drums.coerceIn(0f, 1f),
    bass = bass.coerceIn(0f, 1f),
    other = other.coerceIn(0f, 1f),
)

/**
 * Desktop endpoints do not expose Android's AudioDeviceInfo form factor. Use the
 * endpoint id as well as its display name (bluez_output identifies Linux Bluetooth).
 * System default is intentionally the AirPlay glyph: the app follows the OS and
 * cannot reliably infer which physical device an arbitrary default mixer represents.
 */
internal fun classifyDesktopAudioOutput(id: String, name: String): Pair<AudioOutputKind, BluetoothForm> {
    if (id == DesktopAudioDevices.SYSTEM_DEFAULT) return AudioOutputKind.PHONE to BluetoothForm.UNKNOWN
    val n = "$id $name".lowercase(Locale.ROOT)
    val buds = "buds" in n || "airpods" in n || "true wireless" in n || "earbuds" in n
    val bluetooth = "bluetooth" in n || "bluez" in n || buds
    if (bluetooth) {
        val form = when {
            Regex("""\b(car|automotive|android auto)\b""").containsMatchIn(n) -> BluetoothForm.CAR
            "airpods max" in n -> BluetoothForm.HEADPHONES
            buds -> BluetoothForm.BUDS
            "speaker" in n || "soundbar" in n -> BluetoothForm.SPEAKER
            "headphone" in n || "headset" in n || "hands-free" in n -> BluetoothForm.HEADPHONES
            else -> BluetoothForm.UNKNOWN
        }
        return AudioOutputKind.BLUETOOTH to form
    }
    val kind = when {
        "hdmi" in n || "displayport" in n || "display audio" in n || "nvidia" in n -> AudioOutputKind.HDMI
        "usb" in n || "dac" in n -> AudioOutputKind.USB
        "headphone" in n || "headset" in n || "earphone" in n || "earpods" in n -> AudioOutputKind.WIRED
        else -> AudioOutputKind.OTHER
    }
    return kind to BluetoothForm.UNKNOWN
}

internal fun DesktopAudioPipeline.toOutputFormat(): OutputFormatUi {
    val depth = when {
        outputIsFloat == true -> if (outputValidBits == 64) "64-bit float" else "32-bit float"
        outputValidBits != null && outputValidBits > 0 -> "$outputValidBits-bit PCM"
        outputBytesPerSample != null -> "${outputBytesPerSample * 8}-bit PCM"
        else -> null
    }
    val rate = outputSampleRateHz?.takeIf { it > 0 }
        ?.let { "${"%.1f".format(Locale.ROOT, it / 1000f).removeSuffix(".0")} kHz" }
    val shortBits = when {
        outputIsFloat == true -> if (outputValidBits == 64) "64-bit float" else "32-bit float"
        outputValidBits != null && outputValidBits > 0 -> "$outputValidBits-bit"
        outputBytesPerSample != null -> "${outputBytesPerSample * 8}-bit"
        else -> null
    }
    val statusSuffix = when {
        bitPerfectActive -> " (Bit-perfect)"
        effectiveMode.isExclusiveHardware && outputSampleRateHz != null -> when {
            resampling -> " (Resampled)"
            channelRemixed -> " (Remixed)"
            bitDepthTruncated -> " (Truncated)"
            !unityGain -> if (muted) " (Muted)" else " (Attenuated)"
            dspBypassActive -> " (DSP bypassed)"
            else -> ""
        }
        else -> ""
    }
    val hardwarePath = when {
        !fallbackReason.isNullOrBlank() -> "Shared (fallback)"
        effectiveMode == DesktopOutputMode.WASAPI_EXCLUSIVE -> {
            val metrics = listOfNotNull(rate, shortBits).joinToString(" ")
            if (metrics.isNotBlank()) "Exclusive $metrics$statusSuffix" else "Exclusive (opens on playback)"
        }
        effectiveMode == DesktopOutputMode.ASIO -> {
            val metrics = listOfNotNull(rate, shortBits).joinToString(" ")
            if (metrics.isNotBlank()) "ASIO $metrics$statusSuffix" else "ASIO (opens on playback)"
        }
        requestedMode.isExclusiveHardware && outputSampleRateHz == null ->
            "${requestedMode.displayName()} (opens on playback)"
        else -> ""
    }
    val apiLabel = when {
        !fallbackReason.isNullOrBlank() -> "Shared (fallback)"
        effectiveMode.isExclusiveHardware -> effectiveMode.displayName()
        else -> outputApi?.takeIf { it.isNotBlank() }
    }
    val summaryParts = buildList {
        if (effectiveMode.isExclusiveHardware || !fallbackReason.isNullOrBlank()) {
            apiLabel?.let(::add)
        }
        depth?.let(::add)
        rate?.let(::add)
        when {
            bitPerfectActive -> add("Bit-perfect")
            effectiveMode.isExclusiveHardware && outputSampleRateHz != null && resampling -> add("Resampled")
            effectiveMode.isExclusiveHardware && outputSampleRateHz != null && !unityGain -> add("Attenuated")
            effectiveMode.isExclusiveHardware && outputSampleRateHz != null && dspBypassActive -> add("DSP bypassed")
        }
    }
    return OutputFormatUi(
        summary = summaryParts.joinToString(" · "),
        carriesHiRes = outputIsFloat == true ||
            (outputValidBits ?: ((outputBytesPerSample ?: 2) * 8)) > 16 ||
            (outputSampleRateHz ?: 0) > 48_000,
        hardwarePath = hardwarePath,
    )
}

/** The shared provider a desktop source name refers to, matched on its label. */
internal fun lyricsSourceNamed(name: String): LyricsSource? =
    LyricsSource.entries.firstOrNull { it.label.equals(name, ignoreCase = true) }
        ?: LyricsSource.entries.firstOrNull { it.name.equals(name.replace(' ', '_'), ignoreCase = true) }

/** Watch metadata is available for YouTube IDs; local and source-owned IDs use their own artwork. */
internal fun Song.canFetchDesktopPlayerMetadata(): Boolean =
    localUri == null && localPath == null && videoId.length == 11 &&
        videoId.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }

internal fun Song.withDesktopPlayerMetadata(metadata: Song?): Song {
    val links = metadata?.takeIf { it.videoId == videoId } ?: return this
    return copy(
        artistId = artistId ?: links.artistId,
        artists = if (artists.size >= links.artists.size) artists else links.artists,
        artist = artist.ifBlank { links.artist },
        albumId = albumId ?: links.albumId,
        albumName = albumName ?: links.albumName,
        thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() } ?: links.thumbnailUrl,
    )
}
