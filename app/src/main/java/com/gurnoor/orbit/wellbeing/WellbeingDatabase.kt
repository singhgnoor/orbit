package com.gurnoor.orbit.wellbeing

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import java.io.File

/*
 * wellbeing.db (ORBIT_3_SPEC §8.1). Separate from orbit.db, in noBackupFilesDir, never synced,
 * never deleted. Raw events are the source of truth; sessions and days are derived and rebuildable.
 */

@Entity(tableName = "usage_apps", indices = [Index(value = ["packageName"], unique = true)])
data class UsageAppEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    /** Kept after the app is uninstalled. */
    val label: String,
    /** HELPS | NEUTRAL | DRIFT. Applies to all history: it only changes how raw data is read. */
    val kind: String = "NEUTRAL",
    /** The user confirmed the kind (or Orbit's suggestion). */
    @ColumnInfo(defaultValue = "0") val kindConfirmed: Boolean = false,
    val checkIn: Boolean = false,
    val firstSeen: Long,
    val lastSeen: Long,
)

@Entity(tableName = "usage_classes", indices = [Index(value = ["name"], unique = true)])
data class UsageClassEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(
    tableName = "usage_events",
    indices = [Index(value = ["ts", "type", "appId", "classId"], unique = true), Index("appId")],
)
data class UsageEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Epoch ms, as Android reported it. */
    val ts: Long,
    /** UsageEvents.Event type, every type kept. */
    val type: Int,
    val appId: Long,
    /** 0 = no class (so the unique key works). */
    val classId: Long = 0,
)

@Entity(tableName = "usage_sessions", indices = [Index("start"), Index("appId")])
data class UsageSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appId: Long,
    val start: Long,
    val end: Long,
    /** Start of the stretch this session belongs to (60 s rule). */
    val stretchStart: Long,
)

@Entity(tableName = "usage_days")
data class UsageDayEntity(
    /** Epoch day of the 04:00-boundary date. */
    @PrimaryKey val date: Long,
    val screenMs: Long,
    val unlocks: Int,
    val longestStretchMs: Long,
    val longestStretchAppId: Long?,
    val driftMs: Long,
    val helpsMs: Long,
    val firstUse: Long?,
    val lastUse: Long?,
    val afterBedMs: Long,
    /** How much of the day Orbit has events for (honest gaps: below a full day = partial). */
    val coveredMs: Long,
    val computedAt: Long,
)

@Entity(tableName = "usage_app_days", primaryKeys = ["date", "appId"])
data class UsageAppDayEntity(val date: Long, val appId: Long, val ms: Long, val opens: Int)

@Entity(tableName = "usage_coverage")
data class UsageCoverageEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val fromTs: Long, val toTs: Long)

@Entity(tableName = "usage_offsets")
data class UsageOffsetEntity(@PrimaryKey val ts: Long, val zoneId: String, val offsetMinutes: Int)

@Entity(tableName = "check_ins", indices = [Index("askedAt"), Index(value = ["appId", "sessionStart"], unique = true)])
data class CheckInEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appId: Long,
    /** Start of the stretch that was asked about. */
    val sessionStart: Long,
    val askedAt: Long,
    /** CHATTING | SCROLLING | LOOKING_UP | NONE (ignored is fine). */
    val reply: String = "NONE",
    val repliedAt: Long? = null,
)

/** A task's estimated time corrected by drift inside its block (ORBIT_3_SPEC §5.6). Kept here, not on the task. */
@Entity(tableName = "duration_corrections")
data class DurationCorrectionEntity(@PrimaryKey val taskId: Long, val plannedMin: Int, val estimatedMin: Int, val correctedMin: Int, val at: Long)

@Dao
interface WellbeingDao {
    // Apps and classes
    @Query("SELECT * FROM usage_apps") suspend fun apps(): List<UsageAppEntity>
    @Query("SELECT * FROM usage_apps ORDER BY label") fun appsFlow(): Flow<List<UsageAppEntity>>
    @Query("SELECT * FROM usage_apps WHERE packageName = :pkg") suspend fun app(pkg: String): UsageAppEntity?
    @Query("SELECT * FROM usage_apps WHERE id = :id") suspend fun appById(id: Long): UsageAppEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertApp(a: UsageAppEntity): Long
    @Query("UPDATE usage_apps SET lastSeen = MAX(lastSeen, :ts) WHERE id = :id") suspend fun touchApp(id: Long, ts: Long)
    @Query("UPDATE usage_apps SET label = :label WHERE id = :id") suspend fun setLabel(id: Long, label: String)
    @Query("UPDATE usage_apps SET kind = :kind, kindConfirmed = 1 WHERE id = :id") suspend fun setKind(id: Long, kind: String)
    @Query("UPDATE usage_apps SET checkIn = :on WHERE id = :id") suspend fun setCheckIn(id: Long, on: Boolean)
    @Query("SELECT * FROM usage_classes") suspend fun classes(): List<UsageClassEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertClass(c: UsageClassEntity): Long
    @Query("SELECT id FROM usage_classes WHERE name = :name") suspend fun classId(name: String): Long?

    // Events
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEvents(e: List<UsageEventEntity>): List<Long>
    @Query("SELECT MAX(ts) FROM usage_events") suspend fun lastTs(): Long?
    @Query("SELECT MIN(ts) FROM usage_events") suspend fun firstTs(): Long?
    @Query("SELECT COUNT(*) FROM usage_events") suspend fun eventCount(): Long
    @Query(
        "SELECT e.ts AS ts, e.type AS type, a.packageName AS pkg, c.name AS cls FROM usage_events e " +
            "JOIN usage_apps a ON a.id = e.appId LEFT JOIN usage_classes c ON c.id = e.classId " +
            "WHERE e.ts >= :from AND e.ts < :to ORDER BY e.ts, e.id",
    )
    suspend fun eventsBetween(from: Long, to: Long): List<EventRow>
    /** Only the times of one kind of event (unlocks = 18): answered from the index, no rows or names loaded. */
    @Query("SELECT ts FROM usage_events WHERE type = :type AND ts >= :from AND ts < :to ORDER BY ts") suspend fun eventTimes(type: Int, from: Long, to: Long): List<Long>

    // Coverage and offsets
    @Query("SELECT * FROM usage_coverage ORDER BY fromTs") suspend fun coverage(): List<UsageCoverageEntity>
    @Query("DELETE FROM usage_coverage") suspend fun clearCoverageRows()
    @Insert suspend fun insertCoverage(c: List<UsageCoverageEntity>)
    @Transaction suspend fun replaceCoverage(c: List<UsageCoverageEntity>) { clearCoverageRows(); insertCoverage(c) }
    @Query("SELECT * FROM usage_offsets ORDER BY ts") suspend fun offsets(): List<UsageOffsetEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertOffset(o: UsageOffsetEntity)

    // Derived: sessions and days (rebuildable from events at any time)
    @Query("DELETE FROM usage_sessions WHERE start >= :from AND start < :to") suspend fun deleteSessions(from: Long, to: Long)
    @Insert suspend fun insertSessions(s: List<UsageSessionEntity>)
    /** Sessions touching [from, to). No session lasts two days, so older history is never read. */
    @Query("SELECT * FROM usage_sessions WHERE `end` > :from AND start < :to AND start >= :from - 172800000 ORDER BY start") suspend fun sessionsBetween(from: Long, to: Long): List<UsageSessionEntity>
    @Query("SELECT * FROM usage_sessions WHERE stretchStart = :stretchStart") suspend fun sessionsOfStretch(stretchStart: Long): List<UsageSessionEntity>
    @Query("UPDATE usage_days SET driftMs = :driftMs, helpsMs = :helpsMs WHERE date = :date") suspend fun setDayKinds(date: Long, driftMs: Long, helpsMs: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertDay(d: UsageDayEntity)
    @Query("DELETE FROM usage_app_days WHERE date = :date") suspend fun clearAppDays(date: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAppDays(d: List<UsageAppDayEntity>)
    @Query("SELECT * FROM usage_days WHERE date BETWEEN :from AND :to ORDER BY date") suspend fun days(from: Long, to: Long): List<UsageDayEntity>
    @Query("SELECT * FROM usage_days WHERE date BETWEEN :from AND :to ORDER BY date") fun daysFlow(from: Long, to: Long): Flow<List<UsageDayEntity>>
    @Query("SELECT * FROM usage_app_days WHERE date BETWEEN :from AND :to") suspend fun appDays(from: Long, to: Long): List<UsageAppDayEntity>
    @Query("SELECT * FROM usage_app_days WHERE appId = :appId AND date BETWEEN :from AND :to ORDER BY date") suspend fun appDaysFor(appId: Long, from: Long, to: Long): List<UsageAppDayEntity>

    // Check-ins
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCheckIn(c: CheckInEntity): Long
    @Query("SELECT * FROM check_ins WHERE askedAt >= :from ORDER BY askedAt") suspend fun checkInsSince(from: Long): List<CheckInEntity>
    @Query("SELECT * FROM check_ins ORDER BY askedAt") suspend fun allCheckIns(): List<CheckInEntity>
    @Query("UPDATE check_ins SET reply = :reply, repliedAt = :at WHERE id = :id") suspend fun reply(id: Long, reply: String, at: Long)
    @Query("SELECT * FROM check_ins WHERE id = :id") suspend fun checkIn(id: Long): CheckInEntity?

    // Duration corrections (§5.6)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertCorrection(c: DurationCorrectionEntity)
    @Query("SELECT * FROM duration_corrections") suspend fun corrections(): List<DurationCorrectionEntity>
}

data class EventRow(val ts: Long, val type: Int, val pkg: String, val cls: String?)

@Database(
    entities = [
        UsageAppEntity::class, UsageClassEntity::class, UsageEventEntity::class, UsageSessionEntity::class,
        UsageDayEntity::class, UsageAppDayEntity::class, UsageCoverageEntity::class, UsageOffsetEntity::class,
        CheckInEntity::class, DurationCorrectionEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class WellbeingDatabase : RoomDatabase() {
    abstract fun dao(): WellbeingDao

    companion object {
        const val FILE_NAME = "wellbeing.db"

        /** Absolute path in noBackupFilesDir (note n): Android backup never copies it. */
        fun file(context: Context): File = File(context.noBackupFilesDir, FILE_NAME)

        fun build(context: Context): WellbeingDatabase =
            Room.databaseBuilder(context, WellbeingDatabase::class.java, file(context).absolutePath).build()
    }
}
