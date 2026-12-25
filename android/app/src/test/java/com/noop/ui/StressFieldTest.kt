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

    @Test fun `a moment sits in its own half hour, so a gap stays a gap`() {
        val day = java.time.LocalDate.parse("2026-12-24").atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
        assertEquals(0, stressSlot(day + 6 * 3600, java.time.ZoneOffset.UTC))
        assertEquals(13, stressSlot(day + 12 * 3600 + 1800, java.time.ZoneOffset.UTC))
        assertEquals(STRESS_SLOTS - 1, stressSlot(day + 21 * 3600 + 1800, java.time.ZoneOffset.UTC))
    }

    @Test fun `the tensest hour is told in heart beats over the calm ones and only once there are enough hours`() {
        fun day(vararg bpm: Int) = com.noop.analytics.DaytimeStress.analyze(
            bpm.flatMapIndexed { h, b -> (0 until 360).map { com.noop.data.HrSample("t", 8 * 3600L + h * 3600L + it * 10L, b) } }, emptyList(),
        )
        org.junit.Assert.assertNull(stressPeak(day(60, 90, 70)))
        assertEquals(StressPeak(10 * 3600L, 29), stressPeak(day(60, 62, 90, 62)))
    }
}
