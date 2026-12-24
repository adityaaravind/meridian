package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stress day field: a dot's height is the level, and its colour is that same height. */
class StressFieldTest {
    @Test fun `height follows the level and a calm reading still shows`() {
        assertEquals(1, stressRows(0.0))
        assertEquals(3, stressRows(1.0))
        assertEquals(6, stressRows(2.0))
        assertEquals(STRESS_ROWS, stressRows(3.0))
        assertEquals(STRESS_ROWS, stressRows(9.0))
    }

    @Test fun `every row takes the colour of its own band`() {
        val rows = (0 until STRESS_ROWS).map { StressRamp.color((it + 0.5) * 3 / STRESS_ROWS) }
        assertEquals("the floor must be blue", true, rows.first().blue > rows.first().red)
        assertEquals("the top must be orange", true, rows.last().red > rows.last().blue)
        assertEquals(STRESS_ROWS, rows.distinct().size)
    }

    @Test fun `a short day leaves room for the rest of it`() {
        assertTrue(stressSlots(4) > 4)
        assertEquals(40, stressSlots(40))
    }
}
