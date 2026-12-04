package com.music.bitchord.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

internal fun desktopAppDataDir(): Path {
    val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
    val base = when {
        "win" in os -> System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(Path::of)
            ?: Path.of(System.getProperty("user.home"), "AppData", "Local")
        "mac" in os -> Path.of(System.getProperty("user.home"), "Library", "Application Support")
        else -> System.getenv("XDG_DATA_HOME")?.takeIf(String::isNotBlank)?.let(Path::of)
            ?: Path.of(System.getProperty("user.home"), ".local", "share")
    }
    return base.resolve("bitchord").also { runCatching { Files.createDirectories(it) } }
}

/**
 * Other devices' Replay months downloaded from Google Drive.
 *
 * Kept separate from this device's own [DesktopListeningStats] so nothing is ever
 * folded into this device's partition or counted twice.
 */
internal object DesktopPeerListening {

    @Serializable
    data class PeerMeta(
        val deviceId: String,
        val name: String = "",
        val updatedAt: Long = 0L,
        /** Month -> Drive MD5 checksum of the downloaded bytes. */
        val months: MutableMap<String, String> = LinkedHashMap(),
    )

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun rootDir(): File = desktopAppDataDir().resolve("peer-listening").toFile()

    private fun deviceDir(deviceId: String): File = File(rootDir(), sanitize(deviceId))

    private fun metaFile(deviceId: String): File = File(deviceDir(deviceId), "meta.json")

    private fun monthFile(deviceId: String, month: String): File =
        File(deviceDir(deviceId), "${sanitize(month)}.json")

    fun peers(): List<PeerMeta> = synchronized(lock) {
        val root = rootDir()
        if (!root.isDirectory) return emptyList()
        root.listFiles()?.mapNotNull { dir ->
            if (!dir.isDirectory) return@mapNotNull null
            val meta = File(dir, "meta.json").takeIf { it.isFile } ?: return@mapNotNull null
            runCatching { json.decodeFromString(PeerMeta.serializer(), meta.readText()) }.getOrNull()
        }.orEmpty()
    }

    fun touch(deviceId: String, name: String, updatedAt: Long) = synchronized(lock) {
        val dir = deviceDir(deviceId).apply { mkdirs() }
        val file = metaFile(deviceId)
        val existing = if (file.isFile) {
            runCatching { json.decodeFromString(PeerMeta.serializer(), file.readText()) }.getOrNull()
        } else null
        val updated = (existing ?: PeerMeta(deviceId = deviceId)).copy(
            name = name,
            updatedAt = updatedAt,
        )
        writeAtomic(file, json.encodeToString(PeerMeta.serializer(), updated).toByteArray())
    }

    fun putMonth(
        deviceId: String,
        name: String,
        updatedAt: Long,
        month: String,
        bytes: ByteArray,
        md5: String,
    ) = synchronized(lock) {
        deviceDir(deviceId).mkdirs()
        writeAtomic(monthFile(deviceId, month), bytes)
        val file = metaFile(deviceId)
        val existing = if (file.isFile) {
            runCatching { json.decodeFromString(PeerMeta.serializer(), file.readText()) }.getOrNull()
        } else null
        val meta = (existing ?: PeerMeta(deviceId = deviceId)).copy(
            name = name,
            updatedAt = updatedAt,
        )
        meta.months[month] = md5
        writeAtomic(file, json.encodeToString(PeerMeta.serializer(), meta).toByteArray())
    }

    fun removeMonth(deviceId: String, month: String) = synchronized(lock) {
        monthFile(deviceId, month).delete()
        val file = metaFile(deviceId)
        if (!file.isFile) return@synchronized
        val meta = runCatching { json.decodeFromString(PeerMeta.serializer(), file.readText()) }.getOrNull()
            ?: return@synchronized
        meta.months.remove(month)
        writeAtomic(file, json.encodeToString(PeerMeta.serializer(), meta).toByteArray())
    }

    fun removeDevice(deviceId: String) = synchronized(lock) {
        deviceDir(deviceId).deleteRecursively()
    }

    fun clear() = synchronized(lock) {
        rootDir().deleteRecursively()
    }

    fun allBuckets(): List<StoredBucket> = synchronized(lock) {
        val root = rootDir()
        if (!root.isDirectory) return emptyList()
        val out = mutableListOf<StoredBucket>()
        root.listFiles()?.forEach { dir ->
            if (!dir.isDirectory) return@forEach
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".json") && file.name != "meta.json") {
                    runCatching { DesktopBucketMath.decode(file.readBytes()) }.getOrNull()?.let(out::add)
                }
            }
        }
        out
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun sanitize(value: String): String =
        value.replace(Regex("[^a-zA-Z0-9._-]"), "_")
}
