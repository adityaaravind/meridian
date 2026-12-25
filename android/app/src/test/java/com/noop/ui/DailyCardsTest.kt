package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyCardsTest {
    @Test fun `the step goal follows the wearer's own days, within sane limits`() {
        assertEquals(7_000, stepGoal(emptyList()))
        assertEquals(7_000, stepGoal(List(6) { 12_000 }))
        assertEquals(8_500, stepGoal(List(7) { 8_100 }))
        assertEquals(3_000, stepGoal(List(7) { 400 }))
        assertEquals(15_000, stepGoal(List(20) { 30_000 }))
    }

    @Test fun `a journal answer goes yes, no, none`() {
        assertEquals(listOf(true, false, null), generateSequence(nextAnswer(null) to 0) { (a, i) -> nextAnswer(a) to i + 1 }.take(3).map { it.first }.toList())
    }

    @Test fun `few days or a weak link are never called clear`() {
        assertFalse(linkIsClear(0.99, 3))
        assertFalse(linkIsClear(0.3, 20))
        assertTrue(linkIsClear(-0.6, 20))
    }
}
