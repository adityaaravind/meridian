package com.noop.analytics

import com.noop.data.SleepSession
import com.noop.data.SleepStateSampleEntity
import com.noop.data.WhoopDao
import com.noop.data.WhoopRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** A stored night goes only when the strap's own state denies it, never for want of evidence. */
class DropDeniedSleepTest {
    private val own = "my-whoop-noop"

    private fun night(start: Long, edited: Boolean = false) =
        SleepSession(deviceId = own, startTs = start, endTs = start + 5_400, efficiency = 0.8, userEdited = edited)

    @Test
    fun `only the evening the strap calls awake is removed`() {
        val awake = night(100_000)
        val asleep = night(200_000)
        val noReadings = night(300_000)
        val edited = night(400_000, edited = true)
        val foundAgain = night(500_000)
        val deleted = ArrayList<Long>()
        val dao = Proxy.newProxyInstance(WhoopDao::class.java.classLoader, arrayOf(WhoopDao::class.java)) { _, method, args ->
            when (method.name) {
                "sleepSessions" -> listOf(awake, asleep, noReadings, edited, foundAgain)
                "sleepStateSamples" -> ((args[1] as Long)..(args[2] as Long)).mapNotNull { ts ->
                    val state = when (args[1]) {
                        noReadings.startTs -> return@mapNotNull null
                        asleep.startTs -> 2
                        else -> if (ts % 5 == 0L) 1 else 0
                    }
                    SleepStateSampleEntity(deviceId = args[0] as String, ts = ts, state = state)
                }
                "deleteSleepSession" -> { deleted.add(args[1] as Long); 1 }
                else -> error("unexpected ${method.name}")
            }
        } as WhoopDao
        val gone = runBlocking {
            IntelligencePersistence.dropSleepTheBandDenies(WhoopRepository(dao), own, "my-whoop", emptyList(),
                0, 1_000_000, setOf(foundAgain.startTs)) {}
        }
        assertEquals(listOf(awake), gone)
        assertEquals(listOf(awake.startTs), deleted)
    }
}
