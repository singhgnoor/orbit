package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.domain.DecisionLock
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.domain.TaskStatus
import java.time.LocalDate

/** Orbit dev only: invented commitments and decisions for the 3.1 screens (after [SeedData.clear]). */
object ChoicesSeed {
    suspend fun seed(c: AppContainer) {
        val db = c.db
        val today = c.clock.today()
        fun at(d: LocalDate, h: Int, m: Int = 0) = c.clock.toInstant(d.atTime(h, m))
        db.withTransaction {
            suspend fun commitment(title: String, hours: Float, ago: Long, status: CommitmentStatus, changedAgo: Long = ago, end: LocalDate? = null, gave: String? = null): Long {
                val id = db.commitments().insert(
                    CommitmentEntity(title = title, hoursPerWeek = hours, startDate = today.minusDays(ago), endDate = end, status = status, gaveWay = gave,
                        createdAt = at(today.minusDays(ago), 19), statusChangedAt = at(today.minusDays(changedAgo), 19)),
                )
                val first = if (status == CommitmentStatus.PAUSED || status == CommitmentStatus.FINISHED) CommitmentStatus.ACTIVE else status
                db.commitments().insertChange(CommitmentChangeEntity(commitmentId = id, at = at(today.minusDays(ago), 19), field = "status", to = first.name))
                if (first != status) db.commitments().insertChange(CommitmentChangeEntity(commitmentId = id, at = at(today.minusDays(changedAgo), 19), field = "status", from = first.name, to = status.name))
                return id
            }
            val club = commitment("Robotics club", 5f, 40, CommitmentStatus.ACTIVE, gave = "Rest")
            commitment("Weekend tutoring", 3f, 20, CommitmentStatus.ACTIVE, end = today.plusWeeks(8))
            val elective = commitment("Evening elective", 6f, 12, CommitmentStatus.ACTIVE, end = today.plusWeeks(14))
            commitment("Poster team", 2f, 60, CommitmentStatus.PAUSED, changedAgo = 15)
            commitment("Reading group", 1.5f, 120, CommitmentStatus.FINISHED, changedAgo = 30)
            commitment("Hackathon: CityHack", 8f, 25, CommitmentStatus.DECLINED)
            commitment("Volunteer at the library", 4f, 1, CommitmentStatus.SLEEPING)

            // Work already placed for the club over the last weeks.
            listOf(Triple("Solder the sensor board", 16L, 150), Triple("Test the line follower", 11L, 180), Triple("Write the club demo notes", 6L, 90)).forEach { (t, ago, min) ->
                val d = today.minusDays(ago)
                db.tasks().insert(
                    TaskEntity(title = t, plannedFor = d, slot = 1, status = TaskStatus.DONE, completedAt = d.atTime(20, 0), createdAt = d.minusDays(1).atTime(20, 0),
                        size = TaskSize.DEEP, sizeConfirmed = true, scheduledStart = at(d, 17), scheduledEnd = at(d, 17).plusSeconds(min * 60L), commitmentId = club),
                )
            }

            suspend fun decision(q: String, choice: String, sure: Int, madeAgo: Long, due: LocalDate, why: String? = null, expect: String? = null, options: String? = null, outcome: DecisionOutcome? = null, commitment: Long? = null): Long {
                val made = at(today.minusDays(madeAgo), 18, 30)
                return db.decisions().insert(
                    DecisionEntity(question = q, options = options, choice = choice, why = why, expectation = expect, confidence = sure, reviewOn = due,
                        createdAt = made, lockedAt = if (madeAgo > 1) DecisionLock.locksAt(made) else null, outcome = outcome,
                        reviewedAt = outcome?.let { at(due, 21) }, commitmentId = commitment),
                )
            }
            val e = decision("Take the evening elective?", "Yes, take it", 75, 30, today, "It's the only term it runs", "Two calm evenings a week, and I keep my Sundays", "Take it now, wait a year, or sit in without credit", commitment = elective)
            db.commitments().byId(elective)?.let { db.commitments().update(it.copy(decisionId = e)) }
            decision("Which laptop to buy?", "The lighter one", 65, 29, today, "I carry it every day", "I stop leaving it at home")
            decision("Move the desk to the window?", "Try it for a month", 60, 0, today.plusMonths(1), "More light in the morning")
            val past = listOf(
                Triple("Join the robotics club?", 80, DecisionOutcome.AS_EXPECTED), Triple("Switch note apps?", 70, DecisionOutcome.DIFFERENTLY),
                Triple("Study with a group?", 75, DecisionOutcome.PARTLY), Triple("Share a flat next year?", 75, DecisionOutcome.AS_EXPECTED),
                Triple("Start the project early?", 80, DecisionOutcome.AS_EXPECTED), Triple("Morning gym slot?", 90, DecisionOutcome.DIFFERENTLY),
                Triple("Drop the second lab?", 85, DecisionOutcome.AS_EXPECTED), Triple("Cook on Sundays?", 95, DecisionOutcome.AS_EXPECTED),
                Triple("Learn the guitar this term?", 55, DecisionOutcome.PARTLY), Triple("Take the train instead?", 60, DecisionOutcome.AS_EXPECTED),
                Triple("Buy the better headphones?", 50, DecisionOutcome.DIFFERENTLY),
            )
            past.forEachIndexed { i, (q, sure, o) ->
                val due = today.minusDays(4L + i * 6)
                val id = decision(q, if (o == DecisionOutcome.DIFFERENTLY) "Yes, give it a go" else "Yes", sure, 34L + i * 6, due, outcome = o)
                if (i == 1) db.decisions().addNote(DecisionNoteEntity(decisionId = id, at = at(due, 21), text = "The old app was fine. I wanted a fresh start, not new software."))
            }
        }
        c.settings.update { it.copy(sleepOnItHandled = null, decisionReviewHandled = null) }
    }
}
