package com.noop.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInTest {
    private val day = LocalDate.parse("2026-12-24")

    private fun ask(days: Long, night: Boolean, charge: Boolean) = buildList {
        for (i in 0 until days) day.plusDays(i).let { add(CheckEntry(it.toString(), CheckIn.topic(it, night, charge, this), CheckAnswer.Yes)) }
    }.map { it.topic }

    @Test fun everyTopicGetsItsTurnAndTheBasicsComeFirst() {
        val asked = ask(30, night = true, charge = true)
        assertEquals(CheckTopic.entries.toSet(), asked.toSet())
        assertTrue(asked.first() in setOf(CheckTopic.Sleep, CheckTopic.Heart, CheckTopic.Sync))
    }

    @Test fun nothingIsAskedThatCannotBeSeenYet() {
        assertTrue(ask(40, night = false, charge = false).none { it in setOf(CheckTopic.Sleep, CheckTopic.Bed, CheckTopic.Charge) })
    }

    @Test fun theLogSurvivesAndSkipsWhatItCannotRead() {
        val log = listOf(CheckEntry("2026-12-23", CheckTopic.Alarm, CheckAnswer.Yes), CheckEntry("2026-12-24", CheckTopic.Sleep, CheckAnswer.No))
        assertEquals(log, CheckIn.decode(CheckIn.encode(log)))
        assertEquals(log, CheckIn.decode("garbage\n2026-12-22|Gone|Yes\n" + CheckIn.encode(log)))
        assertEquals(60, CheckIn.decode(CheckIn.encode(List(200) { log[0] })).size)
    }

    @Test fun theNoteSaysWhatFailedAndTheLastAnswerToEachOther() {
        val log = listOf(
            CheckEntry("2026-12-01", CheckTopic.Alarm, CheckAnswer.No), CheckEntry("2026-12-13", CheckTopic.Alarm, CheckAnswer.Yes),
            CheckEntry("2026-12-24", CheckTopic.Sleep, CheckAnswer.No),
        )
        val (title, body) = CheckIn.note(CheckTopic.Sleep, log, "1.1", "16")
        assertEquals("Check-in: sleep times", title)
        assertTrue(body.contains("Meridian 1.1, Android 16"))
        assertTrue(body.contains("Other answers: alarm works\n"))
        assertFalse(body.contains("alarm does not work"))
    }
}
