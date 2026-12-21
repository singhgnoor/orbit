package com.gurnoor.orbit.data

import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.Division
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.domain.OrbitEventKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class DayPlannerTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val tue = LocalDate.of(2026, 11, 10)
    private val dayStart = tue.atTime(4, 0).atZone(zone)
    private fun t(h: Int, m: Int = 0) = tue.atTime(h, m).atZone(zone)

    private fun ev(id: Long, title: String, h1: Int, m1: Int, h2: Int, m2: Int, ledger: OrbitEventEntity? = null) = DayEvent(
        ProviderEvent(id, 1, title, t(h1, m1).toInstant(), t(h2, m2).toInstant(), false, null, 0, null),
        t(h1, m1), t(h2, m2), ledger,
    )

    private fun ledger(eventId: Long, ref: String) = OrbitEventEntity(
        calendarEventId = eventId, calendarId = 1, title = "", start = Instant.EPOCH, end = Instant.EPOCH,
        kind = OrbitEventKind.BLOCK, source = EventSource.BIG3, sourceRef = ref, createdAt = Instant.EPOCH,
    )

    private val seeded = DayView(
        tue,
        listOf(
            ev(1, "MA101 · Lecture", 9, 0, 10, 0), ev(2, "CS101 quiz", 10, 0, 11, 0),
            ev(3, "1 · Draft project report", 11, 0, 12, 30, ledger(3, "task:7")),
            ev(4, "CS101 · Lab", 14, 0, 17, 0), ev(5, "Robotics club sync", 18, 0, 19, 0),
        ),
        emptyList(),
    )

    private fun plan(view: DayView = seeded, slots: List<Big3Slot> = emptyList(), contests: List<ContestFeed.Cached> = emptyList()) =
        DayPlanner.plan(view, dayStart, slots, contests, emptySet(), true, setOf(Division.DIV2), 60, t(20, 4).minusDays(1).toInstant(), zone, false)

    @Test fun `big 3 time comes from the ledger, so a move in Google is followed`() {
        val slots = listOf(Big3Slot(0, 7, "Draft project report"), Big3Slot(1, 8, "Reply to Sam"))
        val p = plan(slots = slots)
        assertEquals(t(11), p.big3Times[0]!!.start)
        assertEquals(t(12, 30), p.big3Suggestions[1]!!.start)
        assertNull(p.big3Suggestions[0])

        // Moved to 15:00 in Google: the reader returns it at the new time; the slot follows.
        val moved = seeded.copy(timed = seeded.timed.map { if (it.event.eventId == 3L) ev(3, "1 · Draft project report", 19, 0, 20, 30, ledger(3, "task:7")) else it })
        assertEquals(t(19), plan(view = moved, slots = slots).big3Times[0]!!.start)
    }

    @Test fun `contest suggestions only for this day and not yet added`() {
        val c = ContestFeed.Contest(2100, "Codeforces Round (Div. 2)", t(20, 5).toInstant(), 8100, setOf(Division.DIV2))
        val p = plan(contests = listOf(ContestFeed.Cached(c, null)))
        assertEquals(listOf(2100L), p.contests.map { it.id })
        val other = c.copy(id = 2101, startAt = t(20, 5).plusDays(1).toInstant())
        assertTrue(plan(contests = listOf(ContestFeed.Cached(other, null))).contests.isEmpty())
    }

    @Test fun `caption gaps skip the open ends and respect the minimum`() {
        val occupied = seeded.timed.map { Interval(it.start, it.end) }
        val plan = DayPlanner.captionGaps(occupied, dayStart, LocalTime.of(8, 0), LocalTime.of(23, 0), null, skipLeading = true)
        assertEquals(listOf(t(12, 30) to t(14), t(17) to t(18)), plan.map { it.start to it.end })
        val today = DayPlanner.captionGaps(occupied, dayStart, LocalTime.of(7, 0), LocalTime.of(23, 0), t(7, 42), skipLeading = false, minMinutes = 90)
        // 07:42–09:00 is 78 min, under the 90-min Today threshold.
        assertEquals(listOf(t(12, 30) to t(14)), today.map { it.start to it.end })
    }

    @Test fun `calm minutes`() {
        assertEquals(135L, DayPlanner.calmMinutes(137))
        assertEquals(60L, DayPlanner.calmMinutes(65))
    }
}
