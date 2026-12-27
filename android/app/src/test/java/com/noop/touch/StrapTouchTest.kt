package com.noop.touch

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrapTouchTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(s: String): Instant = LocalDateTime.parse(s).atZone(zone).toInstant()
    private fun next(now: String, every: Int, from: Int, to: Int) = nextChime(at(now), zone, every, from * 60, to * 60)

    @Test
    fun theHourBuzzStaysInsideItsHours() {
        assertEquals(at("2026-12-24T11:00"), next("2026-12-24T10:20", 60, 9, 21))
        assertEquals(at("2026-12-24T10:30"), next("2026-12-24T10:20", 30, 9, 21))
        // On the hour itself the next one is meant, or it would buzz twice.
        assertEquals(at("2026-12-24T12:00"), next("2026-12-24T11:00", 60, 9, 21))
        assertEquals(at("2026-12-25T09:00"), next("2026-12-24T21:00", 60, 9, 21))
    }

    @Test
    fun hoursMayPassMidnight() {
        assertEquals(at("2026-12-25T00:00"), next("2026-12-24T23:10", 60, 22, 2))
        assertEquals(at("2026-12-25T22:00"), next("2026-12-25T02:00", 60, 22, 2))
    }

    /** The strap drops a buzz that arrives while the last one still runs. */
    private fun noneIsSwallowed(steps: List<Pair<Int, Int>>) = steps.zipWithNext().all { (a, b) -> b.first - a.first >= TouchTalk.busyMs(a.second) }

    @Test
    fun everyPatternCanBeToldApartOnTheWrist() {
        BuzzPattern.entries.forEach { p -> assertTrue(p.name, noneIsSwallowed(p.steps)) }
        assertTrue(noneIsSwallowed(TouchTalk.breathe))
        assertEquals(BuzzPattern.entries.size, BuzzPattern.entries.map { it.steps }.toSet().size)
    }

    /** A buzz that counted as a double tap would start the next answer, and so on without end. */
    @Test
    fun aBuzzIsNotADoubleTap() {
        val quiet = 100_000L
        assertFalse(TouchTalk.meant(quiet - 500, quiet, 0, true))
        assertFalse(TouchTalk.meant(quiet + 1_000, quiet, 0, true))
        assertTrue(TouchTalk.meant(quiet + TouchTalk.ECHO_MS, quiet, 0, true))
    }

    /** Whatever goes wrong, answers to double taps end by themselves. */
    @Test
    fun answersEndByThemselves() {
        var before = emptyList<Long>()
        val given = (0L until 60_000L step 4_000L).count { now -> TouchTalk.mayAnswer(now, before).also { if (it) before = before + now } }
        assertEquals(TouchTalk.ANSWERS, given)
        assertTrue(TouchTalk.mayAnswer(200_000, before))
    }

    @Test
    fun theLimitHoldsBackAFloodAndNothingElse() {
        val flood = BuzzLimit()
        assertTrue((0 until 1_000).sumOf { if (flood.allows(it * 10L, 2)) 2L else 0L } <= BuzzLimit.MOST)
        // A wake alarm for a minute, the longest answer, and a minute of breathing all play in full.
        fun plays(steps: List<Pair<Int, Int>>) = BuzzLimit().let { l -> steps.all { (at, loops) -> l.allows(at.toLong(), loops) } }
        assertTrue(plays((0 until 10).flatMap { t -> BuzzPattern.Rising.steps.map { (at, n) -> at + t * StrapTouch.WAKE_EVERY_MS.toInt() to n } }))
        for (minute in 0 until 24 * 60) assertTrue(plays(TouchTalk.steps(TouchTalk.clock(minute))))
        assertTrue(plays(TouchTalk.breathe))
    }

    @Test
    fun puttingTheStrapOnIsNotADoubleTap() {
        assertFalse(TouchTalk.meant(50_000, 0, 48_000, true))
        assertFalse(TouchTalk.meant(50_000, 0, 10_000, false))
        assertTrue(TouchTalk.meant(50_000, 0, 10_000, true))
        assertTrue(TouchTalk.meant(3_000, 0, 0, true))
    }

    @Test
    fun theWakeAlarmNeverBuzzesIntoItsOwnLastBuzz() {
        val (start, loops) = BuzzPattern.Rising.steps.last()
        assertTrue(start + TouchTalk.busyMs(loops) < StrapTouch.WAKE_EVERY_MS)
    }

    @Test
    fun aChoiceFromAnOlderVersionStillCounts() {
        listOf("NONE", "BUZZ_BACK", "MARK_MOMENT", "SLEEP_MARK", "HAPTIC_CLOCK").forEach { assertEquals(it, DoubleTapAction.fromRaw(it).name) }
        assertEquals(DoubleTapAction.NONE, DoubleTapAction.fromRaw("gone"))
    }

    @Test
    fun aNumberIsLongFivesThenShortOnes() {
        fun loops(vararg n: Int) = TouchTalk.steps(n.toList()).map { it.second }
        assertEquals(listOf(4, 1, 1), loops(7))
        assertEquals(listOf(4, 1, 1, 1, 1), loops(6, 3))
        assertEquals(listOf(4, 4), loops(10))
        assertEquals(listOf(TouchTalk.NOTHING), loops(0))
        for (n in 1..20) assertTrue("$n", noneIsSwallowed(TouchTalk.steps(listOf(n, 3))))
    }

    @Test
    fun hoursAndTheClockComeInQuarters() {
        assertEquals(listOf(6, 3), TouchTalk.hours(6 * 60 + 43))
        assertEquals(listOf(7, 0), TouchTalk.hours(6 * 60 + 55))
        assertEquals(listOf(12, 1), TouchTalk.clock(12))
        assertEquals(listOf(3, 0), TouchTalk.clock(14 * 60 + 55))
        assertEquals(listOf(12, 0), TouchTalk.clock(23 * 60 + 58))
    }

    @Test
    fun practiceAlwaysOffersTheRightNumberOnce() = (1..10).forEach { n ->
        TouchTalk.choices(n).let { assertEquals(3, it.toSet().size); assertTrue(n in it) }
    }
}
