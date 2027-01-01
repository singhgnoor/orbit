package com.gurnoor.orbit.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        TaskEntity::class, DumpItemEntity::class, NoteEntity::class, HabitEntity::class,
        HabitCheckEntity::class, RestDayEntity::class, DayPlanEntity::class, XpEventEntity::class,
        TreatEntity::class, TreatRedemptionEntity::class, IntentionEntity::class, DropEventEntity::class,
        MoodEntryEntity::class, SleepEntryEntity::class,
        OrbitEventEntity::class, ContestCacheEntity::class, SemesterEntity::class, CourseEntity::class, CourseSlotEntity::class, DayOffEntity::class, StudyPlanEntity::class, StudySlotEntity::class,
        TaskReviewEntity::class, EverydayBlockEntity::class, EverydayOverrideEntity::class, TaskDurationEntity::class,
        CommitmentEntity::class, CommitmentChangeEntity::class, DecisionEntity::class, DecisionNoteEntity::class,
        RhythmSessionEntity::class, WeekPlanEntity::class, WeekRhythmEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class OrbitDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun dump(): DumpDao
    abstract fun notes(): NoteDao
    abstract fun habits(): HabitDao
    abstract fun plans(): PlanDao
    abstract fun xp(): XpDao
    abstract fun treats(): TreatDao
    abstract fun drops(): DropDao
    abstract fun log(): LogDao
    abstract fun calendar(): CalendarDao
    abstract fun study(): StudyDao
    /** Orbit 3: everyday blocks, their day overrides, Look back rows and learned durations. */
    abstract fun shape(): ShapeDao
    /** Orbit 3.1. */
    abstract fun commitments(): CommitmentDao
    abstract fun decisions(): DecisionDao
    /** Orbit 4. */
    abstract fun week(): WeekDao

    companion object {
        fun build(context: Context): OrbitDatabase =
            Room.databaseBuilder(context, OrbitDatabase::class.java, "orbit.db").addMigrations(*Migrations.ALL).build()
    }
}
