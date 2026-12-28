package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.handCursor
import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.IconButton
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.Switch
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.cursor.selectable
import com.music.bitchord.ui.cursor.toggleable
import androidx.compose.foundation.clickable as plainClickable
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.foundation.lazy.LazyListState
import com.music.bitchord.ui.components.LocalShelfRowChrome
import com.music.bitchord.ui.components.ShelfRowChrome
import com.music.bitchord.ui.components.ShelfRow
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateListOf
import com.music.bitchord.ui.components.DESKTOP_PAGE_GUTTER
import com.music.bitchord.ui.components.DESKTOP_SECTION_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SECTION_HEADER_BOTTOM_PADDING
import com.music.bitchord.ui.components.DESKTOP_SECTION_HEADER_TOP_PADDING
import com.music.bitchord.ui.components.DESKTOP_SHELF_SPACING
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.ArtworkHoverMode
import com.music.bitchord.ui.components.LocalReduceTrackMotion
import com.music.bitchord.ui.components.TrackNumber
import com.music.bitchord.ui.screens.matchesCurrentlyPlaying
import com.music.bitchord.ui.components.ExplicitSongTitle
import com.music.bitchord.ui.components.desktopShelfCardCount
import com.music.bitchord.ui.components.desktopShelfCardWidth
import com.music.bitchord.ui.components.desktopVideoCardWidth
import com.music.bitchord.ui.components.LocalShelfCollectionPlayback
import com.music.bitchord.ui.components.ShelfArtwork
import com.music.bitchord.ui.components.shelfCollectionPlay
import com.music.bitchord.ui.components.contextClick
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import com.music.bitchord.ui.components.trackColumnWidth
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.replay.ReplayCreditCard
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import com.music.bitchord.ui.components.CAP_BRIM_WIDTH
import com.music.bitchord.ui.components.CAP_BRIM_X
import com.music.bitchord.ui.components.CAP_BRIM_Y
import com.music.bitchord.ui.components.CAP_UNITS_H
import com.music.bitchord.ui.components.CAP_UNITS_W
import com.music.bitchord.ui.components.SantaCap
import com.music.bitchord.ui.components.Snowfall
import com.music.bitchord.ui.components.isHolidaySeason
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyPlaylist
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.ui.LocalPullToRefreshEnabled
import com.music.bitchord.ui.screens.ExploreScreen
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.screens.LocalArtworkScrolling
import com.music.bitchord.ui.screens.LocalDesktopCompactHeadings
import com.music.bitchord.ui.screens.LocalDesktopSmoothScrollEnabled
import com.music.bitchord.ui.screens.desktopSmoothWheelScroll
import com.music.bitchord.ui.screens.LocalDesktopIntegratedTitleBar
import com.music.bitchord.ui.screens.LocalDesktopPageTitleTopPadding
import com.music.bitchord.ui.screens.desktopCompactTrackTitleStyle
import com.music.bitchord.ui.screens.desktopTopScrollFade
import com.music.bitchord.ui.screens.CompactTrackDivider
import com.music.bitchord.ui.screens.CompactTrackRow
import com.music.bitchord.ui.screens.appleHeadingText
import com.music.bitchord.ui.screens.LibraryGridPage
import com.music.bitchord.ui.screens.LibraryLink
import com.music.bitchord.ui.screens.LibraryScreen
import com.music.bitchord.ui.screens.MoodGenrePlaylistsScreen
import com.music.bitchord.ui.screens.SearchScreen
import com.music.bitchord.ui.screens.MixesScreen
import com.music.bitchord.data.NerdStats
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.playback.QueueTimeline
import com.music.bitchord.playback.QueueTimeline.asQueueEntry
import com.music.bitchord.data.listentogether.partyQueueIndexOf
import com.music.bitchord.data.listentogether.partyUpcomingAfter
import com.music.bitchord.ui.LyricsProviderState
import com.music.bitchord.ui.player.DesktopMenuGlassStyle
import com.music.bitchord.ui.player.LyricsSidePanel
import com.music.bitchord.ui.player.MixViewOverlay
import com.music.bitchord.ui.player.MixViewRequest
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.QueueSidePanel
import com.music.bitchord.ui.player.DesktopQueueControls
import com.music.bitchord.ui.player.LocalDesktopQueueAutoplaySwitch
import com.music.bitchord.ui.player.LocalDesktopQueueControls
import com.music.bitchord.ui.player.PlayerBack
import com.music.bitchord.ui.player.RepeatModes
import com.music.bitchord.ui.player.rememberMixPulse
import androidx.compose.runtime.SideEffect
import com.music.bitchord.data.model.QueueTier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import com.music.bitchord.ui.components.trackArtSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.album_back
import bitchord.desktopapp.generated.resources.album_checkmark
import bitchord.desktopapp.generated.resources.album_close
import bitchord.desktopapp.generated.resources.album_more
import bitchord.desktopapp.generated.resources.album_play_fill
import bitchord.desktopapp.generated.resources.album_plus
import bitchord.desktopapp.generated.resources.album_search
import bitchord.desktopapp.generated.resources.album_share
import bitchord.desktopapp.generated.resources.album_shuffle
import bitchord.desktopapp.generated.resources.artist_hero_more
import bitchord.desktopapp.generated.resources.artist_hero_play
import bitchord.desktopapp.generated.resources.artist_hero_star_filled
import bitchord.desktopapp.generated.resources.artist_hero_star_outline
import bitchord.desktopapp.generated.resources.logo
import bitchord.desktopapp.generated.resources.bitchord_logo_original
import bitchord.desktopapp.generated.resources.bitchord_no_music
import bitchord.desktopapp.generated.resources.bitchord_wordmark
import bitchord.desktopapp.generated.resources.player_transport_next
import bitchord.desktopapp.generated.resources.player_transport_pause
import bitchord.desktopapp.generated.resources.player_transport_play
import bitchord.desktopapp.generated.resources.player_transport_previous
import bitchord.desktopapp.generated.resources.sf_pro_display_bold
import bitchord.desktopapp.generated.resources.sf_pro_display_heavy
import bitchord.desktopapp.generated.resources.sf_pro_display_medium
import bitchord.desktopapp.generated.resources.sf_pro_display_regular
import bitchord.desktopapp.generated.resources.sf_pro_display_semibold
import bitchord.desktopapp.generated.resources.sidebar_nav_albums
import bitchord.desktopapp.generated.resources.sidebar_nav_artists
import bitchord.desktopapp.generated.resources.sidebar_nav_downloads
import bitchord.desktopapp.generated.resources.sidebar_nav_history
import bitchord.desktopapp.generated.resources.sidebar_nav_home
import bitchord.desktopapp.generated.resources.sidebar_nav_library
import bitchord.desktopapp.generated.resources.sidebar_nav_local_music
import bitchord.desktopapp.generated.resources.sidebar_nav_made_for_you
import bitchord.desktopapp.generated.resources.sidebar_nav_new
import bitchord.desktopapp.generated.resources.sidebar_nav_radio
import bitchord.desktopapp.generated.resources.sidebar_nav_search
import bitchord.desktopapp.generated.resources.sidebar_nav_songs
import bitchord.desktopapp.generated.resources.sidebar_toggle
import com.music.bitchord.sharedui.resources.Res as SharedUiRes
import com.music.bitchord.sharedui.resources.spotify_logo
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.openableArtists
import com.music.bitchord.data.model.SPOTIFY_MISSING_PREFIX
import com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.ui.screens.MoodGridPage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.bestpart.BestPart
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.model.isSameTrackAs
import com.music.bitchord.data.model.withoutRepeatsOf
import com.music.bitchord.data.settings.AutomixPerformanceMode
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.desktop.backdrop.backdrops.layerBackdrop
import com.music.bitchord.desktop.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.desktop.backdrop.highlight.Highlight
import com.music.bitchord.desktop.backdrop.highlight.HighlightStyle
import com.music.bitchord.desktop.backdrop.isRuntimeShaderSupported
import com.music.bitchord.desktop.backdrop.shadow.Shadow as BackdropShadow
import com.music.bitchord.ui.icons.BitChordIcons
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.HazeMaterials
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.jetbrains.compose.resources.painterResource

/**
 * The margin every page keeps from the window's edge.
 *
 * Desktop-only pages share Library's edge inset so switching destinations does not move the page
 * content sideways.
 */
internal val DesktopPageGutter = DESKTOP_PAGE_GUTTER

internal val DesktopBackground: Color get() = DesktopTheme.palette.background
internal val DesktopSurface: Color get() = DesktopTheme.palette.surface
private val DesktopSurfaceRaised: Color get() = DesktopTheme.palette.surfaceRaised
internal val DesktopGlass: Color get() = DesktopTheme.palette.glass
internal val DesktopGlassStrong: Color get() = DesktopTheme.palette.glassStrong
internal val DesktopForeground: Color get() = DesktopTheme.palette.foreground
internal val DesktopOnAccent: Color get() = DesktopTheme.palette.onAccent
internal val DesktopSearchFill: Color get() = DesktopTheme.palette.searchSurface
internal val DesktopSubtleFill: Color get() = DesktopTheme.palette.subtleFill

/** The floating bars in the narrow layout. */
internal val DesktopBarGlass: Color get() = DesktopTheme.palette.barGlass

/** The backdrop the floating bars blur. */
internal val LocalDesktopHaze = staticCompositionLocalOf<HazeState?> { null }
/** Only the shelf controls move clear of the Home panel; the feed keeps its full viewport. */
internal val LocalDesktopShelfEndInset = staticCompositionLocalOf<() -> Int> { { 0 } }

/** How much a page's scrollable should keep clear of the floating bars. */
private val LocalDesktopBottomInset = staticCompositionLocalOf { 0.dp }

/** Measured height of the floating mini-player dock at the bottom of the viewport (0.dp when disabled). */
private val LocalDesktopFloatingPlayerHeight = staticCompositionLocalOf { 0.dp }

/** Android's own edge on these bars: `Color.White.copy(alpha = 0.10f)`. */
internal val DesktopBarEdge: Color get() = DesktopTheme.palette.barEdge
internal val DesktopAccent: Color get() = DesktopTheme.palette.accent

/** Deleting, signing out, and anything that failed — the one place a colour survives, as on Android. */
internal val DesktopDestructive: Color get() = DesktopTheme.palette.destructive

/** A chip the way Android draws a chosen segment: solid white with black on it, or nothing at all. */
@Composable
internal fun desktopChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color.Transparent,
    labelColor = DesktopSecondary,
    selectedContainerColor = DesktopAccent,
    selectedLabelColor = DesktopOnAccent,
)

/** Android's switch: a white track with a black knob on, a faint wash off. */
@Composable
internal fun desktopSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = DesktopAccent,
    checkedThumbColor = DesktopOnAccent,
    checkedBorderColor = Color.Transparent,
    uncheckedTrackColor = DesktopForeground.copy(alpha = 0.10f),
    uncheckedThumbColor = DesktopForeground.copy(alpha = 0.35f),
    uncheckedBorderColor = Color.Transparent,
)
internal val DesktopSecondary: Color get() = DesktopTheme.palette.secondary
internal val DesktopDivider: Color get() = DesktopTheme.palette.divider
private const val HOME_REQUEST_TIMEOUT_MS = 12_000L
private const val PLAYER_METADATA_TIMEOUT_MS = 6_000L
private const val STATS_SAMPLE_MS = 5_000L

/** How often the playhead is offered to the history tracker. */
private const val HISTORY_SAMPLE_MS = 5_000L

/** How long the search field is left alone before its typeahead is asked for. */
private const val SUGGESTION_DEBOUNCE_MS = 220L

/** How many tracks a station is built with when one is started explicitly. */
/** A search costs more than a completion, so the live rows wait for a longer pause. */
private const val TYPEAHEAD_MEDIA_DEBOUNCE_MS = 400L

/** How many playable rows the dropdown shows, matching Android's own limit. */
private const val TYPEAHEAD_MEDIA_LIMIT = 8

private const val INITIAL_RADIO_TRACKS = 24

/** An artist's top songs, capped so the release shelves are not buried. */
private const val MAX_ARTIST_SONGS = 20
private const val ARTIST_SONGS_PER_COLUMN = 3

/** The artist photograph's height. */
private val ARTIST_BANNER_HEIGHT = 340.dp

/** The library shelf the account's own playlists arrive on, and the one edits are spliced into. */
private const val PLAYLISTS_SHELF = "Playlists"
private const val STATS_MAX_DELTA_MS = 15_000L
private const val SCROBBLE_THRESHOLD_MS = 180_000L

/** Used for tracking restart of the current song when previous button is pressed. */
private const val BACK_RESTARTS_AFTER_MS = 10_000L

/** How long the supplier waits for the server to echo an AutoPlay queue addition. */
private const val PARTY_AUTOPLAY_ECHO_TIMEOUT_MS = 5_000L

/** The phone gives one empty station response a delayed second chance. */
private const val AUTOPLAY_EMPTY_REFRESH_DELAY_MS = 2_000L

/** Material defaults and shared pages follow the selected desktop appearance. */
internal fun desktopColorScheme() =
    (if (DesktopTheme.isLight) lightColorScheme() else darkColorScheme()).copy(
        primary = DesktopAccent,
        onPrimary = DesktopOnAccent,
        primaryContainer = DesktopAccent.copy(alpha = 0.16f),
        onPrimaryContainer = DesktopForeground,
        background = DesktopBackground,
        onBackground = DesktopForeground,
        surface = DesktopSurface,
        onSurface = DesktopForeground,
        surfaceVariant = DesktopSurfaceRaised,
        onSurfaceVariant = DesktopSecondary,
        outline = DesktopDivider,
        outlineVariant = DesktopDivider,
        surfaceTint = DesktopAccent,
    )

@Composable
internal fun desktopTypography(mode: DesktopFontMode = DesktopFontSettings.mode): Typography =
    desktopSfProTypography(mode)

internal enum class DesktopDestination(val id: String, val label: String) {
    LISTEN_NOW("listen-now", "Home"),
    NEW("new", "New"),
    EXPLORE("explore", "Explore"),
    LIBRARY("library", "Library"),
    LIBRARY_ARTISTS("library-artists", "Artists"),
    LIBRARY_ALBUMS("library-albums", "Albums"),
    LIBRARY_SONGS("library-songs", "Songs"),
    LIBRARY_MADE_FOR_YOU("library-made-for-you", "Made for You"),
    PLAYLISTS("playlists", "All Playlists"),
    SPOTIFY("spotify", "Spotify"),
    SEARCH("search", "Search"),
    RADIO("radio", "Radio"),
    HISTORY("history", "Recently Played"),
    DOWNLOADS("downloads", "Downloads"),
    LOCAL_MUSIC("local-music", "Local Music"),
    WEBDAV("webdav", "WebDAV"),
    SMB("smb", "SMB / NAS"),
    SETTINGS("settings", "Settings"),
}

internal enum class DesktopRepeatMode {
    OFF,
    ALL,
    ONE,
    ;

    fun next(): DesktopRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    fun label(): String = when (this) {
        OFF -> "Off"
        ALL -> "All"
        ONE -> "One"
    }
}

private data class LocalStartupLibrary(
    val playlists: List<DesktopPlaylist>,
    val downloads: List<Song>,
    val likedIds: Set<String>,
    val dislikedIds: Set<String>,
    val playlistDownloads: kotlinx.coroutines.flow.StateFlow<List<DesktopPlaylistDownload>>,
)

@Composable
internal fun BitChordDesktopApp(
    welcomeLaunch: DesktopWelcomeOnboarding.Launch,
    pipHost: DesktopPipHost,
    playbackService: DesktopPlaybackService,
    startup: DesktopStartup,
    initialSettingsPage: DesktopSettingsPage? = null,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val shortcutRootFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { shortcutRootFocusRequester.requestFocus() }
    // Filled once the audio engine exists. Local playback helpers use this single hook so every
    // transport and queue gesture reaches Listen Together without duplicating protocol logic.
    val partySyncHolder = remember(playbackService) { arrayOf<DesktopPartySync?>(playbackService.partySync) }
    val remoteVersionSwapHolder = remember { arrayOf<((com.music.bitchord.data.connect.ConnectTrack?, Boolean?) -> Unit)?>(null) }
    val partyState by DesktopListenTogether.state.collectAsState()
    var showFirstLaunchWelcome by remember(welcomeLaunch.markerKey) {
        mutableStateOf(welcomeLaunch.showWelcome)
    }
    var welcomeBusy by remember { mutableStateOf<String?>(null) }
    var welcomeError by remember { mutableStateOf<String?>(null) }
    val persistence = remember { DesktopPersistence() }
    var updater by remember { mutableStateOf<DesktopUpdateService?>(null) }
    LaunchedEffect(showFirstLaunchWelcome) {
        if (!showFirstLaunchWelcome && updater == null) {
            startup.awaitInteractive()
            updater = withContext(Dispatchers.IO) { DesktopUpdateManager.service }
            updater?.startup()
        }
    }
    var sidebarCollapsed by remember { mutableStateOf(persistence.string("sidebar_collapsed", "false") == "true") }
    val holidaySeason = remember { isHolidaySeason() }
    var christmasSnowBurst by remember { mutableIntStateOf(0) }
    val christmasSession = remember(persistence) { DesktopChristmasSession(persistence) }
    // Expanded drawer is temporary and must not change the saved desktop preference.
    var sidebarDrawerOpen by remember { mutableStateOf(false) }
    val oldTopPlayerEnabled by DesktopAppearanceSettings.enableOldTopMusicPlayerStyle.collectAsState()
    val useOldExploreCards by DesktopAppearanceSettings.useOldExploreCards.collectAsState()
    var destination by remember { mutableStateOf(DesktopDestination.LISTEN_NOW) }
    val searchSession = remember { DesktopSearchSession<SearchResult>() }
    val query by searchSession.query
    var searchFilter by searchSession.filter
    val searchRows by searchSession.rows
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val fullSearchHaze = remember { HazeState() }
    val menuPortal = remember { DesktopMenuPortalState() }
    // What has been searched before, and what YouTube thinks is being typed.
    val searchHistory by DesktopSearchHistory.recent.collectAsState()
    // Whether anything has been searched for since the field was last emptied: until then the
    // page shows recent searches rather than a result set.
    val searchCommitted by searchSession.committed
    var searchScrollReset by remember { mutableStateOf(0) }
    var searchingAddons by remember { mutableStateOf(false) }
    var addonSearchState by remember { mutableStateOf<UiState<List<Song>>?>(null) }
    var addonSearchJob by remember { mutableStateOf<Job?>(null) }
    var searchFocusRequested by remember { mutableStateOf(false) }
    // A typed query alone must never keep its dropdown open after Search loses focus.
    val searchInputFocused by searchSession.inputFocused
    var shortcutEditorFocused by remember { mutableStateOf(false) }
    val shortcutDispatcher = remember { DesktopShortcutDispatcher() }
    val quickSearchState = remember { DesktopQuickSearchState<SearchResult> { quickSearchEntryKey(it) } }
    val quickSearchKeys = remember { DesktopQuickSearchKeys() }
    // Search's own blur preference is still overridden by the global Reduce Blur switch.
    val searchBlurReduced = !DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.SEARCH_PAGE)
    val quickSearchFocusRequester = remember { FocusRequester() }
    var quickSearchRestorePending by remember { mutableStateOf(false) }
    val shortcutWindowInfo = LocalWindowInfo.current
    var shortcutWindowWasFocused by remember { mutableStateOf(shortcutWindowInfo.isWindowFocused) }
    LaunchedEffect(shortcutWindowInfo.isWindowFocused) {
        if (!shortcutWindowInfo.isWindowFocused) {
            shortcutDispatcher.reset()
            quickSearchKeys.reset()
        }
    }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    // Playable rows for the half-typed query, shown under the text completions.
    var searchTypeahead by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    // False while the query is being set *by* the app.
    var searchTyping by searchSession.typing
    val searchLoading by searchSession.loading
    val searchRequestGeneration by searchSession.generation
    val searchError by searchSession.error
    var topPicks by remember { mutableStateOf<List<TopPick>?>(null) }
    var topPicksLoading by remember { mutableStateOf(false) }
    var topPicksReadyGeneration by remember { mutableStateOf(0) }
    var topPicksCacheFresh by remember { mutableStateOf(false) }
    var showMoodGrid by remember { mutableStateOf(false) }
    var stationJob by remember { mutableStateOf<Job?>(null) }
    var shelfPlaybackJob by remember { mutableStateOf<Job?>(null) }
    var homeState by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    // The home feed is paged: `FEmusic_home` answers with a couple of shelves and a token, and
    // everything else arrives by following it.
    var homeContinuation by remember { mutableStateOf<String?>(null) }
    var homeChips by remember { mutableStateOf<List<com.music.bitchord.data.model.HomeChip>>(emptyList()) }
    var selectedHomeChip by remember { mutableStateOf<com.music.bitchord.data.model.HomeChip?>(null) }
    var homeLoadingMore by remember { mutableStateOf(false) }
    // Recently Played has its own request and its own skeleton at the head of the page, as on the
    // phone; it is only asked for with an account to have played on.
    var homeRecentsLoading by remember { mutableStateOf(false) }
    // A new visit starts at the top. Never retain Home scroll/layout state once Home is left.
    var homeVisit by remember { mutableStateOf(0) }
    val homeListState = remember(homeVisit) { LazyListState() }
    val newListState = rememberLazyListState()
    val exploreListState = rememberLazyListState()
    val moodGenreListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val radioListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()
    val libraryArtistsGridState = rememberLazyGridState()
    val libraryAlbumsGridState = rememberLazyGridState()
    val librarySongsListState = rememberLazyListState()
    val libraryMadeForYouGridState = rememberLazyGridState()
    val allPlaylistsGridState = rememberLazyGridState()
    val spotifyGridState = rememberLazyGridState()
    /** A Library shelf's "Show all", open as a grid in place of the page. */
    var libraryShowAll by remember { mutableStateOf<HomeShelf?>(null) }
    /** Where the one back button in the top bar goes: every place visited, oldest first. */
    val navHistory = remember { mutableStateListOf<DesktopNavEntry>() }
    val recentPageUsage = remember { mutableStateListOf(DesktopDestination.LISTEN_NOW) }
    /** Set while [goBack] puts a place back, so that move is not itself recorded as a visit. */
    val navRestoring = remember { booleanArrayOf(false) }
    /** Opens a song's menu at the pointer; set by the pages' menu host once it is in place. */
    var pageMenu by remember { mutableStateOf<(Song) -> Unit>({}) }
    val homeSeenTitles = remember { HashSet<String>() }
    var homeGeneration by remember { mutableStateOf(0) }
    var homeIdentity by remember { mutableStateOf<DesktopHomeCache.Identity?>(null) }
    var homeFromCache by remember { mutableStateOf(false) }
    var homeEvicted by remember { mutableStateOf(false) }
    var homeLoadedSession by remember { mutableStateOf(-1) }
    var homeLoadedYoutubeEnabled by remember { mutableStateOf<Boolean?>(null) }
    var homeJob by remember { mutableStateOf<Job?>(null) }
    var homeRenderedLogged by remember { mutableStateOf(false) }
    var exploreState by remember { mutableStateOf<UiState<List<MoodGenreSection>>>(UiState.Loading) }
    var newState by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    var radioState by remember { mutableStateOf<UiState<List<KeyedMix>>>(UiState.Loading) }
    var radioLoadedIdentity by remember { mutableStateOf<String?>(null) }
    var radioReloads by remember { mutableStateOf(0) }
    var newReloads by remember { mutableStateOf(0) }
    var selectedMoodGenre by remember { mutableStateOf<MoodGenre?>(null) }
    // Bumped by a retry so the loaders below re-run without the state they are keyed on having to
    // change to something and back again.
    var exploreReloads by remember { mutableStateOf(0) }
    var moodGenreReloads by remember { mutableStateOf(0) }
    var moodGenreShelves by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    // Playback is process-owned: unmounting the entire main Window cannot replace its
    // decoder, queue or current track. These state holders outlive this UI composition.
    var selectedSong by playbackService.selectedSong
    var liveQueue by playbackService.liveQueue
    // The order the queue was in before shuffle rearranged it, so the toggle can be undone.
    var preShuffleOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    // One party AutoPlay top-up at a time; see topUpPartyAutoplay.
    val partyAutoplayLock = remember { Mutex() }
    val queue = liveQueue.songs
    // What was played on this computer. The account's own history replaces it
    // while signed in — see [remoteHistory] — because that is what Android's
    // History screen is and what makes a phone and a desktop agree.
    var history by playbackService.history
    var remoteHistory by remember { mutableStateOf<List<Song>>(emptyList()) }
    var likedIds by remember { mutableStateOf(emptySet<String>()) }
    // In-flight tail of the Liked Music chain; replaced whenever the library is fetched again.
    var likedSyncJob by remember { mutableStateOf<Job?>(null) }
    var dislikedIds by remember { mutableStateOf(emptySet<String>()) }
    val overlays = remember { DesktopOverlays().apply { settingsPage = initialSettingsPage } }
    var downloads by remember { mutableStateOf(emptyList<Song>()) }
    var playlistDownloadRecords by remember { mutableStateOf(emptyList<DesktopPlaylistDownload>()) }
    var stalePlaylistDownloads by remember { mutableStateOf(setOf<String>()) }
    var localSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var localMusicLoaded by remember { mutableStateOf(false) }
    var localMusicLoading by remember { mutableStateOf(false) }
    var lastScannedLocalRevision by remember { mutableStateOf(-1) }
    var localScanJob by remember { mutableStateOf<Job?>(null) }
    val downloadQueue by DesktopDownloadQueue.active.collectAsState()
    val downloadInProgress = downloadQueue.keys
    var playlists by remember { mutableStateOf(emptyList<DesktopPlaylist>()) }
    var localLibraryReady by remember { mutableStateOf(false) }
    val localLibrary = remember {
        DesktopStartupTask(scope) {
            val started = System.nanoTime()
            val restored = try {
    withContext(Dispatchers.IO) {
                    val savedDownloads = persistence.downloads()
                    // Migrate the older offline playlist records alongside their existing files.
                    val legacy = persistence.downloadedPlaylists()
                    if (legacy.isNotEmpty()) {
                        DesktopPlaylistDownloads.importLegacy(legacy, savedDownloads)
                        persistence.saveDownloadedPlaylists(emptyList())
                    }
                    LocalStartupLibrary(
                        persistence.playlists(), savedDownloads, persistence.likedIds(),
                        persistence.dislikedIds(), DesktopPlaylistDownloads.records,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DesktopTrackLog.log("local library restoration failed: ${failure.javaClass.simpleName}")
                return@DesktopStartupTask null
            }
            playlists = restored.playlists
            downloads = restored.downloads
            likedIds = restored.likedIds
            dislikedIds = restored.dislikedIds
            playlistDownloadRecords = restored.playlistDownloads.value
            localLibraryReady = true
            DesktopStartupDiagnostics.record(
                DesktopStartupDiagnostics.Milestone.LOCAL_LIBRARY_RESTORED,
                "Playlists: ${playlists.size}, downloads: ${downloads.size}",
                durationNanos = System.nanoTime() - started,
            )
            restored.playlistDownloads
        }
    }
    LaunchedEffect(likedIds) {
        playbackService.likedIds.value = likedIds
    }
    LaunchedEffect(localLibrary) {
        startup.awaitInteractive()
        playbackService.awaitRestored()
        val recordsFlow = localLibrary.await() ?: return@LaunchedEffect
        // Warm persistent offline cover art for already-downloaded songs & playlists.
        scope.launch(Dispatchers.IO) {
            delay(2_500L)
            val urls = buildList {
                for (record in recordsFlow.value) {
                    add(record.thumbnailUrl)
                    record.songs.forEach { add(it.thumbnailUrl) }
                }
                downloads.forEach { add(it.thumbnailUrl) }
            }
            DesktopOfflineArtwork.prefetchAll(urls)
        }
        recordsFlow.collect { playlistDownloadRecords = it }
    }

    fun deferUntilLibraryRestored(action: () -> Unit): Boolean {
        if (localLibraryReady) return false
        scope.launch {
            if (localLibrary.await() != null) action()
            else DesktopPlayerHost.showMessage("Could not restore the local library")
        }
        return true
    }

    var replayPeriod by remember { mutableStateOf(DesktopReplayPeriod.ALL_TIME) }
    var replaySummary by remember { mutableStateOf(DesktopReplaySummary()) }
    var statsCountedSongs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    var playlistTargetSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var playlistTargetSubtitle by remember { mutableStateOf<String?>(null) }
    fun activePlaylistSongs(): List<Song> =
        playlistTargetSongs.ifEmpty { listOfNotNull(playlistTarget) }.distinctBy(Song::videoId)
    var artistPickerTarget by remember { mutableStateOf<Pair<Song, Boolean>?>(null) }
    // One busy flag and one message for every playlist edit: only one of them can be in flight,
    // because each is driven by a dialog that is modal.
    var playlistBusy by remember { mutableStateOf(false) }
    var playlistError by remember { mutableStateOf<String?>(null) }
    // The album and artist pages the playing track belongs to, looked up while
    // the player is open. Whatever started a track knew its title and artwork
    // but rarely its ids — a home-feed tile carries neither — so without this
    // the credit under the title is not a link at all. Android does the same
    // thing, and for the same reason; see its `links` in MainActivity.
    var trackLinks by remember { mutableStateOf<Song?>(null) }
    // Settings is a modal over whatever page is open, the way Music puts its own preferences in a
    // sheet rather than a navigation destination.
    var autoplay by remember { mutableStateOf(persistence.boolean("autoplay", true)) }
    var dontRepeatSuggestions by remember {
        mutableStateOf(persistence.boolean(KEY_DONT_REPEAT_SUGGESTIONS, false))
    }
    /** Everything AutoPlay has played or offered this run — see [KEY_DONT_REPEAT_SUGGESTIONS]. */
    val sessionSongHistory = remember { mutableListOf<Song>() }
    var filterNonMusicAudio by remember {
        mutableStateOf(persistence.boolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, false))
    }
    var localMusicRevision by remember { mutableStateOf(0) }
    // The track the queued station was built around, so a top-up is asked for once per song rather
    // than once per recomposition.
    var autoplaySeed by remember { mutableStateOf<String?>(null) }
    var autoplayJob by remember { mutableStateOf<Job?>(null) }
    var automix by remember { mutableStateOf(persistence.boolean("automix", false)) }
    var automixArtwork by remember { mutableStateOf(persistence.boolean("automix_artwork", false)) }
    var automixMiniArtwork by remember { mutableStateOf(persistence.boolean("automix_mini_artwork", false)) }
    var automixPerformance by remember {
        mutableStateOf(
            runCatching { AutomixPerformanceMode.valueOf(persistence.string("automix_performance", "BALANCED")) }
                .getOrDefault(AutomixPerformanceMode.BALANCED),
        )
    }
    var automixDuration by remember {
        mutableStateOf(DesktopAutomixDuration.fromStored(persistence.string("automix_duration", "ADAPTIVE")))
    }
    var shuffle by remember { mutableStateOf(persistence.boolean("shuffle", false)) }
    var repeatMode by remember {
        mutableStateOf(
            runCatching { DesktopRepeatMode.valueOf(persistence.string("repeat_mode", "OFF")) }
                .getOrDefault(DesktopRepeatMode.OFF),
        )
    }
    var playbackSpeed by remember { mutableStateOf(persistence.string("playback_speed", "1.0").toFloatOrNull() ?: 1.0f) }
    var volume by remember { mutableStateOf(persistence.string("volume", "1.0").toFloatOrNull()?.coerceIn(0.0f, 1.0f) ?: 1.0f) }
    var crossfadeSeconds by remember { mutableStateOf(persistence.string("crossfade_seconds", "0").toIntOrNull()?.coerceIn(0, 12) ?: 0) }
    var downloadQuality by remember { mutableStateOf(persistence.string("download_quality", "AUTO")) }
    var downloadLyricsWithSongs by remember {
        mutableStateOf(persistence.boolean(DesktopDownloadAssets.KEY_DOWNLOAD_LYRICS, true))
    }
    var downloadAnimatedSongArt by remember {
        mutableStateOf(persistence.boolean(DesktopDownloadAssets.KEY_DOWNLOAD_ANIMATED_ART, false))
    }
    var trayIconEnabled by remember { mutableStateOf(persistence.boolean("tray_icon", false)) }
    var closeToTray by remember { mutableStateOf(persistence.boolean("close_to_tray", false)) }
    // The three the FFmpeg engine unlocked: none of them could exist while JavaFX owned the decode,
    // because none of them can be done without the samples themselves.
    var spatialAudio by remember { mutableStateOf(persistence.boolean("spatial_audio", false)) }
    var dolbyAtmos by remember { mutableStateOf(persistence.boolean("dolby_atmos", true)) }
    var skipSilence by remember { mutableStateOf(persistence.boolean("skip_silence", false)) }
    var outputPrecision by remember { mutableStateOf(persistence.string("output_precision", "PCM_16")) }
    var animatedCanvas by remember { mutableStateOf(persistence.boolean("animated_canvas", true)) }
    var spotifyCanvasCookie by remember { mutableStateOf(DesktopSpotifyToken.cookie()) }
    var spotifyPlaylists by remember { mutableStateOf<List<SpotifyPlaylist>>(emptyList()) }
    var spotifyLoading by remember { mutableStateOf(false) }
    var spotifyError by remember { mutableStateOf<String?>(null) }
    var spotifyReloads by remember { mutableStateOf(0) }
    var spotifyLoadedCookie by remember { mutableStateOf<String?>(null) }
    var spotifyPlaybackResolving by remember { mutableStateOf<Set<String>>(emptySet()) }
    var playbackIntentGeneration by remember { mutableStateOf(0L) }
    var showBestPart by remember { mutableStateOf(persistence.boolean("show_best_part", true)) }
    val bestPartLookup = remember { DesktopBestPart() }
    var showNerdStats by remember { mutableStateOf(persistence.boolean("show_nerd_stats", false)) }
    LaunchedEffect(spotifyCanvasCookie, spotifyReloads) {
        val requestedCookie = spotifyCanvasCookie
        if (requestedCookie.isBlank()) {
            spotifyPlaylists = emptyList()
            spotifyLoadedCookie = null
            spotifyError = null
            spotifyLoading = false
            return@LaunchedEffect
        }
        if (spotifyLoadedCookie != requestedCookie) spotifyPlaylists = emptyList()
        spotifyLoading = true
        spotifyError = null
        if (destination != DesktopDestination.SPOTIFY && spotifyReloads == 0) {
            delay(3_000L)
        }
        runCatching { SpotifyLibrary.playlists() }.fold(
            onSuccess = { loaded ->
                if (spotifyCanvasCookie == requestedCookie) {
                    spotifyPlaylists = loaded
                    spotifyLoadedCookie = requestedCookie
                }
            },
            onFailure = { failure ->
                if (spotifyCanvasCookie == requestedCookie) {
                    spotifyError = failure.message ?: "Could not load Spotify library"
                }
            },
        )
        if (spotifyCanvasCookie == requestedCookie) {
            spotifyLoading = false
        }
    }
    var syncedLyrics by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, true))
    }
    var lyricsBlur by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_LYRICS_BLUR, true))
    }
    var prioritizeSyllables by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false))
    }
    var lyricsOrder by remember { mutableStateOf(persistence.lyricsSourceOrder()) }
    var lyricsOn by remember { mutableStateOf(persistence.lyricsEnabledSources()) }
    val videoBetaEnabled by DesktopVideoBeta.enabled.collectAsState()
    val squareVideos = DesktopContentPreferences.squareVideos
    SideEffect { com.music.bitchord.ui.components.VideoThumbnails.square = squareVideos }
    var fullBleedArtwork by remember { mutableStateOf(persistence.boolean("full_bleed_artwork", false)) }
    var accounts by remember { mutableStateOf(DesktopAccounts.accounts()) }
    var activeAccountId by remember { mutableStateOf(DesktopAccounts.activeAccountId()) }
    var activeProfileId by remember { mutableStateOf(DesktopAccounts.activeProfileId()) }
    fun selectedHomeIdentity(): DesktopHomeCache.Identity {
        val account = accounts.firstOrNull { it.accountId == activeAccountId } ?: accounts.firstOrNull()
        val profile = account?.profiles?.let { profiles ->
            profiles.firstOrNull { it.profileId == activeProfileId }
                ?: profiles.firstOrNull { it.profileId == account.activeProfileId }
                ?: profiles.firstOrNull()
        }
        return DesktopHomeCache.Identity(account?.accountId, profile?.profileId)
    }
    val selectedHomeIdentity = selectedHomeIdentity()
    val replayHolder = accounts.firstOrNull { it.accountId == selectedHomeIdentity.accountId }?.name.orEmpty()
    var loadedAccountId by remember { mutableStateOf<String?>(null) }
    var loadedProfileId by remember { mutableStateOf<String?>(null) }
    var signInBusy by remember { mutableStateOf<String?>(null) }
    var signInError by remember { mutableStateOf<String?>(null) }
    var browserSignInJob by remember { mutableStateOf<Job?>(null) }
    var interactiveSignInBrowser by remember { mutableStateOf<DesktopBrowserSignIn.Browser?>(null) }
    LaunchedEffect(overlays.signIn, showFirstLaunchWelcome) {
        if ((overlays.signIn || showFirstLaunchWelcome) && interactiveSignInBrowser == null) {
            interactiveSignInBrowser = withContext(Dispatchers.IO) { DesktopBrowserSignIn.preferred() }
        }
    }
    val activeAccount = accounts.firstOrNull { it.accountId == activeAccountId } ?: accounts.firstOrNull()
    // The account's own library, fetched once a session is in force.
    var libraryState by remember { mutableStateOf<UiState<LibraryPage>>(UiState.Loading) }
    // Whether YouTube is actually accepting the session, which is not the same as having an account
    // saved.
    var youtubeSignedIn by remember { mutableStateOf(false) }
    // Set by an edit that the library feed has not caught up with yet.
    var libraryStale by remember { mutableStateOf(false) }
    // Bumped when the session changes underneath, so the loader below re-runs without anything it
    // is keyed on having to change to something and back.
    var sessionRevision by remember { mutableStateOf(0) }
    val activeOwnerNames = remember(activeAccount, activeProfileId) {
        val resolvedProfileId = activeProfileId ?: activeAccount?.activeProfileId
        val profileName = activeAccount?.profiles
            ?.firstOrNull { it.profileId == resolvedProfileId }
            ?.name
        listOfNotNull(activeAccount?.name, profileName)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()
    }
    // Read off the library rather than fetched again: the Playlists shelf is the same feed the
    // picker wants, minus the entries no edit can be aimed at.
    val accountPlaylists = remember(libraryState, activeOwnerNames) {
        (libraryState as? UiState.Success)?.data?.shelves
            ?.firstOrNull { it.title == PLAYLISTS_SHELF }
            ?.items
            ?.let { DesktopSearchClient.userPlaylists(it, activeOwnerNames) }
            .orEmpty()
    }
    // The original BitChord Radio tab loads the signed-in listener's "Mixed for you"
    // feed. Do not reuse another profile's personal mixes after an account switch.
    LaunchedEffect(destination, youtubeSignedIn, activeAccountId, activeProfileId, sessionRevision, radioReloads) {
        if (destination != DesktopDestination.RADIO && destination != DesktopDestination.LIBRARY_MADE_FOR_YOU) return@LaunchedEffect
        if (!youtubeSignedIn) {
            radioLoadedIdentity = null
            radioState = UiState.Loading
            return@LaunchedEffect
        }
        val identity = "$activeAccountId/$activeProfileId/$sessionRevision/$radioReloads"
        if (radioLoadedIdentity == identity) return@LaunchedEffect
        radioLoadedIdentity = identity
        radioState = UiState.Loading
        DesktopSearchClient.mixedForYouKeyed().fold(
            onSuccess = { radioState = UiState.Success(it) },
            onFailure = { radioState = UiState.Error(it.message ?: "Couldn't load your mixes") },
        )
    }

    // The add-to-playlist dialog intentionally keeps only playlists owned by the account. The
    // sidebar is a library browser instead, so it shows the complete paged shelf: owned, saved,
    // and YouTube's built-in playlists such as Liked Music.
    val sidebarAccountPlaylists = remember(libraryState) {
        (libraryState as? UiState.Success)?.data?.shelves
            ?.firstOrNull { it.title == PLAYLISTS_SHELF }
            ?.items
            ?.filter { it.browseId != null }
            .orEmpty()
    }

    fun reloadLibrary() {
        libraryState = UiState.Loading
        sessionRevision++
    }

    /** Edits the Playlists shelf in place, without re-fetching it. */
    fun editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
        val page = (libraryState as? UiState.Success)?.data ?: return
        val index = page.shelves.indexOfFirst { it.title == PLAYLISTS_SHELF }
        val shelves = if (index >= 0) {
            page.shelves.toMutableList().apply {
                this[index] = this[index].copy(items = edit(this[index].items))
            }
        } else {
            // A fresh account has no Playlists shelf at all, and it is exactly the account most
            // likely to be making its first one.
            val items = edit(emptyList())
            if (items.isEmpty()) return
            listOf(HomeShelf(PLAYLISTS_SHELF, items)) + page.shelves
        }
        libraryState = UiState.Success(page.copy(shelves = shelves.toList()))
    }

    // A single restore is shared by Home, the sidebar, and actions that arrive immediately.
    val restoreAccount = remember {
        DesktopStartupTask(scope) {
            val started = System.nanoTime()
            try {
                withContext(Dispatchers.IO) { DesktopAccounts.activate() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DesktopTrackLog.log("account restoration failed: ${failure.javaClass.simpleName}")
            }
            youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
            DesktopStartupDiagnostics.record(
                DesktopStartupDiagnostics.Milestone.ACCOUNT_RESTORED,
                durationNanos = System.nanoTime() - started,
            )
        }
    }
    LaunchedEffect(restoreAccount) {
        startup.awaitInteractive()
        restoreAccount.start()
    }
    var audioQuality by remember { mutableStateOf(persistence.audioQuality()) }
    var sourceConfigs by remember {
        mutableStateOf(listOf(DesktopSourceConfig("youtube", DesktopSourceKind.YOUTUBE)))
    }
    LaunchedEffect(Unit) {
        startup.awaitInteractive()
        playbackService.awaitRestored()
        restoreAccount.await()
        val loadedSources = withContext(Dispatchers.IO) { persistence.sourceConfigs() }
        sourceConfigs = loadedSources
        if (loadedSources.any { it.enabled && it.kind == DesktopSourceKind.YOUTUBE }) {
            delay(1_500L)
            withContext(Dispatchers.IO) {
                runCatching { DesktopYouTubePlayback.configure() }
                    .onFailure { DesktopTrackLog.log("YouTube playback preparation failed: ${it.javaClass.simpleName}") }
            }
        }
    }
    var sourceStatus by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val youtubeSourceEnabled = sourceConfigs.any {
        it.kind == DesktopSourceKind.YOUTUBE && it.enabled
    }
    val sleepTimerMinutes by DesktopSleepTimer.minutes.collectAsState()
    val sleepAfterTrack by DesktopSleepTimer.afterTrack.collectAsState()
    var sleepTimerTick by remember { mutableStateOf(0L) }
    LaunchedEffect(sleepTimerMinutes, overlays.settingsPage) {
        while (sleepTimerMinutes != null && overlays.settingsPage != null && currentCoroutineContext().isActive) {
            delay(1_000L)
            sleepTimerTick++
        }
    }
    val sleepRemainingMs = remember(sleepTimerMinutes, sleepTimerTick) {
        DesktopSleepTimer.remainingMs()
    }
    LaunchedEffect(Unit) {
        startup.awaitInteractive()
        DesktopPowerSaving.pollLoop()
    }
    var openedCollection by remember { mutableStateOf<DesktopCollection?>(null) }
    var collectionLoadingMore by remember { mutableStateOf(false) }
    var collectionError by remember { mutableStateOf<String?>(null) }
    var collectionReloads by remember { mutableStateOf(0) }
    var openedBrowse by remember { mutableStateOf<DesktopBrowseTarget?>(null) }
    var browseState by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    var browseReloads by remember { mutableStateOf(0) }
    // The artist page is its own destination rather than a collection with a different header.
    var openedArtist by remember { mutableStateOf<DesktopArtistTarget?>(null) }
    var artistState by remember { mutableStateOf<UiState<ArtistPage>>(UiState.Loading) }
    var artistReloads by remember { mutableStateOf(0) }

    fun canonicalSong(song: Song): Song {
        val needsArtist = song.artist.isUnknownArtist()
        val needsArtwork = song.thumbnailUrl.isNullOrBlank()
        if (!needsArtist && !needsArtwork) return song

        val homeSong = (homeState as? UiState.Success)?.data.orEmpty()
            .takeIf { homeIdentity == selectedHomeIdentity() }.orEmpty()
            .asSequence()
            .flatMap { it.items.asSequence() }
            .firstOrNull { it.videoId == song.videoId }
            ?.toSong() ?: return song
        return song.copy(
            artist = if (needsArtist) homeSong.artist else song.artist,
            durationText = song.durationText ?: homeSong.durationText,
            thumbnailUrl = if (needsArtwork) homeSong.thumbnailUrl else song.thumbnailUrl,
        )
    }

    lateinit var startSong: (Song, Boolean) -> Unit
    lateinit var playbackEngine: DesktopPlaybackEngine

    fun saveQueue() {
        // A party queue is temporary. The phone keeps the listener's own queue aside and so does
        // desktop; never let a shared running order overwrite the queue restored after leaving or
        // after a process restart.
        if (DesktopListenTogether.state.value.inParty) return
        persistence.saveQueue(liveQueue.songs, liveQueue.index)
    }

    /** Opens whatever the queue is currently pointing at. */
    fun playCurrent(startPlaying: Boolean = true) {
        val requestedAt = System.nanoTime()
        val song = liveQueue.current ?: return
        DesktopChristmasProgress.onTrackBecameCurrent(persistence, song)
        selectedSong = song
        history = (listOf(song) + history.filterNot { it.videoId == song.videoId }).take(50)
        if (PhoneConnectController.remote.value.active) {
            val playable = liveQueue.songs.filter { it.localPath == null && it.localUri == null }
            val idx = playable.indexOfFirst { it.videoId == song.videoId }.coerceAtLeast(0)
            if (playable.isNotEmpty()) {
                PhoneConnectController.loadQueue(
                    tracks = playable.map { it.toConnectTrack() },
                    index = idx,
                    positionMs = 0L,
                    play = startPlaying,
                )
            }
            saveQueue()
            persistence.saveHistory(history)
            return
        }
        playbackEngine.load(song, startPlaying, requestedAtNanos = requestedAt)
        saveQueue()
        persistence.saveHistory(history)
        partySyncHolder[0]?.onLocalIntent(song.videoId)
        scope.launch { DesktopScrobbling.updateNowPlaying(song) }
    }

    fun partyTrackChangeBlocked(): Boolean {
        if (!DesktopListenTogether.state.value.controlsLocked) return false
        DesktopPlayerHost.showMessage("Only the party host can change playback")
        return true
    }

    /**
     * The phone's party queue for a track picked here: that track, then what the party's members
     * queued by hand. Never the album around it, and never the last track's AutoPlay — the party
     * shares one running order, and the phone builds it exactly this way.
     */
    fun partyPlaybackQueue(tapped: Song): List<Song> {
        val party = DesktopListenTogether.state.value
        val upcoming = partyUpcomingAfter(party.queue, party.playback, party.playback.track?.videoId)
        return QueueTimeline.buildPartyPlaybackQueue(
            tapped,
            tapped.queueSource(),
            DesktopQueue.adopt(liveQueue.upcoming, upcoming.map { it.toDesktopSong() }),
        )
    }

    fun clearSpotifySearchProgressMessage() {
        if (isSpotifySearchProgressMessage(DesktopPlayerHost.messages.value)) {
            DesktopPlayerHost.messages.value = null
        }
    }

    /** A song played on its own — from a search row, a shelf card, history. */
    fun playSong(song: Song, startPlaying: Boolean = true, source: DesktopQueueSource? = null) {
        if (playbackService.deferUntilRestored { playSong(song, startPlaying, source) }) return
        if (partyTrackChangeBlocked()) return
        playbackIntentGeneration++
        clearSpotifySearchProgressMessage()
        val tapped = canonicalSong(song).withSource(source)
        val songs = if (DesktopListenTogether.state.value.inParty) {
            partyPlaybackQueue(tapped)
        } else {
            // The phone's one-off queue: the song, then whatever the listener had queued by hand.
            QueueTimeline.buildOneOffQueue(liveQueue.songs, liveQueue.index, tapped, tapped.queueSource())
        }
        liveQueue = DesktopQueue(songs, index = 0)
        preShuffleOrder = emptyList()
        playCurrent(startPlaying)
    }

    /** Takes a captured cookie all the way to a saved account. */
    suspend fun signIn(cookie: String, label: String, sourceProfile: String? = null) {
        signInError = null
        signInBusy = label
        try {
            restoreAccount.await()
            val scope = withContext(Dispatchers.IO) { DesktopYouTubeSession.adoptSessionScope(cookie) }
            if (scope == null) {
                signInError = "$label is not signed in to YouTube Music."
                return
            }
            DesktopYouTubeAuth.adopt(scope)
            // Asked with the session in force, so they describe the account that was just captured
            // rather than nobody in particular.
            val details = DesktopSearchClient.accountMenu().getOrNull()?.let(DesktopAccountParser::account)
            val channels = DesktopSearchClient.accountsList().getOrNull()
                ?.let(DesktopAccountParser::channels)
                .orEmpty()
            // Off the UI thread: saving reaches the platform keyring over D-Bus, and a blocking
            // call to another process is not something to do on the thread that is drawing.
            withContext(Dispatchers.IO) { DesktopAccounts.save(cookie, scope, details, channels, sourceProfile) }
            accounts = withContext(Dispatchers.IO) { DesktopAccounts.accounts() }
            activeAccountId = DesktopAccounts.activeAccountId()
            activeProfileId = DesktopAccounts.activeProfileId()
            overlays.signIn = false
            overlays.accounts = false
            // Refresh the library whenever the welcome flow signs in, just like Settings.
            sessionRevision++
        } finally {
            signInBusy = null
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0, source: DesktopQueueSource? = null) {
        if (playbackService.deferUntilRestored { playSongs(songs, startIndex, source) }) return
        if (songs.isEmpty()) return
        val selected = songs.getOrNull(startIndex.coerceIn(songs.indices))
        if (selected?.videoId?.startsWith(SPOTIFY_PENDING_PREFIX) == true ||
            selected?.videoId?.startsWith(SPOTIFY_MISSING_PREFIX) == true
        ) {
            DesktopPlayerHost.showMessage("This Spotify track could not be matched to a playable song.")
            return
        }
        if (partyTrackChangeBlocked()) return
        val playableSongs = songs.filterNot {
            it.videoId.startsWith(SPOTIFY_PENDING_PREFIX) || it.videoId.startsWith(SPOTIFY_MISSING_PREFIX)
        }
        if (playableSongs.isEmpty()) return
        playbackIntentGeneration++
        clearSpotifySearchProgressMessage()
        val playable = playableSongs.map(::canonicalSong).map { it.withSource(source) }
        val selectedId = selected?.videoId
        val at = playable.indexOfFirst { it.videoId == selectedId }.takeIf { it >= 0 } ?: 0
        if (DesktopListenTogether.state.value.inParty) {
            liveQueue = DesktopQueue(partyPlaybackQueue(playable[at]), index = 0)
            preShuffleOrder = emptyList()
            playCurrent()
            return
        }
        // The phone's context queue: the album up to the pick, the pick, what the listener had
        // queued by hand, then the rest of the album.
        val built = QueueTimeline.buildContextQueue(
            currentTimeline = liveQueue.songs,
            currentIndex = liveQueue.index,
            newContextSongs = playable,
            selectedIndex = at,
            contextSource = playable[at].queueSource(),
        )
        liveQueue = if (shuffle) {
            DesktopQueue.shuffledStartingAt(built.timeline, built.startIndex)
        } else {
            // Keep the complete queue so Previous can navigate to the tracks before the selected one.
            DesktopQueue.startingAt(built.timeline, built.startIndex)
        }
        preShuffleOrder = if (shuffle) built.timeline.map(DesktopQueue::orderKey) else emptyList()
        playCurrent()
    }

    /** Plays the holiday Christmas playlist from the Santa cap, resuming ordered progress. */
    fun playChristmas() {
        christmasSnowBurst++
        if (partyTrackChangeBlocked()) return
        christmasSession.load(scope) { result ->
            result.fold(
                onSuccess = { playlist ->
                    val source = DesktopQueueSource("Christmas Hits", PlaybackSourceType.BROWSE, playlist.browseId)
                    shuffle = playlist.shuffle
                    persistence.saveBoolean("shuffle", playlist.shuffle)
                    playbackService.shuffleState.value = playlist.shuffle
                    playSongs(playlist.songs, playlist.start, source)
                },
                onFailure = {
                    DesktopPlayerHost.showMessage("Could not load Christmas tracks")
                },
            )
        }
    }

    /**
     * Spotify rows start as metadata placeholders; they must NEVER reach the YouTube Music
     * playback engine as Spotify ids. Background matching fills in the playlist progressively,
     * but a listener can also tap a pending or unmatched row and resolve it immediately.
     */
    fun playSpotifyOrYoutubeSongs(
        songs: List<Song>,
        startIndex: Int = 0,
        source: DesktopQueueSource? = null,
    ) {
        val selected = songs.getOrNull(startIndex) ?: return
        val spotify = selected.unresolvedSpotifyTrack()
        if (spotify == null) {
            playSongs(songs, startIndex, source)
            return
        }
        if (partyTrackChangeBlocked()) return
        if (selected.videoId in spotifyPlaybackResolving) {
            DesktopPlayerHost.showMessage(SPOTIFY_SEARCHING_MESSAGE)
            return
        }
        spotifyPlaybackResolving = spotifyPlaybackResolving + selected.videoId
        val playlistIdAtTap = openedCollection?.browseId
        val generationAtTap = ++playbackIntentGeneration
        DesktopPlayerHost.showMessage(spotifyFindingMessage(spotify.title))
        scope.launch {
            try {
                val match = SpotifyImporter.matchTrack(spotify)
                if (match == null) {
                    val current = openedCollection
                    if (current != null && current.browseId == playlistIdAtTap) {
                        val remaining = current.songs.toMutableList()
                        val position = remaining.indexOfFirst { it.videoId == selected.videoId }
                        if (position >= 0) {
                            remaining[position] = selected.copy(videoId = SPOTIFY_MISSING_PREFIX + spotify.id)
                            openedCollection = current.copy(songs = remaining)
                        }
                    }
                    if (shouldStartResolvedSpotifyPlayback(generationAtTap, playbackIntentGeneration)) {
                        DesktopPlayerHost.showMessage("Could not find ${spotify.title} on YouTube Music")
                    }
                    return@launch
                }

                val playable = match.copy(thumbnailUrl = match.thumbnailUrl ?: spotify.imageUrl)
                val updatedQueue = songs.toMutableList().also { it[startIndex] = playable }
                val current = openedCollection
                if (current != null && current.browseId == playlistIdAtTap && playlistIdAtTap?.startsWith(SPOTIFY_PAGE_PREFIX) == true) {
                    val currentRows = current.songs.toMutableList()
                    val currentIndex = currentRows.indexOfFirst { it.videoId == selected.videoId ||
                        it.videoId == SPOTIFY_PENDING_PREFIX + spotify.id ||
                        it.videoId == SPOTIFY_MISSING_PREFIX + spotify.id
                    }
                    if (currentIndex >= 0) {
                        currentRows[currentIndex] = playable
                        openedCollection = current.copy(songs = currentRows)
                    }
                }
                if (!shouldStartResolvedSpotifyPlayback(generationAtTap, playbackIntentGeneration)) {
                    return@launch
                }
                // Use BitChord's existing playback engine and context queue, not Spotify's URL.
                playSongs(updatedQueue, startIndex, source)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DesktopTrackLog.log("spotify: YouTube Music lookup failed: ${failure.javaClass.simpleName}")
                if (shouldStartResolvedSpotifyPlayback(generationAtTap, playbackIntentGeneration)) {
                    DesktopPlayerHost.showMessage("Could not play this Spotify track via YouTube Music")
                }
            } finally {
                spotifyPlaybackResolving = spotifyPlaybackResolving - selected.videoId
            }
        }
    }

    /** Moves within the queue, dropping whatever a forward jump passed over. */
    fun playQueueIndex(target: Int) {
        if (playbackService.deferUntilRestored { playQueueIndex(target) }) return
        if (target !in liveQueue.songs.indices) return
        if (partyTrackChangeBlocked()) return
        playbackIntentGeneration++
        clearSpotifySearchProgressMessage()
        liveQueue = liveQueue.jumpTo(target)
        playCurrent()
    }

    fun cycleSleepTimer() {
        when {
            sleepAfterTrack -> DesktopSleepTimer.cancel()
            sleepTimerMinutes == null -> DesktopSleepTimer.start(DesktopSleepTimer.presets.first())
            sleepTimerMinutes == DesktopSleepTimer.presets.last() -> DesktopSleepTimer.startAfterTrack()
            else -> {
                val current = DesktopSleepTimer.presets.indexOf(sleepTimerMinutes)
                DesktopSleepTimer.start(DesktopSleepTimer.presets.getOrElse(current + 1) { DesktopSleepTimer.presets.last() })
            }
        }
    }
    startSong = ::playSong
    var enqueueDownload: ((Song) -> Unit)? = null

    /** Applies a rating locally and carries it to the account. */
    fun rate(song: Song, status: LikeStatus) {
        if (deferUntilLibraryRestored { rate(song, status) }) return
        likedIds = if (status == LikeStatus.LIKE) likedIds + song.videoId else likedIds - song.videoId
        playbackService.likedIds.value = likedIds
        dislikedIds = if (status == LikeStatus.DISLIKE) {
            dislikedIds + song.videoId
        } else {
            dislikedIds - song.videoId
        }
        persistence.saveLikedIds(likedIds)
        persistence.saveDislikedIds(dislikedIds)
        if (status == LikeStatus.LIKE && DesktopDownloadExtras.downloadLikedSongs.value) {
            enqueueDownload?.invoke(song)
        }
        scope.launch {
            DesktopSearchClient.rate(song.videoId, status)
                .onFailure { DesktopTrackLog.log("youtube: rating ${song.videoId} failed: ${it.message}") }
        }
    }

    fun toggleLike(song: Song) =
        rate(song, if (song.videoId in likedIds) LikeStatus.INDIFFERENT else LikeStatus.LIKE)

    fun toggleDislike(song: Song) =
        rate(song, if (song.videoId in dislikedIds) LikeStatus.INDIFFERENT else LikeStatus.DISLIKE)

    /** The origin the live queue is carrying, for anything appended to it. */
    fun currentQueueSource(): DesktopQueueSource? = liveQueue.current?.playbackSource?.let {
        DesktopQueueSource(
            it,
            liveQueue.current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            liveQueue.current?.playbackSourceId,
        )
    }

    /**
     * Queues a track by hand, into the listener's own section — "Play next" at its head, "Add to
     * queue" at its end, above the album and AutoPlay either way. In a party, held to the same
     * twenty-five upcoming songs the phone and the server allow.
     */
    fun enqueue(song: Song, next: Boolean) {
        if (playbackService.deferUntilRestored { enqueue(song, next) }) return
        val party = DesktopListenTogether.state.value
        if (party.controlsLocked) return
        if (party.inParty && liveQueue.upcoming.size >= DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE) {
            DesktopPlayerHost.showMessage(
                "Queue is full (maximum ${DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE} songs in party)",
            )
            return
        }
        val queued = canonicalSong(song).copy(radioName = liveQueue.current?.radioName)
            .withSource(currentQueueSource())
        liveQueue = liveQueue.enqueue(queued, playNext = next)
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    /** Slots a track in right after the one playing. */
    fun playNext(song: Song) = enqueue(song, next = true)

    /** Puts a track at the end of what the listener queued — not the end of the queue. */
    fun addToQueue(song: Song) = enqueue(song, next = false)

    /**
     * Playlist menu queue actions must not persist the full list once per track.
     * Preserve ordering and publish one party intent for the entire operation.
     */
    fun enqueueSongs(tracks: List<Song>, next: Boolean) {
        if (playbackService.deferUntilRestored { enqueueSongs(tracks, next) }) return
        val party = DesktopListenTogether.state.value
        if (party.controlsLocked) return
        val playable = tracks.filter { it.unresolvedSpotifyTrack() == null }
        if (playable.isEmpty()) return
        if (party.inParty &&
            liveQueue.upcoming.size + playable.size > DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE
        ) {
            DesktopPlayerHost.showMessage(
                "Queue is full (maximum ${DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE} songs in party)",
            )
            return
        }
        val source = currentQueueSource()
        val radio = liveQueue.current?.radioName
        val normalized = playable.map { canonicalSong(it).copy(radioName = radio).withSource(source) }
        liveQueue = liveQueue.enqueueBatch(normalized, playNext = next)
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    /** Starts the station YouTube Music builds around one track. */
    fun startRadio(song: Song) {
        if (partyTrackChangeBlocked()) return
        val seed = canonicalSong(song).copy(radioName = song.title)
        scope.launch {
            // AutoPlay's section behind the seed, as the phone queues a station — which is also
            // what lets a party share it: a context tail is never published.
            val related = DesktopAutoplay.tracksFor(listOf(seed), seed, INITIAL_RADIO_TRACKS)
                .getOrNull()
                .orEmpty()
            if (related.isEmpty()) {
                DesktopTrackLog.log("radio: nothing to build a station on for '${song.title}'")
                return@launch
            }
            if (partyTrackChangeBlocked()) return@launch
            if (liveQueue.current?.videoId == seed.videoId) {
                liveQueue = DesktopQueue(listOf(liveQueue.current!!) + related, index = 0)
                saveQueue()
                partySyncHolder[0]?.onLocalIntent()
            } else {
                val station = listOf(seed.asQueueEntry(QueueTier.CONTEXT)) + related
                liveQueue = if (shuffle) DesktopQueue.shuffledStartingAt(station, 0) else DesktopQueue(station, 0)
                preShuffleOrder = if (shuffle) station.map(DesktopQueue::orderKey) else emptyList()
                playCurrent()
            }
            DesktopTrackLog.log("radio: started a station on '${song.title}' with ${related.size} tracks")
        }
    }

    /**
     * Opens an album or playlist in place of whatever page was open. The page it replaces is kept
     * in the history, not underneath: an artist page left standing under an album would be drawn
     * over it, which is how an album opened from an artist once went nowhere.
     */
    fun showCollection(collection: DesktopCollection) {
        openedArtist = null
        openedBrowse = null
        overlays.replay = false
        overlays.settingsPage = null
        collectionError = null
        openedCollection = collection
    }

    /**
     * A downloaded collection meeting its live listing again: if the page and
     * the snapshot have come apart, the record is marked stale — the Downloads
     * row and the page's menu then offer the update. Nothing is fetched in the
     * background; a stale mark is only earned by actually seeing the listing.
     */
    fun notePlaylistDownloadState(loaded: DesktopCollection) {
        val record = DesktopPlaylistDownloads.recordOf(loaded.browseId) ?: return
        val fresh = loaded.songs.filter { it.unresolvedSpotifyTrack() == null }.map(Song::videoId)
        stalePlaylistDownloads = if (fresh == record.songs.map(Song::videoId)) {
            stalePlaylistDownloads - loaded.browseId
        } else {
            stalePlaylistDownloads + loaded.browseId
        }
    }

    /**
     * Opens an album or playlist by id straight away, with a loader where the tracks go, the way an
     * artist's page opens — rather than leaving the click with nothing to show until YouTube answers.
     * [fallback] is what the card that was clicked already knew.
     */
    fun openCollection(browseId: String, fallback: BrowseItem? = null) {
        openedBrowse = null
        val current = openedCollection
        if (current?.browseId == browseId && !current.loading) {
            showCollection(current)
            return
        }
        val offlineRecord = DesktopPlaylistDownloads.recordOf(browseId)
        if (offlineRecord != null) {
            val offlineView = offlineRecord.toCollection(downloads)
            showCollection(offlineView)
            // Refresh quietly in the background when online; offline stays usable with no error.
            if (!browseId.startsWith("spotify:playlist:")) {
                scope.launch {
                    DesktopSearchClient.browse(
                        browseId = browseId,
                        fallback = fallback ?: offlineRecord.toBrowseItem(),
                    ).onSuccess { loaded ->
                        val localById = (downloads + offlineRecord.songs.filter {
                            it.localPath != null || it.localUri != null
                        }).associateBy(Song::videoId)
                        val mergedSongs = loaded.songs.map { song ->
                            val local = localById[song.videoId]
                            if (local != null && (song.localPath == null && song.localUri == null)) {
                                song.copy(localUri = local.localUri, localPath = local.localPath)
                            } else {
                                song
                            }
                        }
                        if (openedCollection?.browseId == browseId) {
                            openedCollection = loaded.copy(songs = mergedSongs)
                        }
                        notePlaylistDownloadState(loaded)
                    }
                }
            }
            return
        }
        showCollection(
            DesktopCollection(
                browseId = browseId,
                title = fallback?.title.orEmpty(),
                subtitle = fallback?.subtitle.orEmpty(),
                thumbnailUrl = fallback?.thumbnailUrl,
                type = if (browseId.startsWith("spotify:playlist:")) BrowseType.PLAYLIST
                    else fallback?.type?.takeIf { it != BrowseType.OTHER } ?: browseTypeOf(browseId),
                songs = emptyList(),
                loading = true,
            ),
        )
        collectionReloads++
    }

    // Keep Spotify's matching jobs alive when its first page arrives: loadSpotifyPlaylist changes
    // loading=false while it is still resolving Spotify ids into playable YouTube Music tracks.
    // Including loading in LaunchedEffect keys cancelled every matching job after the first page!
    // Explicit reloads change collectionReloads, and navigating to a different id still cancels.
    LaunchedEffect(openedBrowse?.browseId, openedBrowse?.params, browseReloads) {
        val pending = openedBrowse ?: return@LaunchedEffect
        if (pending.browseId.startsWith("local:shelf:")) return@LaunchedEffect
        browseState = UiState.Loading
        DesktopSearchClient.browseShelves(pending.browseId, pending.params).fold(
            onSuccess = { shelves ->
                if (openedBrowse == pending) {
                    browseState = if (shelves.any { it.items.isNotEmpty() }) {
                        UiState.Success(shelves.filter { it.items.isNotEmpty() })
                    } else {
                        UiState.Error("Nothing here yet")
                    }
                }
            },
            onFailure = { failure ->
                if (openedBrowse == pending) {
                    browseState = UiState.Error(failure.message ?: "Could not open ${pending.title}")
                }
            },
        )
    }

    LaunchedEffect(openedCollection?.browseId, collectionReloads) {
        val pending = openedCollection?.takeIf { it.loading } ?: return@LaunchedEffect
        collectionError = null
        if (pending.browseId.startsWith("spotify:playlist:")) {
            val playlistId = pending.browseId.removePrefix("spotify:playlist:")
            runCatching {
                loadSpotifyPlaylist(
                    playlistId = playlistId,
                    isOpen = { openedCollection?.browseId == pending.browseId },
                ) { transform ->
                    val current = openedCollection
                    if (current?.browseId == pending.browseId) openedCollection = transform(current)
                }
            }.onFailure { failure ->
                if (openedCollection?.browseId == pending.browseId) {
                    val record = DesktopPlaylistDownloads.recordOf(pending.browseId)
                    if (record != null) {
                        collectionError = null
                        openedCollection = record.toCollection(downloads)
                    } else {
                        collectionError = failure.message ?: "Could not open Spotify playlist"
                        openedCollection = openedCollection?.copy(loading = false)
                    }
                }
            }
            return@LaunchedEffect
        }
        DesktopSearchClient.browse(
            browseId = pending.browseId,
            fallback = BrowseItem(
                browseId = pending.browseId,
                title = pending.title,
                subtitle = pending.subtitle,
                thumbnailUrl = pending.thumbnailUrl,
                type = pending.type,
            ),
        ).fold(
            onSuccess = { loaded ->
                if (openedCollection?.browseId == pending.browseId) openedCollection = loaded
                notePlaylistDownloadState(loaded)
            },
            onFailure = {
                val record = DesktopPlaylistDownloads.recordOf(pending.browseId)
                if (record != null) {
                    // The downloaded copy goes up when the live listing cannot be reached.
                    if (openedCollection?.browseId == pending.browseId) {
                        collectionError = null
                        openedCollection = record.toCollection()
                    }
                } else {
                    collectionError = it.message ?: "Could not open ${pending.title.ifBlank { "this page" }}"
                }
            },
        )
    }

    fun openAlbum(browseId: String) = openCollection(browseId)

    /** Copies the track's YouTube Music link. */
    fun shareSong(song: Song) {
        DesktopExternalLinks.copy("https://music.youtube.com/watch?v=${song.videoId}")
        DesktopTrackLog.log("copied a link to '${song.title}'")
    }

    /**
     * The link YouTube Music's own overflow shares for a release, built from the browse id rather
     * than fetched — nothing about it depends on the tracks or the account. Albums and playlists
     * only: an artist's is a channel link, not a release.
     */
    fun shareCollection(collection: DesktopCollection) {
        val id = collection.browseId
        val url = if (id.startsWith("spotify:playlist:")) {
            "https://open.spotify.com/playlist/${id.removePrefix("spotify:playlist:")}"
        } else when (collection.type) {
            BrowseType.PLAYLIST -> "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
            BrowseType.ALBUM -> "https://music.youtube.com/browse/$id"
            else -> return
        }
        DesktopExternalLinks.copy(url)
        DesktopTrackLog.log("copied a link to '${collection.title}'")
    }

    fun downloadSong(song: Song) {
        if (deferUntilLibraryRestored { downloadSong(song) }) return
        // A second tap on something already queued or running calls it off.
        if (song.videoId in downloadInProgress) {
            DesktopDownloadQueue.cancel(song.videoId)
            return
        }
        if (song.videoId in downloads.map(Song::videoId) || song.localPath != null) return
        DesktopDownloadQueue.enqueue(song)
    }
    enqueueDownload = ::downloadSong

    /** Deletes the file a download saved and forgets the record. */
    fun removeDownload(song: Song) {
        scope.launch {
            if (localLibrary.await() == null) return@launch
            withContext(Dispatchers.IO) {
                DesktopDownloadManager.delete(song)
                DesktopDownloadManager.deleteSideFiles(song)
                DesktopOfflineArtwork.evict(song.thumbnailUrl)
            }
            downloads = downloads.filterNot { it.videoId == song.videoId }
            persistence.saveDownloads(downloads)
        }
    }

    /** Snapshot the listing into a record and ask for everything not yet in hand. */
    fun rememberPlaylistDownload(listing: DesktopCollection) {
        if (deferUntilLibraryRestored { rememberPlaylistDownload(listing) }) return
        val record = DesktopPlaylistDownloads.remember(
            listing.copy(songs = listing.songs.filter { it.unresolvedSpotifyTrack() == null }),
            downloads,
        )
        scope.launch(Dispatchers.IO) {
            DesktopOfflineArtwork.prefetchAll(listOf(record.thumbnailUrl) + record.songs.map(Song::thumbnailUrl))
        }
        stalePlaylistDownloads = stalePlaylistDownloads - record.id
        val missing = tracksMissingOffline(
            record.songs,
            downloads.map(Song::videoId).toSet(),
            downloadInProgress,
        )
        if (missing.isNotEmpty()) DesktopDownloadQueue.enqueueAll(missing)
        DesktopTrackLog.log(
            "playlist download: '${record.title}' — ${record.songs.size - missing.size} of ${record.songs.size} in hand",
        )
    }

    /**
     * A collection asked for as a whole — the trigger that makes the playlist
     * itself, not just its songs, live in Downloads. The listing may still be
     * arriving in pages, so before a snapshot is taken any continuation is
     * followed to the end: a download named for 843 songs should ask for 843,
     * not the few hundred that had rendered when it was tapped. Songs already
     * on disk, in the queue, or on another record's ledger are never asked for
     * twice, and a record that already exists is refreshed in place.
     */
    fun downloadCollection(collection: DesktopCollection) {
        // The account's own in-app playlist is already a first-class local list;
        // freezing it into a download record would only let it go stale.
        if (playlists.any { it.id == collection.browseId }) return
        scope.launch {
            var listing = collection
            while (listing.continuation != null) {
                val token = listing.continuation ?: break
                val (songs, next) = DesktopSearchClient
                    .moreCollectionSongs(token, listing.songs.firstOrNull()?.artist)
                    .fold(
                        onSuccess = { it },
                        onFailure = {
                            DesktopTrackLog.log(
                                "playlist download: listing stopped at ${listing.songs.size} rows: ${it.message}",
                            )
                            emptyList<Song>() to null
                        },
                    )
                listing = listing.copy(
                    songs = (listing.songs + songs).distinctBy(Song::videoId),
                    continuation = next,
                )
            }
            rememberPlaylistDownload(listing)
        }
    }

    /** The Update action on a stale record: fetch the live listing fresh, then merge. */
    fun updatePlaylistDownload(record: DesktopPlaylistDownload) {
        if (record.id.startsWith("spotify:playlist:")) {
            // Spotify listings are resolved with the page open; opening it refreshes instead.
            openCollection(record.id, record.toBrowseItem())
            return
        }
        scope.launch {
            DesktopSearchClient.browse(browseId = record.id, fallback = record.toBrowseItem())
                .onSuccess { rememberPlaylistDownload(it) }
                .onFailure {
                    DesktopTrackLog.log("playlist update: '${record.title}' could not be reached: ${it.message}")
                }
        }
    }

    /**
     * The Downloads page's answer to a downloaded collection being thrown away.
     *
     * What happens to the files is the listener's call, made on [DesktopPlaylistRemovalDialog]
     * before this runs: [DesktopPlaylistDownloads.forget] answers which songs may go with the
     * record — the ones no other downloaded collection claims, or the whole listing when the
     * shared ones were agreed to — and their files come off the disk here. [choice]'s side-files
     * flag takes the lyric files and the cached covers those songs brought along, so a deletion
     * does not leave the words and the artwork behind as orphans. A record that loses a song it
     * still lists loses its claim on the file and comes up as needing an update, which is the
     * app's honest state rather than a promise it cannot keep offline.
     */
    fun removePlaylistDownload(
        record: DesktopPlaylistDownload,
        choice: DesktopPlaylistRemovalChoice = DesktopPlaylistRemovalChoice.KeepFiles,
    ) {
        val doomed = DesktopPlaylistDownloads.forget(record.id, includeShared = choice.deletesSharedSongs)
        stalePlaylistDownloads = stalePlaylistDownloads - record.id
        if (!choice.deletesSongs) {
            DesktopTrackLog.log("removed offline playlist record '${record.title}' (audio files retained)")
            return
        }
        scope.launch {
            if (localLibrary.await() == null) return@launch
            val deleted = withContext(Dispatchers.IO) {
                var files = 0
                doomed.forEach { song ->
                    if (DesktopDownloadManager.delete(song)) files++
                    if (choice.deletesSideFiles) {
                        files += DesktopDownloadManager.deleteSideFiles(song)
                        DesktopOfflineArtwork.evict(song.thumbnailUrl)
                    }
                }
                if (choice.deletesSideFiles) DesktopOfflineArtwork.evict(record.thumbnailUrl)
                files
            }
            val ids = doomed.map(Song::videoId).toSet()
            downloads = downloads.filterNot { it.videoId in ids }
            persistence.saveDownloads(downloads)
            // Whatever else had these songs goes stale: it now lists tracks this computer has not got.
            stalePlaylistDownloads = stalePlaylistDownloads + DesktopPlaylistDownloads.release(ids)
            DesktopTrackLog.log(
                "removed offline playlist record '${record.title}' — ${ids.size} songs and $deleted files deleted",
            )
        }
    }

    /** Keeps a station queued ahead of whatever is playing. */

    /**
     * How many AutoPlay tracks the party already has waiting after [videoId], or null outside a
     * party or while its queue does not hold that track yet.
     */
    fun partyAutoplayWaiting(party: DesktopListenTogether.State, videoId: String): Int? {
        if (!party.inParty) return null
        if (partyQueueIndexOf(party.queue, party.playback, videoId) < 0) return null
        return partyUpcomingAfter(party.queue, party.playback, videoId).count { it.fromAutoplay }
    }

    /**
     * Sends [suggestions] to the party and waits for them to come back; the phone's
     * `topUpPartyAutoplay`.
     *
     * Serialised, and the send-and-wait not cancellable, because a track change cancels the load in
     * flight and starts another: the second used to read the party before the first batch had
     * echoed, find nothing waiting, and send the same station again — every suggestion twice, on
     * every device. Holding the lock until the echo means the next top-up reads a queue that
     * already has these in it, and filters against it.
     */
    suspend fun topUpPartyAutoplay(currentId: String, suggestions: List<Song>): Boolean =
        partyAutoplayLock.withLock {
            withContext(NonCancellable) {
                val party = DesktopListenTogether.state.value
                val waiting = partyUpcomingAfter(party.queue, party.playback, currentId)
                val waitingIds = waiting.mapTo(HashSet()) { it.videoId }
                val room = MAX_QUEUED_AUTOPLAY - waiting.count { it.fromAutoplay }
                val fresh = suggestions.filterNot { it.videoId in waitingIds }.take(room.coerceAtLeast(0))
                if (fresh.isEmpty()) return@withContext true
                DesktopListenTogether.queueAdd(fresh.map { it.toPartyTrack(0L) })
                val added = fresh.first().videoId
                withTimeoutOrNull(PARTY_AUTOPLAY_ECHO_TIMEOUT_MS) {
                    DesktopListenTogether.state.first { state -> state.queue.items.any { it.videoId == added } }
                } != null
            }
        }

    fun loadAutoplaySongs(playFirst: Boolean = false, seedOverride: Song? = null) {
        val current = selectedSong ?: return
        val party = DesktopListenTogether.state.value
        if (!DesktopAutoplay.enabled(party, autoplay) ||
            repeatMode == DesktopRepeatMode.ALL ||
            (party.inParty && DesktopAutoplay.supplierId(party) != party.you?.memberId)
        ) return

        if (dontRepeatSuggestions && sessionSongHistory.none { it.videoId == current.videoId }) sessionSongHistory += current

        // In a party the server's queue is the one being topped up, and this computer's copy of it
        // lags by however long reconcile is held off. Counted from the copy, a batch that had
        // already landed read as missing and the same station went out again.
        val queued = partyAutoplayWaiting(party, current.videoId)
            ?: liveQueue.songs.drop(liveQueue.index + 1).count { it.fromAutoplay }
        val needed = MAX_QUEUED_AUTOPLAY - queued
        if (needed <= 0 && !playFirst) return
        // One request per seed.
        if (!playFirst && autoplaySeed == current.videoId) return
        autoplaySeed = current.videoId

        autoplayJob?.cancel()
        autoplayJob = scope.launch {
            var remaining = needed.coerceAtLeast(1)
            var emptyRefreshesRemaining = 1
            while (isActive) {
                DesktopTrackLog.log("autoplay: building a station from '${current.title}'")
                val at = liveQueue.songs.size
                // What the queue holds — the party's too — plus everything this session has
                // already offered.
                val partyQueue = DesktopListenTogether.state.value
                    .takeIf { it.inParty }?.queue?.items.orEmpty().map { it.toDesktopSong() }
                val suggestions = DesktopAutoplay.tracksFor(
                    existing = if (dontRepeatSuggestions) {
                        liveQueue.songs + partyQueue + sessionSongHistory
                    } else {
                        liveQueue.songs + partyQueue
                    },
                    seedSong = seedOverride ?: current,
                    limit = remaining,
                ).getOrElse { failure ->
                    DesktopTrackLog.log("autoplay: could not build a station: ${failure.message}")
                    emptyList()
                }
                // The listener may have moved on while the station was being fetched; appending
                // then would attach it to the wrong seed.
                val latestParty = DesktopListenTogether.state.value
                if (selectedSong?.videoId != current.videoId ||
                    !DesktopAutoplay.enabled(latestParty, autoplay) ||
                    (latestParty.inParty && DesktopAutoplay.supplierId(latestParty) != latestParty.you?.memberId)
                ) return@launch
                if (suggestions.isEmpty()) {
                    DesktopTrackLog.log("autoplay: no station came back for '${current.title}'")
                    // Match the phone's bounded recovery: retry once after a short delay, but only
                    // while the current track genuinely has no tail to play next.
                    if (liveQueue.index < 0 || liveQueue.index != liveQueue.songs.lastIndex) return@launch
                    if (emptyRefreshesRemaining-- <= 0) return@launch
                    delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
                    remaining = MAX_QUEUED_AUTOPLAY
                    continue
                }
                // The station carries on from what was playing, so it keeps that queue's origin —
                // Android holds the source on every queue item, not just the ones picked by hand.
                val inherited = current.playbackSource?.let {
                    DesktopQueueSource(it, current.playbackSourceType ?: PlaybackSourceType.QUEUE, current.playbackSourceId)
                }
                val queuedSuggestions = suggestions.map { it.withSource(inherited) }
                if (latestParty.inParty) {
                    // Match the phone: the server owns the party queue. Do not mutate this one
                    // device first; queueAdd is echoed back and all members apply it atomically.
                    val landed = topUpPartyAutoplay(current.videoId, queuedSuggestions)
                    if (!landed) {
                        autoplaySeed = null
                        DesktopTrackLog.log("autoplay: party refused the queue top-up; retry is armed")
                        return@launch
                    }
                    if (playFirst) DesktopListenTogether.next()
                } else {
                    liveQueue = liveQueue.append(queuedSuggestions)
                    saveQueue()
                    // The mix continues from where it was added rather than starting a queue of
                    // its own.
                    if (playFirst) playQueueIndex(at)
                }
                if (dontRepeatSuggestions) sessionSongHistory += suggestions
                DesktopTrackLog.log(
                    "autoplay: queued ${suggestions.size} after '${current.title}'",
                )
                return@launch
            }
        }
    }

    /**
     * Turning AutoPlay on or off, and what that does to the queue.
     *
     * Android runs one path for this — `toggleAutoplayFromNotification` — whether the switch was
     * thrown in the player or anywhere else, and it does more than set a flag. Off drops the
     * suggestions it had already queued, because switching it off is the listener saying they do
     * not want them. On clears the seed first, so the station is fetched again for the track
     * already playing rather than being refused as one this seed has been loaded for.
     */
    fun setAutoplay(enabled: Boolean) {
        if (playbackService.deferUntilRestored { setAutoplay(enabled) }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.setAutoplay(enabled)
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        autoplay = enabled
        persistence.saveBoolean("autoplay", enabled)
        playbackService.autoplayState.value = enabled
        autoplayJob?.cancel()
        autoplayJob = null
        autoplaySeed = null
        if (DesktopListenTogether.state.value.inParty) {
            // As on the phone, the server owns the effective setting and queue while connected.
            // Keep the personal preference for after leaving, but do not trim or top up this one
            // device ahead of the server's state broadcast.
            DesktopListenTogether.setAutoplay(enabled)
            DesktopConnectHost.onPlaybackChanged()
            return
        }
        if (enabled) {
            loadAutoplaySongs()
        } else {
            val trimmed = liveQueue.withoutAutoplay()
            if (trimmed !== liveQueue) {
                liveQueue = trimmed
                saveQueue()
            }
        }
        DesktopConnectHost.onQueueChanged()
        DesktopConnectHost.onPlaybackChanged()
    }

    fun playNext() {
        if (playbackService.deferUntilRestored { playNext() }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.next()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        when {
            liveQueue.hasNext -> {
                liveQueue = liveQueue.next()
                playCurrent()
            }
            repeatMode == DesktopRepeatMode.ALL && liveQueue.songs.isNotEmpty() -> {
                liveQueue = liveQueue.copy(index = 0)
                playCurrent()
            }
            DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay) ->
                loadAutoplaySongs(playFirst = true)
        }
    }

    fun playPrevious() {
        if (playbackService.deferUntilRestored { playPrevious() }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.previous()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        val positionMs = playbackEngine.state.value.positionMs

        // After 10 seconds, Previous restarts the current song.
        if (positionMs > BACK_RESTARTS_AFTER_MS) {
            playbackEngine.seekTo(0L)
            partySyncHolder[0]?.onLocalIntent()
            return
        }

        // Within 10 seconds, Previous goes to the previous song in queue.
        if (!liveQueue.hasPrevious) return
        liveQueue = liveQueue.previous()
        playCurrent()
    }

    /**
     * Shuffle rearranges the queue rather than switching playback to a hidden random order, so what
     * the queue shows stays what plays.
     */
    fun setRepeatMode(next: DesktopRepeatMode) {
        if (playbackService.deferUntilRestored { setRepeatMode(next) }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.setRepeat(next.name)
            return
        }
        repeatMode = next
        persistence.saveString("repeat_mode", next.name)
        playbackService.repeatState.value = next.name
        DesktopConnectHost.onPlaybackChanged()
    }

    fun desktopAutomixUnavailableReason(): String? {
        val outputMode = DesktopAudioOutputSettings.mode.value
        val bitPerfect = DesktopAudioOutputSettings.bitPerfect.value
        val activeOutput = DesktopAudioOutputSettings.activeState.value
        val bitPerfectBypass = DesktopPlatform.isWindows &&
            outputMode.isExclusiveHardware &&
            bitPerfect &&
            !activeOutput.isFallbackToShared
        return when {
            bitPerfectBypass -> "Bit-perfect mode is active"
            DesktopListenTogether.state.value.inParty -> "Listen Together is active"
            else -> null
        }
    }

    fun setAutomix(enabled: Boolean) {
        if (playbackService.deferUntilRestored { setAutomix(enabled) }) return
        if (PhoneConnectController.remote.value.active) {
            if (enabled) {
                val remoteMix = PhoneConnectController.remote.value.automix
                val phoneName = PhoneConnectController.remote.value.deviceName
                    ?.takeIf { it.isNotBlank() } ?: "your phone"
                if (remoteMix == null) {
                    DesktopPlayerHost.showMessage("$phoneName doesn't support remote AutoMix")
                    return
                }
                if (!remoteMix.available) {
                    val suffix = remoteMix.unavailableReason?.let { " ($it)" }.orEmpty()
                    DesktopPlayerHost.showMessage("AutoMix is unavailable on $phoneName$suffix")
                    return
                }
            }
            PhoneConnectController.setAutomixEnabled(enabled)
            return
        }
        if (enabled) {
            val reason = desktopAutomixUnavailableReason()
            if (reason != null) {
                DesktopPlayerHost.showMessage("AutoMix is unavailable ($reason)")
                return
            }
        }
        automix = enabled
        persistence.saveBoolean("automix", enabled)
        playbackService.automixState.value = enabled
        DesktopConnectHost.onPlaybackChanged()
    }

    fun setShuffle(enabled: Boolean) {
        if (playbackService.deferUntilRestored { setShuffle(enabled) }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.setShuffle(enabled)
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        shuffle = enabled
        persistence.saveBoolean("shuffle", enabled)
        playbackService.shuffleState.value = enabled
        liveQueue = if (enabled) {
            preShuffleOrder = liveQueue.orderKeys()
            liveQueue.shuffledAhead()
        } else {
            liveQueue.inOrderOf(preShuffleOrder).also { preShuffleOrder = emptyList() }
        }
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
        DesktopConnectHost.onQueueChanged()
        DesktopConnectHost.onPlaybackChanged()
    }

    fun closePlaylistDialogs() {
        overlays.playlistDialog = false
        playlistTarget = null
        playlistTargetSongs = emptyList()
        playlistTargetSubtitle = null
        overlays.rename = false
        overlays.delete = false
        playlistError = null
        playlistBusy = false
    }

    /** Creates a playlist — on the account when there is one, otherwise here. */
    fun createPlaylistFor(
        seeds: List<Song>,
        title: String,
        privacy: PlaylistPrivacy,
        onSuccess: () -> Unit,
    ) {
        if (deferUntilLibraryRestored { createPlaylistFor(seeds, title, privacy, onSuccess) }) return
        val name = title.trim()
        if (name.isBlank()) return
        // A track from another source cannot go in an account playlist, so the playlist made to
        // hold it is one kept here.
        if (!DesktopYouTubeAuth.isSignedIn || seeds.any { !DesktopSearchClient.isVideoId(it.videoId) }) {
            playlists = playlists + DesktopPlaylist(title = name, songs = seeds)
            persistence.savePlaylists(playlists)
            onSuccess()
            return
        }
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.createPlaylist(name, privacy, seeds.map(Song::videoId))
                .onSuccess { playlistId ->
                    playlistBusy = false
                    playlistError = null
                    onSuccess()
                    editPlaylistShelf { items ->
                        val card = ShelfItem(
                            title = name,
                            // Only what this request itself establishes: an unseeded playlist gets
                            // a card of just its name rather than a guess at what the feed will
                            // call it.
                            subtitle = when (seeds.size) {
                                0 -> ""
                                1 -> "1 song"
                                else -> "${seeds.size} songs"
                            },
                            thumbnailUrl = seeds.firstOrNull()?.thumbnailUrl,
                            videoId = null,
                            browseId = "VL$playlistId",
                        )
                        // Leads the shelf because it is the newest, which is the order the feed
                        // itself comes in.
                        listOf(card) + items.filterNot { it.browseId == card.browseId }
                    }
                    libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not create the playlist"
                }
        }
    }

    fun createPlaylist(title: String, privacy: PlaylistPrivacy) {
        createPlaylistFor(activePlaylistSongs(), title, privacy, ::closePlaylistDialogs)
    }

    fun openPlaylist(playlist: DesktopPlaylist) {
        showCollection(
            DesktopCollection(
                browseId = playlist.id,
                title = playlist.title,
                subtitle = "Playlist • ${playlist.songs.size} songs",
                thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                type = BrowseType.PLAYLIST,
                songs = playlist.songs,
            ),
        )
    }

    fun addToLocalPlaylistFor(
        songs: List<Song>,
        playlist: DesktopPlaylist,
        onSuccess: () -> Unit,
    ) {
        if (songs.isEmpty()) return
        playlists = playlists.map { current ->
            if (current.id == playlist.id) current.copy(songs = (current.songs + songs).distinctBy(Song::videoId)) else current
        }
        persistence.savePlaylists(playlists)
        onSuccess()
    }

    fun addToPlaylist(playlist: DesktopPlaylist) {
        addToLocalPlaylistFor(activePlaylistSongs(), playlist, ::closePlaylistDialogs)
    }

    fun addToAccountPlaylistFor(
        songs: List<Song>,
        playlist: UserPlaylist,
        onSuccess: () -> Unit,
    ) {
        if (songs.isEmpty()) return
        playlistBusy = true
        playlistError = null
        scope.launch {
            val missing = if (songs.size > 1) {
                val existing = YtMusicRepository.allSongs(playlist.browseId).getOrNull()
                    ?.mapTo(HashSet()) { it.videoId }.orEmpty()
                songs.filterNot { it.videoId in existing }
            } else {
                songs
            }
            if (missing.isEmpty()) {
                playlistBusy = false
                playlistError = null
                onSuccess()
                DesktopPlayerHost.showMessage("Already in ${playlist.title}")
                return@launch
            }
            for (chunk in missing.chunked(50)) {
                val failure = DesktopSearchClient.addToPlaylist(playlist.playlistId, chunk.map(Song::videoId)).exceptionOrNull()
                if (failure != null) {
                    DesktopTrackLog.log("playlist: could not add ${chunk.size} song(s): ${failure.message}")
                    playlistBusy = false
                    playlistError = failure.message ?: "Could not add to ${playlist.title}"
                    return@launch
                }
            }
            playlistBusy = false
            playlistError = null
            onSuccess()
            if (songs.size > 1) {
                DesktopPlayerHost.showMessage("Added ${missing.size} songs to ${playlist.title}")
            }
        }
    }

    fun addToAccountPlaylist(playlist: UserPlaylist) {
        addToAccountPlaylistFor(activePlaylistSongs(), playlist, ::closePlaylistDialogs)
    }

    playbackEngine = playbackService.engine
    // Party reconciliation stays alive in tray/PiP; there is never a second PartySync on restore.
    val partySync = playbackService.partySync
    fun togglePlayPauseFromUser() {
        if (playbackService.deferUntilRestored { togglePlayPauseFromUser() }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.togglePlayPause()
            return
        }
        if (partySync.handleLockedPlayPause()) return
        if (playbackEngine.state.value.song == null) {
            playCurrent()
        } else {
            playbackEngine.togglePlayPause()
            partySync.onLocalIntent()
        }
    }
    fun playFromUser() {
        if (playbackService.deferUntilRestored { playFromUser() }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.play()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) {
            if (!playbackEngine.state.value.isPlaying) partySync.handleLockedPlayPause()
            return
        }
        if (playbackEngine.state.value.song == null) {
            playCurrent()
        } else {
            playbackEngine.play()
            partySync.onLocalIntent()
        }
    }
    fun pauseFromUser() {
        if (playbackService.deferUntilRestored { pauseFromUser() }) return
        if (PhoneConnectController.remote.value.active) {
            PhoneConnectController.pause()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) {
            if (playbackEngine.state.value.isPlaying) partySync.handleLockedPlayPause()
            return
        }
        playbackEngine.pause()
        partySync.onLocalIntent()
    }
    val localAutomixUnavailableReason = desktopAutomixUnavailableReason()
    SideEffect {
        playbackService.shuffleState.value = shuffle
        playbackService.repeatState.value = repeatMode.name
        playbackService.autoplayState.value = autoplay
        playbackService.automixState.value = automix
        val prevReason = playbackService.automixUnavailableReason.value
        playbackService.automixUnavailableReason.value = localAutomixUnavailableReason
        playbackService.rateState.value = playbackSpeed
        if (prevReason != localAutomixUnavailableReason) {
            DesktopConnectHost.onPlaybackChanged()
        }
    }
    // The main UI contributes richer queue/party actions only while it is mounted. On tray/PiP
    // the process playback service owns the callbacks and does not retain this composition.
    DisposableEffect(playbackService, partySync) {
        val callbacks = DesktopPlaybackService.UiCallbacks(
            onEnded = { endedSong ->
                DesktopScrobbling.onPlaybackEnded(endedSong)
                if (DesktopSleepTimer.afterTrack.value) {
                    DesktopSleepTimer.cancel()
                } else if (repeatMode == DesktopRepeatMode.ONE) {
                    val song = selectedSong
                    if (song != null && liveQueue.current?.videoId == song.videoId) playCurrent()
                    else song?.let { startSong(it, true) }
                } else playNext()
            },
            onCrossfaded = { song ->
                DesktopScrobbling.onTrackHandoff()
                scope.launch {
                    liveQueue = liveQueue.afterHandoffTo(song.videoId)
                    saveQueue()
                    selectedSong = song
                    history = (listOf(song) + history.filterNot { it.videoId == song.videoId }).take(50)
                    persistence.saveHistory(history)
                    DesktopScrobbling.updateNowPlaying(song)
                    partySyncHolder[0]?.onLocalIntent()
                }
            },
            onPlay = ::playFromUser,
            onPause = ::pauseFromUser,
            onPlayPause = ::togglePlayPauseFromUser,
            onNext = ::playNext,
            onPrevious = ::playPrevious,
            onSeek = { positionMs ->
                if (!DesktopListenTogether.state.value.controlsLocked) {
                    playbackEngine.seekTo(positionMs)
                    partySync.onLocalIntent()
                }
            },
            onShuffleChanged = { enabled ->
                if (enabled != shuffle) setShuffle(enabled)
            },
            onLoopStatusChanged = { status ->
                val next = when (status) {
                    "Track" -> DesktopRepeatMode.ONE
                    "Playlist" -> DesktopRepeatMode.ALL
                    else -> DesktopRepeatMode.OFF
                }
                repeatMode = next
                persistence.saveString("repeat_mode", next.name)
                playbackService.repeatState.value = next.name
                DesktopConnectHost.onPlaybackChanged()
            },
            onAutoplayChanged = { enabled ->
                if (enabled != autoplay) setAutoplay(enabled)
            },
            onAutomixChanged = { enabled ->
                if (enabled != automix) setAutomix(enabled)
            },
            onRateChanged = { value ->
                playbackSpeed = value.toFloat().coerceIn(0.25f, 3.0f)
                persistence.saveString("playback_speed", playbackSpeed.toString())
            },
            onVolumeChanged = { value ->
                val clamped = value.toFloat().coerceIn(0.0f, 1.0f)
                volume = clamped
                DesktopPlayerHost.volumeLevel.value = clamped
                playbackEngine.setVolume(clamped)
                persistence.saveString("volume", clamped.toString())
            },
            onPartyAutoplay = {
                autoplayJob?.cancel()
                autoplayJob = null
                autoplaySeed = null
            },
            onLoadRemoteQueue = { tracks, index, positionMs, play, remoteRepeat ->
                val songs = DesktopQueue.adopt(liveQueue.songs, tracks.map { it.toDesktopConnectSong() })
                if (songs.isNotEmpty()) {
                    val safeIndex = index.coerceIn(songs.indices)
                    liveQueue = DesktopQueue(songs, safeIndex).trimmed()
                    preShuffleOrder = emptyList()
                    remoteRepeat?.let { mode ->
                        repeatMode = when (mode.uppercase()) {
                            "ONE" -> DesktopRepeatMode.ONE
                            "ALL" -> DesktopRepeatMode.ALL
                            else -> DesktopRepeatMode.OFF
                        }
                        persistence.saveString("repeat_mode", repeatMode.name)
                    }
                    liveQueue.current?.let { target ->
                        if (target.isVideo) {
                            DesktopContentPreferences.markManualVideo(target)
                        }
                        selectedSong = target
                        history = (listOf(target) + history.filterNot { it.videoId == target.videoId }).take(50)
                        playbackEngine.load(target, play, startAtMs = positionMs.coerceAtLeast(0L))
                        saveQueue()
                        persistence.saveHistory(history)
                        partySyncHolder[0]?.onLocalIntent(target.videoId)
                        scope.launch { DesktopScrobbling.updateNowPlaying(target) }
                    }
                }
            },
            onUpdateRemoteUpcoming = { tracks ->
                val updated = liveQueue.withPartyUpcoming(tracks.map { it.toDesktopConnectSong() })
                if (updated !== liveQueue) {
                    liveQueue = updated
                    saveQueue()
                }
            },
            onJumpToRemote = { videoId, index, positionMs, play ->
                val targetIndex = index?.takeIf { it in liveQueue.songs.indices && liveQueue.songs[it].videoId == videoId }
                    ?: liveQueue.songs.indices.firstOrNull { liveQueue.songs[it].videoId == videoId }
                if (targetIndex != null) {
                    liveQueue = liveQueue.copy(index = targetIndex)
                    liveQueue.current?.let { target ->
                        if (target.isVideo) {
                            DesktopContentPreferences.markManualVideo(target)
                        }
                        selectedSong = target
                        history = (listOf(target) + history.filterNot { it.videoId == target.videoId }).take(50)
                        playbackEngine.load(target, play, startAtMs = positionMs.coerceAtLeast(0L))
                        saveQueue()
                        persistence.saveHistory(history)
                        partySyncHolder[0]?.onLocalIntent(target.videoId)
                        scope.launch { DesktopScrobbling.updateNowPlaying(target) }
                    }
                }
            },
            onSwapRemoteVersion = { track, isVideo ->
                remoteVersionSwapHolder[0]?.invoke(track, isVideo)
            },
            onToggleLike = ::toggleLike,
            onJumpToQueueIndex = ::playQueueIndex,
            onRemoveFromQueue = { at ->
                if (!DesktopListenTogether.state.value.controlsLocked) {
                    val edited = liveQueue.removeAt(at)
                    if (edited !== liveQueue) {
                        liveQueue = edited
                        saveQueue()
                        partySyncHolder[0]?.onLocalIntent()
                    }
                }
            },
            onClearUpcoming = {
                if (!DesktopListenTogether.state.value.controlsLocked) {
                    val edited = liveQueue.copy(songs = liveQueue.songs.take((liveQueue.index + 1).coerceAtLeast(0)))
                    if (edited.songs.size != liveQueue.songs.size) {
                        liveQueue = edited
                        saveQueue()
                        partySyncHolder[0]?.onLocalIntent()
                    }
                }
            },
        )
        playbackService.attach(callbacks)
        onDispose { playbackService.detach(callbacks) }
    }

    LaunchedEffect(playbackSpeed) { playbackEngine.setPlaybackSpeed(playbackSpeed) }
    LaunchedEffect(volume) { playbackEngine.setVolume(volume) }
    LaunchedEffect(audioQuality) { playbackEngine.setAudioQuality(audioQuality.name) }
    LaunchedEffect(automixPerformance) {
        playbackEngine.setAutomixPerformance(automixPerformance)
    }
    LaunchedEffect(automixDuration) {
        playbackEngine.setAutomixPhraseBars(automixDuration.phraseBars)
    }
    // Every one of the seven settings renders the same curve, so they are collected together
    // rather than destructured — seven sources of one tuning is seven chances to read them in the
    // wrong order.
    val eqEnabled by DesktopEqualizerSettings.enabled.collectAsState()
    val eqMode by DesktopEqualizerSettings.mode.collectAsState()
    val eqToneX by DesktopEqualizerSettings.toneX.collectAsState()
    val eqToneY by DesktopEqualizerSettings.toneY.collectAsState()
    val eqFocused by DesktopEqualizerSettings.focused.collectAsState()
    val eqBalance by DesktopEqualizerSettings.balance.collectAsState()
    val eqBands by DesktopEqualizerSettings.bands.collectAsState()
    LaunchedEffect(eqEnabled, eqMode, eqToneX, eqToneY, eqFocused, eqBalance, eqBands) {
        playbackEngine.setEqualizer(eqEnabled, DesktopEqualizerSettings.curve(), eqBalance)
    }
    LaunchedEffect(spatialAudio, skipSilence, outputPrecision) {
        playbackEngine.setSpatialAudio(spatialAudio)
        playbackEngine.setSkipSilence(skipSilence)
        playbackEngine.setOutputPrecision(outputPrecision)
    }
    val karaokeOn by DesktopPlayerSettings.localKaraokeEnabled.collectAsState()
    val karaokeMix by DesktopPlayerSettings.localKaraokeMix.collectAsState()
    val karaokeRemoteActive by remember {
        PhoneConnectController.remote.map { it.active }.distinctUntilChanged()
    }.collectAsState(PhoneConnectController.remote.value.active)
    LaunchedEffect(karaokeOn, karaokeRemoteActive) {
        val activeLocal = karaokeOn && !karaokeRemoteActive
        playbackEngine.setKaraokeEnabled(activeLocal)
        if (!karaokeRemoteActive) {
            DesktopConnectHost.onPlaybackChanged()
        }
    }
    LaunchedEffect(karaokeMix, karaokeRemoteActive) {
        playbackEngine.setKaraokeMix(karaokeMix)
        if (!karaokeRemoteActive) {
            DesktopConnectHost.onPlaybackChanged()
        }
    }
    LaunchedEffect(playbackEngine, karaokeRemoteActive) {
        playbackEngine.karaokeStatus.collect { status ->
            if (!karaokeRemoteActive && DesktopPlayerSettings.localKaraokeStatus.value != status) {
                DesktopPlayerSettings.localKaraokeStatus.value = status
                DesktopConnectHost.onPlaybackChanged()
            }
        }
    }
    // Not while listening together, exactly as on the phone: a blend starts the next track early,
    // by a length this computer decides from its own copy of the audio, so every member would begin
    // the next song at a different moment and be dragged back by a correcting seek. The transition a
    // party shares is the plain one. The settings themselves are left alone and come back after.
    val inParty = partyState.inParty
    LaunchedEffect(automix, crossfadeSeconds, inParty, karaokeRemoteActive, sleepAfterTrack, audioQuality, selectedSong?.videoId, queue, liveQueue.index, shuffle, repeatMode) {
        playbackEngine.setAutomixEnabled(automix && !inParty && !karaokeRemoteActive)
        playbackEngine.setCrossfadeSeconds(if (inParty) 0 else crossfadeSeconds)
        // Exactly what Next would play, so a crossfade can never blend into anything else. Shuffle
        // is already the queue's order; picking "the first track that is not this one" under it
        // blended into a song from history whenever the current one was not at the top.
        // Repeat-one prepares nothing: the track ends and [onEnded] starts it again, rather than
        // blending into the next one.
        val next = selectedSong
            ?.takeIf { repeatMode != DesktopRepeatMode.ONE && !inParty && !sleepAfterTrack }
            ?.let { liveQueue.followingFor(it.videoId, repeatAll = repeatMode == DesktopRepeatMode.ALL) }
        playbackEngine.prepareNext(next)
    }
    // Topped up on every track change, the way Android does it, rather than only once the queue has
    // run dry.
    LaunchedEffect(selectedSong?.videoId, autoplay, repeatMode) {
        loadAutoplaySongs()
    }
    // Retry only while genuinely playing with no following track and no request already running.
    LaunchedEffect(selectedSong?.videoId, autoplay, repeatMode, activeAccountId, activeProfileId) {
        var retry = 0
        while (currentCoroutineContext().isActive) {
            delay(15_000)
            val current = selectedSong ?: continue
            val snapshot = playbackEngine.state.value
            val party = DesktopListenTogether.state.value
            if (!snapshot.isPlaying || snapshot.isLoading || snapshot.awaitingAudio) continue
            if (!DesktopAutoplay.queueNeedsRefresh(
                    DesktopAutoplay.enabled(party, autoplay), repeatMode == DesktopRepeatMode.ALL,
                    liveQueue.index, liveQueue.songs.size, autoplayJob?.isActive == true)) continue
            val earlier = (history + liveQueue.songs.take(liveQueue.index.coerceAtLeast(0)))
                .asReversed().distinctBy(Song::videoId).filter { it.videoId != current.videoId }
            val seed = earlier.getOrNull(if (earlier.isEmpty()) 0 else retry++ % earlier.size)
            autoplaySeed = null
            loadAutoplaySongs(seedOverride = seed)
        }
    }
    val partyAutoplaySupplier = DesktopAutoplay.supplierId(partyState)
    LaunchedEffect(
        partyState.code,
        partyState.playback.autoplayEnabled,
        partyAutoplaySupplier,
    ) {
        if (partyState.inParty &&
            partyState.playback.autoplayEnabled &&
            partyAutoplaySupplier == partyState.you?.memberId
        ) {
            autoplayJob?.cancel()
            autoplayJob = null
            autoplaySeed = null
            loadAutoplaySongs()
        }
    }
    LaunchedEffect(liveQueue.songs.size, liveQueue.index, partyState.queue.seq) {
        val currentId = selectedSong?.videoId
        val shouldRefresh = DesktopAutoplay.queueNeedsRefresh(
            enabled = DesktopAutoplay.enabled(partyState, autoplay),
            repeatAll = repeatMode == DesktopRepeatMode.ALL,
            currentIndex = liveQueue.index,
            itemCount = liveQueue.songs.size,
            loadInProgress = autoplayJob?.isActive == true,
        )
        // Only re-arm a seed that has already been attempted. The track-change effect above owns
        // the initial load; this effect owns later local or server queue edits that expose a tail.
        if (shouldRefresh && currentId != null && autoplaySeed == currentId) {
            autoplayJob = null
            autoplaySeed = null
            loadAutoplaySongs()
        }
    }
    LaunchedEffect(Unit) {
        while (currentCoroutineContext().isActive) {
            delay(1_000L)
            val sleepFadeEnabled = DesktopAudioExtras.sleepTimerFadeOut.value
            val remainingSleep = DesktopSleepTimer.remainingMs()
            if (sleepFadeEnabled && remainingSleep != null && remainingSleep < 30_000L) {
                playbackEngine.setVolume(volume * DesktopSleepTimer.fadeGain(true))
            }
            if (DesktopSleepTimer.isExpired()) {
                DesktopSleepTimer.cancel()
                playbackEngine.pause()
                playbackEngine.setVolume(volume)
            }
        }
    }
    val playbackPresentation = remember(playbackEngine) { playbackEngine.state.presentationStates() }
    val localPlayback by playbackPresentation.collectAsState(initial = DesktopPlaybackState())
    val phoneRemote by PhoneConnectController.remote.collectAsState()
    val playback = if (phoneRemote.active) {
        localPlayback.copy(
            song = phoneRemote.track?.toDesktopConnectSong() ?: localPlayback.song,
            isPlaying = phoneRemote.isPlaying,
            isLoading = phoneRemote.isLoading,
            awaitingAudio = phoneRemote.buffering,
            positionMs = phoneRemote.estimatedPositionMs(),
            durationMs = phoneRemote.effectiveDurationMs(),
            volume = phoneRemote.volume,
        )
    } else {
        localPlayback
    }
    val playbackBuffering = playback.isLoading || (playback.isPlaying && playback.awaitingAudio)

    LaunchedEffect(playback.song?.videoId) {
        if (playback.song != null) DesktopScrobbling.drainOutbox()
    }
    val downloadLikedEnabled by DesktopDownloadExtras.downloadLikedSongs.collectAsState()
    LaunchedEffect(downloadLikedEnabled, youtubeSignedIn) {
        if (!downloadLikedEnabled || !youtubeSignedIn) return@LaunchedEffect
        startup.awaitInteractive()
        val liked = withContext(Dispatchers.IO) { YtMusicRepository.allSongs("VLLM").getOrNull() } ?: return@LaunchedEffect
        val have = downloads.mapTo(HashSet(), Song::videoId)
        liked.filter { it.videoId !in have && it.videoId !in downloadInProgress }.forEach(::downloadSong)
    }
    val syncPlaylistsEnabled by DesktopDownloadExtras.syncDownloadedPlaylists.collectAsState()
    LaunchedEffect(syncPlaylistsEnabled, youtubeSignedIn) {
        if (!syncPlaylistsEnabled || !youtubeSignedIn) return@LaunchedEffect
        startup.awaitInteractive()
        while (true) {
            val records = DesktopPlaylistDownloads.records.value.filter { it.id.startsWith("VL") }
            val have = downloads.mapTo(HashSet(), Song::videoId)
            for (record in records) {
                val live = withContext(Dispatchers.IO) { YtMusicRepository.allSongs(record.id).getOrNull() } ?: continue
                live.filter { it.videoId !in have && it.videoId !in downloadInProgress }.forEach(::downloadSong)
            }
            delay(30L * 60_000L)
        }
    }

    // The shared player reads the playhead off this one object, and only where it
    // draws it — see PlaybackPosition — so a tick never recomposes the player.
    val playerPosition = playbackService.position

    LaunchedEffect(phoneRemote.active, phoneRemote.track?.videoId, phoneRemote.track?.isVideo, phoneRemote.queue, phoneRemote.queueIndex) {
        if (!phoneRemote.active) return@LaunchedEffect
        phoneRemote.track?.toDesktopConnectSong()?.let { remoteSong ->
            if (selectedSong?.videoId != remoteSong.videoId || selectedSong?.isVideo != remoteSong.isVideo) {
                selectedSong = remoteSong
            }
        }
        if (phoneRemote.queue.isNotEmpty()) {
            val remoteSongs = phoneRemote.queue.map { it.toDesktopConnectSong() }
            val safeIdx = phoneRemote.queueIndex.coerceIn(0, remoteSongs.lastIndex)
            val localKeys = liveQueue.songs.map { it.videoId to it.isVideo }
            val remoteKeys = remoteSongs.map { it.videoId to it.isVideo }
            if (localKeys != remoteKeys || liveQueue.index != safeIdx) {
                liveQueue = DesktopQueue(remoteSongs, safeIdx)
            }
        }
    }
    LaunchedEffect(
        phoneRemote.active,
        phoneRemote.track?.videoId,
        phoneRemote.isPlaying,
        phoneRemote.isLoading,
        phoneRemote.buffering,
        phoneRemote.positionMs,
        phoneRemote.anchorMs,
        phoneRemote.durationMs,
        phoneRemote.clockOffsetMs,
    ) {
        if (!phoneRemote.active) return@LaunchedEffect
        fun reportLive(state: PhoneRemotePlaybackState) {
            playerPosition.report(
                positionMs = state.estimatedPositionMs(),
                isPlaying = state.isPlaying,
                advancing = state.isPlaying && !state.isLoading && !state.buffering,
            )
        }
        reportLive(phoneRemote)
        while (true) {
            val live = PhoneConnectController.remote.value
            if (!live.active || !live.isPlaying) break
            delay(250L)
            val updated = PhoneConnectController.remote.value
            if (!updated.active) break
            reportLive(updated)
        }
    }

    // Lyrics and motion artwork follow whatever is *playing*, not whatever page happens to be open.
    // This is where Android keeps it — `MainActivity`, keyed on the player's own track — so the
    // lookup starts the moment a track does and the panel is already populated by the time anyone
    // opens the player. Run from the player page instead, nothing was fetched until it was opened,
    // and a track half a minute in then showed a skeleton and arrived mid-song.
    val lyricsSession = playbackService.lyricsSession
    val lyricsSnapshot = lyricsSession.state
    val lyrics = lyricsSnapshot.result
    // The provider picked for this track in the player's lyrics drawer, if any.
    // Associate provider overrides with their song without relying on a main-window recomposition.
    var lyricsOnly by remember { mutableStateOf<Pair<String, String>?>(null) }
    val lyricsLoading = lyricsSnapshot.loading
    val lyricsError = lyricsSnapshot.error
    var canvas by remember { mutableStateOf<DesktopCanvasArtwork?>(null) }

    // Keep the request settings live; the actual lyrics collector is process-owned, so the
    // PiP and future tracks still receive lyrics after the main composition has been removed.
    SideEffect {
        playbackService.lyricsSettings.value = DesktopLyricsRequest(
            selectedSong, playback.durationMs, syncedLyrics, videoBetaEnabled,
            prioritizeSyllables, lyricsOn, lyricsOrder,
            lyricsOnly?.takeIf { it.first == selectedSong?.videoId }?.second,
        )
    }

    val canvasSong = selectedSong?.withDesktopPlayerMetadata(trackLinks)
    LaunchedEffect(canvasSong?.videoId, canvasSong?.albumName, canvasSong?.isVideo, animatedCanvas) {
        val current = canvasSong
        if (current == null || !animatedCanvas || current.isVideo) {
            canvas = null
            return@LaunchedEffect
        }
        // Paint what is already known before waiting on anything: re-opening the player on a track
        // resolved a minute ago should not go dark on its way back to the same clip.
        canvas = DesktopCanvasClient.cached(current)
        canvas = withContext(Dispatchers.IO) { DesktopCanvasClient.lookup(current) }
    }

    val nextQueueSong = liveQueue.songs.getOrNull(liveQueue.index + 1)
    LaunchedEffect(nextQueueSong?.videoId, animatedCanvas) {
        val upcoming = nextQueueSong ?: return@LaunchedEffect
        if (!animatedCanvas || upcoming.isVideo) return@LaunchedEffect
        delay(2_000L)
        withContext(Dispatchers.IO) { DesktopCanvasClient.prefetch(upcoming, warmMedia = true) }
    }


    LaunchedEffect(playback.song?.videoId, playback.isPlaying, playback.durationMs) {
        val snapshot = playbackEngine.state.value
        DesktopScrobbling.onPlaybackStateChanged(snapshot)
        DesktopWindowsMedia.publish(snapshot)
    }
    // Refetched on opening the page rather than cached for the session: the
    // point of it is that something played elsewhere shows up here.
    LaunchedEffect(destination, youtubeSignedIn, sessionRevision) {
        if (destination != DesktopDestination.HISTORY || !youtubeSignedIn) return@LaunchedEffect
        DesktopSearchClient.history().onSuccess { remoteHistory = it }
    }
    var miniPlayerMenuOpen by remember(
        selectedSong?.videoId, activeAccountId, activeProfileId, overlays.nowPlaying, oldTopPlayerEnabled,
    ) { mutableStateOf(false) }
    val needsPlayerTrackLinks = overlays.nowPlaying || miniPlayerMenuOpen
    LaunchedEffect(selectedSong?.videoId, needsPlayerTrackLinks, activeAccountId, activeProfileId) {
        trackLinks = null
        val current = selectedSong ?: return@LaunchedEffect
        if (!needsPlayerTrackLinks || !current.canFetchDesktopPlayerMetadata()) return@LaunchedEffect

        val needsCover = current.thumbnailUrl.isNullOrBlank()
        val needsCredits = current.artistId == null || current.albumId == null
        if (!needsCover && !needsCredits) return@LaunchedEffect
        val first = withTimeoutOrNull(PLAYER_METADATA_TIMEOUT_MS) {
            DesktopSearchClient.trackLinks(current.videoId).getOrNull()
        }
        trackLinks = first
        if (needsCover && first == null) {
            delay(750)
            trackLinks = withTimeoutOrNull(PLAYER_METADATA_TIMEOUT_MS) {
                DesktopSearchClient.trackLinks(current.videoId).getOrNull()
            }
        }
    }
    fun playerSongWithLinks(song: Song): Song = song.withDesktopPlayerMetadata(trackLinks)
    // Keyed on the same things, plus the rate: Discord counts the bar down on
    // its own clock, so only a change to what it was told is worth another push.
    LaunchedEffect(playback.song?.videoId, playback.isPlaying, playback.durationMs, playbackSpeed) {
        DesktopDiscordRpc.onPlaybackStateChanged(playbackEngine.state.value, playbackSpeed)
    }
    // The account's own history on YouTube Music, which is what the home feed is built out of.
    DisposableEffect(playback.song?.videoId) {
        val leavingId = playback.song?.videoId
        val previous = playbackEngine.state.value.positionMs / 1_000
        onDispose { DesktopPlaybackTracker.onTrackChanged(previous, leavingId) }
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying) {
        val songId = playback.song?.videoId ?: return@LaunchedEffect
        if (!playback.isPlaying) return@LaunchedEffect
        DesktopPlaybackTracker.onPlaying(songId)
        while (currentCoroutineContext().isActive) {
            delay(HISTORY_SAMPLE_MS)
            val snapshot = playbackEngine.state.value
            if (snapshot.song?.videoId != songId) break
            DesktopPlaybackTracker.onProgress(songId, snapshot.positionMs / 1_000)
        }
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying) {
        val songId = playback.song?.videoId ?: return@LaunchedEffect
        if (!playback.isPlaying) return@LaunchedEffect
        var previousPosition = playbackEngine.state.value.positionMs
        var countedAsPlay = songId in statsCountedSongs
        while (currentCoroutineContext().isActive) {
            delay(STATS_SAMPLE_MS)
            val snapshot = playbackEngine.state.value
            if (!snapshot.isPlaying || snapshot.song?.videoId != songId) break
            val position = snapshot.positionMs
            val delta = (position - previousPosition).takeIf { it in 1L..STATS_MAX_DELTA_MS } ?: 0L
            if (delta > 0L) {
                val threshold = snapshot.durationMs.takeIf { it > 0L }?.let { minOf(it / 2L, SCROBBLE_THRESHOLD_MS) }
                    ?: SCROBBLE_THRESHOLD_MS
                val reachedThreshold = !countedAsPlay && position >= threshold
                DesktopListeningStats.record(snapshot.song, delta, reachedThreshold)
                if (reachedThreshold) {
                    countedAsPlay = true
                    statsCountedSongs = statsCountedSongs + songId
                }
            }
            previousPosition = position
        }
    }
    LaunchedEffect(Unit) {
        startup.awaitInteractive()
        delay(4_000L)
        withContext(Dispatchers.IO) { DesktopDriveBackup.init() }
    }
    LaunchedEffect(replayPeriod, activeAccountId) {
        startup.awaitInteractive()
        delay(1_500L)
        replaySummary = withContext(Dispatchers.IO) { DesktopListeningStats.summary(replayPeriod) }
    }
    LaunchedEffect(overlays.replay, destination, replayPeriod, activeAccountId) {
        if (!overlays.replay && destination != DesktopDestination.LIBRARY) return@LaunchedEffect
        DesktopListeningStats.revision.collect {
            replaySummary = withContext(Dispatchers.IO) { DesktopListeningStats.summary(replayPeriod) }
        }
    }
    DisposableEffect(playbackEngine) {
        // Drop screen callbacks eagerly. Global platform hosts must not hold this composition.
        onDispose {
            DesktopMusicVideo.stop()
            DesktopPlayerHost.onVolumeChange = {}
            DesktopPlayerHost.pipelineDialog = null
        }
    }
    /** Opens an artist's page, from a card, a search row or the player's credit. */
    fun openArtist(browseId: String, name: String) {
        val channelId = browseId.removePrefix("MPLA")
        val target = DesktopArtistTarget(channelId, name)
        if (openedArtist == target && artistState is UiState.Success) return
        openedCollection = null
        openedBrowse = null
        overlays.replay = false
        overlays.settingsPage = null
        openedArtist = target
        artistState = UiState.Loading
        artistReloads++
        DesktopImageLoader.trimMemory()
    }

    /**
     * The "…" menu for one row, wherever it is drawn.
     *
     * Built once so a row on Downloads or Local Music offers what the player's own "…" offers —
     * Android opens the same `SongActionsSheet` from every one of them.
     */
    fun removeHistorySong(song: Song) {
        scope.launch {
            val token = song.feedbackToken
            if (youtubeSignedIn) {
                if (token == null) {
                    DesktopPlayerHost.showMessage("This history item has no removal token")
                    return@launch
                }
                val removed = YtMusicRepository.removeFromHistory(token)
                if (removed.isFailure) {
                    DesktopPlayerHost.showMessage("Could not remove from history")
                    return@launch
                }
                YtMusicRepository.invalidateHistoryCache()
                remoteHistory = remoteHistory.filterNot { it.videoId == song.videoId }
            }
            playbackService.awaitRestored()
            history = history.filterNot { it.videoId == song.videoId }
            persistence.saveHistory(history)
        }
    }

    fun songActionsFor(song: Song) = DesktopSongActions(
        signedIn = youtubeSignedIn,
        disliked = song.videoId in dislikedIds,
        downloaded = downloads.any { it.videoId == song.videoId },
        downloadInProgress = song.videoId in downloadInProgress,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepAfterTrack = sleepAfterTrack,
        onToggleDislike = ::toggleDislike,
        onAddToPlaylist = { playlistTarget = it },
        onDownload = ::downloadSong,
        onRemoveDownload = ::removeDownload,
        onStartRadio = ::startRadio,
        onPlayNext = ::playNext,
        onAddToQueue = ::addToQueue,
        onOpenAlbum = ::openAlbum,
        onOpenArtist = { id -> openArtist(id, song.artist) },
        onOpenArtistCredit = { artist ->
            artist.browseId?.let { id -> openArtist(id, artist.name) }
        },
        onOpenArtistPicker = { target, _ ->
            artistPickerTarget = target to false
        },
        onSleepTimer = { minutes ->
            if (minutes == null) DesktopSleepTimer.cancel() else DesktopSleepTimer.start(minutes)
        },
        onSleepAfterTrack = { DesktopSleepTimer.startAfterTrack() },
        onShare = ::shareSong,
        onRemoveHistory = if (destination == DesktopDestination.HISTORY) ::removeHistorySong else null,
    )

    /** The "…" a song row hangs off, built the same way on every page that offers one. */
    @Composable
    fun songMenu(
        song: Song,
        buttonTint: Color = DesktopForeground.copy(alpha = 0.75f),
        onRemoveFromPlaylist: (() -> Unit)? = null,
    ) = DesktopSongMenuAnchor(
        song = song,
        liked = song.videoId in likedIds,
        actions = songActionsFor(song).copy(onRemoveFromPlaylist = onRemoveFromPlaylist),
        onToggleLike = { toggleLike(song) },
        onRevertToOriginal = null,
        onUpgradeQuality = null,
        buttonTint = buttonTint,
    )

    /** Replay counts artists by name, so the page has to be found from the name alone. */
    fun openArtistByName(name: String) {
        scope.launch {
            val match = DesktopSearchClient.search(name, SearchFilter.ARTISTS)
                .getOrDefault(emptyList())
                .filterIsInstance<SearchResult.Browse>()
                .map { it.item }
                .firstOrNull { it.browseId.isNotBlank() }
                ?: return@launch
            openArtist(match.browseId, match.title)
        }
    }

    LaunchedEffect(openedArtist, artistReloads) {
        val target = openedArtist ?: return@LaunchedEffect
        if (artistState !is UiState.Loading) return@LaunchedEffect
        DesktopSearchClient.artistPage(target.browseId).fold(
            onSuccess = { artistState = UiState.Success(it) },
            onFailure = { artistState = UiState.Error(it.message ?: "Could not open ${target.name}") },
        )
    }

    fun toggleSubscription(subscription: SubscriptionState) {
        val target = openedArtist ?: return
        val next = !subscription.subscribed
        // Painted before the network answers and put back if it refuses.
        artistState = (artistState as? UiState.Success)?.let { current ->
            UiState.Success(current.data.copy(subscription = subscription.copy(subscribed = next)))
        } ?: artistState
        scope.launch {
            DesktopSearchClient.setSubscribed(subscription.channelId, next).onFailure { failure ->
                DesktopTrackLog.log("subscription: ${target.name} failed: ${failure.message}")
                artistState = (artistState as? UiState.Success)?.let { current ->
                    UiState.Success(current.data.copy(subscription = subscription))
                } ?: artistState
            }
        }
    }

    /** A search hit or a recent search that is a page: an artist's own, or a collection's. */
    fun openBrowseItem(item: BrowseItem) {
        if (item.type == BrowseType.ARTIST) {
            openArtist(item.browseId, item.title)
        } else {
            openCollection(item.browseId, item)
        }
    }

    fun openBrowseShelf(browseId: String, title: String, params: String? = null) {
        openedArtist = null
        openedCollection = null
        selectedMoodGenre = null
        libraryShowAll = null
        overlays.replay = false
        overlays.settingsPage = null
        openedBrowse = DesktopBrowseTarget(browseId, title, params)
        browseState = UiState.Loading
        browseReloads++
    }

    fun openShelfDestination(shelf: HomeShelf) {
        val browseId = shelf.moreBrowseId
        if (browseId == null) {
            if (shelf.items.isEmpty()) return
            openedArtist = null
            openedCollection = null
            selectedMoodGenre = null
            libraryShowAll = null
            overlays.replay = false
            overlays.settingsPage = null
            openedBrowse = DesktopBrowseTarget("local:shelf:${shelf.title}", shelf.title, null)
            browseState = UiState.Success(listOf(shelf))
            return
        }
        val fallback = BrowseItem(
            browseId = browseId,
            title = shelf.title,
            subtitle = shelf.subtitle,
            thumbnailUrl = shelf.items.firstOrNull()?.thumbnailUrl,
            type = browseTypeOf(browseId),
        )
        when {
            browseTypeOf(browseId) == BrowseType.ARTIST -> openArtist(browseId, shelf.title)
            browseTypeOf(browseId) == BrowseType.ALBUM ||
                browseId.startsWith("VL") || browseId.startsWith("PL") ||
                browseId.startsWith("OLAK") -> openCollection(browseId, fallback)
            else -> openBrowseShelf(browseId, shelf.title, shelf.moreParams)
        }
    }

    fun openShelfItem(item: ShelfItem, shelfTitle: String? = null) {
        val videoId = item.videoId
        val browseId = item.browseId
        when {
            videoId != null -> {
                val source = shelfTitle?.let { DesktopQueueSource(it, PlaybackSourceType.HOME) }
                playSong(item.toSong(), source = source)
            }
            // An artist is a page of its own, not a list of tracks with a photograph on top.
            browseTypeOf(browseId.orEmpty()) == BrowseType.ARTIST ->
                openArtist(browseId!!, item.title)
            browseId != null -> openCollection(
                browseId = browseId,
                fallback = BrowseItem(
                    browseId = browseId,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = BrowseType.OTHER,
                ),
            )
        }
    }

    fun playShelfCollection(item: ShelfItem) {
        val id = item.browseId ?: return
        val fallback = BrowseItem(id, item.title, item.subtitle, item.thumbnailUrl, browseTypeOf(id))
        val previousQueue = liveQueue
        shelfPlaybackJob?.cancel()
        shelfPlaybackJob = scope.launch {
            val collection = openedCollection?.takeIf { it.browseId == id && !it.loading }
                ?: DesktopSearchClient.browse(id, fallback).getOrNull()
                ?: DesktopPlaylistDownloads.recordOf(id)?.toCollection()
            // A queued action that finished resolving after another play must not take over.
            if (liveQueue != previousQueue) return@launch
            if (collection == null || collection.songs.isEmpty()) {
                DesktopPlayerHost.showMessage("Could not play ${item.title}")
            } else {
                playSpotifyOrYoutubeSongs(collection.songs, source = collectionSource(collection))
            }
        }
    }

    fun openMenu(song: Song) = pageMenu(song)

    /** What the phone records for a search hit: the thing picked, not the words typed to find it. */
    fun recordSongSearch(song: Song) = DesktopSearchHistory.record(
        SearchHistoryEntity(
            id = song.videoId,
            title = song.title,
            subtitle = song.artist,
            artworkUrl = song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ),
    )

    fun recordBrowseSearch(item: BrowseItem) = DesktopSearchHistory.record(
        SearchHistoryEntity(
            id = item.browseId,
            title = item.title,
            subtitle = item.subtitle,
            artworkUrl = item.thumbnailUrl,
            entityType = when (item.type) {
                BrowseType.ALBUM -> EntityType.ALBUM
                BrowseType.ARTIST -> EntityType.ARTIST
                BrowseType.PLAYLIST -> EntityType.PLAYLIST
                else -> EntityType.TRACK
            },
        ),
    )

    /** Typing, from the page's field or the sidebar's: the typeahead follows, and an empty field goes back to recents. */
    fun editQuery(text: String) {
        searchJob?.cancel()
        searchSession.edit(text)
        searchSuggestions = emptyList()
        searchTypeahead = emptyList()
    }

    fun search() {
        val typedHit = searchTypeahead.firstNotNullOfOrNull { row ->
            when (row) {
                is SearchResult.TopTrack -> row.song
                is SearchResult.Track -> row.song
                else -> null
            }
        }
        val request = searchSession.submit() ?: return
        if (searchingAddons) {
            addonSearchJob?.cancel()
            DesktopAddonSearch.record(request.query)
            addonSearchState = UiState.Loading
            searchSuggestions = emptyList()
            searchTypeahead = emptyList()
            searchFocusRequested = false
            searchScrollReset++
            addonSearchJob = scope.launch {
                DesktopAddonSearch.searchAll(sourceConfigs, request.query).fold(
                    onSuccess = { addonSearchState = UiState.Success(it) },
                    onFailure = { addonSearchState = UiState.Error(it.message ?: "Addon search failed") },
                )
            }
            return
        }
        typedHit?.let(::recordSongSearch)
        searchJob?.cancel()
        overlays.settingsPage = null
        selectedMoodGenre = null
        openedArtist = null
        openedCollection = null
        destination = DesktopDestination.SEARCH
        searchSuggestions = emptyList()
        searchTypeahead = emptyList()
        searchFocusRequested = false
        searchScrollReset++
        searchJob = scope.launch {
            try {
                restoreAccount.await()
                if (request.filter.requiresAuth && !youtubeSignedIn) {
                    searchSession.fail(
                        request,
                        DesktopStrings["d_sign_in_to_search_library", "Sign in to YouTube Music to search your library."],
                    )
                    return@launch
                }
                val result = DesktopMusicSources.search(request.query, request.filter)
                currentCoroutineContext().ensureActive()
                result.fold(
                    onSuccess = { rows ->
                        if (searchSession.complete(request, rows)) {
                            if (typedHit == null) rows.firstNotNullOfOrNull { row ->
                                when (row) {
                                    is SearchResult.TopTrack -> row.song
                                    is SearchResult.Track -> row.song
                                    else -> null
                                }
                            }?.let(::recordSongSearch)
                        }
                    },
                    onFailure = { searchSession.fail(request, it.message ?: "Search failed") },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                searchSession.fail(request, failure.message ?: "Search failed")
            }
        }
    }

    /** The typeahead, one request behind the keystrokes rather than one per. */
    LaunchedEffect(query, searchTyping, searchRequestGeneration) {
        if (!searchTyping || query.isBlank()) {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        val requestedQuery = query
        val requestedGeneration = searchRequestGeneration
        delay(SUGGESTION_DEBOUNCE_MS)
        if (!searchTyping || query != requestedQuery) return@LaunchedEffect
        restoreAccount.await()
        val response = DesktopSearchClient.searchSuggestions(requestedQuery)
        currentCoroutineContext().ensureActive()
        response
            .onSuccess { if (searchTyping && query == requestedQuery && searchRequestGeneration == requestedGeneration) searchSuggestions = it }
            .onFailure { if (searchTyping && query == requestedQuery && searchRequestGeneration == requestedGeneration) searchSuggestions = emptyList() }
    }

    // Its own pass, on its own delay: a search costs far more than a completion, so it waits for a
    // longer pause in the typing rather than riding the same one.
    LaunchedEffect(query, searchTyping, searchRequestGeneration) {
        if (!searchTyping || query.isBlank()) {
            searchTypeahead = emptyList()
            return@LaunchedEffect
        }
        val requestedQuery = query
        val requestedGeneration = searchRequestGeneration
        delay(TYPEAHEAD_MEDIA_DEBOUNCE_MS)
        if (!searchTyping || query != requestedQuery) return@LaunchedEffect
        restoreAccount.await()
        val response = DesktopSearchClient.searchTypeahead(requestedQuery)
        currentCoroutineContext().ensureActive()
        response
            .onSuccess { if (searchTyping && query == requestedQuery && searchRequestGeneration == requestedGeneration) searchTypeahead = it.take(TYPEAHEAD_MEDIA_LIMIT) }
            .onFailure { if (searchTyping && query == requestedQuery && searchRequestGeneration == requestedGeneration) searchTypeahead = emptyList() }
    }

    fun runSearch(term: String) {
        editQuery(term)
        search()
    }

    fun releaseShortcutTextFocus() {
        focusManager.clearFocus()
        shortcutEditorFocused = false
        runCatching { shortcutRootFocusRequester.requestFocus() }
    }

    fun openQuickSearch() {
        if (overlays.quickSearch) return
        searchFocusRequested = false
        releaseShortcutTextFocus()
        quickSearchState.reset()
        quickSearchRestorePending = false
        overlays.quickSearch = true
    }

    fun dismissQuickSearch() {
        if (!overlays.quickSearch) return
        overlays.quickSearch = false
        quickSearchState.reset()
        quickSearchRestorePending = true
    }

    fun selectQuickSearchResult(result: SearchResult, keepOpen: Boolean) {
        if (!overlays.quickSearch || !quickSearchState.canPlay(result)) return
        when (result) {
            is SearchResult.Track, is SearchResult.TopTrack -> {
                val song = when (result) {
                    is SearchResult.Track -> result.song
                    is SearchResult.TopTrack -> result.song
                    else -> return
                }
                if (partyTrackChangeBlocked()) {
                    quickSearchState.playbackError("Only the party host can change playback")
                    return
                }
                recordSongSearch(song)
                playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
            }
            is SearchResult.Browse -> {
                recordBrowseSearch(result.item)
                openBrowseItem(result.item)
            }
        }
        if (!keepOpen) dismissQuickSearch()
    }

    fun openQuickSearchInFullSearch(term: String) {
        val requested = term.trim()
        if (requested.isBlank() || !overlays.quickSearch) return
        // Close the palette first, then reuse the regular Search session and its existing request.
        dismissQuickSearch()
        searchFilter = SearchFilter.ALL
        runSearch(requested)
    }

    fun selectDestination(next: DesktopDestination) {
        val page = if (next == DesktopDestination.EXPLORE) DesktopDestination.SEARCH else next
        val alreadyOnSearch = destination == DesktopDestination.SEARCH && selectedMoodGenre == null &&
            openedArtist == null && openedCollection == null && openedBrowse == null && overlays.settingsPage == null
        if (page != DesktopDestination.SEARCH) releaseShortcutTextFocus()
        if (page.isLibrarySectionDestination() && libraryStale) {
            libraryStale = false
            reloadLibrary()
        }
        openedArtist = null
        openedCollection = null
        openedBrowse = null
        overlays.replay = false
        overlays.settingsPage = null
        selectedMoodGenre = null
        libraryShowAll = null
        if (page == DesktopDestination.SEARCH) {
            if (!alreadyOnSearch) {
                searchJob?.cancel()
                searchSession.reset()
                searchSuggestions = emptyList()
                searchTypeahead = emptyList()
            }
            searchFocusRequested = true
        }
        if (page != destination) {
            DesktopImageLoader.trimMemory()
        }
        destination = page
    }

    // Settings' search and scroll outlive a visit to one of its pages, and start over each time
    // Settings itself is opened.
    var settingsSession by remember { mutableStateOf(0) }
    var settingsQuery by remember(settingsSession) { mutableStateOf("") }
    val settingsScroll = remember(settingsSession) { DesktopSettingsScroll() }
    val settingsPageState = key(settingsSession) { rememberSaveableStateHolder() }

    /** Settings in place of the page — from the sidebar, the account switcher or the tray. */
    fun openSettings() {
        releaseShortcutTextFocus()
        overlays.nowPlaying = false
        if (overlays.settingsPage == null) settingsSession++
        overlays.settingsPage = DesktopSettingsPage.MAIN
    }

    fun openSettingsPage(page: DesktopSettingsPage) {
        // A focused search field disappears when a result opens a page. Return focus to the
        // shortcut host before that happens so Back and keyboard traversal work immediately.
        releaseShortcutTextFocus()
        if (overlays.openSettingsPage(page, DesktopWindowMode::exit)) settingsSession++
    }
    // A tray Settings request remounts the main Window first, then opens a fresh settings page.
    val openSettingsRequest by DesktopWindowVisibility.settingsRequest.collectAsState()
    LaunchedEffect(openSettingsRequest) {
        if (openSettingsRequest != 0L) openSettings()
    }

    /** Folder shortcuts match the default sidebar order; Spotify uses its brand icon. */
    val libraryLinks = remember {
        listOf(
            LibraryLink(
                item = ShelfItem(
                    title = "History",
                    subtitle = "Recently played tracks",
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_HISTORY_ID,
                ),
                icon = BitChordIcons.Clock,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["downloads", "Downloads"],
                    subtitle = DesktopStrings["downloaded_songs", "Downloaded songs"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_DOWNLOADS_ID,
                ),
                icon = DesktopIcons.Actions.Download,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["local_music", "Local Music"],
                    subtitle = DesktopStrings["d_audio_files_on_this_computer", "Audio files on this computer"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_MUSIC_ID,
                ),
                icon = DesktopIcons.Settings.Folder,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = "Spotify",
                    subtitle = "Playlists and Liked Songs · plays via YouTube Music",
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = SPOTIFY_LIBRARY_ID,
                ),
                icon = BitChordIcons.Library,
                logo = SharedUiRes.drawable.spotify_logo,
            ),
        )
    }

    /**
     * The Library's "On device" shelf: the playlists kept on this computer rather than on the
     * account — the desktop's counterpart of the phone's downloaded releases, and like them
     * reachable from nowhere else.
     */
    val libraryDeviceItems = remember(playlists) {
        playlists.map { playlist ->
            ShelfItem(
                title = playlist.title,
                subtitle = "Playlist • ${playlist.songs.size} songs",
                thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                videoId = null,
                browseId = LOCAL_PLAYLIST_PREFIX + playlist.id,
            )
        }
    }

    /** A Library card: a folder is a page of this app's, a local playlist is opened from here. */
    fun openLibraryItem(item: ShelfItem) {
        val browseId = item.browseId.orEmpty()
        when {
            browseId == SPOTIFY_LIBRARY_ID -> selectDestination(DesktopDestination.SPOTIFY)
            browseId == LOCAL_HISTORY_ID -> selectDestination(DesktopDestination.HISTORY)
            browseId == LOCAL_DOWNLOADS_ID -> selectDestination(DesktopDestination.DOWNLOADS)
            browseId == LOCAL_MUSIC_ID -> selectDestination(DesktopDestination.LOCAL_MUSIC)
            browseId.startsWith(LOCAL_PLAYLIST_PREFIX) ->
                playlists.firstOrNull { it.id == browseId.removePrefix(LOCAL_PLAYLIST_PREFIX) }?.let(::openPlaylist)
            else -> openShelfItem(item)
        }
    }

    /**
     * Adds shelves to the page as they arrive, skipping any heading already on it and any shelf
     * that repeats one's releases — the phone's `publishHomeShelves`. Recently Played is
     * [prepend]ed and replaces any stale copy the core feed carried.
     */
    fun publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
        val existing = (homeState as? UiState.Success)?.data.orEmpty()
        if (prepend) {
            val replacing = shelves.map { it.title.lowercase() }.toSet()
            homeSeenTitles.addAll(replacing)
            homeState = UiState.Success(shelves + existing.filterNot { it.title.lowercase() in replacing })
            if (!homeRenderedLogged) {
                homeRenderedLogged = true
                DesktopStartupDiagnostics.record(DesktopStartupDiagnostics.Milestone.HOME_FEED_RENDERED)
            }
            return
        }
        val added = shelves.withoutRepeatsOf(existing)
            .filter { it.items.isNotEmpty() && homeSeenTitles.add(it.title.lowercase()) }
        if (added.isNotEmpty()) {
            homeState = UiState.Success(existing + added)
            if (!homeRenderedLogged) {
                homeRenderedLogged = true
                DesktopStartupDiagnostics.record(DesktopStartupDiagnostics.Milestone.HOME_FEED_RENDERED)
            }
        }
    }

    /**
     * The phone's Home: the core feed, the account's own Recently Played at its head, and the
     * supplementary browse feeds, all asked for at once and laid down as each lands. Signed out
     * there is no Recently Played to ask for, which is also how the phone has it.
     */
    fun openTopPick(pick: TopPick, label: String) {
        if (pick.kind == TopPickKind.LATEST_RELEASE && pick.browseId != null) {
            openShelfItem(ShelfItem(pick.title, pick.subtitle, pick.images.firstOrNull(), videoId = null, browseId = pick.browseId), label)
        } else {
            stationJob?.cancel()
            stationJob = scope.launch {
                TopPicks.queue(pick).fold(
                    onSuccess = { songs ->
                        currentCoroutineContext().ensureActive()
                        if (songs.isNotEmpty()) playSongs(songs, source = DesktopQueueSource(label, PlaybackSourceType.HOME))
                        else DesktopPlayerHost.showMessage("Could not load this station")
                    },
                    onFailure = { DesktopPlayerHost.showMessage("Could not load this station") },
                )
            }
        }
    }

    LaunchedEffect(activeAccountId, activeProfileId, sessionRevision) {
        stationJob?.cancel()
        topPicks = null
        topPicksCacheFresh = false
    }
    LaunchedEffect(activeAccountId, activeProfileId, sessionRevision, topPicksReadyGeneration, DesktopContentPreferences.hideTopPicks) {
        if (topPicksReadyGeneration == 0) return@LaunchedEffect
        val shelves = (homeState as? UiState.Success)?.data ?: return@LaunchedEffect
        val identity = selectedHomeIdentity()
        if (homeFromCache || DesktopContentPreferences.hideTopPicks || homeIdentity != identity) {
            return@LaunchedEffect
        }
        if (topPicksCacheFresh && !topPicks.isNullOrEmpty()) return@LaunchedEffect
        val showSkeleton = topPicks.isNullOrEmpty()
        if (showSkeleton) topPicksLoading = true
        try {
            val topPicksCache = withContext(Dispatchers.IO) {
                DesktopTopPicksCache(DesktopMediaCache.directory.resolve("top-picks-v1.json"))
            }
            val memory = withContext(Dispatchers.IO) { topPicksCache.readMemory(identity) }
            val topPicksSummary = withContext(Dispatchers.IO) {
                DesktopListeningStats.summary(DesktopReplayPeriod.ALL_TIME)
            }
            val localTaste = TopPicks.LocalTaste(
                artists = topPicksSummary.artists.mapNotNull { entry ->
                    val id = entry.browseId?.takeIf { it.startsWith("UC") } ?: return@mapNotNull null
                    ArtistRef(name = entry.title, browseId = id)
                },
                songs = topPicksSummary.songs.map { it.song }.ifEmpty { history },
                genres = topPicksSummary.genres.map { it.title },
                artistPlays = topPicksSummary.artists.mapNotNull { entry ->
                    val id = entry.browseId?.takeIf { it.startsWith("UC") } ?: return@mapNotNull null
                    id to entry.plays
                }.toMap(),
            )
            val built = TopPicks.build(
                homeShelves = shelves,
                local = localTaste,
                affinity = memory.affinity,
                recent = memory.recent,
            )
            topPicks = built.picks
            topPicksCacheFresh = true
            if (built.picks.isNotEmpty() || built.affinity.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    topPicksCache.write(
                        identity = identity,
                        picks = built.picks,
                        affinity = built.affinity,
                        recent = built.recent,
                    )
                }
            }
        } finally {
            if (showSkeleton) topPicksLoading = false
        }
    }

    /** Release the complete Home feed when evicted under memory pressure. */
    fun discardHome() {
        if (homeEvicted) return
        homeJob?.cancel()
        homeJob = null
        homeGeneration++ // Late network responses from a departed Home may never refill it.
        homeState = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        homeLoadingMore = false
        homeRecentsLoading = false
        topPicks = null
        topPicksLoading = false
        topPicksCacheFresh = false
        homeIdentity = null
        homeFromCache = false
        homeRenderedLogged = false
        homeEvicted = true
        homeVisit++ // Dispose the previous LazyListState and its scroll position.
    }

    fun loadHome() {
        val generation = ++homeGeneration
        homeJob?.cancel()
        val identity = selectedHomeIdentity()
        if (homeIdentity != identity) {
            topPicks = null
            topPicksCacheFresh = false
        }
        homeIdentity = identity
        homeFromCache = false
        homeContinuation = null
        homeSeenTitles.clear()
        homeLoadingMore = false
        homeRecentsLoading = false
        homeRenderedLogged = false
        if (!youtubeSourceEnabled) {
            homeState = UiState.Error("YouTube Music is disabled")
            return
        }
        val chipParams = selectedHomeChip?.params
        homeState = UiState.Loading
        homeJob = scope.launch {
            startup.awaitInteractive()
            val cache = withContext(Dispatchers.IO) {
                DesktopHomeCache(DesktopMediaCache.directory.resolve("home-v1.json"))
            }
            val topPicksCache = withContext(Dispatchers.IO) {
                DesktopTopPicksCache(DesktopMediaCache.directory.resolve("top-picks-v1.json"))
            }
            val cached = if (chipParams == null) withContext(Dispatchers.IO) { cache.read(identity) } else emptyList()
            val cachedTopPicks = if (chipParams == null) withContext(Dispatchers.IO) { topPicksCache.read(identity) } else null
            fun current() = generation == homeGeneration && identity == selectedHomeIdentity()
            if (!current()) return@launch
            if (chipParams == null && cachedTopPicks != null && !DesktopContentPreferences.hideTopPicks && topPicks.isNullOrEmpty() && cachedTopPicks.picks.isNotEmpty()) {
                topPicks = cachedTopPicks.picks
                topPicksCacheFresh = cachedTopPicks.fresh
            }
            if (cached.isNotEmpty()) {
                homeFromCache = true
                homeState = UiState.Success(cached)
            }
            restoreAccount.await()
            if (!current()) return@launch
            val session = DesktopYouTubeAuth.session
            val selectedProfile = accounts.firstOrNull { it.accountId == identity.accountId }
                ?.profiles?.firstOrNull { it.profileId == identity.profileId }
            // Keep the selected account's offline page if its credentials cannot be renewed.
            if (chipParams == null && session == null && identity.accountId != null && cached.isNotEmpty()) return@launch
            DesktopStartupDiagnostics.once(DesktopStartupDiagnostics.Milestone.HOME_FEED_REQUESTED)
            var primaryPending = true
            val pendingShelves = mutableListOf<Pair<List<HomeShelf>, Boolean>>()
            fun publishFresh(shelves: List<HomeShelf>, mainPage: Boolean = false, prepend: Boolean = false) {
                if (!current() || session != DesktopYouTubeAuth.session || shelves.none { it.items.isNotEmpty() }) return
                if (!mainPage && homeFromCache && primaryPending) {
                    pendingShelves += shelves to prepend
                    return
                }
                if (mainPage && homeFromCache) {
                    homeFromCache = false
                    homeState = UiState.Loading
                    homeSeenTitles.clear()
                }
                publishHomeShelves(shelves, prepend)
            }
            fun finishPrimary() {
                primaryPending = false
                pendingShelves.forEach { (shelves, prepend) -> publishFresh(shelves, prepend = prepend) }
                pendingShelves.clear()
                if (current() && homeState is UiState.Success && !homeFromCache && chipParams == null) {
                    topPicksReadyGeneration++
                }
            }
            homeRecentsLoading = chipParams == null && session != null
            var mainFeedError: String? = null
            coroutineScope {
                launch {
                    val result = withTimeoutOrNull(HOME_REQUEST_TIMEOUT_MS) { DesktopSearchClient.home(chipParams) }
                    if (!current() || session != DesktopYouTubeAuth.session) return@launch
                    val feed = result?.getOrNull()
                    if (feed != null) {
                        homeContinuation = feed.continuation
                        if (chipParams == null && feed.chips.isNotEmpty()) {
                            homeChips = feed.chips
                        }
                        if (chipParams != null && feed.shelves.isEmpty()) {
                            homeState = UiState.Success(emptyList())
                        } else {
                            publishFresh(feed.shelves, mainPage = true)
                        }
                    } else {
                        mainFeedError = result?.exceptionOrNull()?.message ?: "Home request timed out"
                    }
                    finishPrimary()
                    if (feed != null && chipParams == null && identity.matchesSession(session, selectedProfile)) {
                        withContext(Dispatchers.IO) { cache.write(identity, feed.shelves) }
                    }
                }
                if (chipParams == null && session != null) {
                    launch {
                        val shelf = withTimeoutOrNull(HOME_REQUEST_TIMEOUT_MS) {
                            YtMusicRepository.homeRecentlyPlayed().getOrNull()
                        }
                        if (!current()) return@launch
                        homeRecentsLoading = false
                        shelf?.let { publishFresh(listOf(it), prepend = true) }
                    }
                }
                if (chipParams == null) {
                    DesktopSearchClient.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
                        launch {
                            val shelves = withTimeoutOrNull(HOME_REQUEST_TIMEOUT_MS) {
                                DesktopSearchClient.homeSupplement(browseId).getOrNull()
                            }
                            shelves?.let { publishFresh(it) }
                        }
                    }
                }
            }
            if (current() && session == DesktopYouTubeAuth.session && homeState is UiState.Loading) {
                homeState = UiState.Error(mainFeedError ?: "No Home recommendations are available yet")
            }
        }
    }

    /** The next page of the core feed, as the list nears its end; a no-op once it has run dry. */
    fun loadMoreHome() {
        val token = homeContinuation ?: return
        if (homeLoadingMore || homeState !is UiState.Success) return
        val generation = homeGeneration
        homeLoadingMore = true
        scope.launch {
            DesktopSearchClient.moreHome(token).fold(
                onSuccess = { feed ->
                    if (generation != homeGeneration) return@fold
                    val before = homeSeenTitles.size
                    publishHomeShelves(feed.shelves)
                    // A page with nothing new is the feed looping back on itself, not running dry.
                    homeContinuation = feed.continuation.takeIf { homeSeenTitles.size > before }
                },
                onFailure = { if (generation == homeGeneration) homeContinuation = null },
            )
            if (generation == homeGeneration) homeLoadingMore = false
        }
    }

    // Preferences update the process-owned tray, which remains alive while this Window is gone.
    SideEffect { DesktopWindowVisibility.configureTray(trayIconEnabled, closeToTray) }

    LaunchedEffect(Unit) {
        startup.awaitInteractive()
        DesktopHorizontalScroll.install()
        playbackService.awaitRestored()
        if (localLibrary.await() == null) return@LaunchedEffect
        val beforeVerification = downloads
        if (beforeVerification.isNotEmpty()) {
            delay(3_000L)
            val started = System.nanoTime()
            val onDisk = withContext(Dispatchers.IO) { DesktopDownloadManager.verified(beforeVerification) }
            val validIds = onDisk.mapTo(HashSet(), Song::videoId)
            val missing = beforeVerification.filterNot { it.videoId in validIds }.associateBy(Song::videoId)
            val current = downloads
            // A download finished during verification can replace a previously missing record.
            val verified = current.filterNot { song -> missing[song.videoId] === song }
            if (verified.size != current.size) {
                downloads = verified
                persistence.saveDownloads(verified)
            }
            DesktopStartupDiagnostics.record(
                DesktopStartupDiagnostics.Milestone.DOWNLOAD_VERIFY,
                durationNanos = System.nanoTime() - started,
            )
        }
    }

    // Compose already unmounts HomeScreen (and its Canvas/motion decoders) when
    // navigating to another tab or detail page. Keep the lightweight feed data and
    // scroll state across normal tab switches so returning Home is instant; only
    // evict inactive pages under real RSS pressure via DesktopPageMemoryPolicy.
    val homeVisible = isHomeFeedVisible(
        destination = destination,
        nestedPageOpen = openedArtist != null || openedCollection != null ||
            openedBrowse != null || selectedMoodGenre != null,
        settingsOpen = overlays.settingsPage != null,
        replayOpen = overlays.replay,
        moodGridOpen = showMoodGrid,
        nowPlayingOpen = overlays.nowPlaying,
    )
    LaunchedEffect(homeVisible, selectedHomeIdentity, sessionRevision, youtubeSourceEnabled) {
        if (!homeVisible) return@LaunchedEffect
        val needsLoad = homeEvicted ||
            homeState !is UiState.Success ||
            homeIdentity != selectedHomeIdentity ||
            homeLoadedSession != sessionRevision ||
            homeLoadedYoutubeEnabled != youtubeSourceEnabled
        if (needsLoad) {
            homeEvicted = false
            homeLoadedSession = sessionRevision
            homeLoadedYoutubeEnabled = youtubeSourceEnabled
            loadHome()
        }
    }

    // The mark on a downloaded row, for the shared pages.
    LaunchedEffect(downloads) {
        DesktopAppUiHost.downloaded.value = downloads.mapTo(HashSet(), Song::videoId)
    }

    // What reached disk goes into the library's own record, which is what the Downloads page and
    // every row's tick read from. The same song hydrates every playlist record holding it, so the
    // snapshot itself can play offline without asking the library.
    LaunchedEffect(Unit) {
        DesktopDownloadQueue.finished.collect { saved ->
            if (localLibrary.await() == null) return@collect
            downloads = (listOf(saved) + downloads.filterNot { it.videoId == saved.videoId }).take(2000)
            persistence.saveDownloads(downloads)
            DesktopPlaylistDownloads.hydrate(saved)
            scope.launch(Dispatchers.IO) {
                // Static artwork is always saved for every download, even when animated art is off.
                DesktopOfflineArtwork.prefetch(saved.thumbnailUrl)
                if (downloadLyricsWithSongs) DesktopDownloadAssets.downloadLyrics(saved)
                if (downloadAnimatedSongArt) DesktopDownloadAssets.downloadAnimatedArt(saved)
            }
        }
    }

    // Lazy Local Music scanning: triggered when navigating to Local Music or when settings/folders change
    LaunchedEffect(destination, localMusicRevision) {
        val needsScan = !localMusicLoaded && destination == DesktopDestination.LOCAL_MUSIC ||
            (localMusicRevision > lastScannedLocalRevision && (destination == DesktopDestination.LOCAL_MUSIC || localMusicLoaded))
        if (needsScan) {
            lastScannedLocalRevision = localMusicRevision
            localScanJob?.cancel()
            localScanJob = scope.launch {
                localMusicLoading = true
                val scanned = withContext(Dispatchers.IO) { DesktopLocalMusic.scan() }
                localSongs = scanned
                localMusicLoaded = true
                localMusicLoading = false
                DesktopStartupDiagnostics.record(
                    DesktopStartupDiagnostics.Milestone.LOCAL_MUSIC_SCAN,
                    "${scanned.size} songs",
                )
                DesktopLocalMusicWatcher.restart()
                DesktopStartupDiagnostics.record(DesktopStartupDiagnostics.Milestone.LOCAL_MUSIC_WATCHER)
            }
        }
    }

    // Watcher change listener: updates localSongs when filesystem edits occur
    LaunchedEffect(Unit) {
        DesktopLocalMusicWatcher.changes.collect {
            if (localMusicLoaded) {
                val scanned = withContext(Dispatchers.IO) { DesktopLocalMusic.scan() }
                localSongs = scanned
            }
        }
    }

    suspend fun loadExplore() {
        if (!youtubeSourceEnabled) {
            exploreState = UiState.Error("YouTube Music is disabled")
            return
        }
        exploreState = UiState.Loading
        DesktopSearchClient.moodAndGenres().fold(
            onSuccess = { sections ->
                exploreState = if (sections.isEmpty()) {
                    UiState.Error("Nothing to explore right now")
                } else {
                    UiState.Success(sections)
                }
            },
            onFailure = { exploreState = UiState.Error(it.message ?: "Could not load Explore") },
        )
    }

    LaunchedEffect(destination, exploreReloads, searchCommitted) {
        val showingBrowseLanding = destination == DesktopDestination.SEARCH && !searchCommitted
        if ((destination == DesktopDestination.EXPLORE || showingBrowseLanding) &&
            (exploreState is UiState.Loading || exploreReloads > 0)
        ) {
            loadExplore()
        }
    }

    suspend fun loadNew() {
        if (!youtubeSourceEnabled) {
            newState = UiState.Error("YouTube Music is disabled")
            return
        }
        newState = UiState.Loading
        // Explore is the country-aware New page feed: its Trending shelf links to
        // YouTube Music's own regional chart playlist instead of a guessed playlist.
        DesktopSearchClient.homeSupplement("FEmusic_explore").fold(
            onSuccess = { feed ->
                val shelves = feed.filter { shelf ->
                    shelf.items.isNotEmpty() &&
                        (DesktopContentPreferences.showPodcasts || (
                            !shelf.title.contains("episode", ignoreCase = true) &&
                                !shelf.title.contains("podcast", ignoreCase = true)
                            ))
                }
                newState = if (shelves.isNotEmpty()) UiState.Success(shelves)
                else UiState.Error("Nothing new to show right now")
            },
            onFailure = { failure ->
                newState = UiState.Error(failure.message ?: "Could not load new music")
            },
        )
    }

    LaunchedEffect(destination, newReloads) {
        if (destination == DesktopDestination.NEW &&
            (newState is UiState.Loading || newReloads > 0)
        ) {
            loadNew()
        }
    }

    // Page composables are disposed on navigation. Under pressure, also trim native
    // image caches even when only one page was visited, but never every five seconds.
    // Home itself is discarded separately on every departure, regardless of RSS.
    LaunchedEffect(Unit) {
        var lastActiveTrimNanos = System.nanoTime()
        var lastIdleRuntimeTrimNanos = System.nanoTime()
        while (isActive) {
            delay(5_000L)
            val now = System.nanoTime()
            val rss = withContext(Dispatchers.IO) { DesktopPageMemoryPolicy.processResidentBytes() }
            if (rss == null || rss < DesktopPageMemoryPolicy.TRIM_THRESHOLD_BYTES) {
                if (now - lastIdleRuntimeTrimNanos >= 60L * 1_000_000_000L) {
                    withContext(Dispatchers.IO) { DesktopPageMemoryPolicy.trimIdleRuntimes() }
                    lastIdleRuntimeTrimNanos = now
                }
                continue
            }
            val evict = DesktopPageMemoryPolicy.oldestEvictable(recentPageUsage, destination)
            if (evict == null) {
                if (DesktopPageMemoryPolicy.shouldTrimActivePage(rss, now - lastActiveTrimNanos)) {
                    withContext(Dispatchers.IO) { DesktopPageMemoryPolicy.trimNativeHeapOnly(rss) }
                    lastActiveTrimNanos = now
                    lastIdleRuntimeTrimNanos = now
                    DesktopTrackLog.log("memory: trimmed native heap on the active page at ${rss / 1_048_576L} MiB RSS")
                }
                continue
            }
            when (evict) {
                DesktopDestination.LISTEN_NOW -> discardHome()
                DesktopDestination.NEW -> newState = UiState.Loading
                DesktopDestination.SEARCH, DesktopDestination.EXPLORE -> {
                    searchJob?.cancel()
                    searchJob = null
                    searchSession.reset()
                    searchSuggestions = emptyList()
                    searchTypeahead = emptyList()
                    exploreState = UiState.Loading
                    moodGenreShelves = UiState.Loading
                }
                else -> Unit
            }
            recentPageUsage.remove(evict)
            withContext(Dispatchers.IO) {
                DesktopPageMemoryPolicy.trimNativeHeapOnly(rss)
            }
            DesktopTrackLog.log("memory: evicted inactive page ${evict.id} at ${rss / 1_048_576L} MiB RSS")
        }
    }

    // Category buttons carry no artwork of their own, so a few are resolved at a time from the
    // shelves they open.
    LaunchedEffect(exploreState) {
        val sections = (exploreState as? UiState.Success)?.data ?: return@LaunchedEffect
        if (sections.all { section -> section.items.all { it.thumbnailUrl != null } }) return@LaunchedEffect
        val limiter = Semaphore(4)
        coroutineScope {
            sections.flatMap(MoodGenreSection::items)
                .filter { it.thumbnailUrl == null }
                .forEach { item ->
                    launch {
                        val artwork = limiter.withPermit {
                            DesktopSearchClient.moodGenreArtwork(item.browseId, item.params).getOrNull()
                        } ?: return@launch
                        val current = (exploreState as? UiState.Success)?.data ?: return@launch
                        exploreState = UiState.Success(
                            current.map { section ->
                                section.copy(
                                    items = section.items.map { entry ->
                                        if (entry.browseId == item.browseId && entry.params == item.params) {
                                            entry.copy(thumbnailUrl = artwork)
                                        } else {
                                            entry
                                        }
                                    },
                                )
                            },
                        )
                    }
                }
        }
    }

    /** The next page of the open collection, appended in place. */
    fun loadMoreCollectionSongs() {
        val collection = openedCollection ?: return
        val token = collection.continuation ?: return
        if (collectionLoadingMore) return
        collectionLoadingMore = true
        scope.launch {
            DesktopSearchClient.moreCollectionSongs(token, collection.songs.firstOrNull()?.artist)
                .onSuccess { (songs, next) ->
                    val current = openedCollection
                    if (current != null && current.browseId == collection.browseId) {
                        openedCollection = current.copy(
                            songs = (current.songs + songs).distinctBy(Song::videoId),
                            continuation = next,
                        )
                    }
                }
                .onFailure {
                    DesktopTrackLog.log("collection: no more rows for ${collection.browseId}: ${it.message}")
                    val current = openedCollection
                    if (current != null && current.browseId == collection.browseId) {
                        // Dropped rather than retried on scroll for ever: the trailing row is what
                        // asks, and leaving the token in place would have it ask again on every
                        // frame.
                        openedCollection = current.copy(continuation = null)
                    }
                }
            collectionLoadingMore = false
        }
    }

    fun renameOpenPlaylist(title: String) {
        val collection = openedCollection ?: return
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.renamePlaylist(collection.playlistId, title)
                .onSuccess {
                    // Renamed in place as well as re-fetched: the page that ordered it is still on
                    // screen showing the old name, and the library reload behind it takes a moment.
                    openedCollection = openedCollection
                        ?.takeIf { it.browseId == collection.browseId }
                        ?.copy(title = title)
                        ?: openedCollection
                    editPlaylistShelf { items ->
                        items.map { if (it.browseId == collection.browseId) it.copy(title = title) else it }
                    }
                    closePlaylistDialogs()
                    libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not rename the playlist"
                }
        }
    }

    fun deleteOpenPlaylist() {
        val collection = openedCollection ?: return
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.deletePlaylist(collection.playlistId)
                .onSuccess {
                    closePlaylistDialogs()
                    // Its page is the one open, and a deleted playlist has nothing left to show.
                    if (openedCollection?.browseId == collection.browseId) openedCollection = null
                    editPlaylistShelf { items -> items.filterNot { it.browseId == collection.browseId } }
                    libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not delete the playlist"
                }
        }
    }

    /** Takes one row back out of the playlist it is being read in. */
    fun removeFromOpenPlaylist(song: Song) {
        val collection = openedCollection ?: return
        val setVideoId = song.setVideoId ?: return
        scope.launch {
            DesktopSearchClient.removeFromPlaylist(
                collection.playlistId,
                listOf(setVideoId to song.videoId),
            ).onSuccess {
                val current = openedCollection
                if (current != null && current.browseId == collection.browseId) {
                    openedCollection = current.copy(
                        songs = current.songs.filterNot { it.setVideoId == setVideoId },
                    )
                }
            }.onFailure {
                DesktopTrackLog.log("playlist: could not remove ${song.videoId}: ${it.message}")
            }
        }
    }

    /**
     * Startup loads only the Playlists shelf so the sidebar populates quickly without firing all
     * 7 paginated library feeds + unbounded liked sync while Home is rendering. The full library
     * loads immediately when Library or the playlist picker opens, or after an idle delay.
     */
    var fullLibraryLoadedKey by remember { mutableStateOf<String?>(null) }
    var fullLibrarySessionRevision by remember { mutableStateOf(-1) }
    LaunchedEffect(activeAccountId, activeProfileId, sessionRevision, destination.isLibrarySectionDestination(), overlays.playlistDialog) {
        startup.awaitInteractive()
        restoreAccount.await()
        youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
        if (!DesktopYouTubeAuth.isSignedIn) {
            libraryState = UiState.Success(LibraryPage(emptyList(), emptyList(), emptyList()))
            loadedAccountId = null
            loadedProfileId = null
            fullLibraryLoadedKey = null
            return@LaunchedEffect
        }
        val accountKey = "$activeAccountId/$activeProfileId"
        val accountChanged = loadedAccountId != activeAccountId || loadedProfileId != activeProfileId
        val fullLibraryLoaded = fullLibraryLoadedKey == accountKey && fullLibrarySessionRevision == sessionRevision
        val libraryVisible = destination.isLibrarySectionDestination()
        val needsShelf = DesktopLibraryLoadPolicy.shouldFetch(
            accountChanged = accountChanged,
            hasLoadedLibrary = libraryState is UiState.Success,
            playlistDialogOpen = overlays.playlistDialog,
            libraryVisible = libraryVisible,
        )
        val needsFullNow = DesktopLibraryLoadPolicy.shouldFetchFullLibrary(
            accountChanged = accountChanged || !fullLibraryLoaded,
            hasLoadedFullLibrary = fullLibraryLoaded,
            playlistDialogOpen = overlays.playlistDialog,
            libraryVisible = libraryVisible,
        )
        if (!needsShelf && !needsFullNow && fullLibraryLoaded) return@LaunchedEffect

        if (!needsFullNow) {
            if (needsShelf) {
                DesktopSearchClient.playlistsShelf().onSuccess { items ->
                    if (fullLibraryLoadedKey != accountKey || fullLibrarySessionRevision != sessionRevision) {
                        val shelves = if (items.isNotEmpty()) listOf(HomeShelf(PLAYLISTS_SHELF, items)) else emptyList()
                        libraryState = UiState.Success(LibraryPage(emptyList(), emptyList(), shelves))
                        loadedAccountId = activeAccountId
                        loadedProfileId = activeProfileId
                        DesktopStartupDiagnostics.record(DesktopStartupDiagnostics.Milestone.LIBRARY_LOADED)
                    } else {
                        editPlaylistShelf { items }
                    }
                }
            }
            if (fullLibraryLoaded) return@LaunchedEffect
            delay(15_000L)
        } else if (accountChanged || (libraryVisible && !fullLibraryLoaded) || libraryState !is UiState.Success) {
            libraryState = UiState.Loading
        }
        DesktopSearchClient.library().fold(
            onSuccess = { page ->
                // The continuation is a job to run, not page state — it is consumed below.
                libraryState = UiState.Success(page.copy(likedContinuation = null))
                loadedAccountId = activeAccountId
                loadedProfileId = activeProfileId
                fullLibraryLoadedKey = accountKey
                fullLibrarySessionRevision = sessionRevision
                DesktopStartupDiagnostics.record(DesktopStartupDiagnostics.Milestone.LIBRARY_LOADED)
                DesktopTrackLog.log(
                    "library: ${page.likedSongs.size} liked, ${page.librarySongs.size} added, " +
                        "shelves ${page.shelves.joinToString { "${it.title}=${it.items.size}" }}",
                )
                if (localLibrary.await() == null) return@fold
                val fromAccount = page.likedSongs.mapTo(HashSet(), Song::videoId)
                if (!likedIds.containsAll(fromAccount)) {
                    likedIds = likedIds + fromAccount
                    // Off the drawing thread: an account with a long Liked Music writes a few tens
                    // of kilobytes through the preference store, and that is a disk flush.
                    withContext(Dispatchers.IO) { persistence.saveLikedIds(likedIds) }
                }
                // Liked Music is published to the tab a page budget deep; the rest is followed here
                // for its ids alone, so a liked track past the budget still reads as liked.
                // Tied to the account it was fetched for: the liked set is one shared map, and a
                // sync still running after a switch would seed it with a stranger's likes.
                val syncingFor = activeAccountId
                page.likedContinuation?.let { token ->
                    likedSyncJob?.cancel()
                    likedSyncJob = scope.launch {
                        val extra = HashSet<String>()
                        DesktopSearchClient.syncLikedIds(token, onIds = { ids -> extra += ids })
                        if (syncingFor != DesktopAccounts.activeAccountId()) return@launch
                        if (!likedIds.containsAll(extra)) {
                            likedIds = likedIds + extra
                            withContext(Dispatchers.IO) { persistence.saveLikedIds(likedIds) }
                            DesktopTrackLog.log("library: liked sync added ${extra.size} ids past the first pages")
                        }
                    }
                }
            },
            onFailure = {
                if (libraryState !is UiState.Success) {
                    libraryState = UiState.Error(it.message ?: "Could not load your library")
                }
            },
        )
        // A session refused mid-flight is dropped by the request itself, so the answer to "are we
        // signed in" is only settled once the call is over.
        youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
    }

    fun here() = DesktopNavEntry(
        destination = destination,
        artist = openedArtist,
        collection = openedCollection,
        browse = openedBrowse,
        mood = selectedMoodGenre,
        showAll = libraryShowAll,
        replay = overlays.replay,
        settings = overlays.settingsPage,
    )

    // Every move between places is a visit, however it was made — the sidebar, a card, a search
    // hit, the player's credits. The place left is what back returns to.
    LaunchedEffect(Unit) {
        var last: DesktopNavEntry? = null
        snapshotFlow { here() }.collect { now ->
            val before = last
            if (before != null && before.key != now.key) {
                if (navRestoring[0]) {
                    navRestoring[0] = false
                } else {
                    navHistory.add(before)
                    if (navHistory.size > NAV_HISTORY_LIMIT) navHistory.removeAt(0)
                }
            }
            // The newest copy of the same place, so an album that has paged in more tracks comes
            // back with them.
            recentPageUsage.remove(now.destination)
            recentPageUsage.add(now.destination)
            last = now
        }
    }

    /** Back to the place before this one — the top bar's arrow, the mouse's back button, Alt+Left. */
    fun goBack() {
        val entry = navHistory.removeLastOrNull() ?: return
        if (entry.key == here().key) return
        if (overlays.settingsPage != null && overlays.settingsPage != entry.settings) {
            releaseShortcutTextFocus()
        }
        navRestoring[0] = true
        destination = if (entry.destination == DesktopDestination.EXPLORE) DesktopDestination.SEARCH else entry.destination
        overlays.replay = entry.replay
        overlays.settingsPage = entry.settings
        collectionError = null
        openedCollection = entry.collection
        openedBrowse = entry.browse
        libraryShowAll = entry.showAll
        if (entry.mood != selectedMoodGenre) {
            selectedMoodGenre = entry.mood
            moodGenreShelves = UiState.Loading
        }
        if (entry.artist != openedArtist) {
            openedArtist = entry.artist
            if (entry.artist != null) {
                artistState = UiState.Loading
                artistReloads++
            }
        }
    }

    fun openMoodGenre(item: MoodGenre) {
        // Category cards now live in Search, rather than the removed Explore tab.
        destination = DesktopDestination.SEARCH
        searchTyping = false
        searchFocusRequested = false
        selectedMoodGenre = item
        moodGenreShelves = UiState.Loading
    }

    LaunchedEffect(selectedMoodGenre, moodGenreReloads) {
        val item = selectedMoodGenre ?: return@LaunchedEffect
        if (moodGenreShelves !is UiState.Loading) return@LaunchedEffect
        DesktopSearchClient.moodGenreShelves(item.browseId, item.params).fold(
            onSuccess = { shelves ->
                moodGenreShelves = if (shelves.isEmpty()) {
                    UiState.Error("Nothing to explore here yet")
                } else {
                    UiState.Success(shelves)
                }
            },
            onFailure = { moodGenreShelves = UiState.Error(it.message ?: "Could not load this category") },
        )
    }

    // The menu the shared player's "…" opens.
    var playerMenuOpen by remember(selectedSong?.videoId) { mutableStateOf(false) }

    /**
     * The expanded Now Playing sheet covers the entire page even when the OS
     * window itself is not fullscreen. Always dismiss that sheet before opening
     * an artist, and exit true window fullscreen if it is enabled.
     *
     * Artist navigation from the Details side panel continues to call openArtist
     * directly, so that panel stays visible over the destination artist page.
     */
    fun dismissExpandedPlayerForNavigation() {
        DesktopWindowMode.exit()
        overlays.nowPlaying = false
        playerMenuOpen = false
    }

    fun openArtistFromPlayer(browseId: String, name: String) {
        dismissExpandedPlayerForNavigation()
        openArtist(browseId, name)
    }

    fun openArtistOrPick(song: Song, fromPlayer: Boolean) {
        when (val decision = resolveArtistOpenDecision(song)) {
            is DesktopArtistOpenDecision.PickFromList -> artistPickerTarget = song to fromPlayer
            is DesktopArtistOpenDecision.OpenDirect -> {
                val id = decision.artist.browseId
                if (id != null) {
                    if (fromPlayer) openArtistFromPlayer(id, decision.artist.name)
                    else openArtist(id, decision.artist.name)
                } else {
                    if (fromPlayer) dismissExpandedPlayerForNavigation()
                    openArtistByName(decision.artist.name)
                }
            }
            is DesktopArtistOpenDecision.SearchByName -> {
                if (fromPlayer) dismissExpandedPlayerForNavigation()
                openArtistByName(decision.name)
            }
            DesktopArtistOpenDecision.None -> Unit
        }
    }

    var mediaVersionJob by remember { mutableStateOf<Job?>(null) }
    var mediaVersionSwitching by remember { mutableStateOf(false) }
    LaunchedEffect(selectedSong?.videoId, activeAccountId, activeProfileId, videoBetaEnabled) { mediaVersionJob?.cancel() }
    fun switchMediaVersion(manual: Boolean = true) {
        if (!videoBetaEnabled || mediaVersionJob?.isActive == true || DesktopListenTogether.state.value.inParty) return
        val remoteState = PhoneConnectController.remote.value
        if (remoteState.active) {
            val original = remoteState.track?.toDesktopConnectSong() ?: liveQueue.current ?: return
            mediaVersionJob = scope.launch {
                mediaVersionSwitching = true
                try {
                    val resolved = withContext(Dispatchers.IO) {
                        if (original.isVideo) YtMusicRepository.resolveAudio(original)
                        else YtMusicRepository.resolveVideo(original)
                    }
                    if (!PhoneConnectController.remote.value.active) return@launch
                    if (resolved == null || resolved.isVideo == original.isVideo) {
                        DesktopPlayerHost.showMessage("No matching version found")
                        return@launch
                    }
                    if (resolved.isVideo) {
                        DesktopContentPreferences.markManualVideo(resolved)
                        original.queueEntryId?.let { DesktopContentPreferences.markManualVideo(resolved.copy(queueEntryId = it)) }
                    } else {
                        DesktopContentPreferences.clearManualVideo(resolved, original.videoId)
                    }
                    PhoneConnectController.swapTrackVersion(resolved)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { DesktopPlayerHost.showMessage("Could not load this version; current playback continues") }
                finally { mediaVersionSwitching = false }
            }
            return
        }
        val original = liveQueue.current ?: return
        val slot = liveQueue.index
        val account = activeAccountId
        mediaVersionJob = scope.launch {
            mediaVersionSwitching = true
            try {
                val resolvedVersion = withContext(Dispatchers.IO) {
                    YtMusicRepository.otherVersionOf(original)
                }
                if (liveQueue.index != slot || liveQueue.current !== original ||
                    activeAccountId != account || !DesktopVideoBeta.enabled.value || DesktopListenTogether.state.value.inParty) return@launch
                if (resolvedVersion == null || resolvedVersion.isVideo == original.isVideo) {
                    if (manual) DesktopPlayerHost.showMessage("No matching version found")
                    return@launch
                }
                val updated = liveQueue.withMediaVersion(original, resolvedVersion.song) ?: run {
                    if (manual) DesktopPlayerHost.showMessage("No matching version found")
                    return@launch
                }
                val replacement = updated.current ?: return@launch
                // Only update the queue and history when the audio-thread handoff has succeeded.
                // Keeping the existing session prevents an audible stop during the network lookup.
                val changed = withContext(Dispatchers.IO) {
                    playbackEngine.switchVersion(original.videoId, replacement, resolvedVersion.map)
                }
                if (!changed) {
                    if (manual && liveQueue.current === original) {
                        DesktopPlayerHost.showMessage("Could not switch version during this transition")
                    }
                    return@launch
                }
                if (manual) {
                    if (replacement.isVideo) {
                        DesktopContentPreferences.markManualVideo(replacement)
                    } else {
                        DesktopContentPreferences.clearManualVideo(replacement, original.videoId)
                    }
                }
                liveQueue = updated
                selectedSong = replacement
                history = history.map { if (it.videoId == original.videoId) replacement else it }.distinctBy { it.videoId }
                saveQueue()
                persistence.saveHistory(history)
                DesktopConnectHost.onQueueChanged()
                DesktopConnectHost.onPlaybackChanged()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (manual) DesktopPlayerHost.showMessage("Could not load this version; current playback continues")
            }
            finally { mediaVersionSwitching = false }
        }
    }

    remoteVersionSwapHolder[0] = { track, isVideo ->
        val original = liveQueue.current
        if (original != null && !PhoneConnectController.remote.value.active && !DesktopListenTogether.state.value.inParty) {
            mediaVersionJob?.cancel()
            mediaVersionJob = scope.launch {
                mediaVersionSwitching = true
                try {
                    val resolved = withContext(Dispatchers.IO) {
                        if (track != null) {
                            track.toDesktopConnectSong()
                        } else {
                            val wantVideo = isVideo ?: return@withContext null
                            if (original.isVideo == wantVideo) return@withContext null
                            if (wantVideo) YtMusicRepository.resolveVideo(original)
                            else YtMusicRepository.resolveAudio(original)
                        }
                    } ?: return@launch
                    if (resolved.videoId == original.videoId && resolved.isVideo == original.isVideo) return@launch
                    val updated = liveQueue.withMediaVersion(original, resolved) ?: return@launch
                    val replacement = updated.current ?: return@launch
                    val changed = withContext(Dispatchers.IO) {
                        playbackEngine.switchVersion(original.videoId, replacement)
                    }
                    if (!changed) return@launch
                    if (replacement.isVideo) {
                        DesktopContentPreferences.markManualVideo(replacement)
                    } else {
                        DesktopContentPreferences.clearManualVideo(replacement, original.videoId)
                    }
                    liveQueue = updated
                    selectedSong = replacement
                    history = history.map { if (it.videoId == original.videoId) replacement else it }.distinctBy { it.videoId }
                    saveQueue()
                    persistence.saveHistory(history)
                    DesktopConnectHost.onQueueChanged()
                    DesktopConnectHost.onPlaybackChanged()
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {}
                finally { mediaVersionSwitching = false }
            }
        }
    }

    // Convert playlist/queue video renditions to catalogue audio when the listener asks for music only,
    // while respecting manual video switches and videos played directly from Search.
    val manualVideoKeys = DesktopContentPreferences.manualVideoKeys
    LaunchedEffect(
        DesktopContentPreferences.preferMusicOnly,
        selectedSong?.videoId,
        selectedSong?.isVideo,
        playback.song?.videoId,
        playback.isLoading,
        playback.awaitingAudio,
        mediaVersionSwitching,
        activeAccountId,
        videoBetaEnabled,
        manualVideoKeys,
        phoneRemote.active,
    ) {
        val current = selectedSong ?: return@LaunchedEffect
        if (videoBetaEnabled &&
            !phoneRemote.active &&
            !mediaVersionSwitching &&
            !playback.isLoading &&
            !playback.awaitingAudio &&
            playback.song?.videoId == current.videoId &&
            !DesktopListenTogether.state.value.inParty &&
            shouldAutoPreferMusicAudio(current, DesktopContentPreferences.preferMusicOnly, manualVideoKeys)
        ) {
            switchMediaVersion(manual = false)
        }
    }
    // Look up the following queue row ahead of the actual crossfade/AutoMix handoff.
    LaunchedEffect(DesktopContentPreferences.preferMusicOnly, liveQueue.songs, liveQueue.index, activeAccountId, manualVideoKeys) {
        if (!DesktopContentPreferences.preferMusicOnly || DesktopListenTogether.state.value.inParty) return@LaunchedEffect
        val nextIndex = liveQueue.index + 1
        val next = liveQueue.songs.getOrNull(nextIndex)?.takeIf {
            shouldAutoPreferMusicAudio(it, DesktopContentPreferences.preferMusicOnly, manualVideoKeys)
        } ?: return@LaunchedEffect
        val expectedAccount = activeAccountId
        val converted = withContext(Dispatchers.IO) { runCatching { YtMusicRepository.resolveAudio(next) }.getOrNull() }
            ?.takeUnless { it.isVideo } ?: return@LaunchedEffect
        if (!DesktopContentPreferences.preferMusicOnly || expectedAccount != activeAccountId ||
            liveQueue.songs.getOrNull(nextIndex) !== next || liveQueue.index >= nextIndex) return@LaunchedEffect
        liveQueue = liveQueue.copy(songs = liveQueue.songs.toMutableList().also { rows ->
            rows[nextIndex] = converted.copy(queueEntryId = next.queueEntryId, queueTier = next.queueTier,
                radioName = next.radioName, playbackSource = next.playbackSource,
                playbackSourceType = next.playbackSourceType, playbackSourceId = next.playbackSourceId)
        })
        saveQueue()
    }

    /** The song menu's verbs for [song], as the player sheet offers them. */
    fun playerSongActions(song: Song) = DesktopSongActions(
        onSwitchMediaVersion = ({ switchMediaVersion(manual = true) }).takeIf { videoBetaEnabled && !mediaVersionSwitching && !DesktopListenTogether.state.value.inParty && song.localUri == null && song.localPath == null },
        signedIn = youtubeSignedIn,
        disliked = song.videoId in dislikedIds,
        downloaded = downloads.any { it.videoId == song.videoId },
        downloadInProgress = song.videoId in downloadInProgress,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepAfterTrack = sleepAfterTrack,
        onToggleDislike = ::toggleDislike,
        onAddToPlaylist = { playlistTarget = it },
        onDownload = ::downloadSong,
        onRemoveDownload = ::removeDownload,
        onStartRadio = ::startRadio,
        onPlayNext = ::playNext,
        onAddToQueue = ::addToQueue,
        // Expanded Now Playing closes for both album and artist navigation.
        onOpenAlbum = { id ->
            overlays.nowPlaying = false
            openAlbum(id)
        },
        onOpenArtist = { id ->
            openArtistFromPlayer(id, song.artist)
        },
        onOpenArtistCredit = { artist ->
            artist.browseId?.let { id -> openArtistFromPlayer(id, artist.name) }
        },
        onOpenArtistPicker = { target, _ ->
            artistPickerTarget = target to true
        },
        onSleepTimer = { minutes ->
            if (minutes == null) DesktopSleepTimer.cancel() else DesktopSleepTimer.start(minutes)
        },
        onSleepAfterTrack = { DesktopSleepTimer.startAfterTrack() },
        onShare = ::shareSong,
    )

    @Composable
    fun playerTrackMenu(song: Song, onDismiss: () -> Unit, miniPlayerActions: DesktopMiniPlayerMenuActions? = null) {
        DesktopSongMenuFor(
            song = playerSongWithLinks(song),
            liked = song.videoId in likedIds,
            actions = playerSongActions(song),
            onToggleLike = { toggleLike(song) },
            onRevertToOriginal = {
                DesktopOriginalVersion.pin(song.videoId)
                playbackEngine.reloadCurrent()
            }.takeIf {
                playback.streamSourceId != null &&
                    playback.streamSourceId != "youtube" &&
                    DesktopMusicSources.hasYouTubeOriginal(song) &&
                    !DesktopOriginalVersion.isPinned(song.videoId)
            },
            onUpgradeQuality = {
                DesktopOriginalVersion.clear(song.videoId)
                playbackEngine.reloadCurrent(forceSourceRefresh = true)
            }.takeIf { DesktopOriginalVersion.isPinned(song.videoId) },
            onDismiss = onDismiss,
            miniPlayerActions = miniPlayerActions,
            onAutomixOverview = { MixViewRequest.open = true }.takeIf {
                automix &&
                    !song.isVideo &&
                    playback.song?.let { it.videoId == song.videoId && it.queueEntryId == song.queueEntryId } == true
            },
        )
    }

    // What the shared player reads as settings, kept in step with the window's own.
    SideEffect {
        DesktopPlayerHost.videoSpeed = playbackSpeed
        DesktopPlayerSettings.animatedCanvas.value = animatedCanvas
        DesktopPlayerSettings.fullBleedArtwork.value = fullBleedArtwork
        DesktopPlayerSettings.lyricsBlur.value = lyricsBlur
        DesktopPlayerSettings.syncedLyrics.value = syncedLyrics
        DesktopPlayerSettings.showNerdStats.value = showNerdStats
        DesktopPlayerSettings.smartFadeEnabled.value = automix
        DesktopPlayerSettings.automixArtwork.value = automixArtwork
        DesktopPlayerSettings.automixMiniArtwork.value = automixMiniArtwork
        DesktopPlayerSettings.smartAnalysis.value = playback.smartAnalysis
        DesktopPlayerSettings.smartMixInProgress.value = playback.mixing
        DesktopPlayerSettings.smartTransitionWindow.value = playback.transitionWindow
        DesktopPlayerSettings.lyricsSourceOrder.value =
            DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn).mapNotNull(::lyricsSourceNamed)
        DesktopPlayerHost.volumeLevel.value = volume
        DesktopPlayerHost.onVolumeChange = {
            volume = it
            persistence.saveString("volume", it.toString())
        }
        DesktopPlayerHost.onOpenConnect = {
            dismissExpandedPlayerForNavigation()
            openSettingsPage(DesktopSettingsPage.CONNECT)
        }
    }

    // The engine's measured stream, as the player's quality badge and stats line read it.
    LaunchedEffect(playback.streamFormat, playback.streamSourceId) {
        NerdStats.current.value = playback.streamFormat?.let { format ->
            val codec = format.codec?.substringAfterLast('/')?.substringBefore(';')?.trim()?.lowercase()
            NerdStats.Snapshot(
                mimeType = codec?.let { "audio/$it" },
                bitrateKbps = format.kbps,
                sampleRateHz = format.sampleRateHz,
                channels = format.channels,
                bitDepth = format.bitDepth,
                sourceName = playback.streamSourceId,
            )
        }
    }
    LaunchedEffect(playback.searchingBetter, selectedSong?.videoId) {
        NerdStats.racingLossless.value = selectedSong?.videoId
            ?.takeIf { playback.searchingBetter }
            ?.let(::setOf)
            .orEmpty()
    }
    val activeAudioOutput by DesktopAudioOutputSettings.activeState.collectAsState()
    val volumeLevel by DesktopPlayerHost.volume.level.collectAsState()
    val isMuted by playbackEngine.muted.collectAsState()
    LaunchedEffect(playback.streamFormat, playback.isPlaying, playback.volume, isMuted, volumeLevel, activeAudioOutput) {
        DesktopPlayerHost.pipeline.value = playbackEngine.pipeline()
    }
    DesktopPlayerHost.pipelineDialog = { onDismiss ->
        var synced by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            overlays.pipeline = true
            synced = true
        }
        LaunchedEffect(overlays.pipeline, synced) {
            if (synced && !overlays.pipeline) onDismiss()
        }
        DisposableEffect(Unit) {
            onDispose { overlays.pipeline = false }
        }
    }

    // What the player and the lyrics column beside the page both read, worked out once for the two.
    val sharedLyrics = lyrics?.lines
    val sharedLyricsSource = remember(lyrics) { lyrics?.source?.let(::lyricsSourceNamed) }
    val sharedLyricsUnavailable = !lyricsLoading && sharedLyrics.isNullOrEmpty()
    val providerStates = remember(lyricsOrder, lyricsOn, sharedLyricsSource, lyricsLoading) {
        DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn)
            .mapNotNull(::lyricsSourceNamed)
            .associateWith { source ->
                when {
                    source == sharedLyricsSource -> LyricsProviderState.FOUND
                    lyricsLoading -> LyricsProviderState.FETCHING
                    else -> LyricsProviderState.NOT_FETCHED
                }
            }
    }

    val queueSelection = remember { DesktopQueueSelectionState() }
    var queueSelectedIndices by remember { mutableStateOf(emptySet<Int>()) }
    var queueSelecting by remember { mutableStateOf(false) }

    // The queue's edits, for the player's queue and the queue column alike.
    fun removeFromQueue(at: Int) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val previous = liveQueue
        val removedSong = previous.songs.getOrNull(at)
        val edited = previous.removeAt(at)
        if (edited !== previous) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
            val label = removedSong?.title?.let { "Removed $it" } ?: "Removed from queue"
            DesktopQueueUndo.record(label, previous) { restored ->
                liveQueue = restored
                saveQueue()
                partySyncHolder[0]?.onLocalIntent()
            }
        }
    }

    fun removeMultipleFromQueue(indices: Set<Int>) {
        if (DesktopListenTogether.state.value.controlsLocked || indices.isEmpty()) return
        val previous = liveQueue
        var edited = previous
        indices.sortedDescending().forEach { idx ->
            if (idx != edited.index) edited = edited.removeAt(idx)
        }
        if (edited !== previous) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
            DesktopQueueUndo.record("Removed ${indices.size} songs", previous) { restored ->
                liveQueue = restored
                saveQueue()
                partySyncHolder[0]?.onLocalIntent()
            }
        }
        queueSelectedIndices = emptySet()
        queueSelecting = false
        queueSelection.close()
    }

    fun moveInQueue(from: Int, to: Int) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.move(from, to)
        if (edited !== liveQueue) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    // Clears what the listener queued by hand, as the phone's Clear does; the album and AutoPlay
    // stay where they are.
    fun clearQueue() {
        if (playbackService.deferUntilRestored { clearQueue() }) return
        if (DesktopListenTogether.state.value.controlsLocked) return
        val previous = liveQueue
        val edited = previous.withoutUserQueue()
        if (edited === previous) return
        liveQueue = edited
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
        DesktopQueueUndo.record(DesktopStrings["queue_cleared", "Queue cleared"], previous) { restored ->
            liveQueue = restored
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    fun seekPlayer(target: Long) {
        if (PhoneConnectController.remote.value.active) {
            val duration = PhoneConnectController.remote.value.effectiveDurationMs()
            val clamped = if (duration > 0L) target.coerceIn(0L, duration) else target.coerceAtLeast(0L)
            PhoneConnectController.seek(clamped)
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        val duration = playback.durationMs
        playbackEngine.seekTo(
            if (duration > 0) target.coerceIn(0L, duration) else target.coerceAtLeast(0L),
        )
        partySyncHolder[0]?.onLocalIntent()
    }

    /** One importer for the Spotify page and the Library shortcut. */
    suspend fun importSpotifyPlaylist(
        input: String,
        toAccount: Boolean,
        report: (String) -> Unit,
    ): String {
                val playlistId = SpotifyImporter.extractPlaylistId(input)
                    ?: error("Enter a valid Spotify playlist URL.")
                if (toAccount && !DesktopYouTubeAuth.isSignedIn) {
                    error("Sign in to YouTube Music first, or save the playlist locally.")
                }
                report("Loading Spotify playlist…")
                val (title, tracks) = SpotifyImporter.fetchPlaylistTracks(playlistId)
                report("Matching 0 of ${tracks.size} songs…")
                val (matched, missing) = SpotifyImporter.resolveToSongs(tracks) { done, total ->
                    report("Matching $done of $total songs…")
                }
                if (matched.isEmpty()) {
                    error("No matching songs found on YouTube Music. Nothing was imported.")
                }
                if (toAccount) {
                    report("Creating playlist on YouTube Music…")
                    val newId = DesktopSearchClient.createPlaylist(
                        title, PlaylistPrivacy.PRIVATE,
                    ).getOrThrow()
                    // Bounded batches avoid oversized Innertube mutations.
                    // Report partial progress rather than saying the import fully succeeded
                    // if YouTube Music rejects an add request.
                    var saved = 0
                    try {
                        for (chunk in matched.map { it.videoId }.chunked(50)) {
                            DesktopSearchClient.addToPlaylist(newId, chunk).getOrThrow()
                            saved += chunk.size
                            report("Saved $saved of ${matched.size} songs…")
                        }
                    } catch (failure: Exception) {
                        libraryStale = true
                        error("Created '$title' but only saved $saved of ${matched.size} songs. " +
                            "Check your YouTube Music library before retrying. ${failure.message.orEmpty()}")
                    }
                    editPlaylistShelf { items ->
                        listOf(
                            ShelfItem(title = title, subtitle = "$saved songs",
                                thumbnailUrl = matched.firstOrNull()?.thumbnailUrl,
                                videoId = null, browseId = "VL$newId"),
                        ) + items.filterNot { it.browseId == "VL$newId" }
                    }
                    libraryStale = true
                } else {
                    check(localLibrary.await() != null) { "Could not restore the local library" }
                    playlists = playlists + DesktopPlaylist(title = title, songs = matched)
                    persistence.savePlaylists(playlists)
                }
                return "Imported ${matched.size} of ${tracks.size} songs into " +
                    (if (toAccount) "YouTube Music" else "a local playlist") +
                    (if (missing.isNotEmpty()) ". ${missing.size} songs could not be matched." else ".")

    }

    val shortcutBlockedByModal = showFirstLaunchWelcome ||
        overlays.accounts || overlays.signIn || overlays.playlistDialog || overlays.spotifyImport ||
        playlistTarget != null || playlistTargetSongs.isNotEmpty() || artistPickerTarget != null || overlays.rename || overlays.delete ||
        overlays.playlistDownloadRemoval != null || overlays.downloadManager ||
        overlays.lastfmLogin || overlays.listenBrainzToken || overlays.discordToken ||
        overlays.homeLayout || overlays.listenTogether || overlays.audioOutputAnchor != null || overlays.pipeline || playerMenuOpen

    val playerBackDepth = PlayerBack.depth.value
    var previousPlayerBackDepth by remember { mutableStateOf(playerBackDepth) }
    var shortcutNowPlayingWasOpen by remember { mutableStateOf(overlays.nowPlaying) }

    // A lyric row (and several other player controls) is focusable on desktop. If that row is
    // clicked and the lyrics layer is then closed, the focused node leaves composition. Compose
    // can legitimately end up with no focused descendant at all, so the root preview shortcut
    // handler stops receiving keys. PlayerBack is the authoritative stack for those inner player
    // layers; when the final layer disappears, hand keyboard ownership back to the app root.
    LaunchedEffect(playerBackDepth) {
        val previous = previousPlayerBackDepth
        previousPlayerBackDepth = playerBackDepth
        if (previous > 0 && playerBackDepth == 0 && overlays.nowPlaying) {
            androidx.compose.runtime.withFrameNanos { }
            if (PlayerBack.depth.value != 0 || !overlays.nowPlaying || shortcutBlockedByModal ||
                overlays.shortcuts || overlays.quickSearch || shortcutEditorFocused
            ) {
                return@LaunchedEffect
            }
            shortcutDispatcher.reset()
            quickSearchKeys.reset()
            repeat(3) {
                if (PlayerBack.depth.value != 0 || !overlays.nowPlaying || shortcutBlockedByModal ||
                    overlays.shortcuts || overlays.quickSearch || shortcutEditorFocused
                ) {
                    return@LaunchedEffect
                }
                if (runCatching { shortcutRootFocusRequester.requestFocus() }.getOrDefault(false)) {
                    return@LaunchedEffect
                }
                androidx.compose.runtime.withFrameNanos { }
            }
        }
    }

    // Closing the whole player can remove the same focused lyric/control node one level later.
    // Repair that transition too, including mouse-driven dismissals that never pass through Escape.
    LaunchedEffect(overlays.nowPlaying) {
        val wasOpen = shortcutNowPlayingWasOpen
        shortcutNowPlayingWasOpen = overlays.nowPlaying
        if (wasOpen && !overlays.nowPlaying) {
            androidx.compose.runtime.withFrameNanos { }
            shortcutDispatcher.reset()
            quickSearchKeys.reset()
            repeat(3) {
                if (overlays.nowPlaying || shortcutBlockedByModal || overlays.shortcuts ||
                    overlays.quickSearch || shortcutEditorFocused
                ) {
                    return@LaunchedEffect
                }
                if (runCatching { shortcutRootFocusRequester.requestFocus() }.getOrDefault(false)) {
                    return@LaunchedEffect
                }
                androidx.compose.runtime.withFrameNanos { }
            }
        }
    }

    // Focusable Compose popups/dropdowns may temporarily move native window focus away from the
    // main scene without being represented by DesktopOverlays (context menus and DropdownMenu are
    // examples). When the main window comes back, repair keyboard ownership after the popup has
    // actually disappeared. Waiting a frame also lets a Search editor restore itself first.
    LaunchedEffect(shortcutWindowInfo.isWindowFocused) {
        val wasFocused = shortcutWindowWasFocused
        shortcutWindowWasFocused = shortcutWindowInfo.isWindowFocused
        if (!wasFocused && shortcutWindowInfo.isWindowFocused) {
            androidx.compose.runtime.withFrameNanos { }
            yield()
            shortcutDispatcher.reset()
            quickSearchKeys.reset()
            if (overlays.quickSearch) {
                runCatching { quickSearchFocusRequester.requestFocus() }
            } else if (!shortcutEditorFocused && !shortcutBlockedByModal) {
                repeat(3) {
                    if (shortcutEditorFocused || overlays.quickSearch || shortcutBlockedByModal) {
                        return@LaunchedEffect
                    }
                    if (runCatching { shortcutRootFocusRequester.requestFocus() }.getOrDefault(false)) {
                        return@LaunchedEffect
                    }
                    androidx.compose.runtime.withFrameNanos { }
                }
            }
        }
    }

    // Rows/buttons inside these overlays can own Compose focus. When the overlay is removed, Compose
    // does not always hand focus back to the page automatically, leaving the root shortcut handler
    // with no focused descendant. Retry for a few frames: requestFocus can legally return false
    // while the disappearing popup still owns the focus transaction.
    var shortcutModalWasBlocking by remember { mutableStateOf(shortcutBlockedByModal) }
    LaunchedEffect(shortcutBlockedByModal) {
        val wasBlocking = shortcutModalWasBlocking
        shortcutModalWasBlocking = shortcutBlockedByModal
        if (wasBlocking && !shortcutBlockedByModal) {
            yield()
            shortcutDispatcher.reset()
            quickSearchKeys.reset()
            repeat(3) {
                if (shortcutEditorFocused || overlays.quickSearch || overlays.shortcuts || shortcutBlockedByModal) {
                    return@LaunchedEffect
                }
                if (runCatching { shortcutRootFocusRequester.requestFocus() }.getOrDefault(false)) {
                    return@LaunchedEffect
                }
                androidx.compose.runtime.withFrameNanos { }
            }
        }
    }

    // Wait for the overlay's focused field to leave composition. If another dialog took over,
    // defer restoration rather than stealing its focus. The old Search query is never modified.
    LaunchedEffect(quickSearchRestorePending, overlays.quickSearch, shortcutBlockedByModal, overlays.shortcuts) {
        if (quickSearchRestorePending && !overlays.quickSearch && !shortcutBlockedByModal && !overlays.shortcuts) {
            focusManager.clearFocus()
            shortcutEditorFocused = false
            shortcutDispatcher.reset()
            quickSearchKeys.reset()
            repeat(3) {
                androidx.compose.runtime.withFrameNanos { }
                if (shortcutEditorFocused || overlays.quickSearch || shortcutBlockedByModal || overlays.shortcuts) {
                    return@LaunchedEffect
                }
                if (runCatching { shortcutRootFocusRequester.requestFocus() }.getOrDefault(false)) {
                    quickSearchRestorePending = false
                    return@LaunchedEffect
                }
            }
            // Do not leave the flag permanently armed if this window is being hidden/closed.
            quickSearchRestorePending = false
        }
    }

    val pipController = pipHost.controller
    fun openPip() {
        if (pipController.show()) {
            dismissExpandedPlayerForNavigation()
        } else DesktopPlayerHost.showMessage("Picture in picture is unavailable; playback continues")
    }

    val reduceTrackMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val queueAutoplaySwitch = remember<@Composable (Boolean, Boolean, Boolean) -> Unit> {
        { checked, enabled, translucent ->
            DesktopSettingsSwitch(
                checked = checked,
                onCheckedChange = ::setAutoplay,
                enabled = enabled,
                label = DesktopStrings["autoplay", "AutoPlay"],
                trackOpacity = if (translucent) 0.78f else 1f,
                thumbOpacity = if (translucent) 0.92f else 1f,
            )
        }
    }
    val effAutoplay = if (phoneRemote.active) (phoneRemote.autoplay ?: autoplay) else DesktopAutoplay.enabled(partyState, autoplay)
    val effAutomix = if (phoneRemote.active) (phoneRemote.automix?.enabled ?: false) else automix
    val effShuffle = if (phoneRemote.active) phoneRemote.shuffle else shuffle
    val effRepeat = if (phoneRemote.active) {
        when (phoneRemote.repeatMode.uppercase()) {
            ConnectProtocol.REPEAT_ONE -> DesktopRepeatMode.ONE
            ConnectProtocol.REPEAT_ALL -> DesktopRepeatMode.ALL
            else -> DesktopRepeatMode.OFF
        }
    } else {
        repeatMode
    }
    val queueControls = remember(effAutoplay, effAutomix, effShuffle, effRepeat, partyState.controlsLocked) {
        DesktopQueueControls(
            autoplayEnabled = effAutoplay,
            onToggleAutoplay = { setAutoplay(!effAutoplay) },
            automixEnabled = effAutomix,
            onToggleAutomix = { setAutomix(!effAutomix) },
            shuffleEnabled = effShuffle,
            onToggleShuffle = { setShuffle(!effShuffle) },
            repeatMode = when (effRepeat) {
                DesktopRepeatMode.OFF -> RepeatModes.OFF
                DesktopRepeatMode.ONE -> RepeatModes.ONE
                DesktopRepeatMode.ALL -> RepeatModes.ALL
            },
            onCycleRepeat = {
                val next = when (effRepeat) {
                    DesktopRepeatMode.OFF -> DesktopRepeatMode.ALL
                    DesktopRepeatMode.ALL -> DesktopRepeatMode.ONE
                    DesktopRepeatMode.ONE -> DesktopRepeatMode.OFF
                }
                setRepeatMode(next)
            },
            controlsLocked = partyState.controlsLocked,
        )
    }
    MaterialTheme(
        colorScheme = desktopColorScheme(),
        typography = desktopTypography(DesktopFontSettings.mode),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides DesktopForeground,
            LocalNowPlaying provides selectedSong,
            LocalPlayingTrack provides playback.song.takeIf { playback.isPlaying },
            LocalReduceTrackMotion provides reduceTrackMotion,
            LocalDesktopQueueAutoplaySwitch provides queueAutoplaySwitch,
            LocalDesktopQueueControls provides queueControls,
            LocalDesktopModalPortal provides remember { DesktopModalPortalState() },
            LocalDesktopCompactHeadings provides true,
            LocalShelfCollectionPlayback provides ::playShelfCollection,
            LocalDesktopSmoothScrollEnabled provides !DesktopAppearanceSettings.reduceAnimation.value,
            LocalDesktopShortcutTextFocus provides { shortcutEditorFocused = it },
            LocalDesktopShortcutModalVisible provides {
                showFirstLaunchWelcome || overlays.shortcuts || overlays.quickSearch
            },
        ) {
            val modalPortal = LocalDesktopModalPortal.current!!
            val homePanelOverlaysFeed = true
            val artistPageVisible = openedArtist != null &&
                overlays.settingsPage == null && !overlays.replay && openedBrowse == null
            val collectionAppleTopBarVisible = openedCollection != null &&
                openedCollection?.loading != true &&
                (openedCollection?.type == BrowseType.ALBUM || openedCollection?.type == BrowseType.PLAYLIST) &&
                overlays.settingsPage == null && !overlays.replay && openedBrowse == null && !artistPageVisible
            // Drill-down pages whose floating back button shares the window's caption band.
            val replayPageVisible = overlays.settingsPage == null && overlays.replay
            val browsePageVisible = overlays.settingsPage == null && !overlays.replay && openedBrowse != null
            val noDetailPageOpen = overlays.settingsPage == null && !overlays.replay &&
                openedBrowse == null && openedArtist == null && openedCollection == null
            val moodGridVisible = noDetailPageOpen && destination == DesktopDestination.LISTEN_NOW &&
                showMoodGrid && !DesktopContentPreferences.hideHomeMoods
            val moodGenreVisible = noDetailPageOpen && selectedMoodGenre != null &&
                (destination == DesktopDestination.SEARCH || destination == DesktopDestination.EXPLORE)
            val libraryShowAllVisible = noDetailPageOpen && destination == DesktopDestination.LIBRARY &&
                libraryShowAll != null
            val subPageVisible = replayPageVisible || browsePageVisible || moodGridVisible ||
                moodGenreVisible || libraryShowAllVisible
            var floatingMiniPlayerBounds by remember { mutableStateOf<Rect?>(null) }
            val playerMorphProgress = remember { mutableFloatStateOf(0f) }
            val selectedPlayerLayout by DesktopPlayerLayoutSettings.layout.collectAsState()
            val hasSelectedSong = selectedSong != null
            val playerOccludesBackgroundState = remember(oldTopPlayerEnabled, hasSelectedSong) {
                derivedStateOf {
                    overlays.nowPlaying && hasSelectedSong &&
                        (oldTopPlayerEnabled || playerMorphProgress.floatValue >= 0.999f)
                }
            }
            val tintedPageVisible = artistPageVisible || collectionAppleTopBarVisible
            var artistBackdropColor by remember { mutableStateOf<Color?>(null) }
            LaunchedEffect(tintedPageVisible) {
                if (!tintedPageVisible) artistBackdropColor = null
            }
            LaunchedEffect(liveQueue.current?.queueEntryId, liveQueue.current?.videoId) {
                DesktopChristmasProgress.onTrackBecameCurrent(persistence, liveQueue.current)
            }
            val playlistMenuActions = remember(accountPlaylists, playlists, youtubeSignedIn, playlistBusy, playlistError) {
                DesktopPlaylistMenuActions(
                    accountPlaylists = accountPlaylists,
                    localPlaylists = playlists,
                    signedIn = youtubeSignedIn,
                    busy = playlistBusy,
                    error = playlistError,
                    onClearError = { playlistError = null },
                    onPickAccount = { song, playlist, onDone ->
                        addToAccountPlaylistFor(listOf(song), playlist, onDone)
                    },
                    onPickLocal = { song, playlist, onDone ->
                        addToLocalPlaylistFor(listOf(song), playlist, onDone)
                    },
                    onCreate = { song, title, privacy, onDone ->
                        createPlaylistFor(listOf(song), title, privacy, onDone)
                    },
                )
            }
            CompositionLocalProvider(
                LocalDesktopArtistAccentColor provides artistBackdropColor.takeIf { tintedPageVisible },
            ) {
            DesktopFrame(
                // The phone's page is black, not the near-black of its cards.
                containerColor = DesktopBackground,
                christmasSnowBurst = christmasSnowBurst,
                sidebarCollapsed = sidebarCollapsed,
                sidebarDrawerOpen = sidebarDrawerOpen,
                onSidebarCollapsedChange = { collapsed ->
                    sidebarCollapsed = collapsed
                    persistence.saveString("sidebar_collapsed", collapsed.toString())
                },
                onSidebarDrawerOpenChange = { sidebarDrawerOpen = it },
                hasFloatingPlayer = !oldTopPlayerEnabled,
                homePanelOverlay = homePanelOverlaysFeed,
                fullBleedTop = artistPageVisible || collectionAppleTopBarVisible ||
                    (DesktopPlatform.isWindows && subPageVisible),
                lightCaptionControls = tintedPageVisible,
                sidePanelOpen = overlays.sidePanel != null,
                nowPlayingOverlayOpen = overlays.nowPlaying,
                playerOpenProgress = { if (!oldTopPlayerEnabled) playerMorphProgress.floatValue else 0f },
                menuPortal = menuPortal,
                playlistMenuActions = playlistMenuActions,
                onMenuClosed = { runCatching { shortcutRootFocusRequester.requestFocus() } },
                // Only Replay dresses itself; everywhere else the chrome sits on the plain surface.
                backdrop = { transparentBase ->
                    Box(Modifier.fillMaxSize().then(
                        if (destination == DesktopDestination.SEARCH) {
                            Modifier.hazeSource(fullSearchHaze, zIndex = -1f)
                        } else Modifier,
                    )) {
                        DesktopPageBackdrop(
                            artworkUrl = replaySummary.songs.firstOrNull()?.song?.thumbnailUrl
                                .takeIf { overlays.replay && DesktopTheme.isDark },
                            fallbackOverride = if (tintedPageVisible) artistBackdropColor else null,
                            transparentBase = transparentBase,
                        )
                    }
                },
                modifier = Modifier
                    .drawWithContent {
                        drawContent()
                        startup.shellDrawn()
                        if (homeVisible && homeIdentity == selectedHomeIdentity && homeState is UiState.Success) {
                            DesktopStartupDiagnostics.once(
                                if (homeFromCache) DesktopStartupDiagnostics.Milestone.HOME_CACHE_RENDERED
                                else DesktopStartupDiagnostics.Milestone.HOME_FRESH_RENDERED,
                            )
                        }
                    }
                    .focusRequester(shortcutRootFocusRequester)
                    // Global desktop shortcuts live in the preview phase. Focusable Compose
                    // controls activate themselves from Space/Enter during the bubble phase;
                    // handling shortcuts here keeps a focused player/lyrics/button from stealing
                    // Space before Play/Pause sees it.
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown && event.type != KeyEventType.KeyUp) {
                            return@onPreviewKeyEvent false
                        }

                        val pressed = event.type == KeyEventType.KeyDown
                        val shortcutKey = DesktopShortcutKey(
                            keyCode = event.key.nativeKeyCode,
                            ctrl = event.isCtrlPressed,
                            alt = event.isAltPressed,
                            shift = event.isShiftPressed,
                            pressed = pressed,
                        )

                        // Quick Search owns navigation and play/dismiss keys, while ordinary
                        // editing goes to its field. Its pending releases are drained even after a
                        // mouse dismissal, before the page/player behind it can see those events.
                        val quickAction = quickSearchKeys.handle(
                            keyCode = shortcutKey.keyCode,
                            pressed = pressed,
                            active = overlays.quickSearch,
                            ctrl = shortcutKey.ctrl,
                            alt = shortcutKey.alt,
                            shift = shortcutKey.shift,
                            meta = event.isMetaPressed,
                            globalShortcut = DesktopShortcut.matching(
                                shortcutKey.keyCode, shortcutKey.ctrl, shortcutKey.alt, shortcutKey.shift,
                            ) != null,
                        )
                        if (quickAction != DesktopQuickSearchKeyAction.PASS) {
                            if (!pressed) shortcutDispatcher.release(shortcutKey.keyCode)
                            when (quickAction) {
                                DesktopQuickSearchKeyAction.PREVIOUS -> quickSearchState.move(-1)
                                DesktopQuickSearchKeyAction.NEXT -> quickSearchState.move(1)
                                DesktopQuickSearchKeyAction.PLAY -> {
                                    if (quickSearchState.isSearchAllSelected()) {
                                        openQuickSearchInFullSearch(quickSearchState.state.value.query)
                                    } else {
                                        quickSearchState.selected()?.let { selectQuickSearchResult(it, keepOpen = false) }
                                    }
                                }
                                DesktopQuickSearchKeyAction.PLAY_KEEP_OPEN -> {
                                    // Shift+Enter retains the current song playback behavior; it must not
                                    // navigate when the Search all footer is selected.
                                    quickSearchState.selected()?.let {
                                        if (it is SearchResult.Track || it is SearchResult.TopTrack) {
                                            selectQuickSearchResult(it, keepOpen = true)
                                        }
                                    }
                                }
                                DesktopQuickSearchKeyAction.DISMISS -> dismissQuickSearch()
                                DesktopQuickSearchKeyAction.FOCUS_QUERY -> runCatching { quickSearchFocusRequester.requestFocus() }
                                else -> Unit
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (overlays.quickSearch) {
                            // The opening Ctrl+K was captured by the normal dispatcher.
                            return@onPreviewKeyEvent !pressed && shortcutDispatcher.release(shortcutKey.keyCode)
                        }
                        if (menuPortal.entry.value != null) {
                            // The in-window menu owns keys while open, just as the old focusable
                            // Popup did. Keep dispatcher release bookkeeping in sync.
                            if (!pressed) shortcutDispatcher.release(shortcutKey.keyCode)
                            return@onPreviewKeyEvent false
                        }

                        // Release bookkeeping before looking at the current focus/modal state.
                        // Focus can move between key-down and key-up (Ctrl+K is the obvious case).
                        if (!pressed) {
                            val capturedShortcut = shortcutDispatcher.release(shortcutKey.keyCode)

                            if (capturedShortcut) return@onPreviewKeyEvent true

                            return@onPreviewKeyEvent when (event.key) {
                                Key.MediaPlayPause -> {
                                    if (selectedSong != null) togglePlayPauseFromUser()
                                    true
                                }
                                Key.MediaNext -> {
                                    playNext()
                                    true
                                }
                                Key.MediaPrevious -> {
                                    playPrevious()
                                    true
                                }
                                Key.DirectionLeft -> if (event.isAltPressed && !overlays.nowPlaying) {
                                    goBack()
                                    true
                                } else {
                                    false
                                }
                                // One layer at a time, innermost first. A text editor is a layer too:
                                // Escape leaves it without navigating away, then keyboard shortcuts
                                // immediately belong to the app again.
                                Key.Escape -> when {
                                    overlays.shortcuts -> {
                                        overlays.shortcuts = false
                                        true
                                    }
                                    sidebarDrawerOpen -> {
                                        sidebarDrawerOpen = false
                                        true
                                    }
                                    overlays.nowPlaying && PlayerBack.dispatch() -> true
                                    MixViewRequest.open -> {
                                        MixViewRequest.open = false
                                        true
                                    }
                                    // The OS fullscreen layer is above Now Playing. Exiting it
                                    // must not leave the main window fullscreen without controls.
                                    DesktopWindowMode.exitOnEscape() -> true
                                    overlays.nowPlaying -> {
                                        overlays.nowPlaying = false
                                        true
                                    }
                                    overlays.sidePanel != null -> {
                                        overlays.sidePanel = null
                                        true
                                    }
                                    shortcutEditorFocused -> {
                                        releaseShortcutTextFocus()
                                        true
                                    }
                                    overlays.settingsPage != null &&
                                        !overlays.lastfmLogin && !overlays.listenBrainzToken && !overlays.discordToken -> {
                                        goBack()
                                        true
                                    }
                                    else -> false
                                }
                                else -> false
                            }
                        }

                        val shortcut = shortcutDispatcher.dispatch(
                            shortcutKey,
                            editableFocused = shortcutEditorFocused,
                            shortcutsModalOpen = overlays.shortcuts,
                            anotherModalOpen = shortcutBlockedByModal,
                        ) ?: return@onPreviewKeyEvent false

                        when (shortcut) {
                            DesktopShortcut.QUICK_SEARCH -> openQuickSearch()
                            DesktopShortcut.SEARCH_PAGE -> selectDestination(DesktopDestination.SEARCH)
                            DesktopShortcut.SHOW_SHORTCUTS -> overlays.shortcuts = !overlays.shortcuts
                            DesktopShortcut.PLAY_PAUSE -> togglePlayPauseFromUser()
                            DesktopShortcut.PREVIOUS -> playPrevious()
                            DesktopShortcut.NEXT -> playNext()
                            DesktopShortcut.SEEK_BACKWARD ->
                                if (selectedSong != null) seekPlayer(playbackEngine.state.value.positionMs - 5_000L)
                            DesktopShortcut.SEEK_FORWARD ->
                                if (selectedSong != null) seekPlayer(playbackEngine.state.value.positionMs + 5_000L)
                            DesktopShortcut.VOLUME_UP -> {
                                volume = (volume + 0.05f).coerceIn(0f, 1f)
                                persistence.saveString("volume", volume.toString())
                                DesktopDacVolumeHud.show(
                                    volume,
                                    if (DesktopAudioOutputSettings.mode.value.isExclusiveHardware) "DAC volume" else "Volume",
                                )
                            }
                            DesktopShortcut.VOLUME_DOWN -> {
                                volume = (volume - 0.05f).coerceIn(0f, 1f)
                                persistence.saveString("volume", volume.toString())
                                DesktopDacVolumeHud.show(
                                    volume,
                                    if (DesktopAudioOutputSettings.mode.value.isExclusiveHardware) "DAC volume" else "Volume",
                                )
                            }
                            DesktopShortcut.SHUFFLE -> setShuffle(!shuffle)
                            DesktopShortcut.REPEAT -> if (!DesktopListenTogether.state.value.controlsLocked) {
                                repeatMode = repeatMode.next()
                                persistence.saveString("repeat_mode", repeatMode.name)
                            }
                            DesktopShortcut.HOME -> selectDestination(DesktopDestination.LISTEN_NOW)
                            DesktopShortcut.LYRICS -> overlays.toggleSidePanel(DesktopSidePanel.LYRICS)
                        }
                        true
                    }
                    .focusable(),
                sidebar = { collapsed, onToggleCollapse, dismissDrawer ->
                    DesktopSidebar(
                        collapsed = collapsed,
                        onToggleCollapse = onToggleCollapse,
                        destination = destination,
                        settingsOpen = overlays.settingsPage != null,
                        accountPlaylists = sidebarAccountPlaylists,
                        playlistsLoading = libraryState is UiState.Loading,
                        localPlaylists = playlists,
                        spotifyPlaylists = spotifyPlaylists,
                        spotifyConnected = spotifyCanvasCookie.isNotBlank(),
                        spotifyLoading = spotifyLoading,
                        openedCollectionId = openedCollection?.browseId,
                        accountName = activeAccount?.name?.takeIf(String::isNotBlank) ?: "Sign in",
                        accountAvatar = activeAccount?.avatar
                            ?: activeAccount?.profiles?.firstOrNull()?.avatar,
                        // Account switching belongs in the sidebar for both player layouts.
                        showAccountInSidebar = true,
                        onOpenAccounts = {
                            dismissDrawer()
                            DesktopTrackLog.log("accounts: opening the switcher")
                            overlays.accounts = true
                        },
                        onDestinationSelected = {
                            dismissDrawer()
                            selectDestination(it)
                        },
                        onOpenAccountPlaylist = {
                            dismissDrawer()
                            openShelfItem(it, PLAYLISTS_SHELF)
                        },
                        onOpenLocalPlaylist = {
                            dismissDrawer()
                            openPlaylist(it)
                        },
                        onOpenSpotifyPlaylist = { playlist ->
                            dismissDrawer()
                            openCollection(
                                browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                fallback = BrowseItem(
                                    browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                    title = playlist.name,
                                    subtitle = playlist.owner.orEmpty(),
                                    thumbnailUrl = playlist.imageUrl,
                                    type = BrowseType.PLAYLIST,
                                ),
                            )
                        },
                        onConnectSpotify = {
                            dismissDrawer()
                            overlays.settingsPage = DesktopSettingsPage.SPOTIFY_CANVAS
                        },
                        onConnectServer = {
                            dismissDrawer()
                            overlays.settingsPage = DesktopSettingsPage.NETWORK
                        },
                        onReloadPlaylists = {
                            if (libraryState !is UiState.Loading) reloadLibrary()
                        },
                        onReloadSpotifyPlaylists = {
                            if (!spotifyLoading) {
                                DesktopSpotifyLibraryAuth.invalidate()
                                spotifyReloads++
                            }
                        },
                        onSantaCapTap = if (holidaySeason) ::playChristmas else null,
                    )
                },
                topBar = { _ ->
                    if (oldTopPlayerEnabled) {
                        val pastRestartThreshold by remember(playerPosition) {
                            derivedStateOf { playerPosition.positionMs > BACK_RESTARTS_AFTER_MS }
                        }
                        val progressProvider = remember(playerPosition, playback.durationMs) {
                            {
                                val duration = playback.durationMs
                                if (duration > 0L) (playerPosition.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                            }
                        }
                        DesktopTopBar(
                            song = selectedSong ?: liveQueue.current,
                            isPlaying = playback.isPlaying,
                            isLoading = playbackBuffering,
                            previousEnabled = liveQueue.hasPrevious || pastRestartThreshold,
                            progress = 0f,
                            progressProvider = progressProvider,
                            volume = playback.volume,
                            shuffle = if (phoneRemote.active) phoneRemote.shuffle else shuffle,
                            repeatMode = if (phoneRemote.active) {
                                when (phoneRemote.repeatMode.uppercase()) {
                                    ConnectProtocol.REPEAT_ONE -> DesktopRepeatMode.ONE
                                    ConnectProtocol.REPEAT_ALL -> DesktopRepeatMode.ALL
                                    else -> DesktopRepeatMode.OFF
                                }
                            } else repeatMode,
                            onPlayPause = ::togglePlayPauseFromUser,
                            onPrevious = ::playPrevious,
                            onNext = ::playNext,
                            onShuffleChange = ::setShuffle,
                            onRepeatModeChange = ::setRepeatMode,
                            onOpenNowPlaying = {
                                releaseShortcutTextFocus()
                                overlays.nowPlaying = true
                            },
                            onVolumeChange = {
                                volume = it
                                persistence.saveString("volume", it.toString())
                            },
                            onOpenAudioOutput = { overlays.audioOutputAnchor = it },
                            onOpenPip = ::openPip,
                            onOpenLyrics = {
                                releaseShortcutTextFocus()
                                overlays.toggleSidePanel(DesktopSidePanel.LYRICS)
                            },
                            onOpenQueue = {
                                releaseShortcutTextFocus()
                                overlays.toggleSidePanel(DesktopSidePanel.QUEUE)
                            },
                            onOpenDetails = {
                                releaseShortcutTextFocus()
                                overlays.toggleSidePanel(DesktopSidePanel.DETAILS)
                            },
                            sidePanel = overlays.sidePanel,
                        )
                    }
                },
                bottomBar = { compact ->
                    val current = selectedSong ?: liveQueue.current
                    val muted by playbackEngine.muted.collectAsState()
                    val pipOpen by pipController.open.collectAsState()
                    val pastRestartThreshold by remember(playerPosition) {
                        derivedStateOf { playerPosition.positionMs > BACK_RESTARTS_AFTER_MS }
                    }
                    DesktopBottomChrome(
                        compact = compact,
                        destination = destination,
                        settingsOpen = overlays.settingsPage != null,
                        showPlayer = !oldTopPlayerEnabled,
                        song = current,
                        isPlaying = playback.isPlaying,
                        isLoading = playbackBuffering,
                        previousEnabled = liveQueue.hasPrevious || pastRestartThreshold,
                        position = playerPosition,
                        durationMs = playback.durationMs.takeIf { current?.videoId == playback.song?.videoId } ?: 0L,
                        onSeek = if (!overlays.nowPlaying && (phoneRemote.active || !partyState.controlsLocked)) ::seekPlayer else null,
                        volume = volume,
                        muted = muted,
                        onToggleMute = playbackEngine::toggleMute,
                        pipOpen = pipOpen,
                        audioOutputOpen = overlays.audioOutputAnchor != null,
                        morphProgress = { if (!oldTopPlayerEnabled) playerMorphProgress.floatValue else 0f },
                        onMiniPlayerBoundsChanged = { floatingMiniPlayerBounds = it },
                        hiddenBehindPlayer = playerOccludesBackgroundState.value,
                        shuffle = if (phoneRemote.active) phoneRemote.shuffle else shuffle,
                        repeatMode = if (phoneRemote.active) {
                            when (phoneRemote.repeatMode.uppercase()) {
                                ConnectProtocol.REPEAT_ONE -> DesktopRepeatMode.ONE
                                ConnectProtocol.REPEAT_ALL -> DesktopRepeatMode.ALL
                                else -> DesktopRepeatMode.OFF
                            }
                        } else repeatMode,
                        sidePanel = overlays.sidePanel,
                        onDestinationSelected = ::selectDestination,
                        onExpand = {
                            releaseShortcutTextFocus()
                            overlays.nowPlaying = true
                        },
                        onPlayPause = ::togglePlayPauseFromUser,
                        onPrevious = ::playPrevious,
                        onNext = ::playNext,
                        onShuffleChange = ::setShuffle,
                        onRepeatModeChange = ::setRepeatMode,
                        onVolumeChange = {
                            volume = it
                            persistence.saveString("volume", it.toString())
                        },
                        onOpenAudioOutput = { overlays.audioOutputAnchor = it },
                        onOpenPip = ::openPip,
                        onOpenLyrics = {
                            releaseShortcutTextFocus()
                            overlays.toggleSidePanel(DesktopSidePanel.LYRICS)
                        },
                        onOpenQueue = {
                            releaseShortcutTextFocus()
                            overlays.toggleSidePanel(DesktopSidePanel.QUEUE)
                        },
                        onOpenDetails = {
                            releaseShortcutTextFocus()
                            overlays.toggleSidePanel(DesktopSidePanel.DETAILS)
                        },
                        liked = current?.videoId in likedIds,
                        onToggleLike = current?.takeIf { youtubeSignedIn || it.localUri != null }
                            ?.let { song -> { toggleLike(song) } },
                        songMenu = if (current != null) {
                            { miniPlayerActions ->
                                Box {
                                    DesktopMoreButton(
                                        onClick = { miniPlayerMenuOpen = true },
                                        tint = miniPlayerActionTint(miniPlayerMenuOpen),
                                    )
                                    if (miniPlayerMenuOpen) {
                                        playerTrackMenu(current, onDismiss = { miniPlayerMenuOpen = false }, miniPlayerActions = miniPlayerActions)
                                    }
                                }
                            }
                        } else null,
                        onOpenArtist = current?.let(::playerSongWithLinks)?.takeIf { it.artist.isNotBlank() || it.openableArtists().isNotEmpty() }?.let { linked ->
                            {
                                releaseShortcutTextFocus()
                                openArtistOrPick(linked, fromPlayer = false)
                            }
                        },
                    )
                },
                trailing = {
                    val current = selectedSong
                    DesktopSidePanelColumn(
                        panel = overlays.sidePanel,
                        blurBackground = homePanelOverlaysFeed,
                        onClose = { overlays.sidePanel = null },
                    ) { which ->
                        if (current == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    when (which) {
                                        DesktopSidePanel.LYRICS -> "Play a song to see its lyrics here."
                                        DesktopSidePanel.QUEUE -> "Nothing in Up Next"
                                        DesktopSidePanel.DETAILS -> "Play a song to see its details here."
                                    },
                                    color = DesktopSecondary,
                                )
                            }
                            return@DesktopSidePanelColumn
                        }
                        when (which) {
                            DesktopSidePanel.LYRICS -> LyricsSidePanel(
                                song = current,
                                isPlaying = playback.isPlaying,
                                position = playerPosition,
                                lyrics = sharedLyrics,
                                lyricsSource = sharedLyricsSource,
                                lyricsProviderStates = providerStates,
                                onSelectLyricsProvider = { source -> selectedSong?.let { lyricsOnly = it.videoId to source.label } },
                                lyricsUnavailable = sharedLyricsUnavailable,
                                onSeek = ::seekPlayer,
                                modifier = Modifier.fillMaxSize(),
                            )
                            DesktopSidePanel.QUEUE -> QueueSidePanel(
                                queue = liveQueue.songs,
                                queueIndex = liveQueue.index,
                                autoplayEnabled = DesktopAutoplay.enabled(partyState, autoplay),
                                onJumpTo = ::playQueueIndex,
                                onRemove = ::removeFromQueue,
                                onMove = ::moveInQueue,
                                onClear = ::clearQueue,
                                modifier = Modifier.fillMaxSize(),
                                showTitle = false,
                                isPlaying = playback.isPlaying,
                                selecting = queueSelecting,
                                selectedIndices = queueSelectedIndices,
                                onToggleSelecting = {
                                    queueSelecting = !queueSelecting
                                    queueSelectedIndices = emptySet()
                                    if (queueSelecting) queueSelection.start() else queueSelection.close()
                                },
                                onToggleSelect = { idx ->
                                    queueSelectedIndices = if (idx in queueSelectedIndices) {
                                        queueSelectedIndices - idx
                                    } else {
                                        queueSelectedIndices + idx
                                    }
                                },
                                bottomOverlay = if (queueSelecting) {
                                    {
                                        val selectedSongs = remember(queueSelectedIndices, liveQueue.songs) {
                                            queueSelectedIndices.sorted().mapNotNull { liveQueue.songs.getOrNull(it) }
                                        }
                                        DesktopQueueBulkActionBar(
                                            count = queueSelectedIndices.size,
                                            onSelectAll = {
                                                val upcoming = ((liveQueue.index + 1)..liveQueue.songs.lastIndex).toSet()
                                                queueSelectedIndices = upcoming
                                            },
                                            onAddToPlaylist = {
                                                if (selectedSongs.isNotEmpty()) {
                                                    playlistTarget = null
                                                    playlistTargetSongs = selectedSongs
                                                    playlistTargetSubtitle = "${selectedSongs.size} songs from queue"
                                                }
                                                queueSelecting = false
                                                queueSelectedIndices = emptySet()
                                                queueSelection.close()
                                            },
                                            onDownload = {
                                                selectedSongs.forEach(::downloadSong)
                                                DesktopPlayerHost.showMessage("Queued ${selectedSongs.size} downloads")
                                                queueSelecting = false
                                                queueSelectedIndices = emptySet()
                                                queueSelection.close()
                                            },
                                            onRemove = { removeMultipleFromQueue(queueSelectedIndices) },
                                            onClose = {
                                                queueSelecting = false
                                                queueSelectedIndices = emptySet()
                                                queueSelection.close()
                                            },
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                } else null,
                            )
                            DesktopSidePanel.DETAILS -> DesktopNowPlayingDetailsPanel(
                                song = current,
                                isPlaying = playback.isPlaying,
                                signedIn = youtubeSignedIn,
                                likeStatus = when (current.videoId) {
                                    in likedIds -> LikeStatus.LIKE
                                    in dislikedIds -> LikeStatus.DISLIKE
                                    else -> LikeStatus.INDIFFERENT
                                },
                                onToggleLike = { toggleLike(current) },
                                lyrics = sharedLyrics,
                                lyricsLoading = lyricsLoading,
                                position = playerPosition,
                                queue = liveQueue.songs,
                                queueIndex = liveQueue.index,
                                onShowLyrics = { overlays.sidePanel = DesktopSidePanel.LYRICS },
                                onShowQueue = { overlays.sidePanel = DesktopSidePanel.QUEUE },
                                onPlayQueueIndex = ::playQueueIndex,
                                onOpenArtist = { id, name ->
                                    // Keep Now Playing open while the artist page changes underneath it.
                                    if (id != null) {
                                        openArtist(id, name)
                                    } else {
                                        scope.launch {
                                            YtMusicRepository.findArtistPageId(name).getOrNull()
                                                ?.let { found -> openArtist(found, name) }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
                overlay = {
                    val playerVisible = overlays.nowPlaying && selectedSong != null
                    val playerHaze = remember { HazeState() }
                    val playerBackdrop = rememberLayerBackdrop {
                        drawRect(Color.Black)
                        drawContent()
                    }
                    val reduceBlur = DesktopAppearanceSettings.isBlurReduced()
                    val flyoutOpen = isDesktopFlyoutOpen()
                    val capturePlayerBackdrop = playerVisible && !reduceBlur && (
                        flyoutOpen ||
                        modalPortal.hasEntries ||
                        playerMenuOpen ||
                        overlays.quickSearch ||
                        overlays.shortcuts ||
                        overlays.pipeline ||
                        overlays.listenTogether ||
                        overlays.accounts ||
                        overlays.signIn ||
                        overlays.spotifyImport ||
                        overlays.playlistDialog ||
                        playlistTarget != null
                    )
                    val playerLiquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
                    val capturePlayerUseBackdrop = capturePlayerBackdrop && playerLiquidGlass && isRuntimeShaderSupported()
                    val activeOverlayHaze = if (capturePlayerBackdrop) {
                        playerHaze.takeIf { !capturePlayerUseBackdrop }
                    } else {
                        LocalDesktopHaze.current
                    }
                    val activeOverlayBackdrop = if (capturePlayerBackdrop) {
                        playerBackdrop.takeIf { capturePlayerUseBackdrop }
                    } else {
                        LocalDesktopBackdrop.current
                    }
                    val isCenteredVideo = videoBetaEnabled &&
                        selectedSong?.isVideo == true &&
                        selectedPlayerLayout == com.music.bitchord.data.settings.PlayerLayout.CENTERED
                    DesktopPlayerSheet(
                        modifier = if (capturePlayerBackdrop) {
                            if (capturePlayerUseBackdrop) Modifier.layerBackdrop(playerBackdrop)
                            else Modifier.hazeSource(playerHaze)
                        } else {
                            Modifier
                        },
                        onOpenPip = ::openPip,
                        dragToDismiss = !videoBetaEnabled || selectedSong?.isVideo != true || isCenteredVideo,
                        visible = playerVisible,
                        morphAnchor = if (!oldTopPlayerEnabled) floatingMiniPlayerBounds else null,
                        morphBackdropColor = if (videoBetaEnabled && selectedSong?.isVideo == true) {
                            Color.Black
                        } else {
                            DesktopTheme.palette.floatingPlayerSurface
                        },
                        morphProgressOut = playerMorphProgress,
                        onDismiss = {
                            DesktopWindowMode.exit()
                            overlays.nowPlaying = false
                        },
                    ) { windowWidth, windowHeight ->
                        val current = selectedSong ?: return@DesktopPlayerSheet
                        val playerSong = playerSongWithLinks(current)
                        val bestPartTrack = current.videoId to current.queueEntryId
                        val bestPartDuration = playback.song?.takeIf {
                            (it.videoId to it.queueEntryId) == bestPartTrack
                        }?.let { playback.durationMs } ?: 0L
                        val bestPartStart = if (
                            overlays.nowPlaying && showBestPart && !partyState.controlsLocked &&
                            !(videoBetaEnabled && current.isVideo) &&
                            bestPartDuration >= BestPart.MIN_SONG_MS
                        ) {
                            // The result state is replaced synchronously on a track change. A late
                            // curve can never light up the new track's button. Lyrics reuse the
                            // existing provider request and are only read for this track.
                            val answer = remember(bestPartTrack, current.localUri, current.localPath) {
                                mutableStateOf<BestPartLookupResult?>(null)
                            }
                            LaunchedEffect(answer) {
                                answer.value = BestPartLookupResult(bestPartLookup.heatmap(current, bestPartDuration))
                            }
                            val lines = if (syncedLyrics && lyricsSnapshot.trackId == current.videoId) {
                                sharedLyrics.orEmpty()
                            } else emptyList()
                            remember(answer.value, lines, bestPartDuration) {
                                answer.value?.let { BestPart.startMs(it.heat, lines, bestPartDuration) }
                            }
                        } else null
                        NowPlayingScreen(
                            song = playerSong,
                            isPlaying = playback.isPlaying,
                            isLoading = playbackBuffering,
                            position = playerPosition,
                            durationMs = playback.durationMs,
                            audioVersionSwitching = mediaVersionSwitching,
                            qualityUpgraded = false,
                            queue = liveQueue.songs,
                            queueIndex = liveQueue.index,
                            hasPrevious = liveQueue.hasPrevious,
                            hasNext = liveQueue.hasNext,
                            repeatMode = when (
                                if (phoneRemote.active) {
                                    when (phoneRemote.repeatMode.uppercase()) {
                                        ConnectProtocol.REPEAT_ONE -> DesktopRepeatMode.ONE
                                        ConnectProtocol.REPEAT_ALL -> DesktopRepeatMode.ALL
                                        else -> DesktopRepeatMode.OFF
                                    }
                                } else repeatMode
                            ) {
                                DesktopRepeatMode.OFF -> RepeatModes.OFF
                                DesktopRepeatMode.ONE -> RepeatModes.ONE
                                DesktopRepeatMode.ALL -> RepeatModes.ALL
                            },
                            shuffleEnabled = if (phoneRemote.active) phoneRemote.shuffle else shuffle,
                            autoplayEnabled = if (phoneRemote.active) (phoneRemote.autoplay ?: autoplay) else DesktopAutoplay.enabled(partyState, autoplay),
                            signedIn = youtubeSignedIn,
                            accountName = activeAccount?.name?.takeIf(String::isNotBlank),
                            likeStatus = when (current.videoId) {
                                in likedIds -> LikeStatus.LIKE
                                in dislikedIds -> LikeStatus.DISLIKE
                                else -> LikeStatus.INDIFFERENT
                            },
                            onToggleLike = { toggleLike(current) },
                            onPlayPause = ::togglePlayPauseFromUser,
                            onNext = ::playNext,
                            onPrevious = ::playPrevious,
                            onBlockedControl = {
                                DesktopPlayerHost.showMessage("Only the party host can change playback")
                            },
                            onSeek = ::seekPlayer,
                            onSeekFraction = { fraction ->
                                val duration = if (phoneRemote.active) phoneRemote.effectiveDurationMs() else playbackEngine.state.value.durationMs
                                if (duration > 0) seekPlayer((fraction * duration).toLong())
                            },
                            onToggleShuffle = { setShuffle(!(if (phoneRemote.active) phoneRemote.shuffle else shuffle)) },
                            // The phone's order: off, all, one.
                            onCycleRepeat = {
                                val currentRepeat = if (phoneRemote.active) {
                                    when (phoneRemote.repeatMode.uppercase()) {
                                        ConnectProtocol.REPEAT_ONE -> DesktopRepeatMode.ONE
                                        ConnectProtocol.REPEAT_ALL -> DesktopRepeatMode.ALL
                                        else -> DesktopRepeatMode.OFF
                                    }
                                } else repeatMode
                                setRepeatMode(
                                    when (currentRepeat) {
                                        DesktopRepeatMode.OFF -> DesktopRepeatMode.ALL
                                        DesktopRepeatMode.ALL -> DesktopRepeatMode.ONE
                                        DesktopRepeatMode.ONE -> DesktopRepeatMode.OFF
                                    },
                                )
                            },
                            onToggleAutoplay = {
                                val currentAutoplay = if (phoneRemote.active) (phoneRemote.autoplay ?: autoplay) else DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay)
                                setAutoplay(!currentAutoplay)
                            },
                            onJumpTo = ::playQueueIndex,
                            onRemoveFromQueue = ::removeFromQueue,
                            onMoveInQueue = ::moveInQueue,
                            onClearQueue = ::clearQueue,
                            onOpenMenu = { playerMenuOpen = true },
                            onOpenAlbum = { id ->
                                overlays.nowPlaying = false
                                openAlbum(id)
                            },
                            // The lead credit carries the track's own channel
                            // id and opens straight away; anyone else on the
                            // line has no id, so the page is found from the
                            // name — and only when the answer is that name
                            // exactly, so a fragment like "2115" opens nothing
                            // rather than White 2115.
                            onOpenArtist = { id, name ->
                                // Close immediately on a tap, even if this credit needs a
                                // network lookup. The full-window sheet is not OS fullscreen.
                                // The separate Now Playing Details panel remains unchanged.
                                dismissExpandedPlayerForNavigation()
                                if (id != null) {
                                    openArtist(id, name)
                                } else {
                                    scope.launch {
                                        YtMusicRepository.findArtistPageId(name).getOrNull()
                                            ?.let { found -> openArtist(found, name) }
                                    }
                                }
                            },
                            onOpenPlaybackSource = {
                                val id = playerSong.playbackSourceId
                                overlays.nowPlaying = false
                                if (playerSong.playbackSourceType == PlaybackSourceType.BROWSE && id != null) {
                                    openAlbum(id)
                                }
                            },
                            onListenTogether = {
                                overlays.nowPlaying = false
                                overlays.listenTogether = true
                            },
                            lyrics = sharedLyrics,
                            lyricsSource = sharedLyricsSource,
                            lyricsProviderStates = providerStates,
                            onSelectLyricsProvider = { source -> selectedSong?.let { lyricsOnly = it.videoId to source.label } },
                            lyricsUnavailable = sharedLyricsUnavailable,
                            lyricsOffsetOpen = false,
                            onDismissLyricsOffset = {},
                            windowWidth = windowWidth,
                            windowHeight = windowHeight,
                            bestPartStartMs = bestPartStart,
                            onBestPartSeek = { target ->
                                val active = playbackEngine.state.value.song
                                // A queued click and engine hand-off can cross before composition
                                // catches up. Never send this track's timestamp to its successor.
                                if (active != null &&
                                    (active.videoId to active.queueEntryId) == bestPartTrack &&
                                    selectedSong?.let { (it.videoId to it.queueEntryId) == bestPartTrack } == true
                                ) seekPlayer(target)
                            },
                        )
                        if (playerMenuOpen) {
                            // Where the player's "…" sits: the right column's credits row, at
                            // the right edge of the centred two-column layout.
                            val columnEdge = if (
                                videoBetaEnabled &&
                                current.isVideo &&
                                selectedPlayerLayout != com.music.bitchord.data.settings.PlayerLayout.CENTERED &&
                                windowWidth >= 560.dp &&
                                windowHeight >= 420.dp
                            ) {
                                val sidebarWidth = com.music.bitchord.ui.player.desktopVideoSidebarWidth(windowWidth - 56.dp)
                                windowWidth / 2 - sidebarWidth - 28.dp - 24.dp - 18.dp
                            } else minOf(windowWidth, 1100.dp) / 2 - 47.dp
                            Box(
                                Modifier
                                    .align(Alignment.Center)
                                    .offset(x = columnEdge)
                                    .size(34.dp),
                            ) {
                                CompositionLocalProvider(
                                    LocalDesktopMenuHorizontalBias provides (-220).dp,
                                    LocalDesktopHaze provides activeOverlayHaze,
                                    LocalDesktopBackdrop provides activeOverlayBackdrop,
                                ) {
                                    playerTrackMenu(current, onDismiss = { playerMenuOpen = false })
                                }
                            }
                        }
                    }
                    if (!overlays.nowPlaying || selectedSong == null) {
                        MixViewOverlay(hazeState = fullSearchHaze)
                    }
                    val message by DesktopPlayerHost.messages.collectAsState()
                    LaunchedEffect(message) {
                        if (message != null) {
                            delay(2_500)
                            DesktopPlayerHost.messages.value = null
                        }
                    }
                    message?.let { text ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                            Text(
                                text = text,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(start = 16.dp, end = 16.dp, bottom = if (overlays.nowPlaying) 36.dp else 104.dp)
                                    .widthIn(max = 560.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                        }
                    }
                    playback.error?.takeIf { !playback.isLoading && !playback.isPlaying }?.let { message ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                            Text(
                                text = message,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(start = 16.dp, end = 16.dp, bottom = if (overlays.nowPlaying) 36.dp else 104.dp)
                                    .widthIn(max = 560.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.84f))
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                    CompositionLocalProvider(
                        LocalInsideDesktopModalPortal provides true,
                        LocalDesktopHaze provides activeOverlayHaze,
                        LocalDesktopBackdrop provides activeOverlayBackdrop,
                    ) {
                    DesktopConnectPairApprovalDialog()
                    if (overlays.accounts) {
                        DesktopAccountSelector(
                            accounts = accounts,
                            activeAccountId = activeAccountId,
                            activeProfileId = activeProfileId,
                            busy = signInBusy != null,
                            onSelect = { account, profile ->
                                scope.launch {
                                    restoreAccount.await()
                                    DesktopAccounts.select(account.accountId, profile.profileId)
                                    activeAccountId = account.accountId
                                    activeProfileId = profile.profileId
                                }
                            },
                            onAddAccount = { overlays.accounts = false; overlays.signIn = true },
                            onRemoveAccount = { account ->
                                scope.launch {
                                    restoreAccount.await()
                                    accounts = withContext(Dispatchers.IO) {
                                        DesktopAccounts.remove(account.accountId)
                                        DesktopAccounts.accounts()
                                    }
                                    activeAccountId = DesktopAccounts.activeAccountId()
                                    activeProfileId = DesktopAccounts.activeProfileId()
                                }
                            },
                            onOpenSettings = { openSettings() },
                            onDismiss = { overlays.accounts = false },
                        )
                    }

                    if (overlays.signIn) {
                        DesktopSignInDialog(
                            busy = signInBusy,
                            error = signInError,
                            interactiveBrowser = interactiveSignInBrowser,
                            webSignInAvailable = DesktopWebSignIn.available,
                            onWebSignIn = {
                                browserSignInJob?.cancel()
                                browserSignInJob = scope.launch {
                                    signInError = null
                                    signInBusy = "In-app YouTube Music"
                                    try {
                                        val cookie = DesktopWebSignIn.captureYouTube()
                                        // Use the same verified account/session code as the existing
                                        // Chrome/Edge path (including multi-profile selection).
                                        signIn(cookie, "In-app YouTube Music")
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        signInError = failure.message ?: "Could not complete in-app sign-in."
                                    } finally {
                                        signInBusy = null
                                        browserSignInJob = null
                                    }
                                }
                            },
                            onBrowserSignIn = { browser ->
                                browserSignInJob?.cancel()
                                browserSignInJob = scope.launch {
                                    signInError = null
                                    signInBusy = browser.label
                                    try {
                                        val cookie = DesktopBrowserSignIn.capture(browser)
                                        signIn(cookie, browser.label)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        signInError = failure.message ?: "Could not complete browser sign-in."
                                    } finally {
                                        signInBusy = null
                                        browserSignInJob = null
                                    }
                                }
                            },
                            onImport = { profile ->
                                scope.launch {
                                    when (val found = withContext(Dispatchers.IO) { DesktopBrowserCookies.read(profile) }) {
                                        is DesktopBrowserCookies.Result.Session ->
                            signIn(found.cookie, profile.label, profile.database.toString())
                                        DesktopBrowserCookies.Result.SignedOut ->
                                            signInError = "${profile.label} is not signed in."
                                        is DesktopBrowserCookies.Result.Unavailable ->
                                            signInError = "${profile.label}: ${found.reason}."
                                    }
                                }
                            },
                            onPaste = { pasted ->
                                scope.launch {
                                    if (!DesktopBrowserCookies.hasSigningSecret(pasted)) {
                                        signInError = "That cookie has no signing secret in it — copy the whole header."
                                    } else {
                                        signIn(pasted, "the cookie you pasted")
                                    }
                                }
                            },
                            onDismiss = {
                                browserSignInJob?.cancel()
                                overlays.signIn = false
                                signInError = null
                            },
                        )
                    }
                    if (overlays.spotifyImport) {
                        DesktopSpotifyImportDialog(
                            onImport = ::importSpotifyPlaylist,
                            onDismiss = { overlays.spotifyImport = false },
                        )
                    }
                    artistPickerTarget?.let { (target, fromPlayer) ->
                        DesktopArtistPickerDialog(
                            song = target,
                            artists = target.openableArtists(),
                            onPick = { artist ->
                                artistPickerTarget = null
                                artist.browseId?.let { id ->
                                    if (fromPlayer) openArtistFromPlayer(id, artist.name)
                                    else openArtist(id, artist.name)
                                }
                            },
                            onDismiss = { artistPickerTarget = null },
                        )
                    }
                    if (overlays.playlistDialog || playlistTarget != null || playlistTargetSongs.isNotEmpty()) {
                        val seeds = activePlaylistSongs()
                        DesktopPlaylistDialog(
                            song = playlistTarget ?: seeds.firstOrNull(),
                            songs = seeds,
                            headerSubtitle = playlistTargetSubtitle,
                            accountPlaylists = accountPlaylists,
                            localPlaylists = playlists,
                            signedIn = youtubeSignedIn,
                            canUseAccount = seeds.all { DesktopSearchClient.isVideoId(it.videoId) },
                            busy = playlistBusy,
                            error = playlistError,
                            onPickAccount = ::addToAccountPlaylist,
                            onPickLocal = ::addToPlaylist,
                            onCreate = ::createPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    if (overlays.rename) {
                        DesktopRenamePlaylistDialog(
                            current = openedCollection?.title.orEmpty(),
                            busy = playlistBusy,
                            error = playlistError,
                            onRename = ::renameOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    if (overlays.delete) {
                        DesktopDeletePlaylistDialog(
                            title = openedCollection?.title.orEmpty(),
                            busy = playlistBusy,
                            error = playlistError,
                            onDelete = ::deleteOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    overlays.playlistDownloadRemoval?.let { record ->
                        DesktopPlaylistRemovalDialog(
                            record = record,
                            onChoice = { choice ->
                                overlays.playlistDownloadRemoval = null
                                removePlaylistDownload(record, choice)
                            },
                            onDismiss = { overlays.playlistDownloadRemoval = null },
                        )
                    }
                    if (overlays.downloadManager) {
                        DesktopDownloadManagerDialog(onDismiss = { overlays.downloadManager = false })
                    }
                    if (overlays.lastfmLogin) {
                        DesktopLastfmLoginDialog(onDismiss = { overlays.lastfmLogin = false })
                    }
                    if (overlays.listenBrainzToken) {
                        DesktopListenBrainzTokenDialog(onDismiss = { overlays.listenBrainzToken = false })
                    }
                    if (overlays.discordToken) {
                        DesktopDiscordTokenDialog(onDismiss = { overlays.discordToken = false })
                    }
                    if (overlays.homeLayout) {
                        val currentShelves = (homeState as? UiState.Success<List<HomeShelf>>)?.data.orEmpty()
                        DesktopHomeLayoutDialog(
                            currentLayout = DesktopContentPreferences.homeLayout,
                            shelves = currentShelves,
                            includeTopPicks = !DesktopContentPreferences.hideTopPicks,
                            includeMoods = !DesktopContentPreferences.hideHomeMoods,
                            includeSpeedDial = DesktopContentPreferences.homeSpeedDial,
                            onSave = DesktopContentPreferences::updateHomeLayout,
                            onDismiss = { overlays.homeLayout = false },
                        )
                    }
                    if (overlays.listenTogether) {
                        DesktopListenTogetherDialog(
                            autoplayEnabled = autoplay,
                            onDismiss = { overlays.listenTogether = false },
                        )
                    }
                    overlays.audioOutputAnchor?.let { anchor ->
                        DesktopAudioOutputMenu(anchor = anchor, onDismiss = { overlays.audioOutputAnchor = null })
                    }
                    if (overlays.pipeline) {
                        DesktopAudioPipelineDialog(
                            format = playback.streamFormat,
                            sourceName = playback.streamSourceId?.let { id ->
                                sourceConfigs.firstOrNull { it.id == id }?.displayName
                            },
                            pipeline = playbackEngine.pipeline(),
                            onDismiss = { overlays.pipeline = false },
                        )
                    }
                    if (overlays.shortcuts) {
                        DesktopKeyboardShortcutsModal(onDismiss = { overlays.shortcuts = false })
                    }
                    if (overlays.quickSearch) {
                        DesktopQuickSearch(
                            controller = quickSearchState,
                            focusRequester = quickSearchFocusRequester,
                            onSelect = { selectQuickSearchResult(it, keepOpen = false) },
                            onSearchAll = ::openQuickSearchInFullSearch,
                            onDismiss = ::dismissQuickSearch,
                        )
                    }
                    modalPortal.Content()
                    if (showFirstLaunchWelcome) {
                        DesktopWelcomeScreen(
                            // Preserve existing sign-ins on an upgrade or a second portable copy.
                            youtubeConnected = accounts.isNotEmpty(),
                            spotifyConnected = spotifyCanvasCookie.isNotBlank(),
                            busy = welcomeBusy,
                            error = welcomeError,
                            onYouTube = {
                                if (welcomeBusy == null) {
                                    welcomeBusy = "youtube"
                                    welcomeError = null
                                    scope.launch {
                                        try {
                                            // Reuse the account verification and session storage
                                            // from the existing Settings sign-in path.
                                            val browser = interactiveSignInBrowser
                                            val cookie = if (browser != null) {
                                                DesktopBrowserSignIn.capture(browser)
                                            } else {
                                                DesktopWebSignIn.captureYouTube()
                                            }
                                            signIn(cookie, browser?.label ?: "YouTube Music")
                                            if (signInError != null || accounts.isEmpty()) {
                                                welcomeError = signInError ?: "Could not connect YouTube Music."
                                            }
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            welcomeError = "YouTube Music sign-in was cancelled. You can retry."
                                        } catch (failure: Exception) {
                                            welcomeError = failure.message ?: "Could not connect YouTube Music."
                                        } finally {
                                            welcomeBusy = null
                                        }
                                    }
                                }
                            },
                            onSpotify = {
                                if (welcomeBusy == null) {
                                    welcomeBusy = "spotify"
                                    welcomeError = null
                                    scope.launch {
                                        try {
                                            // Same embedded-browser sign-in already used for
                                            // Spotify under Settings > Account & Integration.
                                            val cookie = DesktopWebSignIn.captureSpotify()
                                            check(cookie.isNotBlank()) { "Spotify did not return a session." }
                                            DesktopSpotifyToken.setCookie(cookie)
                                            DesktopSpotifyLibraryAuth.invalidate()
                                            DesktopSpotifyLibraryAuth.warmTokens()
                                            spotifyCanvasCookie = cookie
                                            spotifyReloads++
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            welcomeError = "Spotify sign-in was cancelled. You can retry."
                                        } catch (failure: Exception) {
                                            welcomeError = failure.message ?: "Could not connect Spotify."
                                        } finally {
                                            welcomeBusy = null
                                        }
                                    }
                                }
                            },
                            onFinish = {
                                if (welcomeBusy == null) {
                                    try {
                                        DesktopWelcomeOnboarding.complete(welcomeLaunch)
                                        showFirstLaunchWelcome = false
                                        welcomeError = null
                                    } catch (failure: Exception) {
                                        welcomeError = "Could not save welcome status. Please retry."
                                    }
                                }
                            },
                        )
                    }
                    // The update dialog is a scene-level DesktopDialogPanel
                    // (unlike the previous native AlertDialog), so it must be
                    // composed LAST in the DesktopFrame overlay. Composing it
                    // before DesktopFrame lets the page receive the pointer
                    // events and makes View update appear unresponsive.
                        updater?.let { service ->
                            DesktopUpdateDialog(service) {
                                playbackService.awaitRestored()
                                val ownQueue = if (DesktopListenTogether.state.value.inParty) null else liveQueue.songs.toList() to liveQueue.index
                                val savedHistory = history.toList()
                                desktopUpdateShutdown.finish {
                                    ownQueue?.let { (songs, index) ->
                                        persistence.saveQueue(songs, index)
                                    }
                                    persistence.saveHistory(savedHistory)
                                    persistence.preferences.flush()
                                    DesktopMusicVideo.stop()
                                    playbackEngine.shutdown() // Existing bounded 2-second audio-thread join.
                                    DesktopWindowsMedia.stop()
                                    DesktopWindowsTaskbarControls.stop()
                                }
                                exitProcess(0)
                            }
                        }
                    DesktopDacVolumeHudOverlay()
                    DesktopToastHost()
                    }
                },
            ) { contentPadding ->
                // Desktop pages start at the same top edge as Library. Only preserve space for the
                // floating player/navigation bar at the bottom in compact windows.
                val sharedPagePadding = PaddingValues(bottom = contentPadding.calculateBottomPadding())
                val outerScrolling = LocalArtworkScrolling.current
                val occludedScrolling = remember(outerScrolling, playerOccludesBackgroundState) {
                    { outerScrolling() || playerOccludesBackgroundState.value }
                }
                val linuxImmersive = LocalDesktopLinuxImmersive.current
                val linuxHeaderActive = linuxImmersive.active && !oldTopPlayerEnabled
                CompositionLocalProvider(
                    LocalPullToRefreshEnabled provides false,
                    LocalShelfRowChrome provides DesktopShelfRowChrome,
                    LocalArtworkScrolling provides occludedScrolling,
                ) {
                DesktopPointerMenuHost<DesktopPageSongMenuTarget>(
                    menu = { target, onDismiss ->
                        val song = target.song
                        // Home shelves carry titles but not album/artist browse IDs. Resolve only
                        // the clicked track, while its menu is mounted, never the whole feed.
                        val menuSong = if (target.fromHome) {
                            var resolved by remember(song, activeAccountId, activeProfileId) {
                                mutableStateOf(song)
                            }
                            LaunchedEffect(song, activeAccountId, activeProfileId) {
                                resolved = song.withDesktopHomeMenuLinks { videoId ->
                                    withTimeoutOrNull(PLAYER_METADATA_TIMEOUT_MS) {
                                        DesktopSearchClient.trackLinks(videoId).getOrNull()
                                    }
                                }
                            }
                            resolved
                        } else song
                        DesktopSongMenuFor(
                            song = menuSong,
                            liked = song.videoId in likedIds,
                            actions = songActionsFor(song),
                            onToggleLike = { toggleLike(song) },
                            onRevertToOriginal = null,
                            onUpgradeQuality = null,
                            onDismiss = onDismiss,
                            showSleepTimer = !target.fromHome,
                        )
                    },
                ) { openTarget ->
                val openMenu: (Song) -> Unit = remember(openTarget) {
                    { song -> openTarget(DesktopPageSongMenuTarget(song)) }
                }
                pageMenu = openMenu
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press && event.buttons.isBackPressed) goBack()
                                }
                            }
                        },
                ) {
                    when {
                        // Settings and its pages stand in for the page, held to the width the
                        // Settings card had. Its prompts are still cards, over the page.
                        overlays.settingsPage != null -> Box(
                            Modifier.fillMaxSize(),
                        ) {
                            val page = requireNotNull(overlays.settingsPage)
                            val stateKey = "$settingsSession:${page.name}"
                            settingsPageState.SaveableStateProvider(stateKey) {
                                DesktopSettingsPageTransition {
                                    CompositionLocalProvider(
                                        LocalDesktopPanelIsPage provides true,
                                        LocalDesktopSettingsBack provides if (page == DesktopSettingsPage.MAIN) null else ::goBack,
                                    ) {
                                        when (page) {
                                            DesktopSettingsPage.EQUALIZER -> DesktopEqualizerDialog(onDismiss = ::goBack)
                                            DesktopSettingsPage.AUDIO_OUTPUT -> DesktopAudioOutputPage()
                                            DesktopSettingsPage.WINDOWS_AUDIO_CONFIGURATION -> DesktopWindowsAudioConfigurationPage()
                                            DesktopSettingsPage.LISTEN_TOGETHER -> DesktopListenTogetherDialog(
                                                autoplayEnabled = autoplay,
                                                onDismiss = ::goBack,
                                            )
                                            DesktopSettingsPage.CONNECT -> DesktopConnectDialog(onDismiss = ::goBack)
                                            DesktopSettingsPage.LYRICS_SOURCES -> DesktopLyricsSourcesDialog(
                                                order = lyricsOrder,
                                                enabled = lyricsOn,
                                                prioritizeSyllables = prioritizeSyllables,
                                                onReorder = {
                                                    lyricsOrder = it
                                                    persistence.saveLyricsSourceOrder(it)
                                                },
                                                onToggle = { name ->
                                                    lyricsOn = if (name in lyricsOn) lyricsOn - name else lyricsOn + name
                                                    persistence.saveLyricsEnabledSources(lyricsOn)
                                                },
                                                onPrioritizeSyllables = {
                                                    prioritizeSyllables = it
                                                    persistence.saveBoolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, it)
                                                },
                                                onReset = {
                                                    lyricsOrder = DesktopLyricsClient.sources.map { it.name }
                                                    lyricsOn = lyricsOrder.toSet()
                                                    prioritizeSyllables = false
                                                    persistence.saveLyricsSourceOrder(lyricsOrder)
                                                    persistence.saveLyricsEnabledSources(lyricsOn)
                                                    persistence.saveBoolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false)
                                                },
                                                onDismiss = ::goBack,
                                            )
                                            DesktopSettingsPage.TRANSLATION_LANGUAGE -> DesktopTranslationLanguageDialog(onDismiss = ::goBack)
                                            DesktopSettingsPage.SPOTIFY_CANVAS -> DesktopSpotifyAccountPage(
                                                bottomScrollInset = contentPadding.calculateBottomPadding(),
                                                connected = spotifyCanvasCookie.isNotBlank(),
                                                onDismiss = ::goBack,
                                                onSaved = { cookie ->
                                                    spotifyCanvasCookie = cookie
                                                    DesktopSpotifyLibraryAuth.invalidate()
                                                    if (cookie.isNotBlank()) DesktopSpotifyLibraryAuth.warmTokens()
                                                    // Even reconnecting to the same account must retry.
                                                    spotifyReloads++
                                                },
                                                onDisconnect = {
                                                    DesktopSpotifyToken.setCookie("")
                                                    DesktopSpotifyLibraryAuth.invalidate()
                                                    spotifyCanvasCookie = ""
                                                    spotifyPlaylists = emptyList()
                                                    spotifyLoadedCookie = null
                                                    spotifyError = null
                                                    spotifyLoading = false
                                                    spotifyReloads++
                                                    if (openedCollection?.browseId?.startsWith(SPOTIFY_PAGE_PREFIX) == true) {
                                                        openedCollection = null
                                                    }
                                                    DesktopPlayerHost.showMessage("Spotify disconnected. YouTube Music playback is unchanged.")
                                                },
                                            )
                                            DesktopSettingsPage.INTEGRATIONS -> DesktopIntegrationsPage(
                                                bottomScrollInset = contentPadding.calculateBottomPadding(),
                                                youtubeSignedIn = youtubeSignedIn,
                                                youtubeAccountName = activeAccount?.name?.takeIf(String::isNotBlank),
                                                spotifyConnected = spotifyCanvasCookie.isNotBlank(),
                                                onOpenYouTube = { overlays.accounts = true },
                                                onOpenSpotify = { openSettingsPage(DesktopSettingsPage.SPOTIFY_CANVAS) },
                                                onOpenDiscord = { openSettingsPage(DesktopSettingsPage.DISCORD_INTEGRATION) },
                                                onOpenLastfm = { overlays.lastfmLogin = true },
                                                onOpenListenBrainz = { overlays.listenBrainzToken = true },
                                            )
                                            DesktopSettingsPage.DISCORD_INTEGRATION -> DesktopDiscordIntegrationPage(
                                                bottomScrollInset = contentPadding.calculateBottomPadding(),
                                                song = playback.song,
                                                position = playerPosition,
                                                durationMs = playback.durationMs,
                                                onOpenDiscordToken = { overlays.discordToken = true },
                                            )
                                            DesktopSettingsPage.DRIVE_BACKUP -> DesktopDriveBackupPage(
                                                listState = settingsScroll.forPage(DesktopSettingsPage.DRIVE_BACKUP),
                                                bottomScrollInset = contentPadding,
                                                onOpenDevices = { openSettingsPage(DesktopSettingsPage.DRIVE_DEVICES) },
                                            )
                                            DesktopSettingsPage.DRIVE_DEVICES -> DesktopDriveDevicesPage(
                                                listState = settingsScroll.forPage(DesktopSettingsPage.DRIVE_DEVICES),
                                                bottomScrollInset = contentPadding,
                                            )
                                            DesktopSettingsPage.LICENSES -> DesktopLicensesPage()
                                            DesktopSettingsPage.NETWORK -> DesktopProxySettingsPage(
                                                bottomScrollInset = contentPadding.calculateBottomPadding(),
                                            )
                                            else -> DesktopSettingsScreen(
                                                page = page,
                                                bottomScrollInset = contentPadding.calculateBottomPadding(),
                                                onOpenPage = ::openSettingsPage,
                                                onBack = ::goBack,
                                                scroll = settingsScroll,
                                                updater = updater,
                                                query = settingsQuery,
                                                onQueryChange = {
                                                    settingsQuery = it
                                                    settingsScroll.results.requestScrollToItem(0)
                                                },
                                                autoplay = autoplay,
                                                onAutoplayChange = ::setAutoplay,
                                                automix = automix,
                                                onAutomixChange = { setAutomix(it) },
                                                automixArtwork = automixArtwork,
                                                onAutomixArtworkChange = {
                                                    DesktopPlayerSettings.skipArtworkThrough =
                                                        DesktopPlayerHost.autoMixVisual.value?.pair?.generation ?: 0
                                                    automixArtwork = it
                                                    persistence.saveBoolean("automix_artwork", it)
                                                },
                                                automixMiniArtwork = automixMiniArtwork,
                                                onAutomixMiniArtworkChange = {
                                                    DesktopPlayerSettings.skipMiniArtworkThrough =
                                                        DesktopPlayerHost.autoMixVisual.value?.pair?.generation ?: 0
                                                    automixMiniArtwork = it
                                                    persistence.saveBoolean("automix_mini_artwork", it)
                                                },
                                                automixDuration = automixDuration,
                                                onAutomixDurationChange = {
                                                    automixDuration = it
                                                    persistence.saveString("automix_duration", it.name)
                                                },
                                                automixPerformance = automixPerformance,
                                                onAutomixPerformanceChange = {
                                                    automixPerformance = it
                                                    persistence.saveString("automix_performance", it.name)
                                                },
                                                shuffle = shuffle,
                                                onShuffleChange = ::setShuffle,
                                                repeatMode = repeatMode,
                                                onRepeatModeChange = ::setRepeatMode,
                                                playbackSpeed = playbackSpeed,
                                                onPlaybackSpeedChange = {
                                                    playbackSpeed = it
                                                    persistence.saveString("playback_speed", it.toString())
                                                },
                                                crossfadeSeconds = crossfadeSeconds,
                                                onCrossfadeSecondsChange = {
                                                    crossfadeSeconds = it
                                                    persistence.saveString("crossfade_seconds", it.toString())
                                                },
                                                animatedCanvas = animatedCanvas,
                                                showNerdStats = showNerdStats,
                                                showBestPart = showBestPart,
                                                onShowBestPartChange = {
                                                    showBestPart = it
                                                    persistence.saveBoolean("show_best_part", it)
                                                },
                                                fullBleedArtwork = fullBleedArtwork,
                                                onAnimatedCanvasChange = {
                                                    animatedCanvas = it
                                                    persistence.saveBoolean("animated_canvas", it)
                                                },
                                                spotifyCanvasReady = spotifyCanvasCookie.isNotBlank(),
                                                dontRepeatSuggestions = dontRepeatSuggestions,
                                                onDontRepeatSuggestionsChange = {
                                                    dontRepeatSuggestions = it
                                                    persistence.saveBoolean(KEY_DONT_REPEAT_SUGGESTIONS, it)
                                                },
                                                onChooseLocalMusicFolder = { onChosen ->
                                                    DesktopLocalMusic.chooseFolder()?.let { chosen ->
                                                        DesktopLocalMusic.setFolder(chosen)
                                                        onChosen()
                                                        localMusicRevision++
                                                    }
                                                },
                                                onLocalMusicFolderChanged = { localMusicRevision++ },
                                                filterNonMusicAudio = filterNonMusicAudio,
                                                onFilterNonMusicAudioChange = {
                                                    filterNonMusicAudio = it
                                                    persistence.saveBoolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, it)
                                                    // The scan's result changes with it, so it has to be taken again.
                                                    localMusicRevision++
                                                },
                                                syncedLyrics = syncedLyrics,
                                                onSyncedLyricsChange = {
                                                    syncedLyrics = it
                                                    persistence.saveBoolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, it)
                                                },
                                                lyricsBlur = lyricsBlur,
                                                onLyricsBlurChange = {
                                                    lyricsBlur = it
                                                    persistence.saveBoolean(DesktopLyricsClient.KEY_LYRICS_BLUR, it)
                                                },
                                                enabledLyricsSources = DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn),
                                                onShowNerdStatsChange = {
                                                    showNerdStats = it
                                                    persistence.saveBoolean("show_nerd_stats", it)
                                                },
                                                onFullBleedArtworkChange = {
                                                    fullBleedArtwork = it
                                                    persistence.saveBoolean("full_bleed_artwork", it)
                                                },
                                                spatialAudio = spatialAudio,
                                                onSpatialAudioChange = {
                                                    spatialAudio = it
                                                    persistence.saveBoolean("spatial_audio", it)
                                                },
                                                dolbyAtmos = dolbyAtmos,
                                                onDolbyAtmosChange = {
                                                    dolbyAtmos = it
                                                    DesktopAddonSettings.dolbyAtmosEnabled = it
                                                    persistence.saveBoolean("dolby_atmos", it)
                                                    DesktopAddonSource.clearCompletedTrackCalls()
                                                },
                                                skipSilence = skipSilence,
                                                onSkipSilenceChange = {
                                                    skipSilence = it
                                                    persistence.saveBoolean("skip_silence", it)
                                                },
                                                outputPrecision = outputPrecision,
                                                onOutputPrecisionChange = {
                                                    outputPrecision = it
                                                    persistence.saveString("output_precision", it)
                                                },
                                                outputSummary = playbackEngine.outputSummary(),
                                                trayIconEnabled = trayIconEnabled,
                                                closeToTray = closeToTray,
                                                onCloseToTrayChange = {
                                                    closeToTray = it
                                                    persistence.saveBoolean("close_to_tray", it)
                                                },
                                                onTrayIconChange = {
                                                    trayIconEnabled = it
                                                    persistence.saveBoolean("tray_icon", it)
                                                },
                                                downloadQuality = downloadQuality,
                                                onDownloadQualityChange = {
                                                    downloadQuality = it
                                                    persistence.saveString("download_quality", it)
                                                },
                                                downloadLyricsWithSongs = downloadLyricsWithSongs,
                                                onDownloadLyricsWithSongsChange = {
                                                    downloadLyricsWithSongs = it
                                                    persistence.saveBoolean(DesktopDownloadAssets.KEY_DOWNLOAD_LYRICS, it)
                                                },
                                                downloadAnimatedSongArt = downloadAnimatedSongArt,
                                                onDownloadAnimatedSongArtChange = {
                                                    downloadAnimatedSongArt = it
                                                    persistence.saveBoolean(DesktopDownloadAssets.KEY_DOWNLOAD_ANIMATED_ART, it)
                                                },
                                                audioQuality = audioQuality,
                                                onAudioQualityChange = {
                                                    audioQuality = it
                                                    persistence.saveAudioQuality(it)
                                                },
                                                sleepAfterTrack = sleepAfterTrack,
                                                sleepRemainingMs = sleepRemainingMs,
                                                onSleepTimerCycle = ::cycleSleepTimer,
                                                sourceConfigs = sourceConfigs,
                                                sourceStatus = sourceStatus,
                                                onSourceEnabledChange = { config, enabled ->
                                                    val next = sourceConfigs.map {
                                                        if (it.id == config.id && it.kind != DesktopSourceKind.YOUTUBE) {
                                                            it.copy(enabled = enabled)
                                                        } else {
                                                            it
                                                        }
                                                    }
                                                    persistence.saveSourceConfigs(next)
                                                    sourceConfigs = persistence.sourceConfigs()
                                                    DesktopModuleSource.reload()
                                                },
                                                onSaveSource = { saved ->
                                                    // Replaced by id, so any number of addons can be configured.
                                                    val without = sourceConfigs.filterNot {
                                                        it.id == saved.id ||
                                                            (saved.kind == DesktopSourceKind.CUSTOM_MODULE &&
                                                                it.kind == DesktopSourceKind.CUSTOM_MODULE)
                                                    }
                                                    persistence.saveSourceConfigs((without + saved).inSourceOrder())
                                                    sourceConfigs = persistence.sourceConfigs()
                                                    // Whatever was held for this entry describes a server that may no
                                                    // longer be the one selected.
                                                    DesktopAddonSource.forget(saved.id)
                                                    DesktopModuleSource.reload()
                                                },
                                                onRemoveSource = { config ->
                                                    if (config.isUserAdded) {
                                                        persistence.saveSourceConfigs(sourceConfigs.filterNot { it.id == config.id })
                                                        sourceConfigs = persistence.sourceConfigs()
                                                        DesktopAddonSource.forget(config.id)
                                                        DesktopModuleSource.reload()
                                                    }
                                                },
                                                onMoveSource = { config, delta ->
                                                    val next = moveUserSource(sourceConfigs, config.id, delta)
                                                    persistence.saveSourceConfigs(next)
                                                    sourceConfigs = persistence.sourceConfigs()
                                                },
                                                onTestSource = { candidate ->
                                                    sourceStatus = sourceStatus + (candidate.id to "Checking source…")
                                                    scope.launch {
                                                        val health = if (candidate.kind == DesktopSourceKind.ADDON) {
                                                            DesktopAddonSource.health(candidate)
                                                        } else {
                                                            DesktopModuleSource.health(candidate)
                                                        }
                                                        health.fold(
                                                            onSuccess = { sourceStatus = sourceStatus + (candidate.id to it) },
                                                            onFailure = {
                                                                sourceStatus = sourceStatus +
                                                                    (candidate.id to (it.message ?: "Source unavailable"))
                                                            },
                                                        )
                                                    }
                                                },
                                                onOpenReplay = {
                                                    overlays.settingsPage = null
                                                    overlays.replay = true
                                                },
                                                onCustomizeHome = { overlays.homeLayout = true },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        overlays.replay -> DesktopReplayPage(
                            summary = replaySummary,
                            period = replayPeriod,
                            holder = replayHolder,
                            onPeriodChange = { replayPeriod = it },
                            onPlaySong = { playSong(it) },
                            onOpenArtist = ::openArtistByName,
                            contentPadding = contentPadding,
                            onBack = { overlays.replay = false },
                        )
                        openedBrowse != null -> DesktopShelfBrowsePage(
                            title = openedBrowse!!.title,
                            state = browseState,
                            onItemClick = { item -> openShelfItem(item, openedBrowse?.title) },
                            onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onRetry = { browseReloads++ },
                            contentPadding = sharedPagePadding,
                            canGoBack = navHistory.isNotEmpty(),
                            onBack = ::goBack,
                        )
                        openedArtist != null -> DesktopArtistPage(
                            state = artistState,
                            fallbackName = openedArtist!!.name,
                            artistBrowseId = openedArtist!!.browseId,
                            currentSong = playback.song,
                            isPlaying = playback.isPlaying,
                            onRetry = {
                                artistState = UiState.Loading
                                artistReloads++
                            },
                            onPlaySongs = { songs, index ->
                                playSongs(songs, index, openedArtist?.let { artistSource(it) })
                            },
                            onShuffle = { songs ->
                                playSongs(songs, 0, openedArtist?.let { artistSource(it) })
                            },
                            onOpenMenu = { song -> openMenu(song) },
                            onShelfItemClick = ::openShelfItem,
                            // A channel subscription is the account's, so a guest is never shown
                            // the button.
                            onToggleSubscription = if (youtubeSignedIn) ::toggleSubscription else null,
                            onBackdropColor = { artistBackdropColor = it },
                            onBack = ::goBack,
                            canGoBack = navHistory.isNotEmpty(),
                            contentPadding = contentPadding,
                        )
                        openedCollection?.loading == true -> DesktopPageScaffold(contentPadding) {
                            Box(Modifier.fillMaxSize()) {
                                val error = collectionError
                                if (error != null) {
                                    DesktopErrorPage(error) { collectionReloads++ }
                                } else {
                                    val title = openedCollection?.title.orEmpty()
                                    DesktopLoadingPage(if (title.isBlank()) "Loading…" else "Loading $title…")
                                }
                            }
                        }
                        openedCollection != null -> DesktopCollectionPage(
                            collection = openedCollection!!,
                            loadingMore = collectionLoadingMore,
                            onLoadMore = ::loadMoreCollectionSongs,
                            onRename = { overlays.rename = true }.takeIf { openedCollection?.owned == true },
                            onShare = openedCollection
                                ?.takeIf { it.type == BrowseType.ALBUM || it.type == BrowseType.PLAYLIST }
                                ?.let { collection -> { shareCollection(collection) } },
                            onDelete = { overlays.delete = true }.takeIf { openedCollection?.owned == true },
                            onRemoveFromPlaylist = ::removeFromOpenPlaylist
                                .takeIf { openedCollection?.owned == true },
                            likedIds = likedIds,
                            onPlaySongs = { songs, index ->
                                playSpotifyOrYoutubeSongs(songs, index, openedCollection?.let { collectionSource(it) })
                            },
                            onShuffle = { songs ->
                                playSpotifyOrYoutubeSongs(songs.shuffled(), 0, openedCollection?.let { collectionSource(it) })
                            },
                            onDownloadAll = { downloadCollection(openedCollection!!) },
                            playlistDownload = playlistDownloadRecords.firstOrNull { it.id == openedCollection!!.browseId },
                            playlistStale = openedCollection!!.browseId in stalePlaylistDownloads,
                            onRemovePlaylistDownload = playlistDownloadRecords
                                .firstOrNull { it.id == openedCollection!!.browseId }
                                ?.let { record -> { overlays.playlistDownloadRemoval = record } },
                            signedIn = youtubeSignedIn,
                            onLibraryChanged = ::reloadLibrary,
                            onStartMix = ::startRadio,
                            onQueueSongs = ::enqueueSongs,
                            songMenu = { track, index, tint, onRemove ->
                                if (track.unresolvedSpotifyTrack() == null) {
                                    songMenu(track, tint, onRemove)
                                } else {
                                    DesktopSpotifyPendingSongMenu(buttonTint = tint) {
                                        openedCollection?.let { collection ->
                                            playSpotifyOrYoutubeSongs(
                                                collection.songs, index, collectionSource(collection),
                                            )
                                        }
                                    }
                                }
                            },
                            animatedCanvas = animatedCanvas,
                            onToggleLike = { song ->
                                toggleLike(song)
                            },
                            onAddToPlaylist = { playlistTarget = it },
                            onAddCollectionToPlaylist = if (openedCollection?.type == BrowseType.ALBUM) {
                                { ready ->
                                    playlistTarget = null
                                    playlistTargetSongs = ready
                                    playlistTargetSubtitle = "${openedCollection!!.title} · ${ready.size} songs"
                                }
                            } else null,
                            onPlaylistReordered = if (openedCollection?.owned == true) {
                                { reordered ->
                                    openedCollection = openedCollection?.copy(songs = reordered)
                                }
                            } else null,
                            onAddSuggestion = if (openedCollection?.owned == true) {
                                { suggested ->
                                    val target = openedCollection
                                    val pid = target?.playlistId
                                    if (target != null && pid != null) {
                                        scope.launch {
                                            YtMusicRepository.addToPlaylist(pid, listOf(suggested.videoId))
                                                .onSuccess {
                                                    openedCollection = target.copy(songs = target.songs + suggested)
                                                    DesktopPlayerHost.showMessage("Added ${suggested.title}")
                                                }
                                                .onFailure {
                                                    DesktopPlayerHost.showMessage("Could not add song: ${it.message ?: "Error"}")
                                                }
                                        }
                                    }
                                }
                            } else null,
                            onDownload = ::downloadSong,
                            downloadedIds = downloads.map(Song::videoId).toSet(),
                            downloadInProgress = downloadInProgress,
                            onBackdropColor = { artistBackdropColor = it },
                            onBack = ::goBack,
                            canGoBack = navHistory.isNotEmpty(),
                            contentPadding = contentPadding,
                        )
                        destination == DesktopDestination.LISTEN_NOW && showMoodGrid && !DesktopContentPreferences.hideHomeMoods -> {
                            val moodGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                            val moodGridScrolled by remember(moodGridState) {
                                derivedStateOf {
                                    moodGridState.firstVisibleItemIndex > 0 ||
                                        moodGridState.firstVisibleItemScrollOffset > 8
                                }
                            }
                            val moodGridTitle = DesktopStrings["find_your_mood", "Find Your Mood"]
                            DesktopSubPageTopBarHost(
                                title = moodGridTitle,
                                canGoBack = true,
                                onBack = { showMoodGrid = false },
                                scrolled = moodGridScrolled,
                                enabled = !linuxHeaderActive,
                            ) {
                                Column(Modifier.fillMaxSize()) {
                                    if (linuxHeaderActive) {
                                        DesktopImmersivePageHeader(
                                            title = moodGridTitle,
                                            onBack = { showMoodGrid = false },
                                        )
                                    }
                                    MoodGridPage(
                                        gridState = moodGridState,
                                        onClick = { mood, label -> openTopPick(TopPicks.moodStation(mood), label) },
                                        contentPadding = PaddingValues(
                                            top = if (linuxHeaderActive) 8.dp else 68.dp,
                                            bottom = sharedPagePadding.calculateBottomPadding(),
                                        ),
                                        modifier = Modifier.weight(1f).desktopTopScrollFade(
                                            moodGridState,
                                            if (linuxHeaderActive) 34.dp else desktopAppleTopBarFadeHeight(),
                                        ),
                                        artworkMotion = !shortcutBlockedByModal && overlays.settingsPage == null && !overlays.nowPlaying && shortcutWindowInfo.isWindowFocused && !DesktopAppearanceSettings.reduceAnimation.value,
                                        title = if (linuxHeaderActive) null else moodGridTitle,
                                    )
                                }
                            }
                        }
                        destination == DesktopDestination.LISTEN_NOW -> Column(Modifier.fillMaxSize()) {
                            if (linuxHeaderActive) {
                                DesktopImmersivePageHeader(title = "Home")
                            }
                            val hideRecents = DesktopContentPreferences.hideRecents
                            val hideHomeVideos = DesktopContentPreferences.hideHomeVideos
                            val homeFeedState = remember(homeIdentity, selectedHomeIdentity, homeState, hideRecents, hideHomeVideos) {
                                if (homeIdentity != selectedHomeIdentity) UiState.Loading
                                else (homeState as? UiState.Success<List<HomeShelf>>)?.let { loaded ->
                                    val trimmed = loaded.data.mapNotNull { shelf ->
                                        if (hideRecents && (shelf.title.equals("Recents", ignoreCase = true) || shelf.title.equals("Recently played", ignoreCase = true))) return@mapNotNull null
                                        if (!hideHomeVideos) return@mapNotNull shelf
                                        if (shelf.layout == com.music.bitchord.data.model.ShelfLayout.VIDEO) return@mapNotNull null
                                        val kept = shelf.items.filterNot { it.isVideo }
                                        if (kept.isEmpty()) null else shelf.copy(items = kept)
                                    }
                                    UiState.Success(trimmed)
                                } ?: homeState
                            }
                            HomeScreen(
                            topPicks = topPicks.takeIf {
                                !DesktopContentPreferences.hideTopPicks && homeIdentity == selectedHomeIdentity
                            },
                            topPicksLoading = topPicksLoading && !DesktopContentPreferences.hideTopPicks,
                            listenerName = accounts.firstOrNull { it.accountId == selectedHomeIdentity.accountId }?.name,
                            onTopPickClick = if (DesktopContentPreferences.hideTopPicks) null else ::openTopPick,
                            onMoodClick = if (DesktopContentPreferences.hideHomeMoods) null else { mood, label -> openTopPick(TopPicks.moodStation(mood), label) },
                            onMoodsShowAll = { showMoodGrid = true },
                            // Expanded/fullscreen Now Playing is only a cover over Home. Do not
                            // flip the underlying artwork mode when it opens or closes: doing so
                            // can recreate visible artwork and look like the feed refreshed.
                            artworkMotion = !shortcutBlockedByModal && overlays.settingsPage == null && shortcutWindowInfo.isWindowFocused && !DesktopAppearanceSettings.reduceAnimation.value,
                            state = homeFeedState,
                            listState = homeListState,
                            modifier = Modifier.weight(1f),
                            onItemClick = { item, shelfTitle -> openShelfItem(item, shelfTitle) },
                            onRetry = {
                                topPicksCacheFresh = false
                                loadHome()
                            },
                            refreshing = false,
                            onRefresh = {
                                topPicksCacheFresh = false
                                loadHome()
                            },
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            title = if (linuxHeaderActive) null else "Home",
                            currentSong = playback.song,
                            isPlaying = playback.isPlaying,
                            signedIn = true,
                            onItemLongPress = { item ->
                                if (item.videoId != null) {
                                    openTarget(DesktopPageSongMenuTarget(item.toSong(), fromHome = true))
                                }
                            },
                            onLoadMore = ::loadMoreHome,
                            loadingMore = homeLoadingMore,
                            recentlyPlayedLoading = homeRecentsLoading && !DesktopContentPreferences.hideRecents,
                            leadHero = false,
                            onShelfOpen = ::openShelfDestination,
                            homeLayout = DesktopContentPreferences.homeLayout,
                            chips = if (DesktopContentPreferences.hideHomeChips) emptyList() else homeChips,
                            selectedChip = if (DesktopContentPreferences.hideHomeChips) null else selectedHomeChip,
                            onChipSelect = { chip ->
                                selectedHomeChip = chip
                                loadHome()
                            },
                        )
                        LaunchedEffect(DesktopContentPreferences.hideHomeChips) {
                            if (DesktopContentPreferences.hideHomeChips && selectedHomeChip != null) {
                                selectedHomeChip = null
                                loadHome()
                            }
                        }
                        }
                        destination == DesktopDestination.RADIO -> Column(Modifier.fillMaxSize()) {
                            if (linuxHeaderActive) {
                                DesktopImmersivePageHeader(title = "Radio")
                            }
                            MixesScreen(
                            title = if (linuxHeaderActive) null else "Radio",
                            state = radioState,
                            signedIn = youtubeSignedIn,
                            listState = radioListState,
                            modifier = Modifier.weight(1f),
                            onItemClick = { item -> openShelfItem(item, "Radio") },
                            // Existing desktop playlist long-press actions are not implemented;
                            // avoid replacing a browse destination with a track-only song menu.
                            onItemLongPress = null,
                            onRetry = { radioReloads++ },
                            onSignIn = { overlays.signIn = true },
                            refreshing = false,
                            onRefresh = { radioReloads++ },
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                        )
                        }
                        destination == DesktopDestination.NEW -> DesktopNewPage(
                            state = newState,
                            listState = newListState,
                            onItemClick = { item, shelfTitle -> openShelfItem(item, shelfTitle) },
                            onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onRetry = { newReloads++ },
                            onOpenMore = ::openShelfDestination,
                            contentPadding = sharedPagePadding,
                        )
                        (destination == DesktopDestination.SEARCH || destination == DesktopDestination.EXPLORE) && selectedMoodGenre != null -> {
                            val moodGenreScrolled by remember(moodGenreListState) {
                                derivedStateOf {
                                    moodGenreListState.firstVisibleItemIndex > 0 ||
                                        moodGenreListState.firstVisibleItemScrollOffset > 8
                                }
                            }
                            DesktopSubPageTopBarHost(
                                title = selectedMoodGenre!!.title,
                                canGoBack = true,
                                onBack = { selectedMoodGenre = null },
                                scrolled = moodGenreScrolled,
                                enabled = !linuxHeaderActive,
                            ) {
                                Column(Modifier.fillMaxSize()) {
                                    if (linuxHeaderActive) {
                                        DesktopImmersivePageHeader(title = selectedMoodGenre!!.title)
                                    }
                                    MoodGenrePlaylistsScreen(
                                        title = selectedMoodGenre!!.title,
                                        state = moodGenreShelves,
                                        listState = moodGenreListState,
                                        onItemClick = { item -> openShelfItem(item, selectedMoodGenre?.title) },
                                        onRetry = {
                                            moodGenreShelves = UiState.Loading
                                            moodGenreReloads++
                                        },
                                        contentPadding = PaddingValues(
                                            top = if (linuxHeaderActive) 0.dp else 60.dp,
                                            bottom = sharedPagePadding.calculateBottomPadding(),
                                        ),
                                        modifier = Modifier.weight(1f),
                                        showTitle = !linuxHeaderActive,
                                        topFadeHeight = if (linuxHeaderActive) 34.dp else desktopAppleTopBarFadeHeight(),
                                    )
                                }
                            }
                        }
                        destination == DesktopDestination.SEARCH -> {
                            LaunchedEffect(youtubeSignedIn) {
                                if (!youtubeSignedIn && searchFilter.requiresAuth) {
                                    searchFilter = SearchFilter.ALL
                                }
                            }
                            SearchScreen(
                            query = query,
                            onQueryChange = ::editQuery,
                            filter = searchFilter,
                            searchingAddons = searchingAddons,
                            addonResults = addonSearchState,
                            sourceSwitcher = if (sourceConfigs.any { it.enabled && it.isComplete && it.kind == DesktopSourceKind.ADDON }) {
                                {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                                    ) {
                                        listOf(false to "YouTube Music", true to "Addons").forEach { (addonsMode, label) ->
                                            val selected = searchingAddons == addonsMode
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (selected) DesktopAccent else DesktopForeground.copy(alpha = 0.09f),
                                                    )
                                                    .clickable {
                                                        searchingAddons = addonsMode
                                                        if (addonsMode && query.isNotBlank()) search()
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                            ) {
                                                Text(
                                                    label,
                                                    color = if (selected) DesktopTheme.palette.onAccent else DesktopForeground,
                                                    style = MaterialTheme.typography.labelLarge,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            // The playing row's indicator, as the phone passes it: the engine's
                            // live state, not the selection a track change publishes behind it.
                            currentSong = playback.song,
                            isPlaying = playback.isPlaying,
                            onFilterChange = {
                                searchFilter = it
                                if (query.isNotBlank()) search()
                            },
                            results = when {
                                searchLoading -> UiState.Loading
                                searchError != null -> UiState.Error(searchError!!)
                                searchCommitted -> UiState.Success(searchRows)
                                else -> null
                            },
                            loadingMore = false,
                            onLoadMore = {},
                            listState = searchListState,
                            scrollResetTrigger = searchScrollReset,
                            focusRequested = searchFocusRequested,
                            onFocusHandled = { searchFocusRequested = false },
                            onSongClick = { songs, index ->
                                songs.getOrNull(index)?.let { song ->
                                    recordSongSearch(song)
                                    playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                                }
                            },
                            onSongLongPress = ::openMenu,
                            onSongSwipe = { song ->
                                if (DesktopAppUiHost.swipeToPlayNext.value) playNext(song) else addToQueue(song)
                            },
                            onTopResultPlay = { song ->
                                recordSongSearch(song)
                                playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                                searchSession.dismissSuggestions()
                                releaseShortcutTextFocus()
                            },
                            onTopResultPlaylist = { song ->
                                recordSongSearch(song)
                                playlistTarget = song
                            },
                            onBrowseClick = { item ->
                                recordBrowseSearch(item)
                                openBrowseItem(item)
                            },
                            history = searchHistory,
                            // The typed text leads the list, put there by the keystroke rather than
                            // taken from the response — the page drops it, as the phone's does.
                            suggestions = if (searchTyping && query.isNotBlank()) {
                                listOf(query) +
                                    searchSuggestions.filterNot { it.equals(query, ignoreCase = true) }
                            } else {
                                emptyList()
                            },
                            typeaheadResults = if (searchTyping && query.isNotBlank()) searchTypeahead else emptyList(),
                            onSubmit = ::search,
                            onSuggestionClick = ::runSearch,
                            onHistoryClick = { entity ->
                                // Going back to a recent does not record it again, as on the phone.
                                when (entity.entityType) {
                                    EntityType.TRACK -> playSong(
                                        Song(
                                            videoId = entity.id,
                                            title = entity.title,
                                            artist = entity.subtitle,
                                            thumbnailUrl = entity.artworkUrl,
                                        ),
                                        source = DesktopQueueSource(entity.title, PlaybackSourceType.SEARCH),
                                    )
                                    EntityType.ARTIST -> openArtist(entity.id, entity.title)
                                    EntityType.ALBUM, EntityType.PLAYLIST -> openBrowseItem(
                                        BrowseItem(
                                            browseId = entity.id,
                                            title = entity.title,
                                            subtitle = entity.subtitle,
                                            thumbnailUrl = entity.artworkUrl,
                                            type = if (entity.entityType == EntityType.ALBUM) BrowseType.ALBUM else BrowseType.PLAYLIST,
                                        ),
                                    )
                                }
                            },
                            onHistoryRemove = DesktopSearchHistory::remove,
                            onHistoryClear = DesktopSearchHistory::clear,
                            onTypeaheadLongPress = ::openMenu,
                            contentPadding = sharedPagePadding,
                            modifier = Modifier.desktopSearchFocus(searchSession),
                            topPadding = 0.dp,
                            showField = true,
                            searchField = { focusRequester ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .then(if (linuxHeaderActive) Modifier.heightIn(min = linuxImmersive.titleBarHeight) else Modifier)
                                        .padding(
                                            start = if (linuxHeaderActive) 16.dp + linuxImmersive.contentLeadingInset else 0.dp,
                                            end = if (linuxHeaderActive) 16.dp + linuxImmersive.pageTrailingInset else 0.dp,
                                            top = if (linuxHeaderActive) 4.dp else 18.dp,
                                            bottom = if (linuxHeaderActive) 8.dp else 14.dp,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    DesktopSearchField(
                                        query = query,
                                        onQueryChange = ::editQuery,
                                        onSearch = ::search,
                                        focusRequester = focusRequester,
                                        searchHaze = fullSearchHaze,
                                        onFocusChanged = { focused ->
                                            searchSession.focus(focused)
                                        },
                                        modifier = Modifier
                                            .widthIn(max = 540.dp)
                                            .then(if (linuxHeaderActive) Modifier else Modifier.padding(horizontal = 24.dp))
                                            .registerTitleBarInteractive("search_field"),
                                        placeholder = "Artists, Songs, Lyrics, and More",
                                        pill = true,
                                    )
                                }
                            },
                            showLanding = !searchCommitted && !searchingAddons,
                            landingSuggestionsEnabled = searchTyping,
                            onLandingOutsidePress = {
                                // Observe, don't consume, the click: the first press may also
                                // open a mood card or scroll the Explore landing underneath.
                                if (searchInputFocused || searchTyping) {
                                    searchSession.dismissSuggestions()
                                    searchSuggestions = emptyList()
                                    searchTypeahead = emptyList()
                                    searchFocusRequested = false
                                    releaseShortcutTextFocus()
                                }
                            },
                            signedIn = youtubeSignedIn,
                            landingContentModifier = Modifier.hazeSource(fullSearchHaze),
                            landingPanelDecoration = Modifier.desktopSearchGlass(
                                fullSearchHaze, RoundedCornerShape(14.dp), searchBlurReduced,
                            ),
                            landingPanelColor = Color.Transparent,
                            landingPanelShadowElevation = 0.dp,
                            landingContent = {
                                ExploreScreen(
                                    state = exploreState,
                                    listState = exploreListState,
                                    onCategoryClick = ::openMoodGenre,
                                    onRetry = { exploreReloads++ },
                                    refreshing = false,
                                    onRefresh = { exploreReloads++ },
                                    pullState = rememberPullToRefreshState(),
                                    contentPadding = sharedPagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                    showTitle = false,
                                    showSectionHeadings = true,
                                    useOldCards = useOldExploreCards,
                                )
                            },
                        )
                        }
                        destination == DesktopDestination.PLAYLISTS -> DesktopAllPlaylistsPage(
                            accountPlaylists = sidebarAccountPlaylists,
                            localPlaylists = playlists,
                            loading = libraryState is UiState.Loading,
                            gridState = allPlaylistsGridState,
                            contentPadding = sharedPagePadding,
                            onNewPlaylist = { overlays.playlistDialog = true },
                            onImportSpotifyPlaylist = { overlays.spotifyImport = true },
                            onReload = { if (libraryState !is UiState.Loading) reloadLibrary() },
                            onOpenAccountPlaylist = { openShelfItem(it, PLAYLISTS_SHELF) },
                            onOpenLocalPlaylist = ::openPlaylist,
                        )
                        destination == DesktopDestination.SPOTIFY -> DesktopSpotifyLibraryPage(
                            playlists = spotifyPlaylists,
                            connected = spotifyCanvasCookie.isNotBlank(),
                            loading = spotifyLoading,
                            error = spotifyError,
                            gridState = spotifyGridState,
                            contentPadding = sharedPagePadding,
                            onConnect = { overlays.settingsPage = DesktopSettingsPage.SPOTIFY_CANVAS },
                            onManageAccount = { overlays.settingsPage = DesktopSettingsPage.INTEGRATIONS },
                            onRetry = {
                                // Revalidate the session and re-harvest a bearer on Refresh; the old
                                // handler reused a failed/stale token and reproduced the same error.
                                DesktopSpotifyLibraryAuth.invalidate()
                                spotifyReloads++
                            },
                            onOpenPlaylist = { playlist ->
                                openCollection(
                                    browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                    fallback = BrowseItem(
                                        browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                        title = playlist.name,
                                        subtitle = playlist.owner.orEmpty(),
                                        thumbnailUrl = playlist.imageUrl,
                                        type = BrowseType.PLAYLIST,
                                    ),
                                )
                            },
                            onImport = ::importSpotifyPlaylist,
                        )
                        destination == DesktopDestination.LIBRARY && libraryShowAll != null -> {
                            val libraryShowAllScrolled by remember(libraryGridState) {
                                derivedStateOf {
                                    libraryGridState.firstVisibleItemIndex > 0 ||
                                        libraryGridState.firstVisibleItemScrollOffset > 8
                                }
                            }
                            DesktopSubPageTopBarHost(
                                title = libraryShowAll!!.title,
                                canGoBack = true,
                                onBack = { libraryShowAll = null },
                                scrolled = libraryShowAllScrolled,
                                enabled = !linuxHeaderActive,
                            ) {
                                Column(Modifier.fillMaxSize()) {
                                    if (linuxHeaderActive) {
                                        DesktopImmersivePageHeader(title = libraryShowAll!!.title) {
                                            DesktopLibrarySortMenu()
                                        }
                                    }
                                    LibraryGridPage(
                                        shelf = libraryShowAll!!,
                                        gridState = libraryGridState,
                                        onItemClick = ::openLibraryItem,
                                        onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                                        contentPadding = PaddingValues(
                                            top = if (linuxHeaderActive) 8.dp else 68.dp,
                                            bottom = sharedPagePadding.calculateBottomPadding() + 24.dp,
                                        ),
                                        modifier = Modifier.weight(1f),
                                        onNewPlaylist = { overlays.playlistDialog = true }
                                            .takeIf { libraryShowAll?.title == PLAYLISTS_SHELF },
                                        onImportSpotifyPlaylist = { overlays.spotifyImport = true }
                                            .takeIf { libraryShowAll?.title == PLAYLISTS_SHELF },
                                        title = if (linuxHeaderActive) null else libraryShowAll!!.title,
                                        topFadeHeight = if (linuxHeaderActive) 34.dp else desktopAppleTopBarFadeHeight(),
                                        headerTrailing = if (linuxHeaderActive) null else ({ DesktopLibrarySortMenu() }),
                                    )
                                }
                            }
                        }
                        destination == DesktopDestination.LIBRARY -> Column(Modifier.fillMaxSize()) {
                            if (linuxHeaderActive) {
                                DesktopImmersivePageHeader(title = "Library")
                            }
                            LibraryScreen(
                            signedIn = youtubeSignedIn,
                            state = libraryState,
                            listState = libraryListState,
                            modifier = Modifier.weight(1f),
                            onShelfItemClick = ::openLibraryItem,
                            onShelfItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onNewPlaylist = { overlays.playlistDialog = true },
                            onImportSpotifyPlaylist = { overlays.spotifyImport = true },
                            onShowAll = { shelf -> libraryShowAll = shelf },
                            replay = {
                                // The phone's wallet of Replay cards, or nothing until there is
                                // listening to deal them from.
                                val cards = remember(replaySummary) { replaySummary.heroCards() }
                                if (!replaySummary.isEmpty && cards.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
                                    ) {
                                        cards.forEach { card ->
                                            ReplayCreditCard(
                                                label = card.label,
                                                value = card.value,
                                                detail = card.detail,
                                                artworkUrl = card.artworkUrl,
                                                holder = replayHolder,
                                                memberSince = replaySummary.memberSince(),
                                                onClick = { overlays.replay = true },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            },
                            onSignIn = { overlays.accounts = true },
                            onRetry = ::reloadLibrary,
                            refreshing = false,
                            onRefresh = ::reloadLibrary,
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            links = libraryLinks,
                            deviceItems = libraryDeviceItems,
                            showTitle = !linuxHeaderActive,
                            animateHover = !DesktopAppearanceSettings.reduceAnimation.value,
                        )
                        }
                        destination == DesktopDestination.LIBRARY_ARTISTS -> {
                            val artistItems = (libraryState as? UiState.Success)?.data?.shelves
                                ?.firstOrNull { it.title == "Artists" }?.items.orEmpty()
                            DesktopLibraryGridSectionPage(
                                title = "Artists",
                                signedIn = youtubeSignedIn,
                                loading = libraryState is UiState.Loading,
                                error = (libraryState as? UiState.Error)?.message,
                                items = artistItems,
                                emptyIcon = DesktopIcons.Settings.Account,
                                emptyTitle = "Nothing here yet",
                                emptyDescription = "Artists you follow or save will show up here.",
                                gridState = libraryArtistsGridState,
                                contentPadding = sharedPagePadding,
                                onItemClick = ::openLibraryItem,
                                onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                                onSignIn = { overlays.accounts = true },
                                onRetry = ::reloadLibrary,
                            )
                        }
                        destination == DesktopDestination.LIBRARY_ALBUMS -> {
                            val albumItems = (libraryState as? UiState.Success)?.data?.shelves
                                ?.firstOrNull { it.title == "Albums" }?.items.orEmpty()
                            DesktopLibraryGridSectionPage(
                                title = "Albums",
                                signedIn = youtubeSignedIn,
                                loading = libraryState is UiState.Loading,
                                error = (libraryState as? UiState.Error)?.message,
                                items = albumItems,
                                emptyIcon = BitChordIcons.Library,
                                emptyTitle = "Nothing here yet",
                                emptyDescription = "Albums you save to your library will show up here.",
                                gridState = libraryAlbumsGridState,
                                contentPadding = sharedPagePadding,
                                onItemClick = ::openLibraryItem,
                                onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                                onSignIn = { overlays.accounts = true },
                                onRetry = ::reloadLibrary,
                            )
                        }
                        destination == DesktopDestination.LIBRARY_SONGS -> {
                            val librarySongs = (libraryState as? UiState.Success)?.data
                                ?.let { it.likedSongs + it.librarySongs }
                                ?.distinctBy(Song::videoId)
                                .orEmpty()
                            DesktopLibrarySongsPage(
                                signedIn = youtubeSignedIn,
                                loading = libraryState is UiState.Loading,
                                error = (libraryState as? UiState.Error)?.message,
                                songs = librarySongs,
                                listState = librarySongsListState,
                                contentPadding = contentPadding,
                                onSongClick = { song ->
                                    val index = librarySongs.indexOfFirst { it.videoId == song.videoId }.coerceAtLeast(0)
                                    playSongs(
                                        librarySongs,
                                        startIndex = index,
                                        source = DesktopQueueSource("Songs", PlaybackSourceType.BROWSE),
                                    )
                                },
                                onSignIn = { overlays.accounts = true },
                                onRetry = ::reloadLibrary,
                                menu = { song, tint -> songMenu(song, tint) },
                            )
                        }
                        destination == DesktopDestination.LIBRARY_MADE_FOR_YOU -> {
                            val mixItems = (radioState as? UiState.Success)?.data?.map { it.item }.orEmpty()
                            DesktopLibraryGridSectionPage(
                                title = "Made for You",
                                signedIn = youtubeSignedIn,
                                loading = radioState is UiState.Loading,
                                error = (radioState as? UiState.Error)?.message,
                                items = mixItems,
                                emptyIcon = DesktopIcons.Settings.Account,
                                emptyTitle = "Nothing here yet",
                                emptyDescription = "Personalized mixes made for you will show up here.",
                                gridState = libraryMadeForYouGridState,
                                contentPadding = sharedPagePadding,
                                showSortMenu = false,
                                onItemClick = ::openLibraryItem,
                                onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                                onSignIn = { overlays.accounts = true },
                                onRetry = { radioReloads++ },
                            )
                        }
                        destination == DesktopDestination.HISTORY -> DesktopHistoryPage(
                            // The account's history when there is one, and what
                            // this computer played when there is not.
                            history = remoteHistory.ifEmpty { history },
                            onSongClick = { playSong(it, source = DesktopQueueSource(DesktopStrings["history", "History"], PlaybackSourceType.HISTORY)) },
                            contentPadding = contentPadding,
                            menu = { song, tint -> songMenu(song, tint) },
                        )
                        destination == DesktopDestination.DOWNLOADS -> Box(Modifier.fillMaxSize()) {
                            DesktopDownloadsPage(
                                persistence = persistence,
                                downloads = downloads,
                                playlistRecords = playlistDownloadRecords,
                                downloadedIds = downloads.map(Song::videoId).toSet(),
                                downloadInProgress = downloadInProgress,
                                playlistStaleIds = stalePlaylistDownloads,
                                onOpenPlaylist = { record -> openCollection(record.id, record.toBrowseItem()) },
                                onUpdatePlaylist = ::updatePlaylistDownload,
                                onRemovePlaylist = { record -> overlays.playlistDownloadRemoval = record },
                                onSongClick = { playSong(it, source = DesktopQueueSource(DesktopStrings["downloads", "Downloads"], PlaybackSourceType.BROWSE)) },
                                contentPadding = contentPadding,
                                menu = { song, tint -> songMenu(song, tint) },
                            )
                            // Only while there is a queue to look at.
                            if (downloadInProgress.isNotEmpty()) {
                                DesktopActionButton(
                                    "Queue · ${downloadInProgress.size}",
                                    BitChordIcons.Download,
                                    onClick = { overlays.downloadManager = true },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 28.dp, bottom = 28.dp + contentPadding.calculateBottomPadding()),
                                )
                            }
                        }
                        destination == DesktopDestination.WEBDAV -> DesktopNetworkLibraryPage(
                            kind = DesktopNetworkServerKind.WEBDAV,
                            onPlaySongs = { songs, index -> playSongs(songs, index) },
                            onOpenNetworkSettings = { openSettingsPage(DesktopSettingsPage.NETWORK) },
                            contentPadding = contentPadding,
                        )
                        destination == DesktopDestination.SMB -> DesktopNetworkLibraryPage(
                            kind = DesktopNetworkServerKind.SMB,
                            onPlaySongs = { songs, index -> playSongs(songs, index) },
                            onOpenNetworkSettings = { openSettingsPage(DesktopSettingsPage.NETWORK) },
                            contentPadding = contentPadding,
                        )
                        destination == DesktopDestination.LOCAL_MUSIC -> DesktopLocalMusicPage(
                            persistence = persistence,
                            songs = remember(localSongs, downloads) {
                                DesktopLocalMusic.withDownloadedArtwork(localSongs, downloads)
                            },
                            loading = localMusicLoading,
                            onSongClick = { playSong(it, source = DesktopQueueSource(DesktopStrings["local_music", "Local Music"], PlaybackSourceType.BROWSE)) },
                            contentPadding = contentPadding,
                            menu = { song, tint -> songMenu(song, tint) },
                        )
                    }
                }
                }

            }
            }
        }
        }
    }

}

@Composable
internal fun DesktopTopBar(
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    progress: Float,
    volume: Float,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: (Rect) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenPip: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenDetails: () -> Unit,
    /** Which panel the column beside the page is showing, lit on its button. */
    sidePanel: DesktopSidePanel?,
    progressProvider: (() -> Float)? = null,
) {
    // The same beat clock the player's scrubber runs, so this line and the player breathe
    // together through an Automix blend.
    val mixBlend = DesktopPlayerSettings.smartMixBlend.collectAsState()
    val reduceAnimation by DesktopPlayerSettings.reduceAnimation.collectAsState()
    val mixPulse = rememberMixPulse({ mixBlend.value }, enabled = !reduceAnimation)
    val currentProgress by rememberUpdatedState(progress)
    val currentProgressProvider by rememberUpdatedState(progressProvider)

    val fullScreen by DesktopWindowMode.fullScreen.collectAsState()
    val uiScalePercent by DesktopUiScaleSettings.percent.collectAsState()
    val useSystemTitleBar by DesktopAppearanceSettings.useSystemTitleBar.collectAsState()
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val captionInsetStart = linuxImmersive.contentLeadingInset
    val captionInsetEnd = DesktopWindowsCaptionMetrics.captionInsetEnd(
        isWindows = DesktopPlatform.isWindows,
        isFullscreen = fullScreen,
        uiScalePercent = uiScalePercent,
        isNativeCaptionAttached = DesktopWindowsNativeCaption.attachedRevision >= 0 && DesktopWindowsNativeCaption.isAttached,
        useSystemTitleBar = useSystemTitleBar,
    ) + linuxImmersive.trailingInset

    // Render the whole bar as a flat, opaque theme surface even if dynamic blur is enabled.
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp)) {
        // The top player adapts to the actual space beside the sidebar (minus any integrated caption
        // buttons on Windows or Linux), not the sidebar's rail breakpoint. The current track must never disappear.
        val availableWidthDp = (maxWidth.value - captionInsetStart.value - captionInsetEnd.value).coerceAtLeast(0f)
        val fullControls = DesktopTopBarWidthPolicy.showFullControls(availableWidthDp)
        val showCompactSkip = DesktopTopBarWidthPolicy.showCompactSkipControls(availableWidthDp)
        val showCompactPanels = DesktopTopBarWidthPolicy.showCompactSidePanels(availableWidthDp)
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(DesktopTheme.palette.chromeSurface)
                    .padding(start = 14.dp + captionInsetStart, end = 12.dp + captionInsetEnd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Brand, navigation and account switching live in the sidebar.
                // The legacy top bar hosts playback controls only.
                if (fullControls) {
                    Row(
                        modifier = Modifier.registerTitleBarInteractive("topbar_transport"),
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DesktopToolbarButton(onClick = { onShuffleChange(!shuffle) }, size = 32.dp) {
                            Icon(
                                DesktopIcons.Player.Shuffle,
                                DesktopStrings["shuffle", "Shuffle"],
                                tint = if (shuffle) DesktopAccent else DesktopForeground,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        DesktopToolbarButton(onClick = onPrevious, enabled = previousEnabled, size = 32.dp) {
                            Icon(
                                painterResource(Res.drawable.player_transport_previous),
                                DesktopStrings["widget_previous", "Previous"],
                                tint = if (previousEnabled) DesktopForeground else DesktopSecondary.copy(alpha = 0.40f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        DesktopToolbarButton(onClick = onPlayPause, size = 32.dp) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = DesktopForeground,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    painterResource(if (isPlaying) Res.drawable.player_transport_pause else Res.drawable.player_transport_play),
                                    if (isPlaying) "Pause" else "Play",
                                    tint = DesktopForeground,
                                    modifier = Modifier.size(23.dp),
                                )
                            }
                        }
                        DesktopToolbarButton(onClick = onNext, size = 32.dp) {
                            Icon(
                                painterResource(Res.drawable.player_transport_next),
                                DesktopStrings["widget_next", "Next"],
                                tint = DesktopForeground,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        DesktopToolbarButton(
                            onClick = { onRepeatModeChange(repeatMode.next()) },
                            size = 32.dp,
                        ) {
                            val tint = if (repeatMode != DesktopRepeatMode.OFF) DesktopAccent else DesktopForeground
                            Icon(
                                if (repeatMode == DesktopRepeatMode.ONE) {
                                    DesktopIcons.Player.RepeatOne
                                } else {
                                    DesktopIcons.Player.Repeat
                                },
                                "Repeat ${repeatMode.label()}",
                                tint = tint,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    Box(
                        Modifier.weight(1f).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier
                                .widthIn(min = 300.dp, max = 520.dp)
                                .fillMaxWidth()
                                .height(46.dp)
                                .registerTitleBarInteractive("topbar_track_card")
                                .border(1.dp, DesktopForeground.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenNowPlaying),
                            color = DesktopTheme.palette.topPlayerSurface,
                            tonalElevation = 0.dp,
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                if (song == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            BitChordIcons.MusicNote,
                                            DesktopStrings["playback_channel_name", "Now playing"],
                                            tint = DesktopSecondary.copy(alpha = 0.65f),
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                } else {
                                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                        DesktopAutoMixArtwork(
                                            song, ROW_ART_PX,
                                            Modifier.size(44.dp).clip(RoundedCornerShape(3.dp)),
                                        )
                                        Column(
                                            Modifier.weight(1f).padding(start = 12.dp, end = 56.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                song.title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                song.artist,
                                                color = DesktopSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                    // Drawn rather than sized: through a blend the line covers
                                    // the full width and pulses on the beat, as the player's
                                    // scrubber does, and reading either in draw keeps the frame
                                    // clock from recomposing the whole bar.
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = 44.dp)
                                            .fillMaxWidth()
                                            .height(2.dp)
                                            .drawBehind {
                                                val base = (currentProgressProvider?.invoke() ?: currentProgress).coerceIn(0f, 1f)
                                                val fraction = base + (1f - base) * mixPulse.cover
                                                drawRect(
                                                    color = DesktopForeground.copy(alpha = mixPulse.alpha(0.48f)),
                                                    size = Size(size.width * fraction, size.height),
                                                )
                                            },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Narrow desktop windows retain transport and track information.
                    // Lower-priority controls give way before the song title does.
                    Row(
                        modifier = Modifier.registerTitleBarInteractive("topbar_compact_transport"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    if (showCompactSkip) {
                        DesktopToolbarButton(onClick = onPrevious, enabled = previousEnabled, size = 32.dp) {
                            Icon(
                                painterResource(Res.drawable.player_transport_previous),
                                DesktopStrings["widget_previous", "Previous"],
                                tint = if (previousEnabled) DesktopForeground else DesktopSecondary.copy(alpha = 0.40f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    DesktopToolbarButton(onClick = onPlayPause, size = 36.dp) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = DesktopForeground,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                painterResource(if (isPlaying) Res.drawable.player_transport_pause else Res.drawable.player_transport_play),
                                if (isPlaying) "Pause" else "Play",
                                tint = DesktopForeground,
                                modifier = Modifier.size(23.dp),
                            )
                        }
                    }
                    if (showCompactSkip) {
                        DesktopToolbarButton(onClick = onNext, size = 32.dp) {
                            Icon(
                                painterResource(Res.drawable.player_transport_next),
                                DesktopStrings["widget_next", "Next"],
                                tint = DesktopForeground,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp, end = 4.dp)
                            .height(46.dp)
                            .registerTitleBarInteractive("topbar_compact_track")
                            .border(1.dp, DesktopForeground.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onOpenNowPlaying),
                        color = DesktopTheme.palette.topPlayerSurface,
                        tonalElevation = 0.dp,
                    ) {
                        if (song == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    BitChordIcons.MusicNote,
                                    DesktopStrings["playback_channel_name", "Now playing"],
                                    tint = DesktopSecondary.copy(alpha = 0.65f),
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        } else {
                            Box(Modifier.fillMaxSize()) {
                                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                    DesktopAutoMixArtwork(
                                        song, ROW_ART_PX,
                                        Modifier.size(44.dp).clip(RoundedCornerShape(3.dp)),
                                    )
                                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                        Text(
                                            song.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            song.artist,
                                            color = DesktopSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                                Box(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 44.dp)
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .drawBehind {
                                            val base = (currentProgressProvider?.invoke() ?: currentProgress).coerceIn(0f, 1f)
                                            val fraction = base + (1f - base) * mixPulse.cover
                                            drawRect(
                                                color = DesktopForeground.copy(alpha = mixPulse.alpha(0.48f)),
                                                size = Size(size.width * fraction, size.height),
                                            )
                                        },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.registerTitleBarInteractive("topbar_right_controls"),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (fullControls) {
                    Icon(
                        DesktopIcons.Audio.volumeFor(volume),
                        DesktopStrings["d_volume", "Volume"],
                        tint = DesktopForeground,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    DesktopThinSlider(
                        value = volume,
                        onValueChange = onVolumeChange,
                        idleHeight = 4.dp,
                        activeHeight = 8.dp,
                        modifier = Modifier.width(78.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    DesktopAudioOutputButton(onOpenAudioOutput, iconSize = 19.dp, tint = DesktopForeground)
                    }
                    if (fullControls || showCompactPanels) {
                    DesktopToolbarButton(onClick = onOpenLyrics, size = 32.dp) {
                        Icon(
                            DesktopIcons.Player.Lyrics,
                            DesktopStrings["lyrics", "Lyrics"],
                            tint = if (sidePanel == DesktopSidePanel.LYRICS) DesktopAccent else DesktopForeground,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DesktopPipLauncher(onOpenPip, enabled = song != null, tint = DesktopForeground, iconSize = 19.dp)
                    DesktopToolbarButton(onClick = onOpenQueue, size = 32.dp) {
                        Icon(
                            DesktopIcons.Player.Queue,
                            DesktopStrings["queue", "Queue"],
                            tint = if (sidePanel == DesktopSidePanel.QUEUE) DesktopAccent else DesktopForeground,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DesktopToolbarButton(onClick = onOpenDetails, size = 32.dp) {
                        Icon(
                            DesktopIcons.Player.NowPlayingDetails,
                            "Now playing details",
                            tint = if (sidePanel == DesktopSidePanel.DETAILS) DesktopAccent else DesktopForeground,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    }
                }
            }
            }
            HorizontalDivider(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                thickness = 1.dp,
                color = desktopChromeDivider(),
            )
        }
    }
}

@Composable
internal fun DesktopToolbarButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .desktopHoverWash()
            .clickable(
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

internal val LocalDesktopSidebarFloating = compositionLocalOf { false }

internal val LocalDesktopWindowsMicaActive = compositionLocalOf { false }

internal val LocalDesktopArtistAccentColor = compositionLocalOf<Color?> { null }

internal fun resolveWindowsMicaArtistTint(
    artistAccent: Color?,
    isDarkTheme: Boolean,
): Color = artistAccent?.copy(alpha = if (isDarkTheme) 0.66f else 0.42f) ?: Color.Transparent

internal fun resolveDesktopSidebarNavAccent(
    baseAccent: Color,
    pageBackdropColor: Color?,
    isDarkTheme: Boolean,
): Color {
    if (pageBackdropColor == null) return baseAccent
    val hsl = FloatArray(3).also {
        com.music.bitchord.ui.graphics.ColorUtils.colorToHSL(pageBackdropColor.toArgb(), it)
    }
    if (hsl[1] < 0.08f) return baseAccent
    hsl[1] = hsl[1].coerceIn(0.48f, 0.82f)
    hsl[2] = if (isDarkTheme) hsl[2].coerceIn(0.62f, 0.72f) else hsl[2].coerceIn(0.38f, 0.48f)
    return Color(com.music.bitchord.ui.graphics.ColorUtils.HSLToColor(hsl))
}

internal enum class DesktopSidebarSurfaceMode {
    FLOATING_GLASS,
    WINDOWS_MICA,
    LIQUID_GLASS,
    SOLID,
}

internal fun resolveDesktopSidebarSurfaceMode(
    floating: Boolean,
    blurAvailable: Boolean,
    windowsMicaActive: Boolean = false,
    sidebarGlowEnabled: Boolean = true,
): DesktopSidebarSurfaceMode = when {
    floating -> DesktopSidebarSurfaceMode.FLOATING_GLASS
    windowsMicaActive -> DesktopSidebarSurfaceMode.WINDOWS_MICA
    blurAvailable && sidebarGlowEnabled -> DesktopSidebarSurfaceMode.LIQUID_GLASS
    else -> DesktopSidebarSurfaceMode.SOLID
}

@Composable
private fun DesktopSidebar(
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    destination: DesktopDestination,
    settingsOpen: Boolean,
    accountPlaylists: List<ShelfItem>,
    playlistsLoading: Boolean,
    localPlaylists: List<DesktopPlaylist>,
    spotifyPlaylists: List<SpotifyPlaylist>,
    spotifyConnected: Boolean,
    spotifyLoading: Boolean,
    openedCollectionId: String?,
    accountName: String,
    accountAvatar: String?,
    showAccountInSidebar: Boolean,
    onOpenAccounts: () -> Unit,
    onDestinationSelected: (DesktopDestination) -> Unit,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
    onOpenSpotifyPlaylist: (SpotifyPlaylist) -> Unit,
    onConnectSpotify: () -> Unit,
    onConnectServer: () -> Unit = { onDestinationSelected(DesktopDestination.SETTINGS) },
    onReloadPlaylists: () -> Unit,
    onReloadSpotifyPlaylists: () -> Unit,
    onSantaCapTap: (() -> Unit)? = null,
) {
    val width by animateDpAsState(
        targetValue = if (collapsed) 72.dp else 200.dp,
        animationSpec = tween(durationMillis = 180),
        label = "Sidebar width",
    )
    // UI zoom reduces Compose density, making 13 dp text only ~10 px at 80%.
    // Keep this brand wordmark at least its 100% physical size for legibility.
    val uiScalePercent by DesktopUiScaleSettings.percent.collectAsState()
    val wordmarkScaleCompensation = (100f / uiScalePercent).coerceAtLeast(1f)
    val micaSidebarEnabled by DesktopAppearanceSettings.micaSidebar.collectAsState()
    val wallpaperTone by DesktopSidebarMica.wallpaperTone.collectAsState()
    val windowsMicaActive = LocalDesktopWindowsMicaActive.current
    val artistAccentColor = LocalDesktopArtistAccentColor.current
    val windowsMicaArtistTint by animateColorAsState(
        targetValue = resolveWindowsMicaArtistTint(artistAccentColor, DesktopTheme.isDark),
        animationSpec = tween(durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 280),
        label = "windows-mica-artist-tint",
    )
    LaunchedEffect(micaSidebarEnabled, windowsMicaActive) {
        if (micaSidebarEnabled && DesktopSidebarMica.isSupported && !windowsMicaActive) {
            while (true) {
                DesktopSidebarMica.refresh()
                delay(60_000)
            }
        }
    }
    val baseSidebarSurface = if (DesktopTheme.isDark && DesktopTheme.palette.sidebarSurface != Color.Black) {
        Color(0xFF1A1A1D)
    } else {
        DesktopTheme.palette.sidebarSurface
    }
    val sidebarColor = if (micaSidebarEnabled && DesktopSidebarMica.isSupported) {
        DesktopSidebarMica.surface(wallpaperTone, DesktopTheme.isDark, baseSidebarSurface)
    } else {
        baseSidebarSurface
    }
    // Docked Apple Music macOS sidebar with Liquid Glass blur (or native DWM Mica on Windows 11).
    // The narrow-window floating drawer always uses blurred glass with an opaque backing.
    val floating = LocalDesktopSidebarFloating.current
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val sidebarGlowEnabled by DesktopAppearanceSettings.sidebarGlow.collectAsState()
    val blurAvailable = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME) &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    val surfaceMode = resolveDesktopSidebarSurfaceMode(
        floating = floating,
        blurAvailable = blurAvailable,
        windowsMicaActive = windowsMicaActive,
        sidebarGlowEnabled = sidebarGlowEnabled,
    )
    val sidebarSurface = when (surfaceMode) {
        DesktopSidebarSurfaceMode.SOLID,
        DesktopSidebarSurfaceMode.LIQUID_GLASS -> Modifier.desktopSidebarGlow(
            fallbackColor = sidebarColor,
            area = DesktopBlurArea.APP_CHROME,
            blurRadiusDp = 140f,
            surfaceOpacity = if (DesktopTheme.isDark) 0.46f else 0.66f,
            saturation = 1.12f,
            contrast = 0.80f,
            brightness = if (DesktopTheme.isDark) -0.03f else 0f,
        )
        DesktopSidebarSurfaceMode.WINDOWS_MICA -> {
            val tintMod = Modifier.background(windowsMicaArtistTint)
            if (blurAvailable && sidebarGlowEnabled) {
                tintMod.desktopMicaEdgeGlow(
                    area = DesktopBlurArea.APP_CHROME,
                    blurRadiusDp = 140f,
                )
            } else {
                tintMod
            }
        }
        DesktopSidebarSurfaceMode.FLOATING_GLASS -> {
            Modifier.background(DesktopBackground).desktopLiquidGlass(
                shape = RectangleShape,
                area = DesktopBlurArea.APP_CHROME,
                blurRadiusDp = 140f,
                surfaceOpacity = if (DesktopTheme.isDark) 0.46f else 0.66f,
                saturation = 1.12f,
                contrast = 0.80f,
                brightness = if (DesktopTheme.isDark) -0.03f else 0f,
                useLens = false,
                highlight = null,
                shadow = null,
                fallbackColor = sidebarColor,
            )
        }
    }
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .clipToBounds()
            .then(sidebarSurface),
    ) {
        Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(
                start = 12.dp,
                end = 12.dp,
                top = if (linuxImmersive.active) 0.dp else 16.dp,
                bottom = 16.dp,
            ),
        ) {
            if (collapsed) {
                if (linuxImmersive.active && linuxImmersive.theme.layout.hasLeading) {
                    Spacer(Modifier.height(linuxImmersive.titleBarHeight))
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (linuxImmersive.active && !linuxImmersive.theme.layout.hasLeading) linuxImmersive.titleBarHeight else 35.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = onToggleCollapse,
                        modifier = Modifier.registerTitleBarInteractive("sidebar_toggle_collapsed"),
                    ) {
                        Box(Modifier.width(28.dp).height(18.dp)) {
                            Image(
                                painter = painterResource(Res.drawable.bitchord_logo_original),
                                contentDescription = "Expand sidebar",
                                colorFilter = ColorFilter.tint(DesktopForeground),
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (onSantaCapTap != null) {
                                val capW = 28.dp * (0.66f / CAP_BRIM_WIDTH)
                                val capH = capW * (CAP_UNITS_H / CAP_UNITS_W)
                                SantaCap(
                                    Modifier
                                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                                        .offset(28.dp * 0.52f - capW * CAP_BRIM_X, 18.dp * 0.21f - capH * CAP_BRIM_Y)
                                        .size(capW, capH)
                                        .graphicsLayer {
                                            rotationZ = -18f
                                            transformOrigin = TransformOrigin(CAP_BRIM_X, CAP_BRIM_Y)
                                        },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(if (linuxImmersive.active) 8.dp else 16.dp))
            } else if (linuxImmersive.active && linuxImmersive.theme.layout.hasLeading) {
                // Top-left window controls sit in this corner: omit the BitChord logo and wordmark
                // and shift the collapse toggle clear of the buttons in the shared header band.
                Row(
                    Modifier.fillMaxWidth().height(linuxImmersive.titleBarHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width((linuxImmersive.leadingInset - 12.dp).coerceAtLeast(0.dp)))
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = onToggleCollapse,
                        modifier = Modifier.size(28.dp).registerTitleBarInteractive("sidebar_toggle_expanded"),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.sidebar_toggle),
                            contentDescription = "Collapse sidebar",
                            tint = DesktopSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            } else {
                val brandScope = rememberCoroutineScope()
                val capWobble = remember { Animatable(0f) }
                val triggerSantaCap = onSantaCapTap?.let { tap ->
                    {
                        tap()
                        brandScope.launch {
                            capWobble.snapTo(0f)
                            capWobble.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = 260f), initialVelocity = 420f)
                        }
                        Unit
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (linuxImmersive.active) Modifier.height(linuxImmersive.titleBarHeight)
                            else Modifier.padding(top = 1.dp, bottom = 10.dp),
                        )
                        .padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .then(
                                if (triggerSantaCap != null) {
                                    Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClickLabel = "Play Christmas music",
                                            onClick = triggerSantaCap,
                                        )
                                } else {
                                    Modifier
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(24.dp).height(15.dp)) {
                            Image(
                                painter = painterResource(Res.drawable.bitchord_logo_original),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(DesktopForeground),
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (triggerSantaCap != null) {
                                val capW = 24.dp * (0.66f / CAP_BRIM_WIDTH)
                                val capH = capW * (CAP_UNITS_H / CAP_UNITS_W)
                                SantaCap(
                                    Modifier
                                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                                        .offset(24.dp * 0.52f - capW * CAP_BRIM_X, 15.dp * 0.21f - capH * CAP_BRIM_Y)
                                        .size(capW, capH)
                                        .graphicsLayer {
                                            rotationZ = -18f + capWobble.value
                                            transformOrigin = TransformOrigin(CAP_BRIM_X, CAP_BRIM_Y)
                                        },
                                )
                            }
                        }
                        // Keep the compact, proportional wordmark clear at 80% through 125%
                        // UI zoom. The SVG also has breathing room around its glyph outlines.
                        Spacer(Modifier.width(8.dp))
                        Image(
                            painter = painterResource(Res.drawable.bitchord_wordmark),
                            contentDescription = "BitChord",
                            modifier = Modifier
                                .width(74.dp * wordmarkScaleCompensation)
                                .height(15.dp * wordmarkScaleCompensation),
                            alignment = Alignment.CenterStart,
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(DesktopForeground),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = onToggleCollapse,
                        modifier = Modifier.size(28.dp).registerTitleBarInteractive("sidebar_toggle_expanded"),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.sidebar_toggle),
                            contentDescription = "Collapse sidebar",
                            tint = DesktopSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (linuxImmersive.active) Spacer(Modifier.height(8.dp))
            }
            var libraryExpanded by remember { mutableStateOf(true) }
            var playlistsExpanded by remember { mutableStateOf(true) }
            var spotifyPlaylistsExpanded by remember { mutableStateOf(true) }
            var serversExpanded by remember { mutableStateOf(true) }
            val webDavCfg by DesktopWebDavRepository.config.collectAsState()
            val smbPath by DesktopSmbRepository.sharePath.collectAsState()
            val webDavConfigured = webDavCfg.isConfigured
            val smbConfigured = smbPath.isNotBlank()
            val queued by DesktopDownloadQueue.active.collectAsState()
            DesktopSidebarItem(
                DesktopPrimaryNavigationIcons.Home,
                DesktopStrings["home", "Home"],
                !settingsOpen && destination == DesktopDestination.LISTEN_NOW,
                collapsed = collapsed,
                logo = Res.drawable.sidebar_nav_home,
                modifier = Modifier.registerTitleBarInteractive("sidebar_nav_home"),
            ) {
                onDestinationSelected(DesktopDestination.LISTEN_NOW)
            }
            Spacer(Modifier.height(1.dp))
            DesktopSidebarItem(
                DesktopPrimaryNavigationIcons.New,
                "New",
                !settingsOpen && destination == DesktopDestination.NEW,
                collapsed = collapsed,
                logo = Res.drawable.sidebar_nav_new,
            ) {
                onDestinationSelected(DesktopDestination.NEW)
            }
            Spacer(Modifier.height(1.dp))
            DesktopSidebarItem(
                DesktopPrimaryNavigationIcons.Search,
                "Search",
                !settingsOpen && (destination == DesktopDestination.SEARCH || destination == DesktopDestination.EXPLORE),
                collapsed = collapsed,
                logo = Res.drawable.sidebar_nav_search,
            ) {
                onDestinationSelected(DesktopDestination.SEARCH)
            }
            Spacer(Modifier.height(1.dp))
            DesktopSidebarItem(
                DesktopPrimaryNavigationIcons.Radio,
                "Radio",
                !settingsOpen && destination == DesktopDestination.RADIO,
                collapsed = collapsed,
                logo = Res.drawable.sidebar_nav_radio,
            ) {
                onDestinationSelected(DesktopDestination.RADIO)
            }
            Spacer(Modifier.height(8.dp))
            val playlistNavState = rememberLazyListState()
            if (collapsed) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    DesktopSidebarItem(
                        BitChordIcons.Clock,
                        "Recently Played",
                        !settingsOpen && destination == DesktopDestination.HISTORY,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_history,
                    ) { onDestinationSelected(DesktopDestination.HISTORY) }
                    DesktopSidebarItem(
                        DesktopIcons.Settings.Account,
                        "Artists",
                        !settingsOpen && destination == DesktopDestination.LIBRARY_ARTISTS,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_artists,
                    ) { onDestinationSelected(DesktopDestination.LIBRARY_ARTISTS) }
                    DesktopSidebarItem(
                        BitChordIcons.Library,
                        "Albums",
                        !settingsOpen && destination == DesktopDestination.LIBRARY_ALBUMS,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_albums,
                    ) { onDestinationSelected(DesktopDestination.LIBRARY_ALBUMS) }
                    DesktopSidebarItem(
                        BitChordIcons.MusicNote,
                        "Songs",
                        !settingsOpen && destination == DesktopDestination.LIBRARY_SONGS,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_songs,
                    ) { onDestinationSelected(DesktopDestination.LIBRARY_SONGS) }
                    DesktopSidebarItem(
                        DesktopIcons.Settings.Account,
                        "Made for You",
                        !settingsOpen && destination == DesktopDestination.LIBRARY_MADE_FOR_YOU,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_made_for_you,
                    ) { onDestinationSelected(DesktopDestination.LIBRARY_MADE_FOR_YOU) }
                    DesktopSidebarItem(
                        BitChordIcons.Download,
                        if (queued.isEmpty()) "Downloads" else "Downloads · ${queued.size}",
                        !settingsOpen && destination == DesktopDestination.DOWNLOADS,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_downloads,
                    ) { onDestinationSelected(DesktopDestination.DOWNLOADS) }
                    DesktopSidebarItem(
                        BitChordIcons.Library,
                        "Local Music",
                        !settingsOpen && destination == DesktopDestination.LOCAL_MUSIC,
                        collapsed = true,
                        logo = Res.drawable.sidebar_nav_local_music,
                    ) { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) }
                    DesktopSidebarItem(DesktopIcons.Actions.PlaylistPlay, "Browse playlists", false, collapsed = true) {
                        onToggleCollapse()
                    }
                }
            } else LazyColumn(
                state = playlistNavState,
                modifier = Modifier.fillMaxWidth().weight(1f).desktopTopScrollFade(playlistNavState),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                item(key = "section:library") {
                    DesktopSidebarSectionHeader(
                        title = "Library",
                        expanded = libraryExpanded,
                        onClick = { libraryExpanded = !libraryExpanded },
                        onReload = onReloadPlaylists,
                        reloading = playlistsLoading,
                    )
                }
                if (libraryExpanded) {
                    item(key = "library:recent") {
                        DesktopSidebarItem(
                            BitChordIcons.Clock,
                            "Recently Played",
                            !settingsOpen && destination == DesktopDestination.HISTORY,
                            logo = Res.drawable.sidebar_nav_history,
                        ) { onDestinationSelected(DesktopDestination.HISTORY) }
                    }
                    item(key = "library:artists") {
                        DesktopSidebarItem(
                            DesktopIcons.Settings.Account,
                            "Artists",
                            !settingsOpen && destination == DesktopDestination.LIBRARY_ARTISTS,
                            logo = Res.drawable.sidebar_nav_artists,
                        ) { onDestinationSelected(DesktopDestination.LIBRARY_ARTISTS) }
                    }
                    item(key = "library:albums") {
                        DesktopSidebarItem(
                            BitChordIcons.Library,
                            "Albums",
                            !settingsOpen && destination == DesktopDestination.LIBRARY_ALBUMS,
                            logo = Res.drawable.sidebar_nav_albums,
                        ) { onDestinationSelected(DesktopDestination.LIBRARY_ALBUMS) }
                    }
                    item(key = "library:songs") {
                        DesktopSidebarItem(
                            BitChordIcons.MusicNote,
                            "Songs",
                            !settingsOpen && destination == DesktopDestination.LIBRARY_SONGS,
                            logo = Res.drawable.sidebar_nav_songs,
                        ) { onDestinationSelected(DesktopDestination.LIBRARY_SONGS) }
                    }
                    item(key = "library:made-for-you") {
                        DesktopSidebarItem(
                            DesktopIcons.Settings.Account,
                            "Made for You",
                            !settingsOpen && destination == DesktopDestination.LIBRARY_MADE_FOR_YOU,
                            logo = Res.drawable.sidebar_nav_made_for_you,
                        ) { onDestinationSelected(DesktopDestination.LIBRARY_MADE_FOR_YOU) }
                    }
                    item(key = "library:downloads") {
                        DesktopSidebarItem(
                            BitChordIcons.Download,
                            if (queued.isEmpty()) "Downloads" else "Downloads · ${queued.size}",
                            !settingsOpen && destination == DesktopDestination.DOWNLOADS,
                            logo = Res.drawable.sidebar_nav_downloads,
                        ) { onDestinationSelected(DesktopDestination.DOWNLOADS) }
                    }
                    item(key = "library:local-music") {
                        DesktopSidebarItem(
                            BitChordIcons.Library,
                            "Local Music",
                            !settingsOpen && destination == DesktopDestination.LOCAL_MUSIC,
                            logo = Res.drawable.sidebar_nav_local_music,
                        ) { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) }
                    }
                }
                item(key = "section:playlists") {
                    Spacer(Modifier.height(8.dp))
                    DesktopSidebarSectionHeader(
                        title = "Playlists",
                        expanded = playlistsExpanded,
                        onClick = { playlistsExpanded = !playlistsExpanded },
                        onReload = onReloadPlaylists,
                        reloading = playlistsLoading,
                    )
                }
                if (playlistsExpanded) {
                    item(key = "playlists:all") {
                        DesktopSidebarItem(
                            icon = DesktopIcons.Navigation.AllPlaylistsGrid,
                            label = "All Playlists",
                            selected = !settingsOpen && openedCollectionId == null && destination == DesktopDestination.PLAYLISTS,
                        ) { onDestinationSelected(DesktopDestination.PLAYLISTS) }
                    }
                    items(accountPlaylists, key = { "account:${it.browseId}" }) { playlist ->
                        val isLiked = playlist.browseId == "VLLM" ||
                            playlist.browseId == "LM" ||
                            playlist.title.equals("Liked Music", ignoreCase = true)
                        DesktopSidebarItem(
                            icon = DesktopIcons.Actions.PlaylistPlay,
                            label = playlist.title,
                            selected = !settingsOpen && openedCollectionId == playlist.browseId,
                            leading = {
                                DesktopSidebarPlaylistThumb(
                                    thumbnailUrl = playlist.thumbnailUrl,
                                    isLikedMusic = isLiked,
                                )
                            },
                        ) { onOpenAccountPlaylist(playlist) }
                    }
                    items(localPlaylists, key = { "local:${it.id}" }) { playlist ->
                        val thumbUrl = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
                        DesktopSidebarItem(
                            icon = DesktopIcons.Actions.PlaylistPlay,
                            label = playlist.title,
                            selected = !settingsOpen && openedCollectionId == playlist.id,
                            leading = {
                                DesktopSidebarPlaylistThumb(
                                    thumbnailUrl = thumbUrl,
                                    isLikedMusic = false,
                                )
                            },
                        ) { onOpenLocalPlaylist(playlist) }
                    }
                    if (accountPlaylists.isEmpty() && localPlaylists.isEmpty()) {
                        item(key = "empty:playlists") {
                            Text(
                                "Your playlists will appear here",
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                color = DesktopSecondary.copy(alpha = 0.68f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                item(key = "section:spotify-playlists") {
                    Spacer(Modifier.height(8.dp))
                    DesktopSidebarSectionHeader(
                        title = "Spotify Playlists",
                        expanded = spotifyPlaylistsExpanded,
                        onClick = { spotifyPlaylistsExpanded = !spotifyPlaylistsExpanded },
                        onReload = if (spotifyConnected) onReloadSpotifyPlaylists else null,
                        reloading = spotifyLoading,
                    )
                }
                if (spotifyPlaylistsExpanded) {
                    when {
                        !spotifyConnected -> item(key = "spotify:connect") {
                            DesktopSidebarItem(
                                icon = DesktopIcons.Actions.PlaylistPlay,
                                label = "Connect Spotify",
                                selected = false,
                                logo = SharedUiRes.drawable.spotify_logo,
                            ) { onConnectSpotify() }
                        }
                        spotifyLoading && spotifyPlaylists.isEmpty() -> item(key = "spotify:loading") {
                            Text(
                                "Loading Spotify playlists…",
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                color = DesktopSecondary.copy(alpha = 0.68f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        spotifyPlaylists.isEmpty() -> item(key = "spotify:empty") {
                            Text(
                                "No Spotify playlists found",
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                color = DesktopSecondary.copy(alpha = 0.68f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        else -> {
                            item(key = "spotify:all") {
                                DesktopSidebarItem(
                                    icon = DesktopIcons.Navigation.AllPlaylistsGrid,
                                    label = "All Spotify Playlists",
                                    selected = !settingsOpen && openedCollectionId == null && destination == DesktopDestination.SPOTIFY,
                                ) { onDestinationSelected(DesktopDestination.SPOTIFY) }
                            }
                            items(spotifyPlaylists, key = { "spotify:${it.id}" }) { playlist ->
                                DesktopSidebarItem(
                                    icon = DesktopIcons.Actions.PlaylistPlay,
                                    label = playlist.name,
                                    selected = !settingsOpen && openedCollectionId == SPOTIFY_PAGE_PREFIX + playlist.id,
                                    leading = {
                                        DesktopSidebarPlaylistThumb(
                                            thumbnailUrl = playlist.imageUrl,
                                            isLikedMusic = false,
                                            fallbackLogo = SharedUiRes.drawable.spotify_logo,
                                        )
                                    },
                                ) { onOpenSpotifyPlaylist(playlist) }
                            }
                        }
                    }
                }
                item(key = "section:servers") {
                    Spacer(Modifier.height(8.dp))
                    DesktopSidebarSectionHeader(
                        title = "Servers",
                        expanded = serversExpanded,
                        onClick = { serversExpanded = !serversExpanded },
                    )
                }
                if (serversExpanded) {
                    if (webDavConfigured) {
                        item(key = "servers:webdav") {
                            DesktopSidebarItem(
                                icon = DesktopIcons.Settings.Globe,
                                label = "WebDAV",
                                selected = !settingsOpen && destination == DesktopDestination.WEBDAV,
                            ) { onDestinationSelected(DesktopDestination.WEBDAV) }
                        }
                    }
                    if (smbConfigured) {
                        item(key = "servers:smb") {
                            DesktopSidebarItem(
                                icon = DesktopIcons.Settings.NetworkDrive,
                                label = "SMB / NAS",
                                selected = !settingsOpen && destination == DesktopDestination.SMB,
                            ) { onDestinationSelected(DesktopDestination.SMB) }
                        }
                    }
                    item(key = "servers:connect") {
                        DesktopSidebarItem(
                            icon = DesktopIcons.Settings.ServerRack,
                            label = "Connect Server",
                            selected = false,
                        ) { onConnectServer() }
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = desktopChromeDivider().copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(6.dp))
            if (showAccountInSidebar) {
                if (collapsed) {
                    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                        DesktopAccountButton(avatar = accountAvatar, onClick = onOpenAccounts)
                    }
                } else Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .desktopHoverFill(corner = 7.dp, alpha = 0.07f)
                        .clickable(onClick = onOpenAccounts)
                        .padding(start = 14.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DesktopAccountButton(
                        avatar = accountAvatar,
                        onClick = onOpenAccounts,
                        avatarSize = 22.dp,
                        containerSize = 24.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        accountName,
                        color = DesktopForeground.copy(alpha = 0.90f),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(1.dp)
                .fillMaxHeight()
                .background(desktopChromeDivider()),
        )
    }
}

@Composable
private fun DesktopSidebarSectionHeader(
    title: String,
    expanded: Boolean,
    onClick: () -> Unit,
    onReload: (() -> Unit)? = null,
    reloading: Boolean = false,
) {
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 150),
        label = "sidebar-section-chevron",
    )
    val reloadAlpha by animateFloatAsState(
        targetValue = if (hovered && onReload != null) 1f else 0f,
        animationSpec = tween(durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 120),
        label = "sidebar-section-reload-alpha",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .hoverable(hoverInteraction)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = DesktopSecondary.copy(alpha = 0.62f),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (onReload != null) {
            val iconInteraction = remember { MutableInteractionSource() }
            val iconHovered by iconInteraction.collectIsHoveredAsState()
            val tint = DesktopSecondary.copy(alpha = if (iconHovered && !reloading) 0.95f else 0.6f)
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { alpha = reloadAlpha }
                    .clip(RoundedCornerShape(4.dp))
                    .hoverable(iconInteraction)
                    .then(
                        if (hovered) {
                            Modifier.clickable(
                                enabled = !reloading,
                                onClick = onReload,
                            )
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val spinAngle = if (reloading && !DesktopAppearanceSettings.reduceAnimation.value) {
                    val transition = rememberInfiniteTransition(label = "sidebar-section-reload-spin")
                    transition.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 750, easing = LinearEasing),
                        ),
                        label = "sidebar-section-reload-angle",
                    ).value
                } else {
                    0f
                }
                Icon(
                    imageVector = DesktopIcons.Actions.Refresh,
                    contentDescription = "Reload $title",
                    tint = tint,
                    modifier = Modifier
                        .size(12.dp)
                        .graphicsLayer { rotationZ = spinAngle },
                )
            }
            Spacer(Modifier.width(2.dp))
        }
        Icon(
            imageVector = DesktopIcons.Navigation.ChevronRight,
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            tint = DesktopSecondary.copy(alpha = 0.6f),
            modifier = Modifier.size(13.dp).rotate(chevronRotation),
        )
    }
}

@Composable
private fun DesktopSidebarPlaylistThumb(
    thumbnailUrl: String?,
    isLikedMusic: Boolean,
    fallbackLogo: org.jetbrains.compose.resources.DrawableResource? = null,
) {
    val shape = RoundedCornerShape(4.dp)
    val rimColor = if (DesktopTheme.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    when {
        isLikedMusic -> Box(
            Modifier
                .size(18.dp)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFFA2D48), Color(0xFFA855F7)),
                    ),
                )
                .border(0.5.dp, rimColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DesktopIcons.Player.FavoriteFilled,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(10.dp),
            )
        }
        !thumbnailUrl.isNullOrBlank() -> Box(
            Modifier
                .size(18.dp)
                .clip(shape)
                .border(0.5.dp, rimColor, shape),
        ) {
            DesktopArtwork(
                url = thumbnailUrl,
                px = 64,
                modifier = Modifier.fillMaxSize(),
            )
        }
        fallbackLogo != null -> Box(
            Modifier
                .size(18.dp)
                .clip(shape)
                .background(DesktopForeground.copy(alpha = 0.08f))
                .border(0.5.dp, rimColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(fallbackLogo),
                contentDescription = null,
                tint = DesktopSecondary,
                modifier = Modifier.size(12.dp),
            )
        }
        else -> Box(
            Modifier
                .size(18.dp)
                .clip(shape)
                .background(DesktopForeground.copy(alpha = 0.08f))
                .border(0.5.dp, rimColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DesktopIcons.Actions.PlaylistPlay,
                contentDescription = null,
                tint = DesktopSecondary,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesktopSidebarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    collapsed: Boolean = false,
    logo: org.jetbrains.compose.resources.DrawableResource? = null,
    leading: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val navShape = RoundedCornerShape(7.dp)
    val isDark = DesktopTheme.isDark
    val targetSidebarIconAccent = resolveDesktopSidebarNavAccent(
        baseAccent = DesktopTheme.palette.navAccent,
        pageBackdropColor = LocalDesktopArtistAccentColor.current,
        isDarkTheme = isDark,
    )
    val sidebarIconAccent by animateColorAsState(
        targetValue = targetSidebarIconAccent,
        animationSpec = tween(durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 280),
        label = "sidebar-nav-accent",
    )
    val selectedFill = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f)
    val textColor = if (selected) DesktopForeground else DesktopForeground.copy(alpha = 0.90f)
    if (collapsed) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
        ) {
            Box(
                modifier.fillMaxWidth().height(38.dp)
                    .clip(navShape)
                    .background(if (selected) selectedFill else Color.Transparent)
                    .desktopHoverFill(alpha = if (selected) 0.035f else 0.075f)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    when {
                        leading != null -> leading()
                        logo != null -> Icon(painterResource(logo), label, tint = sidebarIconAccent, modifier = Modifier.size(19.dp))
                        else -> Icon(icon, label, tint = sidebarIconAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(navShape)
            .background(if (selected) selectedFill else Color.Transparent)
            .desktopHoverFill(alpha = if (selected) 0.035f else 0.075f)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp, top = 4.5.dp, bottom = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            when {
                leading != null -> leading()
                logo != null -> Icon(painterResource(logo), label, tint = sidebarIconAccent, modifier = Modifier.size(19.dp))
                else -> Icon(icon, label, tint = sidebarIconAccent, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            color = textColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DesktopBottomChrome(
    compact: Boolean,
    destination: DesktopDestination,
    settingsOpen: Boolean,
    showPlayer: Boolean,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    onSeek: ((Long) -> Unit)?,
    volume: Float,
    muted: Boolean,
    onToggleMute: () -> Unit,
    pipOpen: Boolean,
    audioOutputOpen: Boolean,
    morphProgress: () -> Float = { 0f },
    onMiniPlayerBoundsChanged: ((Rect) -> Unit)? = null,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    sidePanel: DesktopSidePanel?,
    onDestinationSelected: (DesktopDestination) -> Unit,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: (Rect) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenPip: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenDetails: () -> Unit,
    liked: Boolean,
    onToggleLike: (() -> Unit)?,
    songMenu: (@Composable (DesktopMiniPlayerMenuActions) -> Unit)?,
    hiddenBehindPlayer: Boolean = false,
    onOpenArtist: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showPlayer) {
            DesktopMiniPlayer(
                song = song,
                isPlaying = isPlaying,
                isLoading = isLoading,
                previousEnabled = previousEnabled,
                position = position,
                durationMs = durationMs,
                onSeek = onSeek,
                volume = volume,
                muted = muted,
                onToggleMute = onToggleMute,
                pipOpen = pipOpen,
                audioOutputOpen = audioOutputOpen,
                morphProgress = morphProgress,
                onBoundsChanged = onMiniPlayerBoundsChanged,
                hiddenBehindPlayer = hiddenBehindPlayer,
                shuffle = shuffle,
                repeatMode = repeatMode,
                sidePanel = sidePanel,
                onExpand = onExpand,
                onPlayPause = onPlayPause,
                onPrevious = onPrevious,
                onNext = onNext,
                onShuffleChange = onShuffleChange,
                onRepeatModeChange = onRepeatModeChange,
                onVolumeChange = onVolumeChange,
                onOpenAudioOutput = onOpenAudioOutput,
                onOpenLyrics = onOpenLyrics,
                onOpenPip = onOpenPip,
                onOpenQueue = onOpenQueue,
                onOpenDetails = onOpenDetails,
                liked = liked,
                onToggleLike = onToggleLike,
                songMenu = songMenu,
                onOpenArtist = onOpenArtist,
            )
        }
        if (compact) DesktopFloatingNavigation(destination, settingsOpen, onDestinationSelected)
    }
}

@Composable
private fun DesktopFloatingNavigation(
    destination: DesktopDestination,
    settingsOpen: Boolean,
    onDestinationSelected: (DesktopDestination) -> Unit,
) {
    // Use the same mobile tab glyphs as the expanded sidebar; Search replaces legacy Explore.
    val tabs = listOf(
        DesktopDestination.LISTEN_NOW to (DesktopPrimaryNavigationIcons.Home to "Home"),
        DesktopDestination.NEW to (DesktopPrimaryNavigationIcons.New to "New"),
        DesktopDestination.SEARCH to (DesktopPrimaryNavigationIcons.Search to "Search"),
        DesktopDestination.RADIO to (DesktopPrimaryNavigationIcons.Radio to "Radio"),
        DesktopDestination.LIBRARY to (DesktopPrimaryNavigationIcons.Library to "Library"),
    )
    val selected: DesktopDestination? = if (settingsOpen) {
        null
    } else {
        when (destination) {
            DesktopDestination.EXPLORE -> DesktopDestination.SEARCH // Support restored legacy routes.
            DesktopDestination.LIBRARY_ARTISTS,
            DesktopDestination.LIBRARY_ALBUMS,
            DesktopDestination.LIBRARY_SONGS,
            DesktopDestination.LIBRARY_MADE_FOR_YOU,
            DesktopDestination.HISTORY,
            DesktopDestination.DOWNLOADS,
            DesktopDestination.LOCAL_MUSIC,
            DesktopDestination.PLAYLISTS,
            DesktopDestination.SPOTIFY,
            -> DesktopDestination.LIBRARY
            else -> tabs.firstOrNull { it.first == destination }?.first
        }
    }
    val shape = RoundedCornerShape(percent = 50)
    Surface(
        modifier = Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .clip(shape)
            .desktopBarGlass(shape, DesktopBlurArea.FLOATING_PLAYER),
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        val targetNavAccent = resolveDesktopSidebarNavAccent(
            baseAccent = DesktopTheme.palette.navAccent,
            pageBackdropColor = LocalDesktopArtistAccentColor.current,
            isDarkTheme = DesktopTheme.isDark,
        )
        val navAccent by animateColorAsState(
            targetValue = targetNavAccent,
            animationSpec = tween(durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 280),
            label = "floating-nav-accent",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabs.forEach { (item, iconAndLabel) ->
                val isSelected = item == selected
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (isSelected) navAccent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { onDestinationSelected(item) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(iconAndLabel.first, iconAndLabel.second, tint = if (isSelected) navAccent else DesktopSecondary, modifier = Modifier.size(20.dp))
                    Text(iconAndLabel.second, color = if (isSelected) DesktopForeground else DesktopSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
internal fun DesktopSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onFocusChanged: (Boolean) -> Unit = {},
    placeholder: String = "Search",
    pill: Boolean = false,
    searchHaze: HazeState? = null,
    settings: Boolean = false,
) {
    val searchShape = if (pill) RoundedCornerShape(percent = 50) else RoundedCornerShape(7.dp)
    val onShortcutFocusChanged = LocalDesktopShortcutTextFocus.current
    val shortcutModalVisible = LocalDesktopShortcutModalVisible.current
    val searchBlurReduced = !DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.SEARCH_PAGE)
    val searchSurface = if (settings) {
        Modifier.background(DesktopCardInsetFill, searchShape)
    } else if (searchHaze != null) {
        Modifier.desktopSearchGlass(searchHaze, searchShape, searchBlurReduced)
    } else if (searchBlurReduced) {
        Modifier.background(DesktopSearchFill, searchShape)
            .border(1.dp, DesktopForeground.copy(alpha = 0.10f), searchShape)
    } else {
        Modifier.desktopBarGlass(searchShape, DesktopBlurArea.SEARCH_PAGE)
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(if (pill) 42.dp else 36.dp)
            .clip(searchShape)
            .then(searchSurface)
            .then(if (settings) Modifier else Modifier.clickable { focusRequester.requestFocus() })
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = query,
            onValueChange = { value ->
                if (shortcutModalVisible?.invoke() != true) onQueryChange(value)
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (settings) Modifier.semantics { contentDescription = placeholder } else Modifier)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    onFocusChanged(it.isFocused)
                    onShortcutFocusChanged?.invoke(it.isFocused)
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                        onSearch()
                        true
                    } else {
                        false
                    }
                },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = DesktopForeground),
            cursorBrush = SolidColor(DesktopAccent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { innerTextField ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        BitChordIcons.Search,
                        contentDescription = if (settings) null else "Search",
                        tint = DesktopSecondary,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .then(if (settings) Modifier else Modifier.clickable { onSearch() })
                            .padding(3.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isBlank()) {
                            Text(placeholder, color = DesktopSecondary, maxLines = 1)
                        }
                        innerTextField()
                    }
                    if (pill && query.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onQueryChange("")
                                    focusRequester.requestFocus()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                DesktopIcons.Actions.Close,
                                "Clear search",
                                tint = DesktopSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            },
        )
    }
}

@Composable
internal fun DesktopFrame(
    containerColor: Color,
    hasFloatingPlayer: Boolean,
    homePanelOverlay: Boolean,
    fullBleedTop: Boolean = false,
    /** Set for a full-bleed page dark enough at the top to need light window buttons. */
    lightCaptionControls: Boolean = false,
    sidePanelOpen: Boolean = false,
    nowPlayingOverlayOpen: Boolean = false,
    playerOpenProgress: () -> Float = { 0f },
    menuPortal: DesktopMenuPortalState,
    playlistMenuActions: DesktopPlaylistMenuActions? = null,
    onMenuClosed: () -> Unit,
    modifier: Modifier = Modifier,
    sidebarCollapsed: Boolean,
    sidebarDrawerOpen: Boolean,
    onSidebarCollapsedChange: (Boolean) -> Unit,
    onSidebarDrawerOpenChange: (Boolean) -> Unit,
    /**
     * The open page's own colours, painted across the whole window rather than only the content
     * area, so the title bar, top bar and sidebar take their tint from the page they are framing
     * instead of staying a flat slab beside it.
     */
    /** Receives true when its solid base should be left clear for the system material. */
    backdrop: @Composable (transparentBase: Boolean) -> Unit,
    // Frame selects inline expanded, inline rail, or floating expanded presentation.
    sidebar: @Composable (Boolean, () -> Unit, () -> Unit) -> Unit,
    bottomBar: @Composable (Boolean) -> Unit,
    topBar: @Composable (Boolean) -> Unit,
    /** The column on the far side of the page — the lyrics or the queue, when one is open. */
    trailing: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    christmasSnowBurst: Int = 0,
    content: @Composable (PaddingValues) -> Unit,
) {
    val haze = remember { HazeState() }
    val menuHaze = remember { HazeState() }
    val overlayHaze = remember { HazeState() }
    val useSystemTitleBar by DesktopAppearanceSettings.useSystemTitleBar.collectAsState()
    val fullScreen by DesktopWindowMode.fullScreen.collectAsState()
    val windowsMicaActive = DesktopPlatform.isWindows &&
        DesktopWindowsNativeCaption.realMicaActive &&
        !fullScreen &&
        !(DesktopTheme.isDark && DesktopTheme.palette.sidebarSurface == Color.Black)
    val windowsMicaActiveState = rememberUpdatedState(windowsMicaActive)
    val appBackdrop = rememberLayerBackdrop {
        if (!windowsMicaActiveState.value) {
            drawRect(containerColor)
        }
        drawContent()
    }
    val menuBackdrop = rememberLayerBackdrop {
        drawRect(containerColor)
        drawContent()
    }
    val overlayBackdrop = rememberLayerBackdrop {
        drawRect(containerColor)
        drawContent()
    }
    menuPortal.onClosed = onMenuClosed
    val oldTopPlayerEnabled by DesktopAppearanceSettings.enableOldTopMusicPlayerStyle.collectAsState()
    val placement by DesktopWindowMode.placement.collectAsState()
    val uiScalePercent by DesktopUiScaleSettings.percent.collectAsState()
    val integratedCaptionActive = DesktopWindowsCaptionMetrics.isIntegratedTitleBarActive(
        isWindows = DesktopPlatform.isWindows,
        isFullscreen = fullScreen,
        isNativeCaptionAttached = DesktopWindowsNativeCaption.attachedRevision >= 0 && DesktopWindowsNativeCaption.isAttached,
        useSystemTitleBar = useSystemTitleBar,
    )
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val nativeWindow = LocalDesktopNativeWindow.current
    val linuxTheme = rememberLinuxWindowControlTheme(
        visible = DesktopPlatform.isLinux && !useSystemTitleBar,
        windowFocused = windowFocused,
    )
    val linuxImmersiveActive = DesktopPlatform.isLinux && !useSystemTitleBar && !fullScreen
    val linuxTitleBarHeight = DesktopLinuxCaptionMetrics.titleBarHeight(uiScalePercent)
    val linuxLeadingInset = if (linuxImmersiveActive) {
        DesktopLinuxCaptionMetrics.sideInset(linuxTheme.layout.leading.size, linuxTheme.style, uiScalePercent)
    } else 0.dp
    val linuxTrailingInset = if (linuxImmersiveActive) {
        DesktopLinuxCaptionMetrics.sideInset(linuxTheme.layout.trailing.size, linuxTheme.style, uiScalePercent)
    } else 0.dp
    val pageTrailingInset = if (sidePanelOpen) 0.dp else linuxTrailingInset
    val baseLinuxImmersiveState = DesktopLinuxImmersiveState(
        active = linuxImmersiveActive,
        legacyTopBar = oldTopPlayerEnabled,
        theme = linuxTheme,
        titleBarHeight = linuxTitleBarHeight,
        leadingInset = linuxLeadingInset,
        trailingInset = linuxTrailingInset,
        contentLeadingInset = 0.dp,
        pageTrailingInset = pageTrailingInset,
    )
    val hitTestRegistry = remember { DesktopTitleBarHitTestRegistry() }
    val windowActions = LocalDesktopWindowActions.current
    val density = LocalDensity.current
    val systemDensity = LocalDesktopSystemDensity.current ?: density
    val integratedTitleBarSpacerHeight = DesktopWindowsCaptionMetrics.integratedTitleBarHeight(uiScalePercent)
    val linuxDragHeightPx = with(density) {
        (if (oldTopPlayerEnabled && !nowPlayingOverlayOpen) DesktopWindowsCaptionMetrics.TOP_PLAYER_HEIGHT else linuxTitleBarHeight).toPx()
    }
    LaunchedEffect(
        DesktopWindowsNativeCaption.attachedRevision,
        integratedCaptionActive,
        oldTopPlayerEnabled,
        density,
        systemDensity,
    ) {
        if (DesktopPlatform.isWindows) {
            val heightPx = when {
                !integratedCaptionActive -> 0
                oldTopPlayerEnabled -> with(density) { DesktopWindowsCaptionMetrics.TOP_PLAYER_HEIGHT.roundToPx() }
                else -> with(systemDensity) { DesktopWindowsCaptionMetrics.INTEGRATED_TITLE_BAR_HEIGHT.roundToPx() }
            }
            DesktopWindowsNativeCaption.setTitleBarHeight(heightPx)
        }
    }
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val sidebarGlowEnabled by DesktopAppearanceSettings.sidebarGlow.collectAsState()
    val menuOpen = menuPortal.entry.value != null
    val reduceBlur = DesktopAppearanceSettings.isBlurReduced()
    val useBackdropForFrame = !reduceBlur && isRuntimeShaderSupported() &&
        (liquidGlassEnabled || sidebarGlowEnabled || sidebarDrawerOpen)
    val needAppBackdrop = useBackdropForFrame
    val needAppHaze = !reduceBlur && !needAppBackdrop
    val menuUseBackdrop = liquidGlassEnabled && isRuntimeShaderSupported()
    val overlayFlyoutOpen = isDesktopFlyoutOpen()
    val captureOverlayBackdrop = !reduceBlur && !nowPlayingOverlayOpen && overlayFlyoutOpen
    hitTestRegistry.overlayBlocked = menuOpen
    val hasIntegratedTitleBarSpacer = !oldTopPlayerEnabled && integratedCaptionActive && !fullBleedTop
    val linuxDragModifier = if (linuxImmersiveActive) {
        Modifier.pointerInput(nativeWindow, linuxImmersiveActive, linuxDragHeightPx, windowActions) {
            var lastTapTimeNs = 0L
            var lastTapPos = Offset.Zero
            awaitPointerEventScope {
                while (true) {
                    val downEvent = awaitPointerEvent(PointerEventPass.Main)
                    if (downEvent.type != PointerEventType.Press || !downEvent.buttons.isPrimaryPressed) continue
                    val down = downEvent.changes.firstOrNull { it.pressed } ?: continue
                    if (down.isConsumed || hitTestRegistry.overlayBlocked) continue
                    val pos = down.position
                    if (pos.y < 0f || pos.y > linuxDragHeightPx) continue
                    if (hitTestRegistry.interactiveRects.values.any { it.contains(pos) }) continue

                    var startedDrag = false
                    var released = false
                    while (true) {
                        val nextEvent = awaitPointerEvent(PointerEventPass.Main)
                        val change = nextEvent.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            released = !change.isConsumed
                            break
                        }
                        if (change.isConsumed) break
                        if ((change.position - pos).getDistance() > with(this) { 4.dp.toPx() }) {
                            startedDrag = true
                            change.consume()
                            val handled = DesktopLinuxWindowDrag.beginMoveResize(
                                nativeWindow,
                                DesktopLinuxWindowDrag.MOVE,
                            )
                            if (!handled && nativeWindow != null) {
                                val startPointer = runCatching { java.awt.MouseInfo.getPointerInfo()?.location }.getOrNull()
                                val startLoc = nativeWindow.location
                                if (startPointer != null) {
                                    while (true) {
                                        val moveEvent = awaitPointerEvent(PointerEventPass.Main)
                                        val moveChange = moveEvent.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!moveChange.pressed) break
                                        moveChange.consume()
                                        val curPointer = runCatching { java.awt.MouseInfo.getPointerInfo()?.location }.getOrNull() ?: continue
                                        nativeWindow.setLocation(
                                            startLoc.x + (curPointer.x - startPointer.x),
                                            startLoc.y + (curPointer.y - startPointer.y),
                                        )
                                    }
                                }
                            }
                            break
                        }
                    }
                    if (!startedDrag && released) {
                        val nowNs = System.nanoTime()
                        val doubleClickDist = with(this) { 8.dp.toPx() }
                        if (nowNs - lastTapTimeNs <= 400_000_000L && (pos - lastTapPos).getDistance() <= doubleClickDist) {
                            lastTapTimeNs = 0L
                            windowActions?.onToggleMaximize()
                        } else {
                            lastTapTimeNs = nowNs
                            lastTapPos = pos
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }
    val pageTitleTopPadding = if (hasIntegratedTitleBarSpacer) 0.dp else 8.dp
    CompositionLocalProvider(
        LocalDesktopHaze provides haze.takeIf { needAppHaze },
        LocalDesktopBackdrop provides appBackdrop.takeIf { needAppBackdrop },
        LocalDesktopMenuPortal provides menuPortal,
        LocalDesktopPlaylistMenuActions provides playlistMenuActions,
        LocalDesktopTitleBarHitTestRegistry provides hitTestRegistry,
        LocalDesktopIntegratedTitleBar provides hasIntegratedTitleBarSpacer,
        LocalDesktopPageTitleTopPadding provides pageTitleTopPadding,
        LocalDesktopLinuxImmersive provides baseLinuxImmersiveState,
        LocalDesktopWindowsMicaActive provides windowsMicaActive,
    ) {
        Box(
            modifier
                .fillMaxSize()
                .background(if (windowsMicaActive) Color.Transparent else containerColor)
                .then(linuxDragModifier)
                .desktopMenuPointer(menuPortal),
        ) {
            // Capture the visible page and expanded player, excluding the menu itself.
            Column(
                Modifier
                    .fillMaxSize()
                    .then(
                        when {
                            !menuOpen || reduceBlur -> Modifier
                            menuUseBackdrop -> Modifier.layerBackdrop(menuBackdrop)
                            else -> Modifier.hazeSource(menuHaze)
                        },
                    ),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .drawBehind {
                            val p = playerOpenProgress().coerceIn(0f, 1f)
                            if (p > 0.001f && p < 0.9995f) {
                                drawRect(Color.Black.copy(alpha = (p * 0.85f).coerceIn(0f, 0.85f)))
                            }
                        },
                ) {
                    BoxWithConstraints(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = playerOpenProgress().coerceIn(0f, 1f)
                                if (p > 0.001f && p < 0.9995f) {
                                    val geom = desktopPlayerModernSheetGeometry(p, size.height)
                                    scaleX = geom.backgroundScale
                                    scaleY = geom.backgroundScale
                                    translationY = geom.backgroundTranslationYDp.dp.toPx()
                                    if (geom.backgroundCornerRadiusDp > 0.5f) {
                                        clip = true
                                        shape = RoundedCornerShape(geom.backgroundCornerRadiusDp.dp)
                                    } else {
                                        clip = false
                                        shape = RectangleShape
                                    }
                                } else {
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationY = 0f
                                    clip = false
                                    shape = RectangleShape
                                }
                            }
                            .then(
                                when {
                                    !captureOverlayBackdrop -> Modifier
                                    needAppBackdrop -> Modifier.layerBackdrop(overlayBackdrop)
                                    else -> Modifier.hazeSource(overlayHaze)
                                },
                            ),
                    ) {
                        val narrow = DesktopSidebarWidthPolicy.shouldUseRail(maxWidth.value)
                        val inlineCollapsed = DesktopSidebarWidthPolicy.isInlineCollapsed(
                            maxWidth.value, sidebarCollapsed,
                        )
                        val drawerVisible = DesktopSidebarWidthPolicy.isDrawerVisible(
                            maxWidth.value, sidebarDrawerOpen,
                        )
                        val activeSidebarWidth = if (inlineCollapsed) 72.dp else 200.dp
                        val contentLeadingInset = (linuxLeadingInset - activeSidebarWidth).coerceAtLeast(0.dp)
                        val scopedLinuxImmersiveState = baseLinuxImmersiveState.copy(
                            contentLeadingInset = contentLeadingInset,
                        )
                        val sidePanelWidthPx = remember { mutableIntStateOf(0) }
                        var floatingPlayerDockHeightPx by remember { mutableIntStateOf(0) }
                        val floatingPlayerHeight = if (hasFloatingPlayer) {
                            val measured = with(density) { floatingPlayerDockHeightPx.toDp() }
                            // Match the default dock height (8.dp top + 58.dp pill + 20.dp bottom)
                            // on the initial frame before onSizeChanged reports to avoid any jump.
                            if (measured > 0.dp) measured else 86.dp
                        } else {
                            0.dp
                        }
                        val overlayState = rememberUpdatedState(homePanelOverlay)
                        val shelfEndInset = remember { { if (overlayState.value) sidePanelWidthPx.intValue else 0 } }
                        val playerEndPadding = with(density) { shelfEndInset().coerceAtLeast(0).toDp() }
                        val contentEndPadding = if (homePanelOverlay) 0.dp else with(density) {
                            sidePanelWidthPx.intValue.coerceAtLeast(0).toDp()
                        }
                        // Resizing back to desktop width must not reopen a stale drawer later.
                        LaunchedEffect(narrow) {
                            if (!narrow) onSidebarDrawerOpenChange(false)
                        }

                        CompositionLocalProvider(
                            LocalDesktopLinuxImmersive provides scopedLinuxImmersiveState,
                            LocalDesktopShelfEndInset provides shelfEndInset,
                            LocalDesktopFloatingPlayerHeight provides floatingPlayerHeight,
                        ) {
                            // Layer 1 (recorded into either appBackdrop or haze, never both): full-bleed backdrop + scrolling pages.
                            Box(
                                Modifier.fillMaxSize().then(
                                    when {
                                        needAppBackdrop -> Modifier.layerBackdrop(appBackdrop)
                                        needAppHaze -> Modifier.hazeSource(haze)
                                        else -> Modifier
                                    },
                                ),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (windowsMicaActive) {
                                                Modifier
                                                    .padding(start = activeSidebarWidth)
                                                    .background(containerColor)
                                            } else {
                                                Modifier
                                            },
                                        ),
                                ) { backdrop(false) }
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(start = activeSidebarWidth, end = contentEndPadding),
                                ) {
                                    // Only the legacy top player uses compact chrome at narrow widths.
                                    topBar(narrow)
                                    if (!oldTopPlayerEnabled && integratedCaptionActive && !fullBleedTop) {
                                        Spacer(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(integratedTitleBarSpacerHeight),
                                        )
                                    }
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        content(
                                            PaddingValues(
                                                start = 0.dp,
                                                end = 0.dp,
                                                bottom = when {
                                                    oldTopPlayerEnabled -> 16.dp
                                                    narrow && hasFloatingPlayer -> 132.dp
                                                    narrow -> 24.dp
                                                    else -> 132.dp
                                                },
                                            ),
                                        )
                                    }
                                }
                            }

                            // Layer 2: glass right side panel, floating bottom player, and docked glass left sidebar.
                            Box(
                                Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .onSizeChanged { sidePanelWidthPx.intValue = it.width },
                            ) {
                                trailing()
                            }

                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(start = activeSidebarWidth, end = playerEndPadding)
                                    .onSizeChanged { floatingPlayerDockHeightPx = it.height },
                                contentAlignment = Alignment.BottomCenter,
                            ) { bottomBar(false) }

                            Box(
                                Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight(),
                            ) {
                                sidebar(
                                    inlineCollapsed,
                                    {
                                        if (narrow) onSidebarDrawerOpenChange(true)
                                        else onSidebarCollapsedChange(!sidebarCollapsed)
                                    },
                                    { onSidebarDrawerOpenChange(false) },
                                )
                            }

                            // A temporary Task-Manager-style drawer: no reflow of the content below.
                            androidx.compose.animation.AnimatedVisibility(
                                visible = drawerVisible,
                                enter = fadeIn(animationSpec = tween(150)),
                                exit = fadeOut(animationSpec = tween(120)),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.26f))
                                        .plainClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { onSidebarDrawerOpenChange(false) },
                                )
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = drawerVisible,
                                modifier = Modifier.align(Alignment.CenterStart),
                                enter = slideInHorizontally(
                                    initialOffsetX = { -it / 3 }, animationSpec = tween(180),
                                ),
                                exit = slideOutHorizontally(
                                    targetOffsetX = { -it / 3 }, animationSpec = tween(140),
                                ),
                            ) {
                                val drawerShape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
                                Box(
                                    Modifier
                                        .width(200.dp)
                                        .fillMaxHeight()
                                        .shadow(elevation = 18.dp, shape = drawerShape)
                                        .clip(drawerShape),
                                ) {
                                    CompositionLocalProvider(LocalDesktopSidebarFloating provides true) {
                                        sidebar(
                                            false,
                                            { onSidebarDrawerOpenChange(false) },
                                            { onSidebarDrawerOpenChange(false) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    CompositionLocalProvider(
                        LocalDesktopHaze provides if (captureOverlayBackdrop) overlayHaze.takeIf { !needAppBackdrop } else haze.takeIf { needAppHaze },
                        LocalDesktopBackdrop provides if (captureOverlayBackdrop) overlayBackdrop.takeIf { needAppBackdrop } else appBackdrop.takeIf { needAppBackdrop },
                    ) {
                        overlay()
                    }
                    Snowfall(christmasSnowBurst)
                }
            }
            if (integratedCaptionActive && windowActions != null) {
                DesktopWindowsCaptionButtons(
                    isMaximized = placement == androidx.compose.ui.window.WindowPlacement.Maximized,
                    height = DesktopWindowsCaptionMetrics.INTEGRATED_TITLE_BAR_HEIGHT,
                    onMinimize = windowActions.onMinimize,
                    onToggleMaximize = windowActions.onToggleMaximize,
                    onClose = windowActions.onClose,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
            if (linuxImmersiveActive && windowActions != null) {
                val forceLightControls = lightCaptionControls || nowPlayingOverlayOpen
                val isMaximized = placement == androidx.compose.ui.window.WindowPlacement.Maximized
                if (linuxTheme.layout.hasLeading) {
                    DesktopLinuxCaptionButtonCluster(
                        buttons = linuxTheme.layout.leading,
                        style = linuxTheme.style,
                        isMaximized = isMaximized,
                        isLeading = true,
                        forceLightContent = forceLightControls,
                        kdeCloseHoverColor = linuxTheme.kdeCloseHoverColor,
                        onMinimize = windowActions.onMinimize,
                        onToggleMaximize = windowActions.onToggleMaximize,
                        onClose = windowActions.onClose,
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                }
                if (linuxTheme.layout.hasTrailing) {
                    DesktopLinuxCaptionButtonCluster(
                        buttons = linuxTheme.layout.trailing,
                        style = linuxTheme.style,
                        isMaximized = isMaximized,
                        isLeading = false,
                        forceLightContent = forceLightControls,
                        kdeCloseHoverColor = linuxTheme.kdeCloseHoverColor,
                        onMinimize = windowActions.onMinimize,
                        onToggleMaximize = windowActions.onToggleMaximize,
                        onClose = windowActions.onClose,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }
            DesktopLinuxWindowEdgeResizeOverlay(
                window = nativeWindow,
                enabled = linuxImmersiveActive && placement == androidx.compose.ui.window.WindowPlacement.Floating,
            )
            // Menus overlay the entire client area. They must never take space in the Column.
            CompositionLocalProvider(
                LocalDesktopHaze provides menuHaze.takeIf { menuOpen && !reduceBlur && !menuUseBackdrop },
                LocalDesktopBackdrop provides menuBackdrop.takeIf { menuOpen && !reduceBlur && menuUseBackdrop },
            ) {
                DesktopMenuPortal(menuPortal)
            }
        }
    }
}

/**
 * What [DesktopFrame] paints behind the window.
 *
 * [artworkUrl] is the page's lead artwork when it has one, and the mesh built from it is laid under
 * ink so a page of text stays readable over it.
 */
@Composable
private fun DesktopPageBackdrop(
    artworkUrl: String?,
    fallbackOverride: Color? = null,
    transparentBase: Boolean,
) {
    val fallbackColor = fallbackOverride ?: if (DesktopTheme.isLight) DesktopTheme.palette.replaySurface else DesktopBackground
    Box(
        Modifier
            .fillMaxSize()
            .then(if (transparentBase) Modifier else Modifier.background(fallbackColor)),
    ) {
        if (artworkUrl == null) return@Box
        DesktopMesh(artworkUrl)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.30f),
                        Color.Black.copy(alpha = 0.72f),
                        Color.Black.copy(alpha = 0.88f),
                    ),
                ),
            ),
        )
    }
}

/** What the mesh is averaged from — coarse by design. */
/** Whether AutoPlay may offer a song this session has already played or suggested. */
internal const val KEY_DONT_REPEAT_SUGGESTIONS = "dont_repeat_suggestions"

internal const val KEY_LIBRARY_SORT = "library_sort"

private const val MESH_SOURCE_PX = 120



/** Enough to scroll through, short of turning the shelf into the history page. */
/** The Library's "On device" cards — the phone's ids for the two folders, so their cards draw alike. */
private const val LOCAL_HISTORY_ID = "local:history"
private const val LOCAL_DOWNLOADS_ID = "local:downloads"
private const val LOCAL_MUSIC_ID = "local:all"
private const val LOCAL_PLAYLIST_PREFIX = "desktop-playlist:"



/**
 * An artist: their picture, the numbers under it, their top songs, and the carousels of what they
 * have released.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopArtistPage(
    state: UiState<ArtistPage>,
    fallbackName: String,
    artistBrowseId: String? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onRetry: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    /** The ⋮ on a top song, or a right-click on it. */
    onOpenMenu: (Song) -> Unit,
    onShelfItemClick: (ShelfItem, String?) -> Unit,
    /** Null for a guest: a channel subscription is the account's. */
    onToggleSubscription: ((SubscriptionState) -> Unit)?,
    onBackdropColor: ((Color) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    canGoBack: Boolean = false,
    contentPadding: PaddingValues,
) {
    // Use Continued's artist metadata and caching; keep Revived's UI and behaviour.
    val artistName = (state as? UiState.Success)?.data?.name?.takeIf(String::isNotBlank) ?: fallbackName
    // Canonicalize only the metadata lookup. The artist's displayed name stays Revived's.
    val lookupName = canonicalAppleArtistName(artistName)
    val artistKey = lookupName.filter(Char::isLetterOrDigit).lowercase()
    var appleArt by remember(artistKey) {
        mutableStateOf(DesktopAppleArtistArtRepository.cached(lookupName))
    }
    LaunchedEffect(artistKey) {
        appleArt = DesktopAppleArtistArtRepository.artFor(lookupName)
    }
    DesktopPageScaffold(contentPadding) {
        when (state) {
            UiState.Loading -> Box(Modifier.fillMaxSize()) {
                DesktopLoadingPage("Loading $fallbackName…")
            }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                DesktopErrorPage(state.message, onRetry)
            }
            is UiState.Success -> {
                val artist = state.data
                val name = artistName

                val palette = rememberDesktopArtworkPaletteOrNull(if (appleArt?.background != null) null else artist.thumbnailUrl)
                val artistTintArgb = appleArt?.background ?: palette?.primary?.toArgb()
                val targetArtistBackground = if (artistTintArgb != null) {
                    appleArtistWash(artistTintArgb)
                } else {
                    DesktopBackground
                }
                val artistBackground by animateColorAsState(
                    targetValue = targetArtistBackground,
                    animationSpec = tween(
                        durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 300,
                    ),
                    label = "artist-backdrop-wash",
                )
                DisposableEffect(artistBackground) {
                    onBackdropColor?.invoke(artistBackground)
                    onDispose {}
                }
                val artistForeground = Color.White
                val artistSecondary = Color.White.copy(alpha = 0.72f)
                val artistScheme = MaterialTheme.colorScheme.copy(
                    background = artistBackground,
                    surface = artistBackground,
                    surfaceVariant = artistBackground.copy(alpha = 0.94f),
                    onBackground = artistForeground,
                    onSurface = artistForeground,
                    onSurfaceVariant = artistSecondary,
                    outline = artistForeground.copy(alpha = 0.18f),
                    outlineVariant = artistForeground.copy(alpha = 0.10f),
                )

                val top = artist.songs.take(MAX_ARTIST_SONGS)
                // Restore Revived's original shelves, keeping the Music Videos section.
                val shelves = artist.sections.map { shelf ->
                    if (shelf.title.equals("Videos", ignoreCase = true) ||
                        shelf.title.equals("Music Videos", ignoreCase = true)
                    ) shelf.copy(title = "Music Videos") else shelf
                }
                val knownReleaseYears = remember(artist.sections) {
                    desktopArtistReleaseYears(artist.sections)
                }
                val missingReleaseIds = remember(top, knownReleaseYears) {
                    desktopArtistMissingReleaseIds(top, knownReleaseYears)
                }
                val fetchedReleaseYears = remember(artistKey, missingReleaseIds) {
                    mutableStateOf(emptyMap<String, String>())
                }
                LaunchedEffect(artistKey, missingReleaseIds) {
                    // Reuse the discography first; do not block the UI or download album tracks.
                    val permits = Semaphore(3)
                    coroutineScope {
                        missingReleaseIds.forEach { albumId ->
                            launch {
                                permits.withPermit {
                                    val year = withTimeoutOrNull(5_000L) {
                                        YtMusicRepository.albumHeaderSubtitle(albumId).getOrNull()
                                            ?.let(::desktopArtistReleaseYear)
                                    }
                                    if (year != null) {
                                        fetchedReleaseYears.value = fetchedReleaseYears.value + (albumId to year)
                                    }
                                }
                            }
                        }
                    }
                }
                val albumYears = knownReleaseYears + fetchedReleaseYears.value
                val latestRelease = shelves
                    .filter {
                        it.title.equals("Albums", ignoreCase = true) ||
                            it.title.equals("Singles", ignoreCase = true) ||
                            it.title.equals("Singles & EPs", ignoreCase = true)
                    }
                    .flatMap { it.items }
                    .maxByOrNull {
                        Regex("""\b(?:19|20)\d{2}\b""").find(it.subtitle)?.value?.toIntOrNull() ?: 0
                    }
                val subscription = artist.subscription
                val toggle = onToggleSubscription
                val toggleSubscription: (() -> Unit)? =
                    if (subscription != null && toggle != null) {
                        { toggle(subscription) }
                    } else {
                        null
                    }
                val artistListState = rememberLazyListState()
                val collapseProgress by remember(artistListState) {
                    derivedStateOf {
                        if (artistListState.firstVisibleItemIndex > 0) 1f
                        else (artistListState.firstVisibleItemScrollOffset / 340f).coerceIn(0f, 1f)
                    }
                }
                val ytHeroUrl = upgradeSquareYoutubeHero(artist.thumbnailUrl)
                val ytHeroDims by produceState<HeroDimensions?>(initialValue = null, key1 = ytHeroUrl) {
                    value = if (ytHeroUrl.isNullOrBlank()) null else withContext(Dispatchers.IO) {
                        DesktopArtworkCache.load(ytHeroUrl)?.let { HeroDimensions(it.width, it.height) }
                    }
                }
                val appleHeroUrl = appleArt?.heroUrl
                val appleHeroDims by produceState<HeroDimensions?>(initialValue = null, key1 = appleHeroUrl) {
                    value = if (appleHeroUrl.isNullOrBlank()) null else withContext(Dispatchers.IO) {
                        DesktopArtworkCache.load(appleHeroUrl)?.let { HeroDimensions(it.width, it.height) }
                    }
                }
                val heroSource = selectArtistHeroSource(
                    allowMotion = true,
                    apple = appleArt,
                    appleLoaded = appleHeroDims,
                    youtubeUrl = ytHeroUrl,
                    youtubeLoaded = ytHeroDims,
                )
                val circular = shouldUseCircularArtistHero(
                    heroSource = heroSource,
                    art = appleArt,
                    appleLoaded = appleHeroDims,
                    youtubeLoaded = ytHeroDims,
                )
                val artistBio = appleArt?.bio?.takeIf(String::isNotBlank) ?: artist.description?.takeIf(String::isNotBlank)
                var showingArtistInfo by remember(artistKey) { mutableStateOf(false) }
                var artistMenuExpanded by remember(artistKey) { mutableStateOf(false) }
                val artistShareUrl = appleArt?.pageUrl
                    ?: artistBrowseId?.takeIf(String::isNotBlank)?.let { "https://music.youtube.com/channel/$it" }
                val artistBackdrop = rememberLayerBackdrop {
                    drawRect(artistBackground)
                    drawContent()
                }
                val artistLinuxImmersive = LocalDesktopLinuxImmersive.current
                val artistTopBarHeightPx = with(LocalDensity.current) {
                    val linuxHeaderActive = artistLinuxImmersive.active && !artistLinuxImmersive.legacyTopBar
                    (if (linuxHeaderActive) artistLinuxImmersive.titleBarHeight else 56.dp).toPx()
                }
                val isArtistScrolled by remember(artistListState, artistTopBarHeightPx) {
                    derivedStateOf {
                        if (artistListState.firstVisibleItemIndex > 0) {
                            true
                        } else {
                            val heroItem = artistListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
                            if (heroItem == null) {
                                false
                            } else {
                                // Show the Liquid Glass bar, bottom divider, and artist title only once
                                // the hero cover art banner has scrolled completely above the top bar.
                                val heroBottomPx = heroItem.offset + heroItem.size
                                heroBottomPx <= artistTopBarHeightPx + 1f
                            }
                        }
                    }
                }

                MaterialTheme(colorScheme = artistScheme) {
                    CompositionLocalProvider(LocalContentColor provides artistForeground) {
                        val floatingPlayerHeight = LocalDesktopFloatingPlayerHeight.current
                        BoxWithConstraints(Modifier.fillMaxSize().background(artistBackground)) {
                            val viewportHeight = maxHeight
                            LazyColumn(
                                state = artistListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .layerBackdrop(artistBackdrop)
                                    .desktopTopScrollFade(artistListState, desktopAppleTopBarFadeHeight()),
                                contentPadding = pagePadding(bottom = 32.dp),
                            ) {
                                item(key = "artist-header") {
                                    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                                        val heroHeight = if (circular) {
                                            if (maxWidth < 650.dp) 392.dp else 446.dp
                                        } else {
                                            // Matches BitChord-PC ArtistPage.tsx: 1165/604 aspect ratio, min 340dp, max min(704dp, 82vh).
                                            val maxHeroHeight = minOf(704.dp, (viewportHeight * 0.82f).coerceAtLeast(340.dp))
                                            (maxWidth / HERO_BANNER_ASPECT).coerceIn(340.dp, maxHeroHeight)
                                        }
                                        val controlsBottomLift = computeArtistHeroControlsLiftDp(
                                            heroHeightDp = heroHeight.value,
                                            viewportHeightDp = viewportHeight.value,
                                            floatingPlayerHeightDp = floatingPlayerHeight.value,
                                            circular = circular,
                                        ).dp
                                        DesktopArtistBanner(
                                            fallbackUrl = ytHeroUrl,
                                            name = name,
                                            browseId = artistBrowseId,
                                            appleArt = appleArt,
                                            heroSource = heroSource,
                                            youtubeDims = ytHeroDims,
                                            appleDims = appleHeroDims,
                                            background = artistBackground,
                                            heroHeight = heroHeight,
                                            headerWidth = maxWidth,
                                            circular = circular,
                                            collapseProgress = collapseProgress,
                                            controlsBottomLift = controlsBottomLift,
                                            onPlay = { if (top.isNotEmpty()) onPlaySongs(top, 0) },
                                            onShuffle = { if (top.isNotEmpty()) onShuffle(top) },
                                            onToggleSubscription = toggleSubscription,
                                            subscribed = subscription?.subscribed == true,
                                            onShowInfo = artistBio?.let { { showingArtistInfo = true } },
                                        )
                                    }
                                }
    
                                // Continued's Latest Release / three-row Top Songs layout,
                                // using Revived's own card styling, scrolling, and menus.
                                if (top.isNotEmpty() || latestRelease != null) {
                                    item(key = "artist-highlights") {
                                        DesktopArtistHighlights(
                                            latest = latestRelease,
                                            songs = top,
                                            albumYears = albumYears,
                                            currentSong = currentSong,
                                            isPlaying = isPlaying,
                                            onReleaseClick = { release ->
                                                onShelfItemClick(release, "Latest Release")
                                            },
                                            onPlaySong = { index -> onPlaySongs(top, index) },
                                            onOpenMenu = onOpenMenu,
                                        )
                                    }
                                }

                                shelves.forEach { shelf ->
                                    item(key = "artist-shelf-${shelf.title}") {
                                        if (isSimilarArtistsShelf(shelf)) {
                                            DesktopSimilarArtistsShelf(shelf, onItemClick = onShelfItemClick)
                                        } else {
                                            DesktopShelf(shelf, onItemClick = onShelfItemClick, onOpenMenu = onOpenMenu)
                                        }
                                    }
                                }
    
                                artist.description?.takeIf(String::isNotBlank)?.let { blurb ->
                                    item(key = "artist-about") {
                                        Column(Modifier.padding(bottom = DESKTOP_SECTION_BOTTOM_PADDING)) {
                                            SectionTitle("About artist")
                                            Text(
                                                blurb,
                                                color = artistSecondary,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(horizontal = DesktopPageGutter),
                                            )
                                        }
                                    }
                                }
    
                                if (artist.subscriberCountText != null || artist.monthlyListenerCount != null) {
                                    item(key = "artist-stats") {
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = DesktopPageGutter),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            artist.subscriberCountText?.let {
                                                DesktopStatChip(
                                                    DesktopIcons.Settings.Account,
                                                    "${it.substringBefore(' ')} subscribers",
                                                )
                                            }
                                            artist.monthlyListenerCount?.let {
                                                DesktopStatChip(
                                                    DesktopIcons.Audio.GraphicEq,
                                                    "${it.substringBefore(' ')} monthly listeners",
                                                )
                                            }
                                        }
                                    }
                                }
    
                                if (top.isEmpty() && shelves.isEmpty()) {
                                    item(key = "artist-empty") {
                                        DesktopEmptyPage(
                                            DesktopIcons.Settings.Account,
                                            "Nothing to show for $name",
                                            "YouTube Music has no songs or releases on this page.",
                                        )
                                    }
                                }
                            }
                            CompositionLocalProvider(LocalDesktopBackdrop provides artistBackdrop) {
                                DesktopAlbumAppleTopBar(
                                    canGoBack = canGoBack,
                                    onBack = onBack,
                                    onShare = artistShareUrl?.let { url ->
                                        {
                                            DesktopExternalLinks.copy(url)
                                            DesktopTrackLog.log("copied a link to '$name'")
                                        }
                                    },
                                    moreOpen = artistMenuExpanded,
                                    onOpenMore = { artistMenuExpanded = true },
                                    moreMenu = {
                                        DesktopDropdownMenu(
                                            expanded = artistMenuExpanded,
                                            onDismissRequest = { artistMenuExpanded = false },
                                        ) {
                                            DesktopDropdownMenuItem(
                                                text = { Text(DesktopStrings["play", "Play"]) },
                                                onClick = { artistMenuExpanded = false; if (top.isNotEmpty()) onPlaySongs(top, 0) },
                                            )
                                            DesktopDropdownMenuItem(
                                                text = { Text(DesktopStrings["shuffle", "Shuffle"]) },
                                                onClick = { artistMenuExpanded = false; if (top.isNotEmpty()) onShuffle(top) },
                                            )
                                            if (toggleSubscription != null) {
                                                DesktopDropdownMenuItem(
                                                    text = { Text(if (subscription?.subscribed == true) "Unsubscribe" else "Subscribe") },
                                                    onClick = { artistMenuExpanded = false; toggleSubscription() },
                                                )
                                            }
                                            if (artistShareUrl != null) {
                                                DesktopDropdownMenuItem(
                                                    text = { Text("Copy artist link") },
                                                    onClick = {
                                                        artistMenuExpanded = false
                                                        DesktopExternalLinks.copy(artistShareUrl)
                                                        DesktopTrackLog.log("copied a link to '$name'")
                                                    },
                                                )
                                            }
                                            if (artistBio != null) {
                                                DesktopDropdownMenuItem(
                                                    text = { Text("Artist info") },
                                                    onClick = { artistMenuExpanded = false; showingArtistInfo = true },
                                                )
                                            }
                                        }
                                    },
                                    title = name,
                                    showSearch = false,
                                    scrolled = isArtistScrolled,
                                    backdropColor = artistBackground,
                                    modifier = Modifier.align(Alignment.TopCenter),
                                )
                            }
                            if (showingArtistInfo && artistBio != null) {
                                DesktopModalPortal {
                                    DesktopDialogFrame(
                                        onDismiss = { showingArtistInfo = false },
                                        maxWidth = 420.dp,
                                        dismissOnEscape = true,
                                    ) {
                                        DesktopDialogHeading(name, "About")
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 360.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 22.dp, vertical = 12.dp),
                                        ) {
                                            Text(
                                                artistBio,
                                                color = DesktopForeground.copy(alpha = 0.85f),
                                                style = MaterialTheme.typography.bodyMedium,
                                                lineHeight = 21.sp,
                                            )
                                        }
                                        DesktopDialogButtons(
                                            confirmLabel = DesktopStrings["close", "Close"],
                                            dismissLabel = null,
                                            onConfirm = { showingArtistInfo = false },
                                            onDismiss = { showingArtistInfo = false },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun shouldUseCircularArtistFallback(art: DesktopAppleArtistArt?): Boolean =
    art?.wideVideoUrl == null && art?.squareVideoUrl == null

internal fun shouldUseCircularArtistHero(
    heroSource: ArtistHeroSource,
    art: DesktopAppleArtistArt?,
    appleLoaded: HeroDimensions?,
    youtubeLoaded: HeroDimensions?,
): Boolean = when (heroSource) {
    ArtistHeroSource.APPLE_MOTION -> false
    ArtistHeroSource.APPLE -> {
        val hasBanner = art != null &&
            !art.heroSmall &&
            !art.heroCircular &&
            (appleLoaded?.let(::isRectangularBannerDimensions) ?: (art.heroAspect >= HERO_BANNER_MIN_ASPECT))
        !hasBanner
    }
    ArtistHeroSource.YOUTUBE -> !isRectangularBannerDimensions(youtubeLoaded)
    ArtistHeroSource.NONE -> true
}

internal fun shouldUseLetterboxFeatherMotion(
    art: DesktopAppleArtistArt?,
    videoAspect: Float?,
): Boolean =
    (art?.wideVideoUrl == null && art?.squareVideoUrl != null) ||
        (videoAspect != null && videoAspect >= 2.35f)

internal const val ARTIST_HERO_DEFAULT_BOTTOM_PADDING_DP = 24f
internal const val ARTIST_HERO_FLOATING_PLAYER_GAP_DP = 16f

/**
 * Computes extra upward lift (in dp) for the artist hero's bottom-center identity & action row
 * (Subscribe / Play / Shuffle) when it would otherwise overlap or fall behind the floating player.
 */
internal fun computeArtistHeroControlsLiftDp(
    heroHeightDp: Float,
    viewportHeightDp: Float,
    floatingPlayerHeightDp: Float,
    circular: Boolean,
    defaultBottomPaddingDp: Float = ARTIST_HERO_DEFAULT_BOTTOM_PADDING_DP,
    clearanceGapDp: Float = ARTIST_HERO_FLOATING_PLAYER_GAP_DP,
): Float {
    if (floatingPlayerHeightDp <= 0f || viewportHeightDp <= 0f || heroHeightDp <= 0f) return 0f
    val controlsBottomY = heroHeightDp - defaultBottomPaddingDp
    val safeBottomY = viewportHeightDp - (floatingPlayerHeightDp + clearanceGapDp)
    val overlap = controlsBottomY - safeBottomY
    if (overlap <= 0f) return 0f
    val minTopReserveDp = if (circular) 340f else 240f
    val maxLift = (heroHeightDp - defaultBottomPaddingDp - minTopReserveDp).coerceAtLeast(0f)
    return overlap.coerceAtMost(maxLift)
}

/**
 * Apple Music-style artist hero: full-screen motion when the artist has a looping clip
 * (with feathered letterbox/inset framing for ultra-wide or square-only clips), or a
 * centered circular portrait over an adaptive dark wash when no motion clip exists.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
private fun DesktopArtistBanner(
    fallbackUrl: String?,
    name: String,
    browseId: String?,
    appleArt: DesktopAppleArtistArt?,
    heroSource: ArtistHeroSource = ArtistHeroSource.APPLE_MOTION,
    youtubeDims: HeroDimensions? = null,
    appleDims: HeroDimensions? = null,
    background: Color,
    heroHeight: Dp,
    headerWidth: Dp,
    circular: Boolean,
    collapseProgress: Float,
    controlsBottomLift: Dp = 0.dp,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleSubscription: (() -> Unit)?,
    subscribed: Boolean,
    onShowInfo: (() -> Unit)?,
) {
    val reducedBlur = DesktopAppearanceSettings.isBlurReduced()
    val disableArtistVideo by DesktopAppearanceSettings.disableArtistVideo.collectAsState()
    val compact = headerWidth < 650.dp
    val motionUrl = if (heroSource == ArtistHeroSource.APPLE_MOTION && !disableArtistVideo) {
        appleArt?.wideVideoUrl ?: appleArt?.squareVideoUrl
    } else {
        null
    }
    var videoSize by remember(motionUrl) { mutableStateOf<Size?>(null) }
    val videoAspect = videoSize?.let { if (it.height > 0f) it.width / it.height else null }
    val letterboxFeather = !circular && motionUrl != null && shouldUseLetterboxFeatherMotion(appleArt, videoAspect)

    val ytAlignment = BiasAlignment(0f, artistHeroVerticalBias(youtubeDims))
    val appleAlignment = BiasAlignment(
        0f,
        artistHeroVerticalBias(
            appleDims ?: appleArt?.let { HeroDimensions((it.heroAspect * 1000f).toInt().coerceAtLeast(1), 1000) },
        ),
    )

    Box(Modifier.fillMaxWidth().height(heroHeight).background(background).clipToBounds()) {
        if (circular) {
            val backdropUrl = if (heroSource == ArtistHeroSource.YOUTUBE) {
                fallbackUrl
            } else {
                appleArt?.heroUrl ?: fallbackUrl
            }
            DesktopArtwork(
                backdropUrl,
                Modifier
                    .matchParentSize()
                    .blur(if (reducedBlur) 0.dp else 72.dp)
                    .graphicsLayer { alpha = 0.42f * (1f - collapseProgress * 0.55f) },
                px = HEADER_ART_PX,
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to background.copy(alpha = 0.28f),
                        0.55f to background.copy(alpha = 0.70f),
                        1f to background,
                    ),
                ),
            )
        } else {
            val heroHaze = remember { HazeState() }
            val stillGround = if (letterboxFeather && videoAspect != null && videoAspect >= 2.35f) {
                Color.Black
            } else {
                background
            }
            Box(Modifier.matchParentSize().hazeSource(heroHaze)) {
                Box(Modifier.matchParentSize().background(stillGround))
                if (!letterboxFeather || (appleArt?.wideVideoUrl == null && appleArt?.squareVideoUrl != null)) {
                    if (heroSource == ArtistHeroSource.YOUTUBE) {
                        DesktopArtwork(
                            fallbackUrl,
                            Modifier
                                .matchParentSize()
                                .then(if (letterboxFeather) Modifier.blur(if (reducedBlur) 0.dp else 44.dp).graphicsLayer { alpha = 0.36f } else Modifier),
                            alignment = ytAlignment,
                            px = null,
                        )
                    } else {
                        DesktopAppleArtistHero(
                            fallbackUrl = fallbackUrl,
                            appleUrl = appleArt?.heroUrl,
                            fallbackPx = null,
                            modifier = Modifier
                                .matchParentSize()
                                .then(if (letterboxFeather) Modifier.blur(if (reducedBlur) 0.dp else 44.dp).graphicsLayer { alpha = 0.36f } else Modifier),
                            fallbackAlignment = ytAlignment,
                            appleAlignment = appleAlignment,
                        )
                    }
                }

                motionUrl?.let { url ->
                    if (letterboxFeather) {
                        val isSquareOnly = appleArt?.wideVideoUrl == null && appleArt?.squareVideoUrl != null
                        val insetModifier = if (isSquareOnly) {
                            Modifier
                                .align(Alignment.Center)
                                .fillMaxHeight(0.86f)
                                .aspectRatio(1f)
                        } else {
                            Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .padding(horizontal = if (compact) 20.dp else 56.dp, vertical = 28.dp)
                                .fillMaxHeight()
                        }
                        DesktopContinuedArtistMotionView(
                            url = url,
                            modifier = insetModifier
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        Brush.horizontalGradient(
                                            0f to Color.Transparent,
                                            0.08f to Color.White,
                                            0.92f to Color.White,
                                            1f to Color.Transparent,
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                    drawRect(
                                        Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            0.10f to Color.White,
                                            0.86f to Color.White,
                                            1f to Color.Transparent,
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                },
                            isPlaying = !LocalArtworkScrolling.current(),
                            fallbackUrl = appleArt?.squareVideoUrl?.takeIf { it != url },
                            maxEdge = 960,
                            contentScale = ContentScale.Fit,
                            publishBackdrop = false,
                            onVideoSize = { videoSize = it },
                        )
                    } else {
                        DesktopContinuedArtistMotionView(
                            url = url,
                            modifier = Modifier.matchParentSize(),
                            isPlaying = !LocalArtworkScrolling.current(),
                            fallbackUrl = appleArt?.squareVideoUrl?.takeIf { it != url },
                            maxEdge = 960,
                            contentScale = ContentScale.Crop,
                            publishBackdrop = false,
                            onVideoSize = { videoSize = it },
                        )
                    }
                }
            }

            // Live Apple-style bottom blur over the playing video frames (only behind the lower
            // ~35% where the logo & controls sit, keeping the upper motion crisp and wide).
            if (!reducedBlur && !letterboxFeather) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.35f)
                        .hazeEffect(state = heroHaze) {
                            blurEnabled = true
                            backgroundColor = background
                            blurRadius = 32.dp
                            inputScale = HazeInputScale.FixedVisual(0.25f)
                            noiseFactor = 0f
                            tints = listOf(HazeTint(background.copy(alpha = 0.22f)))
                            mask = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.09f to Color.Transparent,
                                0.60f to Color.White.copy(alpha = 0.72f),
                                1f to Color.White,
                            )
                        },
                )
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.66f to Color.Transparent,
                        0.78f to background.copy(alpha = 0.30f),
                        0.90f to background.copy(alpha = 0.76f),
                        1f to background,
                    ),
                ),
            )
            // Subtle top chrome scrim for legibility of window controls & hero actions.
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.16f),
                        0.28f to Color.Transparent,
                        1f to Color.Transparent,
                    ),
                ),
            )
        }

        // Scroll cross-fade: scrolling down smoothly washes the motion backdrop into the solid ground.
        if (collapseProgress > 0.005f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = (collapseProgress * 0.78f).coerceIn(0f, 0.78f) }
                    .background(background),
            )
        }

        // Bottom-center identity (circular avatar if no motion, wordmark/title, and action buttons)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = controlsBottomLift)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to Color.Black.copy(alpha = if (circular) 0f else 0.22f),
                        1f to Color.Transparent,
                    ),
                )
                .padding(horizontal = DesktopPageGutter, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (circular) {
                    val portraitUrl = if (heroSource == ArtistHeroSource.YOUTUBE) {
                        fallbackUrl
                    } else {
                        appleArt?.portraitUrl ?: appleArt?.heroUrl ?: fallbackUrl
                    }
                    DesktopArtwork(
                        portraitUrl,
                        modifier = Modifier
                            .size(if (compact) 156.dp else 184.dp)
                            .clip(CircleShape)
                            .border(0.67.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        px = 400,
                    )
                }

                val maxLogoW = minOf(headerWidth.value * 0.36f, if (circular) 244f else 260f)
                val maxLogoH = if (circular) 76f else minOf(heroHeight.value * 0.19f, 100f)
                DesktopAppleArtistLogo(
                    url = appleArt?.logoUrl,
                    contentDescription = name,
                    artistName = name,
                    maxBoxWidthDp = maxLogoW,
                    maxBoxHeightDp = maxLogoH,
                    fallback = {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontSize = if (circular) 34.sp else 40.sp,
                                lineHeight = if (circular) 40.sp else 46.sp,
                                fontWeight = FontWeight.Bold,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.34f),
                                    offset = Offset(0f, 2f),
                                    blurRadius = 16f,
                                ),
                            ),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onToggleSubscription != null) {
                        DesktopArtistHeroAction(
                            contentDescription = if (subscribed) "Unsubscribe" else "Subscribe",
                            onClick = onToggleSubscription,
                        ) {
                            Image(
                                painter = painterResource(
                                    if (subscribed) Res.drawable.artist_hero_star_filled
                                    else Res.drawable.artist_hero_star_outline,
                                ),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(Color.White),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    val playButtonColor = appleArt?.keyColor
                        ?.let { Color(it) }
                        ?.takeIf { it.luminance() >= 0.45f }
                        ?: Color.White
                    val playTriangleTint = lerp(Color(0xFF141416), background, 0.50f)
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .shadow(6.dp, CircleShape)
                            .clip(CircleShape)
                            .background(playButtonColor)
                            .semantics { contentDescription = "Play $name" }
                            .clickable(onClick = onPlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.artist_hero_play),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(playTriangleTint),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.padding(start = 3.dp).size(22.dp),
                        )
                    }

                    DesktopArtistHeroAction(
                        icon = BitChordIcons.Shuffle,
                        contentDescription = "Shuffle",
                        onClick = onShuffle,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopArtistHeroAction(
    icon: ImageVector,
    contentDescription: String,
    size: Dp = 40.dp,
    iconSize: Dp = 19.dp,
    onClick: () -> Unit,
) {
    DesktopArtistHeroAction(
        contentDescription = contentDescription,
        size = size,
        onClick = onClick,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun DesktopArtistHeroAction(
    contentDescription: String,
    size: Dp = 40.dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Keep the shape explicit at every layer with subtle frosted glass border parity.
    Box(
        Modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.26f), CircleShape)
            .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .desktopHoverWash()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Continued's Latest Release + Top Songs placement, rendered with Revived styles. */
@Composable
private fun DesktopArtistHighlights(
    latest: ShelfItem?,
    songs: List<Song>,
    albumYears: Map<String, String>,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onReleaseClick: (ShelfItem) -> Unit,
    onPlaySong: (Int) -> Unit,
    onOpenMenu: (Song) -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(
            start = DesktopPageGutter,
            end = DesktopPageGutter,
            bottom = DESKTOP_SECTION_BOTTOM_PADDING,
        ),
    ) {
        val sideBySide = maxWidth >= 920.dp && latest != null && songs.isNotEmpty()
        if (sideBySide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                latest?.let { release ->
                    DesktopArtistLatestRelease(
                        release = release,
                        onClick = { onReleaseClick(release) },
                        modifier = Modifier.width(320.dp),
                    )
                }
                DesktopArtistTopSongs(
                    songs = songs,
                    albumYears = albumYears,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                    onPlaySong = onPlaySong,
                    onOpenMenu = onOpenMenu,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(DESKTOP_SECTION_BOTTOM_PADDING)) {
                latest?.let { release ->
                    DesktopArtistLatestRelease(
                        release = release,
                        onClick = { onReleaseClick(release) },
                        modifier = Modifier.width(320.dp),
                    )
                }
                if (songs.isNotEmpty()) {
                    DesktopArtistTopSongs(
                        songs = songs,
                        albumYears = albumYears,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        onPlaySong = onPlaySong,
                        onOpenMenu = onOpenMenu,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopArtistLatestRelease(
    release: ShelfItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp)
    Column(modifier) {
        SectionTitle("Latest Release", gutter = 0.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .height(145.dp)
                .hoverable(hoverInteraction)
                .desktopNoHoverClickable(hoverShape = shape, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(145.dp)
                    .clip(shape)
                    .background(DesktopGlass)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), shape),
            ) {
                DesktopArtwork(
                    release.thumbnailUrl,
                    Modifier.fillMaxSize(),
                    px = 320,
                    hoverMode = ArtworkHoverMode.DARKEN_ONLY,
                    hovered = hovered,
                )
            }
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp)) {
                Regex("""\b(?:19|20)\d{2}\b""").find(release.subtitle)?.value?.let { year ->
                    Text(
                        year,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    release.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    release.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Home-style multi-column track grid with dividers and live playing indicators. */
@Composable
private fun DesktopArtistTopSongs(
    songs: List<Song>,
    albumYears: Map<String, String>,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onPlaySong: (Int) -> Unit,
    onOpenMenu: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (songs.isEmpty()) return
    Column(modifier) {
        SectionTitle("Top Songs", gutter = 0.dp)
        BoxWithConstraints {
            val columnSpacing = DESKTOP_SHELF_SPACING
            val columnWidth = ((maxWidth - columnSpacing * 2) / 3).coerceAtLeast(210.dp)
            ShelfRow(
                contentPadding = PaddingValues(0.dp),
                horizontalArrangement = Arrangement.spacedBy(columnSpacing),
            ) {
                items(songs.withIndex().chunked(ARTIST_SONGS_PER_COLUMN)) { column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEachIndexed { rowIdx, (index, song) ->
                            val isCurrent = currentSong?.videoId == song.videoId || song.isSameTrackAs(currentSong)
                            CompactTrackRow(
                                title = song.title,
                                subtitle = desktopArtistTopSongSubtitle(song, albumYears),
                                thumbnailUrl = song.thumbnailUrl,
                                onClick = { onPlaySong(index) },
                                onLongPress = { onOpenMenu(song) },
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && isPlaying,
                                showTopDivider = rowIdx == 0,
                                showDivider = rowIdx < column.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopStatChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(7.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The artist page that is open, and the name to bill it under until it loads. */
/** The page an artist's tracks were started from. */
private fun artistSource(target: DesktopArtistTarget) =
    DesktopQueueSource(target.name, PlaybackSourceType.BROWSE, target.browseId)

/** The album or playlist a queue was started from. */
private fun collectionSource(collection: DesktopCollection) =
    DesktopQueueSource(collection.title, PlaybackSourceType.BROWSE, collection.browseId)

/** Where a queue was started from, for the player's "Playing from" caption. */
internal data class DesktopQueueSource(
    val title: String,
    val type: PlaybackSourceType,
    val id: String? = null,
)

/**
 * Where this row says it was played from, as the shared queue rules take it — the phone's
 * `play()` makes the same one from the first row of what it was handed.
 */
private fun Song.queueSource(): QueueSource = QueueSource(
    title = playbackSource ?: albumName ?: "Queue",
    type = playbackSourceType ?: PlaybackSourceType.QUEUE,
    id = playbackSourceId,
)

/** Stamps [source] onto a row, leaving one that already names its origin alone. */
private fun Song.withSource(source: DesktopQueueSource?): Song = when {
    source == null || playbackSource != null -> this
    else -> copy(
        playbackSource = source.title,
        playbackSourceType = source.type,
        playbackSourceId = source.id,
    )
}

private data class DesktopArtistTarget(val browseId: String, val name: String)
private data class DesktopBrowseTarget(val browseId: String, val title: String, val params: String?)

/** One place the window has been: which page, and whatever was open on it. */
private data class DesktopNavEntry(
    val destination: DesktopDestination,
    val artist: DesktopArtistTarget?,
    val collection: DesktopCollection?,
    val browse: DesktopBrowseTarget?,
    val mood: MoodGenre?,
    val showAll: HomeShelf?,
    val replay: Boolean,
    val settings: DesktopSettingsPage?,
) {
    /** What makes two entries the same place: an album that paged in more tracks has not moved. */
    val key: List<Any?>
        get() = listOf(destination, artist?.browseId, collection?.browseId, browse?.browseId, browse?.params, mood?.browseId, mood?.params, showAll?.title, replay, settings)
}

/** Deep enough for any way back anyone takes; the oldest fall off. */
private const val NAV_HISTORY_LIMIT = 50

@Composable
private fun DesktopHistoryPage(
    history: List<Song>,
    onSongClick: (Song) -> Unit,
    contentPadding: PaddingValues,
    menu: (@Composable (Song, Color) -> Unit)? = null,
) {
    val historyListState = rememberLazyListState()
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            if (linuxHeaderActive) {
                DesktopImmersivePageHeader(title = "Recently Played")
            }
            LazyColumn(
                state = historyListState,
                modifier = Modifier.fillMaxWidth().weight(1f).desktopTopScrollFade(historyListState),
                contentPadding = pagePadding(
                    start = DesktopPageGutter,
                    top = if (linuxHeaderActive) 4.dp else 0.dp,
                    end = DesktopPageGutter,
                    bottom = 32.dp,
                ),
            ) {
                if (!linuxHeaderActive) {
                    item(key = "history-heading") {
                        Text(
                            "Recently Played",
                            style = MaterialTheme.typography.headlineLarge,
                            color = DesktopForeground,
                            modifier = Modifier.padding(top = LocalDesktopPageTitleTopPadding.current, bottom = 12.dp),
                        )
                    }
                }
                if (history.isEmpty()) item { DesktopEmptyPage(BitChordIcons.Clock, "Nothing played yet", "Songs you play will show up here.") }
                else {
                    item(key = "history-track-header") { DesktopPlaylistTrackHeader() }
                    itemsIndexed(history, key = { _, song -> song.videoId }) { position, song ->
                        DesktopCompactCollectionTrackRow(
                            song = song,
                            trackNumber = null,
                            onPlay = { onSongClick(song) },
                            showDivider = position < history.lastIndex,
                            menu = { tint -> menu?.invoke(song, tint) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopDownloadsPage(
    persistence: DesktopPersistence,
    downloads: List<Song>,
    playlistRecords: List<DesktopPlaylistDownload>,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    playlistStaleIds: Set<String>,
    onSongClick: (Song) -> Unit,
    onOpenPlaylist: (DesktopPlaylistDownload) -> Unit,
    onUpdatePlaylist: (DesktopPlaylistDownload) -> Unit,
    onRemovePlaylist: (DesktopPlaylistDownload) -> Unit,
    contentPadding: PaddingValues,
    menu: (@Composable (Song, Color) -> Unit)? = null,
) {
    DesktopLocalMusicPage(
        persistence = persistence,
        songs = downloads,
        onSongClick = onSongClick,
        contentPadding = contentPadding,
        menu = menu,
        title = DesktopStrings["downloads", "Downloads"],
        subtitle = DesktopStrings["d_available_offline", "Available offline"],
        emptyIcon = BitChordIcons.Download,
        emptyTitle = DesktopStrings["d_no_downloads", "No downloads"],
        emptyDescription = DesktopStrings["d_downloaded_songs_will_appear_here", "Downloaded songs will appear here."],
        persistenceKey = "downloaded",
        playlistsTab = { view ->
            DesktopPlaylistDownloadsContent(
                records = playlistRecords,
                view = view,
                downloadedIds = downloadedIds,
                downloadInProgress = downloadInProgress,
                staleIds = playlistStaleIds,
                onOpen = onOpenPlaylist,
                onUpdate = onUpdatePlaylist,
                onRemove = onRemovePlaylist,
            )
        },
        songsEmptyTitle = "No downloaded songs",
        songsEmptyDescription = "Downloaded songs will appear here.",
    )
}

/** Downloaded collections can be browsed as covers or as full-width rows. */
@Composable
private fun DesktopPlaylistDownloadsContent(
    records: List<DesktopPlaylistDownload>,
    view: DesktopLibraryView,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    staleIds: Set<String>,
    onOpen: (DesktopPlaylistDownload) -> Unit,
    onUpdate: (DesktopPlaylistDownload) -> Unit,
    onRemove: (DesktopPlaylistDownload) -> Unit,
) {
    if (records.isEmpty()) {
        DesktopEmptyPage(
            BitChordIcons.Download,
            "No playlist downloads",
            "Download a playlist or album from its menu, and it will stand here.",
        )
        return
    }
    val showGrid = view == DesktopLibraryView.GRID
    val gridState = rememberLazyGridState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (showGrid) desktopShelfCardCount(maxWidth + DesktopPageGutter * 2) else 1
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize().desktopTopScrollFade(gridState),
            contentPadding = pagePadding(bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
            verticalArrangement = Arrangement.spacedBy(if (showGrid) 24.dp else 4.dp),
        ) {
            gridItems(records, key = DesktopPlaylistDownload::id) { record ->
                val progress = offlineProgress(record.songs, downloadedIds, downloadInProgress)
                val stale = record.id in staleIds
                val open = { onOpen(record) }
                val update = { onUpdate(record) }.takeIf { stale }
                val remove = { onRemove(record) }
                if (showGrid) {
                    DesktopPlaylistDownloadTile(record, progress, stale, open, update, remove)
                } else {
                    DesktopPlaylistDownloadRow(record, progress, stale, open, update, remove)
                }
            }
        }
    }
}

/** The decode a tile's cover asks for — wide enough that even the widest column keeps its detail. */
private const val TILE_ART_PX = 400

/** The tile a downloaded collection stands on — a square cover carrying its state, opened by a click, kept by its menu. */
@Composable
private fun DesktopPlaylistDownloadTile(
    record: DesktopPlaylistDownload,
    progress: DesktopPlaylistDownloadProgress,
    stale: Boolean,
    onOpen: () -> Unit,
    onUpdate: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val tileHoverInteraction = remember { MutableInteractionSource() }
    val tileHovered by tileHoverInteraction.collectIsHoveredAsState()
    Column(Modifier.fillMaxWidth().hoverable(tileHoverInteraction).desktopNoHoverClickable { onOpen() }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp))) {
            DesktopArtwork(
                record.thumbnailUrl,
                Modifier.matchParentSize(),
                px = TILE_ART_PX,
                hoverMode = ArtworkHoverMode.DARKEN_ONLY,
                hovered = tileHovered,
            )
            // A short scrim along the foot of the cover — the bar and the badges
            // read against busy artwork because of it.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.62f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.42f),
                        ),
                    ),
            )
            if (progress.downloading) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                    color = DesktopAccent,
                    trackColor = DesktopForeground.copy(alpha = 0.2f),
                )
            }
            when {
                progress.complete -> DesktopPlaylistDownloadTileBadge(
                    DesktopIcons.Actions.Downloaded,
                    "Available offline",
                    DesktopAccent,
                )
                stale -> DesktopPlaylistDownloadTileBadge(
                    DesktopIcons.Actions.Refresh,
                    "Update available",
                    DesktopSecondary,
                )
            }
            DesktopPlaylistDownloadMenuButton(
                onOpen, onUpdate, onRemove, modifier = Modifier.align(Alignment.TopEnd), visible = tileHovered,
            )
        }
        Spacer(Modifier.height(8.dp))
        DesktopPlaylistDownloadLabels(record, progress, stale)
    }
}

@Composable
private fun DesktopPlaylistDownloadRow(
    record: DesktopPlaylistDownload,
    progress: DesktopPlaylistDownloadProgress,
    stale: Boolean,
    onOpen: () -> Unit,
    onUpdate: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth()
            .hoverable(interaction)
            .clip(RoundedCornerShape(10.dp))
            .background(if (DesktopTheme.isDark) DesktopGlass.copy(alpha = 0.38f) else DesktopTheme.palette.cardInsetFill)
            .desktopNoHoverClickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopArtwork(
            record.thumbnailUrl,
            Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
            px = ROW_ART_PX,
            hoverMode = ArtworkHoverMode.DARKEN_ONLY,
            hovered = hovered,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            DesktopPlaylistDownloadLabels(record, progress, stale)
            if (progress.downloading) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.padding(top = 5.dp).width(160.dp).height(3.dp),
                    color = DesktopAccent,
                    trackColor = DesktopForeground.copy(alpha = 0.2f),
                )
            }
        }
        DesktopPlaylistDownloadMenuButton(onOpen, onUpdate, onRemove)
    }
}

@Composable
private fun DesktopPlaylistDownloadMenuButton(
    onOpen: () -> Unit,
    onUpdate: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    if (visible || open) {
        Box(modifier) {
            DesktopMoreButton(onClick = { open = true })
            if (open) {
                DesktopPlaylistDownloadRowMenu(
                    onOpen = onOpen,
                    onUpdate = onUpdate,
                    onRemove = onRemove,
                    onDismiss = { open = false },
                )
            }
        }
    }
}

@Composable
private fun DesktopPlaylistDownloadLabels(
    record: DesktopPlaylistDownload,
    progress: DesktopPlaylistDownloadProgress,
    stale: Boolean,
) {
    Text(
        record.title,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontWeight = FontWeight.Medium,
    )
    Text(
        playlistDownloadLine(record, progress, stale),
        color = DesktopSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The state chip at a tile's corner — the icon says where the collection stands, the dark disc backs it. */
@Composable
private fun DesktopPlaylistDownloadTileBadge(icon: ImageVector, contentDescription: String, tint: Color) {
    Box(
        Modifier
            .padding(8.dp)
            .size(26.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(16.dp))
    }
}

/** The billing line under the record's title — where it stands, in one clause. */
private fun playlistDownloadLine(
    record: DesktopPlaylistDownload,
    progress: DesktopPlaylistDownloadProgress,
    stale: Boolean,
): String {
    val billing = if (record.playlist) "Playlist" else "Album"
    return when {
        progress.downloading -> "$billing · ${progress.done + progress.active} of ${progress.total} downloading"
        stale -> "$billing · ${record.songs.size} songs · update available"
        progress.complete -> "$billing · ${record.songs.size} songs · available offline"
        progress.done > 0 -> "$billing · ${progress.done} of ${progress.total} downloaded"
        else -> "$billing · ${record.songs.size} songs"
    }
}

/** The tabs a local-music page can carry — the Downloads page inserts Playlists between Songs and Artists. */
internal enum class DownloadsTab(val label: String) {
    SONGS("Songs"),
    PLAYLISTS("Playlists"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
}

/** A local-music page's tab kinds in order — the Downloads page carries a Playlists tab between Songs and Artists. */
internal fun downloadsTabs(withPlaylists: Boolean): List<DownloadsTab> = buildList {
    add(DownloadsTab.SONGS)
    if (withPlaylists) add(DownloadsTab.PLAYLISTS)
    add(DownloadsTab.ARTISTS)
    add(DownloadsTab.ALBUMS)
}

/** A page with a Playlists tab opens on it — the downloaded collections are the page's own headline. */
internal fun downloadsDefaultTabIndex(tabs: List<DownloadsTab>): Int =
    tabs.indexOf(DownloadsTab.PLAYLISTS).takeIf { it >= 0 } ?: 0

@Composable
private fun DesktopLocalMusicPage(
    persistence: DesktopPersistence,
    songs: List<Song>,
    onSongClick: (Song) -> Unit,
    contentPadding: PaddingValues,
    loading: Boolean = false,
    title: String = "Local Music",
    subtitle: String = "Audio files found in Music and Downloads",
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector = BitChordIcons.MusicNote,
    emptyTitle: String = "No local music",
    emptyDescription: String = "Put audio files in your Music folder and reopen this page.",
    persistenceKey: String = "local",
    menu: (@Composable (Song, Color) -> Unit)? = null,
    /** A Playlists tab between Songs and Artists — the Downloads page's downloaded collections. */
    playlistsTab: (@Composable (DesktopLibraryView) -> Unit)? = null,
    /** Copy for the songs list's own empty state, for a page that has a playlists tab to show instead. */
    songsEmptyTitle: String = "No matching music",
    songsEmptyDescription: String = "Try a different search.",
) {
    // Tab kinds in order — the Downloads page carries a Playlists tab between Songs and Artists,
    // and opens on it: the downloaded collections are the page's own headline.
    val tabs = downloadsTabs(playlistsTab != null)
    var selectedTab by remember(persistenceKey) { mutableStateOf(downloadsDefaultTabIndex(tabs)) }
    var searchQuery by remember(persistenceKey) { mutableStateOf("") }
    var drillDown by remember(persistenceKey) { mutableStateOf<Pair<String, List<Song>>?>(null) }
    // Preserve the square grid introduced for Playlists and the list default for songs.
    val isPlaylistsTab = tabs[selectedTab] == DownloadsTab.PLAYLISTS && drillDown == null
    val viewKey = if (isPlaylistsTab) "${persistenceKey}_playlists_view" else "${persistenceKey}_view"
    val defaultView = if (isPlaylistsTab) DesktopLibraryView.GRID else DesktopLibraryView.LIST
    var view by remember(viewKey) {
        val savedView = persistence.string(viewKey, defaultView.name)
        mutableStateOf(DesktopLibraryView.entries.firstOrNull { it.name == savedView } ?: defaultView)
    }
    var sort by remember(persistenceKey) {
        mutableStateOf(
            runCatching {
                DesktopLibrarySort.valueOf(persistence.string("${persistenceKey}_sort", "TITLE_ASC"))
            }.getOrDefault(DesktopLibrarySort.TITLE_ASC),
        )
    }
    val filteredSongs = remember(songs, sort, searchQuery) {
        songs.sortedForDesktopLibrary(sort).filter { song ->
            searchQuery.isBlank() || song.title.contains(searchQuery, true) || song.artist.contains(searchQuery, true) ||
                song.albumName.orEmpty().contains(searchQuery, true)
        }
    }
    val artists = remember(filteredSongs) {
        DesktopLocalGroups.artists(filteredSongs).associate { it.title to it.songs }.entries.toList()
    }
    val albums = remember(filteredSongs) {
        DesktopLocalGroups.albums(filteredSongs).associate { it.title to it.songs }.entries.toList()
    }
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            if (linuxHeaderActive) {
                DesktopImmersivePageHeader(title = title)
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = DesktopPageGutter),
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (linuxHeaderActive) 0.dp else LocalDesktopPageTitleTopPadding.current, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!linuxHeaderActive) {
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineLarge,
                            color = DesktopForeground,
                        )
                    }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = selectedTab == index
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
                                .selectable(
                                    selected = selected,
                                    role = androidx.compose.ui.semantics.Role.Tab,
                                    onClick = { selectedTab = index },
                                )
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .width(172.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = BitChordIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp),
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                )
                            }
                            androidx.compose.foundation.text.BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = DesktopForeground),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .clickable {
                                sort = when (sort) {
                                    DesktopLibrarySort.TITLE_ASC -> DesktopLibrarySort.TITLE_DESC
                                    DesktopLibrarySort.TITLE_DESC -> DesktopLibrarySort.DATE_ADDED
                                    DesktopLibrarySort.DATE_ADDED -> DesktopLibrarySort.DATE_MODIFIED
                                    DesktopLibrarySort.DATE_MODIFIED -> DesktopLibrarySort.TITLE_ASC
                                }
                                persistence.saveString("${persistenceKey}_sort", sort.name)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "Sort: ${sort.label()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopForeground,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .clickable {
                                view = if (view == DesktopLibraryView.LIST) DesktopLibraryView.GRID else DesktopLibraryView.LIST
                                persistence.saveString(viewKey, view.name)
                            }
                            .padding(7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (view == DesktopLibraryView.LIST) BitChordIcons.GridView else BitChordIcons.ListView,
                            contentDescription = "Change view",
                            tint = DesktopForeground,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (loading) {
                DesktopLoadingPage("Scanning local music…")
            } else if (songs.isEmpty() && playlistsTab == null) {
                DesktopEmptyPage(emptyIcon, emptyTitle, emptyDescription)
            } else if (drillDown != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { drillDown = null }) { Icon(DesktopIcons.Navigation.ArrowBack, DesktopStrings["back", "Back"]) }
                    Text(drillDown!!.first, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                DesktopLibrarySongContent(drillDown!!.second, view, onSongClick, menu)
            } else when (tabs[selectedTab]) {
                DownloadsTab.SONGS -> DesktopLibrarySongContent(
                    filteredSongs,
                    view,
                    onSongClick,
                    menu,
                    emptyTitle = songsEmptyTitle,
                    emptyDescription = songsEmptyDescription,
                )
                DownloadsTab.PLAYLISTS ->
                    playlistsTab?.invoke(view)
                        ?: DesktopEmptyPage(emptyIcon, emptyTitle, emptyDescription)
                DownloadsTab.ARTISTS -> DesktopLibraryGroupingContent(artists, view, onGroupClick = { drillDown = it })
                DownloadsTab.ALBUMS -> DesktopLibraryGroupingContent(albums, view, onGroupClick = { drillDown = it })
            }
            }
        }
    }
}

private fun DesktopLibrarySort.label(): String = when (this) {
    DesktopLibrarySort.TITLE_ASC -> "A–Z"
    DesktopLibrarySort.TITLE_DESC -> "Z–A"
    DesktopLibrarySort.DATE_ADDED -> "Added"
    DesktopLibrarySort.DATE_MODIFIED -> "Modified"
}

@Composable
private fun DesktopLibrarySongContent(
    songs: List<Song>,
    view: DesktopLibraryView,
    onSongClick: (Song) -> Unit,
    menu: (@Composable (Song, Color) -> Unit)? = null,
    emptyTitle: String = "No matching music",
    emptyDescription: String = "Try a different search.",
) {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    if (songs.isEmpty()) {
        DesktopEmptyPage(BitChordIcons.Search, emptyTitle, emptyDescription)
    } else if (view == DesktopLibraryView.GRID) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = desktopShelfCardCount(maxWidth + DesktopPageGutter * 2)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize().desktopTopScrollFade(gridState),
                contentPadding = pagePadding(bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                gridItems(songs, key = Song::videoId) { song ->
                    val artworkHoverInteraction = remember { MutableInteractionSource() }
                    val artworkHovered by artworkHoverInteraction.collectIsHoveredAsState()
                    Column(Modifier.fillMaxWidth().hoverable(artworkHoverInteraction).desktopNoHoverClickable { onSongClick(song) }) {
                        DesktopArtwork(
                            song.thumbnailUrl,
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)),
                            hoverMode = ArtworkHoverMode.DARKEN_AND_PLAY,
                            hovered = artworkHovered,
                            isPlaying = song.hasActivePlayback(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(song.artist, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().desktopTopScrollFade(listState),
            contentPadding = pagePadding(bottom = 32.dp),
        ) {
            item(key = "library-song-track-header") { DesktopPlaylistTrackHeader() }
            itemsIndexed(songs, key = { _, song -> song.videoId }) { position, song ->
                DesktopCompactCollectionTrackRow(
                    song = song,
                    trackNumber = null,
                    onPlay = { onSongClick(song) },
                    showDivider = position < songs.lastIndex,
                    menu = { tint -> menu?.invoke(song, tint) },
                )
            }
        }
    }
}

@Composable
private fun DesktopLibraryGroupingContent(
    groups: List<Map.Entry<String, List<Song>>>,
    view: DesktopLibraryView,
    onGroupClick: (Pair<String, List<Song>>) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    if (groups.isEmpty()) {
        DesktopEmptyPage(BitChordIcons.Search, "Nothing here yet", "Music will be grouped as it is added.")
    } else if (view == DesktopLibraryView.GRID) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = desktopShelfCardCount(maxWidth + DesktopPageGutter * 2)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize().desktopTopScrollFade(gridState),
                contentPadding = pagePadding(bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(DESKTOP_SHELF_SPACING),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                gridItems(groups, key = { it.key }) { group ->
                    val artworkHoverInteraction = remember { MutableInteractionSource() }
                    val artworkHovered by artworkHoverInteraction.collectIsHoveredAsState()
                    Column(Modifier.fillMaxWidth().hoverable(artworkHoverInteraction).desktopNoHoverClickable { onGroupClick(group.key to group.value) }) {
                        DesktopArtwork(
                            group.value.firstOrNull()?.thumbnailUrl,
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape),
                            hoverMode = ArtworkHoverMode.DARKEN_ONLY,
                            hovered = artworkHovered,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(group.key, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text("${group.value.size} songs", color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().desktopTopScrollFade(listState),
            contentPadding = pagePadding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(groups, key = { it.key }) { group ->
                val artworkHoverInteraction = remember { MutableInteractionSource() }
                val artworkHovered by artworkHoverInteraction.collectIsHoveredAsState()
                Row(
                    Modifier.fillMaxWidth().hoverable(artworkHoverInteraction).desktopNoHoverClickable { onGroupClick(group.key to group.value) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DesktopArtwork(
                        group.value.firstOrNull()?.thumbnailUrl,
                        Modifier.size(54.dp).clip(CircleShape),
                        hoverMode = ArtworkHoverMode.DARKEN_ONLY,
                        hovered = artworkHovered,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(group.key, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text("${group.value.size} songs", color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(BitChordIcons.Play, DesktopStrings["open", "Open"], tint = DesktopSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopCollectionPage(
    collection: DesktopCollection,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    /** The three edits only a playlist's owner is offered. */
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    /** Copies the release's own YouTube Music link; null for anything with no link to share. */
    onShare: (() -> Unit)?,
    onRemoveFromPlaylist: ((Song) -> Unit)?,
    likedIds: Set<String>,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onDownloadAll: (List<Song>) -> Unit,
    signedIn: Boolean,
    onLibraryChanged: () -> Unit,
    onStartMix: (Song) -> Unit,
    onQueueSongs: (List<Song>, Boolean) -> Unit,
    songMenu: @Composable (Song, Int, Color, (() -> Unit)?) -> Unit,
    animatedCanvas: Boolean,
    onToggleLike: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onAddCollectionToPlaylist: ((List<Song>) -> Unit)? = null,
    onPlaylistReordered: ((List<Song>) -> Unit)? = null,
    onAddSuggestion: ((Song) -> Unit)? = null,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    /** The record for this page's whole-collection download, when one exists. */
    playlistDownload: DesktopPlaylistDownload?,
    /** The record's snapshot no longer matches the live listing. */
    playlistStale: Boolean = false,
    /** Throws the whole-collection download away; offered when a record exists. */
    onRemovePlaylistDownload: (() -> Unit)? = null,
    onBackdropColor: ((Color) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    canGoBack: Boolean = false,
    contentPadding: PaddingValues,
) {
    val songs = collection.songs
    val isPlaylist = collection.type == BrowseType.PLAYLIST
    val isAlbum = collection.type == BrowseType.ALBUM
    // The phone's "search this list": a filter over the rows already loaded.
    var searching by remember(collection.browseId) { mutableStateOf(false) }
    var listQuery by remember(collection.browseId) { mutableStateOf("") }
    val shownSongs = remember(songs, listQuery) {
        val needle = listQuery.trim()
        songs.withIndex().filter { (_, song) ->
            needle.isBlank() || song.title.contains(needle, ignoreCase = true) ||
                song.artist.contains(needle, ignoreCase = true) ||
                song.albumName.orEmpty().contains(needle, ignoreCase = true)
        }
    }
    var moreOpen by remember(collection.browseId) { mutableStateOf(false) }
    var albumInfoOpen by remember(collection.browseId) { mutableStateOf(false) }
    var reorderOpen by remember(collection.browseId) { mutableStateOf(false) }
    val canReorderPlaylist = isPlaylist && onPlaylistReordered != null &&
        collection.playlistId != null && songs.size > 1 && songs.all { !it.setVideoId.isNullOrBlank() }
    if (reorderOpen && canReorderPlaylist) {
        DesktopPlaylistReorderDialog(
            playlistId = collection.playlistId!!,
            playlistTitle = collection.title,
            songs = songs,
            onSaved = { reordered ->
                onPlaylistReordered?.invoke(reordered)
                reorderOpen = false
            },
            onDismiss = { reorderOpen = false },
        )
    }
    val scope = rememberCoroutineScope()
    val pinnedIds by DesktopAppUiHost.pinnedPlaylists.collectAsState()
    val playableSongs = remember(songs) { songs.filter { it.unresolvedSpotifyTrack() == null } }
    // A saved YouTube playlist/album can be toggled from its overflow. Spotify playlists
    // have no YouTube library state and are never rated against a Spotify identifier.
    var libraryState by remember(collection.browseId) {
        mutableStateOf<com.music.bitchord.data.model.LibraryState?>(null)
    }
    LaunchedEffect(collection.browseId, signedIn) {
        libraryState = if (signedIn && !collection.browseId.startsWith(SPOTIFY_PAGE_PREFIX)) {
            YtMusicRepository.releaseLibraryState(collection.browseId).getOrNull()
        } else null
    }
    val subtitleParts = collection.subtitle
        .split(" • ", " · ", " | ")
        .map(String::trim)
        .filter(String::isNotBlank)
    val credit = subtitleParts.firstOrNull {
        it.lowercase() !in setOf("album", "single", "ep", "playlist", "artist") &&
            !it.matches(Regex("\\d{4}")) &&
            !it.matches(Regex("\\d{1,2}:\\d{2}(?::\\d{2})?")) &&
            !it.matches(Regex("[0-9,.]+\\s*(?:songs?|tracks?)", RegexOption.IGNORE_CASE))
    }.orEmpty()
    val appleAlbumInfo by produceState<DesktopAppleAlbumInfo?>(null, collection.title, credit, collection.type) {
        value = if (collection.type == BrowseType.ALBUM) {
            DesktopAppleArtistArtRepository.albumInfoFor(
                album = collection.title,
                artist = credit.ifBlank { songs.firstOrNull()?.artist.orEmpty() },
            )
        } else {
            null
        }
    }
    val typeLabel = when (collection.type) {
        BrowseType.ALBUM -> "Album"
        BrowseType.PLAYLIST -> "Playlist"
        BrowseType.ARTIST -> "Artist"
        BrowseType.OTHER -> "Collection"
    }
    val totalSeconds = songs.sumOf { it.durationText.durationMillis() / 1_000L }
    val allDurationsKnown = songs.isNotEmpty() && songs.all { it.durationText.durationMillis() > 0L }
    val year = subtitleParts.firstOrNull { it.matches(Regex("\\d{4}")) }
    val albumArtist = credit.ifBlank { songs.firstOrNull()?.artist.orEmpty() }
    val albumYear = year ?: appleAlbumInfo?.releaseDate?.substringAfterLast(' ')
        ?.takeIf { it.matches(Regex("\\d{4}")) }
    val metadata = when {
        isPlaylist -> collectionPlaylistMetadata(collection.playlistId, subtitleParts)
        isAlbum -> listOfNotNull(appleAlbumInfo?.genre ?: typeLabel, albumYear).joinToString(" • ")
        else -> buildList {
            add(typeLabel)
            year?.let(::add)
            if (songs.isNotEmpty()) add("${songs.size} songs")
            if (totalSeconds > 0) add(formatCollectionDuration(totalSeconds))
        }.joinToString(" · ")
    }
    val description = collection.description?.trim()?.takeIf { it.isNotBlank() }
    if (isAlbum && albumInfoOpen) {
        DesktopAlbumInfoDialog(
            title = collection.title,
            artist = albumArtist,
            metadata = metadata,
            description = description,
            releaseDate = appleAlbumInfo?.releaseDate,
            copyright = appleAlbumInfo?.copyright,
            onDismiss = { albumInfoOpen = false },
        )
    }
    val collectionListState = remember(collection.browseId) { LazyListState() }
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    val albumTopBarHeight = if (linuxHeaderActive) linuxImmersive.titleBarHeight else 56.dp
    val albumMoreMenu: @Composable () -> Unit = {
        DesktopCollectionContextMenu(
            actions = DesktopCollectionMenuActions(
                onShuffle = { onShuffle(songs) },
                onFind = {
                    searching = !searching
                    if (!searching) listQuery = ""
                },
                onStartMix = playableSongs.firstOrNull()?.let { seed ->
                    { onStartMix(seed) }
                },
                onPlayNext = playableSongs.takeIf(List<Song>::isNotEmpty)?.let { queue ->
                    { onQueueSongs(queue, true) }
                },
                onAddToQueue = playableSongs.takeIf(List<Song>::isNotEmpty)?.let { queue ->
                    { onQueueSongs(queue, false) }
                },
                onAddToPlaylist = onAddCollectionToPlaylist
                    ?.takeIf { isAlbum && playableSongs.isNotEmpty() }
                    ?.let { add -> { add(playableSongs) } },
                onDownloadAll = playableSongs.takeIf(List<Song>::isNotEmpty)?.let { ready ->
                    { onDownloadAll(ready) }
                },
                playlistProgress = playlistDownload?.let { record ->
                    offlineProgress(record.songs, downloadedIds, downloadInProgress)
                },
                playlistStale = playlistStale,
                onRemovePlaylistDownload = onRemovePlaylistDownload,
                onShare = onShare,
                onSaveToLibrary = libraryState?.let { status ->
                    {
                        scope.launch {
                            YtMusicRepository.setSaved(status.playlistId, !status.saved)
                                .onSuccess {
                                    libraryState = status.copy(saved = !status.saved)
                                    onLibraryChanged()
                                }
                                .onFailure {
                                    DesktopPlayerHost.showMessage(
                                        "Could not update library: ${it.message ?: "Unknown error"}",
                                    )
                                }
                        }
                    }
                },
                savedToLibrary = libraryState?.saved == true,
                onPin = if (collection.type == BrowseType.PLAYLIST) {
                    { DesktopAppUiHost.togglePinnedPlaylist(collection.browseId) }
                } else null,
                pinned = collection.browseId in pinnedIds,
                onRename = onRename,
                onDelete = onDelete,
                onAlbumInfo = if (isAlbum) ({ albumInfoOpen = true }) else null,
            ),
            onDismiss = { moreOpen = false },
        )
    }
    val useAppleTopBar = isAlbum || isPlaylist
    val coverUrl = collection.thumbnailUrl ?: songs.firstOrNull()?.thumbnailUrl
    val collectionWashPalette = rememberDesktopArtworkPaletteOrNull(if (useAppleTopBar) coverUrl else null)
    val targetBackdropColor = if (useAppleTopBar && collectionWashPalette != null) {
        resolveCollectionBackdropWash(
            argb = collectionWashPalette.primary.toArgb(),
            isLightTheme = DesktopTheme.isLight,
            fallbackSurface = DesktopBackground,
        )
    } else {
        DesktopBackground
    }
    val pageBackdropColor by animateColorAsState(
        targetValue = targetBackdropColor,
        animationSpec = tween(
            durationMillis = if (DesktopAppearanceSettings.reduceAnimation.value) 0 else 300,
        ),
        label = "collection-backdrop-wash",
    )
    DisposableEffect(pageBackdropColor, useAppleTopBar) {
        if (useAppleTopBar) onBackdropColor?.invoke(pageBackdropColor)
        onDispose {}
    }
    val useDarkCollectionInk = useAppleTopBar && DesktopTheme.isLight
    val collectionForeground = when {
        !useAppleTopBar -> LocalContentColor.current
        useDarkCollectionInk -> DesktopTheme.palette.foreground
        else -> Color.White
    }
    val collectionSecondary = if (useDarkCollectionInk) {
        DesktopTheme.palette.foreground.copy(alpha = 0.62f)
    } else {
        Color.White.copy(alpha = 0.72f)
    }
    val collectionSubtleFill = if (useDarkCollectionInk) {
        Color.Black.copy(alpha = 0.06f)
    } else {
        Color.White.copy(alpha = 0.12f)
    }
    val collectionPlayBg = if (useDarkCollectionInk) Color(0xFF1C1C1E) else Color.White
    val collectionPlayFg = if (useDarkCollectionInk) Color.White else Color.Black
    val collectionScheme = if (useAppleTopBar) {
        MaterialTheme.colorScheme.copy(
            background = pageBackdropColor,
            surface = pageBackdropColor,
            surfaceVariant = pageBackdropColor.copy(alpha = 0.94f),
            onBackground = collectionForeground,
            onSurface = collectionForeground,
            onSurfaceVariant = collectionSecondary,
            outline = collectionForeground.copy(alpha = 0.18f),
            outlineVariant = collectionForeground.copy(alpha = 0.10f),
        )
    } else {
        MaterialTheme.colorScheme
    }
    val albumBackdrop = rememberLayerBackdrop {
        drawRect(pageBackdropColor)
        drawContent()
    }
    DesktopPageScaffold(contentPadding) {
        MaterialTheme(colorScheme = collectionScheme) {
        CompositionLocalProvider(LocalContentColor provides collectionForeground) {
        Box(Modifier.fillMaxSize().background(pageBackdropColor)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .then(if (useAppleTopBar) Modifier.layerBackdrop(albumBackdrop) else Modifier),
            ) {
                if (linuxHeaderActive && !useAppleTopBar) {
                    Spacer(Modifier.height(linuxImmersive.titleBarHeight))
                }
                LazyColumn(
                    state = collectionListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .desktopTopScrollFade(
                            collectionListState,
                            if (useAppleTopBar) desktopAppleTopBarFadeHeight() else 34.dp,
                        ),
                    contentPadding = pagePadding(
                        start = DesktopPageGutter,
                        top = when {
                            useAppleTopBar -> albumTopBarHeight + 8.dp
                            linuxHeaderActive -> 4.dp
                            else -> DesktopPageGutter
                        },
                        end = DesktopPageGutter,
                        bottom = 32.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
            item {
                // A compact web-player-scale detail header for BOTH albums and playlists.
                // Preserve the app's font family, theme, artwork renderer and menu behavior.
                val compactCollectionHeader =
                    collection.type == BrowseType.PLAYLIST || collection.type == BrowseType.ALBUM
                BoxWithConstraints(
                    Modifier.fillMaxWidth().padding(
                        start = 0.dp,
                        top = if (compactCollectionHeader) 4.dp else 0.dp,
                        bottom = if (compactCollectionHeader) 24.dp else 36.dp,
                    ),
                ) {
                    // Keep web-inspired proportions readable without assuming a screenshot scale.
                    // Move the actions below the header at narrow window widths.
                    val stacked = compactCollectionHeader && maxWidth < 580.dp
                    val playPillMinWidth = when {
                        !compactCollectionHeader -> 0.dp
                        maxWidth < 340.dp -> 88.dp
                        else -> 118.dp
                    }
                    val artworkSize = when {
                        !compactCollectionHeader -> 286.dp
                        stacked -> 144.dp
                        else -> 246.dp
                    }
                    // The services hang motion artwork off the release, so a page for one asks for
                    // it directly rather than picking a track and hoping it sits on the right
                    // edition.
                    val albumCanvas by produceState<DesktopCanvasArtwork?>(null, collection.title, animatedCanvas) {
                        value = if (!animatedCanvas) {
                            null
                        } else {
                            withContext(Dispatchers.IO) {
                                DesktopCanvasClient.lookupAlbum(
                                    collection.title,
                                    songs.firstOrNull()?.artist.orEmpty(),
                                )
                            }
                        }
                    }
                    val coverPalette = rememberArtworkColors(if (useAppleTopBar) null else coverUrl)
                    val glowColor = coverPalette.colors.firstOrNull() ?: DesktopAccent
                    val artworkShape = RoundedCornerShape(10.dp)
                    val artwork: @Composable () -> Unit = {
                        Box(Modifier.size(artworkSize), contentAlignment = Alignment.Center) {
                            if (!useAppleTopBar) {
                                // Soft color-matched radial aura kept slightly narrower than the 32.dp
                                // page gutter on the left/top so it fades cleanly before the sidebar.
                                Box(
                                    Modifier
                                        .requiredSize(artworkSize + 56.dp)
                                        .offset(y = 8.dp)
                                        .background(
                                            Brush.radialGradient(
                                                0.0f to glowColor.copy(alpha = 0.28f),
                                                0.62f to glowColor.copy(alpha = 0.10f),
                                                1.0f to Color.Transparent,
                                            ),
                                        ),
                                )
                                // Blurred artwork bleed: 0.95x recessed source shifted downward inside a
                                // generous transparent canvas gives Apple Music's soft side/top fade and
                                // richer downward spill without touching layer or gutter bounds.
                                Box(
                                    Modifier
                                        .requiredSize(artworkSize + 128.dp)
                                        .offset(y = 10.dp)
                                        .blur(24.dp, BlurredEdgeTreatment.Unbounded)
                                        .graphicsLayer { alpha = 0.44f },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    DesktopArtwork(
                                        coverUrl,
                                        Modifier.size(artworkSize * 0.95f),
                                    )
                                }
                            }
                            val shadowColor = if (useAppleTopBar) {
                                Color.Black.copy(alpha = if (useDarkCollectionInk) 0.22f else 0.45f)
                            } else {
                                glowColor.copy(alpha = 0.45f)
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .shadow(
                                        elevation = 20.dp,
                                        shape = artworkShape,
                                        clip = false,
                                        ambientColor = shadowColor,
                                        spotColor = shadowColor,
                                    )
                                    .clip(artworkShape),
                            ) {
                                DesktopArtwork(
                                    coverUrl,
                                    Modifier.fillMaxSize(),
                                )
                                albumCanvas?.let {
                                    DesktopCanvasView(it.url, Modifier.fillMaxSize(), fallbackUrl = it.fallbackUrl)
                                }
                            }
                        }
                    }
                    val headline: @Composable () -> Unit = {
                        Column {
                            // Album/playlist type remains in the metadata line; don't duplicate
                            // the large eyebrow above the compact title.
                            if (!compactCollectionHeader) {
                                Text(
                                    typeLabel.uppercase(),
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.2.sp,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Text(
                                collection.title,
                                style = if (compactCollectionHeader) {
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontSize = if (stacked) 22.sp else 25.sp,
                                        lineHeight = if (stacked) 27.sp else 30.sp,
                                    )
                                } else MaterialTheme.typography.displaySmall,
                                fontWeight = if (compactCollectionHeader) FontWeight.ExtraBold else FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val visibleCredit = if (isAlbum) albumArtist else credit
                            if (!isPlaylist && visibleCredit.isNotBlank()) {
                                Spacer(Modifier.height(if (compactCollectionHeader) 2.dp else 6.dp))
                                Text(
                                    visibleCredit,
                                    color = if (isAlbum) collectionForeground else DesktopAccent,
                                    style = if (compactCollectionHeader) {
                                        MaterialTheme.typography.titleMedium.copy(
                                            fontSize = if (stacked) 16.sp else 20.sp,
                                            lineHeight = if (stacked) 22.sp else 25.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    } else MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (metadata.isNotBlank()) {
                                Spacer(Modifier.height(if (compactCollectionHeader) 4.dp else 8.dp))
                                Text(
                                    metadata,
                                    color = collectionSecondary,
                                    style = if (compactCollectionHeader) {
                                        MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                                    } else MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    val blurb: @Composable () -> Unit = {
                        if (isPlaylist && description != null) {
                            Text(
                                description,
                                color = collectionSecondary,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // Keep the original Shuffle / Search / More handlers and menu anchor.
                    // Scale only the compact header controls; other screens stay untouched.
                    val actions: @Composable () -> Unit = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val buttonSize = if (compactCollectionHeader) 34.dp else 50.dp
                            if (useAppleTopBar) {
                                val savedToLibrary = libraryState?.saved == true
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(buttonSize)
                                            .clip(CircleShape)
                                            .background(collectionSubtleFill)
                                            .desktopHoverWash()
                                            .clickable { onShuffle(songs) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(Res.drawable.album_shuffle),
                                            contentDescription = DesktopStrings["shuffle", "Shuffle"],
                                            tint = collectionForeground,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Row(
                                        Modifier
                                            .height(buttonSize)
                                            .widthIn(min = playPillMinWidth)
                                            .clip(CircleShape)
                                            .background(collectionPlayBg)
                                            .desktopHoverWash()
                                            .clickable { if (songs.isNotEmpty()) onPlaySongs(songs, 0) }
                                            .padding(horizontal = 14.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(Res.drawable.album_play_fill),
                                            contentDescription = null,
                                            tint = collectionPlayFg,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            DesktopStrings["play", "Play"],
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
                                            color = collectionPlayFg,
                                        )
                                    }
                                    val canSave = libraryState != null || (onAddCollectionToPlaylist != null && playableSongs.isNotEmpty())
                                    if (canSave) {
                                        Box(
                                            Modifier
                                                .size(buttonSize)
                                                .clip(CircleShape)
                                                .background(collectionSubtleFill)
                                                .desktopHoverWash()
                                                .clickable {
                                                    val status = libraryState
                                                    if (status != null) {
                                                        scope.launch {
                                                            YtMusicRepository.setSaved(status.playlistId, !status.saved)
                                                                .onSuccess {
                                                                    libraryState = status.copy(saved = !status.saved)
                                                                    onLibraryChanged()
                                                                }
                                                                .onFailure {
                                                                    DesktopPlayerHost.showMessage(
                                                                        "Could not update library: ${it.message ?: "Unknown error"}",
                                                                    )
                                                                }
                                                        }
                                                    } else if (playableSongs.isNotEmpty()) {
                                                        onAddCollectionToPlaylist?.invoke(playableSongs)
                                                    }
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(
                                                    if (savedToLibrary) Res.drawable.album_checkmark else Res.drawable.album_plus,
                                                ),
                                                contentDescription = if (savedToLibrary) {
                                                    DesktopStrings["remove_from_library", "Remove from library"]
                                                } else {
                                                    DesktopStrings["save_to_library", "Save to library"]
                                                },
                                                tint = if (savedToLibrary) DesktopAccent else collectionForeground,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(if (compactCollectionHeader) 8.dp else 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DesktopCircleButton(
                                        BitChordIcons.Shuffle,
                                        DesktopStrings["shuffle", "Shuffle"],
                                        onClick = { onShuffle(songs) },
                                        size = buttonSize,
                                    )
                                    DesktopPlayPill(
                                        label = DesktopStrings["play", "Play"],
                                        onClick = { if (songs.isNotEmpty()) onPlaySongs(songs, 0) },
                                        iconOnly = !compactCollectionHeader,
                                        size = buttonSize,
                                        compact = compactCollectionHeader,
                                        minWidth = playPillMinWidth,
                                    )
                                    if (playableSongs.isNotEmpty()) {
                                        DesktopCircleButton(
                                            BitChordIcons.Download,
                                            DesktopStrings["download", "Download"],
                                            onClick = { onDownloadAll(playableSongs) },
                                            size = buttonSize,
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(if (compactCollectionHeader) 8.dp else 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DesktopCircleButton(
                                        if (searching) DesktopIcons.Actions.Close else BitChordIcons.Search,
                                        if (searching) DesktopStrings["close_search", "Close search"] else DesktopStrings["search_this_list", "Search this list"],
                                        onClick = {
                                            searching = !searching
                                            if (!searching) listQuery = ""
                                        },
                                        size = buttonSize,
                                    )
                                    Box {
                                        DesktopCircleButton(
                                            DesktopIcons.Actions.More,
                                            DesktopStrings["more", "More"],
                                            onClick = { moreOpen = true },
                                            size = buttonSize,
                                        )
                                        if (moreOpen) {
                                            albumMoreMenu()
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (stacked) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                artwork()
                                Column(Modifier.weight(1f)) { headline() }
                            }
                            if (isPlaylist && description != null) {
                                Spacer(Modifier.height(8.dp))
                                blurb()
                            }
                            Spacer(Modifier.height(8.dp))
                            actions()
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = if (compactCollectionHeader) Alignment.Top else Alignment.CenterVertically,
                        ) {
                            artwork()
                            Spacer(Modifier.width(30.dp))
                            Column(
                                modifier = Modifier.weight(1f).then(
                                    if (compactCollectionHeader) Modifier.heightIn(min = artworkSize) else Modifier
                                ),
                            ) {
                                if (compactCollectionHeader) {
                                    Spacer(Modifier.weight(1f))
                                    headline()
                                    Spacer(Modifier.weight(1f))
                                    if (isPlaylist && description != null) {
                                        blurb()
                                        Spacer(Modifier.weight(1f))
                                    }
                                    actions()
                                } else {
                                    headline()
                                    Spacer(Modifier.height(24.dp))
                                    actions()
                                }
                            }
                        }
                    }
                }
            }
            if (!useAppleTopBar && searching) {
                item(key = "collection-search") {
                    DesktopSearchField(
                        query = listQuery,
                        onQueryChange = { listQuery = it },
                        onSearch = {},
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        placeholder = DesktopStrings["search_this_list", "Search this list"],
                    )
                }
            }
            if (shownSongs.isNotEmpty()) {
                when {
                    isPlaylist -> item(key = "playlist-track-header") { DesktopPlaylistTrackHeader() }
                    isAlbum -> item(key = "album-track-start") {
                        CompactTrackDivider(Modifier.padding(horizontal = CollectionTrackInset))
                    }
                }
            }
            itemsIndexed(shownSongs, key = { _, (index, song) -> "${song.videoId}-$index" }) { position, (index, song) ->
                val onRemove = onRemoveFromPlaylist?.takeIf { song.setVideoId != null }
                if (isPlaylist || isAlbum) {
                    DesktopCompactCollectionTrackRow(
                        song = song,
                        trackNumber = if (isAlbum) index + 1 else null,
                        onPlay = { onPlaySongs(songs, index) },
                        showDivider = position < shownSongs.lastIndex || collection.continuation != null,
                        menu = { tint -> songMenu(song, index, tint, onRemove?.let { { it(song) } }) },
                    )
                } else {
                    DesktopCollectionSongRow(
                        striped = position % 2 == 1,
                        song = song,
                        liked = song.videoId in likedIds,
                        onClick = { _ -> onPlaySongs(songs, index) },
                        onToggleLike = onToggleLike.takeUnless { song.unresolvedSpotifyTrack() != null },
                        onDownload = onDownload.takeUnless { song.unresolvedSpotifyTrack() != null },
                        onAddToPlaylist = onAddToPlaylist.takeUnless { song.unresolvedSpotifyTrack() != null },
                        downloaded = song.videoId in downloadedIds,
                        downloadInProgress = song.videoId in downloadInProgress,
                        number = index + 1,
                        onRemove = onRemove,
                        menu = { songMenu(song, index, DesktopForeground.copy(alpha = 0.75f), null) },
                    )
                }
            }
            if ((isAlbum || isPlaylist) && !collection.loading && collection.continuation == null && !loadingMore) {
                item(key = "collection-track-footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (canReorderPlaylist) {
                            Row(
                                modifier = Modifier
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(collectionSubtleFill)
                                    .clickable { reorderOpen = true }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    DesktopIcons.Actions.Reorder,
                                    contentDescription = "Reorder playlist",
                                    tint = collectionForeground,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Reorder songs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = collectionForeground,
                                )
                            }
                        }
                        appleAlbumInfo?.releaseDate?.let { date ->
                            Text(
                                text = date,
                                style = MaterialTheme.typography.bodySmall,
                                color = collectionSecondary,
                            )
                        }
                        val trackCount = if (songs.size == 1) "1 song" else "${songs.size} songs"
                        Text(
                            text = if (allDurationsKnown) "$trackCount • ${formatCollectionDuration(totalSeconds)}" else trackCount,
                            style = MaterialTheme.typography.bodySmall,
                            color = collectionSecondary,
                        )
                        appleAlbumInfo?.copyright?.let { copy ->
                            Text(
                                text = copy,
                                style = MaterialTheme.typography.bodySmall,
                                color = collectionSecondary,
                            )
                        }
                    }
                }
                val suggestPlaylistId = collection.playlistId
                if (isPlaylist && onAddSuggestion != null && suggestPlaylistId != null && songs.isNotEmpty()) {
                    item(key = "collection-suggestions") {
                        DesktopPlaylistSuggestionsSection(
                            playlistId = suggestPlaylistId,
                            songs = songs,
                            onPlaySong = { song -> onPlaySongs(listOf(song), 0) },
                            onAddSong = onAddSuggestion,
                        )
                    }
                }
            }
            if (collection.continuation != null) {
                // Reaching this row is what asks for the next page, the way the home feed pages.
                item(key = "collection-more") {
                    LaunchedEffect(songs.size) { onLoadMore() }
                    Box(
                        Modifier.fillMaxWidth().height(72.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loadingMore) {
                            CircularProgressIndicator(
                                color = DesktopAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
            }
            }
            if (useAppleTopBar) {
                val isAlbumScrolled by remember(collectionListState) {
                    derivedStateOf {
                        collectionListState.firstVisibleItemIndex > 0 ||
                            collectionListState.firstVisibleItemScrollOffset > 8
                    }
                }
                val showCollectionTopBarTitle by remember(collectionListState) {
                    derivedStateOf {
                        collectionListState.firstVisibleItemIndex > 0 ||
                            collectionListState.firstVisibleItemScrollOffset > 120
                    }
                }
                CompositionLocalProvider(LocalDesktopBackdrop provides albumBackdrop) {
                    DesktopAlbumAppleTopBar(
                        query = listQuery,
                        onQueryChange = { listQuery = it },
                        canGoBack = canGoBack,
                        onBack = onBack,
                        onShare = onShare,
                        moreOpen = moreOpen,
                        onOpenMore = { moreOpen = true },
                        moreMenu = albumMoreMenu,
                        title = collection.title,
                        subtitle = if (isPlaylist) {
                            metadata.takeIf { it.isNotBlank() }
                        } else {
                            albumArtist.ifBlank { metadata }.takeIf { it.isNotBlank() }
                        },
                        titleVisible = showCollectionTopBarTitle,
                        showSearch = true,
                        searchPlaceholder = if (isPlaylist) {
                            DesktopStrings["find_in_playlist", "Find in Playlist"]
                        } else {
                            DesktopStrings["find_in_album", "Find in Album"]
                        },
                        scrolled = isAlbumScrolled,
                        backdropColor = pageBackdropColor,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        }
        }
        }
    }
}

@Composable
private fun desktopLiquidGlassTopBarActive(): Boolean {
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val blurEnabled = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME)
    return liquidGlass && blurEnabled
}

/** Top fade for a list scrolling under [DesktopAlbumAppleTopBar]; none while the glass bar is drawn. */
@Composable
internal fun desktopAppleTopBarFadeHeight(): Dp {
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    val barHeight = if (linuxHeaderActive) linuxImmersive.titleBarHeight else 56.dp
    return if (desktopLiquidGlassTopBarActive()) 0.dp else barHeight + 12.dp
}

/**
 * A drill-down page under a floating back button, with [title] appearing once the page scrolls.
 * Disabled on Linux immersive chrome, where the page keeps its own header.
 */
@Composable
internal fun DesktopSubPageTopBarHost(
    title: String,
    canGoBack: Boolean,
    onBack: () -> Unit,
    scrolled: Boolean,
    enabled: Boolean,
    backdropColor: Color = DesktopBackground,
    content: @Composable () -> Unit,
) {
    val backdrop = rememberLayerBackdrop {
        drawRect(backdropColor)
        drawContent()
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (enabled) Modifier.layerBackdrop(backdrop) else Modifier)) {
            content()
        }
        if (enabled) {
            CompositionLocalProvider(LocalDesktopBackdrop provides backdrop) {
                DesktopAlbumAppleTopBar(
                    canGoBack = canGoBack,
                    onBack = onBack,
                    onShare = null,
                    showMore = false,
                    title = title,
                    showSearch = false,
                    scrolled = scrolled,
                    backdropColor = backdropColor,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun DesktopAlbumAppleTopBar(
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    canGoBack: Boolean,
    onBack: (() -> Unit)?,
    onShare: (() -> Unit)?,
    moreOpen: Boolean = false,
    onOpenMore: () -> Unit = {},
    moreMenu: @Composable () -> Unit = {},
    showMore: Boolean = true,
    title: String? = null,
    subtitle: String? = null,
    showSearch: Boolean = true,
    searchPlaceholder: String = DesktopStrings["find_in_album", "Find in Album"],
    scrolled: Boolean = false,
    titleVisible: Boolean = scrolled,
    backdropColor: Color = DesktopBackground,
    modifier: Modifier = Modifier,
) {
    val linuxImmersive = LocalDesktopLinuxImmersive.current
    val linuxHeaderActive = linuxImmersive.active && !linuxImmersive.legacyTopBar
    val fullScreen by DesktopWindowMode.fullScreen.collectAsState()
    val useSystemTitleBar by DesktopAppearanceSettings.useSystemTitleBar.collectAsState()
    val uiScalePercent by DesktopUiScaleSettings.percent.collectAsState()
    val windowsHeaderActive = !linuxImmersive.legacyTopBar && DesktopWindowsCaptionMetrics.isIntegratedTitleBarActive(
        isWindows = DesktopPlatform.isWindows,
        isFullscreen = fullScreen,
        isNativeCaptionAttached = DesktopWindowsNativeCaption.attachedRevision >= 0 && DesktopWindowsNativeCaption.isAttached,
        useSystemTitleBar = useSystemTitleBar,
    )
    val windowsCaptionInsetEnd = if (windowsHeaderActive) {
        DesktopWindowsCaptionMetrics.captionInsetEnd(
            isWindows = true,
            isFullscreen = fullScreen,
            uiScalePercent = uiScalePercent,
            isNativeCaptionAttached = DesktopWindowsNativeCaption.attachedRevision >= 0 && DesktopWindowsNativeCaption.isAttached,
            useSystemTitleBar = useSystemTitleBar,
        )
    } else {
        0.dp
    }
    val barHeight = if (linuxHeaderActive) linuxImmersive.titleBarHeight else 56.dp
    val startInset = if (linuxHeaderActive) 10.dp + linuxImmersive.contentLeadingInset else 12.dp
    val endInset = when {
        linuxHeaderActive -> 10.dp + linuxImmersive.pageTrailingInset
        windowsHeaderActive -> 12.dp + windowsCaptionInsetEnd
        else -> 12.dp
    }
    val liquidGlassActive = desktopLiquidGlassTopBarActive()
    val pillShape = RoundedCornerShape(percent = 50)
    val glassContentTint = DesktopForeground
    val isDark = DesktopTheme.isDark
    val glassEdgeColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val buttonSurfaceOpacity = if (isDark) 0.08f else 0.18f
    val buttonBackdropScrim = if (isDark) Color.White.copy(alpha = 0.11f) else Color.White.copy(alpha = 0.56f)
    val pillSolidFallback = if (isDark) Color(0xFF2E2E32) else Color(0xFFE5E5EA)
    val pillFrostedAlpha = if (isDark) 0.58f else 0.72f
    val buttonHighlight: () -> Highlight? = {
        Highlight(
            width = 0.5.dp,
            blurRadius = 0.5.dp,
            alpha = if (isDark) 0.22f else 0.38f,
            style = HighlightStyle.Default(color = Color.White, angle = 45f, falloff = 2.5f),
        )
    }
    val buttonShadow: () -> BackdropShadow? = {
        BackdropShadow.Default.copy(
            radius = 12.dp,
            color = Color.Black.copy(alpha = if (isDark) 0.22f else 0.08f),
        )
    }
    val scrollBlurAlpha by animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "albumTopScrollBlur",
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (titleVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "albumTopTitleAlpha",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        // With Liquid Glass off the page's own top fade mask stands in for this panel.
        if (liquidGlassActive && scrollBlurAlpha > 0.01f) {
            val panelFill = DesktopTheme.palette.lyricsSurface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type != PointerEventType.Scroll) {
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                    .graphicsLayer { alpha = scrollBlurAlpha }
                    .background(backdropColor)
                    .desktopLiquidGlass(
                        shape = RectangleShape,
                        area = DesktopBlurArea.APP_CHROME,
                        blurRadiusDp = 12f,
                        surfaceOpacity = if (isDark) 0.22f else 0.52f,
                        useLens = false,
                        backdropScrim = if (isDark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.22f),
                        highlight = null,
                        shadow = null,
                        fallbackColor = panelFill,
                        frostedFallbackAlpha = 0.73f,
                        frostedBlurRadiusDp = 40f,
                    ),
            ) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(DesktopDivider),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .padding(start = startInset, end = endInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (onBack != null && canGoBack) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .desktopLiquidGlass(
                            shape = CircleShape,
                            area = DesktopBlurArea.APP_CHROME,
                            blurRadiusDp = 8f,
                            surfaceOpacity = buttonSurfaceOpacity,
                            lensMaxDp = 48f,
                            useLens = true,
                            chromaticAberration = true,
                            backdropScrim = buttonBackdropScrim,
                            fallbackColor = pillSolidFallback,
                            frostedFallbackAlpha = pillFrostedAlpha,
                            frostedBlurRadiusDp = 22f,
                            frostedBackdropBlur = true,
                            highlight = buttonHighlight,
                            shadow = buttonShadow,
                        )
                        .border(0.5.dp, glassEdgeColor, CircleShape)
                        .registerTitleBarInteractive("album_top_back"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .desktopHoverWash()
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.album_back),
                            contentDescription = DesktopStrings["back", "Back"],
                            tint = glassContentTint,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            } else {
                Spacer(Modifier.size(36.dp))
            }

            if (title != null) {
                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (titleAlpha > 0.01f) {
                        Column(
                            modifier = Modifier.graphicsLayer { alpha = titleAlpha },
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = if (!subtitle.isNullOrBlank()) 14.sp else 16.sp,
                                    lineHeight = if (!subtitle.isNullOrBlank()) 18.sp else 20.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = glassContentTint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = DesktopSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showMore || onShare != null) {
                    Box {
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .desktopLiquidGlass(
                                    shape = pillShape,
                                    area = DesktopBlurArea.APP_CHROME,
                                    blurRadiusDp = 8f,
                                    surfaceOpacity = buttonSurfaceOpacity,
                                    lensMaxDp = 48f,
                                    useLens = true,
                                    chromaticAberration = true,
                                    backdropScrim = buttonBackdropScrim,
                                    fallbackColor = pillSolidFallback,
                                    frostedFallbackAlpha = pillFrostedAlpha,
                                    frostedBlurRadiusDp = 22f,
                                    frostedBackdropBlur = true,
                                    highlight = buttonHighlight,
                                    shadow = buttonShadow,
                                )
                                .border(0.5.dp, glassEdgeColor, pillShape)
                                .padding(horizontal = 4.dp)
                                .registerTitleBarInteractive("album_top_actions"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (onShare != null) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 34.dp, height = 30.dp)
                                        .clip(CircleShape)
                                        .desktopHoverWash()
                                        .clickable(onClick = onShare),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.album_share),
                                        contentDescription = DesktopStrings["share", "Share"],
                                        tint = glassContentTint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (showMore) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 34.dp, height = 30.dp)
                                        .clip(CircleShape)
                                        .desktopHoverWash()
                                        .clickable(onClick = onOpenMore),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.album_more),
                                        contentDescription = DesktopStrings["more", "More"],
                                        tint = glassContentTint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        if (moreOpen) {
                            moreMenu()
                        }
                    }
                }

                if (showSearch) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .widthIn(min = 190.dp, max = 230.dp)
                            .desktopLiquidGlass(
                                shape = pillShape,
                                area = DesktopBlurArea.APP_CHROME,
                                blurRadiusDp = 8f,
                                surfaceOpacity = buttonSurfaceOpacity,
                                lensMaxDp = 48f,
                                useLens = true,
                                chromaticAberration = true,
                                backdropScrim = buttonBackdropScrim,
                                fallbackColor = pillSolidFallback,
                                frostedFallbackAlpha = pillFrostedAlpha,
                                frostedBlurRadiusDp = 22f,
                                frostedBackdropBlur = true,
                                highlight = buttonHighlight,
                                shadow = buttonShadow,
                            )
                            .border(0.5.dp, glassEdgeColor, pillShape)
                            .padding(horizontal = 12.dp)
                            .registerTitleBarInteractive("album_top_search"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.album_search),
                            contentDescription = null,
                            tint = glassContentTint.copy(alpha = 0.82f),
                            modifier = Modifier.size(15.dp),
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = searchPlaceholder,
                                    color = glassContentTint.copy(alpha = 0.55f),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = glassContentTint,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = MaterialTheme.typography.bodyMedium.fontFamily,
                                ),
                                cursorBrush = SolidColor(DesktopAccent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(glassContentTint.copy(alpha = 0.16f))
                                    .clickable { onQueryChange("") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(Res.drawable.album_close),
                                    contentDescription = DesktopStrings["close_search", "Close search"],
                                    tint = glassContentTint,
                                    modifier = Modifier.size(8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val CollectionTrackInset = 8.dp
private val PlaylistTrackArtworkSize = 40.dp
private val PlaylistTrackArtworkGap = 10.dp

@Composable
private fun DesktopCompactCollectionTrackColumns(
    artist: String? = null,
    album: String = "",
    modifier: Modifier = Modifier,
    header: Boolean = false,
    songContent: @Composable () -> Unit,
    timeContent: @Composable () -> Unit,
) {
    val style = if (header) MaterialTheme.typography.labelSmall else desktopCompactTrackTitleStyle()
    Row(
        modifier.fillMaxWidth().padding(horizontal = CollectionTrackInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(0.37f).padding(end = 12.dp)) { songContent() }
        if (artist != null) {
            Text(
                artist, Modifier.weight(0.26f).padding(end = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                album, Modifier.weight(0.37f).padding(end = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) { timeContent() }
    }
}

@Composable
internal fun DesktopPlaylistTrackHeader() {
    DesktopCompactCollectionTrackColumns(
        artist = DesktopStrings["artist", "Artist"].replaceFirstChar { it.titlecase() },
        album = DesktopStrings["album", "Album"].replaceFirstChar { it.titlecase() },
        modifier = Modifier.height(32.dp),
        header = true,
        songContent = {
            Text("Song", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        },
        timeContent = {
            Text("Time", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        },
    )
    CompactTrackDivider(Modifier.padding(horizontal = CollectionTrackInset))
}

@Composable
internal fun DesktopCompactCollectionTrackRow(
    song: Song,
    trackNumber: Int?,
    onPlay: () -> Unit,
    showDivider: Boolean,
    menu: @Composable (Color) -> Unit,
) {
    val rowForeground = MaterialTheme.colorScheme.onSurface
    val rowSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val highlight = hovered || focused
    val isPlaying = song.hasActivePlayback()
    val rowFill by animateColorAsState(
        targetValue = if (highlight) rowForeground.copy(alpha = 0.08f) else Color.Transparent,
        animationSpec = tween(durationMillis = if (LocalReduceTrackMotion.current) 0 else 110),
        label = "compact-collection-row-hover",
    )
    DesktopCompactCollectionTrackColumns(
        artist = song.artist.takeIf { trackNumber == null },
        album = song.albumName.orEmpty(),
        modifier = Modifier
            .hoverable(interaction)
            .onFocusChanged { focused = it.hasFocus }
            .focusGroup()
            .clip(RoundedCornerShape(8.dp))
            .background(rowFill)
            .desktopNoHoverClickable(hoverHighlight = false, onClick = onPlay)
            .height(if (trackNumber == null) 54.dp else 46.dp),
        songContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trackNumber == null) {
                    DesktopArtwork(
                        song.thumbnailUrl,
                        Modifier.size(PlaylistTrackArtworkSize).clip(RoundedCornerShape(5.dp)),
                        px = ROW_ART_PX,
                        hoverMode = ArtworkHoverMode.DARKEN_AND_PLAY,
                        hovered = highlight,
                        isPlaying = isPlaying,
                    )
                } else {
                    TrackNumber(
                        trackNumber,
                        hovered = highlight,
                        isPlaying = isPlaying,
                        modifier = Modifier.width(32.dp),
                        numberColor = rowSecondary,
                        indicatorColor = rowForeground,
                    )
                }
                Spacer(Modifier.width(PlaylistTrackArtworkGap))
                val titleStyle = desktopCompactTrackTitleStyle()
                ExplicitSongTitle(
                    song = song,
                    style = if (song.isNowPlaying()) titleStyle.copy(fontWeight = FontWeight.SemiBold) else titleStyle,
                    color = rowForeground,
                    badgeColor = rowSecondary,
                )
            }
        },
        timeContent = {
            if (!highlight || menu == null) {
                Text(
                    song.durationText ?: "—",
                    color = rowSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
            menu?.invoke(if (highlight) rowForeground else Color.Transparent)
        },
    )
    if (showDivider) {
        val dividerStart = if (trackNumber == null) {
            CollectionTrackInset + PlaylistTrackArtworkSize + PlaylistTrackArtworkGap
        } else {
            CollectionTrackInset
        }
        CompactTrackDivider(Modifier.padding(start = dividerStart, end = CollectionTrackInset))
    }
}

/**
 * The width of a collection row's action cluster, fixed so the duration column lines up down the
 * table whichever rows can be removed.
 */
private fun collectionActionsWidth(hasRemove: Boolean): Dp =
    if (hasRemove) 170.dp else 136.dp

@Composable
private fun DesktopCollectionSongRow(
    song: Song,
    liked: Boolean,
    onClick: (Song) -> Unit,
    onToggleLike: ((Song) -> Unit)?,
    onDownload: ((Song) -> Unit)?,
    onAddToPlaylist: ((Song) -> Unit)?,
    downloaded: Boolean,
    downloadInProgress: Boolean,
    number: Int,
    /** Every other row is shaded, so a wide row can be followed across to its buttons. */
    striped: Boolean,
    /** Takes this row out of the playlist being read. */
    onRemove: ((Song) -> Unit)? = null,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    val rowHoverInteraction = remember { MutableInteractionSource() }
    val rowHovered by rowHoverInteraction.collectIsHoveredAsState()
    val rowFill = animateColorAsState(
        targetValue = when {
            rowHovered -> DesktopForeground.copy(alpha = 0.08f)
            striped -> DesktopForeground.copy(alpha = 0.04f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (LocalReduceTrackMotion.current) 0 else 110),
        label = "collection-row-hover",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(rowHoverInteraction)
            .clip(RoundedCornerShape(8.dp))
            .drawBehind {
                val c = rowFill.value
                if (c.alpha > 0.001f) drawRect(c)
            }
            .desktopNoHoverClickable(hoverHighlight = false) { onClick(song) }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val nowPlaying = song.isNowPlaying()
        Text(
            number.toString(),
            Modifier.width(28.dp),
            color = DesktopSecondary,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
        )
        Spacer(Modifier.width(12.dp))
        DesktopArtwork(
            song.thumbnailUrl,
            Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
            px = ROW_ART_PX,
            hoverMode = ArtworkHoverMode.DARKEN_AND_PLAY,
            hovered = rowHovered,
            isPlaying = song.hasActivePlayback(),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            song.title,
            Modifier.weight(0.42f),
            color = if (nowPlaying) DesktopForeground else DesktopForeground.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium,
        )
        Text(
            song.artist,
            Modifier.weight(0.20f).padding(horizontal = 8.dp),
            color = DesktopSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            song.albumName ?: "—",
            Modifier.weight(0.25f).padding(horizontal = 8.dp),
            color = DesktopSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            song.durationText ?: "—",
            Modifier.width(58.dp),
            color = DesktopSecondary,
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            Modifier.width(collectionActionsWidth(onRemove != null)),
            horizontalArrangement = Arrangement.End,
        ) {
            onRemove?.let { remove ->
                IconButton(onClick = { remove(song) }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        DesktopIcons.Actions.RemoveCircle,
                        DesktopStrings["d_remove_from_playlist", "Remove from playlist"],
                        tint = DesktopSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            onToggleLike?.let { onLike ->
                IconButton(onClick = { onLike(song) }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (liked) BitChordIcons.HeartFilled else BitChordIcons.Heart,
                        "Favorite",
                        tint = if (liked) DesktopAccent else DesktopSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            onDownload?.let { onSave ->
                IconButton(onClick = { if (!downloaded) onSave(song) }, modifier = Modifier.size(34.dp)) {
                    if (downloadInProgress) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = DesktopAccent, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (downloaded) BitChordIcons.Download else BitChordIcons.Download,
                            if (downloaded) "Downloaded" else "Download",
                            tint = if (downloaded) DesktopAccent else DesktopSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            onAddToPlaylist?.let { onAdd ->
                IconButton(onClick = { onAdd(song) }, modifier = Modifier.size(34.dp)) {
                    Icon(BitChordIcons.Plus, DesktopStrings["add_to_playlist", "Add to playlist"], tint = DesktopSecondary, modifier = Modifier.size(18.dp))
                }
            }
            // The trailing ellipsis is always on the right of '+' and shares the main
            // player song menu. Spotify placeholders show a safe matching action instead.
            menu?.invoke(song)
        }
    }
}


/** The track playing, for rows that want to say so. */
private val LocalNowPlaying = compositionLocalOf<Song?> { null }

private val LocalPlayingTrack = compositionLocalOf<Song?> { null }

@Composable
internal fun Song.hasActivePlayback(): Boolean {
    val playing = LocalPlayingTrack.current ?: return false
    return videoId == playing.videoId || isSameTrackAs(playing)
}

@Composable
internal fun ShelfItem.hasActivePlayback(): Boolean = matchesCurrentlyPlaying(LocalPlayingTrack.current)

@Composable
internal fun hasActivePlayback(videoId: String, title: String, artist: String?): Boolean {
    val playing = LocalPlayingTrack.current ?: return false
    return videoId == playing.videoId || (title == playing.title && artist == playing.artist)
}

/** Whether this row is the track being played, for the now-playing highlight. */
@Composable
private fun Song.isNowPlaying(): Boolean = isSameTrackAs(LocalNowPlaying.current)

/** The Liquid Glass (or frosted Haze fallback) pane shared by floating bars, Search, and Quick Search. */
@Composable
internal fun Modifier.desktopBarGlass(
    shape: Shape,
    area: DesktopBlurArea = DesktopBlurArea.APP_CHROME,
): Modifier {
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val blurAllowed = DesktopAppearanceSettings.blurEnabled(area)
    if (liquidGlassEnabled &&
        blurAllowed &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    ) {
        return desktopLiquidGlass(
            shape = shape,
            area = area,
            blurRadiusDp = 8f,
            surfaceOpacity = if (DesktopTheme.isDark) 0.40f else 0.48f,
            lensMaxDp = 48f,
            fallbackColor = DesktopBarGlass,
        )
    }
    if (!liquidGlassEnabled &&
        blurAllowed &&
        LocalDesktopHaze.current == null &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    ) {
        return desktopLiquidGlass(
            shape = shape,
            area = area,
            fallbackColor = DesktopBarGlass,
            frostedFallbackAlpha = 0.55f,
            frostedBackdropBlur = true,
            highlight = null,
            shadow = null,
        ).border(0.5.dp, DesktopBarEdge, shape)
    }
    return desktopFrosted(
        DesktopBarGlass,
        tintAlpha = 0.55f,
        allowBlur = blurAllowed,
    ).border(0.5.dp, DesktopBarEdge, shape)
}

/**
 * Glass surface for modal dialogs sitting above a dimmed scrim.
 * Attenuates the sampled backdrop with [scrim] before applying the glass tint so the dialog
 * matches the dimmed scene around it instead of glowing at full undimmed brightness.
 */
@Composable
internal fun Modifier.desktopDialogGlass(
    shape: Shape,
    scrim: Color = DesktopScrim,
    area: DesktopBlurArea = DesktopBlurArea.APP_CHROME,
): Modifier {
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val blurAllowed = DesktopAppearanceSettings.blurEnabled(area)
    val isDark = DesktopTheme.isDark
    if (liquidGlassEnabled &&
        blurAllowed &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    ) {
        return this
            .background(DesktopBackground, shape)
            .desktopLiquidGlass(
                shape = shape,
                area = area,
                blurRadiusDp = 16f,
                surfaceOpacity = if (isDark) 0.44f else 0.64f,
                lensMaxDp = 24f,
                fallbackColor = DesktopBarGlass,
                backdropScrim = scrim,
            )
    }
    if (!liquidGlassEnabled &&
        blurAllowed &&
        LocalDesktopHaze.current == null &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    ) {
        return this
            .clip(shape)
            .background(DesktopBackground, shape)
            .desktopLiquidGlass(
                shape = shape,
                area = area,
                fallbackColor = DesktopBarGlass,
                frostedFallbackAlpha = 0.55f,
                frostedBackdropBlur = true,
                backdropScrim = scrim,
                highlight = null,
                shadow = null,
            )
            .border(0.5.dp, DesktopBarEdge, shape)
    }
    return this
        .clip(shape)
        .background(DesktopBackground, shape)
        .desktopFrosted(
            DesktopBarGlass,
            tintAlpha = 0.55f,
            allowBlur = blurAllowed,
            scrim = scrim,
        )
        .border(0.5.dp, DesktopBarEdge, shape)
}

/**
 * Menu glass shares Quick Search's exact frosted material (or Liquid Glass when enabled),
 * keeping its separate MENUS_POPUPS blur preference.
 */
@Composable
internal fun Modifier.desktopMenuGlass(shape: Shape): Modifier {
    val liquidGlassEnabled by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val blurAllowed = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.MENUS_POPUPS)
    if (liquidGlassEnabled &&
        blurAllowed &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    ) {
        return desktopLiquidGlass(
            shape = shape,
            area = DesktopBlurArea.MENUS_POPUPS,
            blurRadiusDp = 12f,
            surfaceOpacity = if (DesktopTheme.isDark) 0.48f else 0.58f,
            lensMaxDp = 32f,
            fallbackColor = DesktopBarGlass,
            frostedFallbackAlpha = DesktopMenuGlassStyle.TINT_ALPHA,
            frostedBlurRadiusDp = DesktopMenuGlassStyle.BLUR_RADIUS_DP.toFloat(),
        )
    }
    val isDark = DesktopTheme.isDark
    val rimBrush = Brush.verticalGradient(
        0.0f to if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.70f),
        0.35f to if (isDark) Color.White.copy(alpha = 0.10f) else Color(0x221D2636),
        1.0f to if (isDark) Color.White.copy(alpha = 0.045f) else Color(0x2E1D2636),
    )
    val baseShadow = this.shadow(
        elevation = 20.dp,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.16f),
        spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.22f),
    )
    if (!liquidGlassEnabled &&
        blurAllowed &&
        LocalDesktopHaze.current == null &&
        LocalDesktopBackdrop.current != null &&
        isRuntimeShaderSupported()
    ) {
        return baseShadow
            .clip(shape)
            .desktopLiquidGlass(
                shape = shape,
                area = DesktopBlurArea.MENUS_POPUPS,
                fallbackColor = DesktopBarGlass,
                frostedFallbackAlpha = DesktopMenuGlassStyle.TINT_ALPHA,
                frostedBlurRadiusDp = DesktopMenuGlassStyle.BLUR_RADIUS_DP.toFloat(),
                frostedBackdropBlur = true,
                highlight = null,
                shadow = null,
            )
            .border(0.75.dp, rimBrush, shape)
    }
    return baseShadow
        .clip(shape)
        .desktopFrosted(
            DesktopBarGlass,
            tintAlpha = DesktopMenuGlassStyle.TINT_ALPHA,
            allowBlur = blurAllowed,
            blurRadius = DesktopMenuGlassStyle.BLUR_RADIUS_DP.dp,
        )
        .border(0.75.dp, rimBrush, shape)
}

/** The edge of a chrome pane that meets the page, and so has to dissolve into it. */
internal enum class DesktopChromeEdge { NONE, BOTTOM, END }

/**
 * The same pane for the window's own chrome — square-edged, and a shade denser, because the sidebar
 * and top bar carry far more text than a floating bar does.
 *
 * [edge] names the side the page is on. The pane's tint is dissolved across the last [fade] of it so
 * the two meet in a gradient rather than on a line.
 */
@Composable
internal fun Modifier.desktopChromeGlass(
    edge: DesktopChromeEdge = DesktopChromeEdge.NONE,
    fade: Float = 0.2f,
): Modifier = desktopFrosted(
    opaque = DesktopTheme.palette.chromeSurface.copy(alpha = 0.88f),
    tintAlpha = 0.46f,
    allowBlur = DesktopAppearanceSettings.blurEnabled(DesktopBlurArea.APP_CHROME),
    edge = edge,
    fade = fade,
)

/**
 * The application toolbar and sidebar are opaque client content. DWM material, when accepted,
 * is limited to the separate native caption and does not replace this in-app glass.
 */
@Composable
internal fun Modifier.desktopWindowGlass(
    edge: DesktopChromeEdge = DesktopChromeEdge.NONE,
    fade: Float = 0.2f,
): Modifier = desktopChromeGlass(edge, fade)

/**
 * Separator within opaque application chrome, independent of the native caption material.
 */
@Composable
internal fun desktopChromeDivider(): Color = DesktopDivider

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.desktopFrosted(
    opaque: Color,
    tintAlpha: Float,
    allowBlur: Boolean,
    edge: DesktopChromeEdge = DesktopChromeEdge.NONE,
    fade: Float = 0f,
    blurRadius: Dp = 30.dp,
    scrim: Color = Color.Transparent,
): Modifier {
    val haze = LocalDesktopHaze.current
    if (haze == null || !allowBlur) {
        return this.background(edge.dissolve(opaque, fade) ?: SolidColor(opaque))
    }
    val dissolve = edge.dissolve(DesktopTheme.palette.chromeSurface, fade)
    return this.hazeEffect(state = haze) {
        // Spelled out rather than taken from a preset.
        blurEnabled = true
        backgroundColor = DesktopTheme.palette.chromeSurface
        this.blurRadius = blurRadius
        inputScale = HazeInputScale.FixedVisual(0.33f)
        // Dark enough that white text on the pane always wins, translucent enough that the
        // colour of what is behind it still comes through.
        tints = buildList {
            if (scrim.alpha > 0f) add(HazeTint(scrim))
            add(HazeTint(DesktopTheme.palette.chromeSurface.copy(alpha = tintAlpha)))
        }
        noiseFactor = 0f
        // Assigned either way: the scope belongs to the node and outlives the draw, so a pane that
        // stops dissolving — the leading stretch of the top bar, when the window grows back out of
        // compact — would otherwise keep the mask it was given in the other layout.
        mask = dissolve
    }
}

/** The gradient that takes [colour] to nothing across the pane's last [fade]. */
private fun DesktopChromeEdge.dissolve(colour: Color, fade: Float): Brush? {
    if (this == DesktopChromeEdge.NONE || fade <= 0f) return null
    val stops = arrayOf(
        0f to colour,
        (1f - fade).coerceIn(0f, 1f) to colour,
        1f to Color.Transparent,
    )
    return if (this == DesktopChromeEdge.BOTTOM) {
        Brush.verticalGradient(*stops)
    } else {
        Brush.horizontalGradient(*stops)
    }
}

/** Android's description of each rung. */
/** Android's wording for the Automix line, so both players read alike. */
private fun TrackAnalysisState.label(): String = when (this) {
    TrackAnalysisState.ANALYSED -> "analysed"
    TrackAnalysisState.REFINING -> "analysed, refining…"
    TrackAnalysisState.ANALYSING -> "analysing…"
    TrackAnalysisState.WAITING -> "waiting"
    TrackAnalysisState.FAILED -> "failed"
}

/** Artist recommendations use their own compact, circular Apple Music-style row. */
internal fun isSimilarArtistsShelf(shelf: HomeShelf): Boolean =
    shelf.items.isNotEmpty() && (
        shelf.title.trim().equals("Fans might also like", ignoreCase = true) ||
            shelf.title.trim().equals("Similar Artists", ignoreCase = true) ||
            shelf.items.all {
                it.videoId == null && browseTypeOf(it.browseId.orEmpty()) == BrowseType.ARTIST
            }
    )

internal fun similarArtistCardWidthDp(availableWidthDp: Float, gutterDp: Float): Float =
    ((availableWidthDp - 2f * gutterDp - 9f * 18f) / 10f).coerceIn(112f, 144f)

@Composable
private fun DesktopSimilarArtistsShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String?) -> Unit,
) {
    Column(Modifier.padding(bottom = DESKTOP_SECTION_BOTTOM_PADDING)) {
        // No heading chevron, subtitle or monthly audience count.
        SectionTitle("Similar Artists")
        BoxWithConstraints {
            val cardWidth = similarArtistCardWidthDp(maxWidth.value, DesktopPageGutter.value).dp
            DesktopScrollableRow(gutter = DesktopPageGutter, spacing = 18.dp) {
                items(shelf.items, key = { it.browseId ?: it.videoId ?: it.title }) { item ->
                    Column(
                        modifier = Modifier
                            .width(cardWidth)
                            .desktopNoHoverClickable(hoverHighlight = false) {
                                onItemClick(item, shelf.title)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DesktopArtwork(
                            url = item.thumbnailUrl,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(DesktopGlass)
                                .testTag("similar-artist-art-${item.browseId ?: item.title}"),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = item.title,
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String?) -> Unit,
    gutter: Dp = DesktopPageGutter,
    onOpenMenu: ((Song) -> Unit)? = null,
) {
    Column(Modifier.padding(bottom = DESKTOP_SECTION_BOTTOM_PADDING)) {
        SectionTitle(shelf.title, shelf.subtitle, gutter)
        BoxWithConstraints {
            val squareWidth = desktopShelfCardWidth(maxWidth, gutter)
            val videoWidth = desktopVideoCardWidth(maxWidth, gutter)
            DesktopScrollableRow(gutter = gutter, spacing = DESKTOP_SHELF_SPACING) {
                items(shelf.items, key = { it.videoId ?: it.browseId ?: it.title }) { item ->
                    val cardWidth = if (item.isVideo && !DesktopContentPreferences.squareVideos) videoWidth else squareWidth
                    val more = onOpenMenu?.takeIf { item.videoId != null }?.let { menu ->
                        { menu(item.toSong()) }
                    }
                    DesktopShelfCard(item, cardWidth = cardWidth, onMore = more) { onItemClick(it, shelf.title) }
                }
            }
        }
    }
}

/**
 * A sideways row with the affordances a desktop needs to move it.
 *
 * A carousel longer than the window has no way to be scrolled with a mouse — the wheel belongs to
 * the page underneath — so this adds the three that work: dragging it, the pointer's horizontal
 * ticks while it is hovered, and a paging arrow at whichever end still has more.
 *
 * Shared rather than repeated: every shelf-shaped row in the app wants the same three.
 */
@Composable
internal fun DesktopScrollableRow(
    gutter: Dp = DesktopPageGutter,
    spacing: Dp = DESKTOP_SHELF_SPACING,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val rowState = rememberLazyListState()
    DesktopShelfRowChrome.Wrap(rowState) {
        LazyRow(
            state = rowState,
            modifier = Modifier.padding(horizontal = gutter),
            contentPadding = PaddingValues(0.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/**
 * What every sideways shelf is wrapped in on the desktop — the shared pages' rows too, through
 * [LocalShelfRowChrome]. A mouse cannot swipe a row, so it gets the arrows it pages with, a drag
 * to pull it by, and the horizontal wheel while the pointer is over it.
 */
internal object DesktopShelfRowChrome : ShelfRowChrome {
    @Composable
    override fun Wrap(state: LazyListState, row: @Composable () -> Unit) {
        val scope = rememberCoroutineScope()
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val endInset = LocalDesktopShelfEndInset.current

        /** Snap cleanly by the number of visible items per page. */
        fun page(forward: Boolean) {
            val info = state.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) return
            val viewportStart = info.viewportStartOffset
            val viewportEnd = info.viewportEndOffset
            val visibleCount = info.visibleItemsInfo
                .count { it.offset >= viewportStart - 4 && it.offset + it.size <= viewportEnd + 4 }
                .coerceAtLeast(1)
            val current = state.firstVisibleItemIndex
            val target = if (forward) {
                (current + visibleCount).coerceAtMost((total - visibleCount).coerceAtLeast(0))
            } else {
                (current - visibleCount).coerceAtLeast(0)
            }
            scope.launch { state.animateScrollToItem(target, scrollOffset = 0) }
        }

        // Whichever row the pointer is in takes the horizontal ticks; the page underneath keeps the
        // wheel, as it does everywhere else.
        LaunchedEffect(hovered) {
            if (!hovered) return@LaunchedEffect
            DesktopHorizontalScroll.ticks.collect { tick -> state.scrollBy(tick * SHELF_WHEEL_STEP) }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .hoverable(interaction)
                // A row can be taken hold of and pulled, which is the first thing anyone tries.
                .draggable(
                    state = rememberDraggableState { delta -> scope.launch { state.scrollBy(-delta) } },
                    orientation = Orientation.Horizontal,
                ),
        ) {
            row()
            DesktopShelfArrow(
                alignment = Alignment.CenterStart,
                icon = DesktopIcons.Navigation.ChevronLeft,
                description = DesktopStrings["d_scroll_left", "Scroll left"],
                visible = hovered && state.canScrollBackward,
                onClick = { page(forward = false) },
            )
            DesktopShelfArrow(
                alignment = Alignment.CenterEnd,
                icon = BitChordIcons.ChevronRight,
                description = DesktopStrings["d_scroll_right", "Scroll right"],
                visible = hovered && state.canScrollForward,
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(-endInset(), 0) },
                onClick = { page(forward = true) },
            )
        }
    }
}

/** How much of the outgoing card stays visible after a paged scroll. */
internal const val SHELF_PAGE_OVERLAP_PX = 120

/** How far one notch of a horizontal scroll moves a shelf. */
internal const val SHELF_WHEEL_STEP = 90f

@Composable
internal fun BoxScope.DesktopShelfArrow(
    alignment: Alignment,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.align(alignment).padding(horizontal = 6.dp),
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, description, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun DesktopShelfCard(
    item: ShelfItem,
    cardWidth: Dp? = null,
    onMore: (() -> Unit)? = null,
    onClick: (ShelfItem) -> Unit,
) {
    val width = cardWidth ?: if (item.isVideo && !DesktopContentPreferences.squareVideos) 252.dp else 184.dp
    val shape = RoundedCornerShape(10.dp)
    val open = { onClick(item) }
    Column(Modifier.width(width).desktopNoHoverClickable(hoverHighlight = false, onClick = open).contextClick(onMore)) {
        ShelfArtwork(
            modifier = Modifier.width(width)
                .aspectRatio(if (item.isVideo && !DesktopContentPreferences.squareVideos) 16f / 9f else 1f)
                .testTag("shelf-art-${item.videoId ?: item.browseId}")
                .background(DesktopGlass, shape)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), shape),
            shape = shape,
            onPlay = shelfCollectionPlay(item, open),
            onMore = onMore,
            onOpen = open.takeIf { item.browseId != null },
            isPlaying = item.hasActivePlayback(),
        ) {
            DesktopArtwork(item.thumbnailUrl, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(
            item.title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            item.subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A page's box, inset from the shell's chrome. */
@Composable
internal fun DesktopPageScaffold(contentPadding: PaddingValues, content: @Composable () -> Unit) {
    val direction = LocalLayoutDirection.current
    Box(
        Modifier.fillMaxSize().padding(
            start = contentPadding.calculateStartPadding(direction),
            end = contentPadding.calculateEndPadding(direction),
            top = contentPadding.calculateTopPadding(),
        ),
    ) {
        CompositionLocalProvider(
            LocalDesktopBottomInset provides contentPadding.calculateBottomPadding(),
        ) {
            content()
        }
    }
}

/** A scrollable's own padding, plus room to clear whatever floats over the page. */
@Composable
internal fun pagePadding(
    start: Dp = 0.dp,
    top: Dp = 0.dp,
    end: Dp = 0.dp,
    bottom: Dp = 0.dp,
): PaddingValues = PaddingValues(
    start = start,
    top = top,
    end = end,
    bottom = bottom + LocalDesktopBottomInset.current,
)

@Composable
private fun SectionTitle(
    title: String,
    subtitle: String = "",
    gutter: Dp = DesktopPageGutter,
    /** An action belonging to this heading, drawn at the far end of it. */
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(
            start = gutter,
            end = gutter,
            top = DESKTOP_SECTION_HEADER_TOP_PADDING,
            bottom = DESKTOP_SECTION_HEADER_BOTTOM_PADDING,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                appleHeadingText(title),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.W800,
                    letterSpacing = 0.25.sp,
                ),
            )
            if (subtitle.isNotBlank()) Text(subtitle, color = DesktopSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        trailing?.invoke()
    }
}

@Composable
private fun DesktopLoadingPage(label: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = DesktopAccent)
            Spacer(Modifier.height(14.dp))
            Text(label, color = DesktopSecondary)
        }
    }
}

@Composable
private fun DesktopErrorPage(message: String, onRetry: () -> Unit) {
    DesktopEmptyPage(DesktopIcons.Settings.Tune, "Something went wrong", message, onRetry, "Try again")
}

@Composable
internal fun DesktopEmptyPage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, message: String, onAction: (() -> Unit)? = null, actionLabel: String? = null) {
    Column(Modifier.fillMaxWidth().padding(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = DesktopAccent, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = DesktopSecondary, textAlign = TextAlign.Center)
        if (onAction != null && actionLabel != null) TextButton(onClick = onAction) { Text(actionLabel) }
    }
}

/** Material's slider with the step ticks and end-stop dot taken off, as Android draws them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopBareSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val colors = SliderDefaults.colors(
        thumbColor = DesktopAccent,
        activeTrackColor = DesktopAccent,
        inactiveTrackColor = DesktopAccent.copy(alpha = 0.24f),
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        steps = steps,
        colors = colors,
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                colors = colors,
                drawStopIndicator = null,
                drawTick = { _, _ -> },
            )
        },
        modifier = modifier.handCursor(),
    )
}

@Composable
private fun DesktopActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(modifier.clip(CircleShape).background(DesktopAccent).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = DesktopOnAccent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = DesktopOnAccent, fontWeight = FontWeight.SemiBold)
    }
}

private fun SearchResult.key(): String = when (this) {
    is SearchResult.TopTrack -> "track:${song.videoId}"
    is SearchResult.Track -> "track:${song.videoId}"
    is SearchResult.Browse -> "browse:${item.browseId}"
}


private fun String.isUnknownArtist(): Boolean =
    trim().equals("unknown", ignoreCase = true) ||
        trim().equals("unknown artist", ignoreCase = true) ||
        trim().equals("unknown artist(s)", ignoreCase = true) ||
        isBlank()


internal fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun formatCollectionDuration(totalSeconds: Long): String {
    val minutes = totalSeconds / 60L
    return if (minutes < 60L) {
        "$minutes min"
    } else {
        "${minutes / 60L} hr ${minutes % 60L} min"
    }
}

internal fun formatSleepTimer(ms: Long): String = formatTime(ms)
