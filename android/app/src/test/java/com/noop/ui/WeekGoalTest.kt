package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WeekGoalTest {
    private val thursday = LocalDate.parse("2026-12-31")

    @Test fun `days to come and days without a reading stay open`() {
        val v = mapOf("2026-12-28" to 430.0, "2026-12-29" to 390.0, "2026-12-31" to 420.0, "2027-01-01" to 500.0)
        val g = weekGoal(thursday, 420.0) { v[it] }
        assertEquals(listOf(true, false, null, true, null, null, null), g.days)
        assertEquals(2, g.reached)
        assertEquals("nothing measured last week, so nothing is said about it", null, g.lastWeek)
    }

    @Test fun `last week counts Monday to Sunday`() {
        val v = mapOf("2026-12-20" to 9.0, "2026-12-21" to 9.0, "2026-12-27" to 9.0, "2026-12-24" to 1.0)
        assertEquals(2, weekGoal(thursday, 5.0) { v[it] }.lastWeek)
    }
}
