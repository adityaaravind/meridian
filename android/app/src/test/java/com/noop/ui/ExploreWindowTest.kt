package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ExploreWindowTest {
    /** A week is seven days, also when some of them have no reading. */
    @Test
    fun aWeekCountsDaysNotReadings() {
        assertEquals("2026-12-19", windowStart("2026-12-25", 7))
        assertEquals("2026-12-29", windowStart("2027-01-04", 7))
        assertEquals("", windowStart("not a day", 7))
    }
}
