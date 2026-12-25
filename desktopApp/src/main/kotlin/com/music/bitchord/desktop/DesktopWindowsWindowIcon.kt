package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Window
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.TimeUnit

/**
 * Updates the Windows taskbar / titlebar / Alt-Tab icon via `WM_SETICON`
 * (`ICON_BIG` and `ICON_SMALL`) in `bitchord_window.dll` (`window_icon.cpp`).
 *
 * Safe no-op on non-Windows platforms or when running against an older DLL
 * that does not yet export these symbols.
 */
internal object DesktopWindowsWindowIcon {
    private const val LIBRARY = "bitchord_window"

    private val windowHandles: MutableMap<Window, Long> =
        Collections.synchronizedMap(IdentityHashMap())

    private val available: Boolean by lazy {
        DesktopPlatform.isWindows &&
            runCatching { DesktopAnalysisRuntime.loadNative(LIBRARY) }
                .onFailure { DesktopTrackLog.log("Windows window icon bridge unavailable: ${it.message}") }
                .isSuccess
    }

    fun apply(window: Window, icoFile: File): Boolean {
        if (!available || !window.isDisplayable || !icoFile.isFile) return false
        val pointer = runCatching { Native.getWindowPointer(window) }.getOrNull()
            ?.let { Pointer.nativeValue(it) }
            ?.takeIf { it != 0L } ?: return false
        val applied = runCatching { nativeSetWindowIcon(pointer, icoFile.absolutePath) }
            .onFailure { DesktopTrackLog.log("Windows WM_SETICON failed: ${it.message}") }
            .getOrDefault(false)
        if (applied) {
            windowHandles[window] = pointer
        }
        return applied
    }

    fun release(window: Window) {
        val cached = windowHandles.remove(window)
        if (!available) return
        val pointer = cached ?: runCatching {
            if (window.isDisplayable) Native.getWindowPointer(window) else null
        }.getOrNull()?.let { Pointer.nativeValue(it) }?.takeIf { it != 0L } ?: return
        runCatching { nativeReleaseWindowIcon(pointer) }
    }

    fun notifyShellIconChange() {
        if (!available) return
        runCatching { nativeNotifyShellIconChange() }
    }

    @JvmStatic private external fun nativeSetWindowIcon(hwndPtr: Long, icoPath: String): Boolean
    @JvmStatic private external fun nativeReleaseWindowIcon(hwndPtr: Long)
    @JvmStatic private external fun nativeNotifyShellIconChange()
}

/**
 * Best-effort updater for existing user-owned BitChord `.lnk` shortcuts (Taskbar pin,
 * Start Menu, Desktop). Windows caches shortcut icons aggressively, so updating the
 * shortcut's `IconLocation` and notifying the shell gives pinned launchers the best
 * chance of reflecting the selected icon.
 */
internal object DesktopWindowsShortcutIcon {
    @Volatile
    private var lastSyncedKey: String? = null

    fun sync(icon: DesktopAppIcon, icoFile: File) {
        if (!DesktopPlatform.isWindows || !icoFile.isFile) return
        val key = "${icon.name}:${icoFile.absolutePath}"
        if (lastSyncedKey == key) return
        val shortcuts = findBitChordShortcuts()
        if (shortcuts.isEmpty()) {
            lastSyncedKey = key
            return
        }
        val escapedIco = escapePowerShellSingleQuoted(icoFile.absolutePath)
        val escapedPaths = shortcuts.joinToString(",") { "'${escapePowerShellSingleQuoted(it.absolutePath)}'" }
        val script = buildString {
            append("\$ErrorActionPreference='SilentlyContinue';")
            append("\$shell=New-Object -ComObject WScript.Shell;")
            append("\$changed=\$false;")
            append("foreach(\$p in @(").append(escapedPaths).append(")){")
            append("\$lnk=\$shell.CreateShortcut(\$p);")
            append("if(\$lnk.TargetPath -match 'BitChord'){")
            append("\$target='").append(escapedIco).append(",0';")
            append("if(\$lnk.IconLocation -ne \$target){")
            append("\$lnk.IconLocation=\$target;\$lnk.Save();\$changed=\$true;")
            append("}}}")
            append("if(\$changed){exit 0}else{exit 10}")
        }
        val exitCode = runCatching {
            val process = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-WindowStyle", "Hidden",
                "-Command", script,
            ).redirectErrorStream(true).start()
            if (!process.waitFor(8, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return@runCatching -1
            }
            process.exitValue()
        }.getOrDefault(-1)

        if (exitCode == 0) {
            DesktopWindowsWindowIcon.notifyShellIconChange()
            lastSyncedKey = key
        } else if (exitCode == 10) {
            lastSyncedKey = key
        }
    }

    internal fun findBitChordShortcuts(
        appData: String? = System.getenv("APPDATA"),
        userProfile: String? = System.getenv("USERPROFILE"),
    ): List<File> {
        val dirs = buildList {
            if (!appData.isNullOrBlank()) {
                add(File(appData, "Microsoft/Internet Explorer/Quick Launch/User Pinned/TaskBar"))
                add(File(appData, "Microsoft/Windows/Start Menu/Programs"))
            }
            if (!userProfile.isNullOrBlank()) {
                add(File(userProfile, "Desktop"))
            }
        }
        return dirs
            .filter { it.isDirectory }
            .flatMap { dir ->
                dir.walkTopDown()
                    .maxDepth(2)
                    .filter { it.isFile && it.extension.equals("lnk", ignoreCase = true) && it.name.contains("bitchord", ignoreCase = true) }
                    .toList()
            }
            .distinctBy { it.canonicalPath }
    }

    internal fun escapePowerShellSingleQuoted(value: String): String =
        value.replace("'", "''")
}
