package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.DecisionOutcome.AS_EXPECTED
import com.gurnoor.orbit.domain.DecisionOutcome.DIFFERENTLY
import com.gurnoor.orbit.domain.DecisionOutcome.PARTLY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DecisionsTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 22)
    private val made: Instant = Instant.parse("2026-12-20T10:00:00Z")

    // ---------- Lock ----------

    @Test fun openAt2359LockedAt2400() {
        assertTrue(DecisionLock.editable(made, null, made.plusSeconds(23 * 3600 + 59 * 60)))
        assertTrue(DecisionLock.editable(made, null, made.plusSeconds(24 * 3600 - 1)))
        assertFalse(DecisionLock.editable(made, null, made.plusSeconds(24 * 3600)))
    }

    @Test fun onceStampedItStaysLockedEvenIfTheClockGoesBack() =
        assertFalse(DecisionLock.editable(made, DecisionLock.locksAt(made), made.plusSeconds(60)))

    // ---------- Queue ----------

    private fun d(id: Long, on: LocalDate, at: Instant = made) = ReviewQueue.Item(id, on, at)

    @Test fun oneAnEveningOldestFirst() {
        val a = d(1, today); val b = d(2, today.minusDays(3)); val c = d(3, today.plusDays(1))
        assertEquals(b, ReviewQueue.tonight(listOf(a, b, c), today, null))
        // Answered b: nothing more tonight, a comes tomorrow.
        assertNull(ReviewQueue.tonight(listOf(a, c), today, today))
        assertEquals(a, ReviewQueue.tonight(listOf(a, c), today.plusDays(1), today))
        assertNull(ReviewQueue.tonight(listOf(c), today, null))
    }

    @Test fun twoDueOnTheSameDayGoInTheOrderTheyWereMade() {
        val first = d(9, today, made); val second = d(4, today, made.plusSeconds(60))
        assertEquals(first, ReviewQueue.tonight(listOf(second, first), today, null))
    }

    @Test fun notTonightMovesItToTomorrow() {
        val a = d(1, today); val b = d(2, today)
        assertNull(ReviewQueue.tonight(listOf(a, b), today, handledOn = today))
        assertEquals(a, ReviewQueue.tonight(listOf(a, b), today.plusDays(1), handledOn = today))
    }

    @Test fun neverInShortNight() = assertNull(ReviewQueue.tonight(listOf(d(1, today)), today, null, shortNight = true))

    // ---------- Calibration ----------

    private fun many(n: Int, conf: Int, o: DecisionOutcome) = List(n) { Calibration.Item(conf, o) }

    @Test fun nothingBelowTen() {
        assertEquals(Calibration.Result.NotYet(10), Calibration.of(emptyList()))
        assertEquals(Calibration.Result.NotYet(1), Calibration.of(many(9, 75, AS_EXPECTED)))
        assertEquals(Calibration.Result.Ready(listOf(Calibration.Band(75, 10, 10))), Calibration.of(many(10, 75, AS_EXPECTED)))
    }

    @Test fun partlyIsHalf() {
        // 4 + 2 × 0.5 of 8 = 62.5% → about 6 in 10.
        val xs = many(4, 75, AS_EXPECTED) + many(2, 75, PARTLY) + many(2, 75, DIFFERENTLY) + many(2, 50, AS_EXPECTED)
        assertEquals(Calibration.Result.Ready(listOf(Calibration.Band(75, 6, 8))), Calibration.of(xs))
    }

    @Test fun aBandNeedsThree() {
        val xs = many(2, 60, AS_EXPECTED) + many(3, 95, DIFFERENTLY) + many(5, 80, AS_EXPECTED)
        assertEquals(listOf(Calibration.Band(80, 10, 5), Calibration.Band(95, 0, 3)), (Calibration.of(xs) as Calibration.Result.Ready).bands)
    }

    @Test fun everyStepFallsInOneBandAndFeltIsRoundedToFive() {
        for (c in 50..95 step 5) assertEquals(1, (Calibration.of(many(10, c, PARTLY)) as Calibration.Result.Ready).bands.size)
        val mixed = many(5, 70, AS_EXPECTED) + many(5, 80, AS_EXPECTED)
        assertEquals(75, (Calibration.of(mixed) as Calibration.Result.Ready).bands.single().felt)
    }

    // ---------- The rest ----------

    @Test fun reviewDates() {
        assertEquals(LocalDate.of(2027, 1, 5), ReviewIn.TWO_WEEKS.from(today))
        assertEquals(LocalDate.of(2027, 1, 22), ReviewIn.ONE_MONTH.from(today))
        assertEquals(LocalDate.of(2027, 3, 22), ReviewIn.THREE_MONTHS.from(today))
        assertEquals(LocalDate.of(2027, 2, 28), ReviewIn.ONE_MONTH.from(LocalDate.of(2027, 1, 31)))
    }

    @Test fun howSureStaysOnItsSteps() {
        assertEquals(50, HowSure.snap(12)); assertEquals(95, HowSure.snap(100)); assertEquals(75, HowSure.snap(74))
    }

    @Test fun lookingBackGivesTenUnderItsOwnKey() {
        assertEquals(10, XpRules.DECISION_REVIEW)
        assertEquals("decision:7", XpRules.decisionKey(7))
    }
}
