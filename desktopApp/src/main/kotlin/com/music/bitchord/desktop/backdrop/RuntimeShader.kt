/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Adapted for Compose Desktop (Skiko / Skia).
 */
package com.music.bitchord.desktop.backdrop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.asComposeShader as composeShaderFromSkia
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader as SkiaShader

fun RuntimeShader(shaderString: String): RuntimeShader {
    val effect = RuntimeEffect.makeForShader(shaderString)
    return SkiaRuntimeShader(effect)
}

fun RuntimeShader.asComposeShader(): Shader {
    return (this as SkiaRuntimeShader).builder.makeShader().composeShaderFromSkia()
}

fun RuntimeShader.asSkiaShader(): SkiaShader {
    return (this as SkiaRuntimeShader).builder.makeShader()
}

fun RuntimeShader.asSkiaBuilder(): RuntimeShaderBuilder {
    return (this as SkiaRuntimeShader).builder
}

internal class SkiaRuntimeShader(
    private val effect: RuntimeEffect,
) : RuntimeShader {

    val builder: RuntimeShaderBuilder = RuntimeShaderBuilder(effect)

    override fun setFloatUniform(name: String, value: Float) {
        builder.uniform(name, value)
    }

    override fun setFloatUniform(name: String, value1: Float, value2: Float) {
        builder.uniform(name, value1, value2)
    }

    override fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float) {
        builder.uniform(name, value1, value2, value3)
    }

    override fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float, value4: Float) {
        builder.uniform(name, value1, value2, value3, value4)
    }

    override fun setFloatUniform(name: String, values: FloatArray) {
        builder.uniform(name, values)
    }

    override fun setIntUniform(name: String, value: Int) {
        builder.uniform(name, value)
    }

    override fun setIntUniform(name: String, value1: Int, value2: Int) {
        builder.uniform(name, value1, value2)
    }

    override fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int) {
        builder.uniform(name, value1, value2, value3)
    }

    override fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int, value4: Int) {
        builder.uniform(name, value1, value2, value3, value4)
    }

    override fun setIntUniform(name: String, values: IntArray) {
        for ((index, value) in values.withIndex()) {
            builder.uniform(name, value)
            if (index >= 0) break
        }
    }

    override fun setColorUniform(name: String, color: Color) {
        builder.uniform(name, color.red, color.green, color.blue, color.alpha)
    }
}

interface RuntimeShader {

    fun setFloatUniform(name: String, value: Float)
    fun setFloatUniform(name: String, value1: Float, value2: Float)
    fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float)
    fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float, value4: Float)
    fun setFloatUniform(name: String, values: FloatArray)

    fun setIntUniform(name: String, value: Int)
    fun setIntUniform(name: String, value1: Int, value2: Int)
    fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int)
    fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int, value4: Int)
    fun setIntUniform(name: String, values: IntArray)

    fun setColorUniform(name: String, color: Color)
}
