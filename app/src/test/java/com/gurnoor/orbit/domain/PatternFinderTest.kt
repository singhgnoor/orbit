package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.PatternFinder.Day
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PatternFinderTest {
    private val d0 = LocalDate.of(2026, 11, 1)
    private fun day(i: Int, late: Int? = null, sleep: Int? = null, covered: Boolean = true) =
        Day(d0.plusDays(i.toLong()), covered, lateDriftMin = late, lateDriftApp = if ((late ?: 0) >= 10) "Instagram" else null, sleepMin = sleep)

    @Test fun nothingAt13Days() {
        val days = (0 until 13).map { day(it, late = if (it < 6) 40 else 0, sleep = if (it < 6) 360 else 420) }
        assertEquals(PatternFinder.Result.Learning(13), PatternFinder.find(days))
    }

    @Test fun uncoveredDaysDontCount() {
        val days = (0 until 20).map { day(it, covered = it < 9) }
        assertEquals(PatternFinder.Result.Learning(9), PatternFinder.find(days))
    }

    @Test fun lateDriftAndSleepWithCounts() {
        val days = (0 until 17).map { day(it, late = if (it < 6) 40 else 0, sleep = if (it < 6) 365 else 410) }
        val r = PatternFinder.find(days) as PatternFinder.Result.Found
        val p = r.pattern
        assertEquals(PatternFinder.Kind.LATE_DRIFT_SLEEP, p.kind)
        assertEquals(6, p.withN); assertEquals(11, p.withoutN)
        assertEquals(45, p.withoutValue - p.withValue)
        assertEquals("Instagram", p.app)
    }

    @Test fun groupMinimums() {
        // Only 4 late nights: no pattern even with a big difference.
        val days = (0 until 20).map { day(it, late = if (it < 4) 40 else 0, sleep = if (it < 4) 300 else 450) }
        assertNull(PatternFinder.lateDriftSleep(days))
        assertEquals(PatternFinder.Result.NothingClear, PatternFinder.find(days))
    }

    @Test fun smallDifferencesStayHidden() {
        val days = (0 until 20).map { day(it, late = if (it < 8) 40 else 0, sleep = if (it < 8) 400 else 419) }
        assertNull(PatternFinder.lateDriftSleep(days))
        val days2 = (0 until 20).map { day(it, late = if (it < 8) 40 else 0, sleep = if (it < 8) 400 else 420) }
        assertTrue(PatternFinder.lateDriftSleep(days2) != null)
    }

    @Test fun ratesNeed15Points() {
        fun deep(i: Int, unlocks: Int, done: Boolean) = Day(d0.plusDays(i.toLong()), true, deepUnlocks = unlocks, deepDone = done)
        // Many unlocks: 2 of 6 done (33%). Few: 6 of 10 done (60%). 27 points.
        val days = (0 until 6).map { deep(it, 5, it < 2) } + (6 until 16).map { deep(it, 0, it < 12) }
        val p = PatternFinder.deepUnlocks(days)!!
        assertEquals(33, p.withValue); assertEquals(60, p.withoutValue)
        // 10 points apart: hidden.
        val close = (0 until 10).map { deep(it, 5, it < 5) } + (10 until 20).map { deep(it, 0, it < 16) }
        assertNull(PatternFinder.deepUnlocks(close))
    }

    @Test fun unknownIsNeverZero() {
        val days = (0 until 20).map { Day(d0.plusDays(it.toLong()), true, lateDriftMin = null, sleepMin = 400) }
        assertNull(PatternFinder.lateDriftSleep(days))
    }
}
