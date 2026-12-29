package com.noop.analytics

import com.noop.data.GravitySample
import com.noop.data.HrSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The strap's own state (0 wake, 1 still, 2 asleep, 3 up) decides where a still stretch turns into sleep. */
class SleepStagerBandOnsetTest {
    private val t0 = 1_749_513_600L + 22 * 3600L
    private fun run(min: Int) = SleepStager.Period("sleep", t0, t0 + min * 60L)

    /** One reading a second: pairs of minutes and state, one after the other. */
    private fun band(vararg parts: Pair<Int, Int>): List<Pair<Long, Int>> {
        var t = t0
        return parts.flatMap { (min, state) -> List(min * 60) { (t++) to state } }
    }

    @Test
    fun `lying awake before sleep is not sleep`() {
        // 90 min awake with a still spell in it, 17 min still, then asleep: starts with the last still stretch.
        val b = band(60 to 0, 20 to 1, 10 to 0, 17 to 1, 360 to 2)
        assertEquals(t0 + 90 * 60, SleepStager.bandCorrectedRun(run(467), b)!!.start)
    }

    @Test
    fun `a long still stretch counts for twenty minutes at most`() {
        assertEquals(t0 + 40 * 60, SleepStager.bandCorrectedRun(run(360), band(60 to 1, 300 to 2))!!.start)
    }

    @Test
    fun `a few minutes asleep do not begin the night`() {
        assertEquals(t0 + 35 * 60, SleepStager.bandCorrectedRun(run(335), band(20 to 0, 5 to 2, 10 to 0, 300 to 2))!!.start)
    }

    @Test
    fun `an evening on the sofa is no night`() {
        assertNull(SleepStager.bandCorrectedRun(run(90), band(70 to 0, 20 to 1)))
    }

    @Test
    fun `a run is left alone when the strap proves nothing`() {
        val p = run(300)
        assertEquals("no states, as on a WHOOP 4.0", p, SleepStager.bandCorrectedRun(p, emptyList()))
        assertEquals("states for a part of the run only", p, SleepStager.bandCorrectedRun(p, band(100 to 0, 100 to 2)))
        assertEquals("a field stuck on awake", p, SleepStager.bandCorrectedRun(p, band(300 to 0)))
        assertEquals("still for most of it, never asleep", p, SleepStager.bandCorrectedRun(p, band(100 to 0, 200 to 1)))
        assertEquals("asleep from the start", p, SleepStager.bandCorrectedRun(p, band(200 to 2, 100 to 3)))
    }

    @Test
    fun `the detected night starts, and is measured, from the corrected start`() {
        val n = 467 * 60
        val still = List(n) { GravitySample(deviceId = "t", ts = t0 + it, x = 0.0, y = 0.0, z = 1.0) }
        val hr = List(n) { HrSample(deviceId = "t", ts = t0 + it, bpm = if (it < 90 * 60) 66 else 56) }
        val b = band(80 to 0, 10 to 0, 17 to 1, 360 to 2)
        val before = SleepStager.detectSleep(hr = hr, gravity = still).single()
        val after = SleepStager.detectSleep(hr = hr, gravity = still, bandSleepState = b).single()
        assertEquals(t0, before.start)
        assertEquals(t0 + 90 * 60, after.start)
        assertEquals(after.start, after.stages.first().start)
        assertEquals(before.end, after.end)
        assertTrue(SleepStager.detectSleep(hr = hr, gravity = still, bandSleepState = band(400 to 0, 67 to 1)).isEmpty())
    }

    @Test
    fun `the strap saying awake stops the nap question`() {
        assertTrue(NapDetector.bandSaysAwake(List(600) { 0 } + List(300) { 1 }))
        assertFalse(NapDetector.bandSaysAwake(List(600) { 0 } + List(300) { 2 }))
        assertFalse(NapDetector.bandSaysAwake(List(300) { 0 } + List(600) { 1 }))
        assertFalse(NapDetector.bandSaysAwake(emptyList()))
    }
}
