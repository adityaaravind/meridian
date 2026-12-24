package com.noop.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodChartTest {
    private val end = LocalDate.of(2026, 12, 24)
    private fun days(n: Int) = List(n) { end.minusDays(n - 1L - it).toString() }

    @Test
    fun aWeekHasABarPerDayAndAMissedDayStaysEmpty() {
        val (period, bars) = periodBars(listOf("2026-12-22", "2026-12-24"), listOf(60.0, 70.0))
        assertEquals(Period.Day, period)
        assertEquals(7, bars.size)
        assertEquals(70.0, bars.last().value!!, 0.0)
        assertNull(bars[5].value)
    }

    @Test
    fun longerSpansBecomeWeeksMonthsAndYearsWithEveryReadingCounted() {
        val (weekly, weeks) = periodBars(days(30), List(30) { it.toDouble() })
        assertEquals(Period.Week, weekly)
        assertEquals(end, weeks.last().to)
        assertEquals((23..29).average(), weeks.last().value!!, 1e-9)
        assertEquals(0.5, weeks.first().value!!, 1e-9)   // 30 days are four weeks and two days

        val (monthly, months) = periodBars(days(180), List(180) { 5.0 })
        assertEquals(Period.Month, monthly)
        assertTrue(months.size in 6..7 && months.all { it.value == 5.0 })
        assertEquals(Period.Year, periodBars(days(800), List(800) { 1.0 }).first)
    }

    @Test
    fun unreadableDaysAndValuesAreLeftOut() {
        assertTrue(periodBars(listOf("nope", "2026-12-24"), listOf(1.0, Double.NaN)).second.isEmpty())
    }

    @Test
    fun severalReadingsShareTheirBars() {
        val (period, rows) = sharedPeriodBars(listOf(listOf("2026-12-01" to 1.0, "2026-12-20" to 3.0), listOf("2026-12-10" to 5.0)))
        assertEquals(Period.Week, period)
        assertEquals(rows[0].map { it.from }, rows[1].map { it.from })
        assertEquals(listOf(1.0, null, 3.0), rows[0].map { it.value })
        assertEquals(listOf(null, 5.0, null), rows[1].map { it.value })
    }
}
