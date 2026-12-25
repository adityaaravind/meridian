package com.noop.ui

import com.noop.ui.IntervalPhase.*
import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalTimerTest {
    private fun at(elapsed: Int) = intervalAt(elapsed, work = 30, rest = 15, rounds = 2)

    @Test fun `work and rest take turns and the last round has no rest`() {
        assertEquals(IntervalAt(Work, 1, 30), at(0))
        assertEquals(IntervalAt(Work, 1, 1), at(29))
        assertEquals(IntervalAt(Rest, 1, 15), at(30))
        assertEquals(IntervalAt(Work, 2, 30), at(45))
        assertEquals(IntervalAt(Done, 2, 0), at(75))
        assertEquals(75, intervalTotal(30, 15, 2))
    }

    @Test fun `every change has its own buzz and nothing buzzes twice`() {
        val buzzes = (0..75).associateWith { intervalBuzz(if (it == 0) null else at(it - 1), at(it)) }.filterValues { it > 0 }
        assertEquals(mapOf(0 to 3, 27 to 1, 28 to 1, 29 to 1, 30 to 1, 42 to 1, 43 to 1, 44 to 1, 45 to 3, 72 to 1, 73 to 1, 74 to 1, 75 to 5), buzzes)
        assertEquals(0, intervalBuzz(at(28), at(28)))
    }
}
