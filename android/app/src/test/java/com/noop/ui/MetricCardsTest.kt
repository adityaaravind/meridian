package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricCardsTest {

    private val week = "2026-12-14"

    @Test
    fun theStoryPicksTheDayThatStoodOut() {
        val s = storyDays(
            week,
            rest = mapOf("2026-12-14" to 80.0, "2026-12-16" to 91.0, "2026-12-21" to 99.0),
            effort = mapOf("2026-12-15" to 20.0, "2026-12-20" to 60.0),
            stress = mapOf("2026-12-14" to 2.0, "2026-12-18" to 0.4),
        )
        assertEquals(listOf(StoryKind.BestNight, StoryKind.HardestDay, StoryKind.CalmestDay), s.map { it.kind })
        assertEquals(listOf(2, 6, 4), s.map { it.index })     // the 21st is outside the week
        assertEquals(85.5, s[0].average, 1e-9)
    }

    @Test
    fun oneReadingIsNotAStory() {
        assertTrue(storyDays(week, mapOf("2026-12-14" to 80.0), emptyMap(), emptyMap()).isEmpty())
    }
}
