package com.music.bitchord.desktop

import com.music.bitchord.ui.cursor.Button
import com.music.bitchord.ui.cursor.OutlinedButton
import com.music.bitchord.ui.cursor.TextButton
import com.music.bitchord.ui.cursor.clickable
import com.music.bitchord.desktop.icons.DesktopIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Signing in to Last.fm with a username and password.
 *
 * Android's `LastfmLoginAlert`: two fields, and the error takes the
 * description's place rather than appearing beside it, because a wrong password
 * is the only thing anybody needs told at that moment. The password is sent to
 * `auth.getMobileSession` and never stored — only the session key it returns.
 */
@Composable
internal fun DesktopLastfmLoginDialog(onDismiss: () -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun submit() {
        if (busy || username.isBlank() || password.isBlank()) return
        busy = true
        error = null
        scope.launch {
            DesktopScrobbling.signInToLastFm(username.trim(), password)
                .onSuccess { onDismiss() }
                .onFailure { error = it.message ?: "Last.fm would not sign you in" }
            busy = false
        }
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 380) {
        DialogHeading(
            title = DesktopStrings["d_sign_in_to_last_fm", "Sign in to Last.fm"],
            message = error ?: "Your password is sent to Last.fm once and never stored.",
            isError = error != null,
        )
        DialogField(
            value = username,
            onValueChange = { username = it },
            placeholder = DesktopStrings["username", "Username"],
            enabled = !busy,
            imeAction = ImeAction.Next,
            modifier = Modifier.focusRequester(focus),
        )
        Spacer(Modifier.height(8.dp))
        DialogField(
            value = password,
            onValueChange = { password = it },
            placeholder = DesktopStrings["password", "Password"],
            enabled = !busy,
            isPassword = true,
            onSubmit = ::submit,
        )
        DialogActions(
            confirm = if (busy) "Signing in…" else "Sign in",
            confirmEnabled = !busy && username.isNotBlank() && password.isNotBlank(),
            busy = busy,
            onConfirm = ::submit,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun DesktopSpotifyAccountPage(
    bottomScrollInset: Dp,
    connected: Boolean,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
    onDisconnect: () -> Unit,
) {
    var manual by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var signingIn by remember { mutableStateOf(false) }
    var signInError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun save(value: String) {
        val cookie = value.trim()
        if (cookie.isBlank()) return
        DesktopSpotifyToken.setCookie(cookie)
        onSaved(cookie)
        manual = false
        onDismiss()
    }

    fun signIn() {
        signInError = null
        signingIn = true
        scope.launch {
            runCatching { DesktopWebSignIn.captureSpotify() }
                .onSuccess(::save)
                .onFailure { failure ->
                    signInError = failure.message ?: "Could not sign in to Spotify"
                }
            signingIn = false
        }
    }

    DesktopIntegrationPage("Spotify", bottomScrollInset) {
        Text(
            text = if (connected) "Connected. You can switch Spotify accounts here."
                else "Sign in to load your playlists and Liked Songs. Playback uses YouTube Music.",
            style = MaterialTheme.typography.bodyLarge,
            color = DesktopSecondary,
        )
        signInError?.let {
            Text(it, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = DesktopDestructive)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = ::signIn,
            enabled = !signingIn,
            colors = ButtonDefaults.buttonColors(containerColor = DesktopForeground, contentColor = DesktopBackground),
        ) {
            Text(when {
                signingIn -> "Waiting for Spotify sign-in…"
                connected -> "Switch Spotify account"
                else -> "Sign in with Spotify"
            })
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                token = if (manual) "" else DesktopSpotifyToken.cookie()
                manual = !manual
            },
            enabled = !signingIn,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = DesktopForeground),
        ) {
            Text(if (manual) "Hide token setup" else "Use sp_dc token")
        }
        if (manual) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Text(
                "Open Spotify in your browser and sign in. Copy the sp_dc cookie from Developer Tools → Application → Cookies.",
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopSecondary,
            )
            DialogField(
                value = token,
                onValueChange = { token = it },
                placeholder = DesktopStrings["spdc_token", "sp_dc token"],
                enabled = !signingIn,
                isPassword = true,
                onSubmit = { if (!signingIn) save(token) },
                modifier = Modifier.focusRequester(focus),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { DesktopExternalLinks.open("https://open.spotify.com/") }) {
                    Text(DesktopStrings["d_open_spotify", "Open Spotify"], color = DesktopSecondary)
                }
                TextButton(onClick = { save(token) }, enabled = token.isNotBlank() && !signingIn) {
                    Text(DesktopStrings["save", "Save"], color = if (token.isNotBlank() && !signingIn) DesktopAccent else DesktopSecondary)
                }
            }
        }
        if (connected) {
            TextButton(
                onClick = { onDisconnect(); manual = false; token = ""; signInError = null },
                enabled = !signingIn,
            ) {
                Text("Disconnect Spotify", color = DesktopDestructive)
            }
        }
    }
}

/**
 * ListenBrainz's user token.
 *
 * One field and no verification, as on Android: ListenBrainz has no endpoint
 * that says whether a token is good, so the first listen is the test.
 */
@Composable
internal fun DesktopListenBrainzTokenDialog(onDismiss: () -> Unit) {
    var token by remember { mutableStateOf(DesktopScrobbleSettings.listenBrainzToken.value) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun save() {
        DesktopScrobbleSettings.setListenBrainzToken(token.trim())
        DesktopScrobbleSettings.setListenBrainzEnabled(token.isNotBlank())
        onDismiss()
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 380) {
        DialogHeading(
            title = DesktopStrings["listenbrainz_token", "ListenBrainz token"],
            message = DesktopStrings["d_found_on_your_listenbrainz_profile_under_settings", "Found on your ListenBrainz profile, under Settings."],
        )
        DialogField(
            value = token,
            onValueChange = { token = it },
            placeholder = DesktopStrings["api_token", "API token"],
            isPassword = true,
            onSubmit = ::save,
            modifier = Modifier.focusRequester(focus),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = panelInset(22.dp)),
            horizontalArrangement = Arrangement.Start,
        ) {
            TextButton(onClick = { DesktopExternalLinks.open("https://listenbrainz.org/settings/") }) {
                Text(DesktopStrings["d_open_listenbrainz", "Open ListenBrainz"], color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        DialogActions(
            confirm = DesktopStrings["save", "Save"],
            confirmEnabled = true,
            busy = false,
            onConfirm = ::save,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun DesktopResonanceLoginDialog(onDismiss: () -> Unit) {
    var server by remember { mutableStateOf(DesktopScrobbleSettings.resonanceServer.value) }
    var username by remember { mutableStateOf(DesktopScrobbleSettings.resonanceUsername.value) }
    var apiKey by remember { mutableStateOf(DesktopScrobbleSettings.resonanceApiKey.value) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val canSave = !busy && server.isNotBlank() && username.isNotBlank() && apiKey.isNotBlank()

    fun save() {
        if (!canSave) return
        busy = true
        error = null
        scope.launch {
            try {
                val trimmedServer = server.trim()
                val trimmedUser = username.trim()
                val trimmedKey = apiKey.trim()
                val ok = DesktopResonanceClient.checkCredentials(trimmedServer, trimmedUser, trimmedKey)
                if (ok) {
                    DesktopScrobbleSettings.setResonanceServer(trimmedServer)
                    DesktopScrobbleSettings.setResonanceUsername(trimmedUser)
                    DesktopScrobbleSettings.setResonanceApiKey(trimmedKey)
                    DesktopScrobbleSettings.setResonanceEnabled(true)
                    onDismiss()
                } else {
                    error = DesktopStrings[
                        "resonance_invalid",
                        "That server, username or API key was rejected. Check each one and try again.",
                    ]
                }
            } catch (e: Exception) {
                error = e.message ?: DesktopStrings["login_failed", "Could not sign in"]
            } finally {
                busy = false
            }
        }
    }

    DesktopDialogPanel(onDismiss = { if (!busy) onDismiss() }, maxWidth = 400) {
        DialogHeading(
            title = DesktopStrings["resonance_login", "Resonance"],
            message = error ?: DesktopStrings[
                "resonance_login_description",
                "Enter your Resonance server, username and API key to enable scrobbling. Nothing is filled in for you — create the API key on your server first, then type each one in.",
            ],
            isError = error != null,
        )
        DialogField(
            value = server,
            onValueChange = { server = it },
            placeholder = DesktopStrings["resonance_server_hint", "https://resonance.env.pm"],
            enabled = !busy,
            modifier = Modifier.focusRequester(focus),
        )
        Spacer(Modifier.height(8.dp))
        DialogField(
            value = username,
            onValueChange = { username = it },
            placeholder = DesktopStrings["username", "Username"],
            enabled = !busy,
        )
        Spacer(Modifier.height(8.dp))
        DialogField(
            value = apiKey,
            onValueChange = { apiKey = it },
            placeholder = DesktopStrings["resonance_api_key", "API key"],
            enabled = !busy,
            isPassword = true,
            onSubmit = ::save,
        )
        DialogActions(
            confirm = if (busy) DesktopStrings["checking", "Checking..."] else DesktopStrings["save", "Save"],
            confirmEnabled = canSave,
            busy = busy,
            onConfirm = ::save,
            onDismiss = { if (!busy) onDismiss() },
        )
    }
}

@Composable
private fun DialogHeading(title: String?, message: String, isError: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().padding(start = panelInset(22.dp), end = panelInset(22.dp), top = 20.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        if (title != null) Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = DesktopForeground,
        )
        Text(
            message,
            modifier = Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) DesktopDestructive else DesktopSecondary,
            textAlign = TextAlign.Start,
        )
    }
}

/** The same filled field the playlist dialogs use. */
@Composable
private fun DialogField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = panelInset(22.dp))
            .clip(RoundedCornerShape(11.dp))
            .background(DesktopForeground.copy(alpha = if (enabled) 0.08f else 0.04f))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = DesktopSecondary)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = DesktopForeground),
                cursorBrush = SolidColor(DesktopAccent),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty() && enabled) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(DesktopIcons.Actions.Close, DesktopStrings["clear", "Clear"], tint = DesktopSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DialogActions(
    confirm: String,
    confirmEnabled: Boolean,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = panelInset(16.dp), vertical = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(
                color = DesktopAccent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp).padding(end = 0.dp),
            )
            Spacer(Modifier.size(12.dp))
        }
        TextButton(onClick = onDismiss, enabled = !busy) {
            Text(DesktopStrings["cancel", "Cancel"], color = DesktopSecondary)
        }
        TextButton(onClick = onConfirm, enabled = confirmEnabled) {
            Text(confirm, color = if (confirmEnabled) DesktopAccent else DesktopSecondary)
        }
    }
}


/**
 * Discord's user token.
 *
 * Verified before it is kept — Android's alert does the same, because a token
 * that was mistyped and one that has expired look identical until Discord is
 * asked about it.
 */
@Composable
internal fun DesktopDiscordTokenDialog(onDismiss: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun save() {
        if (busy || token.isBlank()) return
        busy = true
        error = null
        scope.launch {
            DesktopDiscordRpc.signIn(token.trim())
                .onSuccess { onDismiss() }
                .onFailure { error = "Discord would not accept that token" }
            busy = false
        }
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 400) {
        DialogHeading(
            title = DesktopStrings["discord_token", "Discord token"],
            message = error
                ?: "Your account's own token, since Discord has no other way to let " +
                "an app set your presence.",
            isError = error != null,
        )
        DialogField(
            value = token,
            onValueChange = { token = it },
            placeholder = DesktopStrings["token", "Token"],
            enabled = !busy,
            isPassword = true,
            onSubmit = ::save,
            modifier = Modifier.focusRequester(focus),
        )
        DialogActions(
            confirm = if (busy) "Checking…" else "Save",
            confirmEnabled = !busy && token.isNotBlank(),
            busy = busy,
            onConfirm = ::save,
            onDismiss = onDismiss,
        )
    }
}


/**
 * One free-text value — an activity name, a button label.
 *
 * [message] is where the caller explains the field, including which `{...}`
 * variables it accepts, since that is the only place anyone would find out.
 */
@Composable
internal fun DesktopTextValueDialog(
    title: String,
    message: String,
    initial: String,
    placeholder: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 400, popup = true) {
        DialogHeading(title = title, message = message)
        DialogField(
            value = value,
            onValueChange = { value = it },
            placeholder = placeholder,
            onSubmit = { onSave(value.trim()) },
            modifier = Modifier.focusRequester(focus),
        )
        DialogActions(
            confirm = DesktopStrings["save", "Save"],
            confirmEnabled = true,
            busy = false,
            onConfirm = { onSave(value.trim()) },
            onDismiss = onDismiss,
        )
    }
}
