package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.URI

/**
 * Checks `/v1/health` (or the configured URL itself) for an artist-signature service
 * through the shared OkHttp client (so Proxy settings apply).
 */
internal object DesktopSignatureHealth {
    suspend fun check(rawUrl: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = signatureEndpoint(rawUrl)
            require(normalized.isNotBlank()) { "Enter a valid http:// or https:// URL" }
            val uri = URI.create(normalized)
            val base = "${uri.scheme}://${uri.authority}"
            val probeReq = Request.Builder().url("$base/v1/health").get().build()
            val status = Http.client.newCall(probeReq).execute().use { it.code }
            if (status in 200..299) {
                status
            } else {
                val fallbackReq = Request.Builder().url(normalized).get().build()
                Http.client.newCall(fallbackReq).execute().use { it.code }
            }
        }
    }
}

@Composable
internal fun DesktopSignatureApiDialog(onDismiss: () -> Unit) {
    val stored by DesktopSignatureSettings.url.collectAsState()
    var input by remember(stored) { mutableStateOf(stored) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    DesktopDialogFrame(onDismiss = onDismiss) {
        DesktopDialogHeading(DesktopStrings["artist_signatures_url", "Signature API URL"])
        Spacer(Modifier.height(12.dp))
        DesktopDialogField(
            value = input,
            onValueChange = {
                input = it
                status = null
            },
            placeholder = DesktopStrings["artist_signatures_url_hint", "https://signatures.example.com"],
            imeAction = ImeAction.Done,
            onSubmit = {
                val cleaned = signatureEndpoint(input)
                DesktopSignatureSettings.setUrl(cleaned)
                onDismiss()
            },
            modifier = Modifier.focusRequester(focusRequester),
        )
        Text(
            DesktopStrings[
                "artist_signatures_subtitle",
                "Shows a handwritten signature on artist pages when Apple Music has no title logo.",
            ],
            color = DesktopSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
        )
        status?.let { (message, ok) ->
            Text(
                message,
                color = if (ok) DesktopAccent else DesktopDestructive,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        DesktopDialogButtons(
            busy = testing,
            confirmLabel = DesktopStrings["save", "Save"],
            confirmEnabled = !testing,
            dismissLabel = DesktopStrings["cancel", "Cancel"],
            onConfirm = {
                val cleaned = signatureEndpoint(input)
                if (cleaned.isBlank()) {
                    DesktopSignatureSettings.setUrl("")
                    onDismiss()
                } else {
                    testing = true
                    status = null
                    scope.launch {
                        DesktopSignatureHealth.check(cleaned).fold(
                            onSuccess = { code ->
                                testing = false
                                if (code in 200..399) {
                                    DesktopSignatureSettings.setUrl(cleaned)
                                    onDismiss()
                                } else {
                                    status = "Server answered HTTP $code" to false
                                }
                            },
                            onFailure = { err ->
                                testing = false
                                status = (err.message ?: "Could not reach that URL") to false
                            },
                        )
                    }
                }
            },
            onDismiss = onDismiss,
        )
    }
}
