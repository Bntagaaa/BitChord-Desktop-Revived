package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.webdav.WebDavAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * WebDAV music library client, upload-copy helper, and encrypted config storage for Desktop.
 * Reuses [WebDavAuth] from `:shared` so streaming requests inherit Basic auth automatically.
 */
internal object DesktopWebDavRepository {
    private val persistence = DesktopPersistence()
    private const val KEY_URL = "webdav_url"
    private const val KEY_USERNAME = "webdav_username"
    private const val KEY_PASS_FALLBACK = "webdav_password_fallback"
    private val SECRET_ATTRS = mapOf("application" to "bitchord", "credential" to "webdav_password")

    private val AUDIO_EXTS = setOf("mp3", "m4a", "flac", "alac", "ogg", "opus", "aac", "wav", "wma", "aif", "aiff", "webm")
    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")
    private val COVER_NAMES = listOf("cover", "folder", "front", "album", "artwork")

    data class Config(
        val url: String = "",
        val username: String = "",
        val password: String = "",
    ) {
        val isConfigured: Boolean get() = url.trim().isNotEmpty()
    }

    private val _config = MutableStateFlow(load())
    val config: StateFlow<Config> = _config.asStateFlow()

    init {
        publishAuth(_config.value)
    }

    private fun load(): Config {
        val password = DesktopSecretStore.lookup(SECRET_ATTRS)?.toString(Charsets.UTF_8)
            ?: persistence.string(KEY_PASS_FALLBACK, "")
        return Config(
            url = persistence.string(KEY_URL, ""),
            username = persistence.string(KEY_USERNAME, ""),
            password = password,
        )
    }

    private fun publishAuth(cfg: Config) {
        val host = runCatching { URI.create(cfg.url.trim()).host }.getOrNull()
        val header = if (cfg.username.isNotBlank() || cfg.password.isNotBlank()) {
            Credentials.basic(cfg.username, cfg.password)
        } else {
            null
        }
        WebDavAuth.update(host, header)
    }

    fun save(updated: Config) {
        val clean = updated.copy(url = updated.url.trim().trimEnd('/'), username = updated.username.trim())
        persistence.saveString(KEY_URL, clean.url)
        persistence.saveString(KEY_USERNAME, clean.username)
        if (clean.password.isEmpty()) {
            DesktopSecretStore.remove(SECRET_ATTRS)
            persistence.saveString(KEY_PASS_FALLBACK, "")
        } else {
            val stored = DesktopSecretStore.store(
                label = "BitChord — WebDAV password",
                attributes = SECRET_ATTRS,
                secret = clean.password.toByteArray(Charsets.UTF_8),
            )
            persistence.saveString(KEY_PASS_FALLBACK, if (stored) "" else clean.password)
        }
        _config.value = clean
        publishAuth(clean)
    }

    suspend fun testConnection(cfg: Config): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val base = cfg.url.trim().trimEnd('/')
            require(base.isNotEmpty()) { "Enter a WebDAV URL" }
            require(DesktopSourceSecurity.cleartextPermitted(base)) {
                "Use https:// for remote servers (plain http:// is only allowed on localhost/LAN)."
            }
            val req = Request.Builder()
                .url(base)
                .method("PROPFIND", "".toRequestBody("text/xml".toMediaType()))
                .header("Depth", "0")
                .apply {
                    if (cfg.username.isNotBlank() || cfg.password.isNotBlank()) {
                        header("Authorization", Credentials.basic(cfg.username, cfg.password))
                    }
                }
                .build()
            Http.transportClient.newCall(req).execute().use { resp ->
                check(resp.code in 200..299 || resp.code == 207) { "WebDAV answered HTTP ${resp.code}" }
                resp.code
            }
        }
    }

    /** Copies a local audio file to the configured WebDAV server via HTTP PUT. */
    suspend fun uploadFile(localFile: File, remoteRelativePath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = _config.value
                require(cfg.isConfigured) { "WebDAV server is not configured" }
                require(localFile.isFile) { "File not found: ${localFile.name}" }
                val encoded = remoteRelativePath.trim('/').split('/')
                    .joinToString("/") { URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20") }
                val target = "${cfg.url}/$encoded"
                val req = Request.Builder()
                    .url(target)
                    .put(localFile.asRequestBody(mimeForExtension(ext(localFile.name)).toMediaType()))
                    .apply {
                        if (cfg.username.isNotBlank() || cfg.password.isNotBlank()) {
                            header("Authorization", Credentials.basic(cfg.username, cfg.password))
                        }
                    }
                    .build()
                Http.transportClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Upload failed with HTTP ${resp.code}" }
                }
            }
        }

    suspend fun listSongs(): Result<List<Song>> = withContext(Dispatchers.IO) {
        runCatching {
            val cfg = _config.value
            if (!cfg.isConfigured) return@runCatching emptyList()
            val req = Request.Builder()
                .url("${cfg.url}/")
                .method("PROPFIND", "".toRequestBody("text/xml".toMediaType()))
                .header("Depth", "infinity")
                .apply {
                    if (cfg.username.isNotBlank() || cfg.password.isNotBlank()) {
                        header("Authorization", Credentials.basic(cfg.username, cfg.password))
                    }
                }
                .build()
            val xml = Http.transportClient.newCall(req).execute().use { resp ->
                check(resp.code in 200..299 || resp.code == 207) { "WebDAV listing failed: HTTP ${resp.code}" }
                DesktopSourceSecurity.readBounded(resp.body?.byteStream() ?: return@use ByteArray(0))
            }
            if (xml.isEmpty()) return@runCatching emptyList()
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(xml.inputStream())
            val hrefs = doc.getElementsByTagNameNS("*", "href")
            val baseUri = URI.create(cfg.url)
            val origin = "${baseUri.scheme}://${baseUri.authority}"
            val all = (0 until hrefs.length).mapNotNull { i ->
                hrefs.item(i)?.textContent?.trim()?.takeIf { it.isNotEmpty() && !it.endsWith("/") }
            }
            val fullUrls = all.map { if (it.startsWith("http")) it else "$origin$it" }
            val imagesByDir = fullUrls.filter { ext(it) in IMAGE_EXTS }.groupBy { it.substringBeforeLast('/') }
            fullUrls.filter { ext(it) in AUDIO_EXTS }.map { url ->
                val decoded = URLDecoder.decode(url.substringAfterLast('/'), "UTF-8").substringBeforeLast('.')
                val parts = if (" - " in decoded) decoded.split(" - ", limit = 2) else null
                val dir = url.substringBeforeLast('/')
                val album = runCatching { URLDecoder.decode(dir.substringAfterLast('/'), "UTF-8") }.getOrNull()
                val cover = imagesByDir[dir].orEmpty().firstOrNull { img ->
                    val stem = img.substringAfterLast('/').substringBeforeLast('.').lowercase(Locale.ROOT)
                    stem in COVER_NAMES
                } ?: imagesByDir[dir].orEmpty().firstOrNull()
                Song(
                    videoId = "webdav:$url",
                    title = parts?.get(1)?.trim().orEmpty().ifBlank { decoded },
                    artist = parts?.get(0)?.trim().orEmpty().ifBlank { "WebDAV" },
                    albumName = album,
                    thumbnailUrl = cover,
                    localUri = url,
                    sourceQuality = ext(url).uppercase(Locale.ROOT).takeIf { it in setOf("FLAC", "ALAC", "WAV") },
                )
            }
        }
    }

    private fun ext(url: String): String = url.substringAfterLast('.', "").substringBefore('?').lowercase(Locale.ROOT)

    private fun mimeForExtension(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "webm" -> "audio/webm"
        "wma" -> "audio/x-ms-wma"
        "aif", "aiff" -> "audio/aiff"
        "mp3" -> "audio/mpeg"
        "m4a", "alac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "aac" -> "audio/aac"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }
}
