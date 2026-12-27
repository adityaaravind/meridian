package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class DayCycleResolverTest {
    @Test fun sleepOnsetIsTheDefaultPersistedMode() {
        assertEquals(DayCycleMode.SLEEP_ONSET, DayCycleMode.fromPersisted(null))
        assertEquals(DayCycleMode.SLEEP_ONSET, DayCycleMode.fromPersisted("unknown"))
    }

    private val h = 3_600L

    /** Sleep onsets by wake day, as hours since 1970-01-01 00:00 local, at UTC-6. */
    private fun withoutSleep(now: Long, vararg onsets: Pair<String, Long>): Map<String, Long> =
        DayCycleResolver.daysWithoutSleep(onsets.associate { it.first to (it.second + 6) * h }, (now + 6) * h, -6 * h)
            .mapValues { it.value / h - 6 }

    @Test fun aNightWithoutTheStrapGivesTheNextDayItsOwnStart() {
        assertEquals("a sleep every night leaves nothing to add", emptyMap<String, Long>(), withoutSleep(60, "1970-01-02" to 23, "1970-01-03" to 47))
        assertEquals("one missed night", mapOf("1970-01-03" to 48L), withoutSleep(80, "1970-01-02" to 23, "1970-01-04" to 71))
        assertEquals("three missed nights", mapOf("1970-01-03" to 48L, "1970-01-04" to 72L, "1970-01-05" to 96L), withoutSleep(130, "1970-01-02" to 23, "1970-01-06" to 121))
    }

    @Test fun afterTheLastSleepADayStartsWhenItIsSureToHaveBegun() {
        assertEquals("39 hours after falling asleep", emptyMap<String, Long>(), withoutSleep(62, "1970-01-02" to 23))
        assertEquals("40 hours", mapOf("1970-01-03" to 48L), withoutSleep(63, "1970-01-02" to 23))
        assertEquals("awake after midnight", mapOf("1970-01-03" to 48L), withoutSleep(75, "1970-01-02" to 23))
        assertEquals("the next morning", mapOf("1970-01-03" to 48L, "1970-01-04" to 72L), withoutSleep(76, "1970-01-02" to 23))
        assertEquals("nobody seen asleep", emptyMap<String, Long>(), withoutSleep(76))
    }
}
