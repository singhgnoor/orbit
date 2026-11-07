package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class NudgePolicyTest {
    private val cfg = NudgePolicy.Config()
    private val fresh = NudgePolicy.State(
        tomorrowPlanned = false, tomorrowSkipped = false, eveningSentCount = 0,
        eveningPosted = false, eveningDismissed = false, todayPlanned = false, morningSent = false,
    )
    private fun at(h: Int, m: Int = 0, day: Int = 8) = LocalDateTime.of(2026, 11, day, h, m)

    // ---- quiet hours ----

    @Test fun `quiet hours wrap midnight and are half open`() {
        assertTrue(NudgePolicy.inQuietHours(LocalTime.of(22, 0), cfg))
        assertTrue(NudgePolicy.inQuietHours(LocalTime.of(3, 0), cfg))
        assertTrue(NudgePolicy.inQuietHours(LocalTime.of(7, 29), cfg))
        assertFalse(NudgePolicy.inQuietHours(LocalTime.of(7, 30), cfg))
        assertFalse(NudgePolicy.inQuietHours(LocalTime.of(21, 59), cfg))
    }

    @Test fun `nothing fires during quiet hours`() {
        assertFalse(NudgePolicy.decide(NudgeKind.EVENING, at(22, 5), cfg, fresh))
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(23, 0), cfg, fresh.copy(eveningPosted = true, eveningSentCount = 1)))
        assertFalse(NudgePolicy.decide(NudgeKind.MORNING, at(7, 0), cfg, fresh.copy(todayPlanned = true)))
    }

    // ---- evening ----

    @Test fun `evening fires when tomorrow is unplanned`() =
        assertTrue(NudgePolicy.decide(NudgeKind.EVENING, at(20), cfg, fresh))

    @Test fun `no evening nudge once tomorrow is planned`() =
        assertFalse(NudgePolicy.decide(NudgeKind.EVENING, at(20), cfg, fresh.copy(tomorrowPlanned = true)))

    @Test fun `not tonight silences the evening`() =
        assertFalse(NudgePolicy.decide(NudgeKind.EVENING, at(20), cfg, fresh.copy(tomorrowSkipped = true)))

    @Test fun `evening posts only once`() =
        assertFalse(NudgePolicy.decide(NudgeKind.EVENING, at(20, 5), cfg, fresh.copy(eveningPosted = true, eveningSentCount = 1)))

    // ---- follow-up ----

    private val afterFirst = fresh.copy(eveningPosted = true, eveningSentCount = 1)

    @Test fun `follow up fires after an ignored first nudge`() =
        assertTrue(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg, afterFirst))

    @Test fun `follow up needs the first one to have been sent`() =
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg, fresh))

    @Test fun `follow up respects not tonight`() =
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg, afterFirst.copy(tomorrowSkipped = true)))

    @Test fun `follow up respects a swiped away first nudge`() =
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg, afterFirst.copy(eveningDismissed = true)))

    @Test fun `follow up stops once planned`() =
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg, afterFirst.copy(tomorrowPlanned = true)))

    @Test fun `follow up can be turned off`() =
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg.copy(followUpEnabled = false), afterFirst))

    @Test fun `never more than two per evening`() =
        assertFalse(NudgePolicy.decide(NudgeKind.FOLLOW_UP, at(21, 30), cfg, afterFirst.copy(eveningSentCount = 2)))

    // ---- morning ----

    @Test fun `morning brief only when today was planned`() {
        assertFalse(NudgePolicy.decide(NudgeKind.MORNING, at(7, 30), cfg, fresh))
        assertTrue(NudgePolicy.decide(NudgeKind.MORNING, at(7, 30), cfg, fresh.copy(todayPlanned = true)))
    }

    @Test fun `morning brief sends once`() =
        assertFalse(NudgePolicy.decide(NudgeKind.MORNING, at(7, 40), cfg, fresh.copy(todayPlanned = true, morningSent = true)))

    // ---- scheduling ----

    @Test fun `next alarm walks through the day`() {
        assertEquals(NudgeKind.MORNING, NudgePolicy.nextAlarm(at(3), cfg)!!.kind)
        assertEquals(at(7, 30), NudgePolicy.nextAlarm(at(3), cfg)!!.at)
        assertEquals(at(20), NudgePolicy.nextAlarm(at(12), cfg)!!.at)
        assertEquals(NudgeKind.FOLLOW_UP, NudgePolicy.nextAlarm(at(20), cfg)!!.kind)
        assertEquals(at(7, 30, day = 9), NudgePolicy.nextAlarm(at(21, 30), cfg)!!.at)
    }

    @Test fun `follow up slot is skipped when disabled`() =
        assertEquals(at(7, 30, day = 9), NudgePolicy.nextAlarm(at(20), cfg.copy(followUpEnabled = false))!!.at)

    @Test fun `slots inside quiet hours are never scheduled`() {
        val late = cfg.copy(followUpMinutes = 22 * 60 + 15)
        assertEquals(at(7, 30, day = 9), NudgePolicy.nextAlarm(at(20), late)!!.at)
    }

    @Test fun `window shrinks before quiet hours`() {
        assertEquals(Duration.ofMinutes(10), NudgePolicy.windowLength(at(20), cfg))
        assertEquals(Duration.ofMinutes(4), NudgePolicy.windowLength(at(21, 55), cfg)) // last delivery 21:59, never 22:00
    }

    @Test fun `evening belongs to the next logical day even after midnight`() {
        assertEquals(LocalDate.of(2026, 11, 9), NudgePolicy.eveningPlanDate(at(21), cfg))
        assertEquals(LocalDate.of(2026, 11, 9), NudgePolicy.eveningPlanDate(at(0, 30, day = 9), cfg))
    }
}
