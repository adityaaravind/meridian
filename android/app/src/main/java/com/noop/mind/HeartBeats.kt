package com.noop.mind

import com.noop.data.MetricSeriesRow
import com.noop.data.WhoopRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The strap stores one pulse reading per second, so a second at 60 bpm holds one beat. */
fun beatsFromBpmSum(bpmSum: Long): Double = bpmSum / 60.0

/** Heartbeats and seconds with a pulse, per local day since the first reading. */
data class HeartDays(val beats: Map<LocalDate, Double>, val seconds: Double) {
    val first: LocalDate? = beats.keys.minOrNull()
    val total: Double = beats.values.sum()
}

/** Counts heartbeats from the stored pulse. Finished days are kept in the metric series, so the total stays quick to read. */
object HeartBeats {
    /** The strap hands over old data late, so this many days are counted again each time. */
    private const val RECOUNT_DAYS = 14L

    /** The days to read from the raw pulse: every day without a stored count, and the last [recount]. */
    internal fun daysToCount(first: LocalDate, today: LocalDate, stored: Set<LocalDate>, recount: Long = RECOUNT_DAYS): List<LocalDate> =
        generateSequence(first) { it.plusDays(1) }.takeWhile { it <= today }
            .filter { it !in stored || it > today.minusDays(recount) }.toList()

    suspend fun load(repo: WhoopRepository, strapId: String, today: LocalDate, zone: ZoneId, recount: Long = RECOUNT_DAYS): HeartDays {
        val first = repo.firstHeartTs(strapId)?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() } ?: return HeartDays(emptyMap(), 0.0)
        val source = "noop-heart:$strapId"
        suspend fun stored(key: String) = repo.metricSeries(source, key, first.toString(), today.toString()).associate { LocalDate.parse(it.day) to it.value }
        val beats = stored("beats").toMutableMap()
        val seconds = stored("seconds").toMutableMap()
        val rows = ArrayList<MetricSeriesRow>()
        for (day in daysToCount(first, today, beats.keys.intersect(seconds.keys), recount)) {
            val sum = repo.heartSecondsBpm(strapId, day.atStartOfDay(zone).toEpochSecond(), day.plusDays(1).atStartOfDay(zone).toEpochSecond())
            beats[day] = beatsFromBpmSum(sum.bpmSum)
            seconds[day] = sum.secs.toDouble()
            rows += MetricSeriesRow(source, day.toString(), "beats", beats.getValue(day))
            rows += MetricSeriesRow(source, day.toString(), "seconds", seconds.getValue(day))
        }
        repo.upsertMetricSeries(rows)
        return HeartDays(beats, seconds.values.sum())
    }
}
