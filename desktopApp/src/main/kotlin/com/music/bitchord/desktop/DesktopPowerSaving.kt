package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Structure
import com.sun.jna.win32.StdCallLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

internal object DesktopPowerSaving {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active

    fun refresh() {
        val detected = runCatching { detectSystemPowerSaving() }.getOrDefault(false)
        if (_active.value != detected) {
            _active.value = detected
        }
    }

    suspend fun pollLoop() {
        while (true) {
            withContext(Dispatchers.IO) { refresh() }
            delay(10_000L)
        }
    }

    internal fun detectSystemPowerSaving(): Boolean = when {
        DesktopPlatform.isWindows -> isWindowsBatterySaverActive()
        DesktopPlatform.isLinux -> isLinuxPowerSaverActive()
        else -> false
    }

    private fun isWindowsBatterySaverActive(): Boolean {
        val status = SystemPowerStatus()
        if (!Win32PowerKernel32.INSTANCE.GetSystemPowerStatus(status)) return false
        // SYSTEM_POWER_STATUS.SystemStatusFlag bit 0 == 1 when Windows Battery Saver / Energy Saver is on.
        return (status.SystemStatusFlag.toInt() and 0x01) != 0
    }

    private fun isLinuxPowerSaverActive(): Boolean {
        val acpiProfile = runCatching {
            val f = File("/sys/firmware/acpi/platform_profile")
            if (f.isFile) f.readText().trim().lowercase() else null
        }.getOrNull()
        if (acpiProfile == "low-power") return true

        val ppdProfile = runCatching {
            val process = ProcessBuilder("powerprofilesctl", "get")
                .redirectErrorStream(true)
                .start()
            if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                return@runCatching null
            }
            if (process.exitValue() == 0) {
                process.inputStream.bufferedReader().readText().trim().lowercase()
            } else {
                null
            }
        }.getOrNull()
        if (ppdProfile == "power-saver") return true

        return false
    }

    @Structure.FieldOrder(
        "ACLineStatus",
        "BatteryFlag",
        "BatteryLifePercent",
        "SystemStatusFlag",
        "BatteryLifeTime",
        "BatteryFullLifeTime",
    )
    class SystemPowerStatus : Structure() {
        @JvmField var ACLineStatus: Byte = 0
        @JvmField var BatteryFlag: Byte = 0
        @JvmField var BatteryLifePercent: Byte = 0
        @JvmField var SystemStatusFlag: Byte = 0
        @JvmField var BatteryLifeTime: Int = 0
        @JvmField var BatteryFullLifeTime: Int = 0
    }

    private interface Win32PowerKernel32 : StdCallLibrary {
        fun GetSystemPowerStatus(result: SystemPowerStatus): Boolean

        companion object {
            val INSTANCE: Win32PowerKernel32 by lazy {
                Native.load("kernel32", Win32PowerKernel32::class.java)
            }
        }
    }
}
