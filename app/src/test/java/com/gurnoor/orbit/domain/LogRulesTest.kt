package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class CodeforcesCounterTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 11, 8)
    private fun epoch(d: LocalDateTime) = d.atZone(zone).toEpochSecond()

    private fun sub(contest: Int, index: String, verdict: String, at: LocalDateTime) =
        """{"id":1,"contestId":$contest,"creationTimeSeconds":${epoch(at)},"problem":{"contestId":$contest,"index":"$index","name":"x"},"verdict":"$verdict"}"""

    private val fixture = """{"status":"OK","result":[
        ${sub(2050, "A", "OK", day.atTime(10, 0))},
        ${sub(2050, "A", "OK", day.atTime(10, 5))},
        ${sub(2050, "B", "WRONG_ANSWER", day.atTime(11, 0))},
        ${sub(2050, "B", "OK", day.atTime(11, 30))},
        ${sub(2050, "C", "OK", day.plusDays(1).atTime(3, 59))},
        ${sub(2050, "D", "OK", day.plusDays(1).atTime(4, 1))},
        ${sub(2049, "E", "OK", day.atTime(3, 59))},
        ${sub(2048, "F", "OK", day.minusDays(1).atTime(20, 0))}
    ]}"""

    @Test fun `counts distinct accepted problems inside the day`() =
        assertEquals(3, CodeforcesCounter.count(fixture, day, DayClock(), zone))

    @Test fun `04_01 belongs to the next day`() =
        assertEquals(1, CodeforcesCounter.count(fixture, day.plusDays(1), DayClock(), zone))

    @Test fun `bad status or junk fails quietly`() {
        assertNull(CodeforcesCounter.count("""{"status":"FAILED","comment":"handle"}""", day, DayClock(), zone))
        assertNull(CodeforcesCounter.count("not json", day, DayClock(), zone))
    }
}

class AnchorStatusTest {
    private val d0 = AnchorStatus.Day(target = 1)

    @Test fun `auto never unchecks manual`() {
        val manual = AnchorStatus.toggle(d0)
        assertTrue(manual.done)
        val withAuto = AnchorStatus.applyAuto(manual, 0)
        assertTrue(withAuto.done)
        assertEquals(1, withAuto.effective)
    }

    @Test fun `auto only rises`() {
        val d = AnchorStatus.applyAuto(AnchorStatus.applyAuto(AnchorStatus.Day(3), 3), 1)
        assertEquals(3, d.auto)
        assertTrue(d.done)
    }

    @Test fun `tapping an auto done tile changes nothing`() {
        val d = AnchorStatus.applyAuto(d0, 1)
        assertTrue(AnchorStatus.toggle(d).done)
    }

    @Test fun `undo override survives a later auto`() {
        val auto = AnchorStatus.applyAuto(AnchorStatus.Day(3), 3)
        val undone = AnchorStatus.undo(auto)
        assertFalse(undone.done)
        assertFalse(AnchorStatus.applyAuto(undone, 3).done)
        // Tapping afterwards still works.
        assertTrue(AnchorStatus.toggle(undone).done)
    }

    @Test fun `partial counts are not done`() {
        val d = AnchorStatus.step(AnchorStatus.Day(3), 2)
        assertFalse(d.done)
        assertEquals(2, d.effective)
    }

    @Test fun `xp awarded once per anchor per day, undo removes it`() {
        val ledger = mutableSetOf<String>()
        var total = 0
        val key = XpRules.habitKey(7, LocalDate.of(2026, 11, 8))
        fun apply(before: AnchorStatus.Day, after: AnchorStatus.Day, undo: Boolean = false): AnchorStatus.Day {
            when (AnchorStatus.xp(before, after, undo)) {
                AnchorStatus.Xp.AWARD -> if (ledger.add(key)) total += XpRules.HABIT_CHECK_IN
                AnchorStatus.Xp.REVOKE -> if (ledger.remove(key)) total -= XpRules.HABIT_CHECK_IN
                AnchorStatus.Xp.NONE -> Unit
            }
            return after
        }
        var d = d0
        d = apply(d, AnchorStatus.toggle(d))   // on: +15
        d = apply(d, AnchorStatus.toggle(d))   // off: keeps it
        d = apply(d, AnchorStatus.toggle(d))   // on again: key exists
        assertEquals(15, total)
        d = apply(d, AnchorStatus.applyAuto(d, 1))
        d = apply(d, AnchorStatus.undo(d), undo = true)
        assertEquals(0, total)
        apply(d, AnchorStatus.applyAuto(d, 1))
        assertEquals(0, total)
    }

    @Test fun `done days count a habit day once and skip partials`() {
        val day = LocalDate.of(2026, 11, 8)
        val rows = listOf(
            AnchorStatus.Row(1, day, CheckSource.MANUAL, 1, false),
            AnchorStatus.Row(1, day, CheckSource.AUTO, 1, false),
            AnchorStatus.Row(2, day, CheckSource.AUTO, 2, false),
            AnchorStatus.Row(3, day, CheckSource.AUTO, 1, false),
            AnchorStatus.Row(3, day, CheckSource.MANUAL, 0, true),
        )
        assertEquals(setOf(1L to day), AnchorStatus.doneDays(rows, mapOf(1L to 1, 2L to 3, 3L to 1)))
    }
}

class LogModeTest {
    private fun m(h: Int, min: Int, confirmed: Boolean = false) = LogModes.mode(LocalTime.of(h, min), confirmed)

    @Test fun boundaries() {
        assertEquals(LogMode.MORNING, m(11, 59))
        assertEquals(LogMode.DAY, m(12, 0))
        assertEquals(LogMode.DAY, m(16, 59))
        assertEquals(LogMode.EVENING, m(17, 0))
    }

    @Test fun `confirmed sleep skips morning`() = assertEquals(LogMode.DAY, m(9, 0, confirmed = true))

    @Test fun `after midnight is still last evening`() {
        assertEquals(LogMode.EVENING, m(1, 30))
        assertEquals(LogMode.MORNING, m(4, 0))
    }
}

class SealRulesTest {
    private val day = LocalDate.of(2026, 11, 8)

    @Test fun `sealing is idempotent and shares one xp key with the reflection`() {
        val first = SealRules.seal(null, day.atTime(22, 0))
        assertEquals(first, SealRules.seal(first, day.atTime(22, 1)))
        val ledger = mutableSetOf<String>()
        var xp = 0
        fun award(key: String) { if (ledger.add(key)) xp += XpRules.REFLECTION }
        award(XpRules.reflectionKey(day))   // mood from 09
        award(SealRules.xpKey(day))         // seal in L1
        award(SealRules.xpKey(day))         // double tap
        assertEquals(10, xp)
    }

    @Test fun `unseal allowed until 04_00`() {
        assertTrue(SealRules.canUnseal(day, day.plusDays(1).atTime(3, 59), DayClock()))
        assertFalse(SealRules.canUnseal(day, day.plusDays(1).atTime(4, 0), DayClock()))
    }

    @Test fun `feelings map to moods`() {
        assertEquals(Mood.DRAINED, Mood.fromFeeling(Feeling.HEAVY))
        assertEquals(Mood.OKAY, Mood.fromFeeling(Feeling.OKAY))
        assertEquals(Mood.HAPPY, Mood.fromFeeling(Feeling.GOOD))
    }

    @Test fun `constellations only add`() {
        assertEquals(0, SkyRules.constellations(6))
        assertEquals(1, SkyRules.constellations(7))
        assertEquals(1, SkyRules.toNext(13))
    }
}
