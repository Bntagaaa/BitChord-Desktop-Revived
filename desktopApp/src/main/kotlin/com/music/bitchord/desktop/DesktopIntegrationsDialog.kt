package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Switch
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.ui.screens.desktopTopScrollFade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import com.music.bitchord.desktop.icons.DesktopIcons
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.integration_cloud
import com.music.bitchord.sharedui.resources.integration_discord
import com.music.bitchord.sharedui.resources.integration_key
import com.music.bitchord.sharedui.resources.integration_person
import com.music.bitchord.sharedui.resources.integration_sliders
import com.music.bitchord.sharedui.resources.integration_tag
import com.music.bitchord.sharedui.resources.spotify_logo
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.vectorResource
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun DesktopIntegrationsPage(
    bottomScrollInset: Dp,
    youtubeSignedIn: Boolean,
    youtubeAccountName: String?,
    spotifyConnected: Boolean,
    onOpenYouTube: () -> Unit,
    onOpenSpotify: () -> Unit,
    onOpenDiscord: () -> Unit,
    onOpenLastfm: () -> Unit,
    onOpenListenBrainz: () -> Unit,
    onOpenResonance: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<DiscordField?>(null) }
    val local by DesktopDiscordRpc.localClient.collectAsState()
    val token by DesktopDiscordRpc.token.collectAsState()
    val username by DesktopDiscordRpc.username.collectAsState()
    val sharing by DesktopDiscordRpc.enabled.collectAsState()
    LaunchedEffect(Unit) { DesktopDiscordRpc.refreshLocalClient() }

    DesktopIntegrationPage(DesktopSettingsPage.INTEGRATIONS.title, bottomScrollInset) {
        DesktopSettingsGroup {
            DesktopSettingsRow(
                title = if (youtubeSignedIn) youtubeAccountName ?: "YouTube Music" else "Not signed in",
                subtitle = if (youtubeSignedIn) "Manage YouTube Music accounts" else "Sign in with Google",
                icon = vectorResource(Res.drawable.integration_person),
                onClick = onOpenYouTube,
            )
        }
        PanelGroup(header = "Spotify", footer = "Sign in to load your playlists. Playback uses YouTube Music.") {
            DesktopSettingsRow(
                title = "Spotify",
                subtitle = if (spotifyConnected) "Connected" else "Connect your account",
                icon = vectorResource(Res.drawable.spotify_logo),
                onClick = onOpenSpotify,
            )
        }
        PanelGroup(header = "Rich presence", footer = "Show what you are playing on your Discord profile.") {
            DesktopSettingsRow(
                title = "Discord",
                subtitle = when {
                    !local && token.isBlank() -> "Not connected"
                    !sharing -> "Connected · Presence off"
                    local -> "Sharing through the Discord app"
                    username.isNotBlank() -> "Sharing as @$username"
                    else -> "Sharing playback"
                },
                icon = vectorResource(Res.drawable.integration_discord),
                onClick = onOpenDiscord,
            )
        }
        ScrobblingSection(onOpenLastfm, onOpenListenBrainz, onOpenResonance, onEdit = { editing = it })
    }
    editing?.let { field -> IntegrationFieldEditor(field, onDismiss = { editing = null }) }
}

@Composable
internal fun DesktopIntegrationPage(
    title: String,
    bottomScrollInset: Dp,
    content: @Composable () -> Unit,
) {
    val scrollState = rememberScrollState()
    DesktopSettingsPageFrame {
        Column(
            Modifier.weight(1f)
                .desktopTopScrollFade(scrollState)
                .verticalScroll(scrollState)
                .padding(bottom = bottomScrollInset + 24.dp),
        ) {
            DesktopSettingsPageTitle(title)
            content()
        }
    }
}

@Composable
internal fun DesktopDiscordIntegrationPage(
    bottomScrollInset: Dp,
    song: Song?,
    position: PlaybackPosition,
    durationMs: Long,
    onOpenDiscordToken: () -> Unit,
) {
    var choosing by remember { mutableStateOf<DiscordChoice?>(null) }
    var editing by remember { mutableStateOf<DiscordField?>(null) }
    DesktopIntegrationPage(DesktopSettingsPage.DISCORD_INTEGRATION.title, bottomScrollInset) {
        DiscordSection(
            song = song,
            position = position,
            durationMs = durationMs,
            onOpenDiscordToken = onOpenDiscordToken,
            onChoose = { choosing = it },
            onEdit = { editing = it },
        )
    }

    choosing?.let { choice ->
        DesktopChoiceDialog(
            title = choice.title,
            message = choice.message,
            options = choice.options,
            selected = choice.selected(),
            onSelect = { choice.onSelect(it); choosing = null },
            onDismiss = { choosing = null },
        )
    }
    editing?.let { field -> IntegrationFieldEditor(field, onDismiss = { editing = null }) }
}

@Composable
private fun IntegrationFieldEditor(field: DiscordField, onDismiss: () -> Unit) {
    DesktopTextValueDialog(
        title = field.title,
        message = field.message,
        initial = field.initial(),
        placeholder = field.placeholder,
        onSave = {
            field.onSave(it)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun DiscordSection(
    song: Song?,
    position: PlaybackPosition,
    durationMs: Long,
    onOpenDiscordToken: () -> Unit,
    onChoose: (DiscordChoice) -> Unit,
    onEdit: (DiscordField) -> Unit,
) {
    val local by DesktopDiscordRpc.localClient.collectAsState()
    val token by DesktopDiscordRpc.token.collectAsState()
    val username by DesktopDiscordRpc.username.collectAsState()
    val rpcEnabled by DesktopDiscordRpc.enabled.collectAsState()
    val useDetails by DesktopDiscordSettings.useDetails.collectAsState()
    val advanced by DesktopDiscordSettings.advancedMode.collectAsState()
    val status by DesktopDiscordSettings.status.collectAsState()
    val activityType by DesktopDiscordSettings.activityType.collectAsState()
    val activityName by DesktopDiscordSettings.activityName.collectAsState()
    val button1Text by DesktopDiscordSettings.button1Text.collectAsState()
    val button1Visible by DesktopDiscordSettings.button1Visible.collectAsState()
    val button2Text by DesktopDiscordSettings.button2Text.collectAsState()
    val button2Visible by DesktopDiscordSettings.button2Visible.collectAsState()
    LaunchedEffect(Unit) { DesktopDiscordRpc.refreshLocalClient() }

    val connected = local || token.isNotBlank()
    val discordIcon = vectorResource(Res.drawable.integration_discord)
    DesktopSettingsGroup(
        footer = if (local) null else "Open Discord on this computer to share playback through the desktop app.",
    ) {
        DesktopSettingsRow(
            title = if (connected) "Connected" else "Not connected",
            subtitle = when {
                local -> "Discord app detected on this computer"
                username.isNotBlank() -> "Signed in as @$username"
                else -> null
            },
            icon = discordIcon,
        )
    }
    if (!local) {
        PanelGroup(
            footer = if (token.isBlank()) {
                "Signing in with a token grants full account access. Account automation is against Discord’s terms."
            } else null,
        ) {
            PanelActionRow(
                title = if (token.isBlank()) "Enter a token instead" else "Disconnect",
                subtitle = if (token.isBlank()) "Use this if the Discord app is unavailable" else "Remove the saved Discord token",
                icon = vectorResource(Res.drawable.integration_key),
                destructive = token.isNotBlank(),
                onClick = { if (token.isBlank()) onOpenDiscordToken() else DesktopDiscordRpc.signOut() },
            )
        }
    }

    PanelGroup(
        header = "Rich presence",
        footer = "The card updates when the track, position or playback state changes. " +
            "It clears when playback stops.",
    ) {
        PanelSwitchRow(
            title = DesktopStrings["show_what_playing", "Show what I am playing"],
            icon = discordIcon,
            subtitle = when {
                !connected -> "Connect an account first"
                local -> "Sharing through the Discord app on this computer"
                username.isNotBlank() -> "Sharing as @$username"
                else -> null
            },
            checked = rpcEnabled && connected,
            enabled = connected,
            onCheckedChange = DesktopDiscordRpc::setEnabled,
        )
        IntegrationRule()
        PanelSwitchRow(
            title = DesktopStrings["lead_with_song", "Lead with the song"],
            icon = vectorResource(Res.drawable.integration_tag),
            subtitle = DesktopStrings["lead_with_song_subtitle", "Puts the title on the bold line instead of the artist"],
            checked = useDetails,
            enabled = connected && rpcEnabled,
            onCheckedChange = DesktopDiscordSettings::setUseDetails,
        )
        IntegrationRule()
        PanelSwitchRow(
            title = DesktopStrings["customize_card", "Customize the card"],
            icon = vectorResource(Res.drawable.integration_sliders),
            subtitle = DesktopStrings["customize_card_subtitle", "Status, wording and both buttons"],
            checked = advanced,
            enabled = connected && rpcEnabled,
            onCheckedChange = DesktopDiscordSettings::setAdvancedMode,
        )
    }

    if (connected && rpcEnabled && advanced) {
        PanelGroup(header = "Presence") {
            PanelValueRow("Status", DesktopDiscordSettings.statusLabel(status)) {
                onChoose(
                    DiscordChoice(
                        title = DesktopStrings["status", "Status"],
                        message = DesktopStrings["status_dialog_message", "What your account shows while presence is active."],
                        options = DesktopDiscordSettings.statuses,
                        selected = { status },
                        onSelect = DesktopDiscordSettings::setStatus,
                    ),
                )
            }
            IntegrationRule()
            PanelValueRow("Activity", DesktopDiscordSettings.activityLabel(activityType)) {
                onChoose(
                    DiscordChoice(
                        title = DesktopStrings["activity", "Activity"],
                        message = DesktopStrings["activity_dialog_message", "The verb shown above the card."],
                        options = DesktopDiscordSettings.activities,
                        selected = { activityType },
                        onSelect = DesktopDiscordSettings::setActivityType,
                    ),
                )
            }
            IntegrationRule()
            PanelValueRow("Name", activityName.ifEmpty { DesktopDiscordSettings.APP_NAME }) {
                onEdit(
                    DiscordField(
                        title = DesktopStrings["name", "Name"],
                        message = DesktopStrings.format(
                            "d_what_follows_the_verb_on_the_profile",
                            DesktopDiscordSettings.APP_NAME,
                            fallback = "What follows the verb on the profile. " +
                                "Leave it empty to use %1\$s.",
                        ),
                        placeholder = DesktopDiscordSettings.APP_NAME,
                        initial = { activityName },
                        onSave = DesktopDiscordSettings::setActivityName,
                    ),
                )
            }
        }

        PanelGroup(
            header = "Buttons",
            footer = "{song_name}, {artist_name} and {album_name} are replaced with the track. " +
                "The first button opens the song on YouTube Music and the second opens this project.",
        ) {
            PanelSwitchRow(
                title = DesktopStrings["first_button", "First button"],
                subtitle = button1Text.ifEmpty { DesktopDiscordSettings.DEFAULT_BUTTON_1 },
                checked = button1Visible,
                onCheckedChange = DesktopDiscordSettings::setButton1Visible,
                onClick = {
                    onEdit(
                        DiscordField(
                            title = DesktopStrings["first_button", "First button"],
                            message = DesktopStrings["discord_button_variables", "{song_name}, {artist_name} and {album_name} are replaced with the current track."],
                            placeholder = DesktopDiscordSettings.DEFAULT_BUTTON_1,
                            initial = { button1Text },
                            onSave = DesktopDiscordSettings::setButton1Text,
                        ),
                    )
                },
            )
            IntegrationRule()
            PanelSwitchRow(
                title = DesktopStrings["second_button", "Second button"],
                subtitle = button2Text.ifEmpty { DesktopDiscordSettings.DEFAULT_BUTTON_2 },
                checked = button2Visible,
                onCheckedChange = DesktopDiscordSettings::setButton2Visible,
                onClick = {
                    onEdit(
                        DiscordField(
                            title = DesktopStrings["second_button", "Second button"],
                            message = DesktopStrings["discord_button_variables", "{song_name}, {artist_name} and {album_name} are replaced with the current track."],
                            placeholder = DesktopDiscordSettings.DEFAULT_BUTTON_2,
                            initial = { button2Text },
                            onSave = DesktopDiscordSettings::setButton2Text,
                        ),
                    )
                },
            )
        }
    }

    PanelGroup(
        header = "Preview",
        boxed = true,
        footer = if (song == null) "Play something to fill in the preview." else null,
    ) {
        RichPresencePreview(
            song = song,
            position = position,
            durationMs = durationMs,
            heading = activityName.ifEmpty { DesktopDiscordSettings.APP_NAME },
            verb = DesktopDiscordSettings.activityVerb(activityType),
            useDetails = useDetails,
            button1Text = button1Text,
            button1Visible = button1Visible,
            button2Text = button2Text,
            button2Visible = button2Visible,
        )
    }
}

@Composable
private fun ScrobblingSection(
    onOpenLastfm: () -> Unit,
    onOpenListenBrainz: () -> Unit,
    onOpenResonance: () -> Unit,
    onEdit: (DiscordField) -> Unit,
) {
    val lastfmEnabled by DesktopScrobbleSettings.lastfmEnabled.collectAsState()
    val lastfmUser by DesktopScrobbleSettings.lastfmUsername.collectAsState()
    val lastfmSession by DesktopScrobbleSettings.lastfmSessionKey.collectAsState()
    val lbEnabled by DesktopScrobbleSettings.listenBrainzEnabled.collectAsState()
    val lbToken by DesktopScrobbleSettings.listenBrainzToken.collectAsState()
    val signedIn = lastfmSession.isNotBlank()

    PanelGroup(
        header = "Scrobbling",
        footer = DesktopStrings[
            "scrobbling_footer",
            "Scrobble your listens to Last.fm, ListenBrainz and Resonance. Each one works on its own, so you can turn on several.",
        ],
    ) {
        PanelSwitchRow(
            title = "ListenBrainz",
            icon = vectorResource(Res.drawable.integration_cloud),
            subtitle = if (lbEnabled && lbToken.isNotBlank()) "Connected" else "Enter a token to enable",
            checked = lbEnabled,
            onCheckedChange = { checked ->
                if (checked && lbToken.isBlank()) onOpenListenBrainz()
                else DesktopScrobbleSettings.setListenBrainzEnabled(checked)
            },
            onClick = onOpenListenBrainz,
        )
        if (lbEnabled && lbToken.isNotBlank()) {
            IntegrationRule()
            val primaryOnly by DesktopScrobbleSettings.listenBrainzPrimaryArtistOnly.collectAsState()
            PanelSwitchRow(
                title = DesktopStrings["scrobble_primary_artist_only", "Only scrobble primary artist"],
                subtitle = DesktopStrings["scrobble_primary_artist_only_subtitle", "Use the first artist when a track credits multiple artists"],
                checked = primaryOnly,
                onCheckedChange = DesktopScrobbleSettings::setListenBrainzPrimaryArtistOnly,
            )
        }
        IntegrationRule()
        val customEnabled by DesktopScrobbleSettings.customEnabled.collectAsState()
        val customUrl by DesktopScrobbleSettings.customUrl.collectAsState()
        val customToken by DesktopScrobbleSettings.customToken.collectAsState()
        val editCustomUrl = {
            onEdit(
                DiscordField(
                    title = "Custom server address",
                    message = "The full submit address of a ListenBrainz-compatible server, " +
                        "for example http://localhost:8787/1/submit-listens",
                    placeholder = "https://example.com/1/submit-listens",
                    initial = { DesktopScrobbleSettings.customUrl.value },
                    onSave = {
                        DesktopScrobbleSettings.setCustomUrl(it)
                        DesktopScrobbleSettings.setCustomEnabled(it.isNotBlank())
                    },
                ),
            )
        }
        PanelSwitchRow(
            title = "Custom server",
            icon = vectorResource(Res.drawable.integration_cloud),
            subtitle = if (customUrl.isNotBlank()) customUrl else "Enter an address to enable",
            checked = customEnabled,
            onCheckedChange = { checked ->
                if (checked && customUrl.isBlank()) editCustomUrl() else DesktopScrobbleSettings.setCustomEnabled(checked)
            },
            onClick = { editCustomUrl() },
        )
        if (customUrl.isNotBlank()) {
            IntegrationRule()
            PanelActionRow(
                title = "Custom server token",
                icon = vectorResource(Res.drawable.integration_key),
                subtitle = if (customToken.isNotBlank()) "Token saved" else "No token set",
                destructive = false,
                onClick = {
                    onEdit(
                        DiscordField(
                            title = "Custom server token",
                            message = "Sent as an Authorization token with every listen. Leave empty if your server needs none.",
                            placeholder = "Token",
                            initial = { DesktopScrobbleSettings.customToken.value },
                            onSave = { DesktopScrobbleSettings.setCustomToken(it) },
                        ),
                    )
                },
            )
        }
        IntegrationRule()
        PanelSwitchRow(
            title = "Last.fm",
            icon = DesktopIcons.Settings.History,
            subtitle = when {
                !DesktopScrobbling.canSignInToLastFm -> "This build has no Last.fm API key"
                signedIn -> "Signed in as $lastfmUser"
                else -> "Tap to sign in"
            },
            checked = lastfmEnabled,
            enabled = DesktopScrobbling.canSignInToLastFm,
            onCheckedChange = { checked ->
                if (checked && !signedIn) onOpenLastfm() else DesktopScrobbleSettings.setLastfmEnabled(checked)
            },
            onClick = { if (signedIn) DesktopScrobbleSettings.signOutOfLastfm() else onOpenLastfm() },
        )
        if (lastfmEnabled && signedIn) {
            val scrobble by DesktopScrobbleSettings.lastfmScrobble.collectAsState()
            val nowPlaying by DesktopScrobbleSettings.lastfmNowPlaying.collectAsState()
            val primaryOnly by DesktopScrobbleSettings.lastfmPrimaryArtistOnly.collectAsState()
            IntegrationRule()
            PanelSwitchRow(
                title = DesktopStrings["scrobble_tracks", "Scrobble tracks"],
                subtitle = DesktopStrings["scrobble_tracks_subtitle", "Log plays to your Last.fm timeline"],
                checked = scrobble,
                onCheckedChange = DesktopScrobbleSettings::setLastfmScrobble,
            )
            IntegrationRule()
            PanelSwitchRow(
                title = DesktopStrings["scrobble_primary_artist_only", "Only scrobble primary artist"],
                subtitle = DesktopStrings["scrobble_primary_artist_only_subtitle", "Use the first artist when a track credits multiple artists"],
                checked = primaryOnly,
                onCheckedChange = DesktopScrobbleSettings::setLastfmPrimaryArtistOnly,
            )
            IntegrationRule()
            PanelSwitchRow(
                title = DesktopStrings["now_playing", "Now playing"],
                subtitle = DesktopStrings["lastfm_now_playing_subtitle", "Update Last.fm with what you are listening to"],
                checked = nowPlaying,
                onCheckedChange = DesktopScrobbleSettings::setLastfmNowPlaying,
            )
        }
        IntegrationRule()
        val resonanceEnabled by DesktopScrobbleSettings.resonanceEnabled.collectAsState()
        val resonanceServer by DesktopScrobbleSettings.resonanceServer.collectAsState()
        val resonanceUsername by DesktopScrobbleSettings.resonanceUsername.collectAsState()
        val resonanceApiKey by DesktopScrobbleSettings.resonanceApiKey.collectAsState()
        val resonanceConfigured = DesktopResonanceClient.isConfigured(
            resonanceServer,
            resonanceUsername,
            resonanceApiKey,
        )
        PanelSwitchRow(
            title = DesktopStrings["resonance", "Resonance"],
            icon = vectorResource(Res.drawable.integration_cloud),
            subtitle = if (resonanceConfigured) {
                DesktopStrings["signed_in_as", "Signed in as %1\$s"].replace("%1\$s", resonanceUsername)
            } else {
                DesktopStrings["resonance_enter_details", "Enter your server and API key"]
            },
            checked = resonanceEnabled,
            onCheckedChange = { checked ->
                if (checked && !resonanceConfigured) onOpenResonance()
                else DesktopScrobbleSettings.setResonanceEnabled(checked)
            },
            onClick = {
                if (resonanceConfigured) DesktopScrobbleSettings.clearResonance() else onOpenResonance()
            },
        )
        if (resonanceEnabled && resonanceConfigured) {
            val resonancePrimaryOnly by DesktopScrobbleSettings.resonancePrimaryArtistOnly.collectAsState()
            val resonanceThreshold by DesktopScrobbleSettings.resonanceThresholdPercent.collectAsState()
            IntegrationRule()
            PanelSwitchRow(
                title = DesktopStrings["scrobble_primary_artist_only", "Only scrobble primary artist"],
                subtitle = DesktopStrings["scrobble_primary_artist_only_subtitle", "Use the first artist when a track credits multiple artists"],
                checked = resonancePrimaryOnly,
                onCheckedChange = DesktopScrobbleSettings::setResonancePrimaryArtistOnly,
            )
            IntegrationRule()
            PanelSliderRow(
                title = DesktopStrings["resonance_threshold", "Scrobble threshold"],
                subtitle = DesktopStrings["resonance_threshold_subtitle", "Scrobble once this much of the track has played"],
                readout = "$resonanceThreshold%",
                value = resonanceThreshold.toFloat(),
                range = DesktopScrobbleSettings.MIN_RESONANCE_THRESHOLD_PERCENT.toFloat()..
                    DesktopScrobbleSettings.MAX_RESONANCE_THRESHOLD_PERCENT.toFloat(),
                steps = 17,
                onValueChange = { DesktopScrobbleSettings.setResonanceThresholdPercent(it.roundToInt()) },
            )
        }
    }

    if (lastfmEnabled && signedIn) {
        val minDuration by DesktopScrobbleSettings.minDuration.collectAsState()
        val delayPercent by DesktopScrobbleSettings.delayPercent.collectAsState()
        val delaySeconds by DesktopScrobbleSettings.delaySeconds.collectAsState()
        PanelGroup(header = "Scrobble timing") {
            PanelSliderRow(
                "Minimum song duration",
                "Shorter songs will not scrobble",
                "${minDuration}s",
                minDuration.toFloat(),
                15f..120f,
                20,
            ) { DesktopScrobbleSettings.setMinDuration(it.roundToInt()) }
            IntegrationRule()
            PanelSliderRow(
                "Scrobble delay",
                "How far into a song to scrobble it",
                "${(delayPercent * 100).roundToInt()}%",
                delayPercent,
                0.1f..1.0f,
                8,
            ) { DesktopScrobbleSettings.setDelayPercent(it) }
            IntegrationRule()
            PanelSliderRow(
                "Maximum delay",
                "Maximum scrobble delay in seconds",
                "${delaySeconds}s",
                delaySeconds.toFloat(),
                30f..300f,
                26,
            ) { DesktopScrobbleSettings.setDelaySeconds(it.roundToInt()) }
        }
    }
}

/** What Discord will draw, so the switches above can be judged without leaving. */
@Composable
private fun RichPresencePreview(
    song: Song?,
    position: PlaybackPosition,
    durationMs: Long,
    heading: String,
    verb: String,
    useDetails: Boolean,
    button1Text: String,
    button1Visible: Boolean,
    button2Text: String,
    button2Visible: Boolean,
) {
    val title = song?.title ?: "Song title"
    val artist = song?.artist ?: "Artist"
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            "$verb $heading".uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.W700,
            color = DesktopForeground,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top) {
            val shape = RoundedCornerShape(6.dp)
            if (song?.thumbnailUrl != null) {
                DesktopArtwork(song.thumbnailUrl, Modifier.size(84.dp).clip(shape), px = 240)
            } else {
                Box(Modifier.size(84.dp).clip(shape).background(DesktopDivider))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (useDetails) title else artist,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.W700,
                    color = DesktopForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (useDetails) artist else title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (song != null && durationMs > 0L) {
                    val elapsed by remember(position, durationMs) {
                        derivedStateOf {
                            position.positionMs.coerceIn(0L, durationMs) / 1000L * 1000L
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (position.positionMs.toFloat() / durationMs).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                        color = DesktopSecondary,
                        trackColor = DesktopDivider,
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(elapsed), style = MaterialTheme.typography.labelSmall, color = DesktopSecondary)
                        Text(formatTime(durationMs), style = MaterialTheme.typography.labelSmall, color = DesktopSecondary)
                    }
                }
            }
        }
        if (button1Visible || button2Visible) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (button1Visible) {
                    PreviewButton(
                        DesktopDiscordSettings.resolveVariables(
                            button1Text.ifEmpty { DesktopDiscordSettings.DEFAULT_BUTTON_1 },
                            title, artist, song?.albumName,
                        ),
                    )
                }
                if (button2Visible) {
                    PreviewButton(
                        DesktopDiscordSettings.resolveVariables(
                            button2Text.ifEmpty { DesktopDiscordSettings.DEFAULT_BUTTON_2 },
                            title, artist, song?.albumName,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewButton(label: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(DesktopForeground.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = DesktopForeground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private class DiscordChoice(
    val title: String,
    val message: String,
    val options: List<DesktopDiscordSettings.Choice>,
    val selected: () -> String,
    val onSelect: (String) -> Unit,
)

private class DiscordField(
    val title: String,
    val message: String,
    val placeholder: String,
    val initial: () -> String,
    val onSave: (String) -> Unit,
)

@Composable
private fun PanelGroup(
    header: String? = null,
    footer: String? = null,
    /** Keeps its box on a page too — the preview, which is a picture of a card. */
    boxed: Boolean = false,
    content: @Composable () -> Unit,
) {
    Spacer(Modifier.height(20.dp))
    if (boxed) {
        Text(
            header.orEmpty().uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = DesktopSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Column(Modifier.fillMaxWidth().desktopCardInset(RoundedCornerShape(12.dp))) { content() }
        footer?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = DesktopSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }
    } else {
        DesktopSettingsGroup(title = header, footer = footer, content = content)
    }
}

@Composable
private fun PanelSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    if (onClick == null) {
        DesktopSettingsRow(title, subtitle, icon = icon, enabled = enabled, checked = checked, onClick = { onCheckedChange(!checked) })
    } else {
        DesktopSettingsRow(title, subtitle, icon = icon, enabled = enabled, onClick = onClick) {
            DesktopSettingsSwitch(checked, onCheckedChange, enabled, label = title)
        }
    }
}

@Composable
private fun PanelValueRow(title: String, value: String, onClick: () -> Unit) {
    DesktopSettingsRow(title, value = value, onClick = onClick)
}

@Composable
private fun PanelActionRow(title: String, subtitle: String, icon: ImageVector, destructive: Boolean, onClick: () -> Unit) {
    if (!destructive) {
        DesktopSettingsRow(title, subtitle, icon = icon, onClick = onClick)
        return
    }
    Row(
        Modifier.fillMaxWidth().desktopRowClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = DesktopDestructive, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = DesktopDestructive)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = DesktopSecondary)
        }
    }
}

@Composable
private fun PanelSliderRow(
    title: String,
    subtitle: String,
    readout: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = if (LocalDesktopPanelIsPage.current) 16.dp else 14.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = DesktopForeground)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
            }
            Text(readout, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
        }
        DesktopBareSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth().height(26.dp),
        )
    }
}

/** One-of-several, the shape Android's `ChoiceAlert` has. */
@Composable
internal fun DesktopChoiceDialog(
    title: String,
    message: String,
    options: List<DesktopDiscordSettings.Choice>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 380, popup = true) {
        Column(
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DesktopForeground)
            Text(
                message,
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
            )
        }
        options.forEach { option ->
            DesktopCardRule()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(option.id) }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(option.label, color = DesktopForeground)
                    Text(option.detail, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                }
                if (option.id == selected) {
                    Icon(BitChordIcons.Check, DesktopStrings["selected", "Selected"], tint = DesktopAccent, modifier = Modifier.size(18.dp))
                }
            }
        }
        DesktopCardRule()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(DesktopStrings["cancel", "Cancel"], color = DesktopSecondary) }
        }
    }
}

@Composable
private fun IntegrationRule() {
    DesktopSettingsDivider()
}
