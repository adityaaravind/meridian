package com.noop.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissingHistoryTest {
    private val now = 1_800_000_000L
    private fun missing(noHistory: Boolean = true, live: Boolean = true, hoursAgo: Long = 48) =
        historyMissing(noHistory, live, now - hoursAgo * 3600, now)

    @Test fun `a worn strap that stored nothing for two days is reported`() = assertTrue(missing())
    @Test fun `history that still arrives is not`() = assertFalse(missing(noHistory = false))
    @Test fun `a strap on the table is not`() = assertFalse(missing(live = false))
    @Test fun `a few quiet hours are not`() = assertFalse(missing(hoursAgo = 11))
    @Test fun `an unknown start is not`() = assertFalse(historyMissing(true, true, 0, now))
}
