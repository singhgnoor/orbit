package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
private val TUE: LocalDate = LocalDate.of(2026, 11, 10)

private fun iv(from: String, to: String, day: LocalDate = TUE, zone: ZoneId = IST) =
    Interval(day.atTime(LocalTime.parse(from)).atZone(zone), day.atTime(LocalTime.parse(to)).atZone(zone))

private fun Interval.hm() = "${start.toLocalTime()}–${end.toLocalTime()}"

class FreeGapFinderTest {
    private val window = FreeGapFinder.window(TUE, LocalTime.of(8, 0), LocalTime.of(23, 0), IST)

    @Test fun `overlaps merge`() {
        val m = FreeGapFinder.merge(listOf(iv("10:00", "11:00"), iv("10:30", "12:00"), iv("14:00", "15:00")))
        assertEquals(listOf("10:00–12:00", "14:00–15:00"), m.map { it.hm() })
    }

    @Test fun `touching blocks merge`() {
        val m = FreeGapFinder.merge(listOf(iv("09:00", "10:00"), iv("10:00", "11:00")))
        assertEquals(listOf("09:00–11:00"), m.map { it.hm() })
    }

    @Test fun `gaps in the seeded Tuesday`() {
        val busy = listOf(
            iv("09:00", "10:00"), iv("10:00", "11:00"), iv("11:00", "12:30"), iv("14:00", "17:00"), iv("18:00", "19:00"),
        )
        val gaps = FreeGapFinder.gaps(busy, window)
        assertEquals(listOf("08:00–09:00", "12:30–14:00", "17:00–18:00", "19:00–23:00"), gaps.map { it.hm() })
    }

    @Test fun `gaps shorter than min are dropped`() {
        val gaps = FreeGapFinder.gaps(listOf(iv("08:20", "12:00")), window)
        assertEquals(listOf("12:00–23:00"), gaps.map { it.hm() })
    }

    @Test fun `empty day is one gap and wide open`() {
        assertEquals(listOf("08:00–23:00"), FreeGapFinder.gaps(emptyList(), window).map { it.hm() })
        assertEquals(FreeSummary.WideOpen, FreeGapFinder.summary(emptyList()))
    }

    @Test fun `a single event`() {
        val s = FreeGapFinder.summary(listOf(BusyItem("Quiz", iv("10:00", "11:00"))))
        assertTrue(s is FreeSummary.JustOne)
        assertEquals("Quiz", (s as FreeSummary.JustOne).title)
    }

    @Test fun `free between first and last, rounded to the half hour`() {
        val s = FreeGapFinder.summary(
            listOf(BusyItem("A", iv("09:00", "10:00")), BusyItem("B", iv("11:20", "12:00")), BusyItem("C", iv("16:00", "17:00"))),
        )
        // 10:00–11:20 (80) + 12:00–16:00 (240) = 320 → 330 (5 h 30 m)
        assertEquals(FreeSummary.Between(330), s)
    }

    @Test fun `all-day events never reach the finder, so they block nothing`() {
        // The reader keeps all-day rows out of the busy list; an empty busy list stays wide open.
        assertEquals(1, FreeGapFinder.gaps(emptyList(), window).size)
    }

    @Test fun `DST spring-forward day keeps real durations`() {
        val ny = ZoneId.of("America/New_York")
        val day = LocalDate.of(2026, 3, 8) // 02:00 → 03:00
        val w = FreeGapFinder.window(day, LocalTime.of(0, 0), LocalTime.of(6, 0), ny)
        assertEquals(5 * 60L, w.minutes) // six wall-clock hours, five real ones
        val gaps = FreeGapFinder.gaps(listOf(iv("01:00", "04:00", day, ny)), w)
        assertEquals(listOf(60L, 120L), gaps.map { it.minutes })
    }

    @Test fun `DST fall-back day`() {
        val ny = ZoneId.of("America/New_York")
        val day = LocalDate.of(2026, 11, 1) // 02:00 → 01:00
        val w = FreeGapFinder.window(day, LocalTime.of(0, 0), LocalTime.of(6, 0), ny)
        assertEquals(7 * 60L, w.minutes)
        assertEquals(1, FreeGapFinder.gaps(emptyList(), w).size)
    }
}

class SlotSuggesterTest {
    private val seededBusy = listOf(iv("09:00", "10:00"), iv("10:00", "11:00"), iv("11:00", "12:30"), iv("14:00", "17:00"), iv("18:00", "19:00"))

    @Test fun `first fit in slot order without overlap`() {
        val s = SlotSuggester.suggest(
            listOf(SlotSuggester.Request(1, "SA portal bug"), SlotSuggester.Request(2, "Reply to mails")),
            seededBusy, TUE, IST, 60,
        )
        assertEquals("12:30–13:30", s.getValue(1).hm())
        // 13:30–14:00 is left but too short, so the second one moves on to 17:00.
        assertEquals("17:00–18:00", s.getValue(2).hm())
        assertTrue(!s.getValue(1).overlaps(s.getValue(2)))
    }

    @Test fun `deep work asks for 90 minutes`() {
        val s = SlotSuggester.suggest(
            listOf(SlotSuggester.Request(1, "Deep work on deck"), SlotSuggester.Request(2, "Focus: proofs")),
            seededBusy, TUE, IST, 60,
        )
        assertEquals("12:30–14:00", s.getValue(1).hm())
        assertEquals("19:00–20:30", s.getValue(2).hm())
    }

    @Test fun `respects 09_00 to 22_00`() {
        val s = SlotSuggester.suggest(listOf(SlotSuggester.Request(1, "Task")), emptyList(), TUE, IST, 60)
        assertEquals("09:00–10:00", s.getValue(1).hm())
        val late = SlotSuggester.suggest(listOf(SlotSuggester.Request(1, "Task")), listOf(iv("09:00", "21:30")), TUE, IST, 60)
        assertTrue(late.isEmpty())
    }

    @Test fun `no fit means no suggestion`() {
        val s = SlotSuggester.suggest(listOf(SlotSuggester.Request(1, "Task")), listOf(iv("09:00", "22:00")), TUE, IST, 60)
        assertTrue(s.isEmpty())
    }
}

class OverlapAdvisorTest {
    private val window = FreeGapFinder.window(TUE, LocalTime.of(8, 0), LocalTime.of(23, 0), IST)

    @Test fun `nearest fitting gap after the clash`() {
        val busy = listOf(BusyItem("CS203", iv("14:00", "15:30")), BusyItem("Sync", iv("18:00", "19:00")))
        val n = OverlapAdvisor.advise(iv("14:00", "15:30"), busy, window, isMarker = false) as OverlapAdvisor.Note.Clash
        assertEquals("CS203", n.with.title)
        assertEquals("15:30–17:00", n.alternative!!.hm())
    }

    @Test fun `alternative skips gaps that are too short`() {
        val busy = listOf(BusyItem("A", iv("14:00", "15:00")), BusyItem("B", iv("15:30", "16:00")))
        val n = OverlapAdvisor.advise(iv("14:30", "15:30"), busy, window, false) as OverlapAdvisor.Note.Clash
        assertEquals("16:00–17:00", n.alternative!!.hm())
    }

    @Test fun `no gap means a note without action`() {
        val busy = listOf(BusyItem("All day thing", iv("08:00", "23:00")))
        val n = OverlapAdvisor.advise(iv("14:00", "15:00"), busy, window, false) as OverlapAdvisor.Note.Clash
        assertNull(n.alternative)
    }

    @Test fun `exam in class wording`() {
        val busy = listOf(BusyItem("MA102 · Lecture", iv("09:00", "10:00"), isClass = true))
        val n = OverlapAdvisor.advise(iv("09:00", "09:30"), busy, window, isMarker = true)
        assertTrue(n is OverlapAdvisor.Note.DuringClass)
    }

    @Test fun `no clash, no note`() {
        assertNull(OverlapAdvisor.advise(iv("12:00", "13:00"), listOf(BusyItem("A", iv("09:00", "10:00"))), window, false))
    }
}

class ColourPickerTest {
    @Test fun `defaults`() {
        assertEquals(CalColour.SAGE, ColourPicker.colourFor(ColorKind.FOCUS))
        assertEquals(CalColour.BANANA, ColourPicker.colourFor(ColorKind.EXAM))
        assertEquals(CalColour.GRAPE, ColourPicker.colourFor(ColorKind.CONTEST))
        assertEquals(CalColour.BLUEBERRY, ColourPicker.colourFor(ColorKind.CLASS))
        assertEquals(CalColour.PEACOCK, ColourPicker.colourFor(ColorKind.PEOPLE))
        assertEquals(CalColour.LAVENDER, ColourPicker.colourFor(ColorKind.PERSONAL))
        assertEquals(CalColour.GRAPHITE, ColourPicker.colourFor(ColorKind.DEADLINE))
        assertEquals(CalColour.SAGE, ColourPicker.big3())
    }

    @Test fun `user override wins, tomato never`() {
        assertEquals(CalColour.GRAPE, ColourPicker.colourFor(ColorKind.EXAM, mapOf(ColorKind.EXAM to "3")))
        // 11 = Tomato: not an offered colour, so the default stays.
        assertEquals(CalColour.BANANA, ColourPicker.colourFor(ColorKind.EXAM, mapOf(ColorKind.EXAM to "11")))
    }

    @Test fun `fallback when the account has no colour keys`() {
        assertNull(ColourPicker.keyToWrite(CalColour.BANANA, emptySet()))
        assertEquals("5", ColourPicker.keyToWrite(CalColour.BANANA, (1..11).map { "$it" }.toSet()))
    }
}

class ContestFeedTest {
    private val now = Instant.parse("2026-11-09T02:12:00Z") // Mon 07:42 IST
    private fun t(hoursFromNow: Long) = now.plusSeconds(hoursFromNow * 3600).epochSecond

    private val fixture = """
        {"status":"OK","result":[
          {"id":2100,"name":"Codeforces Round 1000 (Div. 2)","type":"CF","phase":"BEFORE","durationSeconds":8100,"startTimeSeconds":${t(36)}},
          {"id":2101,"name":"Codeforces Round 1001 (Div. 1 + Div. 2)","type":"CF","phase":"BEFORE","durationSeconds":9000,"startTimeSeconds":${t(20)}},
          {"id":2102,"name":"Educational Codeforces Round 180 (Rated for Div. 2)","type":"ICPC","phase":"BEFORE","durationSeconds":7200,"startTimeSeconds":${t(40)}},
          {"id":2103,"name":"Codeforces Round 1002 (Div. 1)","type":"CF","phase":"BEFORE","durationSeconds":7200,"startTimeSeconds":${t(30)}},
          {"id":2104,"name":"Codeforces Round 1003 (Div. 3)","type":"ICPC","phase":"BEFORE","durationSeconds":8100,"startTimeSeconds":${t(100)}},
          {"id":2105,"name":"Codeforces Round 999 (Div. 2)","type":"CF","phase":"FINISHED","durationSeconds":7200,"startTimeSeconds":${t(-30)}},
          {"id":2106,"name":"Codeforces Round 1004 (Div. 4)","type":"CF","phase":"BEFORE","durationSeconds":7200,"startTimeSeconds":${t(24 * 9)}},
          {"id":104500,"name":"2026 ICPC gym mirror","type":"ICPC","phase":"BEFORE","durationSeconds":18000,"startTimeSeconds":${t(10)}}
        ]}
    """.trimIndent()

    @Test fun `parse keeps upcoming non-gym within 7 days`() {
        val list = ContestFeed.parse(fixture, now)!!
        assertEquals(listOf(2101L, 2103L, 2100L, 2102L, 2104L), list.map { it.id })
    }

    @Test fun `divisions from names`() {
        assertEquals(setOf(Division.DIV1, Division.DIV2), ContestFeed.divisions("Codeforces Round 1001 (Div. 1 + Div. 2)"))
        assertEquals(setOf(Division.EDU, Division.DIV2), ContestFeed.divisions("Educational Codeforces Round 180 (Rated for Div. 2)"))
        assertEquals(setOf(Division.DIV3), ContestFeed.divisions("Codeforces Round 1003 (Div. 3)"))
        assertEquals(setOf(Division.DIV1, Division.DIV2), ContestFeed.divisions("Codeforces Global Round 30"))
    }

    @Test fun `suggestions respect 48h, divisions, dismissed and already-added`() {
        val parsed = ContestFeed.parse(fixture, now)!!
        val cache = parsed.map { ContestFeed.Cached(it, if (it.id == 2102L) now else null) }
        val s = ContestFeed.suggestions(cache, now, true, setOf(Division.DIV2, Division.DIV3, Division.EDU), setOf("cf:2101"))
        // 2101 already added, 2102 dismissed, 2103 is Div. 1 only, 2104 beyond 48h.
        assertEquals(listOf(2100L), s.map { it.id })
        assertTrue(ContestFeed.suggestions(cache, now, false, setOf(Division.DIV2), emptySet()).isEmpty())
    }

    @Test fun `bad json is null`() {
        assertNull(ContestFeed.parse("{\"status\":\"FAILED\"}", now))
        assertNull(ContestFeed.parse("<html>", now))
    }
}
