pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipeExtractor is published via JitPack.
        maven("https://jitpack.io")
    }
}

rootProject.name = "BitChord"
include(":shared")
include(":desktopHaze")
include(":desktopUi")
include(":desktopRuntime")
include(":desktopApp")

// The Android module only when there is an SDK to build it against. A machine
// set up for the desktop alone has none, and including it there fails at
// configuration time — before the desktop module it has nothing to do with can
// build at all.
// Read as a Properties file, not line by line: Android Studio writes the path
// escaped (`C\:\Users\...` on Windows), and only Properties undoes that.
val androidSdk: String? = file("local.properties")
    .takeIf { it.isFile }
    ?.let { f -> java.util.Properties().apply { f.inputStream().use(::load) } }
    ?.getProperty("sdk.dir")
    ?.trim()
    ?: System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")

// CI Linux runners often have Android SDK variables even when building *only* desktop.
// Loading :app then tries to auto-install its NDK and can fail on a corrupted SDK download.
val desktopOnly = System.getenv("BITCHORD_DESKTOP_ONLY") == "true"
if (!desktopOnly && androidSdk != null && file(androidSdk).isDirectory) {
    include(":sharedUi")
    include(":app")
} else {
    logger.lifecycle(
        if (desktopOnly) "Desktop-only build requested — skipping Android project configuration."
        else "No Android SDK found — building the desktop targets only.",
    )
}
