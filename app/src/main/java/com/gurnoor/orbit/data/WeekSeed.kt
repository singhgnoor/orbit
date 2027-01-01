package com.gurnoor.orbit.data

import androidx.room.withTransaction
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.PartOfDay
import com.gurnoor.orbit.domain.Weeks

/** Orbit dev only: invented weekly rhythms and this week's things for the 4.0 screens (after [SeedData.clear]). Nothing is written to a calendar. */
object WeekSeed {
    suspend fun seed(c: AppContainer) {
        val db = c.db
        val today = c.clock.today()
        val monday = Weeks.start(today)
        db.withTransaction {
            val order = db.habits().activeOnce().size
            val gym = db.habits().insert(
                HabitEntity(name = "Gym", icon = "target", order = order, timesPerWeek = 4, sessionMin = 60, windowStart = PartOfDay.EVENING.from, windowEnd = PartOfDay.EVENING.to),
            )
            val run = db.habits().insert(
                HabitEntity(name = "Morning run", icon = "target", order = order + 1, timesPerWeek = 2, sessionMin = 30, windowStart = PartOfDay.MORNING.from, windowEnd = PartOfDay.MORNING.to),
            )
            // Last week, for "Same as last week"; and this week's days that went by.
            suspend fun session(habit: Long, day: Long, start: Int, minutes: Int) {
                val d = monday.plusDays(day)
                if (!d.isBefore(today)) return
                db.week().insertSession(RhythmSessionEntity(habitId = habit, date = d, start = start, minutes = minutes))
                db.habits().upsertCheck(HabitCheckEntity(habit, d, CheckSource.MANUAL, 1, c.clock.toInstant(d.atTime(21, 0))))
            }
            listOf(-7L, -6L, -4L, -2L, 0L, 1L).forEach { session(gym, it, 18 * 60, 60) }
            listOf(-5L, -3L, 2L).forEach { session(run, it, 7 * 60, 30) }

            val week = Weeks.toPlan(today)
            listOf("Return the library books", "Call the dentist", "Sort out the lab notes").forEach { t ->
                db.tasks().insert(TaskEntity(title = t, weekOf = week, createdAt = c.clock.now().minusDays(1)).withGuessedSize())
            }
        }
    }
}
