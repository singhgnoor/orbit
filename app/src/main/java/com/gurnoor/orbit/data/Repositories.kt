package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.domain.DropPicker
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.Feeling
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.Triage
import com.gurnoor.orbit.domain.XpRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// ---------- XP ----------

class XpRepository(private val db: OrbitDatabase, private val clock: AppClock) {
    val lifetime: Flow<Int> = db.xp().lifetime()
    val spendable: Flow<Int> = combine(db.xp().lifetime(), db.treats().redeemedTotal()) { l, r -> XpRules.spendable(l, r) }

    /** Awards once per [key]. Returns true if this call added XP. Amounts are always positive. */
    suspend fun award(key: String, amount: Int, reason: String): Boolean {
        require(amount > 0) { "XP events are always positive" }
        return db.xp().insert(XpEventEntity(key = key, amount = amount, reason = reason, at = clock.now())) != -1L
    }

    /** The one allowed removal: un-completing a task takes back that task's own award. */
    suspend fun revokeTaskAward(taskId: Long) = db.xp().deleteKey(XpRules.taskKey(taskId))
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
                            TaskEntity(title = item.text, source = TaskSource.DUMP, plannedFor = date, slot = slot, createdAt = item.createdAt),
                        )
                        db.dump().update(item.copy(triagedTo = Triage.TOMORROW))
                    }
                    is PlanPick.NewText -> db.tasks().insert(
                        TaskEntity(title = pick.text.trim(), plannedFor = date, slot = slot, createdAt = now),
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

    suspend fun complete(task: TaskEntity) {
        if (task.status == TaskStatus.DONE) return
        db.tasks().update(task.copy(status = TaskStatus.DONE, completedAt = clock.now()))
        xp.award(XpRules.taskKey(task.id), XpRules.taskAward(task.slot), "Done: ${task.title}")
        drops.onCompletion(clock.today())
    }

    suspend fun uncomplete(task: TaskEntity) {
        if (task.status == TaskStatus.OPEN) return
        db.tasks().update(task.copy(status = TaskStatus.OPEN, completedAt = null))
        xp.revokeTaskAward(task.id)
    }

    suspend fun toggle(task: TaskEntity) = if (task.status == TaskStatus.DONE) uncomplete(task) else complete(task)

    /** Running behind? It becomes a candidate for the next plan. Nothing is lost. */
    suspend fun moveToTomorrow(task: TaskEntity) {
        db.tasks().update(task.copy(plannedFor = null, slot = null, carriedFrom = task.plannedFor ?: clock.today(), suggestNext = true))
    }

    suspend fun edit(task: TaskEntity, title: String, note: String) {
        if (title.isBlank()) return
        db.tasks().update(task.copy(title = title.trim(), note = note.trim()))
    }

    suspend fun delete(task: TaskEntity) {
        xp.revokeTaskAward(task.id)
        db.tasks().delete(task)
    }

    suspend fun add(title: String, plannedFor: LocalDate? = null, slot: Int? = null): Long =
        db.tasks().insert(TaskEntity(title = title.trim(), plannedFor = plannedFor, slot = slot, createdAt = clock.now()))

    /** Completes a dump thought straight from the fresh-start list. */
    suspend fun completeDumpItem(item: DumpItemEntity) {
        val id = db.tasks().insert(
            TaskEntity(title = item.text, source = TaskSource.DUMP, plannedFor = clock.today(), createdAt = item.createdAt),
        )
        db.dump().update(item.copy(triagedTo = Triage.TASK))
        db.tasks().byId(id)?.let { complete(it) }
    }

    suspend fun rollover(today: LocalDate) = db.tasks().rollover(today)
}

// ---------- Brain dump ----------

class DumpRepository(private val db: OrbitDatabase, private val clock: AppClock) {
    val inbox: Flow<List<DumpItemEntity>> = db.dump().inbox()

    suspend fun capture(text: String, tag: DumpTag) {
        if (text.isBlank()) return
        db.dump().insert(DumpItemEntity(text = text.trim(), tag = tag, createdAt = clock.now()))
    }

    suspend fun triage(item: DumpItemEntity, to: Triage) {
        val now = clock.now()
        db.withTransaction {
            when (to) {
                Triage.TOMORROW, Triage.TASK -> db.tasks().insert(
                    TaskEntity(title = item.text, source = TaskSource.DUMP, createdAt = item.createdAt, suggestNext = to == Triage.TOMORROW),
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
                Triage.NONE -> Unit
            }
            db.dump().update(item.copy(triagedTo = to))
        }
    }

    suspend fun delete(item: DumpItemEntity) = db.dump().delete(item)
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

// ---------- Habits ----------

class HabitRepository(private val db: OrbitDatabase, private val clock: AppClock, private val xp: XpRepository) {
    val habits: Flow<List<HabitEntity>> = db.habits().active()
    fun checks(from: LocalDate, to: LocalDate) = db.habits().checksBetween(from, to)
    fun checkCount(from: LocalDate, to: LocalDate) = db.habits().checkCountBetween(from, to)
    fun restDays(from: LocalDate, to: LocalDate) = db.habits().restDaysBetween(from, to)

    /** Check-ins only ever add up. A second tap the same day changes nothing. */
    suspend fun checkIn(habit: HabitEntity, date: LocalDate): Boolean {
        val added = db.habits().check(HabitCheckEntity(habit.id, date)) != -1L
        if (added) xp.award(XpRules.habitKey(habit.id, date), XpRules.HABIT_CHECK_IN, "Check-in: ${habit.name}")
        return added
    }

    suspend fun setRestDay(date: LocalDate, rest: Boolean) =
        if (rest) db.habits().addRestDay(RestDayEntity(date)) else db.habits().removeRestDay(date)

    suspend fun save(habit: HabitEntity) = if (habit.id == 0L) db.habits().insert(habit) else { db.habits().update(habit); habit.id }
    suspend fun archive(habit: HabitEntity) = db.habits().update(habit.copy(archived = true))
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
        fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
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
