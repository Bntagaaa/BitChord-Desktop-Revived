package com.music.bitchord.desktop

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The sleep timer's two modes and the boundary between them.
 *
 * A timer that quietly does not run is indistinguishable from one that has not
 * fired yet, so its state has to be checkable rather than watched.
 */
class DesktopSleepTimerTest {

    private val originalFadeOut = DesktopSleepTimer.fadeOutEnabled.value

    @AfterTest
    fun tearDown() {
        DesktopSleepTimer.cancel()
        DesktopSleepTimer.setFadeOutEnabled(originalFadeOut)
    }

    @Test
    fun nothingIsSetUntilSomethingStartsIt() {
        DesktopSleepTimer.cancel()
        assertNull(DesktopSleepTimer.minutes.value)
        assertNull(DesktopSleepTimer.remainingMs())
        assertFalse(DesktopSleepTimer.afterTrack.value)
        assertFalse(DesktopSleepTimer.isExpired())
    }

    @Test
    fun aDurationCountsDownFromWhatWasAsked() {
        DesktopSleepTimer.start(30)
        assertEquals(30, DesktopSleepTimer.minutes.value)
        val remaining = DesktopSleepTimer.remainingMs()!!
        // Within a second of the full half hour, and never over it.
        assertTrue(remaining in 29 * 60_000L..30 * 60_000L, "remaining was $remaining")
        assertFalse(DesktopSleepTimer.isExpired())
    }

    @Test
    fun theTwoModesDisplaceEachOther() {
        // Both at once has no meaning: one stops at a time, the other at the end
        // of the track, and the UI shows a single line either way.
        DesktopSleepTimer.start(15)
        DesktopSleepTimer.startAfterTrack()
        assertTrue(DesktopSleepTimer.afterTrack.value)
        assertNull(DesktopSleepTimer.minutes.value)
        assertNull(DesktopSleepTimer.remainingMs())

        DesktopSleepTimer.start(15)
        assertFalse(DesktopSleepTimer.afterTrack.value)
        assertEquals(15, DesktopSleepTimer.minutes.value)
    }

    @Test
    fun cancellingClearsBoth() {
        DesktopSleepTimer.startAfterTrack()
        DesktopSleepTimer.cancel()
        assertFalse(DesktopSleepTimer.afterTrack.value)
        assertNull(DesktopSleepTimer.minutes.value)
    }

    @Test
    fun aTimerOfNoLengthIsRefusedRatherThanFiringAtOnce() {
        assertFailsWith<IllegalArgumentException> { DesktopSleepTimer.start(0) }
        assertFailsWith<IllegalArgumentException> { DesktopSleepTimer.start(-5) }
    }

    @Test
    fun everyPresetIsAUsableDuration() {
        assertEquals(listOf(15, 30, 45, 60), DesktopSleepTimer.presets)
        DesktopSleepTimer.presets.forEach { DesktopSleepTimer.start(it) }
    }

    @Test
    fun `calculateFadeVolume keeps full volume when disabled or outside window`() {
        assertEquals(1.0f, DesktopSleepTimer.calculateFadeVolume(45_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(1.0f, DesktopSleepTimer.calculateFadeVolume(30_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(1.0f, DesktopSleepTimer.calculateFadeVolume(15_000L, fadeOutEnabled = false), 0.001f)
    }

    @Test
    fun `calculateFadeVolume fades linearly during last thirty seconds`() {
        assertEquals(0.5f, DesktopSleepTimer.calculateFadeVolume(15_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.25f, DesktopSleepTimer.calculateFadeVolume(7_500L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.0f, DesktopSleepTimer.calculateFadeVolume(0L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.0f, DesktopSleepTimer.calculateFadeVolume(-100L, fadeOutEnabled = true), 0.001f)
    }

    @Test
    fun `currentFadeMultiplier returns full gain when idle or fade disabled`() {
        DesktopSleepTimer.cancel()
        assertEquals(1.0f, DesktopSleepTimer.currentFadeMultiplier(), 0.001f)

        DesktopSleepTimer.start(15)
        DesktopSleepTimer.setFadeOutEnabled(false)
        assertEquals(1.0f, DesktopSleepTimer.currentFadeMultiplier(), 0.001f)

        DesktopSleepTimer.setFadeOutEnabled(true)
        assertEquals(1.0f, DesktopSleepTimer.currentFadeMultiplier(), 0.001f)
    }
}
