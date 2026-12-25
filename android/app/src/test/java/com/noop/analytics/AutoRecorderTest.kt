package com.noop.analytics

import com.noop.data.SleepSession
import com.noop.data.StepSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRecorderTest {
    private val t0 = 1_766_570_000L

    /** One sample a second: the label, and how many ticks the counter moved. */
    private class Tape(start: Long) {
        val samples = ArrayList<StepSample>()
        private var ts = start
        private var counter = 65_000
        fun add(seconds: Int, label: Int, ticks: (Int) -> Int) = apply {
            repeat(seconds) { i ->
                counter = (counter + ticks(i)) and 0xFFFF
                samples += StepSample("s", ts++, counter, label)
            }
        }
        fun still(seconds: Int) = add(seconds, 0) { 0 }
        fun walk(seconds: Int) = add(seconds, 1) { if (it % 5 == 4) 0 else 2 }
    }

    private fun find(t: Tape, page: Int = 1_000) = WalkFinder().also { f -> t.samples.chunked(page).forEach(f::accept) }.finish()

    @Test
    fun aWalkIsFoundOnceWithItsTimesAndSteps() {
        val t = Tape(t0).still(300).walk(900).still(300)
        val w = find(t).single()
        assertEquals(t0 + 300, w.start)
        assertEquals(t0 + 300 + 898, w.end)
        assertEquals(900 / 5 * 4 * 2, w.steps)
        assertFalse(w.running)
        // How the samples are cut into pages must not matter, nor may the counter's overflow, which this walk passes.
        assertEquals(find(t), find(t, 7))
    }

    @Test
    fun aRedLightDoesNotEndAWalkAndALongStopDoes() {
        assertEquals(1, find(Tape(t0).still(5).walk(400).still(60).walk(400).still(200)).size)
        assertEquals(0, find(Tape(t0).still(5).walk(400).still(200).walk(400).still(200)).size)
    }

    @Test
    fun housekeepingIsNoWalk() {
        assertEquals(0, find(Tape(t0).also { t -> repeat(40) { t.walk(10).still(30) } }.still(200)).size)
    }

    @Test
    fun oneThatStillGoesOnWaits() {
        assertEquals(0, find(Tape(t0).still(5).walk(900)).size)
    }

    @Test
    fun handMovementsWithoutALabelNeverCount() {
        assertEquals(0, find(Tape(t0).still(5).add(1_200, 0) { 2 }.still(200)).size)
    }

    @Test
    fun aRunIsARun() {
        assertTrue(find(Tape(t0).still(5).add(900, 2) { 3 }.still(200)).single().running)
    }

    @Test
    fun aWalkTakesNoTimeThatIsTakenAndNoneAsleep() {
        assertFalse(AutoRecorder.free(100, 200, listOf(150L to 160L)))
        assertTrue(AutoRecorder.free(100, 200, listOf(200L to 300L)))
        val night = listOf(SleepSession(deviceId = "s", startTs = 0, endTs = 1_000))
        assertTrue(AutoRecorder.sleeping(300, 900, night))
        assertFalse("getting up", AutoRecorder.sleeping(990, 1_800, night))
    }

    @Test
    fun washingUpIsNoExercise() {
        assertTrue("dishes", AutoRecorder.effortShare(90, 55, 188.0) < AutoRecorder.ASK_FROM)
        assertTrue("a ride", AutoRecorder.effortShare(125, 55, 188.0) >= AutoRecorder.SURE_FROM)
        assertEquals(0.0, AutoRecorder.effortShare(90, 60, 50.0), 0.0)
    }

    @Test
    fun aNapNeedsTheStrapToAgree() {
        assertTrue(NapDetector.bandSaysAsleep(List(100) { if (it < 80) 2 else 1 }))
        assertFalse(NapDetector.bandSaysAsleep(List(100) { if (it < 50) 2 else 1 }))
        assertFalse(NapDetector.bandSaysAsleep(emptyList()))
    }
}
