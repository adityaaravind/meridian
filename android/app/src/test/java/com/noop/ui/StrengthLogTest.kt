package com.noop.ui

import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthLogTest {
    private val day = 86_400L
    private fun session(id: String, start: Long, ended: Boolean = true) = LiftSessionRow(id, "d", start, if (ended) start + 3_600 else null, "Strength")
    private fun set(session: String, ord: Int, kg: Double?, reps: Int, warmup: Boolean = false) =
        LiftSetEntity("$session-$ord", "d", session, ord, "Bench press", "chest", LiftMuscle.encodeList(listOf(LiftMuscle.triceps), LiftMuscle.chest), ord + 1, kg, reps, isWarmup = warmup)

    private val past = pastSessions(
        listOf(session("c", 20 * day, ended = false), session("b", 10 * day), session("a", 9 * day), session("empty", 8 * day)),
        listOf(set("b", 1, 65.0, 8), set("b", 0, 20.0, 10, warmup = true), set("a", 0, 60.0, 8), set("c", 0, 100.0, 5)),
    )

    @Test fun `only finished sessions with sets count, and sets keep their order`() {
        assertEquals(listOf("b", "a"), past.map { it.session.id })
        assertEquals(listOf(0, 1), past[0].sets.map { it.ord })
    }

    @Test fun `warm-ups are left out of the weight moved`() {
        assertEquals(520.0, past[0].volumeKg, 0.0)
        assertEquals(listOf(LocalDate.ofEpochDay(9) to 480.0, LocalDate.ofEpochDay(10) to 520.0), volumeByDay(past, ZoneOffset.UTC))
    }

    @Test fun `a helping muscle counts half and old sessions do not count`() {
        val sets = muscleSets(past, 10 * day)
        assertEquals(1.0, sets.getValue(LiftMuscle.chest), 0.0)
        assertEquals(0.5, sets.getValue(LiftMuscle.triceps), 0.0)
    }

    @Test fun `a record is new only when the last session beat an earlier one`() {
        val best = liftRecords(past).single()
        assertEquals(65.0, best.weightKg, 0.0)
        assertEquals(8, best.reps)
        assertTrue(best.isNew)
        assertFalse(liftRecords(past.drop(1)).single().isNew)
    }

    @Test fun `barbell lifts start with the empty bar and body weight moves with none`() {
        assertEquals(20.0, StarterExercise.BenchPress.startKg!!, 0.0)
        assertEquals(null, StarterExercise.PushUp.startKg)
    }

    @Test
    fun poundsStartOnPlatesThatExist() {
        assertEquals("45 lb", liftWeight(plateWeight(20.0, UnitSystem.IMPERIAL), UnitSystem.IMPERIAL))
        assertEquals("20 kg", liftWeight(plateWeight(20.0, UnitSystem.METRIC), UnitSystem.METRIC))
    }
}
