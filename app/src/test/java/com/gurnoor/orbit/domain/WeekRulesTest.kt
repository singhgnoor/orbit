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

    // ---------- on screen ----------

    private val mon = Weeks.start(wed)
    private val gymRhythm = WeeklyRhythm(7, "Gym", 3, 60, PartOfDay.EVENING.window)
    private fun week(busy: Map<LocalDate, List<Span>> = emptyMap(), sessions: List<RhythmSession> = emptyList(), today: LocalDate = mon, rest: Set<LocalDate> = emptySet()) =
        WeekPlanner.Week(Weeks.days(mon).map { WeekDay(it, busy[it].orEmpty(), it in rest) }, today, 300, sessions)

    @Test fun aDraggedSessionStaysPutWhenTheCalendarChanges() {
        val first = WeekPlanner.shown(listOf(gymRhythm), week(), emptyList())
        assertEquals(3, first.size)
        val dragged = first.map { if (it == first[0]) it.copy(date = mon.plusDays(6), span = Span(1100, 1160)) else it }
        // A class turns up right under one of them: what's on screen doesn't jump.
        val later = WeekPlanner.shown(listOf(gymRhythm), week(mapOf(dragged[1].date to listOf(Span(1000, 1300)))), dragged)
        assertEquals(dragged.toSet(), later.toSet())
        assertTrue(WeekPlanner.meets(dragged[1], week(mapOf(dragged[1].date to listOf(dragged[1].span))), dragged - dragged[1]))
        assertFalse(WeekPlanner.meets(dragged[1], week(), dragged - dragged[1]))
    }

    @Test fun aLowerNumberTakesDraftsAway() {
        val three = WeekPlanner.shown(listOf(gymRhythm), week(), emptyList())
        assertEquals(three.take(2), WeekPlanner.shown(listOf(gymRhythm.copy(times = 2)), week(), three))
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.shown(listOf(gymRhythm.copy(times = 0)), week(), three))
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.shown(emptyList(), week(), three))
    }

    @Test fun savingADraftNeverShowsItTwice() {
        val three = WeekPlanner.shown(listOf(gymRhythm), week(), emptyList())
        val saved = three.mapIndexed { i, s -> s.copy(id = i + 1L) }
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.shown(listOf(gymRhythm), week(sessions = saved), three))
    }

    @Test fun whereASessionMayGo() {
        val saved = RhythmSession(7, wed, Span(1080, 1140), 1)
        val w = week(sessions = listOf(saved), today = mon.plusDays(1), rest = setOf(mon.plusDays(3)))
        assertFalse(WeekPlanner.canHold(7, wed, w, emptyList()))
        assertFalse(WeekPlanner.canHold(7, mon, w, emptyList()))
        // My own choice: a rest day is fine.
        assertTrue(WeekPlanner.canHold(7, mon.plusDays(3), w, emptyList()))
        assertFalse(WeekPlanner.canHold(7, mon.plusDays(3), w, listOf(RhythmSession(7, mon.plusDays(3), Span(600, 660)))))
        assertTrue(WeekPlanner.canHold(8, wed, w, emptyList()))
        assertFalse(WeekPlanner.canHold(7, mon.plusWeeks(1), w, emptyList()))
    }

    @Test fun aDroppedSessionTakesTheNearestFreeTime() {
        val thu = mon.plusDays(3)
        val w = week(mapOf(thu to listOf(Span(1080, 1140))))
        assertEquals(Span(1140, 1200), WeekPlanner.timeOn(gymRhythm, thu, 1110, 60, w, emptyList()))
        assertEquals(Span(1110, 1170), WeekPlanner.timeOn(gymRhythm, mon.plusDays(4), 1110, 60, w, emptyList()))
        // Nothing free: it stays where I dropped it.
        assertEquals(Span(1110, 1170), WeekPlanner.timeOn(gymRhythm, thu, 1110, 60, week(mapOf(thu to listOf(Span(0, 1560)))), emptyList()))
        // Another session is in the way too, but its own old place isn't.
        val other = RhythmSession(8, mon.plusDays(4), Span(1080, 1140), 5)
        assertEquals(Span(1140, 1200), WeekPlanner.timeOn(gymRhythm, mon.plusDays(4), 1110, 60, week(sessions = listOf(other)), listOf(other)))
    }

    // ---------- the evening and this week's things ----------

    @Test fun onlySundayHasTheWeekStep() {
        assertTrue(Weeks.eveningStep(mon.plusDays(6), true))
        assertFalse(Weeks.eveningStep(mon.plusDays(6), false))
        (0L..5L).forEach { assertFalse(Weeks.eveningStep(mon.plusDays(it), true)) }
    }

    @Test fun aThingBelongsToItsWeekOnly() {
        // Saved on Sunday for the coming week: first when Monday is planned, ordinary the week after.
        val week = Weeks.toPlan(mon.minusDays(1))
        assertEquals(mon, week)
        assertFalse(Weeks.isFor(week, mon.minusDays(1)))
        assertTrue(Weeks.isFor(week, mon) && Weeks.isFor(week, mon.plusDays(6)))
        assertFalse(Weeks.isFor(week, mon.plusDays(7)))
        assertFalse(Weeks.isFor(null, mon))
    }

    @Test fun oneFewerStaysGoneAlsoAfterADayWentBy() {
        // Saturday: Monday and Tuesday done, Friday went by, Sunday is given up.
        val sun = RhythmSession(7, mon.plusDays(6), Span(1020, 1080), 2)
        val passed = RhythmSession(7, mon.plusDays(4), Span(1155, 1215), 1)
        val r = gymRhythm.copy(times = 4)
        val w = week(sessions = listOf(passed, sun), today = mon.plusDays(5)).copy(done = setOf(WeekPlanner.Done(7, mon), WeekPlanner.Done(7, mon.plusDays(1))))
        val n = WeekPlanner.oneFewer(r, sun, w, emptyList())
        assertEquals(2, n)
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.suggest(listOf(r.copy(times = n)), w.copy(sessions = listOf(passed))))
        // A dashed one: the others on screen keep their place, and only one goes.
        val dashed = WeekPlanner.shown(listOf(gymRhythm), week(), emptyList())
        assertEquals(2, WeekPlanner.oneFewer(gymRhythm, dashed[1], week(), dashed))
        assertEquals(0, WeekPlanner.oneFewer(gymRhythm.copy(times = 1), dashed[0], week(), dashed.take(1)))
    }
}
