package com.gurnoor.orbit.ui.week

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.data.WeekResult
import com.gurnoor.orbit.data.WeekState
import com.gurnoor.orbit.domain.RhythmSession
import com.gurnoor.orbit.domain.RhythmWeek
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.WeekPlanner
import com.gurnoor.orbit.domain.WeeklyRhythm
import com.gurnoor.orbit.domain.Weeks
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How a session stands on its day. PASSED gets no mark and no word: it's only quieter (ORBIT_4_SPEC §2.4). */
enum class ItemKind { DONE, PLANNED, PASSED, SUGGESTED }

/** One rhythm on one day. [session] null = a check-in without a session. */
data class WeekItem(
    val rhythm: WeeklyRhythm,
    val date: LocalDate,
    val kind: ItemKind,
    val session: RhythmSession? = null,
    /** Something else is on at that time. Only a note. */
    val meets: Boolean = false,
) {
    val key: String get() = "${rhythm.id}:$date"
    /** Where it may be dragged from: its place isn't history yet. */
    val movable: Boolean get() = session != null && (kind == ItemKind.PLANNED || kind == ItemKind.SUGGESTED)
}

data class RhythmLine(
    val rhythm: WeeklyRhythm,
    val week: RhythmWeek,
    val usual: Int,
    /** "3 fit this week": set only when the week has no room for all of them. */
    val fit: Int?,
)

data class WeekUi(
    val state: WeekState,
    /** Dashed: nothing of it is saved yet. */
    val shown: List<RhythmSession>,
    val items: Map<LocalDate, List<WeekItem>>,
    val lines: List<RhythmLine>,
    val today: LocalDate,
    val drafted: Boolean,
    val everyday: List<EverydayBlockEntity>,
    /** "Sometime this week": tasks with no day, and the ones that got one. */
    val things: List<TaskEntity> = emptyList(),
) {
    val canCopy: Boolean get() = shown.isNotEmpty() && state.lastWeek.any { !it.letGo }
    fun rhythm(id: Long): WeeklyRhythm? = state.rhythms.firstOrNull { it.id == id }
    /** Everything with a place except [except]: what a moved session has to fit around. */
    fun others(except: RhythmSession?): List<RhythmSession> =
        (state.week.sessions.filter { !it.letGo } + shown).filter { it != except }

    /** Where [item] may go, its own day included. */
    fun days(item: WeekItem): List<LocalDate> {
        val s = item.session ?: return emptyList()
        val week = state.week.copy(sessions = state.week.sessions - s)
        return state.days.map { it.date }.filter { WeekPlanner.canHold(item.rhythm.id, it, week, shown - s) }
    }

    fun timeOn(item: WeekItem, date: LocalDate, wanted: Int, minutes: Int): Span =
        WeekPlanner.timeOn(item.rhythm, date, wanted, minutes, state.week, others(item.session))

    fun meets(item: WeekItem, date: LocalDate, span: Span): Boolean =
        WeekPlanner.meets(RhythmSession(item.rhythm.id, date, span), state.week, others(item.session))
}

fun weekUi(state: WeekState, draft: List<RhythmSession>, everyday: List<EverydayBlockEntity>): WeekUi {
    val w = state.week
    val shown = WeekPlanner.shown(state.rhythms, w, draft)
    val placed = w.sessions.filter { !it.letGo } + shown
    val items = state.days.associate { d ->
        d.date to state.rhythms.mapNotNull { r ->
            val saved = w.sessions.firstOrNull { it.rhythmId == r.id && it.date == d.date && !it.letGo }
            val dashed = shown.firstOrNull { it.rhythmId == r.id && it.date == d.date }
            val kind = when {
                d.date in w.doneDates(r.id) -> ItemKind.DONE
                saved != null -> if (d.date.isBefore(w.today)) ItemKind.PASSED else ItemKind.PLANNED
                dashed != null -> ItemKind.SUGGESTED
                else -> return@mapNotNull null
            }
            val s = saved ?: dashed
            WeekItem(r, d.date, kind, s, meets = s != null && (kind == ItemKind.PLANNED || kind == ItemKind.SUGGESTED) && WeekPlanner.meets(s, w, placed - s))
        }.sortedBy { it.session?.span?.start ?: 0 }
    }
    val lines = state.rhythms.map { r ->
        val n = WeekPlanner.count(r.id, w)
        val dashed = shown.count { it.rhythmId == r.id }
        RhythmLine(r, n, state.habits.first { it.id == r.id }.timesPerWeek ?: r.times, (n.done + n.planned + dashed).takeIf { dashed < WeekPlanner.toPlace(r, w) })
    }
    return WeekUi(state, shown, items, lines, w.today, draft.isNotEmpty(), everyday)
}

/** W1 · Your week. It opens on the week to plan (on Sunday the coming one), or on this one when [current]. */
@OptIn(ExperimentalCoroutinesApi::class)
class WeekViewModel(private val c: AppContainer, current: Boolean = false) : ViewModel() {
    private var today = c.clock.today()
    private val start = MutableStateFlow(if (current) Weeks.start(today) else Weeks.toPlan(today))

    /** Dashed sessions I've touched, or copied from last week. Empty = only suggestions. */
    private val draft = MutableStateFlow<List<RhythmSession>>(emptyList())

    val ui: StateFlow<WeekUi?> = combine(start.flatMapLatest { c.week.week(it) }, draft, c.db.shape().everyday(), start.flatMapLatest { c.tasks.forWeek(it) }) { s, d, e, t -> weekUi(s, d, e).copy(things = t) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** On resume: calendar access may have changed, and after 04:00 it's another day. */
    fun refresh() {
        c.calendarService.refreshAccess()
        c.calendarService.resumeRemovals()
        val now = c.clock.today()
        if (now != today) { today = now; show(Weeks.toPlan(now)) }
    }

    fun show(week: LocalDate) { if (week != start.value) { draft.value = emptyList(); start.value = week } }
    val thisWeek: LocalDate get() = Weeks.start(today)

    // ---------- dashed sessions: nothing is saved ----------

    fun sameAsLastWeek() { ui.value?.let { draft.value = WeekPlanner.sameAsLastWeek(it.state.rhythms, it.state.lastWeek, it.state.week) } }
    fun suggestAgain() { draft.value = emptyList() }

    /** A drag or "Move to Friday": the same time if it's free there, else the nearest one. */
    fun moveTo(item: WeekItem, date: LocalDate) {
        val u = ui.value ?: return
        val s = item.session ?: return
        if (date == s.date || date !in u.days(item)) return
        place(item, date, u.timeOn(item, date, s.span.start, s.span.minutes))
    }

    /** An exact day and time, kept as it is also when something else is on. */
    fun place(item: WeekItem, date: LocalDate, span: Span) {
        val u = ui.value ?: return
        val s = item.session ?: return
        if (date !in u.days(item) || (date == s.date && span == s.span)) return
        if (s.id == 0L) {
            // What's on screen stays: only the one I moved changes.
            draft.value = u.shown.map { if (it == s) it.copy(date = date, span = span) else it }
        } else save(R.string.week_snack_moved) { c.week.move(s.id, date, span.start, span.minutes) }
    }

    // ---------- saved at once ----------

    // In the app's scope: leaving the screen never stops a calendar write halfway.
    private fun save(text: Int, f: suspend () -> WeekResult?) = c.scope.launch {
        val r = f() ?: return@launch
        WeekSnack.state.value = WeekSnack.Msg(if (r.onCalendar) text else R.string.week_snack_trouble) { c.week.undo(r.undo) }
    }

    /** Saves exactly what's dashed on screen. */
    fun set() {
        val u = ui.value ?: return
        val sessions = u.shown
        save(R.string.week_snack_set) { c.week.set(u.state.start, sessions).also { draft.value = emptyList() } }
    }

    fun setTimes(rhythm: Long, n: Int) { val u = ui.value ?: return; save(R.string.week_snack_number) { c.week.setTimes(u.state.start, rhythm, n) } }
    fun oneFewer(item: WeekItem) {
        val u = ui.value ?: return
        val s = item.session ?: return
        val times = WeekPlanner.oneFewer(item.rhythm, s, u.state.week, u.shown)
        // The others on screen stay where they are.
        if (s.id == 0L) draft.value = u.shown - s
        save(R.string.week_snack_number) { c.week.oneFewer(u.state.start, item.rhythm.id, times, s.id.takeIf { it != 0L }) }
    }
    fun letGo(item: WeekItem) { item.session?.takeIf { it.id != 0L }?.let { s -> save(R.string.week_snack_let_go) { c.week.letGo(s.id) } } }

    /** "Not this week" in Sunday's evening: nothing else changes. */
    fun skip() { val u = ui.value ?: return; c.scope.launch { c.week.skip(u.state.start) } }

    // ---------- this week's things ----------

    private fun changed() = c.scope.launch { OrbitWidgetUpdater.update(c.appContext) }
    fun addThing(title: String) { val u = ui.value ?: return; if (title.isNotBlank()) c.scope.launch { c.tasks.add(title, weekOf = u.state.start) } }
    fun toggleThing(t: TaskEntity) = c.scope.launch { c.tasks.toggle(t); changed() }
    fun anyWeek(t: TaskEntity) = c.scope.launch {
        c.tasks.setWeek(t.id, null)
        WeekSnack.state.value = WeekSnack.Msg(R.string.week_snack_any) { c.tasks.setWeek(t.id, t.weekOf) }
    }

    fun addMissing() {
        val u = ui.value ?: return
        c.scope.launch { WeekSnack.state.value = WeekSnack.Msg(if (c.week.addMissing(u.state.start)) R.string.week_snack_added else R.string.week_snack_trouble, null) }
    }

    fun saveRhythm(h: HabitEntity) = c.scope.launch {
        c.saveRhythm(if (h.id == 0L) h.copy(order = c.db.habits().activeOnce().size, icon = "target") else h)
    }
    fun putAway(h: HabitEntity) = c.putRhythmAway(h)
    fun handOver(b: EverydayBlockEntity) = c.handOver(b)
    fun undo(u: suspend () -> Unit) = c.scope.launch { u() }
}
