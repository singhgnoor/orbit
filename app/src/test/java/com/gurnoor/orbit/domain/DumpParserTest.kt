package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class DumpParserTest {
    private val clock = DayClock()
    /** Mon 9 Nov 2026, 07:42 (the seed "now"). */
    private val now = LocalDateTime.of(2026, 11, 9, 7, 42)
    private val mon = LocalDate.of(2026, 11, 9)
    private val tue = mon.plusDays(1)

    private fun p(text: String, at: LocalDateTime = now, block: Int = 60) = DumpParser.parse(text, at, clock, block)

    /** text → (kind, date, start "HH:MM" or null, duration, allDay, colorKind, title or null to skip). */
    private data class Case(
        val text: String,
        val kind: EventKind,
        val date: LocalDate,
        val start: String?,
        val duration: Int?,
        val allDay: Boolean = false,
        val color: ColorKind? = null,
        val title: String? = null,
    )

    private val table = listOf(
        // Every example on the spec board.
        Case("CS203 quiz tomorrow at 10", EventKind.MARKER, tue, "10:00", 60, color = ColorKind.EXAM, title = "CS203 quiz"),
        Case("deep work 90 min today at 2", EventKind.BLOCK, mon, "14:00", 90, color = ColorKind.FOCUS, title = "Deep work"),
        Case("call home sunday 9pm", EventKind.BLOCK, LocalDate.of(2026, 11, 15), "21:00", 60, color = ColorKind.PERSONAL, title = "Call home"),
        Case("submit CS203 report by Friday", EventKind.DEADLINE, LocalDate.of(2026, 11, 13), null, null, color = ColorKind.DEADLINE, title = "Submit CS203 report"),
        Case("codeforces round tue 8:05pm", EventKind.MARKER, tue, "20:05", 60, color = ColorKind.CONTEST, title = "Codeforces round"),
        Case("midsem on 14 nov", EventKind.MARKER, LocalDate.of(2026, 11, 14), null, null, allDay = true, color = ColorKind.EXAM, title = "Midsem"),
        Case("gym tonight", EventKind.BLOCK, mon, "21:00", 60, color = ColorKind.PERSONAL, title = "Gym"),
        Case("2-4 lab", EventKind.MARKER, mon, "14:00", 120, color = ColorKind.CLASS, title = "Lab"),
        // Days.
        Case("study tmrw at 9", EventKind.BLOCK, tue, "09:00", 60, color = ColorKind.FOCUS, title = "Study"),
        Case("meet riya day after tomorrow at 5", EventKind.BLOCK, mon.plusDays(2), "17:00", 60, color = ColorKind.PEOPLE, title = "Meet riya"),
        Case("viva this fri at 11", EventKind.MARKER, LocalDate.of(2026, 11, 13), "11:00", 60, color = ColorKind.EXAM, title = "Viva"),
        Case("exam next wed", EventKind.MARKER, LocalDate.of(2026, 11, 18), null, null, allDay = true, title = "Exam"),
        Case("presentation 14/11 at 3", EventKind.MARKER, LocalDate.of(2026, 11, 14), "15:00", 60, color = ColorKind.PERSONAL, title = "Presentation"),
        Case("interview nov 20 at 10:30", EventKind.MARKER, LocalDate.of(2026, 11, 20), "10:30", 60, title = "Interview"),
        Case("endsem 5 jan", EventKind.MARKER, LocalDate.of(2027, 1, 5), null, null, allDay = true, title = "Endsem"),
        Case("lecture on monday at 10", EventKind.MARKER, mon, "10:00", 60, color = ColorKind.CLASS, title = "Lecture"),
        // Times.
        Case("dentist at 2:30", EventKind.BLOCK, mon, "14:30", 60, title = "Dentist"),
        Case("standup 14:00", EventKind.BLOCK, mon, "14:00", 60, title = "Standup"),
        Case("flight at 1430 tomorrow", EventKind.BLOCK, tue, "14:30", 60, title = "Flight"),
        Case("practice tomorrow morning", EventKind.BLOCK, tue, "09:00", 60, title = "Practice"),
        Case("work on essay tomorrow afternoon", EventKind.BLOCK, tue, "14:00", 60, title = "Work on essay"),
        Case("walk tomorrow evening", EventKind.BLOCK, tue, "18:00", 60, title = "Walk"),
        Case("lunch with dad tomorrow noon", EventKind.BLOCK, tue, "12:00", 60, title = "Lunch with dad"),
        Case("tonight at 11 read", EventKind.BLOCK, mon, "23:00", 60, title = "Read"),
        Case("run tomorrow at 7am", EventKind.BLOCK, tue, "07:00", 60, title = "Run"),
        Case("call at 07:30 tomorrow", EventKind.BLOCK, tue, "07:30", 60),
        Case("yoga tomorrow morning at 7", EventKind.BLOCK, tue, "07:00", 60, title = "Yoga"),
        // Ranges.
        Case("study 2 to 4pm tomorrow", EventKind.BLOCK, tue, "14:00", 120, title = "Study"),
        Case("meeting from 14:00 to 15:30 tomorrow", EventKind.BLOCK, tue, "14:00", 90, title = "Meeting"),
        Case("class 11-1 tomorrow", EventKind.MARKER, tue, "11:00", 120, title = "Class"),
        // Durations.
        Case("focus 1.5h tomorrow at 10", EventKind.BLOCK, tue, "10:00", 90, color = ColorKind.FOCUS, title = "Focus"),
        Case("gym for an hour tomorrow at 6", EventKind.BLOCK, tue, "18:00", 60, title = "Gym"),
        Case("call mom half an hour tomorrow at 8", EventKind.BLOCK, tue, "08:00", 30, color = ColorKind.PEOPLE, title = "Call mom"),
        Case("deep work 2 hours tomorrow at 9", EventKind.BLOCK, tue, "09:00", 120, title = "Deep work"),
        Case("practice 90m tomorrow at 4", EventKind.BLOCK, tue, "16:00", 90, title = "Practice"),
        // Default block length is a setting.
        Case("deep work tomorrow at 9", EventKind.BLOCK, tue, "09:00", 45, title = "Deep work"),
        // Deadlines.
        Case("assignment due tue", EventKind.DEADLINE, tue, null, null, title = "Assignment due"),
        Case("submit lab record before thursday", EventKind.DEADLINE, LocalDate.of(2026, 11, 12), null, null),
        // Unknown kind, date only → quiet all-day marker.
        Case("email prof tomorrow", EventKind.MARKER, tue, null, null, allDay = true, color = ColorKind.PERSONAL, title = "Email prof"),
    )

    @Test fun `the table`() {
        for (c in table) {
            val block = if (c.text == "deep work tomorrow at 9") 45 else 60
            val r = p(c.text, block = block)
            assertNotNull(c.text, r)
            r!!
            assertEquals("${c.text}: kind", c.kind, r.kind)
            assertEquals("${c.text}: date", c.date, r.date)
            assertEquals("${c.text}: start", c.start?.let(LocalTime::parse), r.start)
            assertEquals("${c.text}: duration", c.duration, r.durationMin)
            assertEquals("${c.text}: allDay", c.allDay, r.allDay)
            c.color?.let { assertEquals("${c.text}: color", it, r.colorKind) }
            c.title?.let { assertEquals("${c.text}: title", it, r.title) }
        }
        assert(table.size >= 30)
    }

    @Test fun `no date or time is null`() {
        assertNull(p("buy milk"))
        assertNull(p("CS203 report draft"))
        assertNull(p("deep work 90 min"))
        assertNull(p("read 2026 roadmap"))
        assertNull(p("monthly budget"))
        assertNull(p(""))
    }

    @Test fun `today at 2 typed at 01_30 is the same DayClock day`() {
        val late = LocalDateTime.of(2026, 11, 10, 1, 30) // still Monday's logical day
        val r = p("today at 2", at = late)!!
        assertEquals(mon, r.date)
        assertEquals(LocalTime.of(14, 0), r.start)
        assertEquals("Today at 2", r.title)
    }

    @Test fun `next tue on a Tuesday is a week later`() {
        val tuesday = LocalDateTime.of(2026, 11, 10, 9, 0)
        assertEquals(tue.plusDays(7), p("quiz next tue", at = tuesday)!!.date)
        assertEquals(tue, p("quiz tue", at = tuesday)!!.date)
    }

    @Test fun `a passed time stays today`() {
        val r = p("call at 7am", at = LocalDateTime.of(2026, 11, 9, 15, 0))!!
        assertEquals(mon, r.date)
        assertEquals(LocalTime.of(7, 0), r.start)
    }

    @Test fun `tonight at 1 is after midnight on the same logical day`() {
        val r = p("finish deck tonight at 1")!!
        assertEquals(mon, r.date)
        assertEquals(LocalTime.of(1, 0), r.start)
        assertEquals(LocalDateTime.of(2026, 11, 10, 1, 0), r.startDateTime(clock))
    }

    @Test fun `word boundaries keep codes and words intact`() {
        assertNull(p("CS203 money month"))
        val r = p("CS2030 quiz tomorrow")!!
        assertEquals(true, r.allDay)
        assertEquals("CS2030 quiz", r.title)
    }

    @Test fun `deadline beats marker when it precedes the date`() {
        assertEquals(EventKind.DEADLINE, p("submit quiz answers by fri")!!.kind)
        // "before" after the date doesn't make it a deadline.
        assertEquals(EventKind.MARKER, p("quiz tomorrow at 10, study before")!!.kind)
    }

    @Test fun `confidence`() {
        assertEquals(Confidence.HIGH, p("quiz tomorrow at 10")!!.confidence)
        assertEquals(Confidence.MEDIUM, p("quiz at 10")!!.confidence)
        assertEquals(Confidence.LOW, p("email prof tomorrow")!!.confidence)
    }

    @Test fun `parsed json round trips`() {
        val r = p("deep work 90 min today at 2")!!
        assertEquals(r, ParsedDump.fromJson(r.toJson()))
        val d = p("midsem on 14 nov")!!
        assertEquals(d, ParsedDump.fromJson(d.toJson()))
        assertNull(ParsedDump.fromJson("not json"))
    }
}
