package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DialMathTest {
    private val d = LocalDate.of(2026, 11, 9)
    private val night = DialMath.Night(d.atTime(1, 10), d.atTime(8, 5))

    @Test fun `cardinal points`() {
        assertEquals(0, DialMath.minuteAt(0f, -100f))      // 12 o'clock = 00:00
        assertEquals(360, DialMath.minuteAt(100f, 0f))     // 3 o'clock = 06:00
        assertEquals(720, DialMath.minuteAt(0f, 100f))     // 6 o'clock = 12:00
        assertEquals(1080, DialMath.minuteAt(-100f, 0f))   // 9 o'clock = 18:00
    }

    @Test fun `just either side of midnight snaps to five`() {
        assertEquals(5, DialMath.minuteAt(2.2f, -100f))
        assertEquals(1435, DialMath.minuteAt(-2.2f, -100f))
    }

    @Test fun `shortest delta wraps`() {
        assertEquals(10, DialMath.shortestDelta(1435, 5))
        assertEquals(-10, DialMath.shortestDelta(5, 1435))
    }

    @Test fun `dragging bed across midnight moves to the previous evening`() {
        val n = DialMath.drag(night, DialMath.Handle.BED, 23 * 60 + 50)
        assertEquals(d.minusDays(1).atTime(23, 50), n.bed)
        assertEquals(night.wake, n.wake)
    }

    @Test fun `duration clamps and the other handle stays`() {
        val short = DialMath.drag(night, DialMath.Handle.WAKE, 1 * 60 + 30)
        assertEquals(60L, short.minutes)
        assertEquals(night.bed, short.bed)
        val long = DialMath.Night(d.minusDays(1).atTime(18, 0), d.atTime(9, 0))
        val clamped = DialMath.drag(long, DialMath.Handle.WAKE, 11 * 60)
        assertEquals(16 * 60L, clamped.minutes)
    }

    @Test fun `nudge adds five minutes`() {
        assertEquals(d.atTime(8, 10), DialMath.nudge(night, DialMath.Handle.WAKE, 5).wake)
        assertEquals(d.atTime(1, 5), DialMath.nudge(night, DialMath.Handle.BED, -5).bed)
    }

    @Test fun `quarter crossings`() {
        assertTrue(DialMath.crossedQuarter(10, 15))
        assertFalse(DialMath.crossedQuarter(15, 25))
    }
}
