package com.noop.ui

import com.noop.R
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveSessionVerdictTest {
    @Test fun `the verdict names what took most of the time`() {
        assertEquals(R.string.pace_v_short, liveSessionVerdict(50.0, 5.0, 0.0))
        assertEquals(R.string.pace_v_good, liveSessionVerdict(700.0, 200.0, 100.0))
        assertEquals(R.string.pace_v_mixed, liveSessionVerdict(500.0, 300.0, 200.0))
        assertEquals(R.string.pace_v_easy, liveSessionVerdict(300.0, 500.0, 200.0))
        assertEquals(R.string.pace_v_hot, liveSessionVerdict(300.0, 200.0, 500.0))
    }
}
