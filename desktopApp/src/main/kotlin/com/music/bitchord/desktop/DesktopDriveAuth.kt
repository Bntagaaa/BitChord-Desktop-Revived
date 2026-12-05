package com.music.bitchord.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.awt.Desktop
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.Locale
import java.util.prefs.Preferences

/**
 * Desktop OAuth 2.0 + PKCE loopback flow for Google Drive's hidden `appDataFolder`.
 */
internal object DesktopDriveAuth {

    private const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    private const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val REVOKE_URL = "https://oauth2.googleapis.com/revoke"
    private const val SECRET_SERVICE = "bitchord-drive"
    private const val PREF_REFRESH_FALLBACK = "drive_refresh_token_fallback"

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs: Preferences = Preferences.userRoot().node("com.music.bitchord.desktop/drive-auth")
    private val httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var cachedExpiresAtMs: Long = 0L

    @Volatile
    private var activeCallbackServer: ServerSocket? = null

    sealed interface Outcome {
        data class Granted(val accessToken: String) : Outcome
        data object NeedsConsent : Outcome
    }

    internal fun clientId(): String =
        System.getProperty("bitchord.drive.clientId")?.takeIf(String::isNotBlank)
            ?: System.getenv("BITCHORD_DRIVE_CLIENT_ID")?.takeIf(String::isNotBlank)
            ?: System.getenv("DRIVE_CLIENT_ID")?.takeIf(String::isNotBlank)
            ?: ""

    internal fun clientSecret(): String =
        System.getProperty("bitchord.drive.clientSecret")?.takeIf(String::isNotBlank)
            ?: System.getenv("BITCHORD_DRIVE_CLIENT_SECRET")?.takeIf(String::isNotBlank)
            ?: System.getenv("DRIVE_CLIENT_SECRET")?.takeIf(String::isNotBlank)
            ?: ""

    fun isConfigured(): Boolean = clientId().isNotBlank()

    suspend fun authorize(account: String?): Outcome = withContext(Dispatchers.IO) {
        if (!isConfigured()) error("Google Drive OAuth client ID is not configured in this build")
        val now = System.currentTimeMillis()
        val cached = cachedAccessToken
        if (cached != null && now < cachedExpiresAtMs - 60_000L) {
            return@withContext Outcome.Granted(cached)
        }
        val refresh = readRefreshToken(account) ?: return@withContext Outcome.NeedsConsent
        refreshAccessToken(refresh, account) ?: Outcome.NeedsConsent
    }

    suspend fun signInInteractive(
        accountHint: String? = null,
        onAuthUrl: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        val cid = clientId().takeIf(String::isNotBlank)
            ?: error("Google Drive OAuth client ID is not configured in this build")
        val verifier = randomUrlSafe(64)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII)),
        )
        val state = randomUrlSafe(24)
        val server = ServerSocket(0, 4, InetAddress.getLoopbackAddress()).apply {
            soTimeout = 180_000
        }
        activeCallbackServer = server
        val port = server.localPort
        val redirectUri = "http://127.0.0.1:$port/callback"

        try {
            val authUri = buildString {
                append(AUTH_URL)
                append("?client_id=").append(enc(cid))
                append("&redirect_uri=").append(enc(redirectUri))
                append("&response_type=code")
                append("&scope=").append(enc(SCOPE_APPDATA))
                append("&code_challenge=").append(enc(challenge))
                append("&code_challenge_method=S256")
                append("&state=").append(enc(state))
                append("&access_type=offline")
                append("&prompt=consent")
                if (!accountHint.isNullOrBlank()) {
                    append("&login_hint=").append(enc(accountHint))
                }
            }
            onAuthUrl(authUri)
            openBrowser(authUri)

            val code = waitForOAuthCallback(server, state)
            exchangeCode(cid, clientSecret(), code, verifier, redirectUri, accountHint)
        } finally {
            if (activeCallbackServer === server) activeCallbackServer = null
            runCatching { server.close() }
        }
    }

    fun cancelInteractiveSignIn() {
        runCatching { activeCallbackServer?.close() }
        activeCallbackServer = null
    }

    private fun waitForOAuthCallback(server: ServerSocket, expectedState: String): String {
        val deadline = System.currentTimeMillis() + 180_000L
        while (true) {
            val remaining = (deadline - System.currentTimeMillis()).toInt()
            if (remaining <= 0) error("Timed out waiting for Google sign-in in your browser")
            server.soTimeout = remaining
            val socket = runCatching { server.accept() }.getOrElse {
                error("Timed out waiting for Google sign-in in your browser")
            }
            socket.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine().orEmpty()
                val target = requestLine.split(' ').getOrNull(1).orEmpty()
                // Ignore browser favicon or preflight requests.
                if (!target.startsWith("/callback")) {
                    val body = "Not found"
                    val resp = "HTTP/1.1 404 Not Found\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                    s.getOutputStream().write(resp.toByteArray(StandardCharsets.UTF_8))
                    s.getOutputStream().flush()
                    return@use
                }
                val query = target.substringAfter('?', "")
                val params = parseQuery(query)
                val error = params["error"]
                val returnedState = params["state"]
                val code = params["code"]
                val html = when {
                    error != null ->
                        "<html><body><h3>Sign-in cancelled</h3><p>You can close this tab and return to BitChord.</p></body></html>"
                    returnedState != expectedState || code.isNullOrBlank() ->
                        "<html><body><h3>Sign-in failed</h3><p>Invalid response. Please try again in BitChord.</p></body></html>"
                    else ->
                        "<html><body><h3>Signed in to BitChord</h3><p>You can close this tab and return to BitChord.</p></body></html>"
                }
                val bodyBytes = html.toByteArray(StandardCharsets.UTF_8)
                val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
                s.getOutputStream().write(headers.toByteArray(StandardCharsets.UTF_8))
                s.getOutputStream().write(bodyBytes)
                s.getOutputStream().flush()

                if (error != null) error("Google sign-in cancelled ($error)")
                if (returnedState != expectedState || code.isNullOrBlank()) error("Invalid OAuth callback state")
                return code
            }
        }
    }

    fun clearCachedToken() {
        cachedAccessToken = null
        cachedExpiresAtMs = 0L
    }

    suspend fun revoke(account: String?) = withContext(Dispatchers.IO) {
        val refresh = readRefreshToken(account)
        val tokenToRevoke = refresh ?: cachedAccessToken
        if (!tokenToRevoke.isNullOrBlank()) {
            runCatching {
                val form = "token=${enc(tokenToRevoke)}"
                val req = HttpRequest.newBuilder(URI(REVOKE_URL))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build()
                httpClient.send(req, HttpResponse.BodyHandlers.discarding())
            }
        }
        clearCachedToken()
        clearRefreshToken(account)
    }

    internal fun saveRefreshTokenForAccount(account: String, refreshToken: String) {
        storeRefreshToken(account, refreshToken)
    }

    private fun exchangeCode(
        cid: String,
        secret: String,
        code: String,
        verifier: String,
        redirectUri: String,
        accountHint: String?,
    ): String {
        val form = buildString {
            append("client_id=").append(enc(cid))
            if (secret.isNotBlank()) append("&client_secret=").append(enc(secret))
            append("&code=").append(enc(code))
            append("&code_verifier=").append(enc(verifier))
            append("&redirect_uri=").append(enc(redirectUri))
            append("&grant_type=authorization_code")
        }
        val req = HttpRequest.newBuilder(URI(TOKEN_URL))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
        val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
        val obj = json.parseToJsonElement(resp.body()).jsonObject
        if (resp.statusCode() !in 200..299) {
            val msg = obj["error_description"]?.jsonPrimitive?.contentOrNull
                ?: obj["error"]?.jsonPrimitive?.contentOrNull
                ?: "OAuth token exchange failed (HTTP ${resp.statusCode()})"
            error(msg)
        }
        val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull
            ?: error("Google didn't return an access token")
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L
        val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull
        cachedAccessToken = accessToken
        cachedExpiresAtMs = System.currentTimeMillis() + expiresIn * 1000L
        if (!refreshToken.isNullOrBlank()) {
            storeRefreshToken(accountHint, refreshToken)
        }
        return accessToken
    }

    private fun refreshAccessToken(refreshToken: String, account: String?): Outcome? {
        val cid = clientId().takeIf(String::isNotBlank) ?: return null
        val secret = clientSecret()
        val form = buildString {
            append("client_id=").append(enc(cid))
            if (secret.isNotBlank()) append("&client_secret=").append(enc(secret))
            append("&refresh_token=").append(enc(refreshToken))
            append("&grant_type=refresh_token")
        }
        val req = HttpRequest.newBuilder(URI(TOKEN_URL))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
        val resp = runCatching { httpClient.send(req, HttpResponse.BodyHandlers.ofString()) }.getOrNull()
            ?: error("Couldn't reach Google to refresh sign-in")
        if (resp.statusCode() in 400..499) {
            val obj = runCatching { json.parseToJsonElement(resp.body()).jsonObject }.getOrNull()
            val err = obj?.get("error")?.jsonPrimitive?.contentOrNull
            if (err == "invalid_grant") {
                clearCachedToken()
                clearRefreshToken(account)
                return Outcome.NeedsConsent
            }
            error(obj?.get("error_description")?.jsonPrimitive?.contentOrNull ?: "Google refused token refresh")
        }
        if (resp.statusCode() !in 200..299) {
            error("Google token refresh failed (HTTP ${resp.statusCode()})")
        }
        val obj = json.parseToJsonElement(resp.body()).jsonObject
        val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return Outcome.NeedsConsent
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L
        cachedAccessToken = accessToken
        cachedExpiresAtMs = System.currentTimeMillis() + expiresIn * 1000L
        return Outcome.Granted(accessToken)
    }

    private fun secretAttrs(account: String?): Map<String, String> = mapOf(
        "service" to SECRET_SERVICE,
        "account" to (account ?: "default"),
    )

    private fun storeRefreshToken(account: String?, token: String) {
        val storedInKeyring = DesktopSecretStore.store(
            label = "BitChord Google Drive (${account ?: "default"})",
            attributes = secretAttrs(account),
            secret = token.toByteArray(StandardCharsets.UTF_8),
        )
        if (!storedInKeyring) {
            prefs.put(prefKey(account), token)
            runCatching { prefs.flush() }
        } else {
            prefs.remove(prefKey(account))
            runCatching { prefs.flush() }
        }
    }

    private fun readRefreshToken(account: String?): String? {
        val fromKeyring = DesktopSecretStore.lookup(secretAttrs(account))
            ?.toString(StandardCharsets.UTF_8)
            ?.takeIf(String::isNotBlank)
        if (fromKeyring != null) return fromKeyring
        if (account != null) {
            val fromDefault = DesktopSecretStore.lookup(secretAttrs(null))
                ?.toString(StandardCharsets.UTF_8)
                ?.takeIf(String::isNotBlank)
            if (fromDefault != null) return fromDefault
        }
        return prefs.get(prefKey(account), null)?.takeIf(String::isNotBlank)
            ?: if (account != null) prefs.get(prefKey(null), null)?.takeIf(String::isNotBlank) else null
    }

    private fun clearRefreshToken(account: String?) {
        DesktopSecretStore.remove(secretAttrs(account))
        DesktopSecretStore.remove(secretAttrs(null))
        prefs.remove(prefKey(account))
        prefs.remove(prefKey(null))
        runCatching { prefs.flush() }
    }

    private fun prefKey(account: String?): String =
        "${PREF_REFRESH_FALLBACK}_${account ?: "default"}"

    private fun openBrowser(url: String) {
        val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        if ("linux" in os) {
            val launched = listOf(listOf("xdg-open", url), listOf("gio", "open", url)).any { cmd ->
                runCatching {
                    val pb = ProcessBuilder(cmd)
                    val env = pb.environment()
                    listOf(
                        "APPIMAGE",
                        "APPDIR",
                        "OWD",
                        "ARGV0",
                        "LD_LIBRARY_PATH",
                        "LD_PRELOAD",
                        "LD_AUDIT",
                        "QT_PLUGIN_PATH",
                        "GIO_MODULE_DIR",
                    ).forEach(env::remove)
                    pb.redirectInput(ProcessBuilder.Redirect.DISCARD)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                    true
                }.getOrDefault(false)
            }
            if (launched) return
        }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            if (runCatching { Desktop.getDesktop().browse(URI(url)) }.isSuccess) return
        }
        val cmd = when {
            "mac" in os -> listOf("open", url)
            "win" in os -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
            else -> listOf("xdg-open", url)
        }
        ProcessBuilder(cmd).start()
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun parseQuery(raw: String): Map<String, String> =
        raw.split('&')
            .filter(String::isNotBlank)
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8)
                val v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)
                k to v
            }.toMap()

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
}
