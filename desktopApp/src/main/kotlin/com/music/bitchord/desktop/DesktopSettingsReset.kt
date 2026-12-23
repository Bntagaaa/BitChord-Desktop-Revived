package com.music.bitchord.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

internal enum class DesktopResetMode {
    SETTINGS_ONLY,
    ALL_DATA,
}

/** How the fresh BitChord process is launched, which decides what environment it needs. */
internal enum class DesktopRelaunchKind {
    /** The original .AppImage file; its runtime rebuilds its own mount environment. */
    APP_IMAGE,
    /** A stable jpackage launcher such as /opt/BitChord/bin/BitChord or BitChord.exe. */
    PACKAGE_LAUNCHER,
    /** An explicit JVM command (development run, portable .bat). */
    PROCESS_FALLBACK,
}

internal data class DesktopRelaunchPlan(
    val command: List<String>,
    val kind: DesktopRelaunchKind,
)

/**
 * Resets desktop configuration (or full app state) stored in Java [Preferences] and caches.
 */
internal object DesktopSettingsReset {
    internal const val MAIN_PREFERENCES_NODE = "com.music.bitchord.desktop"
    internal const val PIP_PREFERENCES_NODE = "com.music.bitchord.desktop/pip-v2"
    internal const val STATS_PREFERENCES_NODE = "com.music.bitchord.desktop.stats"

    /** How long a freshly spawned process gets to prove it is staying alive. */
    private const val STARTUP_GRACE_MS = 1_000L
    private const val OUTPUT_CAPTURE_LIMIT = 4_096
    private const val RETRY_DELAY_MS = 150L

    private val PRESERVED_USER_DATA_KEYS = setOf(
        "google_accounts_v1",
        "active_google_account_v1",
        "active_google_profile_v1",
        "liked_ids",
        "disliked_ids",
        "original_versions",
        "history",
        "queue",
        "queue_index",
        "downloads",
        "downloaded_playlists",
        "playlists",
        "playlist_downloads",
        "pinned_playlists",
    )

    private val PRESERVED_USER_DATA_PREFIXES = listOf(
        "google_cookie_",
        "first_run_install_v2_",
    )

    private val UPDATE_HANDSHAKE_ENV_KEYS = listOf(
        "BITCHORD_UPDATE_READY_FILE",
        "BITCHORD_UPDATE_TOKEN",
        "BITCHORD_UPDATE_EXPECTED_VERSION",
        "BITCHORD_UPDATE_EXPECTED_LAUNCHER",
    )

    /**
     * AppImage's FUSE mount contains `/.mount_` in its path and belongs to the exiting runtime.
     * Launching an executable from inside it produces a child that loses its binary and libraries
     * the moment the old process exits, so it is never a valid restart target.
     */
    internal fun isEphemeralAppImagePath(
        path: String,
        appDir: String? = System.getenv("APPDIR"),
    ): Boolean {
        if ("/.mount_" in path.replace('\\', '/')) return true
        val mount = appDir?.replace('\\', '/')?.takeIf { "/.mount_" in it } ?: return false
        val prefix = mount.trimEnd('/') + "/"
        return path.replace('\\', '/').startsWith(prefix)
    }

    internal fun isPreservedUserDataKey(key: String): Boolean {
        if (key in PRESERVED_USER_DATA_KEYS) return true
        val lastDot = key.lastIndexOf('.')
        if (lastDot > 0) {
            val suffix = key.substring(lastDot + 1)
            if (suffix.isNotEmpty() && suffix.all(Char::isDigit)) {
                val base = key.substring(0, lastDot)
                if (base in PRESERVED_USER_DATA_KEYS) return true
            }
        }
        return PRESERVED_USER_DATA_PREFIXES.any { prefix -> key.startsWith(prefix) }
    }

    /**
     * Removes every preference key in [preferences] except preserved user-data keys, and clears
     * [pipPreferences]. Leaving unknown/fork keys in the removal set ensures stale settings from
     * other forks or versions are cleaned up as well.
     */
    fun resetSettings(
        preferences: Preferences = Preferences.userRoot().node(MAIN_PREFERENCES_NODE),
        pipPreferences: Preferences = Preferences.userRoot().node(PIP_PREFERENCES_NODE),
    ) {
        val keys = runCatching { preferences.keys() }.getOrDefault(emptyArray())
        for (key in keys) {
            if (!isPreservedUserDataKey(key)) {
                preferences.remove(key)
            }
        }
        runCatching { preferences.flush() }
        runCatching {
            pipPreferences.clear()
            pipPreferences.flush()
        }
    }

    /**
     * Clears all desktop preferences nodes (including accounts, library metadata, and listening
     * stats) as well as media, audio, and artwork caches. Downloaded files in ~/Music/BitChord
     * are not deleted.
     */
    fun resetAllAppData(
        preferences: Preferences = Preferences.userRoot().node(MAIN_PREFERENCES_NODE),
        pipPreferences: Preferences = Preferences.userRoot().node(PIP_PREFERENCES_NODE),
        statsPreferences: Preferences = Preferences.userRoot().node(STATS_PREFERENCES_NODE),
        clearCaches: () -> Unit = ::clearAllCaches,
    ) {
        runCatching {
            preferences.clear()
            preferences.flush()
        }
        runCatching {
            pipPreferences.clear()
            pipPreferences.flush()
        }
        runCatching {
            statsPreferences.clear()
            statsPreferences.flush()
        }
        runCatching { clearCaches() }
    }

    private fun clearAllCaches() {
        DesktopMediaCache.clear()
        DesktopAudioCache.shared.clear()
        DesktopArtworkCache.clear()
    }

    /**
     * Chooses a launch target that can outlive the current process.
     *
     * The original AppImage wins over `jpackage.app-path`, which points inside a temporary FUSE
     * mount. That mount disappears with the exiting runtime, so neither its launcher nor its JVM
     * command can be used as a restart target — report no target instead of starting a child that
     * dies immediately.
     */
    internal fun resolveRelaunchPlan(
        appImagePath: String? = System.getenv("APPIMAGE"),
        jpackageAppPath: String? = System.getProperty("jpackage.app-path"),
        processCommand: String? = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull(),
        processArguments: List<String> = runCatching {
            ProcessHandle.current().info().arguments().orElse(emptyArray()).toList()
        }.getOrDefault(emptyList()),
        appDir: String? = System.getenv("APPDIR"),
    ): DesktopRelaunchPlan? {
        val appImage = appImagePath?.takeIf(String::isNotBlank)
            ?.let { runCatching { Path.of(it) }.getOrNull() }
            ?.takeIf { Files.isRegularFile(it) }
        if (appImage != null) {
            return DesktopRelaunchPlan(
                command = listOf(appImage.toAbsolutePath().normalize().toString()),
                kind = DesktopRelaunchKind.APP_IMAGE,
            )
        }
        val jpackageApp = jpackageAppPath?.takeIf(String::isNotBlank)
            ?.let { runCatching { Path.of(it) }.getOrNull() }
            ?.takeIf { Files.isRegularFile(it) && !isEphemeralAppImagePath(it.toString(), appDir) }
        if (jpackageApp != null) {
            return DesktopRelaunchPlan(
                command = listOf(jpackageApp.toAbsolutePath().normalize().toString()),
                kind = DesktopRelaunchKind.PACKAGE_LAUNCHER,
            )
        }
        val command = processCommand?.takeIf(String::isNotBlank) ?: return null
        if (isEphemeralAppImagePath(command, appDir)) return null
        return DesktopRelaunchPlan(
            command = listOf(command) + processArguments,
            kind = DesktopRelaunchKind.PROCESS_FALLBACK,
        )
    }

    /** Command-line view of [resolveRelaunchPlan], kept for existing callers and tests. */
    internal fun resolveRelaunchCommand(
        appImagePath: String? = System.getenv("APPIMAGE"),
        jpackageAppPath: String? = System.getProperty("jpackage.app-path"),
        processCommand: String? = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull(),
        processArguments: List<String> = runCatching {
            ProcessHandle.current().info().arguments().orElse(emptyArray()).toList()
        }.getOrDefault(emptyList()),
    ): List<String>? = resolveRelaunchPlan(
        appImagePath = appImagePath,
        jpackageAppPath = jpackageAppPath,
        processCommand = processCommand,
        processArguments = processArguments,
    )?.command

    /**
     * Clears inherited AppImage mount environment variables so a newly spawned AppImage mounts
     * cleanly instead of pointing into the exiting process's FUSE directory.
     *
     * Full sanitization applies only when launching the AppImage file itself, which recreates all
     * of its runtime variables. For a package launcher or explicit JVM command (for example an
     * extracted AppDir), `APPDIR` and library paths must be left intact so the child can start.
     */
    internal fun sanitizeRelaunchEnvironment(
        env: MutableMap<String, String>,
        kind: DesktopRelaunchKind = DesktopRelaunchKind.APP_IMAGE,
    ) {
        // An update handshake belongs to the updater's relaunch, not a settings reset.
        UPDATE_HANDSHAKE_ENV_KEYS.forEach(env::remove)
        if (DesktopPlatform.isWindows) env.remove("PSModulePath")
        if (kind != DesktopRelaunchKind.APP_IMAGE) return

        val appDir = env["APPDIR"]?.takeIf { it.isNotBlank() }
        listOf(
            "APPIMAGE", "APPDIR", "OWD", "ARGV0",
            "LD_LIBRARY_PATH", "LD_PRELOAD", "LD_AUDIT", "LIBGL_DRIVERS_PATH",
            "PYTHONHOME", "PYTHONPATH", "GTK_PATH", "GTK_EXE_PREFIX", "GTK_DATA_PREFIX",
            "GST_PLUGIN_PATH", "LOCPATH", "PERL5LIB",
        ).forEach(env::remove)
        // PATH-like variables may carry leftover mount entries even without APPDIR.
        listOf("PATH", "XDG_DATA_DIRS", "XDG_CONFIG_DIRS").forEach { key ->
            val value = env[key] ?: return@forEach
            val filtered = value.split(':')
                .filter { entry ->
                    entry.isNotBlank() &&
                        (appDir == null || !entry.startsWith(appDir)) &&
                        !isEphemeralAppImagePath(entry, appDir)
                }
                .joinToString(":")
            if (filtered.isEmpty()) env.remove(key) else env[key] = filtered
        }
    }

    private fun restartFailureMessage(detail: String): String =
        DesktopStrings[
            "d_reset_restart_failed",
            "Could not restart BitChord automatically ($detail). Please restart manually.",
        ].replace("%1\$s", detail)

    /**
     * Spawns a fresh instance of BitChord and exits the current process only once the child has
     * stayed alive past its startup grace window. Returns an error message if relaunching could
     * not be started or the child died immediately.
     */
    fun relaunchApplication(): String? {
        val plan = runCatching { resolveRelaunchPlan() }
            .onFailure { DesktopTrackLog.log("relaunch: resolution failed (${it.javaClass.simpleName}: ${it.message})") }
            .getOrNull()
            ?: return DesktopStrings[
                "d_reset_restart_unavailable",
                "Unable to determine the BitChord executable. Please restart BitChord manually.",
            ]
        return runCatching { spawnAndExit(plan) }
            .onFailure { DesktopTrackLog.log("relaunch: failed (${it.javaClass.simpleName}: ${it.message})") }
            .getOrElse { error -> restartFailureMessage(error.message ?: "unknown error") }
    }

    internal fun buildRelaunchProcess(plan: DesktopRelaunchPlan): ProcessBuilder {
        // Redirect.DISCARD is a WRITE redirect and is rejected by redirectInput on
        // OpenJDK 21 ("Redirect invalid for reading: WRITE"), so null-device files
        // are the only portable way to discard stdin — see DesktopUpdateInstaller.
        val nullInput = ProcessBuilder.Redirect.from(
            java.io.File(if (DesktopPlatform.isWindows) "NUL" else "/dev/null"),
        )
        val builder = ProcessBuilder(plan.command)
            .redirectInput(nullInput)
            .redirectErrorStream(true)
        val homeDir = Path.of(System.getProperty("user.home", ".")).toFile()
        val currentDir = runCatching {
            Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize().toString()
        }.getOrDefault("")
        // AppImage's original working directory can sit inside the old mount.
        if (plan.kind == DesktopRelaunchKind.APP_IMAGE || isEphemeralAppImagePath(currentDir)) {
            if (homeDir.isDirectory) builder.directory(homeDir)
        }
        sanitizeRelaunchEnvironment(builder.environment(), plan.kind)
        return builder
    }

    private fun spawnAndExit(plan: DesktopRelaunchPlan): String? {
        // Release the single-instance lock before spawning so the fresh instance never
        // mistakes the exiting process for an already-running window in the tray.
        DesktopSingleInstance.release()
        var lastFailure = ""
        repeat(2) { attempt ->
            val process = buildRelaunchProcess(plan).start()
            val captured = StringBuilder(1_024)
            val drain = Thread({
                runCatching {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            synchronized(captured) {
                                if (captured.length < OUTPUT_CAPTURE_LIMIT) captured.appendLine(line)
                            }
                        }
                    }
                }
            }, "bitchord-relaunch-output").apply { isDaemon = true; start() }
            if (!process.waitFor(STARTUP_GRACE_MS, TimeUnit.MILLISECONDS)) {
                drain.join(100)
                DesktopTrackLog.log("relaunch: fresh process is running; exiting old instance")
                DesktopApplicationResources.close()
                // halt rather than exitProcess: shutdown hooks must not keep the old instance
                // alive (and holding native resources) while the new one is starting.
                Runtime.getRuntime().halt(0)
                return null
            }
            val status = process.exitValue()
            drain.join(100)
            val output = synchronized(captured) { captured.toString().trim() }
            lastFailure = buildString {
                append("fresh process exited with code $status")
                if (output.isNotEmpty()) {
                    append(": ", output.replace('\n', ' ').replace('\r', ' ').takeLast(400))
                }
            }
            DesktopTrackLog.log("relaunch attempt ${attempt + 1}: $lastFailure")
            // Exit code 0 with no output usually means the child saw our single-instance
            // lock before the OS finished releasing it; retry once after a short pause.
            if (attempt == 0 && status == 0 && output.isEmpty()) {
                DesktopSingleInstance.release()
                Thread.sleep(RETRY_DELAY_MS)
            }
        }
        return restartFailureMessage(lastFailure.ifBlank { "fresh process did not stay running" })
    }
}
