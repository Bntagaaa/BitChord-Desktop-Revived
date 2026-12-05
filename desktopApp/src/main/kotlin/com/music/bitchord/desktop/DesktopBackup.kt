package com.music.bitchord.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Local JSON backup & restore, wire-compatible with Android's `Backup.kt`.
 */
internal object DesktopBackup {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val compactJson = Json(json) { prettyPrint = false }

    fun suggestedName(): String =
        "bitchord-backup-${DateTimeFormatter.ofPattern("yyyy-MM-dd").format(
            Instant.now().atZone(ZoneId.systemDefault()),
        )}.json"

    suspend fun exportTo(target: Path): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            target.parent?.let { Files.createDirectories(it) }
            Files.newOutputStream(target).use { writeTo(it, pretty = true) }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun writeTo(out: OutputStream, pretty: Boolean): Int = withContext(Dispatchers.IO) {
        val buckets = DesktopListeningStats.exportAll()
        val file = BackupFile(
            versionName = System.getProperty("bitchord.version") ?: "desktop",
            exportedAt = Instant.now().toString(),
            settings = DesktopSettingsBackup.exportPrefs(),
            listening = buckets,
        )
        (if (pretty) json else compactJson).encodeToStream(BackupFile.serializer(), file, out)
        out.flush()
        buckets.size
    }

    suspend fun importFrom(source: Path): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            Files.newInputStream(source).use { readFrom(it) }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun readFrom(input: InputStream): Summary = withContext(Dispatchers.IO) {
        val file = runCatching { json.decodeFromStream(BackupFile.serializer(), input) }
            .getOrElse { error("That doesn't look like a BitChord backup") }
        require(file.app == APP_TAG) { "That backup is from another app" }
        require(file.version <= SCHEMA_VERSION) {
            "That backup was written by a newer version of BitChord"
        }

        DesktopListeningStats.importAll(file.listening)
        DesktopSettingsBackup.importPrefs(file.settings)
        Summary(
            months = file.listening.size,
            settings = file.settings.size,
            from = file.versionName,
            at = file.exportedAt,
        )
    }

    data class Summary(
        val months: Int,
        val settings: Int,
        val from: String,
        val at: String,
    )

    private const val APP_TAG = "bitchord"
    private const val SCHEMA_VERSION = 1

    @Serializable
    data class BackupFile(
        val app: String = APP_TAG,
        val version: Int = SCHEMA_VERSION,
        val versionName: String = "",
        val exportedAt: String = "",
        val settings: Map<String, DesktopSettingsBackup.PrefValue> = emptyMap(),
        val listening: List<StoredBucket> = emptyList(),
    )
}
