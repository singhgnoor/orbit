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
    ],
    version = 2,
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

    companion object {
        fun build(context: Context): OrbitDatabase =
            Room.databaseBuilder(context, OrbitDatabase::class.java, "orbit.db").addMigrations(*Migrations.ALL).build()
    }
}
