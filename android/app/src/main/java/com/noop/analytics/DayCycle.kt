package com.noop.analytics

/**
 * User-selectable ownership rule for additive daily metrics.
 *
 * Sleep and recovery values keep their night/wake-day semantics; this setting is for values accumulated
 * while awake, such as steps, energy and cardiovascular load.
 */
enum class DayCycleMode(val persistedValue: String) {
    SLEEP_ONSET("sleep_onset"),
    MIDNIGHT("midnight");

    companion object {
        fun fromPersisted(value: String?): DayCycleMode = entries.firstOrNull {
            it.persistedValue == value
        } ?: SLEEP_ONSET
    }
}

/** Where a day starts that no sleep opened. */
object DayCycleResolver {
    const val ABSOLUTE_MAX_OPEN_SECONDS = 40 * 3_600L

    /** Local time a new day has begun for someone who was not seen asleep, as on the Today page. */
    private const val DAY_ROLLOVER_SECONDS = 4 * 3_600L

    /**
     * The days that no main sleep opened, each with its local midnight, given the days that one did ([onsetByDay]).
     * A night without the strap must not leave the day before open: its steps, Effort and calories would hold the
     * next day as well, and that day would be empty. Between two sleeps every such day is known. After the last
     * sleep the first one waits for [ABSOLUTE_MAX_OPEN_SECONDS], as the wearer may still be awake or the night not
     * yet synced, and each later one for the morning.
     */
    fun daysWithoutSleep(onsetByDay: Map<String, Long>, now: Long, tzOffsetSeconds: Long): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        val known = onsetByDay.entries.filter { it.value <= now }.sortedBy { it.value }
        fun midnight(epochDay: Int) = epochDay * SleepStageTotals.SECONDS_PER_DAY - tzOffsetSeconds
        known.forEachIndexed { i, (day, onset) ->
            val first = (Baselines.isoEpochDay(day) ?: return@forEachIndexed) + 1
            val next = known.getOrNull(i + 1)
            val last = if (next != null) (Baselines.isoEpochDay(next.key) ?: return@forEachIndexed) - 1
            else Math.floorDiv(now + tzOffsetSeconds, SleepStageTotals.SECONDS_PER_DAY).toInt()
            for (d in first..last) {
                val start = midnight(d)
                val begun = when {
                    next != null -> start < next.value
                    d == first -> now >= onset + ABSOLUTE_MAX_OPEN_SECONDS
                    else -> now >= start + DAY_ROLLOVER_SECONDS
                }
                if (start > onset && begun) out[AnalyticsEngine.dayString(start, tzOffsetSeconds)] = start
            }
        }
        return out
    }
}
