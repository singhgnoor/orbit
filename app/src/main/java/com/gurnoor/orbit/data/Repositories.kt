package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.AnchorStatus
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.domain.DropPicker
import com.gurnoor.orbit.domain.CaptureVia
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.Feeling
import com.gurnoor.orbit.domain.HabitKind
import com.gurnoor.orbit.domain.Moment
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.domain.SealRules
import com.gurnoor.orbit.domain.SleepGuesser
import com.gurnoor.orbit.domain.SleepSource
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.domain.TaskSizer
import com.gurnoor.orbit.domain.Triage
import com.gurnoor.orbit.domain.Weeks
import com.gurnoor.orbit.domain.XpRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalDateTime

// ---------- XP ----------

class XpRepository(private val db: OrbitDatabase, private val clock: AppClock) {
    val lifetime: Flow<Int> = db.xp().lifetime()
    /** XP earned during a logical day (the "+N XP today" line on Day sealed). */
    fun earnedOn(date: LocalDate): Flow<Int> = db.xp().earnedBetween(clock.dayClock().startOf(date), clock.dayClock().endOf(date))
    val spendable: Flow<Int> = combine(db.xp().lifetime(), db.treats().redeemedTotal()) { l, r -> XpRules.spendable(l, r) }

    /** Awards once per [key]. Returns true if this call added XP. Amounts are always positive. */
    suspend fun award(key: String, amount: Int, reason: String): Boolean {
        require(amount > 0) { "XP events are always positive" }
        return db.xp().insert(XpEventEntity(key = key, amount = amount, reason = reason, at = clock.now())) != -1L
    }

    /** The allowed removals: un-completing a task takes back that task's own award… */
    suspend fun revokeTaskAward(taskId: Long) = db.xp().deleteKey(XpRules.taskKey(taskId))

    /** …and "Undo for today" on an anchor takes back that day's check-in. */
    suspend fun revokeHabitAward(habitId: Long, date: LocalDate) = db.xp().deleteKey(XpRules.habitKey(habitId, date))
}

// ---------- Plans ----------

/** What the user picked for a slot on the Plan screen. */
sealed interface PlanPick {
    data class Existing(val taskId: Long) : PlanPick
    data class FromDump(val dumpId: Long) : PlanPick
    data class NewText(val text: String) : PlanPick
}

class PlanRepository(
    private val db: OrbitDatabase,
    private val clock: AppClock,
    private val xp: XpRepository,
    private val settings: SettingsStore,
    private val log: LogRepository,
) {
    fun plan(date: LocalDate): Flow<DayPlanEntity?> = db.plans().plan(date)
    val plannedDays: Flow<Int> = db.plans().plannedDays()
    fun plannedBetween(from: LocalDate, to: LocalDate) = db.plans().plannedBetween(from, to)

    /**
     * Saves [date]'s Big 3. Previously planned open tasks for that date go back to candidates first,
     * so editing a plan never loses anything. Awards +50 XP once per plan date.
     */
    suspend fun setPlan(date: LocalDate, energy: Energy, picks: List<PlanPick>): Boolean {
        val now = clock.now()
        val awarded = db.withTransaction {
            db.tasks().unplanOpen(date)
            picks.forEachIndexed { i, pick ->
                val slot = i + 1
                when (pick) {
                    is PlanPick.Existing -> db.tasks().byId(pick.taskId)?.let {
                        db.tasks().update(it.copy(plannedFor = date, slot = slot, suggestNext = false))
                    }
                    is PlanPick.FromDump -> db.dump().byId(pick.dumpId)?.let { item ->
                        db.tasks().insert(
                            TaskEntity(title = item.text, source = TaskSource.DUMP, plannedFor = date, slot = slot, createdAt = item.createdAt).withGuessedSize(),
                        )
                        db.dump().update(item.copy(triagedTo = Triage.TOMORROW))
                    }
                    is PlanPick.NewText -> db.tasks().insert(
                        TaskEntity(title = pick.text.trim(), plannedFor = date, slot = slot, createdAt = now).withGuessedSize(),
                    )
                }
            }
            val old = db.plans().planOnce(date)
            db.plans().upsert(
                (old ?: DayPlanEntity(date = date)).copy(energy = energy, setAt = old?.setAt ?: now, skippedAt = null),
            )
            xp.award(XpRules.planKey(date), XpRules.PLAN_SET, "Planned $date")
        }
        settings.update { it.copy(lastEnergy = energy) }
        return awarded
    }

    /** "Not tonight": remembered on the plan date so the follow-up stays quiet. */
    suspend fun skip(date: LocalDate) {
        val old = db.plans().planOnce(date)
        if (old?.setAt != null) return
        db.plans().upsert((old ?: DayPlanEntity(date = date)).copy(skippedAt = clock.now()))
    }

    /** How today felt. +10 XP the first time per day; editing later is free. */
    suspend fun saveReflection(date: LocalDate, feeling: Feeling?, text: String?) {
        val old = db.plans().planOnce(date) ?: DayPlanEntity(date = date)
        db.plans().upsert(old.copy(feeling = feeling, reflection = text?.trim()?.ifBlank { null }))
        log.saveFromWindDown(date, feeling, text)
        if (feeling != null || !text.isNullOrBlank()) {
            xp.award(XpRules.reflectionKey(date), XpRules.REFLECTION, "Reflection $date")
        }
    }
}

// ---------- Tasks ----------

class TaskRepository(
    private val db: OrbitDatabase,
    private val clock: AppClock,
    private val xp: XpRepository,
    private val drops: DropRepository,
) {
    fun plannedFor(date: LocalDate): Flow<List<TaskEntity>> = db.tasks().plannedFor(date)
    val candidates: Flow<List<TaskEntity>> = db.tasks().unscheduledOpen()

    /** The same, with that week's things first when a day of it is planned (ORBIT_4_SPEC §6). */
    fun candidatesFor(day: LocalDate): Flow<List<TaskEntity>> = candidates.map { l -> l.sortedBy { !Weeks.isFor(it.weekOf, day) } }

    fun forWeek(weekStart: LocalDate): Flow<List<TaskEntity>> = db.tasks().forWeek(weekStart)

    /** Null = any week: it stays an ordinary task. */
    suspend fun setWeek(taskId: Long, weekOf: LocalDate?) = db.withTransaction { db.tasks().byId(taskId)?.let { db.tasks().update(it.copy(weekOf = weekOf)) } }

    suspend fun complete(task: TaskEntity) {
        if (task.status == TaskStatus.DONE) return
        db.tasks().update(task.copy(status = TaskStatus.DONE, completedAt = clock.now()))
        // Orbit 3: XP follows size (Quick 10, Medium 20, Deep 40), whatever the slot.
        xp.award(XpRules.taskKey(task.id), XpRules.taskAward(task.effectiveSize), "Done: ${task.title}")
        drops.onCompletion(clock.today())
    }

    suspend fun uncomplete(task: TaskEntity) {
        if (task.status == TaskStatus.OPEN) return
        db.tasks().update(task.copy(status = TaskStatus.OPEN, completedAt = null))
        xp.revokeTaskAward(task.id)
    }

    suspend fun toggle(task: TaskEntity) = if (task.status == TaskStatus.DONE) uncomplete(task) else complete(task)

    /** Running behind? It becomes a candidate for the next plan. Nothing is lost. */
    suspend fun moveToTomorrow(task: TaskEntity) = db.withTransaction {
        // The row as it is now, not the screen's copy: the edit sheet saves its words just before this.
        val fresh = db.tasks().byId(task.id) ?: return@withTransaction
        db.tasks().update(fresh.copy(plannedFor = null, slot = null, carriedFrom = fresh.plannedFor ?: clock.today(), suggestNext = true))
    }

    /**
     * [size] non-null = the user chose it in the sheet (confirmed from then on). A new title
     * re-guesses only a size that was never confirmed.
     */
    suspend fun edit(task: TaskEntity, title: String, note: String, size: TaskSize? = null, commitmentId: Long? = task.commitmentId) = db.withTransaction {
        if (title.isBlank()) return@withTransaction
        val fresh = db.tasks().byId(task.id) ?: task
        var t = fresh.copy(title = title.trim(), note = note.trim(), commitmentId = commitmentId)
        t = when {
            size != null -> t.copy(size = size, sizeConfirmed = true, estimateMin = if (size == fresh.size) fresh.estimateMin else null)
            !fresh.sizeConfirmed && t.title != fresh.title -> TaskSizer.guess(t.title).let { g -> t.copy(size = g.size, estimateMin = g.minutes) }
            else -> t
        }
        db.tasks().update(t)
    }

    /** §4.3 "Move it": a Quick task leaves the Big 3 and stays on its day with the quick ones. */
    suspend fun moveOutOfBigThree(taskId: Long) {
        val t = db.tasks().byId(taskId) ?: return
        db.tasks().update(t.copy(slot = null, bigThreeNoteDismissed = true))
    }

    /** §4.3 "Keep it here": never asked again for this task. */
    suspend fun keepInBigThree(taskId: Long) {
        val t = db.tasks().byId(taskId) ?: return
        db.tasks().update(t.copy(bigThreeNoteDismissed = true))
    }

    /**
     * Only for undoing something just created (an Undo). The user's tasks are never deleted:
     * "Let it go" keeps them as LET_GO ([letGo]).
     */
    suspend fun delete(task: TaskEntity) {
        xp.revokeTaskAward(task.id)
        db.tasks().delete(task)
    }

    /** New tasks get a size: the user's pick ([size] confirmed) or TaskSizer's guess, with any explicit minutes. */
    /**
     * New tasks get a size. With [size] (the chips were on screen, preselected or changed) it's
     * the user's choice; without, TaskSizer's guess, shown faded until confirmed or placed.
     */
    suspend fun add(title: String, plannedFor: LocalDate? = null, slot: Int? = null, size: TaskSize? = null, weekOf: LocalDate? = null): Long {
        val g = TaskSizer.guess(title)
        return db.tasks().insert(
            TaskEntity(
                title = title.trim(), plannedFor = plannedFor, slot = slot, createdAt = clock.now(), weekOf = weekOf,
                size = size ?: g.size, sizeConfirmed = size != null, estimateMin = g.minutes?.takeIf { size == null || size == g.size },
            ),
        )
    }

    /**
     * Completes a dump thought (fresh-start list, a to-do ticked off). It becomes a done task for
     * today, so it counts and shows as done. Returns the task id, for Undo.
     */
    suspend fun completeDumpItem(item: DumpItemEntity): Long {
        val id = db.tasks().insert(
            TaskEntity(title = item.text, source = TaskSource.DUMP, plannedFor = clock.today(), createdAt = item.createdAt).withGuessedSize(),
        )
        db.dump().update(item.copy(triagedTo = Triage.TASK))
        db.tasks().byId(id)?.let { complete(it) }
        return id
    }

    /** Undo for [completeDumpItem]: the task (and its XP) goes, the thought is back as it was. */
    suspend fun undoCompleteDumpItem(original: DumpItemEntity, taskId: Long) {
        db.tasks().byId(taskId)?.let { delete(it) }
        db.dump().byId(original.id)?.let { db.dump().update(it.copy(triagedTo = original.triagedTo)) }
    }

    /** "Already done" on a Plan candidate: done today, so it shows with today's done things. */
    suspend fun markDone(task: TaskEntity) {
        val fresh = db.tasks().byId(task.id) ?: return
        val today = clock.today()
        // Done today. It keeps its slot only if it's in today's Big 3; a slot on another day's plan
        // would otherwise linger there next to whatever replaces it.
        complete(fresh.copy(plannedFor = today, slot = if (fresh.plannedFor == today) fresh.slot else null))
    }

    /** Undo for [markDone] / [letGo]: the task goes back exactly as it was (re-inserted if it was let go). */
    suspend fun restore(original: TaskEntity) {
        xp.revokeTaskAward(original.id)
        if (db.tasks().byId(original.id) == null) db.tasks().insert(original) else db.tasks().update(original)
    }

    /**
     * "Let it go" (Orbit 3 §7.1): off every list, kept in history with status LET_GO. Never a
     * delete. The XP rule is unchanged: a task that leaves loses its own award (open tasks have none).
     */
    suspend fun letGo(task: TaskEntity) = db.withTransaction {
        val fresh = db.tasks().byId(task.id) ?: return@withTransaction
        xp.revokeTaskAward(fresh.id)
        db.tasks().update(fresh.copy(status = TaskStatus.LET_GO, letGoAt = clock.instant(), plannedFor = null, slot = null, completedAt = null))
    }

    /** Sets the size the user chose: never guessed over again. [minutes] keeps an exact length. */
    suspend fun setSize(task: TaskEntity, size: TaskSize, minutes: Int? = task.estimateMin) {
        val fresh = db.tasks().byId(task.id) ?: return
        db.tasks().update(fresh.copy(size = size, sizeConfirmed = true, estimateMin = minutes))
    }

    suspend fun rollover(today: LocalDate) = db.tasks().rollover(today)
}

// ---------- Brain dump ----------

class DumpRepository(private val db: OrbitDatabase, private val clock: AppClock) {
    val inbox: Flow<List<DumpItemEntity>> = db.dump().inbox()

    /** Saves the thought first, always. Returns its id (null for blank text). */
    suspend fun capture(text: String, tag: DumpTag): Long? {
        if (text.isBlank()) return null
        return db.dump().insert(DumpItemEntity(text = text.trim(), tag = tag, createdAt = clock.now()))
    }

    /** The Dump screen's list: untriaged thoughts + ones that went on the calendar. */
    val inboxWithCalendar: Flow<List<DumpItemEntity>> = db.dump().inboxWithCalendar()

    /** [size]: chosen on the triage chips (Orbit 3 §4.3); null = TaskSizer's guess. */
    suspend fun triage(item: DumpItemEntity, to: Triage, size: TaskSize? = null) {
        val now = clock.now()
        db.withTransaction {
            when (to) {
                Triage.TOMORROW, Triage.TASK, Triage.WEEK -> db.tasks().insert(
                    TaskEntity(
                        title = item.text, source = TaskSource.DUMP, createdAt = item.createdAt, suggestNext = to == Triage.TOMORROW,
                        size = size, sizeConfirmed = size != null,
                        weekOf = if (to == Triage.WEEK) Weeks.toPlan(clock.today()) else null,
                    ).withGuessedSize(),
                )
                Triage.NOTE -> db.notes().insert(
                    NoteEntity(
                        title = item.text.lineSequence().first().take(60),
                        body = item.text,
                        tag = when (item.tag) {
                            DumpTag.IDEA -> NoteTag.IDEA
                            DumpTag.WORRY -> NoteTag.JOURNAL
                            else -> NoteTag.NONE
                        },
                        fromDump = true,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                // Commitments and decisions are saved by their own screens, which mark the thought.
                Triage.NONE, Triage.CALENDAR, Triage.COMMITMENT, Triage.DECISION -> Unit
            }
            db.dump().update(item.copy(triagedTo = to))
        }
    }

    suspend fun delete(item: DumpItemEntity) = db.dump().delete(item)

    /** Undo for a delete / "Let it go": the same row, same id, back in the inbox. */
    suspend fun restore(item: DumpItemEntity) { if (db.dump().byId(item.id) == null) db.dump().insert(item) else db.dump().update(item) }

    // ---------- Quick capture (QUICK_CAPTURE_SPEC §4): write-only helpers, no reads of other items ----------

    /** Same row as an in-app dump, plus where it came from. Returns its id (null for blank text). */
    suspend fun captureQuick(text: String, byVoice: Boolean, via: CaptureVia): Long? {
        if (text.isBlank()) return null
        return db.dump().insert(DumpItemEntity(text = text.trim(), createdAt = clock.now(), capturedVia = via, byVoice = byVoice))
    }

    suspend fun deleteById(id: Long) { db.dump().byId(id)?.let { db.dump().delete(it) } }

    suspend fun setOfferPending(id: Long, pending: Boolean) {
        db.dump().byId(id)?.let { if (it.calendarOfferPending != pending) db.dump().update(it.copy(calendarOfferPending = pending)) }
    }
}

// ---------- Notes ----------

class NoteRepository(private val db: OrbitDatabase, private val clock: AppClock) {
    val all: Flow<List<NoteEntity>> = db.notes().all()

    suspend fun get(id: Long): NoteEntity? = db.notes().byId(id)

    /** Insert or update; returns the id. Empty new notes are not kept. */
    suspend fun save(id: Long, title: String, body: String, tag: NoteTag, pinned: Boolean): Long {
        val now = clock.now()
        val existing = if (id > 0) db.notes().byId(id) else null
        return if (existing == null) {
            if (title.isBlank() && body.isBlank()) return 0
            db.notes().insert(NoteEntity(title = title, body = body, tag = tag, pinned = pinned, createdAt = now, updatedAt = now))
        } else {
            val changed = existing.title != title || existing.body != body || existing.tag != tag || existing.pinned != pinned
            if (changed) db.notes().update(existing.copy(title = title, body = body, tag = tag, pinned = pinned, updatedAt = now))
            existing.id
        }
    }

    suspend fun delete(id: Long) { db.notes().byId(id)?.let { db.notes().delete(it) } }
}

// ---------- Habits = anchors (docs/notes/f-anchor-merge.md) ----------

/** A habit-day that reached its target. What Rhythms (Week) counts. */
data class HabitDay(val habitId: Long, val date: LocalDate)

class HabitRepository(private val db: OrbitDatabase, private val clock: AppClock, private val xp: XpRepository) {
    val habits: Flow<List<HabitEntity>> = db.habits().active()
    fun rows(from: LocalDate, to: LocalDate): Flow<List<HabitCheckEntity>> = db.habits().checksBetween(from, to)

    /** Distinct (habit, date) pairs whose effective value reached the target. Partials and duplicates don't count. */
    fun checks(from: LocalDate, to: LocalDate): Flow<List<HabitDay>> =
        combine(db.habits().all(), db.habits().checksBetween(from, to)) { hs, rows ->
            AnchorStatus.doneDays(rows.map { it.toRow() }, hs.associate { it.id to it.target })
                .map { (id, d) -> HabitDay(id, d) }
        }

    fun checkCount(from: LocalDate, to: LocalDate): Flow<Int> = checks(from, to).map { it.size }
    fun restDays(from: LocalDate, to: LocalDate) = db.habits().restDaysBetween(from, to)

    suspend fun dayState(habit: HabitEntity, date: LocalDate): AnchorStatus.Day {
        val rows = db.habits().checksFor(habit.id, date).map { it.toRow() }
        return AnchorStatus.days(rows, mapOf(habit.id to habit.target))[habit.id to date] ?: AnchorStatus.Day(habit.target)
    }

    /** The result of a tap: the new day state and the XP it earned (0 when the key already existed). */
    data class Change(val day: AnchorStatus.Day, val xpEarned: Int)

    /** Applies one pure transition, persists both sources, and settles XP. */
    private suspend fun transition(
        habit: HabitEntity,
        date: LocalDate,
        isUndo: Boolean = false,
        f: (AnchorStatus.Day) -> AnchorStatus.Day,
    ): Change = db.withTransaction {
        val before = dayState(habit, date)
        val after = f(before)
        val now = clock.instant()
        if (after.manual != before.manual || after.override != before.override) {
            db.habits().upsertCheck(HabitCheckEntity(habit.id, date, CheckSource.MANUAL, after.manual, now, after.override))
        }
        if (after.auto != before.auto) {
            db.habits().upsertCheck(HabitCheckEntity(habit.id, date, CheckSource.AUTO, after.auto, now))
        }
        var earned = 0
        when (AnchorStatus.xp(before, after, isUndo)) {
            AnchorStatus.Xp.AWARD ->
                if (xp.award(XpRules.habitKey(habit.id, date), XpRules.HABIT_CHECK_IN, "Check-in: ${habit.name}")) earned = XpRules.HABIT_CHECK_IN
            AnchorStatus.Xp.REVOKE -> xp.revokeHabitAward(habit.id, date)
            AnchorStatus.Xp.NONE -> Unit
        }
        Change(after, earned)
    }

    /** Rhythms tap: check-ins only add there (a second tap the same day changes nothing). */
    suspend fun checkIn(habit: HabitEntity, date: LocalDate): Boolean {
        if (dayState(habit, date).done) return false
        transition(habit, date) { it.copy(manual = it.target) }
        return true
    }

    suspend fun toggle(habit: HabitEntity, date: LocalDate) = transition(habit, date) { AnchorStatus.toggle(it) }
    suspend fun step(habit: HabitEntity, date: LocalDate, n: Int) = transition(habit, date) { AnchorStatus.step(it, n) }
    suspend fun undoForToday(habit: HabitEntity, date: LocalDate) = transition(habit, date, isUndo = true) { AnchorStatus.undo(it) }
    suspend fun applyAuto(habit: HabitEntity, date: LocalDate, value: Int) = transition(habit, date) { AnchorStatus.applyAuto(it, value) }

    suspend fun setRestDay(date: LocalDate, rest: Boolean) =
        if (rest) db.habits().addRestDay(RestDayEntity(date)) else db.habits().removeRestDay(date)

    suspend fun save(habit: HabitEntity) = if (habit.id == 0L) db.habits().insert(habit) else { db.habits().update(habit); habit.id }

    /**
     * Adds an idea from L4. If the same anchor was removed earlier (same name and kind), it comes back
     * with its history instead of a fresh duplicate, so toggling an idea off and on loses nothing.
     */
    suspend fun addOrRestore(template: HabitEntity, order: Int): Long = db.withTransaction {
        val old = db.habits().archivedOnce().firstOrNull { it.name.equals(template.name, ignoreCase = true) && it.kind == template.kind }
        if (old != null) {
            db.habits().update(old.copy(archived = false, activeInLog = true, order = order))
            old.id
        } else {
            db.habits().insert(template.copy(id = 0, order = order, archived = false, activeInLog = true))
        }
    }
    /** Only the order changes: the list on screen may be older than the rows. */
    suspend fun reorder(ordered: List<HabitEntity>) = db.withTransaction {
        db.habits().updateAll(ordered.mapIndexedNotNull { i, h -> db.habits().byId(h.id)?.copy(order = i) })
    }

    /** Default anchors on first run (DAILY_LOG_SPEC §4). Only when there are no habits at all. */
    suspend fun ensureDefaults() = db.withTransaction {
        if (db.habits().count() > 0) return@withTransaction
        DefaultAnchors.all.forEachIndexed { i, h -> db.habits().insert(h.copy(order = i)) }
    }
}

fun HabitCheckEntity.toRow() = AnchorStatus.Row(habitId, date, source, value, overrideAuto)

object DefaultAnchors {
    val codeforces = HabitEntity(
        name = "Codeforces", scheduleCaption = "3 problems", kind = HabitKind.AUTO_CODEFORCES, target = 3,
        unit = "problems", moment = Moment.EVENING, icon = "code",
    )
    val meditate = HabitEntity(name = "Meditate", scheduleCaption = "5 minutes", moment = Moment.ANY, icon = "lotus")
    val plan = HabitEntity(name = "Plan tomorrow", scheduleCaption = "Up to 3 things", kind = HabitKind.AUTO_PLAN, moment = Moment.EVENING, icon = "calendar")
    val read = HabitEntity(name = "Read", scheduleCaption = "10 pages", unit = "pages", moment = Moment.EVENING, icon = "book")
    val all = listOf(codeforces, meditate, plan, read)
}

// ---------- Daily log: mood, seal, sleep ----------

class LogRepository(private val db: OrbitDatabase, private val clock: AppClock, private val xp: XpRepository) {
    fun mood(date: LocalDate): Flow<MoodEntryEntity?> = db.log().mood(date)
    fun moods(from: LocalDate, to: LocalDate): Flow<List<MoodEntryEntity>> = db.log().moodsBetween(from, to)
    fun sleep(date: LocalDate): Flow<SleepEntryEntity?> = db.log().sleep(date)
    fun sleepBetween(from: LocalDate, to: LocalDate): Flow<List<SleepEntryEntity>> = db.log().sleepBetween(from, to)
    suspend fun sleepOnce(date: LocalDate) = db.log().sleepOnce(date)
    suspend fun confirmedBefore(date: LocalDate, limit: Int = 7) = db.log().confirmedBefore(date, limit)

    private suspend fun editMood(date: LocalDate, f: (MoodEntryEntity) -> MoodEntryEntity) = db.withTransaction {
        val old = db.log().moodOnce(date) ?: MoodEntryEntity(date = date, loggedAt = clock.instant())
        db.log().upsertMood(f(old))
    }

    /** Saving a mood never awards; sealing does (one +10 a day). */
    suspend fun setMood(date: LocalDate, mood: Mood?) = editMood(date) { it.copy(mood = mood, loggedAt = clock.instant()) }

    suspend fun toggleReason(date: LocalDate, reason: String) = editMood(date) {
        it.copy(reasons = if (reason in it.reasons) it.reasons - reason else it.reasons + reason)
    }

    suspend fun setNote(date: LocalDate, note: String) = editMood(date) { it.copy(note = note.trim().ifBlank { null }) }

    /** 09 wind-down writes the same entry (Heavy → Drained, Okay → Okay, Good → Happy). */
    suspend fun saveFromWindDown(date: LocalDate, feeling: Feeling?, text: String?) = editMood(date) {
        it.copy(mood = feeling?.let(Mood::fromFeeling) ?: it.mood, note = text?.trim()?.ifBlank { null } ?: it.note)
    }

    /** Idempotent. +10 once per day, shared with the 09 reflection key. Returns true if newly sealed. */
    suspend fun seal(date: LocalDate): Boolean {
        val newly = db.withTransaction {
            val old = db.log().moodOnce(date)
            if (old?.sealedAt != null) return@withTransaction false
            val now = clock.instant()
            db.log().upsertMood((old ?: MoodEntryEntity(date = date, loggedAt = now)).copy(sealedAt = now))
            true
        }
        xp.award(SealRules.xpKey(date), XpRules.REFLECTION, "Sealed $date")
        return newly
    }

    /** Reversible until the day's boundary; the XP stays (nothing is taken away). */
    suspend fun unseal(date: LocalDate) {
        if (!SealRules.canUnseal(date, clock.now(), clock.dayClock())) return
        editMood(date) { it.copy(sealedAt = null) }
    }

    /**
     * Saves a guess unless a confirmed entry exists or the stored guess is stronger
     * (Health Connect > screen > fallback).
     */
    suspend fun saveGuess(guess: SleepGuesser.Guess) = db.withTransaction {
        val date = SleepGuesser.entryDate(guess.wake, clock.dayClock())
        val old = db.log().sleepOnce(date)
        val keep = old != null && (old.confirmedAt != null ||
            SleepGuesser.strength(old.source, old.isFallback) > SleepGuesser.strength(guess.source, guess.isFallback))
        if (!keep) {
            db.log().upsertSleep(SleepEntryEntity(date, clock.toInstant(guess.bed), clock.toInstant(guess.wake), guess.source, null, guess.isFallback))
        }
    }

    /** Confirms (and possibly edits) a night. If the wake moved across the boundary, the row moves too. */
    suspend fun confirm(oldDate: LocalDate, bed: LocalDateTime, wake: LocalDateTime): LocalDate = db.withTransaction {
        val old = db.log().sleepOnce(oldDate)
        val date = SleepGuesser.entryDate(wake, clock.dayClock())
        if (date != oldDate) db.log().deleteSleep(oldDate)
        val edited = old == null || clock.toLocal(old.bedAt) != bed || clock.toLocal(old.wakeAt) != wake
        db.log().upsertSleep(
            SleepEntryEntity(
                date = date,
                bedAt = clock.toInstant(bed),
                wakeAt = clock.toInstant(wake),
                source = if (edited || old == null) SleepSource.MANUAL else old.source,
                confirmedAt = old?.confirmedAt ?: clock.instant(),
                isFallback = false,
            ),
        )
        date
    }
}

// ---------- Treats & intentions ----------

class TreatRepository(private val db: OrbitDatabase, private val clock: AppClock) {
    val treats: Flow<List<TreatEntity>> = db.treats().active()
    fun intention(weekStart: LocalDate) = db.treats().intention(weekStart)
    fun discounts(weekStart: LocalDate) = db.drops().discountsBetween(weekStart, weekStart.plusDays(6))

    /** Spends from spendable XP only; lifetime XP and level are untouched. */
    suspend fun redeem(treat: TreatEntity, cost: Int) {
        db.treats().redeem(TreatRedemptionEntity(treatId = treat.id, cost = cost, at = clock.now()))
    }

    suspend fun save(treat: TreatEntity) = if (treat.id == 0L) db.treats().insert(treat) else { db.treats().update(treat); treat.id }
    suspend fun archive(treat: TreatEntity) = db.treats().update(treat.copy(archived = true))
    suspend fun saveIntention(i: IntentionEntity) = db.treats().upsertIntention(i)

    companion object {
        fun weekStart(date: LocalDate): LocalDate = Weeks.start(date)
    }
}

// ---------- A little something ----------

class DropRepository(private val db: OrbitDatabase, private val clock: AppClock, private val xp: XpRepository) {
    fun drop(date: LocalDate): Flow<DropEventEntity?> = db.drops().drop(date)

    /** The first completion of the day rolls today's drop (seeded by date, so it is stable). */
    suspend fun onCompletion(today: LocalDate) {
        if (db.drops().dropOnce(today) != null) return
        val treats = db.treats().activeOnce().map { it.id }
        val cutoff = today.minusDays(7)
        val past = db.plans().reflectionsBefore(cutoff).mapNotNull { p -> p.reflection?.let { DropPicker.PastNote(it, p.date) } } +
            db.notes().pinnedBefore(clock.dayClock().startOf(cutoff.plusDays(1))).map { n ->
                DropPicker.PastNote(n.body.ifBlank { n.title }.lineSequence().first().take(140), n.createdAt.toLocalDate())
            }
        val d = DropPicker.pick(today, treats, past)
        db.drops().insert(
            DropEventEntity(date = today, kind = d.kind, xp = d.xp, treatId = d.treatId, noteText = d.noteText, noteDate = d.noteDate),
        )
    }

    /** Opening applies the reward once and hides the card for the rest of the day. */
    suspend fun open(date: LocalDate): DropEventEntity? {
        val d = db.drops().dropOnce(date) ?: return null
        if (d.openedAt == null) {
            if (d.kind == DropKind.XP && d.xp > 0) xp.award(XpRules.dropKey(date), d.xp, "A little something")
            db.drops().update(d.copy(openedAt = clock.now()))
        }
        return db.drops().dropOnce(date)
    }

    suspend fun treatName(id: Long?): String? = id?.let { db.treats().byId(it)?.name }
}
