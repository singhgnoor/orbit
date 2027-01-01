package com.gurnoor.orbit.data

import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.DayOffKind
import com.gurnoor.orbit.domain.DayRange
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** What Undo puts back: the row as it was (null = it's new), and the blocks that made way. */
class DayOffUndo internal constructor(internal val id: Long, internal val before: DayOffEntity?, internal val blocks: List<ClearedBlock>)

/** A block Orbit had planned on a day that became free, with the tasks that pointed at it. */
internal class ClearedBlock(val row: OrbitEventEntity, val tasks: List<TaskEntity>)

/** [onCalendar] is false when something couldn't be written; the days are still saved in Orbit. */
class DayOffResult(val undo: DayOffUndo, val onCalendar: Boolean)

/**
 * Midsems and holidays (CLASSES_SPEC §8). Classes keep their weekly events and only leave those dates
 * out, so nothing is deleted and everything comes back when a day off goes. Call from a scope that
 * outlives the screen.
 */
class DaysOffRepository(private val c: AppContainer) {
    private val dao get() = c.db.calendar()
    private val lock = Mutex()

    /** Edits the rows, then classes and study sessions both flow around the new days. */
    private suspend fun <T> change(block: suspend () -> T): Pair<T, Boolean> {
        val (inner, study) = c.study.withDaysOff { c.timetable.withDaysOff(block) }
        return inner.first to (inner.second && study)
    }

    private fun today() = c.clock.now().toLocalDate()

    /** Today and ahead. Days off that are over stay saved, so their weeks never change. */
    val upcoming: Flow<List<DayOffEntity>> = dao.daysOff().map { all -> today().let { t -> all.filter { !it.toDate.isBefore(t) } } }

    suspend fun save(d: DayOffEntity, clearBlocks: Boolean): DayOffResult = lock.withLock {
        val before = if (d.id == 0L) null else dao.dayOff(d.id)
        val (id, ok) = change { if (before == null) dao.insertDayOff(d.copy(id = 0)) else d.id.also { dao.upsertDayOff(d) } }
        val line = syncLine(d.copy(id = id))
        val blocks = if (clearBlocks) clear(blocks(d.range)) else emptyList()
        DayOffResult(DayOffUndo(id, before, blocks), ok && line)
    }

    /** Classes come back. One that has already begun ends yesterday instead, so the past stays as it was. */
    suspend fun remove(id: Long): DayOffResult? = lock.withLock {
        val before = dao.dayOff(id) ?: return@withLock null
        val begun = before.fromDate.isBefore(today())
        val kept = before.copy(toDate = today().minusDays(1))
        val (_, ok) = change { if (begun) dao.upsertDayOff(kept) else dao.deleteDayOff(id) }
        val line = syncLine(if (begun) kept else before.copy(onCalendar = false))
        DayOffResult(DayOffUndo(id, before, emptyList()), ok && line)
    }

    suspend fun undo(u: DayOffUndo): Boolean = lock.withLock {
        val (_, ok) = change { if (u.before == null) dao.deleteDayOff(u.id) else dao.upsertDayOff(u.before) }
        val line = u.before?.let { syncLine(it) } ?: run { dao.eventByRef(ref(u.id))?.let { c.calendarService.remove(it.id) }; true }
        u.blocks.forEach { restore(it) }
        ok && line
    }

    /** Lines that couldn't be written before, or were deleted in Google: only from a tap on Update. */
    suspend fun addMissing(): Boolean = lock.withLock {
        dao.daysOffOnce().filter { it.onCalendar && !it.toDate.isBefore(today()) }.map { syncLine(it) }.all { it }
    }

    /** Orbit's own planned blocks still ahead in these days. Exams, contests and events from elsewhere are never counted. */
    suspend fun blocks(range: DayRange): List<OrbitEventEntity> {
        val zone = c.clock.zone()
        val from = maxOf(range.from.atStartOfDay(zone).toInstant(), c.clock.instant())
        val to = range.to.plusDays(1).atStartOfDay(zone).toInstant()
        val leaving = c.settings.current().pendingRemovals
        return dao.eventsBetween(from, to).filter { it.source in OWN && it.kind == OrbitEventKind.BLOCK && !it.allDay && it.start >= from && it.start < to && it.id !in leaving }
    }

    private suspend fun clear(rows: List<OrbitEventEntity>): List<ClearedBlock> {
        val out = rows.map { row -> ClearedBlock(row, c.db.tasks().allByCalendarEventId(row.calendarEventId)) }
        c.calendarService.removeGradually(rows.map { it.id })
        // The tasks stay on their day, just without a time.
        out.flatMap { it.tasks }.forEach { c.db.tasks().update(it.copy(calendarEventId = null, scheduledStart = null, scheduledEnd = null)) }
        return out
    }

    private suspend fun restore(b: ClearedBlock) {
        val r = b.row
        val draft = EventDraft(
            r.title, r.start, r.end, colour = CalColour.ofKey(r.colorKey),
            reminderMinutes = com.gurnoor.orbit.domain.ReminderRule.minutes(false, false, r.source, c.settings.current().fallbackReminderMinutes),
        )
        // Given a new time since then: that choice stays.
        if (r.sourceRef != null && dao.eventByRef(r.sourceRef) != null) return
        val row = c.calendarService.add(draft, r.kind, r.source, r.sourceRef)
        for (t in b.tasks) {
            val now = c.db.tasks().byId(t.id) ?: continue
            if (now.scheduledStart == null) c.db.tasks().update(now.copy(calendarEventId = row?.calendarEventId, scheduledStart = r.start, scheduledEnd = r.end))
        }
    }

    /** The all-day line, shown as free time. True when the calendar matches. */
    private suspend fun syncLine(d: DayOffEntity): Boolean {
        val existing = dao.eventByRef(ref(d.id))
        if (!d.onCalendar) { existing?.let { c.calendarService.remove(it.id) }; return true }
        fun utc(x: LocalDate): Instant = x.atStartOfDay(ZoneOffset.UTC).toInstant()
        val draft = EventDraft(d.name.ifBlank { c.appContext.getString(if (d.kind == DayOffKind.MIDSEM) R.string.off_midsem else R.string.off_holiday) }, utc(d.fromDate), utc(d.toDate.plusDays(1)), allDay = true, colour = CalColour.LAVENDER, free = true)
        if (existing != null && existing.title == draft.title && existing.start == draft.start && existing.end == draft.end) return true
        return c.calendarService.add(draft, OrbitEventKind.MARKER, EventSource.DAY_OFF, ref(d.id)) != null
    }

    private fun ref(id: Long) = "off:$id"

    private companion object {
        val OWN = setOf(EventSource.BIG3, EventSource.TASK, EventSource.QUICK)
    }
}
