package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.DumpTag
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
        clear(c)
        c.clock.refresh()
        val db = c.db
        val now = c.clock.now()
        val today = c.clock.today()
        db.withTransaction {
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

            db.tasks().insert(TaskEntity(title = "CS203 — LUT reciprocal module", priority = 1, plannedFor = today, slot = 1, source = TaskSource.NOTION,
                dueAt = today.atTime(17, 0), context = "Due 5 PM", createdAt = now.minusDays(2)))
            db.tasks().insert(TaskEntity(title = "IMC dealer bot — tune hedge()", priority = 2, plannedFor = today, slot = 2,
                context = "Block 2–4 PM · Round 4", createdAt = now.minusDays(1)))
            val doneAt = today.atTime(7, 10)
            val cf = db.tasks().insert(TaskEntity(title = "Codeforces — 2 Div2 C problems", priority = 3, plannedFor = today, slot = 3,
                status = TaskStatus.DONE, completedAt = doneAt, createdAt = now.minusDays(1)))

            // Plan candidates for tonight.
            db.tasks().insert(TaskEntity(title = "Submit Rime.ai deck draft", priority = 1, source = TaskSource.NOTION, context = "Inter IIT · due Mon", createdAt = now.minusDays(3)))
            db.tasks().insert(TaskEntity(title = "Fix SA portal login bug", priority = 2, source = TaskSource.DUMP, createdAt = now.minusDays(2)))
            db.tasks().insert(TaskEntity(title = "Order ESP32 + HX711", priority = 3, source = TaskSource.DUMP, createdAt = now.minusDays(1)))

            // XP: 1,240 lifetime. The done task's +30 is part of it.
            db.xp().insert(XpEventEntity(key = "task:$cf", amount = 30, reason = "Done: Codeforces", at = doneAt))
            db.xp().insert(XpEventEntity(key = "seed:history", amount = 1210, reason = "Earlier progress", at = now.minusDays(30)))

            // Habits with this week's check-ins (Mon … today).
            val monday = TreatRepository.weekStart(today)
            val habits = listOf(
                HabitEntity(name = "Codeforces", scheduleCaption = "Daily · 2 problems", order = 0) to 12,
                HabitEntity(name = "Gym", scheduleCaption = "Mon–Sat", daysMask = 0b0111111, order = 1) to 16,
                HabitEntity(name = "Read 20 pages", scheduleCaption = "Most days · before bed", order = 2) to 9,
                HabitEntity(name = "Phone down 1 AM", scheduleCaption = "Daily", order = 3) to 15,
            )
            val weekPatterns = listOf(
                listOf(0, 1, 2, 3, 4, 5), listOf(0, 2, 3, 4), listOf(0, 1, 2, 3, 4), listOf(0, 1, 2, 3, 4, 5),
            )
            habits.forEachIndexed { hi, (h, monthCount) ->
                val id = db.habits().insert(h)
                val week = weekPatterns[hi].map { monday.plusDays(it.toLong()) }.filter { !it.isAfter(today) && it != monday.plusDays(2) }
                week.forEach { db.habits().check(HabitCheckEntity(id, it)) }
                // Fill the rest of the month count with earlier days this month.
                var d = today.withDayOfMonth(1)
                var added = week.count { it.month == today.month }
                while (added < monthCount && d.isBefore(monday)) {
                    if (db.habits().check(HabitCheckEntity(id, d)) != -1L) added++
                    d = d.plusDays(1)
                }
            }
            db.habits().addRestDay(RestDayEntity(monday.plusDays(2)))

            val gaming = db.treats().insert(TreatEntity(name = "Gaming hour", icon = "zap", cost = 500))
            db.treats().insert(TreatEntity(name = "Favourite meal out", icon = "gift", cost = 800))
            val movie = db.treats().insert(TreatEntity(name = "Movie night", icon = "film", cost = 600))
            db.treats().upsertIntention(IntentionEntity(weekStart = monday, text = "plan most evenings", target = 5, rewardTreatId = movie))

            // Brain dump inbox (frame 04).
            listOf(
                Triple("Ask bhaiya about the approval chain for the reimbursement portal", DumpTag.TODO, now.minusHours(2)),
                Triple("Idea: Orbit home widget shows the ring + Big 3", DumpTag.IDEA, now.minusHours(4)),
                Triple("Order ESP32 + HX711 for the pet feeder", DumpTag.TODO, now.minusDays(1)),
                Triple("Check when quant internship applications open", DumpTag.TODO, now.minusDays(1).minusHours(2)),
                Triple("Worried the CS203 report will run long", DumpTag.WORRY, now.minusDays(2)),
            ).forEach { (t, tag, at) -> db.dump().insert(DumpItemEntity(text = t, tag = tag, createdAt = at)) }

            // Notes (frame 08).
            fun note(title: String, body: String, tag: NoteTag, pinned: Boolean, fromDump: Boolean, daysAgo: Long) =
                NoteEntity(title = title, body = body, tag = tag, pinned = pinned, fromDump = fromDump,
                    createdAt = now.minusDays(daysAgo), updatedAt = now.minusDays(daysAgo))
            db.notes().insert(note("Orbit — what it's for", "A space that takes care of the rest. Reminders, thoughts, plans and progress — one space, your pace.", NoteTag.IDEA, true, false, 20))
            db.notes().insert(note("Home widget idea", "Show the ring and today's three. Tap opens Today. Evening line opens Plan.", NoteTag.IDEA, false, true, 2))
            db.notes().insert(note("IMC bot — hedge notes", "Inventory skew is the real risk in round 4. Widen quotes when skew passes 60%.", NoteTag.PROJECT, false, false, 3))
            db.notes().insert(note("Sunday, 1 Nov", "Heavy week ahead. Keep evenings light. One thing a day is enough.", NoteTag.JOURNAL, false, false, 7))
        }
        c.settings.update { it.copy(name = it.name.ifBlank { "Gurnoor" }, onboardingDone = true, freshStartDismissed = null) }
    }

    suspend fun clear(c: AppContainer) {
        val db = c.db
        db.withTransaction {
            db.tasks().clear(); db.dump().clear(); db.notes().clear()
            db.habits().clearChecks(); db.habits().clearHabits(); db.habits().clearRest()
            db.plans().clear(); db.xp().clear(); db.treats().clearRedemptions(); db.treats().clearTreats()
            db.treats().clearIntentions(); db.drops().clear()
        }
        c.settings.clearNudgeLog()
        c.settings.update { it.copy(freshStartDismissed = null) }
    }

}
