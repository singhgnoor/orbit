package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** The rules every screen shares: where a rhythm shows, what counts as busy, and what a change in Google means. */
class WeekRulesTest {
    private val clock = DayClock()
    private val wed = LocalDate.of(2027, 1, 6)
    private val written = wed.atTime(18, 0) to wed.atTime(19, 0)

    private fun follow(there: Boolean? = true, removing: Boolean = false, now: Pair<LocalDateTime, LocalDateTime>? = written) =
        SessionFollow.of(there, removing, written, now, clock)

    // ---------- the log ----------

    @Test fun aDailyRhythmIsAlwaysAnAnchor() {
        assertEquals(LogPlace.ANCHOR, LogPlace.of(null, hasSession = false, done = false))
        assertEquals(LogPlace.ANCHOR, LogPlace.of(null, hasSession = false, done = true))
    }

    @Test fun aWeeklyRhythmIsAnAnchorOnlyOnItsDays() {
        assertEquals(LogPlace.ANCHOR, LogPlace.of(4, hasSession = true, done = false))
        assertEquals(LogPlace.ALSO, LogPlace.of(4, hasSession = false, done = false))
        // Ticked from "Also this week": it stays where the finger was.
        assertEquals(LogPlace.ALSO, LogPlace.of(4, hasSession = false, done = true))
    }

    @Test fun notThisWeekHidesItUnlessItHappenedAnyway() {
        assertEquals(LogPlace.HIDDEN, LogPlace.of(0, hasSession = false, done = false))
        assertEquals(LogPlace.ALSO, LogPlace.of(0, hasSession = false, done = true))
    }

    @Test fun aWeeklyRhythmIsNeverOpen() {
        assertFalse(LogPlace.counts(weekly = true, done = false))
        assertTrue(LogPlace.counts(weekly = true, done = true))
        assertTrue(LogPlace.counts(weekly = false, done = false))
        assertFalse(LogPlace.isOpen(weekly = true, daysMask = null, day = DayOfWeek.MONDAY, done = false))
        assertTrue(LogPlace.isOpen(weekly = false, daysMask = null, day = DayOfWeek.MONDAY, done = false))
        assertFalse(LogPlace.isOpen(weekly = false, daysMask = null, day = DayOfWeek.MONDAY, done = true))
        assertTrue(LogPlace.isOpen(weekly = false, daysMask = 0b0000001, day = DayOfWeek.MONDAY, done = false))
        assertFalse(LogPlace.isOpen(weekly = false, daysMask = 0b0000001, day = DayOfWeek.TUESDAY, done = false))
    }

    // ---------- busy time ----------

    private val gym = EverydayBlock(1, "Gym", 45, 18 * 60, 20 * 60 + 30, 0b1111111)
    private val dinner = EverydayBlock(2, "Dinner", 45, 19 * 60, 21 * 60, 0b1111111)

    @Test fun theEverydayBlockOfTheSameNameStepsAside() {
        val weekly = WeeklyRhythm(7, " gym ", 4, 60)
        assertEquals(setOf(1L), WeekPlanner.standIns(listOf(gym, dinner), listOf(weekly)))
        // Not this week: then the block is what's on.
        assertEquals(emptySet<Long>(), WeekPlanner.standIns(listOf(gym, dinner), listOf(weekly.copy(times = 0))))
    }

    @Test fun everydayBlocksMakeRoomForASession() {
        val session = Span(19 * 60, 20 * 60)
        val busy = WeekPlanner.busy(wed, listOf(Fixed("Lecture", Span(600, 660))), listOf(Span(700, 730)), listOf(session), listOf(dinner))
        assertEquals(listOf(Span(600, 660), Span(700, 730), Span(20 * 60, 20 * 60 + 45)), busy)
    }

    @Test fun sessionsComeWithoutAReminder() {
        assertNull(ReminderRule.minutes(allDay = false, isExam = false, source = EventSource.RHYTHM, fallbackMinutes = 10))
    }

    // ---------- changed in Google ----------

    @Test fun nothingChanged() = assertEquals(SessionFollow.Keep, follow())

    @Test fun deletedInGoogle() = assertEquals(SessionFollow.Remove, follow(now = null))

    @Test fun aGoneEventIsOnlyADeletionWhenItsCalendarIsStillThere() {
        // The calendar was removed, switched or stopped syncing: the week must not empty itself.
        assertEquals(SessionFollow.Unlink, follow(there = false, now = null))
        // The calendars couldn't be read.
        assertEquals(SessionFollow.Keep, follow(there = null, now = null))
        // Orbit is taking it away itself.
        assertEquals(SessionFollow.Keep, follow(removing = true, now = null))
    }

    @Test fun movedInGoogle() {
        val fri = wed.plusDays(2)
        assertEquals(SessionFollow.Move(fri, 7 * 60 + 30, 45), follow(now = fri.atTime(7, 30) to fri.atTime(8, 15)))
        // Another week is fine too: then it's that week's session.
        val next = wed.plusWeeks(1)
        assertEquals(SessionFollow.Move(next, 18 * 60, 60), follow(now = next.atTime(18, 0) to next.atTime(19, 0)))
    }

    @Test fun afterMidnightBelongsToTheDayBefore() {
        val thu = wed.plusDays(1)
        assertEquals(SessionFollow.Move(wed, 24 * 60 + 30, 60), follow(now = thu.atTime(0, 30) to thu.atTime(1, 30)))
    }

    @Test fun madeAllDayIsNoSessionTime() {
        assertEquals(SessionFollow.Keep, follow(now = wed.atTime(5, 30) to wed.plusDays(1).atTime(5, 30)))
        assertEquals(SessionFollow.Keep, follow(now = wed.atTime(9, 0) to wed.atTime(9, 0)))
    }

    // ---------- counting ----------

    @Test fun twoOnOneDayCountOnce() {
        val week = WeekPlanner.Week(
            Weeks.days(Weeks.start(wed)).map { WeekDay(it) }, wed, 600,
            listOf(RhythmSession(7, wed, Span(600, 660), 1), RhythmSession(7, wed, Span(1080, 1140), 2)),
        )
        assertEquals(RhythmWeek(0, 1), WeekPlanner.count(7, week))
        assertEquals(3, WeekPlanner.toPlace(WeeklyRhythm(7, "Gym", 4, 60), week))
    }
}
