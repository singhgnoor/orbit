package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.CommitmentHours
import com.gurnoor.orbit.domain.CommitmentLoad
import com.gurnoor.orbit.domain.CommitmentReview
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.EverydayBlock
import com.gurnoor.orbit.domain.EverydayOverride
import com.gurnoor.orbit.domain.Triage
import com.gurnoor.orbit.domain.WeeklyHours
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * Commitments (ORBIT_3_1_SPEC §3). They stay in orbit.db: never on the calendar, in Notion, on the
 * widget or in a notification. Nothing here blocks a yes, and nothing is ever deleted.
 */
class CommitmentRepository(
    private val db: OrbitDatabase,
    private val clock: AppClock,
    private val settings: SettingsStore,
    private val calendar: DayReader,
) {
    val all: Flow<List<CommitmentEntity>> = db.commitments().all()
    val active: Flow<List<CommitmentEntity>> = db.commitments().active()

    /** The gate's answer. [dumpId]: the thought it came from leaves the inbox only now that it's saved. */
    suspend fun create(title: String, hours: Float, endDate: LocalDate?, status: CommitmentStatus, gaveWay: String?, dumpId: Long? = null): Long {
        val now = clock.instant()
        return db.withTransaction {
            val id = db.commitments().insert(
                CommitmentEntity(
                    title = title.trim(), hoursPerWeek = WeeklyHours.snap(hours), startDate = clock.today(), endDate = endDate,
                    status = status, gaveWay = gaveWay, createdAt = now, statusChangedAt = now,
                ),
            )
            log(id, now, "status", null, status.name)
            dumpId?.let { d -> db.dump().byId(d)?.let { db.dump().update(it.copy(triagedTo = Triage.COMMITMENT, calendarOfferPending = false)) } }
            id
        }
    }

    suspend fun setStatus(id: Long, status: CommitmentStatus) = db.withTransaction { moveTo(id, status, reviewed = false) }

    private suspend fun moveTo(id: Long, status: CommitmentStatus, reviewed: Boolean) {
        val c = db.commitments().byId(id) ?: return
        val now = clock.instant()
        val firstYes = status == CommitmentStatus.ACTIVE && (c.status == CommitmentStatus.SLEEPING || c.status == CommitmentStatus.DECLINED)
        db.commitments().update(
            c.copy(
                status = status,
                statusChangedAt = if (status == c.status) c.statusChangedAt else now,
                // A first yes starts today; picking something up again restarts its four weeks.
                startDate = if (firstYes) clock.today() else c.startDate,
                lastReviewedAt = if (reviewed || (status == CommitmentStatus.ACTIVE && c.status != status && !firstYes)) now else c.lastReviewedAt,
            ),
        )
        if (status != c.status) log(id, now, "status", c.status.name, status.name)
    }

    suspend fun edit(id: Long, title: String, hours: Float, endDate: LocalDate?) = db.withTransaction {
        val c = db.commitments().byId(id) ?: return@withTransaction
        val now = clock.instant()
        val next = c.copy(title = title.trim().ifBlank { c.title }, hoursPerWeek = WeeklyHours.snap(hours), endDate = endDate)
        if (next == c) return@withTransaction
        db.commitments().update(next)
        if (next.title != c.title) log(id, now, "title", c.title, next.title)
        if (next.hoursPerWeek != c.hoursPerWeek) log(id, now, "hoursPerWeek", c.hoursPerWeek.toString(), next.hoursPerWeek.toString())
        if (next.endDate != c.endDate) log(id, now, "endDate", c.endDate?.toString(), next.endDate?.toString())
    }

    private suspend fun log(id: Long, at: Instant, field: String, from: String?, to: String?) =
        db.commitments().insertChange(CommitmentChangeEntity(commitmentId = id, at = at, field = field, from = from, to = to))

    /** "Part of" on a task. Null = none. */
    suspend fun link(taskId: Long, commitmentId: Long?) = db.commitments().linkTask(taskId, commitmentId)

    // ---------- Sleep on it (evening step 1) ----------

    /** Yes or Not this time. One a night, so this evening asks nothing more. */
    suspend fun answerSleeping(id: Long, yes: Boolean) {
        setStatus(id, if (yes) CommitmentStatus.ACTIVE else CommitmentStatus.DECLINED)
        sleepingHandled()
    }

    /** "Ask me tomorrow": nothing about it changes. */
    suspend fun sleepingHandled() = settings.update { it.copy(sleepOnItHandled = clock.today()) }

    // ---------- Still worth it? (Week view) ----------

    data class WeekCard(val commitment: CommitmentEntity, val kind: CommitmentReview.Kind, val placedMinutes: Long)

    suspend fun weekCard(): WeekCard? {
        val list = db.commitments().allOnce()
        val today = clock.today()
        val dc = clock.dayClock()
        val card = CommitmentReview.card(
            list.map { c -> CommitmentReview.Item(c.id, c.status, c.startDate, c.endDate, c.lastReviewedAt?.let { dc.today(clock.toLocal(it)) }) },
            today, TreatRepository.weekStart(today),
        ) ?: return null
        val c = list.first { it.id == card.id }
        return WeekCard(c, card.kind, placedMinutes(c.id))
    }

    /** Keep, Pause or Finish from the card. "Keep going" on a passed end date also sets the new [endDate]. */
    suspend fun review(id: Long, status: CommitmentStatus) = db.withTransaction { moveTo(id, status, reviewed = true) }

    suspend fun keepGoing(id: Long, endDate: LocalDate?) = db.withTransaction {
        db.commitments().byId(id)?.let { edit(id, it.title, it.hoursPerWeek, endDate) }
        moveTo(id, CommitmentStatus.ACTIVE, reviewed = true)
    }

    /** Placed on Shape for [id] in the last four weeks, up to the end of today. */
    suspend fun placedMinutes(id: Long): Long {
        val today = clock.today()
        val dc = clock.dayClock()
        val from = clock.toInstant(dc.startOf(today.minusDays(CommitmentReview.EVERY_DAYS - 1)))
        val to = clock.toInstant(dc.endOf(today))
        val blocks = db.commitments().placedTasks(from, to).map { CommitmentHours.Block(it.commitmentId!!, it.scheduledStart!!, it.scheduledEnd!!) }
        return CommitmentHours.minutes(blocks, from, to)[id] ?: 0
    }

    // ---------- What the week has ----------

    /** Free hours over the next seven days, or null with no calendar access. */
    suspend fun freeHours(): Int? {
        val everyday = db.shape().everydayOnce().map { EverydayBlock(it.id, it.name, it.minutes, it.windowStart, it.windowEnd, it.daysMask, it.enabled) }
        val days = CommitmentLoad.days(clock.today()).map { date ->
            val view = calendar.dayOnce(date) ?: return null
            CommitmentLoad.Day(
                date,
                // Orbit's own task blocks are often the commitment's hours: they'd count twice.
                view.timed.filter { it.ledger?.source !in OWN_BLOCKS }.map { CommitmentLoad.Event(it.event.title, it.start, it.end) },
                everyday,
                db.shape().overridesOnce(date).map { EverydayOverride(it.blockId, it.start, it.skipped) },
            )
        }
        return CommitmentLoad.freeHours(days, clock.zone())
    }

    private companion object {
        val OWN_BLOCKS = setOf(EventSource.BIG3, EventSource.TASK, EventSource.QUICK)
    }
}
