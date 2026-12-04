package com.music.bitchord.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class DesktopDeviceIdentity(
    val installId: String,
    val deviceId: String? = null,
    val deviceName: String = "",
    val adoptedManifestAt: String? = null,
)

@Serializable
internal data class DesktopDeviceManifest(
    val schema: Int = SCHEMA,
    val deviceId: String,
    val name: String = "",
    val ownerInstall: String = "",
    val updatedAt: Long = 0L,
    val versionName: String = "",
    val months: Map<String, String> = emptyMap(),
    val settings: Map<String, DesktopSettingsBackup.PrefValue> = emptyMap(),
) {
    companion object {
        const val SCHEMA = 1
    }
}

internal data class DesktopRemoteDevice(
    val deviceId: String,
    val name: String,
    val updatedAt: Long,
    val months: Int,
    val sizeBytes: Long,
    val manifest: DesktopDeviceManifest,
)

/**
 * Pure sync diff planner, ported from Android's `SyncPlanner`.
 */
internal object DesktopSyncPlanner {

    data class Push(val upload: List<String>, val delete: List<String>)

    fun push(local: Map<String, String>, synced: Map<String, String>, remote: Set<String>): Push = Push(
        upload = local.filter { (month, hash) -> synced[month] != hash || month !in remote }.keys.sorted(),
        delete = (remote - local.keys).sorted(),
    )

    data class Pull(val download: List<String>, val drop: List<String>)

    fun pull(listed: Set<String>, remoteMd5: Map<String, String?>, held: Map<String, String>): Pull {
        val available = listed.filter { it in remoteMd5 }.toSet()
        return Pull(
            download = available.filter { held[it] == null || held[it] != remoteMd5[it] }.sorted(),
            drop = (held.keys - available).sorted(),
        )
    }

    fun supersededBy(
        identity: DesktopDeviceIdentity,
        manifest: DesktopDeviceManifest?,
        manifestAt: String?,
    ): Boolean =
        manifest != null &&
            manifest.ownerInstall.isNotEmpty() &&
            manifest.ownerInstall != identity.installId &&
            manifestAt != identity.adoptedManifestAt
}

/**
 * Multi-device Replay & settings sync through Google Drive `appDataFolder`,
 * wire-compatible with Android's `ReplaySync`.
 */
internal object DesktopReplaySync {

    private const val KIND = "kind"
    private const val KIND_DEVICE = "device"
    private const val KIND_REPLAY = "replay"
    private const val DEVICE_ID = "deviceId"
    private const val MONTH = "month"
    private const val SYNCED_DIR = "listening-synced"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    sealed interface Step {
        data object Preparing : Step
        data class Uploading(val done: Int, val total: Int) : Step
        data class Downloading(val device: String, val done: Int, val total: Int) : Step
        data object Restoring : Step
    }

    data class Report(
        val identity: DesktopDeviceIdentity,
        val uploaded: Int,
        val downloaded: Int,
        val devices: List<DesktopRemoteDevice>,
        val forkedTo: String? = null,
    )

    private class Listing(files: List<DesktopDriveApi.DriveFile>) {
        val manifests: Map<String, DesktopDriveApi.DriveFile> = files
            .filter { it.properties[KIND] == KIND_DEVICE }
            .mapNotNull { file -> file.properties[DEVICE_ID]?.let { it to file } }
            .toMap()

        val months: Map<String, Map<String, DesktopDriveApi.DriveFile>> = files
            .filter { it.properties[KIND] == KIND_REPLAY }
            .groupBy { it.properties[DEVICE_ID].orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .mapValues { (_, list) -> list.mapNotNull { f -> f.properties[MONTH]?.let { it to f } }.toMap() }
    }

    private suspend fun readManifest(token: String, file: DesktopDriveApi.DriveFile): DesktopDeviceManifest =
        json.decodeFromString(
            DesktopDeviceManifest.serializer(),
            gunzip(DesktopDriveApi.download(token, file.id)).decodeToString(),
        )

    suspend fun devices(token: String): List<DesktopRemoteDevice> {
        val listing = Listing(DesktopDriveApi.listAll(token))
        return devicesOf(token, listing)
    }

    private suspend fun devicesOf(token: String, listing: Listing): List<DesktopRemoteDevice> =
        listing.manifests.mapNotNull { (id, file) ->
            val manifest = runCatching { readManifest(token, file) }.getOrNull() ?: return@mapNotNull null
            val files = listing.months[id].orEmpty()
            DesktopRemoteDevice(
                deviceId = id,
                name = manifest.name,
                updatedAt = manifest.updatedAt,
                months = manifest.months.keys.count { it in files },
                sizeBytes = files.values.sumOf { it.sizeBytes } + file.sizeBytes,
                manifest = manifest,
            )
        }.sortedByDescending { it.updatedAt }

    suspend fun sync(
        token: String,
        identity: DesktopDeviceIdentity,
        push: Boolean,
        onStep: (Step) -> Unit,
    ): Report = withContext(Dispatchers.IO) {
        onStep(Step.Preparing)
        var me = identity
        val deviceId = me.deviceId ?: error("Choose this device first")
        var listing = Listing(DesktopDriveApi.listAll(token))
        var forkedTo: String? = null

        val ownManifestFile = listing.manifests[deviceId]
        val ownManifest = ownManifestFile?.let { runCatching { readManifest(token, it) }.getOrNull() }
        if (DesktopSyncPlanner.supersededBy(me, ownManifest, ownManifestFile?.modifiedAt)) {
            val unsynced = DesktopListeningStats.exportAll().mapNotNull { month ->
                val before = synced(month.month)
                val left = if (before != null) DesktopBucketMath.minus(month, before) else month
                left.takeUnless(DesktopBucketMath::isEmpty)
            }
            DesktopListeningStats.importAll(unsynced)
            clearSynced()
            val name = "${me.deviceName.ifBlank { DesktopDriveBackup.deviceName() }} (2)"
            me = me.copy(deviceId = UUID.randomUUID().toString(), deviceName = name, adoptedManifestAt = null)
            forkedTo = name
        }
        val myId = me.deviceId!!

        var uploaded = 0
        if (push) {
            val own = DesktopListeningStats.exportAll()
            val bytes = own.associate { it.month to DesktopBucketMath.canonicalBytes(it) }
            val hashes = bytes.mapValues { DesktopBucketMath.hash(it.value) }
            val remoteOwn = listing.months[myId].orEmpty()
            val plan = DesktopSyncPlanner.push(
                local = hashes,
                synced = hashes.keys.mapNotNull { m -> syncedHash(m)?.let { m to it } }.toMap(),
                remote = remoteOwn.keys,
            )
            plan.upload.forEachIndexed { index, month ->
                onStep(Step.Uploading(index, plan.upload.size))
                DesktopDriveApi.put(
                    token = token,
                    name = "replay-$myId-$month.json.gz",
                    bytes = gzip(bytes.getValue(month)),
                    properties = mapOf(KIND to KIND_REPLAY, DEVICE_ID to myId, MONTH to month),
                    existingId = remoteOwn[month]?.id,
                )
                writeSynced(month, bytes.getValue(month))
                uploaded++
            }
            plan.delete.forEach { month ->
                remoteOwn[month]?.let { DesktopDriveApi.delete(token, it.id) }
                File(syncedDir(), "$month.json").delete()
            }
            onStep(Step.Uploading(plan.upload.size, plan.upload.size))
            val manifest = DesktopDeviceManifest(
                deviceId = myId,
                name = me.deviceName,
                ownerInstall = me.installId,
                updatedAt = System.currentTimeMillis(),
                versionName = System.getProperty("bitchord.version") ?: "desktop",
                months = hashes,
                settings = DesktopSettingsBackup.exportPrefs(),
            )
            val written = DesktopDriveApi.put(
                token = token,
                name = "device-$myId.json.gz",
                bytes = gzip(json.encodeToString(DesktopDeviceManifest.serializer(), manifest).toByteArray()),
                properties = mapOf(KIND to KIND_DEVICE, DEVICE_ID to myId),
                existingId = listing.manifests[myId]?.id,
            )
            me = me.copy(adoptedManifestAt = written.modifiedAt)
            listing = Listing(DesktopDriveApi.listAll(token))
        }

        val devices = devicesOf(token, listing)
        val downloaded = pull(token, listing, devices, myId, onStep)
        Report(identity = me, uploaded = uploaded, downloaded = downloaded, devices = devices, forkedTo = forkedTo)
    }

    private suspend fun pull(
        token: String,
        listing: Listing,
        devices: List<DesktopRemoteDevice>,
        myId: String,
        onStep: (Step) -> Unit,
    ): Int {
        var downloaded = 0
        var changed = false
        val held = DesktopPeerListening.peers().associateBy { it.deviceId }
        held.keys.filter { id -> id == myId || devices.none { it.deviceId == id } }.forEach {
            DesktopPeerListening.removeDevice(it)
            changed = true
        }
        devices.filter { it.deviceId != myId }.forEach { device ->
            val files = listing.months[device.deviceId].orEmpty()
            val plan = DesktopSyncPlanner.pull(
                listed = device.manifest.months.keys,
                remoteMd5 = files.mapValues { it.value.md5 },
                held = held[device.deviceId]?.months.orEmpty(),
            )
            DesktopPeerListening.touch(device.deviceId, device.name, device.updatedAt)
            plan.download.forEachIndexed { index, month ->
                onStep(Step.Downloading(device.name, index, plan.download.size))
                val file = files.getValue(month)
                val bytes = gunzip(DesktopDriveApi.download(token, file.id, file.sizeBytes))
                if (runCatching { DesktopBucketMath.decode(bytes) }.isSuccess) {
                    DesktopPeerListening.putMonth(
                        device.deviceId,
                        device.name,
                        device.updatedAt,
                        month,
                        bytes,
                        file.md5.orEmpty(),
                    )
                    downloaded++
                    changed = true
                }
            }
            plan.drop.forEach {
                DesktopPeerListening.removeMonth(device.deviceId, it)
                changed = true
            }
        }
        if (changed) DesktopListeningStats.peersChanged()
        return downloaded
    }

    suspend fun restoreAs(
        token: String,
        identity: DesktopDeviceIdentity,
        device: DesktopRemoteDevice,
        keepLocal: Boolean,
        onStep: (Step) -> Unit,
    ): Pair<DesktopDeviceIdentity, DesktopBackup.Summary> = withContext(Dispatchers.IO) {
        val listing = Listing(DesktopDriveApi.listAll(token))
        val manifestFile = listing.manifests[device.deviceId] ?: error("That device is no longer in Google Drive")
        val manifest = readManifest(token, manifestFile)
        val files = listing.months[device.deviceId].orEmpty()
        val months = manifest.months.keys.filter { it in files }.sorted()

        val remote = months.mapIndexed { index, month ->
            onStep(Step.Downloading(manifest.name, index, months.size))
            val bytes = gunzip(DesktopDriveApi.download(token, files.getValue(month).id))
            month to DesktopBucketMath.decode(bytes)
        }.toMap()
        onStep(Step.Restoring)

        val local = if (keepLocal) DesktopListeningStats.exportAll().associateBy { it.month } else emptyMap()
        val combined: List<StoredBucket> = (remote.keys + local.keys).sorted().map { month ->
            val a = remote[month]
            val b = local[month]
            when {
                a != null && b != null -> DesktopBucketMath.plus(a, DesktopBucketMath.minus(b, a))
                else -> a ?: b!!
            }
        }
        DesktopListeningStats.importAll(combined)
        DesktopSettingsBackup.importPrefs(manifest.settings)

        clearSynced()
        remote.forEach { (month, bucket) -> writeSynced(month, DesktopBucketMath.canonicalBytes(bucket)) }
        DesktopPeerListening.removeDevice(device.deviceId)
        DesktopListeningStats.peersChanged()

        val adopted = identity.copy(
            deviceId = device.deviceId,
            deviceName = manifest.name,
            adoptedManifestAt = manifestFile.modifiedAt,
        )
        adopted to DesktopBackup.Summary(
            months = combined.size,
            settings = manifest.settings.size,
            from = manifest.versionName,
            at = manifest.updatedAt.toString(),
        )
    }

    suspend fun remove(token: String, device: DesktopRemoteDevice) {
        val listing = Listing(DesktopDriveApi.listAll(token))
        listing.months[device.deviceId].orEmpty().values.forEach { DesktopDriveApi.delete(token, it.id) }
        listing.manifests[device.deviceId]?.let { DesktopDriveApi.delete(token, it.id) }
        DesktopPeerListening.removeDevice(device.deviceId)
        DesktopListeningStats.peersChanged()
    }

    fun clearSynced() {
        syncedDir().deleteRecursively()
    }

    fun hasSynced(): Boolean = syncedDir().listFiles()?.isNotEmpty() == true

    private fun syncedDir(): File = desktopAppDataDir().resolve(SYNCED_DIR).toFile()

    private fun synced(month: String): StoredBucket? =
        File(syncedDir(), "$month.json").takeIf { it.exists() }
            ?.let { runCatching { DesktopBucketMath.decode(it.readBytes()) }.getOrNull() }

    private fun syncedHash(month: String): String? =
        File(syncedDir(), "$month.json").takeIf { it.exists() }
            ?.let { DesktopBucketMath.hash(it.readBytes()) }

    private fun writeSynced(month: String, bytes: ByteArray) {
        val dir = syncedDir().apply { mkdirs() }
        val temporary = File(dir, "$month.json.tmp")
        temporary.writeBytes(bytes)
        val file = File(dir, "$month.json")
        if (!temporary.renameTo(file)) {
            file.delete()
            temporary.renameTo(file)
        }
    }

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(bytes.inputStream()).use { it.readBytes() }
}
