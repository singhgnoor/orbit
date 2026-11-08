package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.TimelineLayout.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineLayoutTest {
    private fun h(a: Double, b: Double) = Span((a * 60).toFloat(), (b * 60).toFloat())

    @Test fun `no overlap is full width`() {
        val p = TimelineLayout.place(listOf(h(9.0, 10.0), h(10.0, 11.0)), 0f)
        assertTrue(p.all { it.lanes == 1 && !it.hidden })
    }

    @Test fun `two overlapping take two lanes`() {
        val p = TimelineLayout.place(listOf(h(9.0, 11.0), h(10.0, 12.0)), 0f)
        assertEquals(listOf(0, 1), p.map { it.lane })
        assertTrue(p.all { it.lanes == 2 })
    }

    @Test fun `a third concurrent folds into +n`() {
        val p = TimelineLayout.place(listOf(h(9.0, 12.0), h(9.5, 11.0), h(10.0, 10.5), h(10.2, 10.4)), 0f)
        assertEquals(2, p.count { it.hidden })
        assertEquals(2, p.filter { !it.hidden }.sumOf { it.more })
        assertTrue(p.filter { !it.hidden }.map { it.lane }.toSet() == setOf(0, 1))
    }

    @Test fun `tiny events stretched to the minimum height don't overlap on screen`() {
        // Two 5-minute events 10 minutes apart; with a 20-minute visual minimum they collide.
        val p = TimelineLayout.place(listOf(h(9.0, 9.0 + 5 / 60.0), h(9.0 + 10 / 60.0, 9.0 + 15 / 60.0)), 20f)
        assertEquals(listOf(0, 1), p.map { it.lane })
    }

    @Test fun `twenty events stay at most two lanes`() {
        val spans = (0 until 20).map { i -> h(8.0 + i * 0.4, 8.0 + i * 0.4 + 1.0) }
        val p = TimelineLayout.place(spans, 15f)
        assertTrue(p.all { it.lane < 2 })
        assertEquals(20, p.count { !it.hidden } + p.sumOf { it.more })
    }
}
