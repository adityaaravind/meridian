package com.noop.ui

import com.noop.R
import com.noop.data.DailyMetric
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The figures behind the plan and bedtime cards. */
class HomeCardsTest {
    private fun at(text: String) = Instant.parse(text).epochSecond

    @Test fun `bedtime counts back need, debt and time to fall asleep`() {
        val plan = bedtimePlan(at("2026-12-24T07:00:00Z"), needMin = 480.0, debtMin = 30.0)
        assertEquals(at("2026-12-23T22:15:00Z"), plan.bedSec)
        assertEquals(510, plan.sleepMin)
        assertEquals("a night pays back an hour at most", 60, bedtimePlan(0, 480.0, 400.0).paybackMin)
        assertEquals("extra sleep does not shorten the next night", 480, bedtimePlan(0, 480.0, -90.0).sleepMin)
    }

    @Test fun `the wake time is the first morning alarm, or else the usual one`() {
        val evening = Instant.parse("2026-12-23T21:00:00Z")
        val seven = at("2026-12-24T07:00:00Z")
        assertEquals(seven, nextWakeSec(listOf(seven, seven + 3600, at("2026-12-24T18:00:00Z")), 380, evening, ZoneOffset.UTC))
        assertEquals(at("2026-12-24T06:20:00Z"), nextWakeSec(emptyList(), 380, evening, ZoneOffset.UTC))
        assertEquals("after midnight it is this morning", at("2026-12-24T06:20:00Z"), nextWakeSec(emptyList(), 380, Instant.parse("2026-12-24T01:00:00Z"), ZoneOffset.UTC))
        assertNull(nextWakeSec(emptyList(), null, evening, ZoneOffset.UTC))
    }

    @Test fun `the usual wake time ignores naps`() {
        val ends = listOf("2026-12-20T06:00:00Z", "2026-12-21T07:00:00Z", "2026-12-22T08:00:00Z", "2026-12-22T17:00:00Z").map(::at)
        assertEquals(7 * 60, usualWakeMinute(ends, ZoneOffset.UTC))
    }

    @Test fun `the plan follows Charge and says what is left`() {
        assertNull(PlanLevel.of(null))
        assertEquals(listOf(PlanLevel.Easy, PlanLevel.Steady, PlanLevel.Push), listOf(20.0, 50.0, 90.0).map { PlanLevel.of(it) })
        assertEquals(R.string.plan_to_go to 8, planNote(40.0, 48.0, 67.0))
        assertEquals(R.string.plan_reached, planNote(50.0, 48.0, 67.0).first)
        assertEquals(R.string.plan_over, planNote(80.0, 48.0, 67.0).first)
    }

    @Test fun `stress days run newest first and today matches the headline score`() {
        val days = (1..5).map { DailyMetric(deviceId = "t", day = "2026-12-1$it", restingHr = 50 + it, avgHrv = 80.0 - it) }
        val model = StressModel.build(days, mapOf("2026-12-15" to 2.5))!!
        val list = stressDays(model, days, LocalDate.parse("2026-12-15")) { it }
        assertEquals("2026-12-15", list.first().label)
        assertEquals(model.score, list.first().score, 0.0)
        assertEquals(55, list.first().restingHr)
        assertNull("the oldest day has nothing before it", list.last().usual)
    }
}
