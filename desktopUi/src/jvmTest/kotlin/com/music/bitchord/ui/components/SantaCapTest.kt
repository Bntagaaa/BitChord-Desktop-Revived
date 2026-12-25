package com.music.bitchord.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.Month

class SantaCapTest {

    @Test
    fun `isHolidaySeason spans December 1 through January 6`() {
        assertFalse(isHolidaySeason(LocalDate.of(2026, Month.NOVEMBER, 30)))
        assertTrue(isHolidaySeason(LocalDate.of(2026, Month.DECEMBER, 1)))
        assertTrue(isHolidaySeason(LocalDate.of(2026, Month.DECEMBER, 25)))
        assertTrue(isHolidaySeason(LocalDate.of(2026, Month.DECEMBER, 31)))
        assertTrue(isHolidaySeason(LocalDate.of(2027, Month.JANUARY, 1)))
        assertTrue(isHolidaySeason(LocalDate.of(2027, Month.JANUARY, 6)))
        assertFalse(isHolidaySeason(LocalDate.of(2027, Month.JANUARY, 7)))
    }
}
