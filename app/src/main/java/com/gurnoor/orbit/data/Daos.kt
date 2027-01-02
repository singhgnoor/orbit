package com.gurnoor.orbit.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.domain.EventSource
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@Dao
interface TaskDao {
    /** Let-go tasks never show on a day (they're off every list, kept in history). */
    @Query("SELECT * FROM tasks WHERE plannedFor = :date AND status != 'LET_GO' ORDER BY CASE WHEN slot IS NULL THEN 99 ELSE slot END, createdAt")
    fun plannedFor(date: LocalDate): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE plannedFor = :date AND status != 'LET_GO' ORDER BY CASE WHEN slot IS NULL THEN 99 ELSE slot END, createdAt")
    suspend fun plannedForOnce(date: LocalDate): List<TaskEntity>

    /** Everything ever planned for a day, let-go included (Look back, "Is Orbit helping?"). */
    @Query("SELECT * FROM tasks WHERE plannedFor = :date OR carriedFrom = :date OR (status = 'DONE' AND completedAt >= :from AND completedAt < :to)")
    suspend fun touchingDay(date: LocalDate, from: LocalDateTime, to: LocalDateTime): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE status = 'OPEN' ORDER BY createdAt") suspend fun allOpen(): List<TaskEntity>
    @Query("SELECT * FROM tasks") suspend fun all(): List<TaskEntity>
    /** Tasks planned in [from, to] or finished since [doneFrom], for patterns over the last weeks. */
    @Query("SELECT * FROM tasks WHERE (plannedFor >= :from AND plannedFor <= :to) OR completedAt >= :doneFrom")
    suspend fun inDays(from: LocalDate, to: LocalDate, doneFrom: LocalDateTime): List<TaskEntity>

    /** Unscheduled open tasks: Plan candidates ("from earlier", Notion, dump → task). */
    @Query("SELECT * FROM tasks WHERE status = 'OPEN' AND plannedFor IS NULL ORDER BY suggestNext DESC, priority, createdAt DESC")
    fun unscheduledOpen(): Flow<List<TaskEntity>>

    /** "Sometime this week", the done ones too. */
    @Query("SELECT * FROM tasks WHERE weekOf = :weekStart AND status != 'LET_GO' ORDER BY createdAt, id") fun forWeek(weekStart: LocalDate): Flow<List<TaskEntity>>

    /** Open tasks with a time that only Orbit knows about (the others are on the calendar). */
    @Query("SELECT * FROM tasks WHERE status = 'OPEN' AND calendarEventId IS NULL AND scheduledStart >= :from AND scheduledStart < :to")
    fun timedInOrbit(from: Instant, to: Instant): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun byId(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE calendarEventId = :eventId LIMIT 1")
    suspend fun byCalendarEventId(eventId: Long): TaskEntity?

    /** The Quick ones share one event. */
    @Query("SELECT * FROM tasks WHERE calendarEventId = :eventId")
    suspend fun allByCalendarEventId(eventId: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE source = 'NOTION' AND externalId = :externalId LIMIT 1")
    suspend fun byNotionId(externalId: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE source = 'NOTION' AND status = 'OPEN' AND plannedFor IS NULL")
    suspend fun openNotionUnplanned(): List<TaskEntity>

    @Insert suspend fun insert(task: TaskEntity): Long
    @Update suspend fun update(task: TaskEntity)
    @Delete suspend fun delete(task: TaskEntity)

    /** Rollover: open tasks from earlier days move on quietly. Idempotent. */
    @Query("UPDATE tasks SET carriedFrom = plannedFor, plannedFor = NULL, slot = NULL, carryCount = carryCount + 1 WHERE status = 'OPEN' AND plannedFor IS NOT NULL AND plannedFor < :today")
    suspend fun rollover(today: LocalDate): Int

    /**
     * Clear the Big 3 of a day before re-saving it (its tasks go back to unscheduled). Orbit 3:
     * tasks on the day outside the Big 3 (quick add, "Move it" quick ones) stay on the day.
     */
    @Query("UPDATE tasks SET plannedFor = NULL, slot = NULL WHERE plannedFor = :date AND status = 'OPEN' AND slot IS NOT NULL")
    suspend fun unplanOpen(date: LocalDate)

    @Query("SELECT COUNT(*) FROM tasks WHERE status = 'DONE' AND completedAt >= :from AND completedAt < :to")
    fun doneBetween(from: LocalDateTime, to: LocalDateTime): Flow<Int>

    @Query("DELETE FROM tasks") suspend fun clear()
}

@Dao
interface DumpDao {
    @Query("SELECT * FROM dump_items WHERE triagedTo = 'NONE' ORDER BY createdAt DESC")
    fun inbox(): Flow<List<DumpItemEntity>>

    /** The Dump screen's inbox: untriaged thoughts plus ones that went on the calendar (shown with their meta). */
    @Query("SELECT * FROM dump_items WHERE triagedTo IN ('NONE', 'CALENDAR') ORDER BY createdAt DESC")
    fun inboxWithCalendar(): Flow<List<DumpItemEntity>>

    @Query("SELECT * FROM dump_items WHERE id = :id") suspend fun byId(id: Long): DumpItemEntity?
    @Query("SELECT * FROM dump_items WHERE calendarEventId = :eventId LIMIT 1") suspend fun byCalendarEventId(eventId: Long): DumpItemEntity?
    @Query("SELECT COUNT(*) FROM dump_items WHERE triagedTo = 'NONE'") suspend fun untriagedCount(): Int
    /** Quick capture: thoughts whose calendar question waits for the app (QUICK_CAPTURE_SPEC 6.8), newest first. */
    @Query("SELECT * FROM dump_items WHERE calendarOfferPending = 1 AND triagedTo = 'NONE' ORDER BY createdAt DESC")
    suspend fun pendingOffers(): List<DumpItemEntity>
    @Query("SELECT COUNT(*) FROM dump_items WHERE createdAt >= :from AND createdAt < :to") suspend fun createdBetween(from: LocalDateTime, to: LocalDateTime): Int
    @Insert suspend fun insert(item: DumpItemEntity): Long
    @Update suspend fun update(item: DumpItemEntity)
    @Delete suspend fun delete(item: DumpItemEntity)
    @Query("DELETE FROM dump_items") suspend fun clear()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAt DESC")
    fun all(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id") suspend fun byId(id: Long): NoteEntity?
    @Query("SELECT * FROM notes WHERE pinned = 1 AND createdAt <= :before")
    suspend fun pinnedBefore(before: LocalDateTime): List<NoteEntity>
    @Insert suspend fun insert(note: NoteEntity): Long
    @Update suspend fun update(note: NoteEntity)
    @Delete suspend fun delete(note: NoteEntity)
    @Query("DELETE FROM notes") suspend fun clear()
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY `order`, id") fun active(): Flow<List<HabitEntity>>
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY `order`, id") suspend fun activeOnce(): List<HabitEntity>
    @Query("SELECT * FROM habits") fun all(): Flow<List<HabitEntity>>
    @Query("SELECT * FROM habits WHERE archived = 1 ORDER BY id DESC") suspend fun archivedOnce(): List<HabitEntity>
    @Query("SELECT * FROM habits WHERE id = :id") suspend fun byId(id: Long): HabitEntity?
    @Query("SELECT * FROM habit_checks WHERE date >= :from AND date <= :to") fun checksBetween(from: LocalDate, to: LocalDate): Flow<List<HabitCheckEntity>>
    @Query("SELECT * FROM habit_checks WHERE habitId = :habitId AND date = :date") suspend fun checksFor(habitId: Long, date: LocalDate): List<HabitCheckEntity>
    @Query("SELECT COUNT(*) FROM habits") suspend fun count(): Int
    @Insert suspend fun insert(habit: HabitEntity): Long
    @Update suspend fun update(habit: HabitEntity)
    @Update suspend fun updateAll(habits: List<HabitEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun check(check: HabitCheckEntity): Long
    @Upsert suspend fun upsertCheck(check: HabitCheckEntity)
    @Query("SELECT * FROM rest_days WHERE date >= :from AND date <= :to") fun restDaysBetween(from: LocalDate, to: LocalDate): Flow<List<RestDayEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addRestDay(day: RestDayEntity)
    @Query("DELETE FROM rest_days WHERE date = :date") suspend fun removeRestDay(date: LocalDate)
    @Query("DELETE FROM habits") suspend fun clearHabits()
    @Query("DELETE FROM habit_checks") suspend fun clearChecks()
    @Query("DELETE FROM rest_days") suspend fun clearRest()
}

@Dao
interface LogDao {
    @Query("SELECT * FROM mood_entries WHERE date = :date") fun mood(date: LocalDate): Flow<MoodEntryEntity?>
    @Query("SELECT * FROM mood_entries WHERE date = :date") suspend fun moodOnce(date: LocalDate): MoodEntryEntity?
    @Query("SELECT * FROM mood_entries WHERE date >= :from AND date <= :to ORDER BY date") fun moodsBetween(from: LocalDate, to: LocalDate): Flow<List<MoodEntryEntity>>
    @Upsert suspend fun upsertMood(m: MoodEntryEntity)

    @Query("SELECT * FROM sleep_entries WHERE date = :date") fun sleep(date: LocalDate): Flow<SleepEntryEntity?>
    @Query("SELECT * FROM sleep_entries WHERE date = :date") suspend fun sleepOnce(date: LocalDate): SleepEntryEntity?
    @Query("SELECT * FROM sleep_entries WHERE date >= :from AND date <= :to ORDER BY date") fun sleepBetween(from: LocalDate, to: LocalDate): Flow<List<SleepEntryEntity>>
    @Query("SELECT * FROM sleep_entries WHERE confirmedAt IS NOT NULL AND date < :before ORDER BY date DESC LIMIT :limit")
    suspend fun confirmedBefore(before: LocalDate, limit: Int): List<SleepEntryEntity>
    @Upsert suspend fun upsertSleep(s: SleepEntryEntity)
    @Query("DELETE FROM sleep_entries WHERE date = :date") suspend fun deleteSleep(date: LocalDate)

    @Query("DELETE FROM mood_entries") suspend fun clearMoods()
    @Query("DELETE FROM sleep_entries") suspend fun clearSleep()
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM day_plans WHERE date = :date") fun plan(date: LocalDate): Flow<DayPlanEntity?>
    @Query("SELECT * FROM day_plans WHERE date = :date") suspend fun planOnce(date: LocalDate): DayPlanEntity?
    @Upsert suspend fun upsert(plan: DayPlanEntity)
    /** Planned days only ever increase: every plan that was set counts, forever. */
    @Query("SELECT COUNT(*) FROM day_plans WHERE setAt IS NOT NULL") fun plannedDays(): Flow<Int>
    @Query("SELECT * FROM day_plans WHERE reflection IS NOT NULL AND reflection != '' AND date <= :before")
    suspend fun reflectionsBefore(before: LocalDate): List<DayPlanEntity>
    @Query("SELECT COUNT(*) FROM day_plans WHERE setAt IS NOT NULL AND date >= :from AND date <= :to") fun plannedBetween(from: LocalDate, to: LocalDate): Flow<Int>
    @Query("DELETE FROM day_plans") suspend fun clear()
}

@Dao
interface XpDao {
    @Query("SELECT COALESCE(SUM(amount), 0) FROM xp_events") fun lifetime(): Flow<Int>
    @Query("SELECT COALESCE(SUM(amount), 0) FROM xp_events") suspend fun lifetimeOnce(): Int
    @Query("SELECT COALESCE(SUM(amount), 0) FROM xp_events WHERE at >= :from AND at < :to") fun earnedBetween(from: LocalDateTime, to: LocalDateTime): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(event: XpEventEntity): Long
    @Query("DELETE FROM xp_events WHERE `key` = :key") suspend fun deleteKey(key: String)
    @Query("SELECT COUNT(*) FROM xp_events WHERE `key` = :key") suspend fun has(key: String): Int
    @Query("DELETE FROM xp_events") suspend fun clear()
}

@Dao
interface TreatDao {
    @Query("SELECT * FROM treats WHERE archived = 0 ORDER BY cost") fun active(): Flow<List<TreatEntity>>
    @Query("SELECT * FROM treats WHERE archived = 0") suspend fun activeOnce(): List<TreatEntity>
    @Query("SELECT * FROM treats WHERE id = :id") suspend fun byId(id: Long): TreatEntity?
    @Insert suspend fun insert(treat: TreatEntity): Long
    @Update suspend fun update(treat: TreatEntity)
    @Query("SELECT COALESCE(SUM(cost), 0) FROM treat_redemptions") fun redeemedTotal(): Flow<Int>
    @Insert suspend fun redeem(r: TreatRedemptionEntity): Long
    @Query("SELECT * FROM intentions WHERE weekStart = :weekStart") fun intention(weekStart: LocalDate): Flow<IntentionEntity?>
    @Upsert suspend fun upsertIntention(i: IntentionEntity)
    @Query("DELETE FROM treats") suspend fun clearTreats()
    @Query("DELETE FROM treat_redemptions") suspend fun clearRedemptions()
    @Query("DELETE FROM intentions") suspend fun clearIntentions()
}

@Dao
interface DropDao {
    @Query("SELECT * FROM drop_events WHERE date = :date") fun drop(date: LocalDate): Flow<DropEventEntity?>
    @Query("SELECT * FROM drop_events WHERE date = :date") suspend fun dropOnce(date: LocalDate): DropEventEntity?
    @Query("SELECT * FROM drop_events WHERE kind = 'TREAT_DISCOUNT' AND date >= :from AND date <= :to")
    fun discountsBetween(from: LocalDate, to: LocalDate): Flow<List<DropEventEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(drop: DropEventEntity): Long
    @Update suspend fun update(drop: DropEventEntity)
    @Query("DELETE FROM drop_events") suspend fun clear()
}

@Dao
interface CalendarDao {
    // Ledger.
    @Insert suspend fun insertEvent(e: OrbitEventEntity): Long
    @Update suspend fun updateEvent(e: OrbitEventEntity)
    @Query("DELETE FROM orbit_events WHERE id = :id") suspend fun deleteEvent(id: Long)
    @Query("SELECT * FROM orbit_events WHERE id = :id") suspend fun event(id: Long): OrbitEventEntity?
    @Query("SELECT * FROM orbit_events WHERE sourceRef = :ref LIMIT 1") suspend fun eventByRef(ref: String): OrbitEventEntity?
    @Query("SELECT * FROM orbit_events WHERE calendarEventId = :eventId LIMIT 1") suspend fun eventByCalendarId(eventId: Long): OrbitEventEntity?
    @Query("SELECT * FROM orbit_events") fun events(): Flow<List<OrbitEventEntity>>
    @Query("SELECT * FROM orbit_events") suspend fun eventsOnce(): List<OrbitEventEntity>
    @Query("SELECT * FROM orbit_events WHERE `end` > :from AND start < :to") suspend fun eventsBetween(from: Instant, to: Instant): List<OrbitEventEntity>
    @Query("SELECT * FROM orbit_events WHERE source = :source") suspend fun eventsBySource(source: EventSource): List<OrbitEventEntity>
    /** Events on their way out: nothing may find and reuse them any more. */
    @Query("UPDATE orbit_events SET sourceRef = NULL WHERE id IN (:ids)") suspend fun clearRefs(ids: Collection<Long>)
    @Query("SELECT sourceRef FROM orbit_events WHERE sourceRef IS NOT NULL") fun refs(): Flow<List<String>>
    @Query("DELETE FROM orbit_events") suspend fun clearEvents()

    // Contests.
    @Query("SELECT * FROM contest_cache ORDER BY startAt") fun contests(): Flow<List<ContestCacheEntity>>
    @Query("SELECT * FROM contest_cache WHERE contestId = :id") suspend fun contest(id: Long): ContestCacheEntity?
    @Query("SELECT MAX(fetchedAt) FROM contest_cache") suspend fun contestsFetchedAt(): Instant?
    @Upsert suspend fun upsertContests(c: List<ContestCacheEntity>)
    @Query("UPDATE contest_cache SET dismissedAt = :at WHERE contestId = :id") suspend fun dismissContest(id: Long, at: Instant)
    @Query("DELETE FROM contest_cache WHERE startAt < :before") suspend fun pruneContests(before: Instant)
    @Query("DELETE FROM contest_cache") suspend fun clearContests()

    // Timetable.
    @Query("SELECT * FROM semesters ORDER BY startDate DESC, id DESC LIMIT 1") fun latestSemester(): Flow<SemesterEntity?>
    @Query("SELECT * FROM semesters ORDER BY startDate DESC, id DESC LIMIT 1") suspend fun latestSemesterOnce(): SemesterEntity?
    @Query("SELECT * FROM semesters WHERE id = :id") suspend fun semester(id: Long): SemesterEntity?
    @Insert suspend fun insertSemester(s: SemesterEntity): Long
    @Update suspend fun updateSemester(s: SemesterEntity)
    @Query("DELETE FROM semesters WHERE id = :id") suspend fun deleteSemester(id: Long)
    @Query("SELECT * FROM courses WHERE semesterId = :semesterId ORDER BY id") fun courses(semesterId: Long): Flow<List<CourseEntity>>
    @Query("SELECT * FROM courses WHERE semesterId = :semesterId ORDER BY id") suspend fun coursesOnce(semesterId: Long): List<CourseEntity>
    @Insert suspend fun insertCourse(c: CourseEntity): Long
    @Update suspend fun updateCourse(c: CourseEntity)
    @Query("DELETE FROM courses WHERE id = :id") suspend fun deleteCourse(id: Long)
    @Query("SELECT s.* FROM course_slots s JOIN courses c ON c.id = s.courseId WHERE c.semesterId = :semesterId ORDER BY s.dayOfWeek, s.start")
    fun slots(semesterId: Long): Flow<List<CourseSlotEntity>>
    @Query("SELECT s.* FROM course_slots s JOIN courses c ON c.id = s.courseId WHERE c.semesterId = :semesterId ORDER BY s.dayOfWeek, s.start")
    suspend fun slotsOnce(semesterId: Long): List<CourseSlotEntity>
    @Query("SELECT * FROM course_slots WHERE id = :id") suspend fun slot(id: Long): CourseSlotEntity?
    @Query("SELECT * FROM courses WHERE id = :id") suspend fun course(id: Long): CourseEntity?
    @Query("SELECT * FROM course_slots WHERE courseId = :courseId ORDER BY dayOfWeek, start") suspend fun slotsOf(courseId: Long): List<CourseSlotEntity>
    @Upsert suspend fun upsertCourse(c: CourseEntity)
    @Upsert suspend fun upsertSlots(s: List<CourseSlotEntity>)
    @Insert suspend fun insertSlot(s: CourseSlotEntity): Long
    @Update suspend fun updateSlot(s: CourseSlotEntity)
    @Query("DELETE FROM course_slots WHERE id = :id") suspend fun deleteSlot(id: Long)
    @Query("DELETE FROM course_slots WHERE courseId = :courseId") suspend fun deleteSlotsOf(courseId: Long)
    // Days off.
    @Query("SELECT * FROM days_off ORDER BY fromDate, id") fun daysOff(): Flow<List<DayOffEntity>>
    @Query("SELECT * FROM days_off ORDER BY fromDate, id") suspend fun daysOffOnce(): List<DayOffEntity>
    @Query("SELECT * FROM days_off WHERE id = :id") suspend fun dayOff(id: Long): DayOffEntity?
    @Upsert suspend fun upsertDayOff(d: DayOffEntity)
    @Insert suspend fun insertDayOff(d: DayOffEntity): Long
    @Query("DELETE FROM days_off WHERE id = :id") suspend fun deleteDayOff(id: Long)
    @Query("DELETE FROM days_off") suspend fun clearDaysOff()

    @Query("DELETE FROM semesters") suspend fun clearSemesters()
    @Query("DELETE FROM courses") suspend fun clearCourses()
    @Query("DELETE FROM course_slots") suspend fun clearSlots()
}

/** Online courses (COURSES_SPEC). */
@Dao
interface StudyDao {
    @Query("SELECT * FROM study_plans WHERE removed = 0 ORDER BY id") fun plans(): Flow<List<StudyPlanEntity>>
    @Query("SELECT * FROM study_plans WHERE removed = 0 ORDER BY id") suspend fun plansOnce(): List<StudyPlanEntity>
    @Query("SELECT * FROM study_plans WHERE id = :id") suspend fun plan(id: Long): StudyPlanEntity?
    @Insert suspend fun insertPlan(p: StudyPlanEntity): Long
    @Update suspend fun updatePlan(p: StudyPlanEntity)
    @Upsert suspend fun upsertPlan(p: StudyPlanEntity)
    @Query("DELETE FROM study_plans WHERE id = :id") suspend fun deletePlan(id: Long)
    @Query("SELECT * FROM study_slots ORDER BY id") fun slots(): Flow<List<StudySlotEntity>>
    @Query("SELECT * FROM study_slots WHERE planId = :planId ORDER BY id") suspend fun slotsOf(planId: Long): List<StudySlotEntity>
    @Query("SELECT * FROM study_slots WHERE id = :id") suspend fun slot(id: Long): StudySlotEntity?
    @Insert suspend fun insertSlot(s: StudySlotEntity): Long
    @Upsert suspend fun upsertSlots(s: List<StudySlotEntity>)
    @Query("DELETE FROM study_slots WHERE id = :id") suspend fun deleteSlot(id: Long)

    /** Orbit dev's sample data and tests only. */
    @Query("DELETE FROM study_plans") suspend fun clearPlans()
    @Query("DELETE FROM study_slots") suspend fun clearSlots()
}

/** Orbit 3 (ORBIT_3_SPEC §5.5, §5.6, §7.1). Nothing here is ever deleted. */
@Dao
interface ShapeDao {
    @Query("SELECT * FROM everyday_blocks ORDER BY `order`, id") fun everyday(): Flow<List<EverydayBlockEntity>>
    @Query("SELECT * FROM everyday_blocks ORDER BY `order`, id") suspend fun everydayOnce(): List<EverydayBlockEntity>
    @Insert suspend fun insertEveryday(b: EverydayBlockEntity): Long
    @Update suspend fun updateEveryday(b: EverydayBlockEntity)

    @Query("SELECT * FROM everyday_overrides WHERE date = :date") fun overrides(date: LocalDate): Flow<List<EverydayOverrideEntity>>
    @Query("SELECT * FROM everyday_overrides WHERE date >= :from AND date <= :to") fun overridesBetween(from: LocalDate, to: LocalDate): Flow<List<EverydayOverrideEntity>>
    @Query("SELECT * FROM everyday_overrides WHERE date = :date") suspend fun overridesOnce(date: LocalDate): List<EverydayOverrideEntity>
    @Upsert suspend fun upsertOverride(o: EverydayOverrideEntity)

    @Query("SELECT * FROM task_reviews WHERE date = :date") fun reviews(date: LocalDate): Flow<List<TaskReviewEntity>>
    @Query("SELECT * FROM task_reviews WHERE date = :date") suspend fun reviewsOnce(date: LocalDate): List<TaskReviewEntity>
    @Query("SELECT * FROM task_reviews") suspend fun allReviews(): List<TaskReviewEntity>
    @Upsert suspend fun upsertReview(r: TaskReviewEntity)

    @Query("SELECT * FROM task_durations") suspend fun durations(): List<TaskDurationEntity>
    @Upsert suspend fun upsertDuration(d: TaskDurationEntity)
}

/** Orbit 3.1 (ORBIT_3_1_SPEC §3). No delete: finished and declined ones stay in history. */
@Dao
interface CommitmentDao {
    @Query("SELECT * FROM commitments ORDER BY createdAt, id") fun all(): Flow<List<CommitmentEntity>>
    @Query("SELECT * FROM commitments ORDER BY createdAt, id") suspend fun allOnce(): List<CommitmentEntity>
    @Query("SELECT * FROM commitments WHERE status = 'ACTIVE' ORDER BY createdAt, id") fun active(): Flow<List<CommitmentEntity>>
    @Query("SELECT * FROM commitments WHERE id = :id") suspend fun byId(id: Long): CommitmentEntity?
    @Insert suspend fun insert(c: CommitmentEntity): Long
    @Update suspend fun update(c: CommitmentEntity)
    @Insert suspend fun insertChange(c: CommitmentChangeEntity)
    @Query("SELECT * FROM commitment_changes WHERE commitmentId = :id ORDER BY at, id") suspend fun changes(id: Long): List<CommitmentChangeEntity>

    /** Blocks on Shape that belong to a commitment. Unplaced and let-go tasks don't count. */
    @Query("SELECT * FROM tasks WHERE commitmentId IS NOT NULL AND status != 'LET_GO' AND scheduledStart IS NOT NULL AND scheduledEnd > :from AND scheduledStart < :to")
    suspend fun placedTasks(from: Instant, to: Instant): List<TaskEntity>
    @Query("UPDATE tasks SET commitmentId = :commitmentId WHERE id = :taskId") suspend fun linkTask(taskId: Long, commitmentId: Long?)

    /** Orbit dev's sample data only (SeedData). */
    @Query("DELETE FROM commitments") suspend fun clearSample()
    @Query("DELETE FROM commitment_changes") suspend fun clearSampleChanges()
}

/** Orbit 3.1 (ORBIT_3_1_SPEC §4). The lock is enforced here too, not only on screen. */
@Dao
interface DecisionDao {
    @Query("SELECT * FROM decisions ORDER BY createdAt DESC, id DESC") fun all(): Flow<List<DecisionEntity>>
    @Query("SELECT * FROM decisions WHERE reviewedAt IS NULL") fun waiting(): Flow<List<DecisionEntity>>
    @Query("SELECT * FROM decisions WHERE id = :id") suspend fun byId(id: Long): DecisionEntity?
    @Query("SELECT * FROM decisions WHERE id = :id") fun decision(id: Long): Flow<DecisionEntity?>
    @Insert suspend fun insert(d: DecisionEntity): Long

    /** Changes the original words, only while they're still open. Returns 0 once they're locked. */
    @Query(
        "UPDATE decisions SET question = :question, options = :options, choice = :choice, why = :why, expectation = :expectation, " +
            "confidence = :confidence, reviewOn = :reviewOn WHERE id = :id AND lockedAt IS NULL AND createdAt > :openSince",
    )
    suspend fun editOpen(
        id: Long, question: String, options: String?, choice: String, why: String?, expectation: String?,
        confidence: Int, reviewOn: LocalDate, openSince: Instant,
    ): Int

    /** Stamps the exact deadline on everything past it. */
    @Query("UPDATE decisions SET lockedAt = createdAt + :windowMs WHERE lockedAt IS NULL AND createdAt <= :openSince")
    suspend fun lockPast(openSince: Instant, windowMs: Long)

    /** Once per decision. Reviewing also locks it, so the words can't follow the outcome. */
    @Query("UPDATE decisions SET outcome = :outcome, reviewedAt = :at, lockedAt = COALESCE(lockedAt, :at) WHERE id = :id AND reviewedAt IS NULL")
    suspend fun review(id: Long, outcome: DecisionOutcome, at: Instant): Int

    @Insert suspend fun addNote(n: DecisionNoteEntity): Long
    @Query("SELECT * FROM decision_notes WHERE decisionId = :id ORDER BY at, id") fun notes(id: Long): Flow<List<DecisionNoteEntity>>

    /** Orbit dev's sample data only (SeedData). */
    @Query("DELETE FROM decisions") suspend fun clearSample()
    @Query("DELETE FROM decision_notes") suspend fun clearSampleNotes()
}

/** Orbit 4 (ORBIT_4_SPEC §10). */
@Dao
interface WeekDao {
    @Query("SELECT * FROM rhythm_sessions WHERE date >= :from AND date <= :to ORDER BY date, start") fun sessions(from: LocalDate, to: LocalDate): Flow<List<RhythmSessionEntity>>
    @Query("SELECT * FROM rhythm_sessions WHERE date >= :from AND date <= :to ORDER BY date, start") suspend fun sessionsOnce(from: LocalDate, to: LocalDate): List<RhythmSessionEntity>
    @Query("SELECT * FROM rhythm_sessions WHERE id = :id") suspend fun session(id: Long): RhythmSessionEntity?
    /** Sessions that hold a place in the day: not let go, and their rhythm is still a weekly one. */
    @Query("SELECT s.id, s.habitId, h.name, s.date, s.start, s.minutes FROM rhythm_sessions s JOIN habits h ON h.id = s.habitId WHERE s.letGo = 0 AND h.archived = 0 AND h.timesPerWeek IS NOT NULL ORDER BY s.date, s.start")
    fun live(): Flow<List<LiveSession>>
    @Query("SELECT s.id, s.habitId, h.name, s.date, s.start, s.minutes FROM rhythm_sessions s JOIN habits h ON h.id = s.habitId WHERE s.letGo = 0 AND h.archived = 0 AND h.timesPerWeek IS NOT NULL ORDER BY s.date, s.start")
    suspend fun liveOnce(): List<LiveSession>
    @Upsert suspend fun putSessions(s: List<RhythmSessionEntity>)
    @Query("DELETE FROM rhythm_sessions WHERE id IN (:ids)") suspend fun deleteSessions(ids: Collection<Long>)
    @Insert suspend fun insertSession(s: RhythmSessionEntity): Long
    @Update suspend fun updateSession(s: RhythmSessionEntity)
    @Delete suspend fun deleteSession(s: RhythmSessionEntity)

    @Query("SELECT * FROM week_plans WHERE weekStart = :weekStart") fun plan(weekStart: LocalDate): Flow<WeekPlanEntity?>
    @Query("SELECT * FROM week_plans WHERE weekStart = :weekStart") suspend fun planOnce(weekStart: LocalDate): WeekPlanEntity?
    @Upsert suspend fun upsertPlan(p: WeekPlanEntity)
    @Query("DELETE FROM week_plans WHERE weekStart = :weekStart") suspend fun deletePlan(weekStart: LocalDate)

    @Query("SELECT * FROM week_rhythms WHERE weekStart = :weekStart") fun rhythms(weekStart: LocalDate): Flow<List<WeekRhythmEntity>>
    @Query("SELECT * FROM week_rhythms WHERE weekStart = :weekStart") suspend fun rhythmsOnce(weekStart: LocalDate): List<WeekRhythmEntity>
    @Upsert suspend fun upsertRhythm(r: WeekRhythmEntity)
    @Query("DELETE FROM week_rhythms WHERE weekStart = :weekStart") suspend fun deleteRhythms(weekStart: LocalDate)

    @Query("DELETE FROM rhythm_sessions") suspend fun clearSessions()
    @Query("DELETE FROM week_plans") suspend fun clearPlans()
    @Query("DELETE FROM week_rhythms") suspend fun clearRhythms()
}
