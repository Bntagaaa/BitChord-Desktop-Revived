package com.music.bitchord.data.lyrics

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KuGouInstrumentalTest {

    @Test
    fun `rejects instrumental notice lines`() {
        val lines = listOf(
            LyricLine(0L, "纯音乐，请欣赏"),
            LyricLine(5_000L, ""),
        )
        assertTrue(KuGou.isInstrumentalNotice(lines))
    }

    @Test
    fun `keeps real lyrics`() {
        val lines = listOf(
            LyricLine(0L, "纯音乐，请欣赏"),
            LyricLine(10_000L, "Hello world"),
        )
        assertFalse(KuGou.isInstrumentalNotice(lines))
    }
}
