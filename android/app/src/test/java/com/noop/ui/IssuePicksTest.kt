package com.noop.ui

import org.robolectric.RuntimeEnvironment
import com.noop.alarm.SmartAlarmScheduler
import com.noop.alarm.SmartAlarmStore
import com.noop.data.MetricSeriesRow
import com.noop.data.AppleDaily
import java.time.LocalDate
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IssuePicksTest {
    private val kyiv = java.time.ZoneId.of("Europe/Kyiv")

    @Test
    fun chartTimesFollowTheChosenClock() {
        val start = java.time.ZonedDateTime.of(2026, 7, 10, 11, 0, 0, 0, kyiv).toEpochSecond()
        assertEquals("12 PM", chartTimeTicks(start, start + 5 * 3600, kyiv, uses24Hour = false).first().second)
        assertTrue(lineChartSelectionLabel(60.0, null, start + 4 * 3600, kyiv, uses24Hour = false).startsWith("3:00 PM"))
    }

    @Test
    fun aSkippedAlarmLeavesOutOneMorningOnly() {
        val store = SmartAlarmStore.from(RuntimeEnvironment.getApplication())
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 24, 22, 0, 0); set(Calendar.MILLISECOND, 0) }
        fun next() = SmartAlarmScheduler.nextDeadline(
            Calendar.getInstance().apply { timeInMillis = store.searchFromMs(now.timeInMillis) }, emptySet(), 30,
        ) { 6 * 60 + 30 }!!
        assertEquals(25, next().get(Calendar.DAY_OF_MONTH))
        store.skipUntilMs = next().timeInMillis
        assertEquals(26, next().get(Calendar.DAY_OF_MONTH))
        // Once that morning is over the skip has no effect left.
        now.add(Calendar.DAY_OF_MONTH, 3)
        assertEquals(28, next().get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun weekdaysAreAveragedMondayFirst() {
        val monday = LocalDate.of(2026, 12, 21)
        val week = weekdayAverages(listOf(monday to 40.0, monday.plusWeeks(1) to 60.0, monday.plusDays(6) to 80.0))
        assertEquals(listOf(50.0, null, null, null, null, null, 80.0), week)
    }

    @Test
    fun weightIsReadInTheReadersUnit() {
        assertEquals(72.5, parseWeightKg("72,5", UnitSystem.METRIC)!!, 1e-9)
        assertEquals(72.57, parseWeightKg("160", UnitSystem.IMPERIAL)!!, 0.01)
        assertNull(parseWeightKg("7", UnitSystem.METRIC))
        assertNull(parseWeightKg("", UnitSystem.METRIC))
    }

    @Test
    fun aTypedWeightWinsUntilANewerOneIsImported() {
        val own = listOf(MetricSeriesRow(WEIGHT_LOG, "2026-12-20", "weight", 70.0))
        fun imported(day: String) = listOf(AppleDaily("apple-health", day, weightKg = 75.0))
        assertEquals(70.0, latestWeightKg(imported("2026-12-20"), emptyList(), logged = own)!!, 1e-9)
        assertEquals(75.0, latestWeightKg(imported("2026-12-21"), emptyList(), logged = own)!!, 1e-9)
    }
}
