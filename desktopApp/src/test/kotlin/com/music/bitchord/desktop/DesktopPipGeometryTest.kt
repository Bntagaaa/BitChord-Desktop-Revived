package com.music.bitchord.desktop

import java.awt.Dimension
import java.awt.Insets
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopPipGeometryTest {
    private val noDecorations = Insets(0, 0, 0, 0)
    private val workArea = Rectangle(0, 0, 1920, 1040)

    @Test
    fun correctedContentKeepsTheSquareMinimumAtFractionalScales() {
        for ((density, client) in listOf(
            1.25f to Dimension(375, 375),
            1.5f to Dimension(450, 450),
            1.75f to Dimension(525, 525),
            2f to Dimension(600, 600),
        )) {
            assertEquals(
                Dimension(client.width, client.height),
                DesktopPipGeometry.minimumSize(density, 1.0, 1.0, noDecorations, workArea),
            )
        }
    }

    @Test
    fun nativeScalingIsNotAppliedTwiceAndCompactUsesCompactMinimumHeight() {
        val square = Dimension(300, 300)
        assertEquals(square, DesktopPipGeometry.minimumSize(1f, 1.0, 1.0, noDecorations, workArea))
        assertEquals(square, DesktopPipGeometry.minimumSize(2f, 2.0, 2.0, noDecorations, workArea))
        assertEquals(square, DesktopPipGeometry.minimumSize(1.5f, 1.5, 1.5, noDecorations, workArea))
        assertEquals(
            Dimension(300, 158),
            DesktopPipGeometry.minimumSize(1f, 1.0, 1.0, noDecorations, workArea, compact = true),
        )
    }

    @Test
    fun minimumNeverExceedsTheAvailableMonitorWorkArea() {
        assertEquals(
            Dimension(500, 280),
            DesktopPipGeometry.minimumSize(2f, 1.0, 1.0, noDecorations, Rectangle(-500, 0, 500, 280)),
        )
    }

    @Test
    fun clampExpandedYKeepsBottomDrawerOnScreen() {
        assertEquals(382, DesktopPipGeometry.clampExpandedY(500, 658, workArea))
        assertEquals(100, DesktopPipGeometry.clampExpandedY(100, 658, workArea))
    }
}
