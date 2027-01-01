package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.Busy
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ClassEvent
import com.gurnoor.orbit.domain.ClassRules
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.DayRange
import com.gurnoor.orbit.domain.DaysOff
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.StudyRhythm
import com.gurnoor.orbit.domain.StudyRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime

val StudyPlanEntity.daySet: Set<Int> get() = (1..7).filter { daysMask shr (it - 1) and 1 == 1 }.toSet()
fun daysMask(days: Set<Int>): Int = days.fold(0) { m, d -> m or (1 shl (d - 1)) }
val StudyPlanEntity.rhythm: StudyRhythm get() = StudyRhythm(minutesLeft, countedAt, firstDay, daySet, start, sessionMin, onDaysOff)

/** One course as the screens see it. [sessions] is the current plan, including ones that have gone by. */
data class StudyCourse(
    val plan: StudyPlanEntity,
    val sessions: List<LocalDate>,
    val minutesLeft: Int,
    val colour: CalColour,
    /** At least one session has begun, also from an earlier plan. */
    val begun: Boolean,
    /** Weekly events the calendar doesn't have, or has in an older form. */
    val pending: Int,
) {
    fun ahead(now: LocalDateTime): List<LocalDate> = sessions.filter { it.atTime(plan.start).isAfter(now) }
}

class StudyUndo internal constructor(internal val planId: Long, internal val plan: StudyPlanEntity?, internal val slots: List<StudySlotEntity>, internal val onCalendar: Set<Long>)
class StudyResult(val undo: StudyUndo, val onCalendar: Boolean)

/**
 * Courses → weekly events (COURSES_SPEC). A live slot (no [StudySlotEntity.untilDate]) is one study day
 * of the current plan; its dates follow from the plan. An ended slot is history and keeps its own dates.
 * Call from a scope that outlives the screen.
 */
class StudyRepository(private val c: AppContainer) {
    private val dao get() = c.db.study()
    private val cal get() = c.db.calendar()
    private val lock = Mutex()

    private suspend fun off(): List<DayRange> = cal.daysOffOnce().map { it.range }

    val courses: Flow<List<StudyCourse>> = combine(dao.plans(), dao.slots(), cal.daysOff(), cal.events(), c.settings.settings) { plans, slots, daysOff, ledger, s ->
        val off = daysOff.map { it.range }
        val now = c.clock.now()
        val signatures = ledger.filter { it.source == EventSource.STUDY && it.id !in s.pendingRemovals }.associate { it.sourceRef to it.signature }
        plans.map { p ->
            val mine = slots.filter { it.planId == p.id }
            val sessions = StudyRules.sessions(p.rhythm, off)
            val pending = mine.count { slot -> val known = ref(slot.id) in signatures
                // History that was deleted in Google stays deleted.
                (slot.untilDate == null || known) && event(p, slot, sessions, off, s)?.let { signatures[ref(slot.id)] != signature(it, p) } ?: false
            }
            StudyCourse(
                p, sessions, StudyRules.minutesLeft(p.rhythm, off, now), colour(p, s),
                begun = mine.any { it.untilDate != null } || StudyRules.begun(sessions, p.start, now).isNotEmpty(), pending = pending,
            )
        }
    }

    suspend fun plan(id: Long): StudyPlanEntity? = dao.plan(id)

    /** Saves a course and lays its sessions out again from now when the rhythm or the hours changed. */
    suspend fun save(new: StudyPlanEntity): StudyResult = lock.withLock {
        val now = c.clock.now()
        val off = off()
        val old = dao.plan(new.id)
        val slots = if (old == null) emptyList() else dao.slotsOf(old.id)
        val undo = StudyUndo(new.id, old, slots, onCalendar(slots))
        val same = old != null && old.rhythm.copy(countedAt = now, minutesLeft = 0) == new.rhythm.copy(countedAt = now, minutesLeft = 0) &&
            StudyRules.minutesLeft(old.rhythm, off, now) == new.minutesLeft
        if (same) {
            dao.updatePlan(new.copy(minutesLeft = old!!.minutesLeft, countedAt = old.countedAt))
            return@withLock StudyResult(undo, sync(slots.filter { it.untilDate == null || it.id in undo.onCalendar }.map { it.id }))
        }
        val row = new.copy(countedAt = now)
        val (free, ended) = if (old == null) emptyList<StudySlotEntity>() to emptyList() else close(old, slots.filter { it.untilDate == null }, off, now)
        // Days that stay keep their event; the rest of the unused ones are given to the new days.
        val left = free.toMutableList()
        val byDay = row.daySet.associateWith { d -> left.firstOrNull { it.dayOfWeek == d }?.also { left.remove(it) } }
        val live = byDay.map { (d, s) -> (s ?: left.removeFirstOrNull())?.copy(dayOfWeek = d) ?: StudySlotEntity(planId = 0, dayOfWeek = d) }
        c.calendarService.removeGradually(left.mapNotNull { cal.eventByRef(ref(it.id))?.id })
        val id = c.db.withTransaction {
            val id = if (old == null) dao.insertPlan(row.copy(id = 0)) else row.id.also { dao.updatePlan(row) }
            dao.upsertSlots(ended)
            left.forEach { dao.deleteSlot(it.id) }
            live.forEach { s -> if (s.id == 0L) dao.insertSlot(s.copy(planId = id)) else dao.upsertSlots(listOf(s)) }
            id
        }
        val ok = sync(dao.slotsOf(id).filter { it.untilDate == null || it.id in undo.onCalendar }.map { it.id })
        StudyResult(StudyUndo(id, old, slots, undo.onCalendar), ok)
    }

    /** Takes the sessions ahead off the calendar. The ones that happened stay, and so does the row they belong to. */
    suspend fun remove(id: Long): StudyResult? = lock.withLock {
        val plan = dao.plan(id) ?: return@withLock null
        val slots = dao.slotsOf(id)
        val undo = StudyUndo(id, plan, slots, onCalendar(slots))
        val (free, ended) = close(plan, slots.filter { it.untilDate == null }, off(), c.clock.now())
        c.calendarService.removeGradually(free.mapNotNull { cal.eventByRef(ref(it.id))?.id })
        c.db.withTransaction {
            dao.upsertSlots(ended)
            free.forEach { dao.deleteSlot(it.id) }
            if (dao.slotsOf(id).isEmpty()) dao.deletePlan(id) else dao.updatePlan(plan.copy(removed = true))
        }
        StudyResult(undo, sync(ended.map { it.id }.filter { it in undo.onCalendar }))
    }

    suspend fun undo(u: StudyUndo): Boolean = lock.withLock {
        val extra = dao.slotsOf(u.planId).filter { r -> u.slots.none { it.id == r.id } }
        c.calendarService.removeGradually(extra.mapNotNull { cal.eventByRef(ref(it.id))?.id })
        c.db.withTransaction {
            extra.forEach { dao.deleteSlot(it.id) }
            if (u.plan != null) dao.upsertPlan(u.plan) else dao.deletePlan(u.planId)
            dao.upsertSlots(u.slots)
        }
        sync(u.onCalendar)
    }

    suspend fun addMissing(): Boolean = lock.withLock {
        val all = dao.plansOnce().flatMap { p -> dao.slotsOf(p.id) }
        val on = onCalendar(all)
        sync(all.filter { it.untilDate == null || it.id in on }.map { it.id })
    }

    /** Runs [change] (which edits the days off), then lets every course flow around them (§3). */
    internal suspend fun <T> withDaysOff(change: suspend () -> T): Pair<T, Boolean> = lock.withLock {
        val before = off()
        val slots = dao.plansOnce().flatMap { p -> dao.slotsOf(p.id).map { p to it } }
        val s = c.settings.current()
        val on = onCalendar(slots.map { it.second })
        // No event because it had no sessions, not because it was deleted in Google.
        val idle = slots.filter { (p, slot) -> slot.untilDate == null && event(p, slot, StudyRules.sessions(p.rhythm, before), before, s) == null }.map { it.second.id }
        val out = change()
        out to sync(on + idle, gentle = true)
    }

    /** Sessions from now on that [range] would move. */
    suspend fun sessionsIn(range: DayRange): Int {
        val off = off(); val now = c.clock.now()
        return dao.plansOnce().filter { !it.onDaysOff }.sumOf { p -> StudyRules.sessions(p.rhythm, off).count { it in range && it.atTime(p.start).isAfter(now) } }
    }

    /** What's in the visible calendars between now and [until], without this course's own sessions. Empty when they can't be read. */
    suspend fun busy(planId: Long, until: LocalDate): List<Busy> {
        val zone = c.clock.zone()
        val own = dao.slotsOf(planId).mapNotNull { cal.eventByRef(ref(it.id))?.calendarEventId }.toSet()
        val to = minOf(until, c.clock.now().toLocalDate().plusYears(1)).plusDays(2).atStartOfDay(zone).toInstant()
        return c.calendarService.timed(c.clock.instant(), to).filter { it.eventId !in own }
            .map { Busy(it.begin.atZone(zone).toLocalDateTime(), it.end.atZone(zone).toLocalDateTime()) }
    }

    // ---------- the calendar ----------

    /** Splits live slots into ones with no session behind them (free to reuse) and ended history. */
    private fun close(p: StudyPlanEntity, live: List<StudySlotEntity>, off: List<DayRange>, now: LocalDateTime): Pair<List<StudySlotEntity>, List<StudySlotEntity>> {
        val done = StudyRules.begun(StudyRules.sessions(p.rhythm, off), p.start, now).groupBy { it.dayOfWeek.value }
        val (met, free) = live.partition { it.dayOfWeek in done }
        return free to met.map { s ->
            val d = done.getValue(s.dayOfWeek)
            s.copy(fromDate = d.first(), untilDate = d.last(), start = p.start, sessionMin = p.sessionMin, onDaysOff = p.onDaysOff)
        }
    }

    /** Null when this study day has no sessions. */
    private fun event(p: StudyPlanEntity, slot: StudySlotEntity, sessions: List<LocalDate>, off: List<DayRange>, s: Settings): ClassEvent? {
        val from = slot.fromDate; val until = slot.untilDate
        val dates = if (from != null && until != null) DaysOff.weekly(from, until, if (slot.onDaysOff) emptyList() else off)
        else if (p.removed) emptyList() else sessions.filter { it.dayOfWeek.value == slot.dayOfWeek }
        if (dates.isEmpty()) return null
        return ClassEvent(
            title = p.name, first = dates.first(), last = dates.last(), start = slot.start ?: p.start, minutes = slot.sessionMin ?: p.sessionMin,
            room = null, colour = colour(p, s), reminder = p.reminderMin, skip = DaysOff.weekly(dates.first(), dates.last(), emptyList()) - dates.toSet(),
        )
    }

    private fun signature(e: ClassEvent, p: StudyPlanEntity) = e.signature + "|" + p.link.orEmpty()

    /** Makes the calendar match these study days. [gentle]: a time moved in Google is kept (§7). False when a write failed. */
    private suspend fun sync(slotIds: Collection<Long>, gentle: Boolean = false): Boolean {
        val s = c.settings.current()
        val off = off()
        val zone = c.clock.zone()
        var ok = true
        for (id in slotIds) {
            val slot = dao.slot(id) ?: continue
            val p = dao.plan(slot.planId) ?: continue
            val existing = cal.eventByRef(ref(id))
            val e = event(p, slot, StudyRules.sessions(p.rhythm, off), off, s)
            if (e == null) {
                existing?.let { c.calendarService.removeGradually(listOf(it.id)) }
                continue
            }
            val sign = signature(e, p)
            if (existing?.signature == sign) continue
            val moved = if (gentle && existing != null) c.calendarService.movedTo(existing)?.atZone(zone) else null
            // Moved to another weekday: days off can't be worked out for it, so it's left as it is.
            if (moved != null && moved.toLocalDate() != existing!!.start.atZone(zone).toLocalDate()) continue
            val time = moved?.toLocalTime() ?: e.start
            fun at(d: LocalDate) = d.atTime(time).atZone(zone)
            val draft = EventDraft(
                title = e.title, start = at(e.first).toInstant(), end = at(e.first).plusMinutes(e.minutes.toLong()).toInstant(),
                colour = e.colour, rrule = ClassRules.rrule(e.last, zone), reminderMinutes = e.reminder, syncReminder = true,
                description = EventDraft.DESCRIPTION + p.link?.let { "\n$it" }.orEmpty(), skip = e.skip.map { at(it).toInstant() },
            )
            val row = c.calendarService.add(draft, OrbitEventKind.BLOCK, EventSource.STUDY, ref(id), sign)
            if (row == null) ok = false
            // Remember Orbit's own time, so the next day off still sees that this one was moved.
            else if (moved != null) cal.updateEvent(row.copy(start = e.first.atTime(e.start).atZone(zone).toInstant()))
        }
        return ok
    }

    private fun colour(p: StudyPlanEntity, s: Settings): CalColour = CalColour.ofKey(p.colorKey) ?: ColourPicker.colourFor(ColorKind.FOCUS, s.colourMap)
    private suspend fun onCalendar(slots: List<StudySlotEntity>): Set<Long> = slots.map { it.id }.filter { cal.eventByRef(ref(it)) != null }.toSet()
    private fun ref(slotId: Long) = "study:$slotId"
}
