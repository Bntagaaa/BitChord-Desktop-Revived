package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeLayout
import com.music.bitchord.data.model.HomeSectionPref
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.Song
import com.music.bitchord.desktop.icons.DesktopIcons
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Preferred music languages used to tailor Home recommendations, India Trending,
 * and mood stations instead of falling back to unfiltered generic regional charts.
 */
internal enum class DesktopMusicLanguage(
    val code: String,
    val label: String,
    val recommendationQueries: List<String>,
    val indiaTrendingQueries: List<String>,
    val albumQueries: List<String>,
    val moodHints: List<String>,
) {
    HINDI(
        code = "hi",
        label = "Hindi",
        recommendationQueries = listOf("Latest Hindi Hit Songs", "Best Hindi Bollywood Hits"),
        indiaTrendingQueries = listOf("Top Hindi Songs India Trending", "Bollywood Trending Hits India"),
        albumQueries = listOf("Latest Hindi Songs Album", "New Bollywood Hindi Singles"),
        moodHints = listOf("hindi", "bollywood", "indian", "desi"),
    ),
    TAMIL(
        code = "ta",
        label = "Tamil",
        recommendationQueries = listOf("Latest Tamil Hit Songs", "Best Kollywood Tamil Hits"),
        indiaTrendingQueries = listOf("Top Tamil Songs India Trending", "Tamil Hits India Top 50"),
        albumQueries = listOf("Latest Tamil Songs Album", "New Kollywood Tamil Singles"),
        moodHints = listOf("tamil", "kollywood"),
    ),
    TELUGU(
        code = "te",
        label = "Telugu",
        recommendationQueries = listOf("Latest Telugu Hit Songs", "Best Tollywood Telugu Hits"),
        indiaTrendingQueries = listOf("Top Telugu Songs India Trending", "Telugu Hits India Top 50"),
        albumQueries = listOf("Latest Telugu Songs Album", "New Tollywood Telugu Singles"),
        moodHints = listOf("telugu", "tollywood"),
    ),
    MALAYALAM(
        code = "ml",
        label = "Malayalam",
        recommendationQueries = listOf("Latest Malayalam Hit Songs", "Best Malayalam Songs"),
        indiaTrendingQueries = listOf("Top Malayalam Songs India Trending", "Malayalam Hits India"),
        albumQueries = listOf("Latest Malayalam Songs Album", "New Malayalam Singles"),
        moodHints = listOf("malayalam", "mollywood"),
    ),
    KANNADA(
        code = "kn",
        label = "Kannada",
        recommendationQueries = listOf("Latest Kannada Hit Songs", "Best Kannada Songs"),
        indiaTrendingQueries = listOf("Top Kannada Songs India Trending", "Kannada Hits India"),
        albumQueries = listOf("Latest Kannada Songs Album", "New Kannada Singles"),
        moodHints = listOf("kannada", "sandalwood"),
    ),
    PUNJABI(
        code = "pa",
        label = "Punjabi",
        recommendationQueries = listOf("Latest Punjabi Hit Songs", "Best Punjabi Hits"),
        indiaTrendingQueries = listOf("Top Punjabi Songs India Trending", "Punjabi Hits India Top 50"),
        albumQueries = listOf("Latest Punjabi Songs Album", "New Punjabi Singles"),
        moodHints = listOf("punjabi"),
    ),
    BENGALI(
        code = "bn",
        label = "Bengali",
        recommendationQueries = listOf("Latest Bengali Hit Songs", "Best Bengali Songs"),
        indiaTrendingQueries = listOf("Top Bengali Songs India Trending", "Bengali Hits India"),
        albumQueries = listOf("Latest Bengali Songs Album", "New Bengali Singles"),
        moodHints = listOf("bengali", "bangla"),
    ),
    MARATHI(
        code = "mr",
        label = "Marathi",
        recommendationQueries = listOf("Latest Marathi Hit Songs", "Best Marathi Songs"),
        indiaTrendingQueries = listOf("Top Marathi Songs India Trending", "Marathi Hits India"),
        albumQueries = listOf("Latest Marathi Songs Album", "New Marathi Singles"),
        moodHints = listOf("marathi"),
    ),
    ENGLISH(
        code = "en",
        label = "English",
        recommendationQueries = listOf("Top English Pop Hits", "Popular English Songs"),
        indiaTrendingQueries = listOf("Top English Songs India Trending", "Global Top Pop Hits"),
        albumQueries = listOf("New English Pop Albums", "Latest English Singles"),
        moodHints = listOf("english", "pop"),
    );

    companion object {
        fun parseCsv(raw: String): List<DesktopMusicLanguage> {
            if (raw.isBlank()) return emptyList()
            val byCode = entries.associateBy { it.code }
            return raw.split(',')
                .mapNotNull { token -> byCode[token.trim().lowercase()] }
                .distinct()
        }

        fun toCsv(languages: List<DesktopMusicLanguage>): String =
            languages.distinct().joinToString(",") { it.code }
    }
}

/**
 * Persistent Content Preferences for Home feed curation, Zen Mode, and music language selection.
 */
internal object DesktopContentPreferences {
    private val persistence = DesktopPersistence()

    var zenMode by mutableStateOf(persistence.boolean("content_zen_mode", false))
        private set
    var preferMusicOnly by mutableStateOf(persistence.boolean("content_prefer_music_only", false))
        private set
    var hideRecents by mutableStateOf(persistence.boolean("content_hide_recents", false))
        private set
    var hideHomeVideos by mutableStateOf(persistence.boolean("content_hide_home_videos", false))
        private set
    var hideHomeTrending by mutableStateOf(persistence.boolean("content_hide_home_trending", false))
        private set
    var hideHomeNewReleases by mutableStateOf(persistence.boolean("content_hide_home_new_releases", false))
        private set
    var hideTopPicks by mutableStateOf(persistence.boolean("content_hide_top_picks", false))
        private set
    var hideHomeMoods by mutableStateOf(persistence.boolean("content_hide_home_moods", false))
        private set
    var squareVideos by mutableStateOf(persistence.boolean("content_square_video_thumbnails", false))
        private set
    var preferredLanguages by mutableStateOf(
        DesktopMusicLanguage.parseCsv(persistence.string("content_preferred_languages")),
    )
        private set
    var indiaTrendingInPreferredLanguages by mutableStateOf(
        persistence.boolean("content_india_language_trending", true),
    )
        private set
    private val layoutJson = Json { ignoreUnknownKeys = true }
    var homeLayout by mutableStateOf(loadHomeLayout())
        private set

    private fun loadHomeLayout(): HomeLayout {
        val raw = persistence.string(KEY_HOME_LAYOUT, "").trim()
        if (raw.isBlank()) return HomeLayout.Default
        return runCatching { layoutJson.decodeFromString<HomeLayout>(raw) }
            .getOrDefault(HomeLayout.Default)
    }

    fun updateZenMode(value: Boolean) {
        zenMode = value
        persistence.saveBoolean("content_zen_mode", value)
    }

    fun updatePreferMusicOnly(value: Boolean) { preferMusicOnly = value; persistence.saveBoolean("content_prefer_music_only", value) }
    fun updateHideRecents(value: Boolean) {
        hideRecents = value
        persistence.saveBoolean("content_hide_recents", value)
        syncSectionVisibility(HomeLayout.RECENTS, !value)
    }
    fun updateHideHomeVideos(value: Boolean) { hideHomeVideos = value; persistence.saveBoolean("content_hide_home_videos", value) }
    fun updateHideHomeTrending(value: Boolean) {
        hideHomeTrending = value
        persistence.saveBoolean("content_hide_home_trending", value)
    }
    fun updateHideHomeNewReleases(value: Boolean) {
        hideHomeNewReleases = value
        persistence.saveBoolean("content_hide_home_new_releases", value)
    }
    fun updateHideTopPicks(value: Boolean) {
        hideTopPicks = value
        persistence.saveBoolean("content_hide_top_picks", value)
        syncSectionVisibility(HomeLayout.TOP_PICKS, !value)
    }
    fun updateHideHomeMoods(value: Boolean) {
        hideHomeMoods = value
        persistence.saveBoolean("content_hide_home_moods", value)
        syncSectionVisibility(HomeLayout.FIND_YOUR_MOOD, !value)
    }
    fun updateSquareVideos(value: Boolean) { squareVideos = value; persistence.saveBoolean("content_square_video_thumbnails", value) }

    fun togglePreferredLanguage(language: DesktopMusicLanguage) {
        val next = if (language in preferredLanguages) {
            preferredLanguages - language
        } else {
            preferredLanguages + language
        }
        preferredLanguages = next
        persistence.saveString("content_preferred_languages", DesktopMusicLanguage.toCsv(next))
    }

    fun clearPreferredLanguages() {
        preferredLanguages = emptyList()
        persistence.saveString("content_preferred_languages", "")
    }

    fun updateIndiaTrendingInPreferredLanguages(value: Boolean) {
        indiaTrendingInPreferredLanguages = value
        persistence.saveBoolean("content_india_language_trending", value)
    }

    fun moodHints(): List<String> =
        preferredLanguages.flatMap { it.moodHints }.distinct()

    fun filterConfig(): HomeFeedFilterConfig = HomeFeedFilterConfig(
        zenMode = zenMode,
        hideRecents = hideRecents,
        hideHomeVideos = hideHomeVideos,
        hideHomeTrending = hideHomeTrending,
        hideHomeNewReleases = hideHomeNewReleases,
        replaceRawTrendingWithLanguageTrending =
            preferredLanguages.isNotEmpty() && indiaTrendingInPreferredLanguages,
    )

    fun updateHomeLayout(layout: HomeLayout) {
        homeLayout = layout
        if (layout.isDefault) {
            persistence.saveString(KEY_HOME_LAYOUT, "")
        } else {
            persistence.saveString(KEY_HOME_LAYOUT, layoutJson.encodeToString(layout))
        }
        // Keep legacy quick-toggles aligned when a built-in section's visibility is edited.
        val recentsVisible = layout.isVisible(HomeLayout.RECENTS)
        if (hideRecents != !recentsVisible) {
            hideRecents = !recentsVisible
            persistence.saveBoolean("content_hide_recents", hideRecents)
        }
        val topPicksVisible = layout.isVisible(HomeLayout.TOP_PICKS)
        if (hideTopPicks != !topPicksVisible) {
            hideTopPicks = !topPicksVisible
            persistence.saveBoolean("content_hide_top_picks", hideTopPicks)
        }
        val moodsVisible = layout.isVisible(HomeLayout.FIND_YOUR_MOOD)
        if (hideHomeMoods != !moodsVisible) {
            hideHomeMoods = !moodsVisible
            persistence.saveBoolean("content_hide_home_moods", hideHomeMoods)
        }
    }

    private fun syncSectionVisibility(key: String, visible: Boolean) {
        if (homeLayout.isDefault) return
        val index = homeLayout.sections.indexOfFirst { it.key == key }
        if (index < 0) return
        val updated = homeLayout.sections.toMutableList().apply {
            this[index] = this[index].copy(visible = visible)
        }
        updateHomeLayout(HomeLayout(updated))
    }

    /**
     * Session-scoped videos chosen explicitly (by manual switch or handoff from a peer)
     * so "Prefer music-only version" does not revert them back to audio even if their
     * [Song.queueEntryId] changes during queue sync.
     */
    var manualVideoKeys by mutableStateOf<Set<Any>>(emptySet())
        private set

    fun markManualVideo(song: Song) {
        val keys = buildSet<Any> {
            add(song.videoId)
            song.queueEntryId?.let(::add)
        }
        manualVideoKeys = manualVideoKeys + keys
    }

    fun clearManualVideo(song: Song, alsoRemoveVideoId: String? = null) {
        val keys = buildSet<Any> {
            add(song.videoId)
            song.queueEntryId?.let(::add)
            alsoRemoveVideoId?.let(::add)
        }
        manualVideoKeys = manualVideoKeys - keys
    }

    private const val KEY_HOME_LAYOUT = "home_layout_v1"
}

/**
 * Whether [song] should be automatically converted from video to catalogue audio
 * under "Prefer music-only version".
 *
 * Videos that the listener explicitly chose — either by manually switching to
 * video or by playing directly from Search — are respected instead of forced
 * back to audio.
 */
internal fun shouldAutoPreferMusicAudio(
    song: Song,
    preferMusicOnly: Boolean,
    manualVideoKeys: Set<Any>,
): Boolean {
    if (!preferMusicOnly || !song.isVideo) return false
    if (song.localUri != null || song.localPath != null) return false
    if (song.playbackSourceType == PlaybackSourceType.SEARCH) return false
    if (song.videoId in manualVideoKeys) return false
    val entryId = song.queueEntryId
    if (entryId != null && entryId in manualVideoKeys) return false
    return true
}

@OptIn(ExperimentalLayoutApi::class)
internal fun DesktopSettingsRows.contentPreferenceRows(
    onCustomizeHome: (() -> Unit)? = null,
) {
    val prefs = DesktopContentPreferences
    val selectedLanguages = prefs.preferredLanguages
    val languageKeywords = DesktopMusicLanguage.entries.joinToString(" ") { it.label }

    if (onCustomizeHome != null) {
        val title = DesktopStrings["customize_home", "Customize Home"]
        val subtitle = DesktopStrings["customize_home_subtitle", "Reorder or hide sections on the Home feed"]
        row(
            title,
            subtitle,
            "home layout sections order hide top picks recents moods",
            icon = true,
        ) {
            DesktopSettingsRow(
                title,
                subtitle = subtitle,
                icon = DesktopIcons.Navigation.GridView,
                onClick = onCustomizeHome,
            )
        }
    }

    toggle(
        "Zen Mode (Home screen)",
        "Calm, clutter-free Home: hides Music Videos, raw Trending, New Releases, and Find Your Mood while keeping your picks, Recents, and preferred language shelves.",
        prefs.zenMode,
        prefs::updateZenMode,
        icon = DesktopIcons.Status.Sparkles,
    )

    row(
        "Preferred music languages",
        "Auto (All)",
        languageKeywords,
        "Hindi India Tamil Telugu Malayalam Kannada Punjabi Bengali Marathi English language recommendations",
        icon = true,
    ) {
        DesktopSettingsControl(
            title = "Preferred music languages",
            subtitle = "Tailors Home & New recommendations, new releases, mood stations, and India Trending instead of random regional songs.",
            icon = DesktopIcons.Settings.Language,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LanguagePreferenceChip(
                    label = "Auto (All)",
                    selected = selectedLanguages.isEmpty(),
                    onClick = prefs::clearPreferredLanguages,
                )
                DesktopMusicLanguage.entries.forEach { language ->
                    LanguagePreferenceChip(
                        label = language.label,
                        selected = language in selectedLanguages,
                        onClick = { prefs.togglePreferredLanguage(language) },
                    )
                }
            }
        }
    }

    if (selectedLanguages.isNotEmpty()) {
        toggle(
            "Trending in India (preferred languages)",
            "Replaces YouTube's unfiltered raw Trending on Home & New with curated India trending songs in ${selectedLanguages.joinToString(", ") { it.label }}.",
            prefs.indiaTrendingInPreferredLanguages,
            prefs::updateIndiaTrendingInPreferredLanguages,
            icon = DesktopIcons.Navigation.New,
        )
    }

    toggle("Prefer music-only version",
        "Playlist and queue videos play as their audio version; manual video switches and Search videos still play as video.",
        prefs.preferMusicOnly, prefs::updatePreferMusicOnly, icon = DesktopIcons.Player.MusicVideo)
    toggle("Hide videos from Home",
        "Video-only shelves are hidden. Search, artists and playlists remain unchanged.",
        prefs.hideHomeVideos,
        prefs::updateHideHomeVideos,
        icon = DesktopIcons.Settings.VisibilityOff,
        enabled = !prefs.zenMode,
    )
    toggle(
        "Hide generic Trending from Home",
        "Hides YouTube's unfiltered raw Trending list from Home (still available in the New tab).",
        prefs.hideHomeTrending,
        prefs::updateHideHomeTrending,
        icon = DesktopIcons.Settings.VisibilityOff,
        enabled = !prefs.zenMode,
    )
    toggle(
        "Hide New Releases from Home",
        "Hides Albums & singles and Explore shelves from Home (still available in the New tab).",
        prefs.hideHomeNewReleases,
        prefs::updateHideHomeNewReleases,
        icon = DesktopIcons.Settings.VisibilityOff,
        enabled = !prefs.zenMode,
    )
    toggle(
        "Hide Recents",
        null,
        prefs.hideRecents,
        prefs::updateHideRecents,
        icon = DesktopIcons.Settings.VisibilityOff,
    )
    toggle(
        "Hide Top Picks for You",
        null,
        prefs.hideTopPicks,
        prefs::updateHideTopPicks,
        icon = DesktopIcons.Status.Sparkles,
    )
    toggle(
        "Hide Find Your Mood",
        null,
        prefs.hideHomeMoods,
        prefs::updateHideHomeMoods,
        icon = DesktopIcons.Player.Like,
        enabled = !prefs.zenMode,
    )
    toggle(
        "Square video thumbnails",
        "Display music videos with square covers wherever thumbnail layout supports it.",
        prefs.squareVideos,
        prefs::updateSquareVideos,
        icon = DesktopIcons.Navigation.GridView,
    )
}

@Composable
private fun LanguagePreferenceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val dark = DesktopTheme.isDark
    val shape = RoundedCornerShape(999.dp)
    val background = when {
        selected -> Color(if (dark) 0xFF30D158 else 0xFF34C759).copy(alpha = if (dark) 0.22f else 0.16f)
        dark -> Color.White.copy(alpha = 0.06f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    val borderColor = when {
        selected -> Color(if (dark) 0xFF30D158 else 0xFF34C759).copy(alpha = 0.65f)
        dark -> Color.White.copy(alpha = 0.12f)
        else -> Color.Black.copy(alpha = 0.12f)
    }
    val textColor = when {
        selected && dark -> Color(0xFF6EF08E)
        selected -> Color(0xFF157F35)
        else -> DesktopForeground
    }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}
