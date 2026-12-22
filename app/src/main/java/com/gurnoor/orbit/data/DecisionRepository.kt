package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.DecisionLock
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.domain.HowSure
import com.gurnoor.orbit.domain.Triage
import com.gurnoor.orbit.domain.XpRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import java.time.LocalDate

/** The words of a decision, as typed on the form. */
data class DecisionDraft(
    val question: String = "",
    val options: String = "",
    val choice: String = "",
    val why: String = "",
    val expectation: String = "",
    val confidence: Int = HowSure.DEFAULT,
    val reviewOn: LocalDate,
) {
    val complete: Boolean get() = question.isNotBlank() && choice.isNotBlank()
}

/**
 * Decisions (ORBIT_3_1_SPEC §4). Open for 24 hours, then the original words are locked, here and in
 * the SQL. Later thoughts are added below. They stay in orbit.db and never notify.
 */
class DecisionRepository(
    private val db: OrbitDatabase,
    private val clock: AppClock,
    private val xp: XpRepository,
    private val settings: SettingsStore,
) {
    val all: Flow<List<DecisionEntity>> = db.decisions().all().onStart { lockPast() }
    val waiting: Flow<List<DecisionEntity>> = db.decisions().waiting()
    fun decision(id: Long): Flow<DecisionEntity?> = db.decisions().decision(id).onStart { lockPast() }
    fun notes(id: Long): Flow<List<DecisionNoteEntity>> = db.decisions().notes(id)

    private fun openSince() = clock.instant().minus(DecisionLock.WINDOW)

    /** Stamps the deadline on entries that have passed it. No background job needed. */
    suspend fun lockPast() = db.decisions().lockPast(openSince(), DecisionLock.WINDOW.toMillis())

    fun editable(d: DecisionEntity): Boolean = DecisionLock.editable(d.createdAt, d.lockedAt, clock.instant())

    private fun String.orNull() = trim().ifEmpty { null }

    /** Creating one gives no XP: only looking back does. */
    suspend fun create(d: DecisionDraft, dumpId: Long? = null, commitmentId: Long? = null): Long = db.withTransaction {
        val id = db.decisions().insert(
            DecisionEntity(
                question = d.question.trim(), options = d.options.orNull(), choice = d.choice.trim(), why = d.why.orNull(),
                expectation = d.expectation.orNull(), confidence = HowSure.snap(d.confidence), reviewOn = d.reviewOn,
                createdAt = clock.instant(), commitmentId = commitmentId,
            ),
        )
        commitmentId?.let { c -> db.commitments().byId(c)?.let { db.commitments().update(it.copy(decisionId = id)) } }
        dumpId?.let { t -> db.dump().byId(t)?.let { db.dump().update(it.copy(triagedTo = Triage.DECISION, calendarOfferPending = false)) } }
        id
    }

    /** False when the 24 hours are over: nothing changed. */
    suspend fun edit(id: Long, d: DecisionDraft): Boolean {
        lockPast()
        return db.decisions().editOpen(
            id, d.question.trim(), d.options.orNull(), d.choice.trim(), d.why.orNull(), d.expectation.orNull(),
            HowSure.snap(d.confidence), d.reviewOn, openSince(),
        ) == 1
    }

    suspend fun addThought(id: Long, text: String) {
        if (text.isNotBlank()) db.decisions().addNote(DecisionNoteEntity(decisionId = id, at = clock.instant(), text = text.trim()))
    }

    /** How it went, once, with an optional line. +10 XP for looking back, whatever the outcome. */
    suspend fun review(id: Long, outcome: DecisionOutcome, learned: String? = null): Boolean {
        lockPast()
        return db.withTransaction {
            if (db.decisions().review(id, outcome, clock.instant()) != 1) return@withTransaction false
            learned?.let { addThought(id, it) }
            xp.award(XpRules.decisionKey(id), XpRules.DECISION_REVIEW, "Looked back at a decision")
            true
        }
    }

    /** Answered or "Not tonight": this evening asks for no more reviews. */
    suspend fun handledTonight() = settings.update { it.copy(decisionReviewHandled = clock.today()) }
}
