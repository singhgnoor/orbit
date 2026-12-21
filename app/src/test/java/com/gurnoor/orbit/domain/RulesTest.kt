package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlanSizingTest {
    @Test fun `light gets one slot`() = assertEquals(PlanSizing.Size(1, 0), PlanSizing.sizeFor(Energy.LIGHT))
    @Test fun `steady gets two plus one optional`() = assertEquals(PlanSizing.Size(2, 1), PlanSizing.sizeFor(Energy.STEADY))
    @Test fun `full gets three`() = assertEquals(PlanSizing.Size(3, 0), PlanSizing.sizeFor(Energy.FULL))

    @Test fun `only the third steady slot is optional`() {
        assertFalse(PlanSizing.isOptional(Energy.STEADY, 1))
        assertTrue(PlanSizing.isOptional(Energy.STEADY, 2))
        assertFalse(PlanSizing.isOptional(Energy.FULL, 2))
    }
}

class XpRulesTest {
    @Test fun `thresholds match the mockup`() {
        assertEquals(1500, XpRules.threshold(8))
        assertEquals(7, XpRules.level(1240))
        assertEquals(8, XpRules.level(1500))
    }

    @Test fun `new users start at level 1`() {
        assertEquals(1, XpRules.level(0))
        assertEquals(1, XpRules.level(74))
        assertEquals(2, XpRules.level(75))
    }

    @Test fun `level never decreases as xp grows`() {
        var last = 1
        for (xp in 0..20_000 step 7) {
            val l = XpRules.level(xp)
            assertTrue(l >= last)
            last = l
        }
    }

    @Test fun `hero bar is xp over next threshold`() {
        val p = XpRules.progress(1240)
        assertEquals(8, p.nextLevel)
        assertEquals(1500, p.nextThreshold)
        assertEquals(1240f / 1500f, p.fraction, 0.001f)
    }

    @Test fun `awards`() {
        // Orbit 3 §4.4: XP follows size, not slot.
        assertEquals(10, XpRules.taskAward(TaskSize.QUICK))
        assertEquals(20, XpRules.taskAward(TaskSize.MEDIUM))
        assertEquals(40, XpRules.taskAward(TaskSize.DEEP))
    }

    @Test fun `spendable never goes negative`() {
        assertEquals(0, XpRules.spendable(100, 300))
        assertEquals(700, XpRules.spendable(1240, 540))
    }
}

class DropPickerTest {
    private val start = LocalDate.of(2026, 1, 1)

    @Test fun `same date gives the same drop`() {
        val d = LocalDate.of(2026, 11, 8)
        assertEquals(DropPicker.pick(d, listOf(1, 2), emptyList()), DropPicker.pick(d, listOf(1, 2), emptyList()))
    }

    @Test fun `xp drops stay within 20 to 60`() {
        repeat(400) { i ->
            val drop = DropPicker.pick(start.plusDays(i.toLong()), emptyList(), emptyList())
            if (drop.kind == DropKind.XP) assertTrue(drop.xp in 20..60)
        }
    }

    @Test fun `without notes or treats there is only xp or a moment`() {
        repeat(400) { i ->
            val k = DropPicker.pick(start.plusDays(i.toLong()), emptyList(), emptyList()).kind
            assertTrue(k == DropKind.XP || k == DropKind.MOMENT)
        }
    }

    @Test fun `notes newer than a week are never chosen`() {
        repeat(400) { i ->
            val d = start.plusDays(i.toLong())
            val drop = DropPicker.pick(d, emptyList(), listOf(DropPicker.PastNote("fresh", d.minusDays(2))))
            assertNotEquals(DropKind.PAST_NOTE, drop.kind)
        }
    }

    @Test fun `distribution is roughly as specified`() {
        val notes = listOf(DropPicker.PastNote("old", start.minusDays(30)))
        val counts = (0 until 4000).map { DropPicker.pick(start.plusDays(it.toLong()), listOf(1L), notes).kind }
            .groupingBy { it }.eachCount()
        assertTrue((counts[DropKind.XP] ?: 0) in 1700..2300)
        assertTrue((counts[DropKind.MOMENT] ?: 0) in 250..550)
    }

    @Test fun `discount is a quarter off`() = assertEquals(375, DropPicker.discounted(500))
}
