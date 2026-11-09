package com.gurnoor.orbit.data

import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.ReminderRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** A semester with its courses and weekly slots (C6). */
data class Timetable(
    val semester: SemesterEntity,
    val courses: List<CourseEntity>,
    val slots: List<CourseSlotEntity>,
    /** Slot ids that already have their weekly event on the calendar. */
    val written: Set<Long>,
) {
    val totalMinutes: Int get() = slots.sumOf { it.durationMin }
    val isWritten: Boolean get() = written.isNotEmpty()
    /** Slots added, removed or changed since the last write. */
    val pending: Boolean get() = slots.any { it.id !in written } || written.any { id -> slots.none { it.id == id } }
}

/**
 * Timetable → recurring events (CALENDAR_SPEC 5.6, 6.7): one event per slot with
 * RRULE=FREQ=WEEKLY;UNTIL=<semester end>T235959Z, source TIMETABLE, sourceRef "slot:<id>".
 * Editing later updates those events in place; removed slots delete theirs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimetableRepository(private val c: AppContainer) {
    private val dao get() = c.db.calendar()

    val current: Flow<Timetable?> = dao.latestSemester().flatMapLatest { sem ->
        if (sem == null) flowOf(null)
        else combine(dao.courses(sem.id), dao.slots(sem.id), dao.events(), c.settings.settings) { courses, slots, ledger, s ->
            val removing = s.pendingRemovals
            val written = ledger.filter { it.source == EventSource.TIMETABLE && it.id !in removing }
                .mapNotNull { it.sourceRef?.removePrefix("slot:")?.toLongOrNull() }.toSet()
            Timetable(sem, courses, slots, written)
        }
    }

    /** The semester to edit: the latest, or a fresh one starting next month (Mon) for ~4 months. */
    suspend fun ensureSemester(): SemesterEntity {
        dao.latestSemesterOnce()?.let { return it }
        val today = c.clock.today()
        val start = today.plusMonths(1).withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        val sem = SemesterEntity(startDate = start, endDate = start.plusMonths(4).minusDays(1))
        return sem.copy(id = dao.insertSemester(sem))
    }

    suspend fun setDates(start: LocalDate, end: LocalDate) {
        val sem = ensureSemester()
        dao.updateSemester(sem.copy(startDate = start, endDate = if (end.isBefore(start)) start.plusMonths(4) else end))
    }

    suspend fun saveCourse(course: CourseEntity): Long {
        val sem = ensureSemester()
        return if (course.id == 0L) dao.insertCourse(course.copy(semesterId = sem.id)) else { dao.updateCourse(course); course.id }
    }

    suspend fun deleteCourse(id: Long) {
        dao.slotsOnce(ensureSemester().id).filter { it.courseId == id }.forEach { deleteSlot(it.id) }
        dao.deleteCourse(id)
    }

    suspend fun saveSlot(slot: CourseSlotEntity): Long =
        if (slot.id == 0L) dao.insertSlot(slot) else { dao.updateSlot(slot); slot.id }

    /** A deleted slot loses its weekly event right away (that's the user's tap). */
    suspend fun deleteSlot(id: Long) {
        c.calendarService.removeByRef("slot:$id")
        dao.deleteSlot(id)
    }

    /** "Add N weekly classes" / "Save changes": writes or updates every slot's event. Returns ledger ids written. */
    suspend fun write(): List<Long> {
        val sem = ensureSemester()
        val courses = dao.coursesOnce(sem.id).associateBy { it.id }
        val slots = dao.slotsOnce(sem.id)
        val s = c.settings.current()
        val colour = ColourPicker.colourFor(ColorKind.CLASS, s.colourMap)
        val zone = c.clock.zone()
        val until = sem.endDate.toString().replace("-", "")
        val out = mutableListOf<Long>()
        for (slot in slots) {
            val course = courses[slot.courseId] ?: continue
            val first = sem.startDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(slot.dayOfWeek)))
            if (first.isAfter(sem.endDate)) continue
            val start = first.atTime(slot.start).atZone(zone)
            val title = listOf(course.code, course.name).filter { it.isNotBlank() }.joinToString(" · ")
            val draft = EventDraft(
                title = title,
                start = start.toInstant(),
                end = start.plusMinutes(slot.durationMin.toLong()).toInstant(),
                colour = colour,
                rrule = "FREQ=WEEKLY;UNTIL=${until}T235959Z",
                reminderMinutes = ReminderRule.minutes(false, false, EventSource.TIMETABLE, s.fallbackReminderMinutes),
                description = listOfNotNull(EventDraft.DESCRIPTION, course.room?.takeIf { it.isNotBlank() }).joinToString(" · "),
            )
            c.calendarService.add(draft, OrbitEventKind.CLASS, EventSource.TIMETABLE, "slot:${slot.id}")?.let { out += it.id }
        }
        // Slots that no longer exist lose their events.
        val live = slots.map { "slot:${it.id}" }.toSet()
        c.calendarService.removeGradually(dao.eventsBySource(EventSource.TIMETABLE).filter { it.sourceRef !in live }.map { it.id })
        return out
    }

    /** Undo of "Add N weekly classes": removes just those events. */
    suspend fun undoWrite(ledgerIds: List<Long>) = c.calendarService.removeGradually(ledgerIds)

    /** C5 "Remove all": every TIMETABLE event leaves the calendar, and the timetable is cleared. */
    suspend fun removeAll(): Int {
        val rows = dao.eventsBySource(EventSource.TIMETABLE)
        c.calendarService.removeGradually(rows.map { it.id })
        dao.latestSemesterOnce()?.let { sem ->
            dao.coursesOnce(sem.id).forEach { course -> dao.deleteSlotsOf(course.id); dao.deleteCourse(course.id) }
            dao.deleteSemester(sem.id)
        }
        return rows.size
    }

    val writtenCount: Flow<Int> = dao.events().map { list -> list.count { it.source == EventSource.TIMETABLE } }
}
