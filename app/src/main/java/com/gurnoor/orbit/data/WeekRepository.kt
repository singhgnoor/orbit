package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.CommitmentLoad
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.EverydayBlock
import com.gurnoor.orbit.domain.EverydayOverride
import com.gurnoor.orbit.domain.Fixed
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.PartOfDay
import com.gurnoor.orbit.domain.ReminderRule
import com.gurnoor.orbit.domain.RhythmSession
import com.gurnoor.orbit.domain.RhythmWeek
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.WeekDay
import com.gurnoor.orbit.domain.WeekPlanner
import com.gurnoor.orbit.domain.WeeklyRhythm
import com.gurnoor.orbit.domain.Weeks
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// ---------- the rows, as the planner sees them ----------

val HabitEntity.isWeekly: Boolean get() = timesPerWeek != null

/** Null for a daily rhythm. [times] = what this week was set to, if it was. */
fun HabitEntity.weekly(times: Int? = null): WeeklyRhythm? = timesPerWeek?.let { usual ->
    WeeklyRhythm(
        id, name, times ?: usual, sessionMin ?: DEFAULT_SESSION_MIN,
        Span(windowStart ?: PartOfDay.ANY.from, windowEnd ?: PartOfDay.ANY.to), preferredDays ?: 0,
    )
}

const val DEFAULT_SESSION_MIN = 60

fun List<HabitEntity>.weekly(set: List<WeekRhythmEntity>): List<WeeklyRhythm> {
    val times = set.associate { it.habitId to it.times }
    return mapNotNull { it.weekly(times[it.id]) }
}

fun RhythmSessionEntity.toSession() = RhythmSession(habitId, date, Span(start, start + minutes), id, letGo)

fun EverydayBlockEntity.toBlock() = EverydayBlock(id, name, minutes, windowStart, windowEnd, daysMask, enabled)

/** The everyday blocks that count in a week, without the ones a weekly rhythm stands in for (§3). */
fun List<EverydayBlockEntity>.counting(rhythms: List<WeeklyRhythm>): List<EverydayBlock> {
    val blocks = map { it.toBlock() }
    val out = WeekPlanner.standIns(blocks, rhythms)
    return blocks.filter { it.id !in out }
}

suspend fun OrbitDatabase.everydayFor(date: LocalDate): List<EverydayBlock> =
    shape().everydayOnce().counting(habits().activeOnce().weekly(week().rhythmsOnce(Weeks.start(date))))

fun OrbitDatabase.everydayFlow(date: LocalDate): Flow<List<EverydayBlock>> =
    combine(shape().everyday(), habits().active(), week().rhythms(Weeks.start(date))) { b, h, set -> b.counting(h.weekly(set)) }

// ---------- a week, read ----------

/** One day on Your week. [freeMinutes] null = no calendar access, so there's nothing honest to say. */
data class WeekDayState(val date: LocalDate, val events: List<DayEvent>, val allDay: List<DayEvent>, val rest: Boolean, val freeMinutes: Long?)

data class WeekState(
    val start: LocalDate,
    val habits: List<HabitEntity>,
    /** With this week's numbers. */
    val rhythms: List<WeeklyRhythm>,
    val week: WeekPlanner.Week,
    val days: List<WeekDayState>,
    val lastWeek: List<RhythmSession>,
    val plan: WeekPlanEntity?,
    val canWrite: Boolean,
    /** Sessions still ahead that the calendar doesn't have. */
    val onlyInOrbit: Int,
) {
    val isSet: Boolean get() = plan?.setAt != null
}

/** A weekly rhythm on one day. [times] = this week's number. */
data class RhythmToday(val times: Int, val session: LiveSession?, val week: RhythmWeek)

/** "Gym could go to Thursday 18:00." [old] is saved, [new] only a suggestion. */
data class SessionOffer(val name: String, val old: RhythmSession, val new: RhythmSession)

// ---------- changes ----------

class WeekUndo internal constructor(
    internal val before: List<RhythmSessionEntity>,
    internal val added: List<Long>,
    internal val onCalendar: Set<Long>,
    internal val weeks: List<WeekRow>,
    internal val habit: HabitEntity?,
    internal val block: EverydayBlockEntity?,
) {
    internal class WeekRow(val start: LocalDate, val plan: WeekPlanEntity?, val rhythms: List<WeekRhythmEntity>)
}

/** [onCalendar] false = it's saved in Orbit, but the calendar couldn't take it just now. */
class WeekResult(val undo: WeekUndo, val onCalendar: Boolean) {
    /** Sessions that were ahead are gone. */
    val removed: Boolean get() = undo.before.isNotEmpty()
}

/**
 * Plan your week (ORBIT_4_SPEC): sessions, this week's numbers and their calendar events.
 * Orbit's tables change first, in one go; the calendar follows. Call from a scope that outlives the screen.
 */
class WeekRepository(private val c: AppContainer) {
    private val db get() = c.db
    private val dao get() = c.db.week()
    private val lock = Mutex()

    private fun now(): LocalDateTime = c.clock.now()
    private fun today(): LocalDate = c.clock.today()

    /** Now on today's clock: past midnight it goes on from 1440. */
    private fun nowMinute(): Int = Duration.between(today().atStartOfDay(), now()).toMinutes().toInt()

    /** Once every quarter hour, because suggestions for today start from now. */
    private val quarters: Flow<Int> = flow { while (true) { emit(nowMinute() / 15); delay(60_000L - System.currentTimeMillis() % 60_000L) } }.distinctUntilChanged()

    private data class Rhythms(val habits: List<HabitEntity>, val checks: List<HabitDay>, val rest: Set<LocalDate>)
    private data class Rows(val sessions: List<RhythmSessionEntity>, val set: List<WeekRhythmEntity>, val plan: WeekPlanEntity?)
    private data class Blocks(val everyday: List<EverydayBlockEntity>, val overrides: List<EverydayOverrideEntity>, val tasks: List<TaskEntity>)

    fun week(start: LocalDate): Flow<WeekState> {
        val dates = Weeks.days(start)
        val end = dates.last()
        val dc = c.clock.dayClock()
        return combine(
            c.calendarService.daysFlow(dates),
            combine(db.habits().active(), c.habits.checks(start, end), db.habits().restDaysBetween(start, end)) { h, d, r -> Rhythms(h, d, r.map { it.date }.toSet()) },
            combine(dao.sessions(start.minusWeeks(1), end), dao.rhythms(start), dao.plan(start)) { s, r, p -> Rows(s, r, p) },
            combine(
                db.shape().everyday(), db.shape().overridesBetween(start, end),
                db.tasks().timedInOrbit(c.clock.toInstant(dc.startOf(start)), c.clock.toInstant(dc.endOf(end))),
            ) { e, o, t -> Blocks(e, o, t) },
            combine(c.calendarService.state, db.calendar().refs(), quarters) { st, refs, _ -> st.canWrite to refs.toSet() },
        ) { cal, r, rows, blocks, (canWrite, refs) ->
            val weekly = r.habits.filter { it.isWeekly }
            val rhythms = weekly.weekly(rows.set)
            val ids = weekly.map { it.id }.toSet()
            val (mine, before) = rows.sessions.filter { it.habitId in ids }.map { it.toSession() }.partition { !it.date.isBefore(start) }
            val everyday = blocks.everyday.counting(rhythms)
            val views = cal.views.associateBy { it.date }
            val days = dates.map { d ->
                val view = views.getValue(d)
                val midnight = d.atStartOfDay()
                fun m(t: LocalDateTime) = Duration.between(midnight, t).toMinutes().toInt()
                val o = blocks.overrides.filter { it.date == d }.map { EverydayOverride(it.blockId, it.start, it.skipped) }
                val busy = WeekPlanner.busy(
                    d, view.timed.filter { it.session == null }.map { Fixed(it.event.title, Span(m(it.start.toLocalDateTime()), m(it.end.toLocalDateTime()))) },
                    blocks.tasks.mapNotNull { t ->
                        val s = t.scheduledStart?.let(c.clock::toLocal) ?: return@mapNotNull null
                        val e = t.scheduledEnd?.let(c.clock::toLocal) ?: return@mapNotNull null
                        Span(m(s), m(e)).takeIf { dc.today(s) == d }
                    },
                    mine.filter { it.date == d && !it.letGo }.map { it.span }, everyday, o,
                )
                val free = if (cal.fromCalendar) CommitmentLoad.freeMinutes(CommitmentRepository.load(view, everyday, o), c.clock.zone()) else null
                WeekDay(d, busy, d in r.rest) to WeekDayState(d, view.timed, view.allDay, d in r.rest, free)
            }
            val week = WeekPlanner.Week(
                days.map { it.first }, today(), nowMinute(), mine,
                r.checks.filter { it.habitId in ids }.map { WeekPlanner.Done(it.habitId, it.date) }.toSet(),
            )
            WeekState(
                start, weekly, rhythms, week, days.map { it.second }, before, rows.plan, canWrite,
                onlyInOrbit = rhythms.sumOf { w -> week.ahead(w.id).count { ref(it.id) !in refs } },
            )
        }.flowOn(Dispatchers.Default)
    }

    /** Whether tonight's evening has the "Your week" step. One answer for its bars, its buttons and the way through. */
    val eveningStep: Flow<Boolean> = db.habits().active().map { h -> Weeks.eveningStep(today(), h.any { it.isWeekly }) }.distinctUntilChanged()

    /** How each weekly rhythm stands on [date], by rhythm. Daily ones aren't in it. Cheap: no calendar is read. */
    fun standing(date: LocalDate): Flow<Map<Long, RhythmToday>> {
        val start = Weeks.start(date)
        val days = Weeks.days(start)
        return combine(db.habits().active(), dao.rhythms(start), dao.live(), c.habits.checks(start, days.last())) { h, set, live, checks ->
            val mine = live.filter { it.date in days }
            val week = WeekPlanner.Week(
                days.map { WeekDay(it) }, date, 0, mine.map { RhythmSession(it.habitId, it.date, Span(it.start, it.start + it.minutes), it.id) },
                checks.map { WeekPlanner.Done(it.habitId, it.date) }.toSet(),
            )
            h.weekly(set).associate { r -> r.id to RhythmToday(r.times, mine.firstOrNull { it.habitId == r.id && it.date == date }, WeekPlanner.count(r.id, week)) }
        }.distinctUntilChanged()
    }

    /** Sessions whose day went by, each with another time this week (§2.4). The calendar is only read when there is one. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun offers(date: LocalDate): Flow<List<SessionOffer>> {
        val start = Weeks.start(date)
        return combine(dao.live(), c.habits.checks(start, date)) { live, checks ->
            val done = checks.map { it.habitId to it.date }.toSet()
            live.any { !it.date.isBefore(start) && it.date.isBefore(date) && (it.habitId to it.date) !in done }
        }.distinctUntilChanged().flatMapLatest { any ->
            if (!any) flowOf(emptyList()) else week(start).map { w ->
                WeekPlanner.moves(w.rhythms, w.week).map { (old, new) -> SessionOffer(w.rhythms.first { it.id == old.rhythmId }.name, old, new) }
            }
        }.distinctUntilChanged()
    }

    // ---------- changing it ----------

    /** Remembers how everything it touches was, so one Undo puts it all back. */
    private inner class Change {
        val before = LinkedHashMap<Long, RhythmSessionEntity>()
        val added = ArrayList<Long>()
        val weeks = LinkedHashMap<LocalDate, WeekUndo.WeekRow>()
        var habit: HabitEntity? = null
        var block: EverydayBlockEntity? = null
        /** Unchanged rows whose event needs another look (a new name). */
        val also = LinkedHashSet<Long>()

        suspend fun add(s: RhythmSessionEntity) { added += dao.insertSession(s) }
        suspend fun put(old: RhythmSessionEntity, new: RhythmSessionEntity) { before.putIfAbsent(old.id, old); dao.updateSession(new) }
        suspend fun delete(s: RhythmSessionEntity) { before.putIfAbsent(s.id, s); dao.deleteSession(s) }
        suspend fun week(start: LocalDate) { if (start !in weeks) weeks[start] = WeekUndo.WeekRow(start, dao.planOnce(start), dao.rhythmsOnce(start)) }

        /** From today on and not ticked. What's been stays. */
        suspend fun ahead(habit: Long, until: LocalDate = LocalDate.of(9999, 1, 1)): List<RhythmSessionEntity> {
            val t = today()
            val ticked = db.habits().byId(habit)?.let { c.habits.dayState(it, t).done } == true
            return dao.sessionsOnce(t, until).filter { it.habitId == habit && !(ticked && it.date == t) }
        }
    }

    private suspend fun change(f: suspend Change.() -> Unit): WeekResult = lock.withLock {
        val ch = Change()
        db.withTransaction { ch.f() }
        val had = ch.before.keys.filter { db.calendar().eventByRef(ref(it)) != null }.toSet()
        val ok = sync(ch.before.keys + ch.added + ch.also)
        WeekResult(WeekUndo(ch.before.values.toList(), ch.added, had, ch.weeks.values.toList(), ch.habit, ch.block), ok)
    }

    suspend fun undo(u: WeekUndo): Boolean = lock.withLock {
        db.withTransaction {
            dao.deleteSessions(u.added)
            // The same ids again: their events are found by them.
            dao.putSessions(u.before)
            u.weeks.forEach { w ->
                if (w.plan == null) dao.deletePlan(w.start) else dao.upsertPlan(w.plan)
                dao.deleteRhythms(w.start)
                w.rhythms.forEach { dao.upsertRhythm(it) }
            }
            u.habit?.let { db.habits().update(it) }
            u.block?.let { db.shape().updateEveryday(it) }
        }
        // Its event only came with the change that's being undone.
        c.calendarService.removeGradually((u.before.map { it.id } - u.onCalendar).mapNotNull { db.calendar().eventByRef(ref(it))?.id })
        val renamed = u.habit?.let { h -> dao.sessionsOnce(today(), LocalDate.of(9999, 1, 1)).filter { it.habitId == h.id && db.calendar().eventByRef(ref(it.id)) != null }.map { it.id } }.orEmpty()
        sync(u.added + u.onCalendar + renamed)
    }

    /** "Set the week": saves exactly [sessions], as they were on screen, and what each rhythm's number was. */
    suspend fun set(weekStart: LocalDate, sessions: List<RhythmSession>): WeekResult = change {
        week(weekStart)
        val numbers = db.habits().activeOnce().weekly(dao.rhythmsOnce(weekStart))
        numbers.forEach { dao.upsertRhythm(WeekRhythmEntity(weekStart, it.id, it.times)) }
        dao.upsertPlan(WeekPlanEntity(weekStart, setAt = now()))
        val there = dao.sessionsOnce(weekStart, weekStart.plusDays(6)).map { it.habitId to it.date }.toMutableSet()
        // One a day, also when it's tapped twice.
        sessions.filter { s -> numbers.any { it.id == s.rhythmId } && there.add(s.rhythmId to s.date) }
            .forEach { add(RhythmSessionEntity(habitId = it.rhythmId, date = it.date, start = it.span.start, minutes = it.span.minutes)) }
    }

    /** "Not this week" on Sunday: nothing is asked again, and nothing else changes. */
    suspend fun skip(weekStart: LocalDate) {
        val old = dao.planOnce(weekStart)
        if (old?.setAt == null) dao.upsertPlan((old ?: WeekPlanEntity(weekStart)).copy(skippedAt = now()))
    }

    /** False when that day already has this rhythm: then nothing moves. */
    suspend fun canMove(id: Long, date: LocalDate): Boolean {
        val s = dao.session(id) ?: return false
        if (s.date == date) return true
        if (date.isBefore(today())) return false
        val h = db.habits().byId(s.habitId) ?: return false
        return dao.sessionsOnce(date, date).none { it.habitId == s.habitId } && !c.habits.dayState(h, date).done
    }

    suspend fun move(id: Long, date: LocalDate, start: Int, minutes: Int? = null): WeekResult? {
        if (!canMove(id, date)) return null
        return change { dao.session(id)?.let { put(it, it.copy(date = date, start = start, minutes = minutes ?: it.minutes, letGo = false)) } }
    }

    /** Not offered another time this week. */
    suspend fun letGo(id: Long): WeekResult = change { dao.session(id)?.let { put(it, it.copy(letGo = true)) } }

    suspend fun remove(id: Long): WeekResult = change { dao.session(id)?.let { delete(it) } }

    /** "Only twice this week". What already has a place keeps it; 0 takes this week's remaining ones away. */
    suspend fun setTimes(weekStart: LocalDate, habitId: Long, times: Int): WeekResult = change {
        week(weekStart)
        dao.upsertRhythm(WeekRhythmEntity(weekStart, habitId, times.coerceIn(0, 7)))
        if (times <= 0) ahead(habitId, weekStart.plusDays(6)).filter { !it.date.isBefore(weekStart) }.forEach { delete(it) }
    }

    /** "One fewer this week": the number goes down, and so does [session] if it was already saved. */
    suspend fun oneFewer(weekStart: LocalDate, habitId: Long, session: Long?): WeekResult = change {
        week(weekStart)
        val r = db.habits().activeOnce().weekly(dao.rhythmsOnce(weekStart)).firstOrNull { it.id == habitId } ?: return@change
        dao.upsertRhythm(WeekRhythmEntity(weekStart, habitId, (r.times - 1).coerceAtLeast(0)))
        session?.let { dao.session(it) }?.let { delete(it) }
    }

    /** Saves a rhythm. Back to every day = no sessions any more; a new name follows onto the calendar. */
    suspend fun saveRhythm(h: HabitEntity): WeekResult = change {
        val old = if (h.id == 0L) null else db.habits().byId(h.id)
        habit = old
        if (old == null) { db.habits().insert(h); return@change }
        db.habits().update(h)
        if (old.isWeekly && !h.isWeekly) ahead(h.id).forEach { delete(it) }
        else if (h.isWeekly && old.name != h.name) ahead(h.id).filter { db.calendar().eventByRef(ref(it.id)) != null }.forEach { also += it.id }
    }

    /** Put away: its history stays, the sessions ahead go. The only way a rhythm is archived. */
    suspend fun putAway(h: HabitEntity): WeekResult = change {
        val old = db.habits().byId(h.id) ?: return@change
        habit = old
        ahead(h.id).forEach { delete(it) }
        db.habits().update(old.copy(archived = true))
    }

    /** The everyday block hands over to the weekly rhythm of the same name. Switched off, not deleted. */
    suspend fun handOver(b: EverydayBlockEntity): WeekResult = change { block = b; db.shape().updateEveryday(b.copy(enabled = false)) }

    /** Sessions set without a calendar, or refused by it: only from a tap. */
    suspend fun addMissing(weekStart: LocalDate): Boolean = lock.withLock {
        val from = maxOf(weekStart, today())
        sync(dao.liveOnce().filter { !it.date.isBefore(from) && !it.date.isAfter(weekStart.plusDays(6)) && db.calendar().eventByRef(ref(it.id)) == null }.map { it.id })
    }

    // ---------- the calendar ----------

    /** Makes each session's event match it. True when the calendar has what it should, or there is no calendar. */
    private suspend fun sync(ids: Collection<Long>): Boolean {
        if (ids.isEmpty()) return true
        val live = dao.liveOnce().associateBy { it.id }
        val (stay, gone) = ids.distinct().partition { it in live }
        c.calendarService.removeGradually(gone.mapNotNull { db.calendar().eventByRef(ref(it))?.id })
        if (stay.isEmpty() || !c.calendarService.state.first().canWrite) return true
        val s = c.settings.current()
        val colour = ColourPicker.colourFor(ColorKind.PERSONAL, s.colourMap)
        return stay.map { id ->
            val x = live.getValue(id)
            val from = c.clock.toInstant(x.date.atStartOfDay().plusMinutes(x.start.toLong()))
            val to = c.clock.toInstant(x.date.atStartOfDay().plusMinutes((x.start + x.minutes).toLong()))
            val draft = EventDraft(x.name, from, to, colour = colour, reminderMinutes = ReminderRule.minutes(false, false, EventSource.RHYTHM, s.fallbackReminderMinutes))
            c.calendarService.add(draft, OrbitEventKind.BLOCK, EventSource.RHYTHM, ref(id)) != null
        }.all { it }
    }

    private fun ref(id: Long) = "$REF$id"

    companion object { const val REF = "rhythm:" }
}
