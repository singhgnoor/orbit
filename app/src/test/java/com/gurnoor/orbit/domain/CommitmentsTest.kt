package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.CommitmentStatus.ACTIVE
import com.gurnoor.orbit.domain.CommitmentStatus.DECLINED
import com.gurnoor.orbit.domain.CommitmentStatus.FINISHED
import com.gurnoor.orbit.domain.CommitmentStatus.PAUSED
import com.gurnoor.orbit.domain.CommitmentStatus.SLEEPING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class CommitmentsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today: LocalDate = LocalDate.of(2026, 12, 22) // a Tuesday
    private val monday: LocalDate = LocalDate.of(2026, 12, 21)

    // ---------- CommitmentLoad ----------

    @Test fun onlyActiveOnesAreCarried() {
        val items = listOf(5f to ACTIVE, 3.5f to ACTIVE, 6f to PAUSED, 4f to FINISHED, 8f to DECLINED, 2f to SLEEPING)
        assertEquals(8.5f, CommitmentLoad.carrying(items.map { (h, s) -> CommitmentLoad.Item(h, s) }), 0f)
        assertEquals(0f, CommitmentLoad.carrying(emptyList()), 0f)
    }

    private fun ev(d: LocalDate, from: String, to: String, title: String = "CS101") =
        CommitmentLoad.Event(title, LocalDateTime.parse("${d}T$from").atZone(zone), LocalDateTime.parse("${d}T$to").atZone(zone))
    private fun day(d: LocalDate, vararg e: CommitmentLoad.Event, blocks: List<EverydayBlock> = emptyList(), o: List<EverydayOverride> = emptyList()) =
        CommitmentLoad.Day(d, e.toList(), blocks, o)

    @Test fun theWeekIsSevenWholeDaysFromTomorrow() {
        assertEquals((1L..7L).map { today.plusDays(it) }, CommitmentLoad.days(today))
    }

    @Test fun anEmptyDayIsThirteenHours() = assertEquals(13 * 60L, CommitmentLoad.freeMinutes(day(today), zone))

    @Test fun overlapsCountOnceAndEventsAreClippedToTheWindow() {
        val d = day(today, ev(today, "07:00", "10:00"), ev(today, "09:30", "11:00", "Dentist"), ev(today, "21:00", "23:30"))
        // 09–11 and 21–22 are taken.
        assertEquals(10 * 60L, CommitmentLoad.freeMinutes(d, zone))
    }

    @Test fun shortScrapsBetweenClassesAreNotRoom() {
        val d = day(today, ev(today, "09:00", "10:00"), ev(today, "10:20", "12:00"))
        assertEquals(10 * 60L, CommitmentLoad.freeMinutes(d, zone))
    }

    private val lunch = EverydayBlock(1, "Lunch", 60, 12 * 60, 14 * 60, 0b1111111)

    @Test fun everydayBlocksArePlacedAroundEventsAndCount() {
        assertEquals(12 * 60L, CommitmentLoad.freeMinutes(day(today, blocks = listOf(lunch)), zone))
        // A class at 12–13 pushes lunch to 13–14.
        assertEquals(11 * 60L, CommitmentLoad.freeMinutes(day(today, ev(today, "12:00", "13:00"), blocks = listOf(lunch)), zone))
        // Skipped for the day, switched off, or on another weekday: the time is free.
        assertEquals(13 * 60L, CommitmentLoad.freeMinutes(day(today, blocks = listOf(lunch), o = listOf(EverydayOverride(1, skipped = true))), zone))
        assertEquals(13 * 60L, CommitmentLoad.freeMinutes(day(today, blocks = listOf(lunch.copy(enabled = false))), zone))
        assertEquals(13 * 60L, CommitmentLoad.freeMinutes(day(today, blocks = listOf(lunch.copy(daysMask = 0b0000001))), zone))
        // An event with the same name stands in for it and counts once.
        assertEquals(12 * 60L, CommitmentLoad.freeMinutes(day(today, ev(today, "12:30", "13:30", "lunch"), blocks = listOf(lunch)), zone))
    }

    @Test fun aFixtureWeekAddsUpAndRoundsOnce() {
        val week = CommitmentLoad.days(today).map { d ->
            if (d.dayOfWeek.value <= 5) day(d, ev(d, "09:00", "17:10"), blocks = listOf(lunch.copy(windowStart = 19 * 60, windowEnd = 21 * 60)))
            else day(d, blocks = listOf(lunch))
        }
        // 5 weekdays × (4 h 50 − 1 h) + 2 days × 12 h = 43 h 10 m.
        assertEquals(43, CommitmentLoad.freeHours(week, zone))
    }

    @Test fun moreThanTheWeekHasIsPlainArithmeticAndNeedsACalendar() {
        assertFalse(CommitmentLoad.moreThanTheWeekHas(14f, 8f, 22))
        assertTrue(CommitmentLoad.moreThanTheWeekHas(14f, 8.5f, 22))
        assertFalse(CommitmentLoad.moreThanTheWeekHas(14f, 40f, null))
        assertFalse(CommitmentLoad.moreThanTheWeekHas(30f, 0f, 22))
    }

    @Test fun hoursStepInHalvesAndStayInRange() {
        assertEquals(5.5f, WeeklyHours.more(5f), 0f)
        assertEquals(0.5f, WeeklyHours.less(0.5f), 0f)
        assertEquals(40f, WeeklyHours.more(40f), 0f)
    }

    // ---------- CommitmentHours ----------

    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant()
    private fun block(id: Long, from: String, to: String) = CommitmentHours.Block(id, at(from), at(to))
    private val from = at("2026-12-01T04:00")
    private val to = at("2026-12-29T04:00")

    @Test fun placedBlocksAddUpPerCommitment() {
        val m = CommitmentHours.minutes(listOf(block(1, "2026-12-02T10:00", "2026-12-02T11:30"), block(1, "2026-12-03T10:00", "2026-12-03T10:30"), block(2, "2026-12-02T10:00", "2026-12-02T11:00")), from, to)
        assertEquals(mapOf(1L to 120L, 2L to 60L), m)
        assertEquals(emptyMap<Long, Long>(), CommitmentHours.minutes(emptyList(), from, to))
    }

    @Test fun aBlockAcrossTheFourOClockBoundaryIsSplitByThePeriod() {
        val late = block(1, "2026-12-29T03:00", "2026-12-29T05:00")
        assertEquals(60L, CommitmentHours.minutes(listOf(late), from, to)[1])
        assertEquals(60L, CommitmentHours.minutes(listOf(late), to, at("2027-01-26T04:00"))[1])
    }

    @Test fun quickTasksSharingOneBlockCountItOnce() {
        val q = block(1, "2026-12-02T18:00", "2026-12-02T18:30")
        assertEquals(30L, CommitmentHours.minutes(listOf(q, q, q), from, to)[1])
    }

    @Test fun aTaskMovedToAnotherCommitmentTakesItsTimeAlong() {
        val b = block(1, "2026-12-02T10:00", "2026-12-02T11:00")
        assertEquals(mapOf(1L to 60L), CommitmentHours.minutes(listOf(b), from, to))
        assertEquals(mapOf(2L to 60L), CommitmentHours.minutes(listOf(b.copy(commitmentId = 2)), from, to))
    }

    // ---------- Still worth it? ----------

    private fun item(id: Long, start: LocalDate, end: LocalDate? = null, reviewed: LocalDate? = null, s: CommitmentStatus = ACTIVE) =
        CommitmentReview.Item(id, s, start, end, reviewed)
    private fun card(vararg i: CommitmentReview.Item, on: LocalDate = today) = CommitmentReview.card(i.toList(), on, on.minusDays(on.dayOfWeek.value - 1L))

    @Test fun asksAfterFourWeeksNotBefore() {
        assertNull(card(item(1, today.minusDays(27))))
        assertEquals(CommitmentReview.Card(1, CommitmentReview.Kind.STILL_WORTH_IT), card(item(1, today.minusDays(28))))
        assertNull(card(item(1, today.minusDays(100), reviewed = today.minusDays(27))))
        assertEquals(1L, card(item(1, today.minusDays(100), reviewed = today.minusDays(28)))?.id)
    }

    @Test fun oldestFirstAndOnlyOneAnswerAWeek() {
        val a = item(1, today.minusDays(30)); val b = item(2, today.minusDays(50))
        assertEquals(2L, card(a, b)?.id)
        // Answered on Monday: nothing else until next week, even when the answer was Finish.
        assertNull(card(a, b.copy(lastReviewedOn = monday)))
        assertNull(card(a, b.copy(lastReviewedOn = monday, status = FINISHED)))
        assertEquals(1L, card(a, b.copy(lastReviewedOn = monday), on = monday.plusWeeks(1))?.id)
    }

    @Test fun ignoringItJustWaits() = assertEquals(1L, card(item(1, today.minusDays(28)), on = today.plusWeeks(3))?.id)

    @Test fun onlyActiveOnesAsk() = listOf(PAUSED, FINISHED, DECLINED, SLEEPING).forEach { assertNull(card(item(1, today.minusDays(90), s = it))) }

    @Test fun aPassedEndDateAsksToFinishInstead() {
        assertNull(card(item(1, today.minusDays(10), end = today)))
        assertEquals(CommitmentReview.Kind.END_PASSED, card(item(1, today.minusDays(10), end = today.minusDays(1)))?.kind)
        assertEquals(CommitmentReview.Kind.END_PASSED, card(item(1, today.minusDays(90), end = today.minusDays(1)))?.kind)
    }

    // ---------- Sleep on it ----------

    @Test fun sleepingOnesComeBackAfterANightOneAtATime() {
        val a = SleepOnIt.Item(1, today); val b = SleepOnIt.Item(2, today.minusDays(1)); val c = SleepOnIt.Item(3, today.minusDays(4))
        assertNull(SleepOnIt.tonight(listOf(a), today, null))
        assertEquals(c, SleepOnIt.tonight(listOf(a, b, c), today, null))
        assertNull(SleepOnIt.tonight(listOf(a, b, c), today, today))
        assertEquals(c, SleepOnIt.tonight(listOf(a, b, c), today.plusDays(1), today))
    }

    @Test fun gaveWayReadsLikeAList() {
        assertEquals("Robotics club; Sleep", GaveWay.encode(listOf("Robotics club", "Sleep", "Sleep")))
        assertEquals(listOf("Robotics club", "Sleep"), GaveWay.decode("Robotics club; Sleep"))
        assertNull(GaveWay.encode(emptyList()))
        assertEquals(emptyList<String>(), GaveWay.decode(null))
    }
}
