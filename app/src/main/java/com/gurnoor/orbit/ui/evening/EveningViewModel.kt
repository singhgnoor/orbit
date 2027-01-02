package com.gurnoor.orbit.ui.evening

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.data.TaskDurationEntity
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.data.TaskReviewEntity
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.data.everydayFor
import com.gurnoor.orbit.data.isWeekly
import com.gurnoor.orbit.data.minutes
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.domain.DurationLearner
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.EverydayPlacer
import com.gurnoor.orbit.domain.Fixed
import com.gurnoor.orbit.domain.LogPlace
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.domain.ReviewQueue
import com.gurnoor.orbit.domain.ShapeMath
import com.gurnoor.orbit.domain.SleepOnIt
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.domain.TaskSizer
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.Weeks
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Look back reasons (§7.1). Optional, one tap. */
enum class Reason(val key: String) { DAY_FULL("DAY_FULL"), BIGGER("BIGGER"), CAME_UP("CAME_UP"), DIDNT_FEEL("DIDNT_FEEL") }

/** One Look back row: a task, or all of the day's Quick ones as one row. */
data class LookRow(
    val key: String,
    val title: String,
    val tasks: List<TaskEntity>,
    val size: TaskSize,
    val quick: Boolean,
) {
    val done: Boolean get() = tasks.all { it.status == TaskStatus.DONE }
    val doneCount: Int get() = tasks.count { it.status == TaskStatus.DONE }
    val completedAt: java.time.LocalDateTime? get() = tasks.mapNotNull { it.completedAt }.maxOrNull()
    /** Carried three times: "This one keeps moving." */
    val keepsMoving: Boolean get() = !quick && !done && tasks.single().let { t -> t.carryCount >= 3 }
}

data class PhoneLine(val screenMinutes: Int, val driftMinutes: Int?)

data class EveningUi(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val rows: List<LookRow> = emptyList(),
    val reasons: Map<String, Reason?> = emptyMap(),
    /** Rows whose "keeps moving" question was answered "Ask me later" (or handled) here. */
    val askedLater: Set<String> = emptySet(),
    val mood: Mood? = null,
    val openAnchors: Int = 0,
    val phone: PhoneLine? = null,
    val tomorrowPlanned: Boolean = false,
    /** 3.1: at most one "Still want to say yes to…?" row an evening. */
    val sleepRow: SleepRow? = null,
    /** 3.1: and at most one decision to look back at. */
    val reviewRow: ReviewRow? = null,
)

/** A decision that is due. [ack] = the calm line once it is answered or put off. */
data class ReviewRow(val decision: com.gurnoor.orbit.data.DecisionEntity, val madeOn: LocalDate, val outcome: DecisionOutcome? = null, val ack: Int? = null)

/** A commitment slept on. [ack] = the calm line once it's answered. */
data class SleepRow(val commitment: com.gurnoor.orbit.data.CommitmentEntity, val ack: Int? = null)

/**
 * One evening (ORBIT_3_SPEC §7): step 1 is Look back, mood and one phone line. Leaving step 1 seals
 * the day (+10 XP once a day, as before). Every step can be skipped; nothing is lost halfway.
 */
class EveningViewModel(private val c: AppContainer) : ViewModel() {
    val today: LocalDate = c.clock.today()
    private val reasons = MutableStateFlow<Map<String, Reason?>>(emptyMap())
    private val askedLater = MutableStateFlow<Set<String>>(emptySet())
    private val phone = MutableStateFlow<PhoneLine?>(null)
    private val anchors = MutableStateFlow(0)
    /** Answered here: the row stays as a calm line instead of jumping to the next one. */
    private val slept = MutableStateFlow<SleepRow?>(null)
    private val sleepRow = combine(c.commitments.all, c.settings.settings, slept) { all, s, answered ->
        answered ?: run {
            val dc = c.clock.dayClock()
            val waiting = all.filter { it.status == CommitmentStatus.SLEEPING }.map { SleepOnIt.Item(it.id, dc.today(c.clock.toLocal(it.statusChangedAt))) }
            SleepOnIt.tonight(waiting, today, s.sleepOnItHandled)?.let { t -> SleepRow(all.first { it.id == t.id }) }
        }
    }

    /** Picked but not saved yet; leaving step 1 saves it. */
    private val outcome = MutableStateFlow<DecisionOutcome?>(null)
    private var learned = ""
    private val reviewed = MutableStateFlow<ReviewRow?>(null)
    private val reviewRow = combine(c.decisions.waiting, c.settings.settings, outcome, reviewed) { waiting, s, picked, answered ->
        answered ?: ReviewQueue.tonight(waiting.map { ReviewQueue.Item(it.id, it.reviewOn, it.createdAt) }, today, s.decisionReviewHandled)
            ?.let { t -> waiting.first { it.id == t.id } }?.let { ReviewRow(it, c.clock.toLocal(it.createdAt).toLocalDate(), picked) }
    }

    val ui: StateFlow<EveningUi> = combine(
        c.db.tasks().plannedFor(today),
        c.log.mood(today),
        combine(reasons, askedLater) { r, a -> r to a },
        combine(phone, anchors, sleepRow, reviewRow) { p, a, s, r -> Triple(p, a, s to r) },
        c.plans.plan(c.clock.tomorrow()),
    ) { tasks, mood, ra, pa, tomorrow ->
        val (r, asked) = ra
        val (p, a, choices) = pa
        EveningUi(true, today, rows(tasks), r, asked, mood?.mood, a, p, tomorrow?.setAt != null, choices.first, choices.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EveningUi(today = today))

    init {
        viewModelScope.launch {
            // Saved reasons come back if the evening is opened again.
            val saved = c.db.shape().reviewsOnce(today)
            reasons.value = saved.mapNotNull { rv -> Reason.entries.firstOrNull { it.key == rv.reason }?.let { "task:${rv.taskId}" to it } }.toMap()
            askedLater.value = saved.filter { it.reason?.startsWith("ASK_LATER") == true }.map { "task:${it.taskId}" }.toSet()
            anchors.value = openAnchors()
            phone.value = runCatching { phoneLine() }.getOrNull()
        }
    }

    private fun rows(tasks: List<TaskEntity>): List<LookRow> {
        val live = tasks.filter { it.status != TaskStatus.LET_GO }
        val quick = live.filter { it.slot == null && it.effectiveSize == TaskSize.QUICK }
        val singles = live.filterNot { it in quick }.sortedWith(compareBy({ it.slot ?: 9 }, { it.createdAt }))
        return singles.map { LookRow("task:${it.id}", it.title, listOf(it), it.effectiveSize, false) } +
            if (quick.isEmpty()) emptyList() else listOf(LookRow("quick:$today", "", quick, TaskSize.QUICK, true))
    }

    private suspend fun openAnchors(): Int {
        val list = c.db.habits().checksBetween(today, today).first()
        return c.db.habits().activeOnce().count { h ->
            h.activeInLog && LogPlace.isOpen(
                h.isWeekly, h.daysMask, today.dayOfWeek,
                done = (list.filter { it.habitId == h.id }.maxOfOrNull { it.value } ?: 0) >= h.target,
            )
        }
    }

    /** "3 h 10 m on your phone today · 50 m of it was drift". Only when usage access is on and the day is covered. */
    private suspend fun phoneLine(): PhoneLine? {
        val w = c.wellbeing
        if (!w.hasAccess()) return null
        val now = System.currentTimeMillis()
        w.collect(now)
        w.rebuild(now - 60_000L, now)
        val day = w.dao.days(today.toEpochDay(), today.toEpochDay()).firstOrNull() ?: return null
        // Honest gaps: less than an hour of the day covered says nothing.
        if (day.coveredMs < 60 * 60_000L) return null
        return PhoneLine((day.screenMs / 60_000L).toInt(), (day.driftMs / 60_000L).toInt().takeIf { it > 0 })
    }

    // ---------- Look back ----------

    /** Done ⇄ Not today. Done goes through TaskRepository (same XP and surprise as anywhere). */
    fun toggleDone(row: LookRow) = viewModelScope.launch {
        if (row.quick) return@launch
        c.db.tasks().byId(row.tasks.single().id)?.let { c.tasks.toggle(it) }
        OrbitWidgetUpdater.update(c.appContext)
    }

    fun reason(row: LookRow, r: Reason) {
        reasons.value = reasons.value + (row.key to if (reasons.value[row.key] == r) null else r)
    }

    /** "Make it smaller": a new title and size; the note keeps the original. */
    fun makeSmaller(row: LookRow, title: String, size: TaskSize) = viewModelScope.launch {
        val t = c.db.tasks().byId(row.tasks.single().id) ?: return@launch
        val note = listOf(t.note.trim(), t.title).filter { it.isNotBlank() }.joinToString("\n")
        c.db.tasks().update(t.copy(title = title.trim().ifBlank { t.title }, note = note, size = size, sizeConfirmed = true, estimateMin = null, carryCount = 0))
        askedLater.value = askedLater.value + row.key
    }

    fun letGo(row: LookRow) = viewModelScope.launch {
        val t = c.db.tasks().byId(row.tasks.single().id) ?: return@launch
        if (t.calendarEventId != null) c.calendarService.removeByRef("task:${t.id}")
        c.tasks.letGo(t)
        OrbitWidgetUpdater.update(c.appContext)
    }

    /** "Ask me later": asks again after three more carries. */
    fun askLater(row: LookRow) {
        askedLater.value = askedLater.value + row.key
    }

    /** "Give it a time": it goes into tomorrow's tray to be placed in step 3. */
    fun giveItATime(row: LookRow) = viewModelScope.launch {
        val t = c.db.tasks().byId(row.tasks.single().id) ?: return@launch
        c.db.tasks().update(t.copy(suggestNext = true))
        askedLater.value = askedLater.value + row.key
    }

    /** Yes, Not this time, or (null) Ask me tomorrow. */
    fun answerSleep(row: SleepRow, yes: Boolean?) {
        if (row.ack != null || slept.value != null) return
        slept.value = row.copy(ack = when (yes) { true -> R.string.sleep_ack_yes; false -> R.string.gate_declined; null -> R.string.sleep_ack_later })
        c.scope.launch { if (yes == null) c.commitments.sleepingHandled() else c.commitments.answerSleeping(row.commitment.id, yes) }
    }

    fun pickOutcome(o: DecisionOutcome?) { outcome.value = o }
    fun learned(text: String) { learned = text }

    /** Saves the picked outcome, once. */
    fun saveReview() {
        val row = ui.value.reviewRow ?: return
        val o = outcome.value ?: return
        if (row.ack != null || reviewed.value != null) return
        reviewed.value = row.copy(ack = R.string.review_ack_saved)
        c.scope.launch { c.decisions.review(row.decision.id, o, learned); c.decisions.handledTonight() }
    }

    fun reviewNotTonight() {
        val row = ui.value.reviewRow ?: return
        if (row.ack != null || reviewed.value != null) return
        reviewed.value = row.copy(ack = R.string.review_ack_later)
        c.scope.launch { c.decisions.handledTonight() }
    }

    fun mood(m: Mood?) = viewModelScope.launch { c.log.setMood(today, m) }

    /**
     * Leaving step 1: the reviews are written, "Bigger than it looked" teaches the learner, and the
     * day seals itself (+10 XP once a day).
     */
    fun leaveStepOne() = c.scope.launch {
        saveReview()
        val u = ui.value
        val now = c.clock.instant()
        for (row in u.rows) {
            val reason = reasons.value[row.key]
            for (t in row.tasks) {
                val outcome = if (t.status == TaskStatus.DONE) "DONE" else "NOT_TODAY"
                val asked = if (row.key in askedLater.value && !row.quick) "ASK_LATER:${t.carryCount}" else null
                c.db.shape().upsertReview(TaskReviewEntity(t.id, today, outcome, if (outcome == "NOT_TODAY") reason?.key ?: asked else null))
                if (reason == Reason.BIGGER && outcome == "NOT_TODAY" && !row.quick) {
                    val planned = t.minutes
                    val existing = c.db.shape().durations().any { it.taskId == t.id }
                    if (!existing) c.db.shape().upsertDuration(TaskDurationEntity(t.id, TaskSizer.kind(t.title).name, planned, DurationLearner.biggerThanItLooked(planned), now))
                }
            }
        }
        c.log.seal(today)
    }

    /** Whether the carried-three-times question shows for [row] (and not after "Ask me later" until three more). */
    suspend fun shouldAsk(row: LookRow): Boolean {
        if (!row.keepsMoving || row.key in askedLater.value) return false
        val t = row.tasks.single()
        val last = c.db.shape().allReviews().filter { it.taskId == t.id && it.reason?.startsWith("ASK_LATER:") == true }
            .mapNotNull { it.reason!!.substringAfter(':').toIntOrNull() }.maxOrNull()
        return last == null || t.carryCount - last >= 3
    }

    // ---------- Short night (E2) ----------

    private fun TaskEntity.blockMinutes(): Int {
        val a = scheduledStart; val b = scheduledEnd
        return if (a != null && b != null && b.isAfter(a)) Duration.between(a, b).toMinutes().toInt().coerceIn(15, 480) else minutes
    }

    data class Suggestion(val task: TaskEntity?, val title: String, val minutes: Int, val size: TaskSize, val movedOn: Boolean, val pick: PlanPick)

    /** Three suggestions: what moved on from today first, then other open tasks. */
    suspend fun shortNightSuggestions(): List<Suggestion> {
        val movedOn = c.db.tasks().plannedForOnce(today).filter { it.status == TaskStatus.OPEN }.sortedBy { it.slot ?: 9 }
        val open = c.db.tasks().allOpen().filter { it.plannedFor == null }.sortedWith(compareBy({ !it.suggestNext }, { !Weeks.isFor(it.weekOf, c.clock.tomorrow()) }, { it.priority }))
        return (movedOn + open).distinctBy { it.id }.take(3).map { t ->
            Suggestion(t, t.title, t.blockMinutes(), t.effectiveSize, t in movedOn, PlanPick.Existing(t.id))
        }
    }

    /** The first free slot tomorrow for [minutes] (inside Orbit, no calendar write). */
    suspend fun firstFreeTomorrow(minutes: Int): Span? {
        val tomorrow = c.clock.tomorrow()
        val zone = c.clock.zone()
        val start = tomorrow.atStartOfDay(zone)
        fun m(i: java.time.Instant) = Duration.between(start.toInstant(), i).toMinutes().toInt()
        val view = runCatching { c.calendarService.dayInOrbitOnce(tomorrow) }.getOrNull()
        val fixed = view?.timed.orEmpty().map { Fixed(it.event.title, Span(m(it.start.toInstant()), m(it.end.toInstant()))) }
        val everyday = c.db.everydayFor(tomorrow)
        val placed = EverydayPlacer.place(everyday, tomorrow.dayOfWeek, fixed, emptyList(), c.db.shape().overridesOnce(tomorrow).map { com.gurnoor.orbit.domain.EverydayOverride(it.blockId, it.start, it.skipped) })
        val busy = fixed.map { it.span } + placed.map { it.span }
        val from = 9 * 60
        val s = ShapeMath.nearestFree(from, minutes, busy, from = from) ?: return null
        return Span(s, s + minutes)
    }

    /** "That's enough for tonight": a one-thing plan for tomorrow, placed in Orbit only. Counts as a planned day. */
    fun shortNight(s: Suggestion, slot: Span?, onDone: () -> Unit) = viewModelScope.launch {
        val tomorrow = c.clock.tomorrow()
        c.plans.setPlan(tomorrow, Energy.LIGHT, listOf(s.pick))
        if (slot != null) {
            val zone = c.clock.zone()
            val base = tomorrow.atStartOfDay(zone)
            c.db.tasks().plannedForOnce(tomorrow).firstOrNull { it.slot == 1 }?.let { t ->
                c.db.tasks().update(t.copy(scheduledStart = base.plusMinutes(slot.start.toLong()).toInstant(), scheduledEnd = base.plusMinutes(slot.end.toLong()).toInstant(), calendarEventId = null))
            }
        }
        NudgeEngine.planned(c.appContext, c)
        OrbitWidgetUpdater.update(c.appContext)
        onDone()
    }

    fun notTonight(onDone: () -> Unit) = viewModelScope.launch { NudgeEngine.notTonight(c.appContext, c); onDone() }
}
