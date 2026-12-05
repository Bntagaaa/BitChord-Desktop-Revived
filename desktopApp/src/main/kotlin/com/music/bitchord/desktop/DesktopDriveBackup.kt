package com.music.bitchord.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

internal enum class DesktopBackupFrequency(val days: Long, val label: String) {
    OFF(0, "Off"),
    DAILY(1, "Daily"),
    WEEKLY(7, "Weekly"),
    MONTHLY(30, "Monthly"),
}

/**
 * Coordinates Google Drive backup & multi-device Replay sync on Desktop.
 *
 * Uses its own [Preferences] node (`com.music.bitchord.desktop/drive-backup`) so
 * importing settings or restoring as another device never disconnects Drive or
 * changes this device's identity.
 */
internal object DesktopDriveBackup {

    data class Settings(
        val account: String? = null,
        val accountName: String? = null,
        val frequency: DesktopBackupFrequency = DesktopBackupFrequency.DAILY,
        val lastSyncAt: Long = 0L,
        val lastError: String? = null,
        val needsSignIn: Boolean = false,
        val sessionOnly: Boolean = false,
        val identity: DesktopDeviceIdentity = DesktopDeviceIdentity(installId = ""),
        val forkedTo: String? = null,
    ) {
        val needsDevice: Boolean get() = account != null && identity.deviceId == null
    }

    sealed interface Progress {
        data object Idle : Progress
        data class Running(val step: DesktopReplaySync.Step) : Progress
    }

    sealed interface Devices {
        data object Unknown : Devices
        data object Checking : Devices
        data class Loaded(val list: List<DesktopRemoteDevice>) : Devices
        data class Failed(val message: String) : Devices
    }

    sealed interface Result {
        data class Synced(val uploaded: Int, val downloaded: Int) : Result
        data class Restored(val summary: DesktopBackup.Summary, val device: String) : Result
        data class Failed(val message: String, val restoring: Boolean) : Result
    }

    class NeedsSignIn : Exception("Sign in to Google Drive again to continue")

    private const val PREFS_NODE = "com.music.bitchord.desktop/drive-backup"
    private const val KEY_ACCOUNT = "account"
    private const val KEY_ACCOUNT_NAME = "account_name"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_LAST_SYNC = "last_sync_at"
    private const val KEY_LAST_PULL = "last_pull_at"
    private const val KEY_LAST_ERROR = "last_error"
    private const val KEY_NEEDS_SIGN_IN = "needs_sign_in"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_ADOPTED_AT = "adopted_manifest_at"
    private const val KEY_FORKED_TO = "forked_to"

    private val CATCH_UP_MILLIS = TimeUnit.HOURS.toMillis(12)
    private val SCHEDULER_TICK_MILLIS = TimeUnit.HOURS.toMillis(1)

    private val prefs: Preferences = Preferences.userRoot().node(PREFS_NODE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = Mutex()

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _progress = MutableStateFlow<Progress>(Progress.Idle)
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    private val _devices = MutableStateFlow<Devices>(Devices.Unknown)
    val devices: StateFlow<Devices> = _devices.asStateFlow()

    private val _result = MutableStateFlow<Result?>(null)
    val result: StateFlow<Result?> = _result.asStateFlow()

    private val _signingIn = MutableStateFlow(false)
    val signingIn: StateFlow<Boolean> = _signingIn.asStateFlow()

    private val _authUrl = MutableStateFlow<String?>(null)
    val authUrl: StateFlow<String?> = _authUrl.asStateFlow()

    private var signInJob: Job? = null
    private var disconnectJob: Job? = null

    private var initialized = false

    fun init() {
        if (initialized) return
        initialized = true
        if (_settings.value.identity.installId.isEmpty()) {
            save { it.copy(identity = it.identity.copy(installId = UUID.randomUUID().toString())) }
        }
        scope.launch {
            DesktopDriveAuth.prepareStorage()
            // A memory-only session (or removed legacy token) cannot survive restart.
            val account = _settings.value.account
            if (account != null && !DesktopDriveAuth.hasRefreshToken(account)) {
                save { if (it.account == account) it.copy(needsSignIn = true) else it }
            }
            // Catch-up pull on launch if stale.
            val s = _settings.value
            if (s.account != null && !s.needsDevice && !s.needsSignIn && DesktopDriveAuth.isConfigured()) {
                val lastPull = prefs.getLong(KEY_LAST_PULL, 0L)
                if (System.currentTimeMillis() - lastPull >= CATCH_UP_MILLIS) {
                    runSync(push = false)
                }
            }
            // Periodic scheduler loop.
            while (isActive) {
                delay(SCHEDULER_TICK_MILLIS)
                if (scheduledRunDue() && DesktopDriveAuth.isConfigured()) {
                    runSync(push = true)
                }
            }
        }
    }

    fun setFrequency(frequency: DesktopBackupFrequency) = save { it.copy(frequency = frequency) }

    fun rename(name: String) {
        val trimmed = name.trim().take(60)
        if (trimmed.isEmpty()) return
        save { it.copy(identity = it.identity.copy(deviceName = trimmed)) }
    }

    fun clearResult() {
        _result.value = null
    }

    fun dismissForkNotice() = save { it.copy(forkedTo = null) }

    fun signIn() {
        if (_signingIn.value) return
        signInJob = scope.launch {
            _signingIn.value = true
            _authUrl.value = null
            try {
                disconnectJob?.join()
                val hint = _settings.value.account
                val token = when (val existing = DesktopDriveAuth.authorize(hint)) {
                    is DesktopDriveAuth.Outcome.Granted -> existing.accessToken
                    is DesktopDriveAuth.Outcome.NeedsConsent -> DesktopDriveAuth.signInInteractive(hint) { url ->
                        _authUrl.value = url
                    }
                }
                signedIn(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _result.value = Result.Failed(e.message ?: e.javaClass.simpleName, restoring = false)
            } finally {
                _authUrl.value = null
                _signingIn.value = false
            }
        }
    }

    fun cancelSignIn() {
        DesktopDriveAuth.cancelInteractiveSignIn()
        signInJob?.cancel()
        signInJob = null
        _authUrl.value = null
        _signingIn.value = false
    }

    private suspend fun signedIn(token: String) {
        val profile = DesktopDriveApi.profile(token)
        val email = profile.email ?: error("Couldn't tell which Google account that was")
        save {
            it.copy(
                account = email,
                accountName = profile.name,
                needsSignIn = false,
                sessionOnly = DesktopDriveAuth.isSessionOnly(email),
                lastError = if (it.needsSignIn) null else it.lastError,
            )
        }
        refreshDevices()
        val found = (_devices.value as? Devices.Loaded)?.list.orEmpty()
        if (_settings.value.needsDevice && found.isEmpty()) chooseNewDevice()
    }

    fun disconnect() {
        val account = _settings.value.account ?: return
        cancelSignIn()
        save {
            Settings(
                frequency = it.frequency,
                identity = it.identity,
            )
        }
        _devices.value = Devices.Unknown
        DesktopPeerListening.clear()
        DesktopListeningStats.peersChanged()
        disconnectJob = scope.launch { DesktopDriveAuth.revoke(account) }
    }

    suspend fun refreshDevices() {
        if (_settings.value.account == null) {
            _devices.value = Devices.Unknown
            return
        }
        _devices.value = Devices.Checking
        _devices.value = try {
            Devices.Loaded(withToken { DesktopReplaySync.devices(it) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Devices.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    fun refreshDevicesAsync() {
        scope.launch { refreshDevices() }
    }

    fun chooseNewDevice() {
        if (_settings.value.identity.deviceId != null) return
        save {
            it.copy(
                identity = it.identity.copy(
                    deviceId = UUID.randomUUID().toString(),
                    deviceName = it.identity.deviceName.ifBlank { deviceName() },
                    adoptedManifestAt = null,
                ),
            )
        }
        syncNow()
    }

    fun restoreAs(device: DesktopRemoteDevice) {
        scope.launch {
            if (!running.tryLock()) return@launch
            var restored = false
            try {
                val keepLocal = _settings.value.identity.deviceId == null || !DesktopReplaySync.hasSynced()
                val (identity, summary) = withToken { token ->
                    DesktopReplaySync.restoreAs(token, _settings.value.identity, device, keepLocal) { step ->
                        _progress.value = Progress.Running(step)
                    }
                }
                save { it.copy(identity = identity, forkedTo = null) }
                _result.value = Result.Restored(summary, device.name)
                restored = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: NeedsSignIn) {
                // Marked on settings; screen asks again.
            } catch (e: Exception) {
                _result.value = Result.Failed(e.message ?: e.javaClass.simpleName, restoring = true)
            } finally {
                _progress.value = Progress.Idle
                running.unlock()
            }
            if (restored) runSync(push = true)
        }
    }

    fun remove(device: DesktopRemoteDevice) {
        val mine = device.deviceId == _settings.value.identity.deviceId
        scope.launch {
            if (!running.tryLock()) return@launch
            try {
                withToken { DesktopReplaySync.remove(it, device) }
                if (mine) {
                    DesktopReplaySync.clearSynced()
                    save {
                        it.copy(
                            frequency = DesktopBackupFrequency.OFF,
                            lastSyncAt = 0L,
                            lastError = null,
                            identity = it.identity.copy(adoptedManifestAt = null),
                        )
                    }
                }
                refreshDevices()
            } catch (e: CancellationException) {
                throw e
            } catch (_: NeedsSignIn) {
                // Screen asks.
            } catch (e: Exception) {
                _result.value = Result.Failed(e.message ?: e.javaClass.simpleName, restoring = false)
            } finally {
                running.unlock()
            }
        }
    }

    fun syncNow() {
        scope.launch {
            _result.value = when (val outcome = runSync(push = true)) {
                is RunOutcome.Done -> Result.Synced(outcome.uploaded, outcome.downloaded)
                is RunOutcome.Failed -> Result.Failed(outcome.message, restoring = false)
                RunOutcome.Busy, RunOutcome.NeedsSignIn, RunOutcome.NotReady -> null
            }
        }
    }

    internal sealed interface RunOutcome {
        data class Done(val uploaded: Int, val downloaded: Int) : RunOutcome
        data class Failed(val message: String, val retryable: Boolean) : RunOutcome
        data object NeedsSignIn : RunOutcome
        data object NotReady : RunOutcome
        data object Busy : RunOutcome
    }

    internal suspend fun runSync(push: Boolean): RunOutcome {
        val s = _settings.value
        if (s.account == null) return RunOutcome.NeedsSignIn
        if (s.needsDevice) return RunOutcome.NotReady
        if (!running.tryLock()) return RunOutcome.Busy
        return try {
            val report = withToken { token ->
                DesktopReplaySync.sync(token, _settings.value.identity, push) { step ->
                    _progress.value = Progress.Running(step)
                }
            }
            val now = System.currentTimeMillis()
            prefs.putLong(KEY_LAST_PULL, now)
            runCatching { prefs.flush() }
            save {
                it.copy(
                    identity = report.identity,
                    lastSyncAt = if (push) now else it.lastSyncAt,
                    lastError = null,
                    forkedTo = report.forkedTo ?: it.forkedTo,
                )
            }
            _devices.value = Devices.Loaded(report.devices)
            RunOutcome.Done(report.uploaded, report.downloaded)
        } catch (e: CancellationException) {
            throw e
        } catch (_: NeedsSignIn) {
            RunOutcome.NeedsSignIn
        } catch (e: Exception) {
            val message = e.message ?: e.javaClass.simpleName
            save { it.copy(lastError = message) }
            RunOutcome.Failed(message, retryable = e is java.io.IOException && e !is DesktopDriveApi.DriveError)
        } finally {
            _progress.value = Progress.Idle
            running.unlock()
        }
    }

    internal fun scheduledRunDue(): Boolean {
        val s = _settings.value
        if (s.account == null || s.needsDevice || s.frequency == DesktopBackupFrequency.OFF) return false
        val period = TimeUnit.DAYS.toMillis(s.frequency.days)
        return System.currentTimeMillis() - s.lastSyncAt >= period / 2
    }

    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val first = token()
        return try {
            block(first)
        } catch (_: DesktopDriveApi.Unauthorized) {
            DesktopDriveAuth.clearCachedToken()
            block(token())
        }
    }

    private suspend fun token(): String {
        val account = _settings.value.account ?: throw NeedsSignIn()
        return when (val outcome = DesktopDriveAuth.authorize(account)) {
            is DesktopDriveAuth.Outcome.Granted -> {
                val sessionOnly = DesktopDriveAuth.isSessionOnly(account)
                if (_settings.value.sessionOnly != sessionOnly) {
                    save { if (it.account == account) it.copy(sessionOnly = sessionOnly) else it }
                }
                outcome.accessToken
            }
            is DesktopDriveAuth.Outcome.NeedsConsent -> {
                save { it.copy(needsSignIn = true) }
                throw NeedsSignIn()
            }
        }
    }

    internal fun deviceName(): String {
        val host = runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
            ?.substringBefore('.')
            ?.takeIf(String::isNotBlank)
        val os = System.getProperty("os.name").orEmpty().substringBefore(' ').takeIf(String::isNotBlank)
        return listOfNotNull(host, os).joinToString(" ").ifBlank { "BitChord Desktop" }
    }

    private fun read(): Settings = Settings(
        account = prefs.get(KEY_ACCOUNT, null),
        accountName = prefs.get(KEY_ACCOUNT_NAME, null),
        frequency = prefs.get(KEY_FREQUENCY, null)
            ?.let { name -> DesktopBackupFrequency.entries.firstOrNull { it.name == name } }
            ?: DesktopBackupFrequency.DAILY,
        lastSyncAt = prefs.getLong(KEY_LAST_SYNC, 0L),
        lastError = prefs.get(KEY_LAST_ERROR, null),
        needsSignIn = prefs.getBoolean(KEY_NEEDS_SIGN_IN, false),
        identity = DesktopDeviceIdentity(
            installId = prefs.get(KEY_INSTALL_ID, null).orEmpty(),
            deviceId = prefs.get(KEY_DEVICE_ID, null),
            deviceName = prefs.get(KEY_DEVICE_NAME, null).orEmpty(),
            adoptedManifestAt = prefs.get(KEY_ADOPTED_AT, null),
        ),
        forkedTo = prefs.get(KEY_FORKED_TO, null),
    )

    private fun save(change: (Settings) -> Settings) {
        _settings.update(change)
        val s = _settings.value
        putOrRemove(KEY_ACCOUNT, s.account)
        putOrRemove(KEY_ACCOUNT_NAME, s.accountName)
        prefs.put(KEY_FREQUENCY, s.frequency.name)
        prefs.putLong(KEY_LAST_SYNC, s.lastSyncAt)
        putOrRemove(KEY_LAST_ERROR, s.lastError)
        prefs.putBoolean(KEY_NEEDS_SIGN_IN, s.needsSignIn)
        prefs.put(KEY_INSTALL_ID, s.identity.installId)
        putOrRemove(KEY_DEVICE_ID, s.identity.deviceId)
        prefs.put(KEY_DEVICE_NAME, s.identity.deviceName)
        putOrRemove(KEY_ADOPTED_AT, s.identity.adoptedManifestAt)
        putOrRemove(KEY_FORKED_TO, s.forkedTo)
        runCatching { prefs.flush() }
    }

    private fun putOrRemove(key: String, value: String?) {
        if (value == null) prefs.remove(key) else prefs.put(key, value)
    }
}
