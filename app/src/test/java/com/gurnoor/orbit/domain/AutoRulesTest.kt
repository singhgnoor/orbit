package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AutoRulesTest {
    private val d = LocalDate.of(2026, 11, 8)
    private val clock = DayClock()

    @Test fun `plan counts when set inside today`() {
        assertEquals(1, AutoRules.plan(d.atTime(21, 12), d, clock))
        assertEquals(1, AutoRules.plan(d.plusDays(1).atTime(1, 0), d, clock))
        assertEquals(0, AutoRules.plan(d.atTime(3, 0), d, clock))
        assertEquals(0, AutoRules.plan(null, d, clock))
    }

    @Test fun `dump cleared needs evening, empty inbox and something dumped today`() {
        assertEquals(1, AutoRules.dumpCleared(d.atTime(18, 0), 0, 2))
        assertEquals(0, AutoRules.dumpCleared(d.atTime(16, 0), 0, 2))
        assertEquals(0, AutoRules.dumpCleared(d.atTime(18, 0), 1, 2))
        assertEquals(0, AutoRules.dumpCleared(d.atTime(18, 0), 0, 0))
    }

    @Test fun `no phone morning waits for the window then checks it`() {
        val wake = d.atTime(7, 30)
        assertNull(AutoRules.noPhoneMorning(wake, 30, emptyList(), d.atTime(7, 45)))
        assertEquals(1, AutoRules.noPhoneMorning(wake, 30, listOf(d.atTime(8, 10)), d.atTime(9, 0)))
        assertEquals(0, AutoRules.noPhoneMorning(wake, 30, listOf(d.atTime(7, 40)), d.atTime(9, 0)))
        assertNull(AutoRules.noPhoneMorning(null, 30, emptyList(), d.atTime(9, 0)))
    }

    @Test fun `screen off is judged after the day ends`() {
        val t = LocalTime.of(0, 30)
        assertNull(AutoRules.screenOff(d, t, emptyList(), d.plusDays(1).atTime(2, 0), clock))
        assertEquals(1, AutoRules.screenOff(d, t, listOf(d.plusDays(1).atTime(0, 10)), d.plusDays(1).atTime(9, 0), clock))
        assertEquals(0, AutoRules.screenOff(d, t, listOf(d.plusDays(1).atTime(1, 15)), d.plusDays(1).atTime(9, 0), clock))
    }

    @Test fun `focus block needs 90 minutes and the right title`() {
        assertEquals(1, AutoRules.focusBlock(listOf("Deep work: thesis" to 120L)))
        assertEquals(0, AutoRules.focusBlock(listOf("Focus" to 60L, "Lunch" to 120L)))
    }

    @Test fun `mood note`() {
        assertEquals(1, AutoRules.moodNote("good day"))
        assertEquals(0, AutoRules.moodNote(" "))
    }
}
