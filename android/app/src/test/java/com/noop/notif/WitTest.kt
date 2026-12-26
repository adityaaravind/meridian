package com.noop.notif

import java.io.File
import com.noop.ui.StoryLink
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WitTest {
    private val day = LocalDate.parse("2026-12-24")

    @Test fun aLineComesBackOnlyAfterAllTheOthers() {
        val lines = listOf("one", "two", "three")
        assertEquals(lines.toSet(), (0L..2L).map { Wit.pick(lines, day.plusDays(it)) }.toSet())
        assertEquals(Wit.pick(lines, day), Wit.pick(lines, day.plusDays(3)))
    }

    @Test fun aLineFromOutsideIsOnlyEverAShortPlainSentence() {
        assertTrue(Wit.fits("Your shoes think you moved out."))
        listOf("", "Short", "Walk 10,000 steps", "See www.example.com now", "https://example.com/x", "Hello @someone there", "Two\nlines of text", "<b>Bold words</b>", "x".repeat(43))
            .forEach { assertFalse(it, Wit.fits(it)) }
    }

    @Test fun theDailyFileCountsForAFewDaysAndBadLinesAreSkipped() {
        val raw = """{"day":"2026-12-24","lines":{"walk":"Your legs called. They miss you.","water":"Drink 2 litres","unknown":"Nobody asked for this."}}"""
        assertEquals(mapOf("walk" to "Your legs called. They miss you."), Wit.parse(raw, day))
        assertTrue(Wit.parse(raw, day.plusDays(3)).isNotEmpty())
        assertTrue(Wit.parse(raw, day.plusDays(4)).isEmpty())
        assertTrue(Wit.parse(raw, day.minusDays(2)).isEmpty())
        listOf(null, "", "[]", "{}", "<html>", """{"day":"soon","lines":{}}""").forEach { assertTrue(Wit.parse(it, day).isEmpty()) }
    }

    @Test fun theLineForOldVersionsIsNotForThisOne() {
        val raw = """{"day":"2026-12-24","lines":{"calm":"A new Meridian is out: see Updates"},"fresh":{"calm":"Your shoulders are near your ears."}}"""
        assertEquals(mapOf("calm" to "Your shoulders are near your ears."), Wit.parse(raw, day))
    }

    @Test fun everyBuiltInLineKeepsTheSameRules() {
        val files = File("src/main/res").listFiles { f -> f.name.startsWith("values") }!!.map { File(it, "wit.xml") }.filter { it.exists() }
        assertEquals(9, files.size)
        files.forEach { f ->
            val arrays = Regex("""<string-array name="wit_(\w+)">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL).findAll(f.readText()).associate { m ->
                m.groupValues[1] to Regex("<item>(.*?)</item>").findAll(m.groupValues[2]).map { it.groupValues[1].replace("\\'", "'") }.toList()
            }
            assertEquals(f.path, Moment.entries.map { it.key }.toSet(), arrays.keys)
            arrays.values.flatten().forEach { line ->
                // Chinese says in six characters what English says in thirty.
                assertTrue("${f.path}: $line", Wit.fits(line.padEnd(8, '.')))
            }
        }
    }

    // The afternoon note

    private fun at(away: Int = 0, walk: Double? = 1.0, water: Double? = 1.0, calm: Boolean = true, written: Boolean = true) = Afternoon(away, walk, water, calm, written)

    @Test fun nothingOpenMeansNoNote() {
        assertNull(Nudge.choose(at(), null, day))
        assertNull(Nudge.choose(at(walk = null, water = null), null, day))
        assertEquals(Moment.Walk, Nudge.choose(at(walk = 0.2), null, day))
    }

    @Test fun theSameThingNeverComesTwiceInARow() {
        val all = at(walk = 0.1, water = 0.1, calm = false, written = false)
        var last: Moment? = null
        val said = (0L..11L).map { n -> Nudge.choose(all, last, day.plusDays(n)).also { assertTrue(it != last); last = it } }
        assertEquals(setOf(Moment.Walk, Moment.Water, Moment.Calm, Moment.Journal), said.toSet())
        assertNull(Nudge.choose(at(walk = 0.1), Moment.Walk, day))
    }

    @Test fun someoneWhoStaysAwayHearsThreeTimesThenNothing() {
        val said = (2..60).filter { Nudge.choose(at(away = it, walk = 0.1), null, day) != null }
        assertEquals(listOf(2, 5, 14), said)
        assertEquals(Moment.Away, Nudge.choose(at(away = 5), Moment.Away, day))
    }

    @Test fun theNoteComesInTheAfternoonAndAtMiddayOnWeekends() {
        fun next(s: String) = Nudge.next(LocalDateTime.parse(s)).toString()
        assertEquals("2026-12-24T17:30", next("2026-12-24T09:00"))   // a Thursday
        assertEquals("2026-12-25T17:30", next("2026-12-24T17:30"))
        assertEquals("2026-12-26T12:30", next("2026-12-25T18:00"))
        assertEquals("2026-12-27T12:30", next("2026-12-26T12:30:01"))
        assertEquals("2026-12-28T17:30", next("2026-12-27T13:00"))
    }

    @Test fun aStoryLinkOpensOnlyAWeekThatCanExist() {
        val monday = LocalDate.parse("2026-12-28")
        assertEquals(0, StoryLink.offset("2026-12-28", monday))
        assertEquals(-1, StoryLink.offset("2026-12-21", monday))
        listOf(null, "", "soon", "2027-01-04", "1900-01-01").forEach { assertNull(StoryLink.offset(it, monday)) }
    }
}
