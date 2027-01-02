package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.WeekPlanner.Done
import com.gurnoor.orbit.domain.WeekPlanner.Week
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalDateTime

class WeekPlannerTest {
    private val mon = LocalDate.of(2027, 1, 4)
    private fun on(d: DayOfWeek) = mon.plusDays(d.value - 1L)
    private fun at(h: Int, m: Int = 0) = h * 60 + m
    private val gym = WeeklyRhythm(1, "Gym", 4, 60, PartOfDay.EVENING.window)

    private fun week(
        today: LocalDate = mon.minusDays(1),
        now: Int = at(20),
        busy: Map<DayOfWeek, List<Span>> = emptyMap(),
        rest: Set<DayOfWeek> = emptySet(),
        sessions: List<RhythmSession> = emptyList(),
        done: Set<Done> = emptySet(),
    ) = Week(Weeks.days(mon).map { WeekDay(it, busy[it.dayOfWeek].orEmpty(), it.dayOfWeek in rest) }, today, now, sessions, done)

    private fun session(d: DayOfWeek, start: Int = at(17), rhythm: Long = 1, letGo: Boolean = false) =
        RhythmSession(rhythm, on(d), Span(start, start + 60), id = d.value.toLong(), letGo = letGo)
    private fun List<RhythmSession>.days() = map { it.date.dayOfWeek }
    private val allDay = listOf(Span(0, at(28)))

    // ---------- weeks ----------

    @Test fun theWeekStartsOnMondayAtFour() {
        val clock = DayClock()
        assertEquals(mon.minusWeeks(1), Weeks.start(clock.today(LocalDateTime.of(2027, 1, 4, 0, 30))))
        assertEquals(mon, Weeks.start(clock.today(LocalDateTime.of(2027, 1, 4, 4, 0))))
    }

    @Test fun sundayPlansTheComingWeekAndOtherDaysThisOne() {
        assertEquals(mon, Weeks.toPlan(mon.minusDays(1)))
        assertEquals(mon, Weeks.toPlan(mon))
        assertEquals(mon, Weeks.toPlan(on(SATURDAY)))
        assertEquals(mon.plusWeeks(1), Weeks.toPlan(on(SUNDAY)))
    }

    @Test fun aThingForTheWeekIsOnlyForThatWeek() {
        assertTrue(Weeks.isFor(mon, on(SUNDAY)))
        assertFalse(Weeks.isFor(mon, mon.plusWeeks(1)))
        assertFalse(Weeks.isFor(null, mon))
    }

    // ---------- suggestions ----------

    @Test fun fourTimesIsSpreadOverTheWeek() {
        val s = WeekPlanner.suggest(listOf(gym), week())
        assertEquals(listOf(MONDAY, TUESDAY, THURSDAY, SATURDAY), s.days())
        assertTrue(s.all { it.span == Span(at(17), at(18)) && it.id == 0L })
    }

    @Test fun twiceIsNotSundayAndMonday() {
        val (a, b) = WeekPlanner.suggest(listOf(gym.copy(times = 2)), week())
        assertTrue(b.date.toEpochDay() - a.date.toEpochDay() in 3..4)
    }

    @Test fun onceGoesToTheFreestDay() {
        val busy = DayOfWeek.entries.filter { it != WEDNESDAY }.associateWith { listOf(Span(at(9), at(12))) }
        assertEquals(listOf(WEDNESDAY), WeekPlanner.suggest(listOf(gym.copy(times = 1)), week(busy = busy)).days())
    }

    @Test fun theHoursAlreadyGoneTodayArentFree() {
        val w = week(today = on(FRIDAY), now = at(18), busy = mapOf(SATURDAY to listOf(Span(at(9), at(12))), SUNDAY to allDay))
        assertEquals(listOf(SATURDAY), WeekPlanner.suggest(listOf(gym.copy(times = 1)), w).days())
    }

    @Test fun favouriteDaysComeFirst() {
        val r = gym.copy(times = 3, preferredDays = 0b0000111)
        assertEquals(listOf(MONDAY, TUESDAY, WEDNESDAY), WeekPlanner.suggest(listOf(r), week()).days())
        // A favourite day that's full isn't forced; the count still is.
        val s = WeekPlanner.suggest(listOf(r), week(busy = mapOf(TUESDAY to allDay))).days()
        assertEquals(3, s.size)
        assertTrue(s.containsAll(listOf(MONDAY, WEDNESDAY)) && TUESDAY !in s)
    }

    @Test fun breathingRoomIsGivenUpBeforeASession() {
        val r = gym.copy(times = 7)
        val s = WeekPlanner.suggest(listOf(r), week(busy = mapOf(
            MONDAY to listOf(Span(at(16), at(17))),
            TUESDAY to listOf(Span(at(16), at(17)), Span(at(18), at(22))),
        )))
        assertEquals(Span(at(17, 15), at(18, 15)), s[0].span)
        assertEquals(Span(at(17), at(18)), s[1].span)
    }

    @Test fun aFullWeekGetsWhatFits() {
        val busy = listOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY).associateWith { allDay }
        assertEquals(listOf(FRIDAY, SATURDAY, SUNDAY), WeekPlanner.suggest(listOf(gym), week(busy = busy)).days())
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.suggest(listOf(gym), week(busy = DayOfWeek.entries.associateWith { allDay })))
    }

    @Test fun restDaysAreLeftFree() {
        val s = WeekPlanner.suggest(listOf(gym.copy(times = 7)), week(rest = setOf(WEDNESDAY, SUNDAY)))
        assertEquals(listOf(MONDAY, TUESDAY, THURSDAY, FRIDAY, SATURDAY), s.days())
    }

    @Test fun notThisWeekAsksForNothing() =
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.suggest(listOf(gym.copy(times = 0)), week()))

    @Test fun startingMidweekOnlyLooksAhead() {
        val s = WeekPlanner.suggest(listOf(gym), week(today = on(FRIDAY), now = at(18, 5)))
        assertEquals(listOf(FRIDAY, SATURDAY, SUNDAY), s.days())
        assertEquals(at(18, 15), s[0].span.start)
        // Too late today, and after midnight it's still today.
        assertEquals(listOf(SATURDAY, SUNDAY), WeekPlanner.suggest(listOf(gym), week(today = on(FRIDAY), now = at(21, 30))).days())
        assertEquals(listOf(SATURDAY, SUNDAY), WeekPlanner.suggest(listOf(gym), week(today = on(FRIDAY), now = at(24, 30))).days())
    }

    @Test fun rhythmsNeverOverlapAndTheTightOneGoesFirst() {
        val evenings = Span(at(17), at(18))
        val any = WeeklyRhythm(1, "Gym", 1, 60, evenings)
        // Only Monday works for this one, and it comes second in the list.
        val tight = WeeklyRhythm(2, "Call home", 1, 60, evenings)
        val w = week(today = mon, now = at(8), busy = DayOfWeek.entries.drop(2).associateWith { allDay } + (TUESDAY to emptyList()))
        val both = WeekPlanner.suggest(listOf(any, tight), w)
        assertEquals(setOf(MONDAY, TUESDAY), both.days().toSet())
        val s = WeekPlanner.suggest(listOf(gym.copy(times = 7), tight.copy(times = 7, window = PartOfDay.EVENING.window)), week())
        assertEquals(14, s.size)
        s.groupBy { it.date }.values.forEach { (a, b) -> assertFalse(a.span.overlaps(b.span)) }
    }

    @Test fun theOneWithFewestDaysGetsItsDay() {
        val loose = WeeklyRhythm(1, "Gym", 1, 60, Span(at(17), at(18)), preferredDays = 0b0000001)
        val tight = WeeklyRhythm(2, "Choir", 1, 90, Span(at(17), at(18, 30)))
        // Monday is the only evening with an hour and a half.
        val busy = DayOfWeek.entries.drop(1).associateWith { listOf(Span(at(18), at(22))) }
        val s = WeekPlanner.suggest(listOf(loose, tight), week(busy = busy))
        assertEquals(MONDAY, s.single { it.rhythmId == 2L }.date.dayOfWeek)
        assertTrue(s.single { it.rhythmId == 1L }.date.dayOfWeek != MONDAY)
    }

    // ---------- as the week goes ----------

    @Test fun checkInsAndPlacedSessionsCount() {
        // Went on Tuesday, which was never planned.
        val w = week(today = on(WEDNESDAY), now = at(9), sessions = listOf(session(THURSDAY)), done = setOf(Done(1, on(TUESDAY))))
        assertEquals(RhythmWeek(done = 1, planned = 1), WeekPlanner.count(1, w))
        assertEquals(2, WeekPlanner.toPlace(gym, w))
        assertTrue(WeekPlanner.suggest(listOf(gym), w).days().none { it == THURSDAY || it == TUESDAY })
    }

    @Test fun aTickedSessionCountsOnce() {
        val w = week(today = on(TUESDAY), sessions = listOf(session(TUESDAY)), done = setOf(Done(1, on(TUESDAY))))
        assertEquals(RhythmWeek(1, 0), WeekPlanner.count(1, w))
        assertEquals(3, WeekPlanner.toPlace(gym, w))
    }

    @Test fun moreThanAskedIsFine() {
        val w = week(today = on(SUNDAY), done = Weeks.days(mon).take(6).map { Done(1, it) }.toSet())
        assertEquals(6, WeekPlanner.count(1, w).done)
        assertEquals(0, WeekPlanner.toPlace(gym, w))
    }

    @Test fun otherWeeksAndOtherRhythmsDontCount() {
        val w = week(sessions = listOf(session(MONDAY).copy(date = mon.minusDays(7)), session(TUESDAY, rhythm = 2)),
            done = setOf(Done(1, mon.minusDays(1)), Done(2, mon)))
        assertEquals(RhythmWeek(0, 0), WeekPlanner.count(1, w))
        assertEquals(4, WeekPlanner.toPlace(gym, w))
    }

    @Test fun todaysSessionIsStillOnAfterItsTime() {
        val w = week(today = on(THURSDAY), now = at(23), sessions = listOf(session(THURSDAY)))
        assertEquals(emptyList<RhythmSession>(), w.passed(1))
        assertEquals(1, WeekPlanner.count(1, w).planned)
        assertEquals(emptyList<Any>(), WeekPlanner.moves(listOf(gym.copy(times = 1)), w))
    }

    @Test fun aPassedSessionIsOfferedAnotherTime() {
        val once = gym.copy(times = 1)
        val w = week(today = on(FRIDAY), now = at(9), sessions = listOf(session(THURSDAY)))
        val (from, to) = WeekPlanner.moves(listOf(once), w).single()
        assertEquals(on(THURSDAY), from.date)
        assertTrue(!to.date.isBefore(on(FRIDAY)))
        // Let go, or made up for on another day: nothing more is offered.
        assertEquals(emptyList<Any>(), WeekPlanner.moves(listOf(once), w.copy(sessions = listOf(session(THURSDAY, letGo = true)))))
        assertEquals(emptyList<Any>(), WeekPlanner.moves(listOf(once), w.copy(done = setOf(Done(1, on(WEDNESDAY))))))
    }

    @Test fun lettingGoThenGoingAnywayCountsOnce() {
        val w = week(today = on(FRIDAY), sessions = listOf(session(THURSDAY, letGo = true)), done = setOf(Done(1, on(THURSDAY))))
        assertEquals(3, WeekPlanner.toPlace(gym, w))
    }

    @Test fun aSessionLetGoLeavesItsTimeFreeButNotItsDayForTheSameRhythm() {
        val other = WeeklyRhythm(2, "Call home", 7, 60, Span(at(17), at(18)))
        val s = WeekPlanner.suggest(listOf(gym.copy(times = 7), other), week(sessions = listOf(session(MONDAY, letGo = true))))
        assertEquals(listOf(2L), s.filter { it.date == mon }.map { it.rhythmId })
    }

    // ---------- same as last week ----------

    private fun last(d: DayOfWeek, start: Int = at(19), letGo: Boolean = false) = session(d, start, letGo = letGo).let { it.copy(date = it.date.minusWeeks(1)) }

    @Test fun lastWeekIsCopiedWithItsTimes() {
        val old = listOf(MONDAY, WEDNESDAY, FRIDAY, SUNDAY).map { last(it) }
        val s = WeekPlanner.sameAsLastWeek(listOf(gym), old, week())
        assertEquals(listOf(MONDAY, WEDNESDAY, FRIDAY, SUNDAY), s.days())
        assertTrue(s.all { it.span == Span(at(19), at(20)) && it.id == 0L })
    }

    @Test fun aTakenTimeMovesNearbyAndAFullDayMovesAway() {
        val old = listOf(MONDAY, WEDNESDAY, FRIDAY, SUNDAY).map { last(it) }
        val s = WeekPlanner.sameAsLastWeek(listOf(gym), old, week(
            busy = mapOf(MONDAY to listOf(Span(at(19), at(19, 30))), WEDNESDAY to allDay), rest = setOf(SUNDAY)))
        assertEquals(4, s.size)
        assertEquals(at(19, 30), s.single { it.date == mon }.span.start)
        assertTrue(s.days().none { it == WEDNESDAY || it == SUNDAY })
    }

    @Test fun aTimeDraggedOutsideThePartOfTheDayIsKept() {
        val s = WeekPlanner.sameAsLastWeek(listOf(gym.copy(times = 1)), listOf(last(MONDAY, at(7))), week())
        assertEquals(Span(at(7), at(8)), s.single().span)
    }

    @Test fun copyingFollowsThisWeeksNumberAndLength() {
        val old = listOf(MONDAY, WEDNESDAY, FRIDAY).map { last(it) }
        assertEquals(2, WeekPlanner.sameAsLastWeek(listOf(gym.copy(times = 2)), old, week()).size)
        assertEquals(4, WeekPlanner.sameAsLastWeek(listOf(gym), old, week()).size)
        assertTrue(WeekPlanner.sameAsLastWeek(listOf(gym.copy(minutes = 90)), old, week()).all { it.span.minutes == 90 })
        // A rhythm that was put away doesn't come back.
        assertEquals(emptyList<RhythmSession>(), WeekPlanner.sameAsLastWeek(emptyList(), old, week()))
    }

    @Test fun lastWeeksLetGoIsntCopied() {
        val s = WeekPlanner.sameAsLastWeek(listOf(gym.copy(times = 1)), listOf(last(MONDAY, letGo = true), last(THURSDAY)), week())
        assertEquals(listOf(THURSDAY), s.days())
    }

    @Test fun copyingMidweekDoesntTouchThePast() {
        val old = listOf(MONDAY, FRIDAY).map { last(it) }
        val s = WeekPlanner.sameAsLastWeek(listOf(gym.copy(times = 2)), old, week(today = on(THURSDAY), now = at(9)))
        assertEquals(2, s.size)
        assertTrue(s.none { it.date.isBefore(on(THURSDAY)) })
        assertTrue(FRIDAY in s.days())
    }

    @Test fun aCopiedTimeThatIsAlreadyPastTodayMovesToLaterToday() {
        val s = WeekPlanner.sameAsLastWeek(listOf(gym.copy(times = 1)), listOf(last(MONDAY, at(17))), week(today = mon, now = at(20)))
        assertEquals(mon, s.single().date)
        assertEquals(at(20), s.single().span.start)
    }

    // ---------- the rest ----------

    @Test fun anEverydayGymStandsAsideForTheWeeklyOne() {
        val blocks = listOf(EverydayBlock(5, " gym ", 45, 0, 100, 0b1111111), EverydayBlock(6, "Lunch", 45, 0, 100, 0b1111111))
        assertEquals(setOf(5L), WeekPlanner.standIns(blocks, listOf(gym)))
        assertEquals(emptySet<Long>(), WeekPlanner.standIns(blocks, listOf(gym.copy(times = 0))))
    }

    @Test fun anIntentionCountsWhatItFollows() {
        val done = listOf(Done(1, mon), Done(1, on(SUNDAY)), Done(1, mon), Done(2, on(TUESDAY)), Done(1, mon.minusDays(1)))
        assertEquals(5, IntentionCount.of(null, mon, 5, done))
        assertEquals(2, IntentionCount.of(1, mon, 5, done))
    }
}
