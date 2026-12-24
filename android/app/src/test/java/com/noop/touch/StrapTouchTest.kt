package com.noop.touch

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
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

    @Test
    fun everyPatternCanBeToldApartOnTheWrist() {
        BuzzPattern.entries.forEach { p -> assertTrue(p.name, p.steps.zipWithNext().all { (a, b) -> b.first - a.first >= 600 }) }
        assertEquals(BuzzPattern.entries.size, BuzzPattern.entries.map { it.steps }.toSet().size)
    }

    @Test
    fun aChoiceFromAnOlderVersionStillCounts() {
        listOf("NONE", "BUZZ_BACK", "MARK_MOMENT", "SLEEP_MARK", "HAPTIC_CLOCK").forEach { assertEquals(it, DoubleTapAction.fromRaw(it).name) }
        assertEquals(DoubleTapAction.NONE, DoubleTapAction.fromRaw("gone"))
    }
}
