package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where every page lives. The lists sit far apart, so a page left out or placed twice is only seen here. */
class RoomsTest {

    /** Every page is a room, a door of a room, a tile on You, or in Settings > Advanced, exactly once. */
    @Test
    fun everyScreenHasOnePlace() {
        val placed = Room.entries.map { it.dest } + Room.entries.flatMap { r -> r.doors.filter { it.route == it.dest.route }.map { it.dest } } + youTiles.map { it.dest } + advancedScreens
        assertEquals("listed twice", placed.distinct(), placed)
        val openedFromInside = setOf(
            Destination.More, Destination.CoupledView, Destination.WeeklyStory, Destination.CoachSettings, Destination.VitalSignsDetail,
            Destination.Strength, Destination.Intervals, Destination.Breathe, Destination.Meditate, Destination.MindList, Destination.MindSession, Destination.MindPlayer,
            Destination.SelfHostedPush, Destination.StepsCalibration, Destination.GroundTruthCollector,
        )
        assertEquals(Destination.entries.toSet() - openedFromInside, placed.toSet())
    }

    /** Four rooms at first, never without Now, and what was picked keeps the fixed order. */
    @Test
    fun theBarHoldsWhatWasPicked() {
        assertEquals(listOf(Room.Night, Room.Now, Room.Move, Room.Mind), Room.bar(null))
        assertEquals(listOf(Room.Now, Room.Touch), Room.bar("Touch"))
        assertEquals(listOf(Room.Night, Room.Now), Room.bar("Now,gone,Night"))
        assertEquals(listOf(Room.Now), Room.bar(""))
        assertEquals(Room.MAX_ON_BAR, Room.bar(Room.entries.joinToString(",") { it.name }).size)
        assertEquals(Destination.Today, Room.Now.dest)
    }

    /** A page inside a room keeps that room lit on the bar. */
    @Test
    fun aPageKnowsItsRoom() {
        assertEquals(Room.Night, Room.of(Destination.SmartAlarm))
        assertEquals(Room.Body, Room.of(Destination.VitalSignsDetail))
        assertEquals(Room.Move, Room.of(Destination.Live))
        assertEquals(Room.Mind, Room.of(Destination.MindSession))
        assertEquals(Room.Mind, Room.of(Destination.MindList))
        assertEquals(Room.Now, Room.of(Destination.Settings))
    }

    @Test
    fun everySectionOfTheOldHomeIsInARoom() {
        val rooms = TodaySection.entries.groupBy { it.room }
        assertEquals(setOf(Room.Now, Room.Body, Room.Move, Room.Mind, Room.Touch), rooms.keys)
        assertTrue(TodaySection.HERO in rooms.getValue(Room.Now))
    }

    /** Every room opens with a few cards, and none opens empty. */
    @Test
    fun aRoomStartsWithItsMainCards() {
        TodaySection.entries.groupBy { it.room }.forEach { (room, all) -> assertTrue(room.name, (all - TodaySection.defaultHidden.toSet()).isNotEmpty()) }
        assertEquals(TodaySection.defaultHidden.distinct(), TodaySection.defaultHidden)
    }
}
