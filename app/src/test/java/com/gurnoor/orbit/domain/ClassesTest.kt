package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** CLASSES_SPEC §5. The term is Mon 4 Jan to Fri 30 Apr 2027. */
class ClassesTest {
    private val term = Term(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 4, 30))
    private val before = LocalDateTime.of(2026, 12, 31, 22, 0)
    /** A Wednesday in week 6. */
    private val mid = LocalDateTime.of(2027, 2, 10, 12, 0)
    private fun t(h: Int, m: Int = 0) = LocalTime.of(h, m)
    private fun slot(id: Long, day: Int, h: Int, min: Int = 60, room: String? = null, from: LocalDate? = null) = ClassSlot(id, day, t(h), min, room, from)
    private fun time(vararg days: Int, h: Int, min: Int = 60, room: String = "") = ClassTime(days.toSet(), h * 60, min, room)
    private val mwf = listOf(slot(1, 1, 10), slot(2, 3, 10), slot(3, 5, 10))

    @Test fun guessIsNextMondayForFourMonths() {
        assertEquals(term, Term.guess(LocalDate.of(2026, 12, 31)))
        assertEquals(LocalDate.of(2027, 1, 4), Term.guess(LocalDate.of(2027, 1, 4)).start)
    }

    @Test fun threeDaysBecomeThreeSlotsFromTheTermStart() {
        val c = ClassRules.changes(emptyList(), listOf(time(1, 3, 5, h = 10, room = " L3 ")), term, before)
        assertEquals(listOf(1, 3, 5), c.insert.map { it.day })
        assertTrue(c.insert.all { it.from == null && it.until == null && it.room == "L3" })
        assertTrue(c.update.isEmpty() && c.delete.isEmpty())
        assertEquals(LocalDate.of(2027, 1, 6), c.insert[1].first(term))
    }

    @Test fun groupingIsTheReverse() {
        val times = listOf(time(1, 3, 5, h = 10), time(2, h = 14, min = 180, room = "Lab 2"))
        val slots = ClassRules.changes(emptyList(), times, term, before).insert
        assertEquals(times, ClassRules.group(slots))
        assertTrue(ClassRules.changes(slots, times, term, before).isEmpty)
        assertTrue(ClassRules.changes(slots, times, term, mid).isEmpty)
    }

    @Test fun twiceOnOneDayIsKeptAndTheSameTimeTwiceIsNot() {
        assertEquals(2, ClassRules.changes(emptyList(), listOf(time(1, h = 9), time(1, h = 14)), term, before).insert.size)
        assertEquals(1, ClassRules.changes(emptyList(), listOf(time(1, h = 9), time(1, h = 9, min = 90)), term, before).insert.size)
    }

    @Test fun beforeTheTermChangesHappenInPlace() {
        val c = ClassRules.changes(mwf, listOf(time(1, 3, 5, h = 11)), term, before)
        assertEquals(listOf(1L, 2L, 3L), c.update.map { it.id })
        assertTrue(c.update.all { it.start == t(11) } && c.insert.isEmpty() && c.delete.isEmpty())
    }

    @Test fun aNewWeekdayKeepsTheEvent() {
        val c = ClassRules.changes(mwf, listOf(time(1, 3, 4, h = 10)), term, before)
        assertEquals(listOf(ClassSlot(3, 4, t(10), 60)), c.update)
        assertTrue(c.insert.isEmpty() && c.delete.isEmpty())
    }

    @Test fun removingADayBeforeTheTermDeletesIt() {
        val c = ClassRules.changes(mwf, listOf(time(1, 3, h = 10)), term, before)
        assertEquals(listOf(3L), c.delete.map { it.id })
    }

    @Test fun midTermANewTimeLeavesThePastAlone() {
        // Wednesday noon: today's 10:00 class has happened, Monday's and Friday's come next week and on the 12th.
        val c = ClassRules.changes(mwf, listOf(time(1, 3, 5, h = 11)), term, mid)
        val ended = c.update.associateBy { it.id }
        assertEquals(LocalDate.of(2027, 2, 9), ended.getValue(1).until)
        assertEquals(LocalDate.of(2027, 2, 10), ended.getValue(2).until)
        assertEquals(LocalDate.of(2027, 2, 9), ended.getValue(3).until)
        assertTrue(ended.values.all { it.start == t(10) })
        // Also today's, which has already happened: the old time is out of the timetable at once.
        assertTrue(ended.values.none { it.isLive } && c.insert.all { it.isLive })
        val next = c.insert.associate { it.day to it.first(term) }
        assertEquals(mapOf(1 to LocalDate.of(2027, 2, 15), 3 to LocalDate.of(2027, 2, 17), 5 to LocalDate.of(2027, 2, 12)), next)
        // Never two classes in the same week for one weekday.
        c.insert.forEach { n -> ended.values.filter { it.day == n.day }.forEach { o -> assertTrue(o.last(term) < n.first(term)) } }
    }

    @Test fun midTermBeforeTodaysClassTodayMoves() {
        val c = ClassRules.changes(listOf(slot(2, 3, 14)), listOf(time(3, h = 16)), term, mid)
        assertEquals(LocalDate.of(2027, 2, 9), c.update.single().until)
        assertEquals(LocalDate.of(2027, 2, 10), c.insert.single().first(term))
    }

    @Test fun editingTwiceInADayDoesNotPileUp() {
        val moved = slot(9, 1, 11, from = LocalDate.of(2027, 2, 10))
        val c = ClassRules.changes(listOf(moved), listOf(time(1, h = 12)), term, mid)
        assertEquals(listOf(moved.copy(start = t(12))), c.update)
        assertTrue(c.insert.isEmpty())
    }

    @Test fun inTheFirstWeekAMovedClassNeverLandsInThePast() {
        val wed = LocalDateTime.of(2027, 1, 6, 12, 0)
        fun moved(to: ClassTime): ClassSlot {
            val c = ClassRules.changes(listOf(slot(3, 5, 10)), listOf(to), term, wed)
            assertTrue(c.insert.isEmpty() && c.delete.isEmpty())
            return c.update.single().also { assertEquals(3L, it.id) }
        }
        assertEquals(LocalDate.of(2027, 1, 12), moved(time(2, h = 10)).first(term))
        assertEquals(LocalDate.of(2027, 1, 13), moved(time(3, h = 9)).first(term))
        assertEquals(LocalDate.of(2027, 1, 7), moved(time(4, h = 10)).first(term))
    }

    @Test fun aRoomChangeIsInPlaceEvenMidTerm() {
        val c = ClassRules.changes(mwf, listOf(time(1, 3, 5, h = 10, room = "L4")), term, mid)
        assertEquals(3, c.update.size)
        assertTrue(c.update.all { it.room == "L4" && it.until == null } && c.insert.isEmpty())
    }

    @Test fun addedMidTermNothingLandsInThePast() {
        val c = ClassRules.changes(emptyList(), listOf(time(3, h = 9), time(3, h = 15)), term, mid)
        assertEquals(listOf(LocalDate.of(2027, 2, 17), LocalDate.of(2027, 2, 10)), c.insert.map { it.first(term) })
    }

    @Test fun droppingKeepsWhatHappened() {
        val late = slot(4, 2, 9, from = LocalDate.of(2027, 2, 11))
        val c = ClassRules.drop(mwf + late, term, mid)
        assertEquals(listOf(4L), c.delete.map { it.id })
        assertEquals(3, c.update.size)
        assertTrue(c.update.none { it.isLive })
        assertTrue(c.update.all { it.meets(term) })
    }

    @Test fun aDayThatNeverComesRoundDoesNotMeet() {
        val short = Term(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 6))
        assertTrue(slot(1, 3, 9).meets(short))
        assertFalse(slot(1, 5, 9).meets(short))
        assertFalse(slot(1, 5, 9).hasMet(short, mid))
    }

    @Test fun clashesAreFoundAndTouchingIsFine() {
        val others = listOf("Maths" to slot(1, 1, 10), "Physics" to slot(2, 3, 9, 90))
        assertEquals("Physics", ClassRules.clash(listOf(time(3, h = 10)), others)?.first)
        assertNull(ClassRules.clash(listOf(time(1, h = 11), time(1, h = 9)), others))
        assertNull(ClassRules.clash(listOf(time(2, h = 10)), others))
    }

    @Test fun movingTheTermNeverFillsThePast() {
        val later = Term(LocalDate.of(2027, 2, 15), term.end)
        val r = ClassRules.retime(mwf, later, term, mid)
        assertEquals(listOf(LocalDate.of(2027, 2, 15), LocalDate.of(2027, 2, 17), LocalDate.of(2027, 2, 12)), r.map { it.first(term) })
        // A running term, or one still ahead, is left as it is.
        assertEquals(mwf, ClassRules.retime(mwf, term, term.copy(end = term.end.plusDays(7)), mid))
        assertEquals(mwf, ClassRules.retime(mwf, term, later, before))
    }

    @Test fun endPicker() {
        val c = time(1, h = 10)
        assertEquals(50, ClassRules.withEnd(c, 10 * 60 + 50).minutes)
        assertEquals(c.copy(startMin = 8 * 60), ClassRules.withEnd(c, 9 * 60))
        assertEquals(90, ClassRules.withEnd(time(1, h = 23), 30).minutes)
        assertEquals(ClassTime(setOf(1), 0, 30), ClassRules.withEnd(c, 30))
        assertEquals(5, ClassRules.withEnd(c, 0).minutes)
    }

    @Test fun labels() {
        assertEquals("CS301", ClassRules.shortLabel("CS301", "Algorithms"))
        assertEquals("CS301", ClassRules.shortLabel("", "cs301 Algorithms"))
        assertEquals("LA", ClassRules.shortLabel("", "Linear Algebra"))
        assertEquals("OS", ClassRules.shortLabel("", "Operating Systems"))
        assertEquals("Ethics", ClassRules.shortLabel("", "Ethics"))
        assertEquals("Prob", ClassRules.shortLabel("", "Probability"))
        assertEquals("Art", ClassRules.shortLabel("", "Art"))
        assertEquals("", ClassRules.shortLabel("", " "))
    }

    @Test fun untilIsTheEndOfTheLocalDay() {
        val d = LocalDate.of(2027, 4, 30)
        assertEquals("FREQ=WEEKLY;UNTIL=20270430T182959Z", ClassRules.rrule(d, ZoneId.of("Asia/Kolkata")))
        // An evening class on the last day in New York still counts.
        assertEquals("FREQ=WEEKLY;UNTIL=20270501T035959Z", ClassRules.rrule(d, ZoneId.of("America/New_York")))
    }

    @Test fun signatureNoticesEveryChange() {
        val e = ClassEvent("Algorithms", term.start, term.end, t(10), 60, "L3", CalColour.SAGE, null)
        assertEquals(e.signature, e.copy().signature)
        listOf(e.copy(title = "A"), e.copy(last = term.end.minusDays(1)), e.copy(start = t(11)), e.copy(minutes = 50), e.copy(room = null), e.copy(colour = CalColour.GRAPE), e.copy(reminder = 10))
            .forEach { assertNotEquals(e.signature, it.signature) }
    }
}
