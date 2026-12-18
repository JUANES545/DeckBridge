package com.example.deckbridge.ui

import com.example.deckbridge.ui.hardware.padDropIndex
import com.example.deckbridge.ui.hardware.squarePadSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PadGeometryTest {
    @Test fun landscapeUsesHeightWhilePortraitUsesRemainingWidth() {
        // Available space after chrome, knob track and outer padding.
        assertEquals(115, squarePadSide(660, 360, 3, 3, 7, 52, 180))
        assertEquals(84, squarePadSide(267, 680, 3, 3, 7, 52, 180))
        assertEquals(90, squarePadSide(383, 540, 4, 4, 7, 52, 180))
        assertEquals(115, squarePadSide(660, 360, 4, 3, 7, 52, 180))
    }

    @Test fun allSupportedGridsKeepLastCellWholeAtFractionalDensities() {
        for (columns in 1..6) for (rows in 1..6) {
            for ((w, h) in listOf(1157 to 623, 671 to 946, 489 to 1112)) {
                val gap = 12
                val side = squarePadSide(w, h, columns, rows, gap, 84, 315)
                assertTrue(side in 84..315)
                val fits = columns * 84 + (columns - 1) * gap <= w && rows * 84 + (rows - 1) * gap <= h
                if (fits) {
                    assertTrue(side * columns + (columns - 1) * gap <= w)
                    assertTrue(side * rows + (rows - 1) * gap <= h)
                } else assertEquals(84, side)
            }
        }
    }

    @Test fun editorDragUsesTheSameSquareStrideOnBothAxes() {
        val stride = squarePadSide(379, Int.MAX_VALUE, 4, 3, 0, 56, 120)
        assertEquals(94, stride)
        assertEquals(11, padDropIndex(0, 4, 3, stride, 282f, 188f))
        assertEquals(0, padDropIndex(11, 4, 3, stride, -282f, -188f))
        assertEquals(5, padDropIndex(5, 4, 3, stride, 46f, -46f))
        assertNull(padDropIndex(3, 4, 3, stride, 94f, 0f))
        assertNull(padDropIndex(8, 4, 3, stride, 0f, 94f))
    }
}
