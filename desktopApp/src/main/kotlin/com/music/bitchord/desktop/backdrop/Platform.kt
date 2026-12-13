/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Adapted for Compose Desktop (Skiko / Skia).
 */
package com.music.bitchord.desktop.backdrop

import org.jetbrains.skia.RuntimeEffect

private val runtimeShaderAvailable: Boolean by lazy {
    runCatching {
        RuntimeEffect.makeForShader("half4 main(float2 c) { return half4(1.0); }").close()
        true
    }.getOrDefault(false)
}

fun isRenderEffectSupported(): Boolean = true

fun isRuntimeShaderSupported(): Boolean = runtimeShaderAvailable
