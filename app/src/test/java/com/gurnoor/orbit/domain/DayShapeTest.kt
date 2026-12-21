package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

private fun h(hh: Int, mm: Int = 0) = hh * 60 + mm
private fun span(a: Int, b: Int) = Span(a, b)

class ShapeMathTest {
    @Test fun snapsToQuarterHours() {
        assertEquals(h(14), ShapeMath.snap(h(14, 7)))
        assertEquals(h(14, 15), ShapeMath.snap(h(14, 8)))
        assertEquals(h(14, 15), ShapeMath.roundUp(h(14, 1)))
        assertEquals(h(14), ShapeMath.roundUp(h(14)))
    }

    @Test fun lengthIs15MinutesTo8Hours() {
        assertEquals(15, ShapeMath.clampLength(5))
        assertEquals(480, ShapeMath.clampLength(600))
    }

    @Test fun quickOnesShareOneBlockRoundedUp() {
        assertEquals(0, ShapeMath.quickOnesMinutes(emptyList()))
        assertEquals(15, ShapeMath.quickOnesMinutes(listOf(5)))
        assertEquals(15, ShapeMath.quickOnesMinutes(listOf(5, 5, 5)))
        assertEquals(30, ShapeMath.quickOnesMinutes(listOf(5, 5, 5, 5)))
    }

    @Test fun summaryCountsFreeAndPlanned() {
        val s = ShapeMath.summary(fixed = listOf(span(h(9), h(11)), span(h(10), h(12))), planned = listOf(span(h(14), h(15, 30))), from = h(8), to = h(18))
        assertEquals(h(10) - h(3), s.freeMinutes)
        assertEquals(90, s.plannedMinutes)
        assertFalse(s.overfull)
        assertTrue(ShapeMath.summary(listOf(span(h(8), h(17))), listOf(span(h(16), h(18))), h(8), h(18)).overfull)
    }

    @Test fun nearestFreeLooksBothWays() {
        val busy = listOf(span(h(14), h(15)))
        assertEquals(h(15), ShapeMath.nearestFree(h(14, 30), 60, busy))
        assertEquals(h(13), ShapeMath.nearestFree(h(14), 60, busy))
        assertEquals(h(16), ShapeMath.nearestFree(h(16), 60, busy))
    }
}

class EverydayPlacerTest {
    private val lunch = EverydayBlock(1, "Lunch", 45, h(12, 30), h(14, 30), 0b1111111)

    @Test fun aFreeWindowTakesItsStart() {
        val p = EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, emptyList(), emptyList()).single()
        assertEquals(span(h(12, 30), h(13, 15)), p.span)
        assertFalse(p.clash)
    }

    @Test fun aClassInsideTheWindowPushesItLater() {
        val cls = Fixed("MA101", span(h(12), h(13, 30)))
        val p = EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, listOf(cls), emptyList()).single()
        assertEquals(span(h(13, 30), h(14, 15)), p.span)
    }

    @Test fun aTaskMovesItButItNeverMovesTheTask() {
        val task = span(h(12, 30), h(13, 30))
        val p = EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, emptyList(), listOf(task)).single()
        assertEquals(h(13, 30), p.span.start)
    }

    @Test fun aFullWindowSitsAtItsStartBesideTheClash() {
        val full = Fixed("Lab", span(h(12), h(15)))
        val p = EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, listOf(full), emptyList()).single()
        assertEquals(span(h(12, 30), h(13, 15)), p.span)
        assertTrue(p.clash)
    }

    @Test fun aDayOverrideMovesOrSkipsForThatDayOnly() {
        val moved = EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, emptyList(), emptyList(), listOf(EverydayOverride(1, start = h(15)))).single()
        assertEquals(span(h(15), h(15, 45)), moved.span)
        assertTrue(moved.moved)
        assertTrue(EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, emptyList(), emptyList(), listOf(EverydayOverride(1, skipped = true))).isEmpty())
    }

    @Test fun aSameNameCalendarEventIsUsedInstead() {
        val ev = Fixed("lunch ", span(h(13), h(14)))
        val p = EverydayPlacer.place(listOf(lunch), DayOfWeek.MONDAY, listOf(ev), emptyList()).single()
        assertTrue(p.fromEvent)
        assertEquals(ev.span, p.span)
    }

    @Test fun daysAndSwitchesAreRespected() {
        val gym = EverydayBlock(2, "Gym", 60, h(17), h(20), 0b0111111) // Mon–Sat
        assertTrue(EverydayPlacer.place(listOf(gym), DayOfWeek.SUNDAY, emptyList(), emptyList()).isEmpty())
        assertEquals(1, EverydayPlacer.place(listOf(gym), DayOfWeek.SATURDAY, emptyList(), emptyList()).size)
        assertTrue(EverydayPlacer.place(listOf(gym.copy(enabled = false)), DayOfWeek.MONDAY, emptyList(), emptyList()).isEmpty())
        assertTrue(EverydayPlacer.SUGGESTED.none { it.first.enabled })
    }

    @Test fun everydayBlocksDontStackOnEachOther() {
        val a = EverydayBlock(1, "Breakfast", 30, h(8), h(10), 0b1111111)
        val b = EverydayBlock(2, "Getting ready", 30, h(8), h(10), 0b1111111)
        val out = EverydayPlacer.place(listOf(a, b), DayOfWeek.MONDAY, emptyList(), emptyList())
        assertEquals(h(8), out[0].span.start)
        assertEquals(h(8, 30), out[1].span.start)
    }
}

class DayShifterTest {
    private fun b(id: Long, s: Int, e: Int, done: Boolean = false) = DayShifter.Block(id, span(s, e), done)

    @Test fun keepsOrderAndLength() {
        val r = DayShifter.shift(listOf(b(1, h(9), h(10)), b(2, h(10), h(10, 30))), emptyList(), now = h(11, 5))
        assertEquals(span(h(11, 15), h(12, 15)), r.moves[1])
        // Breathing room: 10 minutes after the first, rounded up to the quarter hour.
        assertEquals(span(h(12, 30), h(13)), r.moves[2])
        assertTrue(r.tray.isEmpty())
    }

    @Test fun respectsFixedEvents() {
        val r = DayShifter.shift(listOf(b(1, h(9), h(10))), listOf(span(h(11), h(13))), now = h(10, 50))
        assertEquals(h(13, 15), r.moves[1]!!.start)
    }

    @Test fun breathingRoomIsGivenUpBeforeABlock() {
        // A 60-minute gap exactly: no room for breathing, so it fits without.
        val r = DayShifter.shift(listOf(b(1, h(9), h(10))), listOf(span(h(12), h(23))), now = h(11))
        assertEquals(span(h(11), h(12)), r.moves[1])
    }

    @Test fun neverEndsAfter22AndOverflowGoesToTheTray() {
        val r = DayShifter.shift(listOf(b(1, h(9), h(11)), b(2, h(11), h(12))), emptyList(), now = h(20, 40))
        assertEquals(listOf(1L), r.tray)
        assertEquals(span(h(20, 45), h(21, 45)), r.moves[2])
        assertTrue(r.moves.values.all { it.end <= h(22) })
    }

    @Test fun aRunningBlockStaysPut() {
        val r = DayShifter.shift(listOf(b(1, h(9), h(10)), b(2, h(11), h(12))), emptyList(), now = h(11, 20))
        assertEquals(2L, r.running)
        assertNull(r.moves[2])
        assertTrue(r.moves[1]!!.start >= h(12))
    }

    @Test fun doneBlocksDontMoveAndSlippedNeedsAPassedEnd() {
        val blocks = listOf(b(1, h(9), h(10), done = true), b(2, h(15), h(16)))
        assertFalse(DayShifter.slipped(blocks, now = h(12)))
        assertTrue(DayShifter.slipped(listOf(b(1, h(9), h(10))), now = h(10)))
        val r = DayShifter.shift(blocks, emptyList(), now = h(12))
        assertNull(r.moves[1])
    }
}

class DurationLearnerTest {
    private val min = 60_000L

    @Test fun believableLimits() {
        assertEquals(60, DurationLearner.estimate(0, 60 * min, plannedMin = 60))
        assertEquals(15, DurationLearner.estimate(0, 15 * min, plannedMin = 60))
        assertNull(DurationLearner.estimate(0, 14 * min, plannedMin = 60))
        assertEquals(180, DurationLearner.estimate(0, 180 * min, plannedMin = 60))
        assertNull(DurationLearner.estimate(0, 181 * min, plannedMin = 60))
    }

    @Test fun lateTicksAreIgnored() {
        assertNull(DurationLearner.estimate(0, 100 * min, plannedMin = 60, lookBackAt = 90 * min))
        assertEquals(60, DurationLearner.estimate(0, 60 * min, plannedMin = 60, lookBackAt = 90 * min))
    }

    @Test fun eventsInBetweenAndDriftAreSubtracted() {
        val e = DurationLearner.estimate(0, 120 * min, plannedMin = 60, between = listOf(30 * min..60 * min, 50 * min..70 * min), driftMs = 10 * min)
        assertEquals(120 - 40 - 10, e)
    }

    @Test fun startsAfterWhateverCameBefore() {
        assertEquals(45, DurationLearner.estimate(0, 75 * min, plannedMin = 60, previousEnd = 30 * min))
    }

    @Test fun fourSamplesAreNotEnoughFiveGiveTheMedian() {
        val k = TaskSizer.Kind.READING
        val four = listOf(100, 110, 120, 130).map { DurationLearner.Sample(k, 90, it) }
        assertNull(DurationLearner.suggestion(k, four))
        val five = four + DurationLearner.Sample(k, 90, 125)
        assertEquals(120, DurationLearner.suggestion(k, five))
        // Other kinds don't count.
        assertNull(DurationLearner.suggestion(TaskSizer.Kind.CODING, five))
        assertEquals(135, DurationLearner.biggerThanItLooked(90))
    }
}
