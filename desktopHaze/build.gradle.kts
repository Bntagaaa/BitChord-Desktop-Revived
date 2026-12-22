import java.security.MessageDigest

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Windows and Linux share one Compose/Haze pair so both renderers behave alike.
val hazeVersion = "1.7.3"
val composeVersion = "1.12.0"
val sourceChecksum = "99c979733db9f4ba813946609ce61b85bb14ca63fbb11b7f6084609956c65cae"

val hazeSources by configurations.creating {
    isTransitive = false
}

dependencies {
    hazeSources("dev.chrisbanes.haze:haze-jvm:$hazeVersion:sources@jar")
}

// Keep the Desktop Skiko fixes as a small overlay on the platform's upstream Haze release.
val prepareHaze by tasks.registering(Sync::class) {
    val sources = hazeSources
    inputs.files(sources)
    inputs.property("sourceChecksum", sourceChecksum)
    inputs.file("blur.patch")
    into(layout.buildDirectory.dir("hazeSources"))
    from({ zipTree(sources.singleFile) }) { include("**/*.kt") }
    doFirst {
        val source = sources.singleFile
        val hash = MessageDigest.getInstance("SHA-256").digest(source.readBytes())
            .joinToString("") { "%02x".format(it) }
        check(hash == sourceChecksum) { "Unexpected Haze source archive checksum: $source" }
    }
    val patchFile = layout.projectDirectory.file("blur.patch")
    doLast {
        // Git is already required to work on BitChord. --unsafe-paths is unnecessary:
        // the patch only applies to generated files in this build directory.
        val process = ProcessBuilder("git", "apply", "--ignore-space-change", patchFile.asFile.absolutePath)
            .directory(destinationDir)
            .inheritIO()
            .start()
        check(process.waitFor() == 0) { "Could not apply the Desktop Haze blur patch" }
    }
}

kotlin {
    jvm()
    compilerOptions { optIn.add("dev.chrisbanes.haze.ExperimentalHazeApi") }
    sourceSets {
        commonMain {
            kotlin.srcDir(prepareHaze.map { it.destinationDir.resolve("commonMain") })
            dependencies {
                api("org.jetbrains.compose.ui:ui:$composeVersion")
                implementation("androidx.collection:collection:1.5.0")
            }
        }
        jvmMain {
            kotlin.srcDir(prepareHaze.map { it.destinationDir.resolve("jvmMain") })
            kotlin.srcDir(prepareHaze.map { it.destinationDir.resolve("skikoMain") })
            dependencies {
                implementation("org.jetbrains.compose.foundation:foundation:$composeVersion")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            }
        }
    }
}

tasks.named<Jar>("jvmJar") {
    from("LICENSE") { into("META-INF"); rename { "LICENSE-haze.txt" } }
}
