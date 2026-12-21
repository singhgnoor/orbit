package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HelpingCheckTest {
    private val since = LocalDate.of(2026, 12, 22)
    private val today = since.plusDays(28)

    private fun items(placed: Int, placedDone: Int, unplaced: Int, unplacedDone: Int, start: LocalDate) =
        (0 until placed).map { HelpingCheck.Item(start.plusDays((it % 28).toLong()), true, it < placedDone) } +
            (0 until unplaced).map { HelpingCheck.Item(start.plusDays((it % 28).toLong()), false, it < unplacedDone) }

    @Test fun dueAfter28DaysThenEvery4Weeks() {
        assertFalse(HelpingCheck.due(since, since.plusDays(27)))
        assertTrue(HelpingCheck.due(since, since.plusDays(28)))
        assertTrue(HelpingCheck.due(since, since.plusDays(34)))
        assertFalse(HelpingCheck.due(since, since.plusDays(35)))
        assertTrue(HelpingCheck.due(since, since.plusDays(56)))
        assertFalse(HelpingCheck.due(null, today))
    }

    @Test fun countsLikeTheSpec() {
        val r = HelpingCheck.check(items(20, 14, 21, 9, since), since, today)!!
        assertEquals(HelpingCheck.Counts(14, 20, 9, 21), r.now)
        assertNull(r.before)
        assertFalse(r.now.noDifference)
    }

    @Test fun needsTenOfEach() {
        assertNull(HelpingCheck.check(items(9, 9, 30, 3, since), since, today))
    }

    @Test fun sameIsSaidPlainly() {
        val r = HelpingCheck.check(items(10, 5, 10, 5, since), since, today)!!
        assertTrue(r.now.noDifference)
    }

    @Test fun comparesWithBefore() {
        val old = items(12, 4, 15, 5, since.minusDays(28))
        val r = HelpingCheck.check(old + items(20, 14, 21, 9, since), since, today)
        assertNotNull(r!!.before)
        assertEquals(12, r.before!!.placedN)
    }
}
