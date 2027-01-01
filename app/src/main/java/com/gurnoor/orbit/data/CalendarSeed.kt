package com.gurnoor.orbit.data

import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.Triage
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * Debug only (CALENDAR_SPEC §8): the calendar half of "Seed sample data". Everything goes to the
 * fake calendar, never the real one, so C1–C6 screenshots are reproducible.
 */
object CalendarSeed {

    suspend fun seed(c: AppContainer) {
        val db = c.db
        val zone = c.clock.zone()
        val today = c.clock.today()
        val tomorrow = today.plusDays(1)
        val now = Instant.now()
        fun at(d: LocalDate, h: Int, m: Int = 0) = c.clock.dayClock().at(d, LocalTime.of(h, m)).atZone(zone).toInstant()
        val F = FakeCalendar

        clear(c)
        c.settings.update { it.copy(useFakeCalendar = true, calendarFeatureExplained = true, calendarExplained = true) }

        val events = listOf(
            // Today.
            F.event(F.UNI_ID, "MA101 · Lecture", at(today, 10), at(today, 11), CalColour.BLUEBERRY),
            F.event(F.PERSONAL_ID, "Dentist", at(today, 12), at(today, 13), CalColour.PEACOCK),
            F.event(F.ORBIT_ID, "2 · Fix login page", at(today, 14), at(today, 16), CalColour.SAGE),
            F.event(F.PERSONAL_ID, "Call home", at(today, 21), at(today, 21, 30), CalColour.LAVENDER),
            // Tomorrow.
            F.event(F.UNI_ID, "MA101 · Lecture", at(tomorrow, 9), at(tomorrow, 10), CalColour.BLUEBERRY),
            F.event(F.ORBIT_ID, "CS101 quiz", at(tomorrow, 10), at(tomorrow, 11), CalColour.BANANA),
            F.event(F.ORBIT_ID, "1 · Draft project report", at(tomorrow, 11), at(tomorrow, 12, 30), CalColour.SAGE),
            F.event(F.UNI_ID, "CS101 · Lab", at(tomorrow, 14), at(tomorrow, 17), CalColour.BLUEBERRY,
                rrule = "FREQ=WEEKLY;UNTIL=${tomorrow.plusWeeks(10).toString().replace("-", "")}T235959Z", location = "Lab 2"),
            F.event(F.PERSONAL_ID, "Robotics club sync", at(tomorrow, 18), at(tomorrow, 19), CalColour.PEACOCK),
        ) + (2L..7L).map { today.plusDays(it) }.flatMap { d ->
            // The rest of the week, so "around N h free" has something to read.
            if (d.dayOfWeek.value <= 5) listOf(
                F.event(F.UNI_ID, "MA101 · Lecture", at(d, 9), at(d, 12), CalColour.BLUEBERRY),
                F.event(F.UNI_ID, "Workshop", at(d, 13), at(d, 18), CalColour.BLUEBERRY),
            ) else listOf(F.event(F.PERSONAL_ID, "Family lunch", at(d, 11), at(d, 16), CalColour.PEACOCK))
        }
        val ids = c.fakeCalendar.replaceAll(events)
        val (blockId, quizId, reportId) = Triple(ids[2], ids[5], ids[6])

        // Today's slot 2 already has its block.
        val blockTask = db.tasks().plannedForOnce(today).firstOrNull { it.slot == 2 }
        blockTask?.let { db.tasks().update(it.copy(calendarEventId = blockId, scheduledStart = at(today, 14), scheduledEnd = at(today, 16))) }

        // Tomorrow's Big 3 so far: Draft project report (timed), Reply to Sam (gets a suggestion).
        // Reuse the sample candidates when they exist, so the same task never shows twice.
        val open = db.tasks().allOpen()
        val reportRow = open.firstOrNull { it.title == "Draft project report" && it.plannedFor == null }
        val reportTask = (reportRow ?: TaskEntity(title = "Draft project report", priority = 1, createdAt = c.clock.now().minusDays(3)))
            .copy(plannedFor = tomorrow, slot = 1, calendarEventId = reportId, scheduledStart = at(tomorrow, 11), scheduledEnd = at(tomorrow, 12, 30))
        val report = if (reportRow != null) { db.tasks().update(reportTask); reportRow.id } else db.tasks().insert(reportTask)
        val samRow = open.firstOrNull { it.title == "Reply to Sam" && it.plannedFor == null }
        val samTask = (samRow ?: TaskEntity(title = "Reply to Sam", priority = 2, createdAt = c.clock.now().minusDays(2))).copy(plannedFor = tomorrow, slot = 2)
        if (samRow != null) db.tasks().update(samTask) else db.tasks().insert(samTask)

        // The quiz came from a dump; it shows "On calendar · Tue 10:00" in the inbox.
        val quizDump = db.dump().insert(
            DumpItemEntity(text = "CS101 quiz tomorrow at 10", tag = DumpTag.TODO, createdAt = c.clock.now(), triagedTo = Triage.CALENDAR, calendarEventId = quizId),
        )
        // C2's sample.
        db.dump().insert(DumpItemEntity(text = "deep work 90 min today at 2", tag = DumpTag.NONE, createdAt = c.clock.now().minusMinutes(1)))

        val dao = db.calendar()
        fun ledger(eventId: Long, title: String, s: Instant, e: Instant, kind: OrbitEventKind, colour: CalColour, source: EventSource, ref: String) =
            OrbitEventEntity(calendarEventId = eventId, calendarId = F.ORBIT_ID, title = title, start = s, end = e, kind = kind,
                colorKey = colour.key, source = source, sourceRef = ref, createdAt = now)
        blockTask?.let { dao.insertEvent(ledger(blockId, "2 · Fix login page", at(today, 14), at(today, 16), OrbitEventKind.BLOCK, CalColour.SAGE, EventSource.BIG3, "task:${it.id}")) }
        dao.insertEvent(ledger(reportId, "1 · Draft project report", at(tomorrow, 11), at(tomorrow, 12, 30), OrbitEventKind.BLOCK, CalColour.SAGE, EventSource.BIG3, "task:$report"))
        dao.insertEvent(ledger(quizId, "CS101 quiz", at(tomorrow, 10), at(tomorrow, 11), OrbitEventKind.MARKER, CalColour.BANANA, EventSource.DUMP, "dump:$quizDump"))

        // Tomorrow evening's Codeforces round (a suggestion, never added on its own).
        c.contests.save(
            listOf(
                com.gurnoor.orbit.domain.ContestFeed.Contest(
                    2100, "Codeforces Round (Div. 2)", at(tomorrow, 20, 5), 8100,
                    setOf(com.gurnoor.orbit.domain.Division.DIV2),
                ),
            ),
            now,
        )

        // C6: next semester's timetable (not written to any calendar until "Add 11 weekly classes").
        val start = today.plusMonths(2).withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        val sem = dao.insertSemester(SemesterEntity(startDate = LocalDate.of(start.year, 1, 4).takeIf { it.isAfter(today) } ?: start, endDate = LocalDate.of(start.year, 4, 30).takeIf { it.isAfter(today) } ?: start.plusMonths(4)))
        fun course(code: String, name: String, room: String?, vararg slots: Triple<DayOfWeek, LocalTime, Int>) = Triple(code, name, room) to slots.toList()
        listOf(
            course("CS301", "Algorithms", "L3", Triple(DayOfWeek.MONDAY, LocalTime.of(9, 0), 60), Triple(DayOfWeek.WEDNESDAY, LocalTime.of(9, 0), 60), Triple(DayOfWeek.FRIDAY, LocalTime.of(11, 0), 60)),
            course("CS302", "Operating Systems", "L1 · Lab 2", Triple(DayOfWeek.MONDAY, LocalTime.of(11, 0), 60), Triple(DayOfWeek.THURSDAY, LocalTime.of(10, 0), 60), Triple(DayOfWeek.TUESDAY, LocalTime.of(14, 0), 180)),
            course("MA201", "Probability", "L2", Triple(DayOfWeek.TUESDAY, LocalTime.of(10, 0), 60), Triple(DayOfWeek.THURSDAY, LocalTime.of(14, 0), 60)),
            course("HS103", "Ethics", "L4", Triple(DayOfWeek.FRIDAY, LocalTime.of(9, 0), 60)),
            course("EE201", "Signals", "L5", Triple(DayOfWeek.WEDNESDAY, LocalTime.of(15, 0), 60), Triple(DayOfWeek.FRIDAY, LocalTime.of(14, 0), 60)),
        ).forEach { (info, slots) ->
            val id = dao.insertCourse(CourseEntity(semesterId = sem, code = info.first, name = info.second, room = info.third))
            slots.forEach { (d, t, len) -> dao.insertSlot(CourseSlotEntity(courseId = id, dayOfWeek = d.value, start = t, durationMin = len)) }
        }
    }

    suspend fun clear(c: AppContainer) {
        val dao = c.db.calendar()
        dao.clearEvents(); dao.clearContests(); dao.clearSlots(); dao.clearCourses(); dao.clearSemesters(); dao.clearDaysOff()
        c.db.study().clearSlots(); c.db.study().clearPlans()
        c.fakeCalendar.clear()
    }
}
