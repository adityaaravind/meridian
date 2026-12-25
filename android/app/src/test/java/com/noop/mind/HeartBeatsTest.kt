package com.noop.mind

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HeartBeatsTest {
    @Test
    fun sixtySecondsAtSixtyBpmIsSixtyBeats() {
        assertEquals(60.0, beatsFromBpmSum(60L * 60L), 0.0)
    }

    @Test
    fun noSecondsIsZero() {
        assertEquals(0.0, beatsFromBpmSum(0L), 0.0)
    }

    @Test
    fun daysAddUpToTheTotal() {
        val first = LocalDate.of(2026, 3, 1)
        val days = HeartDays(mapOf(first.plusDays(1) to 80_000.0, first to 50_000.0), 90_000.0)
        assertEquals(130_000.0, days.total, 0.0)
        assertEquals(first, days.first)
    }

    @Test
    fun oldDaysAreReadOnceAndRecentOnesAgain() {
        val first = LocalDate.of(2026, 3, 1)
        val today = first.plusDays(29)
        val stored = (0L..29L).map { first.plusDays(it) }.toSet()
        assertEquals((16L..29L).map { first.plusDays(it) }, HeartBeats.daysToCount(first, today, stored))
        assertEquals(listOf(today.minusDays(1), today), HeartBeats.daysToCount(first, today, stored, recount = 2))
        // A day that arrived with an import has no stored count yet.
        assertEquals(first.plusDays(3), HeartBeats.daysToCount(first, today, stored - first.plusDays(3)).first())
        assertEquals(listOf(first), HeartBeats.daysToCount(first, first, emptySet()))
    }
}
