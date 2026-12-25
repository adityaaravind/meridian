package com.noop.ui

import com.noop.data.DailyMetric
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import com.noop.widget.StressPoint
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Made-up numbers for the out-of-focus cards ([ExampleCard]) that show what a page will look like. They exist only
 * while such a card is on screen: nothing here is stored or mixed with what the strap measured.
 */
internal object Example {
    private fun wave(i: Int, size: Double) = sin(i * 1.7) * size + sin(i * 0.6) * size / 2

    fun days(count: Int = 14): List<DailyMetric> = (1..count).map { i ->
        val deep = 88 + wave(i, 12.0)
        val rem = 104 + wave(i + 3, 16.0)
        val light = 246 + wave(i + 5, 24.0)
        DailyMetric(
            deviceId = "example", day = LocalDate.now().minusDays((count - i).toLong()).toString(),
            totalSleepMin = deep + rem + light, efficiency = 91.0, deepMin = deep, remMin = rem, lightMin = light, disturbances = 7,
            restingHr = (55 - wave(i, 3.0)).roundToInt(), avgHrv = 62 + wave(i, 9.0), recovery = 66 + wave(i, 14.0), strain = 48 + wave(i + 2, 18.0),
            spo2Pct = 97.0, skinTempDevC = wave(i, 0.2), respRateBpm = 14.6 + wave(i, 0.4), steps = (8200 + wave(i, 2100.0)).roundToInt(), activeKcalEst = 2300 + wave(i, 200.0),
        )
    }

    /** Eight hours from eleven, in five rounds of light, deep, light and REM. */
    fun night(): SleepSession {
        val bed = LocalDate.now().minusDays(1).atTime(23, 8).atZone(ZoneId.systemDefault()).toEpochSecond()
        var at = bed
        val rounds = listOf(listOf(34, 38, 16, 10, 4), listOf(30, 27, 18, 20, 3), listOf(38, 14, 14, 26, 6), listOf(36, 9, 12, 30, 5), listOf(30, 0, 18, 28, 8))
        val stages = listOf("light", "deep", "light", "rem", "wake")
        val json = rounds.flatMap { r -> r.mapIndexedNotNull { i, min -> if (min == 0) null else """{"start":$at,"end":${at + min * 60},"stage":"${stages[i]}"}""".also { at += min * 60 } } }
        return SleepSession(deviceId = "example", startTs = bed, endTs = at, efficiency = 91.0, restingHr = 54, avgHrv = 64.0, stagesJSON = json.joinToString(",", "[", "]"))
    }

    fun sleep(): SleepModel? {
        val days = days()
        val night = night()
        return buildSleepModel(days, night, selectedDay = days.last().day, sessions = listOf(night))
    }

    /** One reading each half hour from six in the morning: calm, a tense stretch late in the morning, calm again. */
    fun stress(): List<StressPoint> {
        val from = LocalDate.now().atTime(6, 0).atZone(ZoneId.systemDefault()).toEpochSecond()
        return (0..31).map { i -> StressPoint(from + i * 1800L, (0.9 + 1.3 * sin(i / 31.0 * PI * 2.4) + wave(i, 0.35)).coerceIn(0.2, 2.8)) }
    }

    /** Beats per minute, every two hours of a day. */
    val heart = listOf(58.0, 54.0, 52.0, 61.0, 78.0, 84.0, 96.0, 81.0, 88.0, 132.0, 92.0, 74.0)

    fun workouts(): List<WorkoutRow> {
        val now = System.currentTimeMillis() / 1000
        return listOf("Running" to 41, "Strength" to 52, "Running" to 36, "Cycling" to 64, "Strength" to 48).mapIndexed { i, (sport, min) ->
            val start = now - i * 2 * 86_400L
            WorkoutRow(
                deviceId = "example", startTs = start, endTs = start + min * 60L, sport = sport, source = "manual", durationS = min * 60.0, energyKcal = min * 9.0,
                avgHr = 138, maxHr = 171, strain = 52 + wave(i, 12.0), zonesJSON = """{"zone1":12,"zone2":28,"zone3":34,"zone4":20,"zone5":6}""",
            )
        }
    }
}
