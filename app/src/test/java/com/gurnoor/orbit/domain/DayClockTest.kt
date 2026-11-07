package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class DayClockTest {
    private val clock = DayClock()
    private val sun = LocalDate.of(2026, 11, 8)

    @Test fun `03_59 still belongs to the previous day`() {
        assertEquals(sun, clock.today(LocalDateTime.of(2026, 11, 9, 3, 59)))
    }

    @Test fun `04_00 starts the new day`() {
        assertEquals(sun.plusDays(1), clock.today(LocalDateTime.of(2026, 11, 9, 4, 0)))
    }

    @Test fun `planning at 00_30 targets the same tomorrow as 23_50`() {
        val lateEvening = clock.tomorrow(LocalDateTime.of(2026, 11, 8, 23, 50))
        val afterMidnight = clock.tomorrow(LocalDateTime.of(2026, 11, 9, 0, 30))
        assertEquals(lateEvening, afterMidnight)
        assertEquals(sun.plusDays(1), afterMidnight)
    }

    @Test fun `zero offset behaves like midnight`() {
        val c = DayClock(0)
        assertEquals(sun.plusDays(1), c.today(LocalDateTime.of(2026, 11, 9, 0, 0)))
        assertEquals(sun, c.today(LocalDateTime.of(2026, 11, 8, 23, 59)))
    }

    @Test fun `six hour offset`() {
        val c = DayClock(6 * 60)
        assertEquals(sun, c.today(LocalDateTime.of(2026, 11, 9, 5, 59)))
        assertEquals(sun.plusDays(1), c.today(LocalDateTime.of(2026, 11, 9, 6, 0)))
    }

    @Test fun `start and end of a logical day`() {
        assertEquals(LocalDateTime.of(2026, 11, 8, 4, 0), clock.startOf(sun))
        assertEquals(LocalDateTime.of(2026, 11, 9, 4, 0), clock.endOf(sun))
    }

    @Test fun `local dates survive a DST change`() {
        // Europe DST end: 2026-10-25. Local wall-clock math has no 23/25h surprises.
        assertEquals(LocalDate.of(2026, 10, 24), clock.today(LocalDateTime.of(2026, 10, 25, 2, 30)))
        assertEquals(LocalDate.of(2026, 10, 25), clock.today(LocalDateTime.of(2026, 10, 25, 4, 0)))
    }
}
