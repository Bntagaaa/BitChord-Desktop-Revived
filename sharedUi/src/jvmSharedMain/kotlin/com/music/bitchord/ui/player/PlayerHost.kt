package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.IntSize
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.listentogether.PartyMember
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.PlayAnimationTheme
import com.music.bitchord.data.settings.PlayerLayout
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.MixTransitionView
import com.music.bitchord.data.settings.TransitionWindow
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything the player takes from the application it is drawn in.
 *
 * The player itself — its layout, its gestures, its animations, the lyric sheet
 * and the queue — is one piece of code for the phone and the desktop alike.
 * What differs is underneath it: where settings are kept, how a looping clip is
 * decoded, what an audio output is, which party this device is in. Each
 * application answers those once, here, and installs its answer with
 * [PlayerPlatform.install] before the player is first drawn.
 */
interface PlayerHost {
    fun onMixViewOpen(open: Boolean) = Unit

    val watchOutput: StateFlow<WatchOutputUi> get() = NoWatch

    val settings: PlayerSettingsSource

    /** Enable the current mobile player's white/additive text treatment on desktop only. */
    val mobileTextChrome: Boolean get() = false

    /** Enable Apple Music-style Liquid Glass pills in the desktop fullscreen centered player. */
    val appleLiquidGlassPlayerChrome: Boolean get() = false

    /** Live reactive check for Apple Music-style Liquid Glass pills in the fullscreen player. */
    @Composable
    fun appleLiquidGlassPlayerChromeEnabled(): Boolean = appleLiquidGlassPlayerChrome

    /**
     * Records the player layer (artwork, gradient, video, scrolled panes) behind floating
     * liquid glass pills so buttons refract live pixels with zero recursion.
     */
    @Composable
    fun ProvidePlayerGlassBackdrop(
        content: @Composable (captureModifier: Modifier) -> Unit,
    ) = content(Modifier)

    /** Applies the host's Liquid Glass material matching the playlist/album top bar. */
    @Composable
    fun playerLiquidGlassModifier(shape: Shape): Modifier = Modifier.playerGlassCircle()

    /** Use a desktop rather than phone label for the local/default audio route. */
    val desktopOutputLabels: Boolean get() = false

    /** A Canvas already settled for [song], without a lookup. */
    fun cachedCanvas(song: Song): CanvasArtwork?

    /** Looks a Canvas up for [song]; null is the normal answer. */
    suspend fun canvasFor(song: Song): CanvasArtwork?

    /** The looping clip over the cover, decoded however this platform decodes video. */
    @Composable
    fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier)

    /**
     * Whether this platform shows a music video's picture over the playing
     * audio. False keeps every video surface out of the player altogether.
     */
    val musicVideoSupported: Boolean get() = false
    val musicVideoEnabled: StateFlow<Boolean> get() = DefaultMusicVideoEnabled
    /** Desktop window fullscreen; null keeps the phone's sensor/orientation behavior. */
    val musicVideoFullscreen: StateFlow<Boolean>? get() = null
    fun setMusicVideoFullscreen(fullscreen: Boolean) {}

    /**
     * The playing music video's picture, fitted into these bounds ([fit]) or
     * cropped to fill them. Draws nothing until a frame of [videoId] has
     * landed, reported through [onRenderedChanged], so the caller keeps its
     * still artwork under it until then.
     */
    @Composable
    fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) = Unit

    /** True when [videoId] already has a live rendered frame (e.g. kept alive in the mini player). */
    fun isMusicVideoRendered(videoId: String): Boolean = false

    /** The playing music video's width over its height. */
    val musicVideoAspect: StateFlow<Float> get() = DefaultVideoAspect

    /** The heights the playing music video offers, and which one is held. */
    val musicVideoQuality: StateFlow<MusicVideoQualityUi> get() = NoVideoQuality

    /** Holds the picture at [height] from now on, or lets it choose with null. Remembered. */
    fun setMusicVideoQuality(height: Int?) = Unit

    /**
     * Artwork for [song], resolving covers that live inside a remote file
     * (WebDAV, SMB) where the platform can. Returns [Song.thumbnailUrl] otherwise.
     */
    @Composable
    fun rememberRemoteArtworkUrl(song: Song?): String?

    /** Optional audio-clock-driven layers over the platform's normal player presentation. */
    @Composable
    fun AutoMixArtwork(song: Song, canvasVisible: Boolean, modifier: Modifier) = Unit

    @Composable
    fun AutoMixAmbient(song: Song, theme: PlayerTheme, modifier: Modifier) = Unit

    val automixDetailMaxLines: Int get() = 2

    /** The system output level the player's volume bar drives, if it drives one. */
    val volume: SystemVolume

    /** The outputs the output drawer lists, the active one marked. */
    @Composable
    fun rememberAudioOutputs(): List<AudioOutputDevice>

    /**
     * Wraps opening the output drawer in whatever it needs first — on Android,
     * the Bluetooth permission that lets it name headphones.
     */
    @Composable
    fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit

    /** Returns true when the platform owns presentation of the output picker. */
    @Composable
    fun PlatformAudioOutputMenu(
        anchor: Rect?,
        onDismiss: () -> Unit,
        onOpenPipeline: () -> Unit,
        onOpenCast: () -> Unit,
    ): Boolean = false

    fun selectAudioOutput(id: Int?)

    /** The negotiated output format, as the pipeline row and the hi-res shine read it. */
    val outputFormat: StateFlow<OutputFormatUi>

    /** The Listen Together party this device is in, as the player draws it. */
    val party: StateFlow<PartyUi>

    suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult

    suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult

    /** A short, non-blocking notice — a Toast on the phone. */
    fun showMessage(message: String)

    /** The full signal-chain readout, opened from the output drawer. */
    @Composable
    fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit)

    /** Casting to a network receiver. Absent, and so never drawn, where the platform has none. */
    val castState: StateFlow<CastUi> get() = NoCast

    /** The device picker the output drawer's Cast row opens, in the pipeline dialog's card. */
    @Composable
    fun CastDialog(hazeState: HazeState, onDismiss: () -> Unit) = Unit

    /**
     * Whether lines can be put on a share card here. False hides the pick mode
     * altogether rather than offering a mode with nowhere to put its result.
     */
    val lyricsShareAvailable: Boolean get() = false

    /**
     * The picked lines, drawn as a picture this platform can write out and send.
     * Absent, and so never called, where [lyricsShareAvailable] is false.
     */
    @Composable
    fun LyricsShareSheet(hazeState: HazeState, request: LyricsShareRequest, onDismiss: () -> Unit) = Unit
}

private val NoCast = MutableStateFlow(CastUi())

private val DefaultHideStatusBar = MutableStateFlow(false)
private val DefaultPlayAnimationTheme = MutableStateFlow(PlayAnimationTheme.DEFAULT)
private val DefaultPlayerLayout = MutableStateFlow(PlayerLayout.CLASSIC)
private val DefaultPlayerTheme = MutableStateFlow(PlayerTheme.DEFAULT)
private val DefaultDisableBlendEffects = MutableStateFlow(false)
private val DefaultHideLyricsPreview = MutableStateFlow(false)
private val DefaultShowTotalDuration = MutableStateFlow(false)
private val DefaultDisableSpotifyCanvas = MutableStateFlow(false)
private val DefaultVideoAspect = MutableStateFlow(16f / 9f)

/** Final calibrated desktop menu glass: fixed 47% tint and 35 dp blur.
 * This is a style constant, not a persisted setting or debug control.
 * Mobile menus retain their own independent material.
 */
object DesktopMenuGlassStyle {
    const val TINT_ALPHA: Float = 0.47f
    const val BLUR_RADIUS_DP: Int = 35
}


private val NoVideoQuality = MutableStateFlow(MusicVideoQualityUi())

/** What the video quality box draws — the web player's VideoQuality, by the same rules. */
data class MusicVideoQualityUi(
    /** Every height the loaded video offers, largest first. */
    val heights: List<Int> = emptyList(),
    /** The listener's pick, or null for Auto. */
    val held: Int? = null,
    /** The height actually on screen. */
    val activeHeight: Int? = null,
)

/** How a height is named on screen: the marketing name where there is one, the height otherwise. */
internal fun videoQualityLabel(height: Int): String = when {
    height >= 4320 -> "8K"
    height >= 2160 -> "4K"
    height >= 1440 -> "2K"
    height >= 1080 -> "FullHD"
    height >= 720 -> "HD"
    else -> "${height}p"
}

/** Whether [song]'s picture can be shown here — a music video, on a platform that plays one. */
internal fun showsMusicVideo(song: Song): Boolean =
    song.isVideo && PlayerPlatform.host.musicVideoSupported

/** @see PlayerHost.MusicVideo */
@Composable
internal fun MusicVideoSurface(
    videoId: String,
    modifier: Modifier = Modifier,
    fit: Boolean = true,
    onRenderedChanged: (Boolean) -> Unit = {},
) = PlayerPlatform.host.MusicVideo(videoId, fit, onRenderedChanged, modifier)

private val NoWatch = MutableStateFlow(WatchOutputUi())

/** What the output drawer needs to draw the watch's row. */
data class WatchOutputUi(
    /** A watch with BitChord on it is in reach. False (and not [active]) hides the row. */
    val available: Boolean = false,
    /** What the watch calls itself; the drawer has a generic name for when it says nothing. */
    val name: String? = null,
    /** The watch is the speaker. */
    val active: Boolean = false,
)


/** What the output drawer needs to know about casting to draw its row. */
data class CastUi(
    /** Whether this device can cast at all. False hides the row. */
    val supported: Boolean = false,
    /** The receiver the music is on now, or null when it is on this device. */
    val connectedName: String? = null,
    val connecting: Boolean = false,
)

/** Where the installed [PlayerHost] lives. */
object PlayerPlatform {
    @Volatile
    private var installed: PlayerHost? = null

    val host: PlayerHost
        get() = installed ?: error("PlayerPlatform.install() was never called")

    fun install(host: PlayerHost) {
        installed = host
    }

    /**
     * Let isolated Compose tests render player controls with a minimal platform host.
     * Always restore the previous host, even when a test fails.
     */
    internal fun <T> withHostForTest(testHost: PlayerHost, test: () -> T): T {
        val previous = installed
        installed = testHost
        return try {
            test()
        } finally {
            installed = previous
        }
    }
}

/** The settings the player reads, named and typed as the phone's AppSettings has them. */
interface PlayerSettingsSource {
    val hideStatusBar: StateFlow<Boolean> get() = DefaultHideStatusBar

    val animatedCanvas: StateFlow<Boolean>
    val audioQualityCellular: StateFlow<AudioQuality>
    val audioQualityWifi: StateFlow<AudioQuality>
    val canvasOverCellular: StateFlow<Boolean>
    val fullBleedArtwork: StateFlow<Boolean>
    val showTotalDuration: StateFlow<Boolean> get() = DefaultShowTotalDuration
    val hideSongStatus: StateFlow<Boolean>
    /** Hides the lyrics preview strip on the main and mini player screens. */
    val hideLyricsPreview: StateFlow<Boolean> get() = DefaultHideLyricsPreview
    val hideVolumeBar: StateFlow<Boolean>
    val lastPlayerScreen: StateFlow<LastPlayerScreen>
    val legacyMeshGradient: StateFlow<Boolean>
    /** Desktop's three-way choice; Android's existing legacy switch remains compatible. */
    val playerTheme: StateFlow<PlayerTheme> get() = DefaultPlayerTheme
    /** Expanded landscape arrangement on desktop. */
    val playerLayout: StateFlow<PlayerLayout> get() = DefaultPlayerLayout
    /** Playback progress bar animation style across player and PiP scrubbers. */
    val playAnimationTheme: StateFlow<PlayAnimationTheme> get() = DefaultPlayAnimationTheme
    val lyricsBlur: StateFlow<Boolean>
    val lyricsOffsetMs: StateFlow<Int>
    val lyricsSourceOrder: StateFlow<List<LyricsSource>>
    val meteredConnection: StateFlow<Boolean?>
    val preferUsbDac: StateFlow<Boolean>
    val disableSpotifyCanvas: StateFlow<Boolean> get() = DefaultDisableSpotifyCanvas
    val prioritizeSpotifyCanvas: StateFlow<Boolean>
    val reduceAnimation: StateFlow<Boolean>
    val reduceDynamicBlur: StateFlow<Boolean>
    val disableBlendEffects: StateFlow<Boolean> get() = DefaultDisableBlendEffects
    val showNerdStats: StateFlow<Boolean>
    val smartAnalysis: StateFlow<SmartAnalysis>
    /**
     * Automix's detailed stats line — both songs' analysis, then the planned
     * mix (loop lengths and what cleared them, the tempo ramp) — or null when
     * there is nothing to say beyond [smartAnalysis].
     */
    val automixDetail: StateFlow<String?> get() = NoAutomixDetail
    val smartFadeEnabled: StateFlow<Boolean>
    /** True only while an analysed Automix transition is audibly mixing two tracks. */
    val smartMixInProgress: StateFlow<Boolean>
    /** The Automix blend in flight, for the scrubber's beat glow; null between blends. */
    val smartMixBlend: StateFlow<MixBlend?>
    /** The Automix blend in flight laid out for the mix popup; null between blends. */
    val smartMixView: StateFlow<MixTransitionView?> get() = NoMixView
    /** Progress through [smartMixView]'s blend, 0..1. */
    val smartMixProgress: StateFlow<Float> get() = NoMixProgress
    val smartTransitionWindow: StateFlow<TransitionWindow?>
    val spotifyCanvasAutoHide: StateFlow<Boolean>
    val syncedLyrics: StateFlow<Boolean>
    val translationLanguage: StateFlow<String>
    val versionAlignmentInProgress: StateFlow<Boolean>

    /** Karaoke turned on in Settings (beta): the lyrics view offers it only then. */
    val karaokeFeature: StateFlow<Boolean> get() = DefaultKaraokeFalse
    /** Karaoke, for this session only (SPEC.md). */
    val karaokeEnabled: StateFlow<Boolean> get() = DefaultKaraokeFalse
    /** Karaoke's four levels, each 0..1, kept across launches. */
    val karaokeMix: StateFlow<KaraokeMix> get() = DefaultKaraokeMix
    val karaokeStatus: StateFlow<KaraokeStatus> get() = DefaultKaraokeStatus
    /** This device can't run Karaoke: too little memory, or timed too slow for it. */
    val karaokeUnsupported: StateFlow<Boolean> get() = DefaultKaraokeFalse

    fun setLastPlayerScreen(value: LastPlayerScreen)
    fun setLyricsOffsetMs(value: Int)
    fun setKaraokeEnabled(on: Boolean) {}
    fun setKaraokeLevel(stem: KaraokeStem, value: Float) {}
}

/** The player's name for the installed host's settings, read where AppSettings used to be. */
internal val PlayerSettings: PlayerSettingsSource
    get() = PlayerPlatform.host.settings

/** The lyric offset sheet's range, in milliseconds either way. */
const val MIN_LYRICS_OFFSET_MS = -5_000
const val MAX_LYRICS_OFFSET_MS = 5_000

/** A system output level, 0..1, and the means to set it. */
interface SystemVolume {
    /** The level as the system reports it, following hardware keys and other apps. */
    val level: StateFlow<Float>
    fun set(level: Float)

    /**
     * Reads the level again. Android keeps one media volume per output and
     * swaps which is in force on a route change without announcing it.
     */
    fun refresh()
}

enum class AudioOutputKind { PHONE, WIRED, USB, BLUETOOTH, HDMI, OTHER }

data class AudioOutputDevice(
    val id: Int,
    /** Blank for a device with no name of its own; the drawer supplies one. */
    val name: String,
    val kind: AudioOutputKind,
    val isActive: Boolean = false,
    val form: BluetoothForm = BluetoothForm.UNKNOWN,
)

data class OutputFormatUi(
    /** "24-bit PCM · 48 kHz" — whichever parts are known. */
    val summary: String = "",
    /** Whether the negotiated output could carry more than 16-bit / 48 kHz. */
    val carriesHiRes: Boolean = false,
    /** Hardware output suffix rendered in Stats for nerds (e.g. "Exclusive 44.1 kHz 24-bit (Bit-perfect)"). */
    val hardwarePath: String = "",
)

data class PartyUi(
    val inParty: Boolean = false,
    val controlsLocked: Boolean = false,
    val members: List<PartyMember> = emptyList(),
    val you: PartyMember? = null,
    val code: String? = null,
)

sealed interface LyricsTranslationResult {
    data class Translated(val lines: List<LyricLine>) : LyricsTranslationResult
    data class SameLanguage(val language: String) : LyricsTranslationResult
    data object Unavailable : LyricsTranslationResult
}

sealed interface LyricsRomanizationResult {
    data class Romanized(val lines: List<LyricLine>) : LyricsRomanizationResult
    data object AlreadyRomanized : LyricsRomanizationResult
    data object Unavailable : LyricsRomanizationResult
}

/** How a clip fills the bounds supplied by its caller. */
enum class CanvasContentMode {
    CROP,
    FIT_PORTRAIT,
}

/** Everything [CanvasArtworkPlayer] is asked, handed to the platform's decoder as one value. */
class CanvasVideoSpec(
    val canvas: CanvasArtwork,
    val isPlaying: Boolean,
    val contentMode: CanvasContentMode,
    val alignPortraitTop: Boolean,
    val onAspectRatioChanged: (Float) -> Unit,
    val portraitRevealBounds: IntSize,
    val presentationAlpha: () -> Float,
    val onRenderedChanged: (Boolean) -> Unit,
    val onFrameCaptured: (ImageBitmap) -> Unit,
    val refreshFrameEveryMs: Long?,
    /** Longest edge of a capture. Zero disables sampling. */
    val frameCapturePx: Int,
    val onCoverChanged: (Float) -> Unit,
    val bottomFade: Float,
    val bottomFadeEndPx: Float?,
    val pausedForTransition: Boolean,
    val playbackIdentity: String? = null,
)

/**
 * The looping video that plays over a track's cover art — see
 * [PlayerHost.CanvasVideo] for the decoder behind it on each platform.
 */
@Composable
fun CanvasArtworkPlayer(
    canvas: CanvasArtwork,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    contentMode: CanvasContentMode = CanvasContentMode.CROP,
    alignPortraitTop: Boolean = false,
    onAspectRatioChanged: (Float) -> Unit = {},
    portraitRevealBounds: IntSize = IntSize.Zero,
    presentationAlpha: () -> Float = { 1f },
    onRenderedChanged: (Boolean) -> Unit = {},
    onFrameCaptured: (ImageBitmap) -> Unit = {},
    refreshFrameEveryMs: Long? = null,
    frameCapturePx: Int = CANVAS_FRAME_CAPTURE_PX,
    onCoverChanged: (Float) -> Unit = {},
    bottomFade: Float = 0f,
    bottomFadeEndPx: Float? = null,
    pausedForTransition: Boolean = false,
    playbackIdentity: String? = null,
) {
    PlayerPlatform.host.CanvasVideo(
        CanvasVideoSpec(
            canvas = canvas,
            isPlaying = isPlaying,
            contentMode = contentMode,
            alignPortraitTop = alignPortraitTop,
            onAspectRatioChanged = onAspectRatioChanged,
            portraitRevealBounds = portraitRevealBounds,
            presentationAlpha = presentationAlpha,
            onRenderedChanged = onRenderedChanged,
            onFrameCaptured = onFrameCaptured,
            refreshFrameEveryMs = refreshFrameEveryMs,
            frameCapturePx = frameCapturePx,
            onCoverChanged = onCoverChanged,
            bottomFade = bottomFade,
            bottomFadeEndPx = bottomFadeEndPx,
            pausedForTransition = pausedForTransition,
            playbackIdentity = playbackIdentity,
        ),
        modifier,
    )
}

/** The longest edge of a frame handed to [CanvasArtworkPlayer]'s onFrameCaptured. */
const val CANVAS_FRAME_CAPTURE_PX = 128

/** Media3's repeat modes, by value, so the transport can speak them without Media3. */
object RepeatModes {
    const val OFF = 0
    const val ONE = 1
    const val ALL = 2
}

@Composable
internal fun rememberAudioOutputs(): List<AudioOutputDevice> = PlayerPlatform.host.rememberAudioOutputs()

@Composable
internal fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit =
    PlayerPlatform.host.rememberOutputPicker(onOpen)

@Composable
internal fun rememberRemoteArtworkUrl(song: Song?): String? =
    PlayerPlatform.host.rememberRemoteArtworkUrl(song)

@Composable
internal fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) =
    PlayerPlatform.host.AudioPipelineDialog(hazeState, isPlaying, onDismiss)

enum class BluetoothForm { UNKNOWN, BUDS, HEADPHONES, SPEAKER, CAR }

private val NoAutomixDetail = MutableStateFlow<String?>(null)
private val NoMixView = MutableStateFlow<MixTransitionView?>(null)
private val NoMixProgress = MutableStateFlow(0f)

private val DefaultMusicVideoEnabled = MutableStateFlow(true)
private val DefaultKaraokeFalse = MutableStateFlow(false)
private val DefaultKaraokeMix = MutableStateFlow(KaraokeMix())
private val DefaultKaraokeStatus = MutableStateFlow(KaraokeStatus.Off)
