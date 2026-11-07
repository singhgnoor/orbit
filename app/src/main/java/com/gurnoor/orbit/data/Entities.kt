package com.gurnoor.orbit.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.Feeling
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.Triage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@Entity(tableName = "tasks", indices = [Index("plannedFor"), Index("status"), Index("externalId")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val source: TaskSource = TaskSource.MANUAL,
    val externalId: String? = null,
    /** 1 = highest. Shown as a neutral "P1" tag, never as urgency. */
    val priority: Int = 2,
    val dueAt: LocalDateTime? = null,
    val plannedFor: LocalDate? = null,
    /** 1..3 when in a day's Big 3, else null. */
    val slot: Int? = null,
    val status: TaskStatus = TaskStatus.OPEN,
    val completedAt: LocalDateTime? = null,
    val createdAt: LocalDateTime,
    /** Set by rollover: the day this was planned for before it quietly moved on. */
    val carriedFrom: LocalDate? = null,
    /** Free-form meta from the source (e.g. "Inter IIT"), shown under the title. */
    val context: String? = null,
    /** Sent here with "→ Tomorrow": shown first among tomorrow's candidates. */
    val suggestNext: Boolean = false,
)

@Entity(tableName = "dump_items")
data class DumpItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val tag: DumpTag = DumpTag.NONE,
    val createdAt: LocalDateTime,
    val triagedTo: Triage = Triage.NONE,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String = "",
    val tag: NoteTag = NoteTag.NONE,
    val pinned: Boolean = false,
    val fromDump: Boolean = false,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val scheduleCaption: String = "",
    /** Bit 0 = Monday … bit 6 = Sunday. Null = every day. */
    val daysMask: Int? = null,
    val order: Int = 0,
    val archived: Boolean = false,
)

@Entity(tableName = "habit_checks", primaryKeys = ["habitId", "date"])
data class HabitCheckEntity(val habitId: Long, val date: LocalDate)

@Entity(tableName = "rest_days")
data class RestDayEntity(@PrimaryKey val date: LocalDate)

@Entity(tableName = "day_plans")
data class DayPlanEntity(
    @PrimaryKey val date: LocalDate,
    val energy: Energy = Energy.STEADY,
    val setAt: LocalDateTime? = null,
    val skippedAt: LocalDateTime? = null,
    val feeling: Feeling? = null,
    val reflection: String? = null,
)

/** amount is always > 0 (enforced in [XpRepository]). Lifetime XP = SUM(amount). */
@Entity(tableName = "xp_events", indices = [Index(value = ["key"], unique = true)])
data class XpEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val amount: Int,
    val reason: String,
    val at: LocalDateTime,
)

@Entity(tableName = "treats")
data class TreatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String = "gift",
    val cost: Int,
    val archived: Boolean = false,
)

@Entity(tableName = "treat_redemptions")
data class TreatRedemptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treatId: Long,
    val cost: Int,
    val at: LocalDateTime,
)

@Entity(tableName = "intentions")
data class IntentionEntity(
    @PrimaryKey val weekStart: LocalDate,
    val text: String,
    val target: Int,
    val rewardTreatId: Long? = null,
)

@Entity(tableName = "drop_events")
data class DropEventEntity(
    @PrimaryKey val date: LocalDate,
    val kind: DropKind,
    val xp: Int = 0,
    val treatId: Long? = null,
    val noteText: String? = null,
    val noteDate: LocalDate? = null,
    val openedAt: LocalDateTime? = null,
)

/** Room stores dates as epoch-day and local date-times as seconds (local, no zone). */
class Converters {
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(v: Long?): LocalDate? = v?.let(LocalDate::ofEpochDay)
    @TypeConverter fun dateTimeToLong(d: LocalDateTime?): Long? = d?.toEpochSecond(ZoneOffset.UTC)
    @TypeConverter fun longToDateTime(v: Long?): LocalDateTime? = v?.let { LocalDateTime.ofEpochSecond(it, 0, ZoneOffset.UTC) }
}
