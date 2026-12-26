package com.music.bitchord.desktop

import com.sun.jna.Native
import com.sun.jna.Structure
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinNT
import java.nio.file.Files
import java.nio.file.Path

/** Process resident memory, including native audio, images, and renderer allocations. */
internal object DesktopPageMemoryPolicy {
    // Stay above normal JVM + Skia + native audio baseline so switching tabs
    // does not constantly evict inactive pages and force full network reloads.
    const val TRIM_THRESHOLD_BYTES = 650L * 1_024L * 1_024L
    // The active page may have no inactive sibling to evict. Throttle full native/heap
    // trimming to avoid oscillating frame textures or starving playback every 5-second poll.
    const val ACTIVE_PAGE_TRIM_COOLDOWN_NS = 30L * 1_000_000_000L

    fun shouldTrimActivePage(rssBytes: Long, elapsedSinceTrimNs: Long): Boolean =
        rssBytes >= TRIM_THRESHOLD_BYTES && elapsedSinceTrimNs >= ACTIVE_PAGE_TRIM_COOLDOWN_NS

    fun <T> oldestInactive(usageOldestFirst: List<T>, active: T, evictable: Set<T>): T? =
        usageOldestFirst.firstOrNull { it != active && it in evictable }

    fun oldestEvictable(usageOldestFirst: List<DesktopDestination>, active: DesktopDestination) =
        oldestInactive(usageOldestFirst, active,
            setOf(DesktopDestination.LISTEN_NOW, DesktopDestination.NEW,
                  DesktopDestination.SEARCH, DesktopDestination.EXPLORE))

    const val WINDOWS_WORKING_SET_TRIM_THRESHOLD_BYTES = 700L * 1_024L * 1_024L

    internal fun shouldTrimWindowsWorkingSet(windowHidden: Boolean): Boolean = windowHidden

    fun trimProcessMemory() {
        DesktopArtworkCache.clear()
        DesktopImageLoader.trimMemory()
        // Rely on G1PeriodicGCInterval for incremental heap reclamation instead of forcing
        // a Stop-The-World System.gc() that can cause audio/video stutter.
        trimNativeMemory(trimWorkingSet = shouldTrimWindowsWorkingSet(windowHidden = true))
    }

    /**
     * Reclaims idle native/WebView/ONNX memory on the active page without wiping
     * the already-capped artwork caches, preventing a re-decode RSS spike & black-thumbnail loop.
     */
    fun trimNativeHeapOnly(rssBytes: Long = 0L) {
        DesktopPoTokenWebView.trimIfIdle(IDLE_POTOKEN_TRIM_MS)
        DesktopTrackAnalyzer.trimIdleSessions(IDLE_ONNX_TRIM_MS)
        DesktopModuleSource.trimIdle()
        trimNativeMemory(trimWorkingSet = shouldTrimWindowsWorkingSet(windowHidden = false))
    }

    /**
     * Releases idle PoToken, ONNX, and GraalJS runtimes periodically even below
     * [TRIM_THRESHOLD_BYTES], without evicting artwork caches or trimming the visible
     * Windows Working Set.
     */
    fun trimIdleRuntimes() {
        DesktopPoTokenWebView.trimIfIdle(IDLE_POTOKEN_TRIM_MS)
        DesktopTrackAnalyzer.trimIdleSessions(IDLE_ONNX_TRIM_MS)
        DesktopModuleSource.trimIdle()
        trimNativeMemory(trimWorkingSet = shouldTrimWindowsWorkingSet(windowHidden = false))
    }

    private fun trimNativeMemory(trimWorkingSet: Boolean) {
        val os = System.getProperty("os.name").orEmpty()
        when {
            os.contains("Linux", ignoreCase = true) -> {
                runCatching { LinuxLibC.instance?.malloc_trim(0L) }
            }
            trimWorkingSet && os.contains("Windows", ignoreCase = true) -> {
                // On 16-32 GiB Windows systems, the OS leaves freed/idle pages in the process
                // Working Set indefinitely. Trimming when hidden or under high RSS returns
                // unused pages without forcing a Stop-The-World JVM GC.
                runCatching {
                    WindowsProcessMemory.instance.EmptyWorkingSet(Kernel32.INSTANCE.GetCurrentProcess())
                }
            }
        }
    }

    private const val IDLE_POTOKEN_TRIM_MS = 60L * 1_000L
    private const val IDLE_ONNX_TRIM_MS = 90L * 1_000L

    // Do not substitute JVM heap size for resident memory: native allocations are substantial.
    fun processResidentBytes(): Long? = runCatching {
        when {
            System.getProperty("os.name").contains("Linux", ignoreCase = true) -> {
                Files.readAllLines(Path.of("/proc/self/status"))
                    .firstOrNull { it.startsWith("VmRSS:") }
                    ?.substringAfter(':')?.trim()
                    ?.split(Regex("\\s+"))?.firstOrNull()?.toLongOrNull()?.times(1024L)
            }
            System.getProperty("os.name").contains("Windows", ignoreCase = true) -> {
                val counters = ProcessCounters()
                counters.cb = counters.size()
                if (WindowsProcessMemory.instance.GetProcessMemoryInfo(
                        Kernel32.INSTANCE.GetCurrentProcess(), counters, counters.size()
                    )) counters.WorkingSetSize else null
            }
            else -> null
        }
    }.getOrNull()

    // The shipped Windows desktop is x86_64, whose SIZE_T is eight bytes.
    @Structure.FieldOrder(
        "cb", "PageFaultCount", "PeakWorkingSetSize", "WorkingSetSize",
        "QuotaPeakPagedPoolUsage", "QuotaPagedPoolUsage",
        "QuotaPeakNonPagedPoolUsage", "QuotaNonPagedPoolUsage",
        "PagefileUsage", "PeakPagefileUsage"
    )
    class ProcessCounters : Structure() {
        @JvmField var cb: Int = 0
        @JvmField var PageFaultCount: Int = 0
        @JvmField var PeakWorkingSetSize: Long = 0
        @JvmField var WorkingSetSize: Long = 0
        @JvmField var QuotaPeakPagedPoolUsage: Long = 0
        @JvmField var QuotaPagedPoolUsage: Long = 0
        @JvmField var QuotaPeakNonPagedPoolUsage: Long = 0
        @JvmField var QuotaNonPagedPoolUsage: Long = 0
        @JvmField var PagefileUsage: Long = 0
        @JvmField var PeakPagefileUsage: Long = 0
    }

    private interface WindowsProcessMemory : StdCallLibrary {
        fun GetProcessMemoryInfo(process: WinNT.HANDLE, counters: ProcessCounters, size: Int): Boolean
        fun EmptyWorkingSet(process: WinNT.HANDLE): Boolean
        companion object {
            val instance: WindowsProcessMemory by lazy {
                Native.load("psapi", WindowsProcessMemory::class.java, W32APIOptions.DEFAULT_OPTIONS)
            }
        }
    }

    private interface LinuxLibC : com.sun.jna.Library {
        fun malloc_trim(pad: Long): Int
        companion object {
            val instance: LinuxLibC? by lazy {
                runCatching { Native.load("c", LinuxLibC::class.java) }.getOrNull()
            }
        }
    }
}
