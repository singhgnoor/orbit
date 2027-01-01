package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** COURSES_SPEC. Now is Mon 4 Jan 2027, 12:00. */
class StudyTest {
    private fun d(m: Int, day: Int) = LocalDate.of(2027, m, day)
    private val now = LocalDateTime.of(2027, 1, 4, 12, 0)
    private val seven = LocalTime.of(19, 0)
    private val r = StudyRhythm(4 * 60, now, d(1, 4), setOf(2, 4), seven, 60)

    @Test fun hoursBecomeSessionsRoundedUp() {
        assertEquals(listOf(d(1, 5), d(1, 7), d(1, 12), d(1, 14)), StudyRules.sessions(r, emptyList()))
        assertEquals(3, StudyRules.sessions(r.copy(minutes = 90), emptyList()).size)
        assertEquals(0, StudyRules.sessions(r.copy(minutesLeft = 0), emptyList()).size)
        assertTrue(StudyRules.sessions(r.copy(days = emptySet()), emptyList()).isEmpty())
    }

    @Test fun todayCountsOnlyWhenItsTimeIsStillAhead() {
        assertEquals(d(1, 4), StudyRules.sessions(r.copy(days = setOf(1)), emptyList()).first())
        assertEquals(d(1, 11), StudyRules.sessions(r.copy(days = setOf(1), start = LocalTime.of(9, 0)), emptyList()).first())
    }

    @Test fun aLaterFirstDayIsKept() = assertEquals(d(2, 2), StudyRules.sessions(r.copy(firstDay = d(2, 1)), emptyList()).first())

    @Test fun aDayOffMovesTheFinishInsteadOfDroppingASession() {
        val off = listOf(DayRange(d(1, 7), d(1, 7)))
        assertEquals(listOf(d(1, 5), d(1, 12), d(1, 14), d(1, 19)), StudyRules.sessions(r, off))
        assertEquals(StudyRules.sessions(r, emptyList()), StudyRules.sessions(r.copy(onDaysOff = true), off))
    }

    @Test fun sessionsThatWentByCountAsDone() {
        assertEquals(240, StudyRules.minutesLeft(r, emptyList(), now))
        assertEquals(180, StudyRules.minutesLeft(r, emptyList(), d(1, 5).atTime(19, 0)))
        assertEquals(0, StudyRules.minutesLeft(r, emptyList(), d(6, 1).atTime(9, 0)))
        // The last session is longer than what was left: never below zero.
        assertEquals(0, StudyRules.minutesLeft(r.copy(minutesLeft = 30), emptyList(), d(6, 1).atTime(9, 0)))
    }

    private fun busy(day: LocalDate, h: Int, m: Int = 0, len: Long = 60) = day.atTime(h, m).let { Busy(it, it.plusMinutes(len)) }

    @Test fun clashesCountSessionsAndTouchingIsFine() {
        val s = StudyRules.sessions(r, emptyList())
        assertEquals(1, StudyRules.clashes(s, seven, 60, listOf(busy(d(1, 5), 19, 30), busy(d(1, 5), 18, 30), busy(d(1, 7), 18), busy(d(1, 7), 20))))
        assertEquals(0, StudyRules.clashes(s, seven, 60, listOf(busy(d(1, 6), 19))))
    }

    @Test fun theNearestStartThatIsFreeEveryTime() {
        val s = StudyRules.sessions(r, emptyList())
        assertEquals(LocalTime.of(20, 0), StudyRules.freeStart(s, seven, 60, listOf(busy(d(1, 5), 18, 0, 120)), now))
        assertNull(StudyRules.freeStart(s, seven, 60, listOf(Busy(d(1, 5).atTime(0, 0), d(1, 6).atTime(0, 0))), now))
        // Never a time today that has already gone by.
        val today = StudyRules.sessions(r.copy(days = setOf(1)), emptyList())
        val free = StudyRules.freeStart(today, LocalTime.of(12, 30), 60, listOf(busy(d(1, 4), 12, 30, 9 * 60)), now)
        assertTrue(free == null || free > LocalTime.NOON)
    }

    @Test fun stepsAreWholeHours() {
        assertEquals(480, StudyRules.step(450, true)); assertEquals(420, StudyRules.step(450, false))
        assertEquals(360, StudyRules.step(420, false)); assertEquals(60, StudyRules.step(60, false)); assertEquals(60, StudyRules.step(0, true))
        assertEquals(StudyRules.MAX_MINUTES, StudyRules.step(StudyRules.MAX_MINUTES, true))
    }

    @Test fun onlyWebLinksAndANameFromThem() {
        assertEquals("https://www.coursera.org/learn/machine-learning", StudyRules.link(" www.coursera.org/learn/machine-learning "))
        for (bad in listOf("", "machine learning", "javascript:alert(1)", "file:///etc/x", "intent://x.y", "hello")) assertNull(bad, StudyRules.link(bad))
        assertEquals("Machine learning", StudyRules.nameFrom("https://www.coursera.org/learn/machine-learning?action=enroll"))
        assertEquals("Google data analytics", StudyRules.nameFrom("https://www.coursera.org/professional-certificates/google-data-analytics"))
        assertNull(StudyRules.nameFrom("https://www.coursera.org/learn")); assertNull(StudyRules.nameFrom("https://example.com/abc"))
    }
}
