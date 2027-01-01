package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ClassEvent
import com.gurnoor.orbit.domain.ClassRules
import com.gurnoor.orbit.domain.ClassSlot
import com.gurnoor.orbit.domain.ClassTime
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.DayRange
import com.gurnoor.orbit.domain.DaysOff
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.SlotChanges
import com.gurnoor.orbit.domain.Term
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

val CourseEntity.title: String get() = listOf(code, name).filter { it.isNotBlank() }.joinToString(" · ")
val SemesterEntity.term: Term get() = Term(startDate, endDate)
val DayOffEntity.range: DayRange get() = DayRange(fromDate, toDate)

/** One subject as the screens see it: only the classes still running. */
data class Subject(val course: CourseEntity, val slots: List<ClassSlot>, val colour: CalColour) {
    val title: String get() = course.title
    val label: String get() = ClassRules.shortLabel(course.code, course.name)
    val times: List<ClassTime> get() = ClassRules.group(slots)
}

/** The current term with its subjects (K1). [semester] has id 0 while its dates are only a guess. */
data class Timetable(
    val semester: SemesterEntity,
    val subjects: List<Subject>,
    /** Running classes that have their weekly event. */
    val written: Int,
    /** Running classes the calendar doesn't have yet, or has in an older form. */
    val pending: Int,
    val ended: Boolean,
) {
    val slots: List<ClassSlot> get() = subjects.flatMap { it.slots }
    val totalMinutes: Int get() = slots.sumOf { it.minutes }
    val isWritten: Boolean get() = written > 0
}

/** What Undo puts back: the rows as they were, and which of them were on the calendar. */
class ClassUndo internal constructor(
    internal val courseId: Long?,
    internal val course: CourseEntity?,
    internal val slots: List<CourseSlotEntity>,
    internal val onCalendar: Set<Long>,
    internal val semester: SemesterEntity? = null,
)

/** [onCalendar] is false when something couldn't be written; it's still saved in Orbit. */
class ClassResult(val undo: ClassUndo, val onCalendar: Boolean)

/**
 * Classes → weekly events (CLASSES_SPEC §5): one event per class day, sourceRef "slot:<id>". Orbit's
 * rows are saved first, then [sync] makes the calendar match for the classes that were touched, and
 * only for those. Call from a scope that outlives the screen, so a save is never cut in half.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimetableRepository(private val c: AppContainer) {
    private val dao get() = c.db.calendar()
    private val lock = Mutex()

    val current: Flow<Timetable> = dao.latestSemester().flatMapLatest { sem ->
        if (sem == null) flowOf(Timetable(guess(), emptyList(), 0, 0, false))
        else combine(dao.courses(sem.id), dao.slots(sem.id), dao.events(), c.settings.settings, dao.daysOff()) { courses, rows, ledger, s, daysOff ->
            val off = daysOff.map { it.range }
            val today = c.clock.now().toLocalDate()
            val signatures = ledger.filter { it.source == EventSource.TIMETABLE && it.id !in s.pendingRemovals }.associate { it.sourceRef to it.signature }
            val byCourse = rows.groupBy { it.courseId }
            var written = 0; var pending = 0
            val subjects = courses.mapNotNull { course ->
                val all = byCourse[course.id].orEmpty().map { it.toSlot(course) }
                for (slot in all) {
                    val ref = ref(slot.id)
                    val live = slot.isLive
                    val now = event(course, slot, sem.term, s, off)
                    if (ref in signatures) {
                        if (live) written++
                        val was = signatures[ref]
                        if (was != null && now != null && was != now.signature) pending++
                    } else if (live && now != null) pending++
                }
                val live = all.filter { it.isLive }
                // A dropped subject has nothing left to show; its past weeks stay on the calendar.
                if (live.isEmpty() && all.isNotEmpty()) null else Subject(course, live, colour(course, s))
            }
            Timetable(sem, subjects, written, pending, ended = sem.endDate.isBefore(today))
        }
    }

    private fun guess(): SemesterEntity = Term.guess(c.clock.now().toLocalDate()).let { SemesterEntity(startDate = it.start, endDate = it.end) }

    private suspend fun ensureSemester(): SemesterEntity =
        dao.latestSemesterOnce() ?: guess().let { it.copy(id = dao.insertSemester(it)) }

    /** The subject to edit, or null when it's gone. */
    suspend fun subject(id: Long): Subject? {
        val course = dao.course(id) ?: return null
        return Subject(course, dao.slotsOf(id).map { it.toSlot(course) }.filter { it.isLive }, colour(course, c.settings.current()))
    }

    /** True when at least one of its classes has begun, so dropping it asks one question (§5.5). */
    suspend fun hasMet(id: Long): Boolean {
        val course = dao.course(id) ?: return false
        val term = dao.semester(course.semesterId)?.term ?: return false
        return dao.slotsOf(id).any { it.toSlot(course).hasMet(term, c.clock.now()) }
    }

    /** Saves a subject and its weekly times, then writes what changed. */
    suspend fun save(course: CourseEntity, times: List<ClassTime>): ClassResult = lock.withLock {
        val sem = if (course.id == 0L) ensureSemester() else dao.semester(course.semesterId) ?: ensureSemester()
        val before = snapshot(course.id)
        val old = before.slots.map { it.toSlot(before.course!!) }.filter { it.isLive }
        val changes = ClassRules.changes(old, times, sem.term, c.clock.now())
        val id = c.db.withTransaction {
            // Rooms belong to the times now, so the old shared one is copied down first.
            before.course?.room?.takeIf { it.isNotBlank() }?.let { room ->
                dao.upsertSlots(before.slots.filter { it.room == null }.map { it.copy(room = room) })
            }
            val row = course.copy(semesterId = sem.id, room = null)
            if (row.id == 0L) dao.insertCourse(row) else { dao.updateCourse(row); row.id }
        }
        apply(id, changes)
        val ok = sync(dao.slotsOf(id).filter { it.toSlot(null).isLive || ref(it.id).let { r -> dao.eventByRef(r) != null } }.map { it.id })
        ClassResult(ClassUndo(id, before.course, before.slots, before.onCalendar), ok)
    }

    /** Drops a subject: [wholeTerm] takes every week off the calendar, otherwise only from today on. */
    suspend fun drop(id: Long, wholeTerm: Boolean): ClassResult? = lock.withLock {
        val before = snapshot(id)
        val course = before.course ?: return@withLock null
        val term = dao.semester(course.semesterId)?.term ?: return@withLock null
        val all = before.slots.map { it.toSlot(course) }
        val changes = if (wholeTerm) SlotChanges(emptyList(), emptyList(), all) else ClassRules.drop(all.filter { it.isLive }, term, c.clock.now())
        apply(id, changes)
        if (dao.slotsOf(id).isEmpty()) dao.deleteCourse(id)
        val ok = sync(changes.update.map { it.id }.filter { it in before.onCalendar })
        ClassResult(before, ok)
    }

    /** New term dates for every class that's on the calendar. */
    suspend fun setTerm(start: LocalDate, end: LocalDate): ClassResult = lock.withLock {
        val sem = ensureSemester()
        val rows = dao.slotsOnce(sem.id)
        val on = onCalendar(rows)
        val new = sem.copy(startDate = start, endDate = maxOf(start, end))
        val retimed = ClassRules.retime(rows.map { it.toSlot(null) }, sem.term, new.term, c.clock.now()).associateBy { it.id }
        c.db.withTransaction {
            dao.updateSemester(new)
            dao.upsertSlots(rows.map { it.copy(fromDate = retimed.getValue(it.id).from) })
        }
        ClassResult(ClassUndo(null, null, rows, on, sem), sync(on))
    }

    suspend fun undo(u: ClassUndo): Boolean = lock.withLock {
        val rows = u.courseId?.let { dao.slotsOf(it) }.orEmpty()
        val extra = rows.filter { r -> u.slots.none { it.id == r.id } }
        c.calendarService.removeGradually(extra.mapNotNull { dao.eventByRef(ref(it.id))?.id })
        c.db.withTransaction {
            u.semester?.let { dao.updateSemester(it) }
            if (u.courseId != null) {
                extra.forEach { dao.deleteSlot(it.id) }
                if (u.course != null) dao.upsertCourse(u.course) else dao.deleteCourse(u.courseId)
            }
            // Never bring back classes whose subject has been removed since.
            dao.upsertSlots(u.slots.filter { it.courseId == u.course?.id || dao.course(it.courseId) != null })
        }
        sync(u.onCalendar)
    }

    /** "Add them": everything running that the calendar doesn't have in its current form. */
    suspend fun addMissing(): Boolean = lock.withLock {
        val sem = dao.latestSemesterOnce() ?: return@withLock true
        val rows = dao.slotsOnce(sem.id)
        val on = onCalendar(rows)
        sync(rows.filter { it.id in on || it.toSlot(null).isLive }.map { it.id })
    }

    suspend fun setReminder(minutes: Int?): Boolean = lock.withLock {
        c.settings.update { it.copy(classReminderMinutes = minutes) }
        val sem = dao.latestSemesterOnce() ?: return@withLock true
        sync(onCalendar(dao.slotsOnce(sem.id)))
    }

    /** The finished term stays as history, on the calendar and here. */
    suspend fun startNextTerm() = lock.withLock { dao.insertSemester(guess()); Unit }

    /** "Remove all": this term's classes leave the calendar and Orbit. Its dates, and earlier terms, stay. */
    suspend fun removeAll(): Int = lock.withLock {
        val sem = dao.latestSemesterOnce() ?: return@withLock 0
        val mine = dao.slotsOnce(sem.id).map { it.id }.toSet()
        val events = dao.eventsBySource(EventSource.TIMETABLE).filter { row ->
            val slot = slotId(row) ?: return@filter false
            slot in mine || dao.slot(slot) == null
        }
        c.calendarService.removeGradually(events.map { it.id })
        c.db.withTransaction { dao.coursesOnce(sem.id).forEach { dao.deleteSlotsOf(it.id); dao.deleteCourse(it.id) } }
        events.size
    }

    /**
     * Runs [change] (which edits the days off) and then lets this term's classes follow. Only classes
     * that were on the calendar, or were only missing because all their weeks were off, are written.
     */
    internal suspend fun <T> withDaysOff(change: suspend () -> T): Pair<T, Boolean> = lock.withLock {
        val sem = dao.latestSemesterOnce()
        val rows = sem?.let { dao.slotsOnce(it.id) }.orEmpty()
        val before = dao.daysOffOnce().map { it.range }
        val hidden = rows.filter { r -> sem != null && r.toSlot(null).let { it.isLive && it.meets(sem.term) && DaysOff.dates(it, sem.term, before).isEmpty() } }.map { it.id }
        val on = onCalendar(rows)
        val out = change()
        out to sync(on + hidden, gentle = true)
    }

    // ---------- the calendar ----------

    /**
     * Makes the calendar match these slots. Unchanged ones aren't touched. False when a write failed.
     * [gentle]: a class moved in Google keeps its place and only gets its weeks off (§8).
     */
    private suspend fun sync(slotIds: Collection<Long>, gentle: Boolean = false): Boolean {
        val s = c.settings.current()
        val off = dao.daysOffOnce().map { it.range }
        val zone = c.clock.zone()
        var ok = true
        for (id in slotIds) {
            val row = dao.slot(id) ?: continue
            val course = dao.course(row.courseId) ?: continue
            val term = dao.semester(course.semesterId)?.term ?: continue
            val slot = row.toSlot(course)
            val existing = dao.eventByRef(ref(id))
            val e = event(course, slot, term, s, off)
            if (e == null) {
                existing?.let { c.calendarService.removeGradually(listOf(it.id)) }
                continue
            }
            if (existing?.signature == e.signature) continue
            val moved = if (gentle && existing != null) c.calendarService.movedTo(existing)?.atZone(zone) else null
            if (moved != null) {
                val starts = DaysOff.weekly(moved.toLocalDate(), slot.last(term), emptyList()).filter { d -> off.any { d in it } }
                if (!c.calendarService.skip(existing!!, starts.map { it.atTime(moved.toLocalTime()).atZone(zone).toInstant() }, e.signature)) ok = false
                continue
            }
            val start = e.first.atTime(e.start).atZone(zone)
            val draft = EventDraft(
                title = e.title, start = start.toInstant(), end = start.plusMinutes(e.minutes.toLong()).toInstant(),
                colour = e.colour, rrule = ClassRules.rrule(e.last, zone),
                reminderMinutes = e.reminder, syncReminder = true, location = e.room.orEmpty(),
                skip = e.skip.map { it.atTime(e.start).atZone(zone).toInstant() },
            )
            if (c.calendarService.add(draft, OrbitEventKind.CLASS, EventSource.TIMETABLE, ref(id), e.signature) == null) ok = false
        }
        return ok
    }

    /** Null when the class never meets: its weekday doesn't come round, or every week is off. */
    private fun event(course: CourseEntity, slot: ClassSlot, term: Term, s: Settings, off: List<DayRange>): ClassEvent? {
        val dates = DaysOff.dates(slot, term, off)
        if (dates.isEmpty()) return null
        return ClassEvent(
            title = course.title, first = dates.first(), last = slot.last(term), start = slot.start, minutes = slot.minutes,
            room = slot.room, colour = colour(course, s), reminder = s.classReminderMinutes,
            skip = DaysOff.weekly(dates.first(), slot.last(term), emptyList()) - dates.toSet(),
        )
    }

    private fun colour(course: CourseEntity, s: Settings): CalColour = CalColour.ofKey(course.colorKey) ?: ColourPicker.colourFor(ColorKind.CLASS, s.colourMap)

    // ---------- rows ----------

    private suspend fun snapshot(id: Long): ClassUndo {
        val rows = if (id == 0L) emptyList() else dao.slotsOf(id)
        return ClassUndo(id, dao.course(id), rows, onCalendar(rows))
    }

    private suspend fun onCalendar(rows: List<CourseSlotEntity>): Set<Long> = rows.map { it.id }.filter { dao.eventByRef(ref(it)) != null }.toSet()

    /** Events are queued for removal before their rows go, so a killed app can't leave one behind. */
    private suspend fun apply(courseId: Long, ch: SlotChanges) {
        c.calendarService.removeGradually(ch.delete.mapNotNull { dao.eventByRef(ref(it.id))?.id })
        c.db.withTransaction {
            ch.delete.forEach { dao.deleteSlot(it.id) }
            dao.upsertSlots(ch.update.map { it.toRow(courseId) })
            ch.insert.forEach { dao.insertSlot(it.toRow(courseId)) }
        }
    }

    private fun CourseSlotEntity.toSlot(course: CourseEntity?) =
        ClassSlot(id, dayOfWeek, start, durationMin, (room ?: course?.room)?.ifBlank { null }, fromDate, untilDate)

    private fun ClassSlot.toRow(courseId: Long) = CourseSlotEntity(id, courseId, day, start, minutes, room, from, until)

    private fun ref(slotId: Long) = "slot:$slotId"
    private fun slotId(row: OrbitEventEntity) = row.sourceRef?.removePrefix("slot:")?.toLongOrNull()
}
