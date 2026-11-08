package com.gurnoor.orbit.ui.screens.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DumpItemEntity
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.PlanSizing
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import com.gurnoor.orbit.data.Big3Slot
import com.gurnoor.orbit.data.CalendarState
import com.gurnoor.orbit.data.DayPlanner
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.data.PlannedDay
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.ReminderRule
import com.gurnoor.orbit.domain.SlotSuggester
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.Triage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalTime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A row the user can pick into a slot. */
data class Candidate(
    val key: String,
    val title: String,
    val pick: PlanPick,
    val task: TaskEntity? = null,
    val dump: DumpItemEntity? = null,
)

data class PlanUi(
    val forToday: Boolean,
    val date: LocalDate,
    val energy: Energy,
    val step: Int,
    val slots: List<Candidate?>,
    val candidates: List<Candidate>,
    val ready: Boolean,
) {
    val size: PlanSizing.Size get() = PlanSizing.sizeFor(energy)
    val pickedKeys: Set<String> get() = slots.filterNotNull().map { it.key }.toSet()
}

class PlanViewModel(private val c: AppContainer, private val forToday: Boolean) : ViewModel() {

    private val date: LocalDate = if (forToday) c.clock.today() else c.clock.tomorrow()
    private val energy = MutableStateFlow(Energy.STEADY)
    private val step = MutableStateFlow(1)
    private val slots = MutableStateFlow<List<Candidate?>>(listOf(null, null, null))
    private val ready = MutableStateFlow(false)

    /** Planned-for-this-date tasks + unscheduled open tasks + untriaged thoughts. */
    private val candidates = combine(c.tasks.plannedFor(date), c.tasks.candidates, c.dump.inbox) { planned, open, inbox ->
        val tasks = (planned.filter { it.status == TaskStatus.OPEN } + open).distinctBy { it.id }
        tasks.map { Candidate("t${it.id}", it.title, PlanPick.Existing(it.id), task = it) } +
            inbox.map { Candidate("d${it.id}", it.text, PlanPick.FromDump(it.id), dump = it) }
    }

    // ---------- Your day (CALENDAR_SPEC 6.4) ----------

    val calendarState: StateFlow<CalendarState?> = c.calendarService.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val big3Slots: Flow<List<Big3Slot>> = slots.map { list ->
        list.mapIndexedNotNull { i, cand -> cand?.let { Big3Slot(i, it.taskIdOrNull(), it.title) } }
    }

    /** Null = no calendar access (the section hides). */
    val day: StateFlow<PlannedDay?> = combine(
        c.calendarService.dayFlow { date },
        big3Slots,
        c.contests.cache,
        c.db.calendar().refs(),
        combine(c.settings.settings, c.calendarService.state) { s, st -> s to st },
    ) { view, sl, cache, refs, pair ->
        val (s, st) = pair
        view?.let {
            val zone = c.clock.zone()
            // Suggestions are write offers: hidden until there's an Orbit calendar to write to.
            val pd = DayPlanner.plan(
                view = it,
                dayStart = c.clock.dayClock().startOf(date).atZone(zone),
                slots = sl,
                contests = if (st.canWrite) cache else emptyList(),
                addedRefs = refs.toSet(),
                suggestContests = s.suggestContests,
                divisions = s.contestDivisions,
                defaultBlockMinutes = s.defaultBlockMinutes,
                now = c.clock.instant(),
                zone = zone,
                showNow = forToday,
            )
            if (st.canWrite) pd else pd.copy(big3Suggestions = emptyMap())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val writeLock = Mutex()

    private fun Candidate.taskIdOrNull(): Long? = task?.id ?: (pick as? PlanPick.Existing)?.taskId

    /** The task id when this pick currently owns an Orbit event. */
    private fun Candidate.scheduledTaskId(): Long? = taskIdOrNull()?.takeIf { id ->
        task?.calendarEventId != null || day.value?.view?.timed?.any { it.ledger?.sourceRef == "task:$id" } == true
    }

    /** Turns the slot's pick into a real task (dump → task, new text → task) so it can own a time. */
    private suspend fun ensureTask(index: Int): TaskEntity? {
        val cand = slots.value.getOrNull(index) ?: return null
        val task = when (val pick = cand.pick) {
            is PlanPick.Existing -> c.db.tasks().byId(pick.taskId)
            is PlanPick.FromDump -> c.db.dump().byId(pick.dumpId)?.let { item ->
                val id = c.db.tasks().insert(TaskEntity(title = item.text, source = TaskSource.DUMP, createdAt = item.createdAt, suggestNext = true))
                c.db.dump().update(item.copy(triagedTo = Triage.TOMORROW))
                c.db.tasks().byId(id)
            }
            is PlanPick.NewText -> c.db.tasks().byId(c.db.tasks().insert(TaskEntity(title = pick.text, createdAt = c.clock.now(), suggestNext = true)))
        } ?: return null
        slots.update { l -> l.toMutableList().also { it[index] = Candidate("t${task.id}", cand.title, PlanPick.Existing(task.id), task = task) } }
        return task
    }

    /** Tap "+ Add" or the slot's "Suggested 17:00": a Sage Orbit event, and the task gets its time. */
    fun acceptSuggestion(index: Int) {
        val iv = day.value?.big3Suggestions?.get(index) ?: return
        schedule(index, iv)
    }

    /** "Give it a time" with an explicit start (time picker). */
    fun scheduleAt(index: Int, minutes: Int) = viewModelScope.launch {
        val title = slots.value.getOrNull(index)?.title ?: return@launch
        val zone = c.clock.zone()
        val start = c.clock.dayClock().at(date, LocalTime.of(minutes / 60, minutes % 60)).atZone(zone)
        val len = SlotSuggester.minutesFor(title, c.settings.current().defaultBlockMinutes).toLong()
        scheduleNow(index, Interval(start, start.plusMinutes(len)))
    }

    private fun schedule(index: Int, iv: Interval) = viewModelScope.launch { scheduleNow(index, iv) }

    private suspend fun scheduleNow(index: Int, iv: Interval) = writeLock.withLock {
        val task = ensureTask(index) ?: return@withLock
        val s = c.settings.current()
        val draft = EventDraft(
            title = "${index + 1} · ${task.title}",
            start = iv.start.toInstant(), end = iv.end.toInstant(),
            colour = ColourPicker.big3(s.colourMap),
            reminderMinutes = ReminderRule.minutes(false, false, EventSource.BIG3, s.fallbackReminderMinutes),
        )
        val row = c.calendarService.add(draft, OrbitEventKind.BLOCK, EventSource.BIG3, "task:${task.id}") ?: return@withLock
        c.db.tasks().byId(task.id)?.let { t ->
            val updated = t.copy(calendarEventId = row.calendarEventId, scheduledStart = row.start, scheduledEnd = row.end)
            c.db.tasks().update(updated)
            slots.update { l -> l.map { cand -> if (cand?.taskIdOrNull() == t.id) cand.copy(task = updated) else cand } }
        }
    }

    /** "Remove time": deletes its Orbit event; the task stays in its slot. */
    fun removeTime(index: Int) = viewModelScope.launch {
        val id = slots.value.getOrNull(index)?.taskIdOrNull() ?: return@launch
        unschedule(id)
    }

    private suspend fun unschedule(taskId: Long) = writeLock.withLock {
        c.calendarService.removeByRef("task:$taskId")
        c.db.tasks().byId(taskId)?.let { t ->
            if (t.calendarEventId != null || t.scheduledStart != null) {
                val updated = t.copy(calendarEventId = null, scheduledStart = null, scheduledEnd = null)
                c.db.tasks().update(updated)
                slots.update { l -> l.map { cand -> if (cand?.taskIdOrNull() == t.id) cand.copy(task = updated) else cand } }
            }
        }
    }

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

    /** Energy shrink also hands back picks; their times go with them. */
    private fun releaseBeyond(total: Int) {
        slots.value.forEachIndexed { i, cand -> if (i >= total) cand?.scheduledTaskId()?.let { id -> viewModelScope.launch { unschedule(id) } } }
    }

    val ui: StateFlow<PlanUi> = combine(energy, step, slots, candidates, ready) { e, s, sl, cands, r ->
        PlanUi(forToday, date, e, s, sl, cands, r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUi(forToday, date, Energy.STEADY, 1, listOf(null, null, null), emptyList(), false))

    init {
        // Fresh Notion candidates when the plan opens (no-op without a token).
        com.gurnoor.orbit.data.NotionSync.syncNow(c.appContext)
        // Contest suggestions refresh on opening Plan (CALENDAR_SPEC 5.9); failures change nothing.
        viewModelScope.launch { runCatching { c.contests.refresh() } }
        viewModelScope.launch {
            val existing = c.db.plans().planOnce(date)
            energy.value = existing?.energy ?: c.settings.current().lastEnergy
            // Editing an existing plan: its tasks start in their slots and we skip straight to choosing.
            val planned = c.db.tasks().plannedForOnce(date).filter { it.status == TaskStatus.OPEN && it.slot != null }
            if (planned.isNotEmpty()) {
                val filled = MutableList<Candidate?>(3) { null }
                planned.take(3).forEachIndexed { i, t -> filled[i] = Candidate("t${t.id}", t.title, PlanPick.Existing(t.id), task = t) }
                slots.value = filled
                step.value = 2
            }
            if (forToday) step.value = 2
            ready.value = true
        }
    }

    fun setEnergy(e: Energy) {
        energy.value = e
        val total = PlanSizing.sizeFor(e).total
        releaseBeyond(total)
        // Shrinking energy hands extra picks back to the list; nothing is lost.
        slots.update { list -> list.mapIndexed { i, c -> if (i < total) c else null } }
    }

    /** Step 1 capture: lands in the dump and shows up as a candidate right away. */
    fun captureThought(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch { c.dump.capture(text, DumpTag.NONE) }
    }

    fun finishEmptyHead() { step.value = 2 }

    /** Tap a candidate: fill the next free slot, or take it back out if already picked. */
    fun toggle(candidate: Candidate) {
        val total = PlanSizing.sizeFor(energy.value).total
        slots.update { list ->
            val idx = list.indexOfFirst { it?.key == candidate.key }
            if (idx >= 0) {
                // Removing a task from the slots deletes its Orbit event (CALENDAR_SPEC 6.4).
                list[idx]?.scheduledTaskId()?.let { id -> viewModelScope.launch { unschedule(id) } }
                list.toMutableList().also { it[idx] = null }
            } else {
                val free = list.indexOfFirst { it == null }
                if (free in 0 until total) list.toMutableList().also { it[free] = candidate } else list
            }
        }
        if (step.value == 1) step.value = 2
    }

    fun clearSlot(index: Int) {
        slots.value.getOrNull(index)?.scheduledTaskId()?.let { id -> viewModelScope.launch { unschedule(id) } }
        slots.update { it.toMutableList().also { l -> l[index] = null } }
    }

    /** "Something else…": goes straight into the next free slot. */
    fun addNew(text: String) {
        if (text.isBlank()) return
        val cand = Candidate("n${System.nanoTime()}", text.trim(), PlanPick.NewText(text.trim()))
        val total = PlanSizing.sizeFor(energy.value).total
        val free = slots.value.indexOfFirst { it == null }
        if (free in 0 until total) {
            slots.update { it.toMutableList().also { l -> l[free] = cand } }
        } else {
            viewModelScope.launch { c.dump.capture(text, DumpTag.TODO) }
        }
    }

    fun setPlan(onDone: () -> Unit) {
        val picks = slots.value.filterNotNull().map { it.pick }
        viewModelScope.launch {
            c.plans.setPlan(date, energy.value, picks)
            NudgeEngine.planned(c.appContext, c)
            OrbitWidgetUpdater.update(c.appContext)
            onDone()
        }
    }

    fun notTonight(onDone: () -> Unit) {
        viewModelScope.launch {
            NudgeEngine.notTonight(c.appContext, c)
            onDone()
        }
    }
}
