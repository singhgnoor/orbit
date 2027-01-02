package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.domain.SleepSource
import java.time.LocalDate
import java.time.LocalTime
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.Feeling
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus

/**
 * Debug only: recreates the Figma sample content so screenshots can sit next to the frames.
 * 23 planned days, 1,240 XP, today's three with one done, habits, treats, dump and notes.
 */
object SeedData {

    suspend fun seed(c: AppContainer) {
        c.clock.refresh()
        val db = c.db
        val now = c.clock.now()
        val today = c.clock.today()
        db.withTransaction {
            clear(c)
            // 22 past planned days + today's plan = 23 planned days.
            for (i in 1..22) {
                val d = today.minusDays(i.toLong() + (if (i > 15) 2 else 0))
                db.plans().upsert(DayPlanEntity(date = d, energy = Energy.STEADY, setAt = c.clock.dayClock().startOf(d).minusHours(1)))
            }
            db.plans().upsert(
                DayPlanEntity(date = today.minusDays(7), energy = Energy.STEADY, setAt = c.clock.dayClock().startOf(today.minusDays(7)).minusHours(1),
                    feeling = Feeling.HEAVY, reflection = "You said this week would be heavy. You're doing it anyway — gently."),
            )
            db.plans().upsert(DayPlanEntity(date = today, energy = Energy.FULL, setAt = c.clock.dayClock().startOf(today).minusHours(7)))

            db.tasks().insert(TaskEntity(title = "Read chapter 4", priority = 1, plannedFor = today, slot = 1, source = TaskSource.NOTION,
                dueAt = today.atTime(17, 0), context = "Due 5 PM", createdAt = now.minusDays(2)))
            db.tasks().insert(TaskEntity(title = "Fix login page", priority = 2, plannedFor = today, slot = 2,
                context = "Block 2–4 PM", createdAt = now.minusDays(1)))
            val doneAt = today.atTime(7, 10)
            val cf = db.tasks().insert(TaskEntity(title = "Codeforces — 2 Div2 C problems", priority = 3, plannedFor = today, slot = 3,
                status = TaskStatus.DONE, completedAt = doneAt, createdAt = now.minusDays(1)))

            // Plan candidates for tonight.
            db.tasks().insert(TaskEntity(title = "Draft project report", priority = 1, source = TaskSource.NOTION, context = "Project · due Mon", createdAt = now.minusDays(3)))
            db.tasks().insert(TaskEntity(title = "Reply to Sam", priority = 2, source = TaskSource.DUMP, createdAt = now.minusDays(2)))
            db.tasks().insert(TaskEntity(title = "Order a desk lamp", priority = 3, source = TaskSource.DUMP, createdAt = now.minusDays(1)))

            // XP: 1,240 lifetime. The done task's +30 is part of it.
            db.xp().insert(XpEventEntity(key = "task:$cf", amount = 30, reason = "Done: Codeforces", at = doneAt))
            db.xp().insert(XpEventEntity(key = "seed:history", amount = 1210, reason = "Earlier progress", at = now.minusDays(30)))

            // Anchors = the four defaults (DAILY_LOG_SPEC §8), with some history for the Week view.
            val monday = TreatRepository.weekStart(today)
            val ids = DefaultAnchors.all.mapIndexed { i, h -> db.habits().insert(h.copy(order = i)) }
            val (cfAnchor, meditate, plan, read) = ids
            val history = listOf(
                Triple(cfAnchor, CheckSource.AUTO, 3) to listOf(1, 2, 3, 5, 6, 8, 9, 10, 12, 13),
                Triple(meditate, CheckSource.MANUAL, 1) to listOf(1, 2, 4, 5, 6, 7, 9, 11, 12, 13),
                Triple(plan, CheckSource.AUTO, 1) to listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13),
                Triple(read, CheckSource.MANUAL, 1) to listOf(2, 3, 6, 9, 10, 13),
            )
            history.forEach { (h, days) ->
                days.map { today.minusDays(it.toLong()) }.filter { it != monday.plusDays(2) }.forEach { d ->
                    db.habits().upsertCheck(HabitCheckEntity(h.first, d, h.second, h.third, c.clock.toInstant(d.atTime(21, 0))))
                }
            }
            // Today: Codeforces auto 3/3, Meditate manual at 07:40, Plan tomorrow auto at 21:12, Read open.
            db.habits().upsertCheck(HabitCheckEntity(cfAnchor, today, CheckSource.AUTO, 3, c.clock.toInstant(today.atTime(19, 30))))
            db.habits().upsertCheck(HabitCheckEntity(meditate, today, CheckSource.MANUAL, 1, c.clock.toInstant(today.atTime(7, 40))))
            db.habits().upsertCheck(HabitCheckEntity(plan, today, CheckSource.AUTO, 1, c.clock.toInstant(today.atTime(21, 12))))
            if (monday.plusDays(2).isBefore(today)) db.habits().addRestDay(RestDayEntity(monday.plusDays(2)))

            // Moods: the last 8 days end calm, happy, okay, —, drained, sad, calm, happy (today, unsealed).
            val recent = listOf(Mood.CALM, Mood.HAPPY, Mood.OKAY, null, Mood.DRAINED, Mood.SAD, Mood.CALM, Mood.HAPPY)
            val earlier = listOf(Mood.CALM, Mood.OKAY, Mood.HAPPY, null, Mood.CALM, Mood.HAPPY)
            (earlier + recent).forEachIndexed { i, m ->
                val d = today.minusDays((13 - i).toLong())
                if (m == null) return@forEachIndexed
                val isToday = d == today
                val at = c.clock.toInstant(d.atTime(22, 10))
                db.log().upsertMood(
                    MoodEntryEntity(
                        date = d, mood = m,
                        reasons = if (isToday || i % 3 == 0) setOf("Deep work", "People") else setOf("Good sleep"),
                        loggedAt = at, sealedAt = if (isToday) null else at,
                    ),
                )
            }

            // Sleep: 7 confirmed nights, then today's unconfirmed screen guess 01:10 → 08:05 (score 78).
            val nights = listOf(
                LocalTime.of(23, 50) to LocalTime.of(7, 20), LocalTime.of(0, 10) to LocalTime.of(7, 30),
                LocalTime.of(0, 20) to LocalTime.of(7, 30), LocalTime.of(0, 30) to LocalTime.of(7, 45),
                LocalTime.of(0, 30) to LocalTime.of(7, 40), LocalTime.of(0, 40) to LocalTime.of(7, 50),
                LocalTime.of(1, 0) to LocalTime.of(8, 0),
            )
            suspend fun sleep(date: LocalDate, bed: LocalTime, wake: LocalTime, confirmed: Boolean, source: SleepSource) {
                val w = date.atTime(wake)
                val b = if (bed.isAfter(LocalTime.NOON)) date.minusDays(1).atTime(bed) else date.atTime(bed)
                db.log().upsertSleep(
                    SleepEntryEntity(date, c.clock.toInstant(b), c.clock.toInstant(w), source, if (confirmed) c.clock.toInstant(w.plusMinutes(20)) else null),
                )
            }
            nights.forEachIndexed { i, (b, w) -> sleep(today.minusDays(7L - i), b, w, true, SleepSource.SCREEN_GUESS) }
            sleep(today, LocalTime.of(1, 10), LocalTime.of(8, 5), false, SleepSource.SCREEN_GUESS)

            val gaming = db.treats().insert(TreatEntity(name = "Gaming hour", icon = "zap", cost = 500))
            db.treats().insert(TreatEntity(name = "Favourite meal out", icon = "gift", cost = 800))
            val movie = db.treats().insert(TreatEntity(name = "Movie night", icon = "film", cost = 600))
            db.treats().upsertIntention(IntentionEntity(weekStart = monday, text = "plan most evenings", target = 5, rewardTreatId = movie))

            // Brain dump inbox (frame 04).
            listOf(
                Triple("Ask the library about booking a group study room for Thursday", DumpTag.TODO, now.minusHours(2)),
                Triple("Idea: Orbit home widget shows the ring + Big 3", DumpTag.IDEA, now.minusHours(4)),
                Triple("Order a desk lamp for the study table", DumpTag.TODO, now.minusDays(1)),
                Triple("Check when the summer lab opens", DumpTag.TODO, now.minusDays(1).minusHours(2)),
                Triple("Worried the project report will run long", DumpTag.WORRY, now.minusDays(2)),
            ).forEach { (t, tag, at) -> db.dump().insert(DumpItemEntity(text = t, tag = tag, createdAt = at)) }

            // Notes (frame 08).
            fun note(title: String, body: String, tag: NoteTag, pinned: Boolean, fromDump: Boolean, daysAgo: Long) =
                NoteEntity(title = title, body = body, tag = tag, pinned = pinned, fromDump = fromDump,
                    createdAt = now.minusDays(daysAgo), updatedAt = now.minusDays(daysAgo))
            db.notes().insert(note("Orbit — what it's for", "A space that takes care of the rest. Reminders, thoughts, plans and progress — one space, your pace.", NoteTag.IDEA, true, false, 20))
            db.notes().insert(note("Home widget idea", "Show the ring and today's three. Tap opens Today. Evening line opens Plan.", NoteTag.IDEA, false, true, 2))
            db.notes().insert(note("Project report — notes", "Start with the results table. Keep the intro to half a page.", NoteTag.PROJECT, false, false, 3))
            db.notes().insert(note("Sunday, 1 Nov", "Heavy week ahead. Keep evenings light. One thing a day is enough.", NoteTag.JOURNAL, false, false, 7))
        }
        c.settings.update { it.copy(name = it.name.ifBlank { "Singh" }, onboardingDone = true, freshStartDismissed = null) }
        CalendarSeed.seed(c)
        ChoicesSeed.seed(c)
        WeekSeed.seed(c)
    }

    suspend fun clear(c: AppContainer) {
        val db = c.db
        db.withTransaction {
            db.tasks().clear(); db.dump().clear(); db.notes().clear()
            db.habits().clearChecks(); db.habits().clearHabits(); db.habits().clearRest()
            db.week().clearSessions(); db.week().clearPlans(); db.week().clearRhythms()
            db.plans().clear(); db.xp().clear(); db.treats().clearRedemptions(); db.treats().clearTreats()
            db.treats().clearIntentions(); db.drops().clear()
            db.log().clearMoods(); db.log().clearSleep()
            db.commitments().clearSampleChanges(); db.commitments().clearSample()
            db.decisions().clearSampleNotes(); db.decisions().clearSample()
        }
        CalendarSeed.clear(c)
        c.settings.clearNudgeLog()
        c.settings.update { it.copy(freshStartDismissed = null) }
    }

}
