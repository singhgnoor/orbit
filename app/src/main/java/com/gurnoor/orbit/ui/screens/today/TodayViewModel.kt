package com.gurnoor.orbit.ui.screens.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CalendarState
import com.gurnoor.orbit.data.DayPlanEntity
import com.gurnoor.orbit.data.DayPlanner
import com.gurnoor.orbit.data.DropEventEntity
import com.gurnoor.orbit.data.DumpItemEntity
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.LiveSession
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.data.PlannedDay
import com.gurnoor.orbit.data.SessionOffer
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.ReminderRule
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.XpRules
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One calendar event, already formatted for the Up next list. */
data class EventLine(val time: String, val title: String, val meta: String?)

data class TodaySession(val habit: HabitEntity, val session: LiveSession, val done: Boolean)

data class TodayUi(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val now: LocalDateTime = LocalDateTime.now(),
    val name: String = "",
    val lifetimeXp: Int = 0,
    val plannedDays: Int = 0,
    val plan: DayPlanEntity? = null,
    val tasks: List<TaskEntity> = emptyList(),
    val drop: DropEventEntity? = null,
    val inbox: List<DumpItemEntity> = emptyList(),
    val openTasks: List<TaskEntity> = emptyList(),
    val freshDismissed: Boolean = false,
    val events: List<EventLine>? = null,
    /** Planned on the day itself (Pick one thing) rather than the night before. */
    val pickedToday: Boolean = false,
    /** Today's log is sealed (hides "Close the day when you're ready →"). */
    val sealed: Boolean = false,
    val logEveningFrom: Int = 17 * 60,
    val dayStartMinutes: Int = 4 * 60,
    /** Weekly rhythms with a place today (ORBIT_4_SPEC §3). */
    val sessions: List<TodaySession> = emptyList(),
    /** One at a time: a session whose day went by, and where it could go. */
    val offer: SessionOffer? = null,
) {
    /** After 17:00 (or after midnight before the boundary), until the day is sealed. Never a badge. */
    val showCloseDay: Boolean get() {
        val m = now.hour * 60 + now.minute
        return !sealed && (m >= logEveningFrom || m < dayStartMinutes)
    }
    val planned: Boolean get() = plan?.setAt != null
    val bigThree: List<TaskEntity> get() = tasks.filter { it.slot != null }
    val extras: List<TaskEntity> get() = tasks.filter { it.slot == null }
    val doneCount: Int get() = bigThree.count { it.status == TaskStatus.DONE }
    val anyDoneToday: Boolean get() = tasks.any { it.status == TaskStatus.DONE }
    val level: XpRules.LevelProgress get() = XpRules.progress(lifetimeXp)
}

private data class DayData(val plan: DayPlanEntity?, val tasks: List<TaskEntity>, val drop: DropEventEntity?, val sealed: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(private val c: AppContainer, events: Flow<List<EventLine>?>) : ViewModel() {

    /** Bumped on resume so a 04:00 crossing re-keys every query to the new day. */
    private val day = MutableStateFlow(c.clock.today())

    private val dayData = day.flatMapLatest { d ->
        combine(c.plans.plan(d), c.tasks.plannedFor(d), c.drops.drop(d), c.log.mood(d)) { plan, tasks, drop, mood ->
            DayData(plan, tasks, drop, mood?.sealedAt != null)
        }
    }

    private val rhythms = day.flatMapLatest { d ->
        combine(c.habits.habits, c.week.standing(d), c.habits.checks(d, d), c.week.offers(d)) { habits, standing, checks, offers ->
            val done = checks.map { it.habitId }.toSet()
            habits.mapNotNull { h -> standing[h.id]?.session?.let { TodaySession(h, it, h.id in done) } }.sortedBy { it.session.start } to offers.firstOrNull()
        }
    }

    private val totals = combine(c.xp.lifetime, c.plans.plannedDays, c.settings.settings) { xp, days, s -> Triple(xp, days, s) }

    val ui: StateFlow<TodayUi> = combine(day, dayData, totals, c.dump.inbox, combine(day.flatMapLatest { c.tasks.candidatesFor(it) }, events, rhythms) { a, b, r -> Triple(a, b, r) }) { d, data, tot, inbox, extra ->
        val (plan, tasks, drop, sealed) = data
        val (xp, days, s) = tot
        TodayUi(
            loaded = true,
            today = d,
            now = c.clock.now(),
            name = s.name,
            lifetimeXp = xp,
            plannedDays = days,
            plan = plan,
            tasks = tasks,
            drop = drop,
            inbox = inbox,
            openTasks = extra.first,
            freshDismissed = s.freshStartDismissed == d,
            events = extra.second,
            pickedToday = plan?.setAt?.let { !it.isBefore(c.clock.dayClock().startOf(d)) } == true,
            sealed = sealed,
            logEveningFrom = s.logEveningFrom,
            dayStartMinutes = s.dayStartMinutes,
            sessions = extra.third.first,
            offer = extra.third.second,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi())

    // ---------- Your day · today (CALENDAR_SPEC 6.5) ----------

    /** Ticks on each minute boundary so the now line moves (CM5) without re-querying the provider. */
    private val minute: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    val calendarState: StateFlow<CalendarState?> = c.calendarService.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val dayPlan: StateFlow<PlannedDay?> = day.flatMapLatest { d ->
        combine(
            c.calendarService.day(d),
            c.contests.cache,
            c.db.calendar().refs(),
            combine(c.settings.settings, c.calendarService.state) { s, st -> s to st },
            minute,
        ) { view, cache, refs, pair, _ ->
            val (s, st) = pair
            view?.let {
                val zone = c.clock.zone()
                DayPlanner.plan(
                    view = it,
                    dayStart = c.clock.dayClock().startOf(d).atZone(zone),
                    slots = emptyList(),
                    contests = if (st.canWrite) cache else emptyList(),
                    addedRefs = refs.toSet(),
                    suggestContests = s.suggestContests,
                    divisions = s.contestDivisions,
                    defaultBlockMinutes = s.defaultBlockMinutes,
                    now = c.clock.instant(),
                    zone = zone,
                    showNow = true,
                )
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun addContest(contest: ContestFeed.Contest) = viewModelScope.launch {
        val s = c.settings.current()
        c.calendarService.add(
            EventDraft(
                contest.name, contest.startAt, contest.endAt,
                colour = ColourPicker.colourFor(ColorKind.CONTEST, s.colourMap),
                reminderMinutes = ReminderRule.minutes(false, false, EventSource.CONTEST, s.fallbackReminderMinutes),
            ),
            OrbitEventKind.CONTEST, EventSource.CONTEST, contest.ref,
        )
    }

    fun dismissContest(contest: ContestFeed.Contest) = viewModelScope.launch { c.contests.dismiss(contest.id) }

    fun refreshDay() {
        viewModelScope.launch {
            c.rollover()
            day.value = c.clock.today()
        }
    }

    private fun changed() = c.scope.launch { OrbitWidgetUpdater.update(c.appContext) }

    fun toggle(task: TaskEntity) = viewModelScope.launch { c.tasks.toggle(task); changed() }
    fun edit(task: TaskEntity, title: String, note: String, size: com.gurnoor.orbit.domain.TaskSize? = null, commitmentId: Long? = task.commitmentId, weekOf: java.time.LocalDate? = task.weekOf) =
        viewModelScope.launch { c.tasks.edit(task, title, note, size, commitmentId); if (weekOf != task.weekOf) c.tasks.setWeek(task.id, weekOf); changed() }

    /** 3.1 "Part of": what a task can belong to. */
    val commitments = c.commitments.active.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _undo = MutableStateFlow<com.gurnoor.orbit.ui.UndoLine?>(null)
    val undo: StateFlow<com.gurnoor.orbit.ui.UndoLine?> = _undo
    fun undoLast() { val u = _undo.value ?: return; _undo.value = null; c.scope.launch { u.undo(); changed() } }
    fun undoGone() { _undo.value = null }

    /** "Let it go" (Orbit 3 §7.1): off every list, kept in history. Undo puts it back exactly. */
    fun letGo(task: TaskEntity) = viewModelScope.launch {
        val original = c.db.tasks().byId(task.id) ?: return@launch
        if (original.calendarEventId != null || original.scheduledStart != null) c.calendarService.removeByRef("task:${original.id}")
        c.tasks.letGo(original)
        changed()
        val restored = original.copy(calendarEventId = null, scheduledStart = null, scheduledEnd = null)
        _undo.value = com.gurnoor.orbit.ui.UndoLine(com.gurnoor.orbit.R.string.task_snack_let_go) { c.tasks.restore(restored) }
    }

    /** The normal check-in, the same one as on the Log. */
    fun toggleSession(s: TodaySession) = viewModelScope.launch { c.habits.toggle(s.habit, day.value); changed() }

    // In the app's scope: leaving Today never stops a calendar write halfway.
    fun moveSession(o: SessionOffer) = c.scope.launch {
        val r = c.week.move(o.old.id, o.new.date, o.new.span.start) ?: return@launch
        _undo.value = com.gurnoor.orbit.ui.UndoLine(com.gurnoor.orbit.R.string.week_snack_moved) { c.week.undo(r.undo) }
    }
    fun letSessionGo(o: SessionOffer) = c.scope.launch {
        val r = c.week.letGo(o.old.id)
        _undo.value = com.gurnoor.orbit.ui.UndoLine(com.gurnoor.orbit.R.string.week_snack_let_go) { c.week.undo(r.undo) }
    }

    /** §4.3 note on a Quick task in the Big 3. */
    fun moveToQuickOnes(task: TaskEntity) = viewModelScope.launch { c.tasks.moveOutOfBigThree(task.id); changed() }
    fun keepInBigThree(task: TaskEntity) = viewModelScope.launch { c.tasks.keepInBigThree(task.id) }
    fun moveToTomorrow(task: TaskEntity) = viewModelScope.launch { c.tasks.moveToTomorrow(task); changed() }
    fun completeThought(item: DumpItemEntity) = viewModelScope.launch { c.tasks.completeDumpItem(item); changed() }

    /** Quick add to today, outside the Big 3 (never pressures the plan). */
    fun addToday(title: String, size: com.gurnoor.orbit.domain.TaskSize? = null) {
        if (title.isBlank()) return
        viewModelScope.launch { c.tasks.add(title, plannedFor = day.value, size = size); changed() }
    }

    fun takeAsItComes() = viewModelScope.launch { c.settings.update { it.copy(freshStartDismissed = day.value) } }

    /** "Pick one thing": a one-item plan for today. */
    fun pickOne(pick: PlanPick) = viewModelScope.launch {
        c.plans.setPlan(day.value, Energy.LIGHT, listOf(pick))
        NudgeEngine.reschedule(c.appContext, c)
        changed()
    }
}
