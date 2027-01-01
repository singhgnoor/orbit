package com.gurnoor.orbit.ui

import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.RhythmSessionEntity
import com.gurnoor.orbit.data.WeekDayState
import com.gurnoor.orbit.data.WeekRhythmEntity
import com.gurnoor.orbit.data.WeekState
import com.gurnoor.orbit.data.toSession
import com.gurnoor.orbit.data.weekly
import com.gurnoor.orbit.domain.PartOfDay
import com.gurnoor.orbit.domain.RhythmSession
import com.gurnoor.orbit.domain.RhythmWeek
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.WeekDay
import com.gurnoor.orbit.domain.WeekPlanner
import com.gurnoor.orbit.domain.Weeks
import com.gurnoor.orbit.ui.week.ItemKind
import com.gurnoor.orbit.ui.week.weekUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What Your week puts on screen. */
class WeekUiStateTest {
    private val mon = LocalDate.of(2027, 1, 4)
    private val thu = mon.plusDays(3)
    private val gym = HabitEntity(7, "Gym", timesPerWeek = 4, sessionMin = 60, windowStart = PartOfDay.EVENING.from, windowEnd = PartOfDay.EVENING.to)

    private fun row(id: Long, day: Int, letGo: Boolean = false) = RhythmSessionEntity(id, 7, mon.plusDays(day.toLong()), 1080, 60, letGo)
    private fun state(
        rows: List<RhythmSessionEntity> = emptyList(), done: List<Int> = emptyList(), set: List<WeekRhythmEntity> = emptyList(),
        busy: (LocalDate) -> List<Span> = { emptyList() }, habits: List<HabitEntity> = listOf(gym), last: List<RhythmSession> = emptyList(),
    ): WeekState {
        val days = Weeks.days(mon)
        val week = WeekPlanner.Week(days.map { WeekDay(it, busy(it)) }, thu, 600, rows.map { it.toSession() }, done.map { WeekPlanner.Done(7, mon.plusDays(it.toLong())) }.toSet())
        return WeekState(mon, habits, habits.weekly(set), week, days.map { WeekDayState(it, emptyList(), emptyList(), false, null) }, last, null, true, 0)
    }

    @Test fun eachDaySaysWhatItIs() {
        // Monday done without a session, Tuesday went by, Friday is planned.
        val ui = weekUi(state(rows = listOf(row(1, 1), row(2, 4)), done = listOf(0)), emptyList(), emptyList())
        assertEquals(ItemKind.DONE, ui.items.getValue(mon).single().kind)
        assertNull(ui.items.getValue(mon).single().session)
        assertEquals(ItemKind.PASSED, ui.items.getValue(mon.plusDays(1)).single().kind)
        assertFalse(ui.items.getValue(mon.plusDays(1)).single().movable)
        assertEquals(ItemKind.PLANNED, ui.items.getValue(mon.plusDays(4)).single().kind)
        // Two more find a place, and the passed one is in no count.
        assertEquals(2, ui.items.values.flatten().count { it.kind == ItemKind.SUGGESTED })
        assertEquals(RhythmWeek(1, 1), ui.lines.single().week)
        assertNull(ui.lines.single().fit)
    }

    @Test fun aFullWeekSaysHowManyFit() {
        // From Thursday only Saturday has an evening free.
        val sat = mon.plusDays(5)
        val ui = weekUi(state(busy = { if (it == sat) emptyList() else listOf(Span(0, 1560)) }), emptyList(), emptyList())
        assertEquals(1, ui.lines.single().fit)
        assertEquals(listOf(sat), ui.shown.map { it.date })
    }

    @Test fun thisWeeksNumberWins() {
        val ui = weekUi(state(set = listOf(WeekRhythmEntity(mon, 7, 1))), emptyList(), emptyList())
        assertEquals(1, ui.shown.size)
        assertEquals(1, ui.lines.single().rhythm.times)
        assertEquals(4, ui.lines.single().usual)
    }

    @Test fun aSessionMayGoToAnyOpenDay() {
        val ui = weekUi(state(rows = listOf(row(1, 3), row(2, 4)), set = listOf(WeekRhythmEntity(mon, 7, 2))), emptyList(), emptyList())
        val item = ui.items.getValue(thu).single()
        // Its own day, and the two with nothing yet; not the past, not Friday.
        assertEquals(listOf(thu, mon.plusDays(5), mon.plusDays(6)), ui.days(item))
        // Its own place is never in its way.
        assertFalse(ui.meets(item, thu, Span(1080, 1140)))
        assertEquals(Span(1080, 1140), ui.timeOn(item, mon.plusDays(5), 1080, 60))
    }

    @Test fun letGoIsGoneAndNotOfferedAgain() {
        val ui = weekUi(state(rows = listOf(row(1, 1, letGo = true)), set = listOf(WeekRhythmEntity(mon, 7, 1))), emptyList(), emptyList())
        assertTrue(ui.items.values.all { it.isEmpty() })
        assertTrue(ui.shown.isEmpty())
    }

    @Test fun lastWeekCanOnlyBeCopiedWhenThereIsOne() {
        assertFalse(weekUi(state(), emptyList(), emptyList()).canCopy)
        val last = listOf(RhythmSession(7, mon.minusDays(3), Span(1080, 1140), 9))
        assertTrue(weekUi(state(last = last), emptyList(), emptyList()).canCopy)
    }

    @Test fun noRhythmsIsAnEmptyWeek() {
        val ui = weekUi(state(habits = listOf(HabitEntity(1, "Read"))), emptyList(), emptyList())
        assertTrue(ui.lines.isEmpty() && ui.shown.isEmpty())
    }
}
