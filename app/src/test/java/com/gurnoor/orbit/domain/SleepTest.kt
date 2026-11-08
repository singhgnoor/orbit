package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val D = LocalDate.of(2026, 11, 9)
private fun t(h: Int, m: Int) = LocalTime.of(h, m)
private fun at(day: LocalDate, h: Int, m: Int) = day.atTime(h, m)

/** A night that wakes on [wakeDay]; a bed after noon is the evening before. */
fun night(wakeDay: LocalDate, bed: LocalTime, wake: LocalTime): Night {
    val w = wakeDay.atTime(wake)
    val b = if (bed.isAfter(LocalTime.NOON)) wakeDay.minusDays(1).atTime(bed) else wakeDay.atTime(bed)
    return Night(b, w)
}

/** The seed's 7 nights before today (DAILY_LOG_SPEC §8), oldest first. */
val SEED_NIGHTS = listOf(
    t(23, 50) to t(7, 20), t(0, 10) to t(7, 30), t(0, 20) to t(7, 30), t(0, 30) to t(7, 45),
    t(0, 30) to t(7, 40), t(0, 40) to t(7, 50), t(1, 0) to t(8, 0),
).mapIndexed { i, (b, w) -> night(D.minusDays(7L - i), b, w) }

class SleepScoreTest {
    @Test fun `figma sample is 78`() {
        val r = SleepScore.score(night(D, t(1, 10), t(8, 5)), SEED_NIGHTS.map { it.bed.toLocalTime() })
        assertEquals(41.5, r.duration, 0.01)
        assertEquals(16.67, r.consistency, 0.01)
        assertEquals(20.31, r.timing, 0.01)
        assertEquals(78, r.score)
        assertEquals(SleepScore.Label.SOLID, r.label)
    }

    @Test fun `perfect night is 100`() {
        val prev = List(7) { t(0, 30) }
        val r = SleepScore.score(night(D, t(0, 30), t(8, 0)), prev)
        assertEquals(100, r.score)
        assertEquals(SleepScore.Label.GREAT, r.label)
    }

    @Test fun `long sleep never exceeds 45`() {
        val r = SleepScore.score(night(D, t(22, 0), t(11, 0)), emptyList())
        assertEquals(45.0, r.duration, 0.0)
    }

    @Test fun `bedtimes are circular across midnight`() {
        assertEquals(30.0, SleepScore.circularDiff(t(23, 50), t(0, 20)), 0.001)
        assertEquals(350.0, SleepScore.rel(t(23, 50)), 0.001)
        assertEquals(380.0, SleepScore.rel(t(0, 20)), 0.001)
        // Median across midnight: 23:50, 00:00, 00:20 → 00:00, so a 00:00 bed is perfectly consistent.
        val r = SleepScore.score(night(D, t(0, 0), t(7, 30)), listOf(t(23, 50), t(0, 0), t(0, 20)))
        assertEquals(30.0, r.consistency, 0.001)
    }

    @Test fun `fewer than 3 nights gives neutral consistency`() {
        val r = SleepScore.score(night(D, t(3, 0), t(9, 0)), listOf(t(23, 0), t(23, 0)))
        assertEquals(24.0, r.consistency, 0.0)
        assertEquals(1, r.baselineNightsLeft)
        assertNull(r.bedOffsetMinutes)
    }

    @Test fun `labels never go below light`() {
        assertEquals(SleepScore.Label.OKAY, SleepScore.labelFor(55))
        assertEquals(SleepScore.Label.LIGHT, SleepScore.labelFor(54))
        assertEquals(SleepScore.Label.LIGHT, SleepScore.labelFor(0))
        assertEquals(SleepScore.Label.SOLID, SleepScore.labelFor(84))
    }

    @Test fun `delta needs three nights and at least one point`() {
        assertEquals(SleepScore.Delta.None, SleepScore.delta(80, listOf(70, 70)))
        assertEquals(SleepScore.Delta.Up(10), SleepScore.delta(80, listOf(70, 70, 70)))
        assertEquals(SleepScore.Delta.Lighter, SleepScore.delta(60, listOf(70, 70, 70)))
        assertEquals(SleepScore.Delta.None, SleepScore.delta(70, listOf(70, 70, 70)))
    }
}

class TonightTipTest {
    @Test fun `picks the smallest shift that adds four points`() {
        val nights = SEED_NIGHTS.drop(1) + night(D, t(1, 10), t(8, 5))
        val tip = TonightTip.suggest(nights, lastScore = 78)
        assertTrue(tip is TonightTip.Tip.LightsOut)
        tip as TonightTip.Tip.LightsOut
        assertEquals(15, tip.minutesEarlier)
        assertEquals(t(0, 55), tip.at)
    }

    @Test fun `no shift helps keeps the same bedtime`() {
        // Already at the median, long sleep, early midpoint: nothing earlier adds 4 points.
        val nights = List(7) { i -> night(D.minusDays(6L - i), t(22, 0), t(6, 0)) }
        assertEquals(TonightTip.Tip.SameBedtime, TonightTip.suggest(nights, lastScore = 80))
    }

    @Test fun `great night keeps it`() =
        assertEquals(TonightTip.Tip.KeepIt, TonightTip.suggest(SEED_NIGHTS, lastScore = 85))
}

class SleepGuesserTest {
    private val clock = DayClock()
    private fun off(d: LocalDate, h: Int, m: Int) = SleepGuesser.ScreenEvent(at(d, h, m), false)
    private fun on(d: LocalDate, h: Int, m: Int) = SleepGuesser.ScreenEvent(at(d, h, m), true)
    private val y = D.minusDays(1)

    @Test fun `phone check under five minutes merges the night`() {
        val events = listOf(off(y, 23, 30), on(D, 3, 0), off(D, 3, 3), on(D, 7, 15))
        val g = SleepGuesser.fromScreen(events)!!
        assertEquals(at(y, 23, 30), g.start)
        assertEquals(at(D, 7, 15), g.end)
    }

    @Test fun `longer use splits gaps and the longest wins`() {
        val events = listOf(off(y, 22, 0), on(D, 1, 0), off(D, 1, 20), on(D, 8, 0))
        val gaps = SleepGuesser.gaps(events)
        assertEquals(2, gaps.size)
        val g = SleepGuesser.fromScreen(events)!!
        assertEquals(at(D, 1, 20), g.start)
    }

    @Test fun `no qualifying gap falls back`() {
        val events = listOf(off(D, 14, 0), on(D, 15, 0))
        val g = SleepGuesser.guess(at(D, 9, 0), clock, null, events, null)
        assertTrue(g.isFallback)
        assertEquals(at(D, 0, 30), g.bed)
        assertEquals(at(D, 7, 30), g.wake)
    }

    @Test fun `fallback uses last confirmed clock times`() {
        val g = SleepGuesser.guess(at(D, 9, 0), clock, null, emptyList(), t(23, 40) to t(7, 0))
        assertEquals(at(y, 23, 40), g.bed)
        assertEquals(at(D, 7, 0), g.wake)
    }

    @Test fun `wake after noon still qualifies`() {
        val g = SleepGuesser.fromScreen(listOf(off(D, 4, 30), on(D, 12, 40)))!!
        assertEquals(at(D, 12, 40), g.end)
        assertNull(SleepGuesser.fromScreen(listOf(off(D, 4, 30), on(D, 13, 20))))
    }

    @Test fun `entry date is the wake date with the 04_00 boundary`() {
        assertEquals(D, SleepGuesser.entryDate(at(D, 6, 30), clock))
        assertEquals(D, SleepGuesser.entryDate(at(D, 4, 1), clock))
        assertEquals(y, SleepGuesser.entryDate(at(D, 3, 59), clock))
        val n = night(D, t(23, 30), t(6, 30))
        assertEquals(420.0, n.asleepMinutes, 0.0)
    }

    @Test fun `unpaired events are ignored`() {
        val events = listOf(on(y, 18, 30), off(y, 23, 0), on(D, 7, 0), off(D, 7, 30))
        assertEquals(listOf(SleepGuesser.Gap(at(y, 23, 0), at(D, 7, 0))), SleepGuesser.gaps(events))
    }

    @Test fun `health connect wins`() {
        val hc = night(D, t(0, 0), t(7, 0))
        val g = SleepGuesser.guess(at(D, 9, 0), clock, hc, listOf(off(y, 22, 0), on(D, 8, 0)), null)
        assertEquals(SleepSource.HEALTH_CONNECT, g.source)
        assertFalse(g.isFallback)
    }
}
