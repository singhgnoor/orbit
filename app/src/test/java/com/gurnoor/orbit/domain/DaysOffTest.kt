package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** CLASSES_SPEC §8. The term is Mon 4 Jan to Fri 30 Apr 2027. */
class DaysOffTest {
    private val term = Term(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 4, 30))
    private fun d(m: Int, day: Int) = LocalDate.of(2027, m, day)
    private fun slot(day: Int, h: Int = 10, from: LocalDate? = null, until: LocalDate? = null) = ClassSlot(1, day, LocalTime.of(h, 0), 60, null, from, until)
    private val midsems = DayRange(d(3, 1), d(3, 6))

    @Test fun midsemWeekLeavesOutOneClassPerWeekday() {
        val all = DaysOff.dates(slot(1), term, emptyList())
        val kept = DaysOff.dates(slot(1), term, listOf(midsems))
        assertEquals(listOf(d(3, 1)), all - kept.toSet())
        assertEquals(17, all.size)
    }

    @Test fun bothEndsCountAndTheDaysAroundDont() {
        val off = listOf(DayRange(d(3, 3), d(3, 5)))
        assertTrue(d(3, 3) !in DaysOff.dates(slot(3), term, off) && d(3, 5) !in DaysOff.dates(slot(5), term, off))
        assertTrue(d(3, 2) in DaysOff.dates(slot(2), term, off) && d(3, 6) in DaysOff.dates(slot(6), term, off))
    }

    @Test fun overlappingDaysOffAreCountedOnce() {
        val holiday = DayRange(d(3, 2), d(3, 2))
        val slots = listOf(slot(1), slot(2), slot(3))
        assertEquals(3, DaysOff.classesIn(midsems, slots, term, emptyList()))
        assertEquals(0, DaysOff.classesIn(holiday, slots, term, listOf(midsems)))
        assertEquals(DaysOff.dates(slot(2), term, listOf(midsems)), DaysOff.dates(slot(2), term, listOf(midsems, holiday)))
    }

    @Test fun twoClassesOnOneDayBothMakeWay() =
        assertEquals(2, DaysOff.classesIn(DayRange(d(2, 1), d(2, 1)), listOf(slot(1, 9), slot(1, 14), slot(2)), term, emptyList()))

    @Test fun daysOutsideTheTermChangeNothing() {
        val off = listOf(DayRange(d(5, 3), d(5, 8)), DayRange(LocalDate.of(2026, 12, 20), d(1, 3)))
        assertEquals(DaysOff.dates(slot(1), term, emptyList()), DaysOff.dates(slot(1), term, off))
    }

    @Test fun aReplacedClassKeepsItsOwnWeeks() =
        assertEquals(listOf(d(2, 22), d(3, 8)), DaysOff.dates(slot(1, from = d(2, 22), until = d(3, 14)), term, listOf(midsems)))

    @Test fun nothingLeftMeansNoDates() =
        assertTrue(DaysOff.dates(slot(1), term, listOf(DayRange(term.start, term.end))).isEmpty())

    @Test fun tappingMakesARangeThenStartsOver() {
        val one = DaysOff.tap(null, d(3, 3))
        assertEquals(DayRange(d(3, 3), d(3, 3)), one)
        assertEquals(DayRange(d(3, 3), d(3, 6)), DaysOff.tap(one, d(3, 6)))
        assertEquals(DayRange(d(3, 1), d(3, 1)), DaysOff.tap(one, d(3, 1)))
        assertEquals(DayRange(d(3, 4), d(3, 4)), DaysOff.tap(midsems, d(3, 4)))
        assertEquals(one, DaysOff.tap(one, d(3, 3)))
    }

    @Test fun onceBegunOnlyTheEndMoves() =
        assertEquals(DayRange(d(3, 1), d(3, 4)), DaysOff.tap(midsems, d(3, 4), fixedFrom = d(3, 1)))

    /** Events written by 3.3 must not look changed after the update. */
    @Test fun withoutDaysOffTheSignatureIsTheOldOne() {
        val e = ClassEvent("Algorithms", d(1, 4), d(4, 30), LocalTime.of(10, 0), 60, "L3", CalColour.BLUEBERRY, null)
        assertEquals("2027-01-04|2027-04-30|10:00|60|9|-|L3|Algorithms", e.signature)
        assertTrue(e.copy(skip = listOf(d(3, 1))).signature != e.signature)
    }
}
