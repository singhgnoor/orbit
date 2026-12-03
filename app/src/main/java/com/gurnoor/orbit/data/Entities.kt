package com.gurnoor.orbit.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.HabitKind
import com.gurnoor.orbit.domain.Moment
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.domain.SleepSource
import com.gurnoor.orbit.domain.CaptureVia
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.Feeling
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.Triage
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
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
    /** Free-form meta from the source (e.g. "Hackathon"), shown under the title. */
    val context: String? = null,
    /** Sent here with "→ Tomorrow": shown first among tomorrow's candidates. */
    val suggestNext: Boolean = false,
    // Calendar addendum (CALENDAR_SPEC §4): a Big 3 item with a time.
    val calendarEventId: Long? = null,
    val scheduledStart: Instant? = null,
    val scheduledEnd: Instant? = null,
)

@Entity(tableName = "dump_items")
data class DumpItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val tag: DumpTag = DumpTag.NONE,
    val createdAt: LocalDateTime,
    val triagedTo: Triage = Triage.NONE,
    // Calendar addendum (CALENDAR_SPEC §4).
    val calendarEventId: Long? = null,
    /** The cached ParsedDump (see docs/notes/h-dump-parser.md). */
    val parsedJson: String? = null,
    /** "Not now" on the calendar offer: never offered again for this item. */
    val calendarOfferDismissedAt: Instant? = null,
    // Quick capture addendum (QUICK_CAPTURE_SPEC §4).
    @ColumnInfo(defaultValue = "APP") val capturedVia: CaptureVia = CaptureVia.APP,
    @ColumnInfo(defaultValue = "0") val byVoice: Boolean = false,
    /** A time was heard while locked (or a deadline): the C1 sheet asks next time the Dump tab opens. */
    @ColumnInfo(defaultValue = "0") val calendarOfferPending: Boolean = false,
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
    // Daily log (DAILY_LOG_SPEC §4): anchors are habits.
    val kind: HabitKind = HabitKind.MANUAL,
    /** Done when the day's effective value reaches this (Codeforces: 3 problems). */
    val target: Int = 1,
    val unit: String? = null,
    val moment: Moment = Moment.ANY,
    /** Key from the log icon set (OrbitIcons.logIcon). */
    val icon: String = "spark",
    val activeInLog: Boolean = true,
)

/**
 * One row per source per day (docs/notes/f-anchor-merge.md): manual and auto never overwrite
 * each other. effective = overrideAuto ? manual : max(manual, auto).
 */
@Entity(tableName = "habit_checks", primaryKeys = ["habitId", "date", "source"], indices = [Index("date")])
data class HabitCheckEntity(
    val habitId: Long,
    val date: LocalDate,
    val source: CheckSource = CheckSource.MANUAL,
    val value: Int = 1,
    val at: Instant? = null,
    /** Manual row only: "Undo for today" — auto is ignored for this anchor today. */
    val overrideAuto: Boolean = false,
)

@Entity(tableName = "mood_entries")
data class MoodEntryEntity(
    @PrimaryKey val date: LocalDate,
    val mood: Mood? = null,
    val reasons: Set<String> = emptySet(),
    val note: String? = null,
    val loggedAt: Instant,
    val sealedAt: Instant? = null,
)

/** Keyed by the wake date via DayClock. Times are instants (see docs/notes/d-sleep-guessing.md). */
@Entity(tableName = "sleep_entries")
data class SleepEntryEntity(
    @PrimaryKey val date: LocalDate,
    val bedAt: Instant,
    val wakeAt: Instant,
    val source: SleepSource,
    val confirmedAt: Instant? = null,
    /** No real signal: prefilled from the last confirmed night or 00:30 → 07:30. */
    val isFallback: Boolean = false,
)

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

/**
 * Orbit's own ledger of every calendar event it wrote (CALENDAR_SPEC §4, docs/notes/g-calendar-writes.md).
 * Drives undo, in-place updates and dedupe. [sourceRef]: "dump:<id>", "task:<id>", "cf:<id>", "slot:<id>".
 */
@Entity(tableName = "orbit_events", indices = [Index("calendarEventId"), Index("sourceRef"), Index("start")])
data class OrbitEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val calendarEventId: Long,
    val calendarId: Long,
    val title: String,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean = false,
    val kind: OrbitEventKind,
    val colorKey: String? = null,
    val source: EventSource,
    val sourceRef: String? = null,
    val createdAt: Instant,
)

@Entity(tableName = "contest_cache")
data class ContestCacheEntity(
    @PrimaryKey val contestId: Long,
    val name: String,
    val startAt: Instant,
    val durationSec: Int,
    val divisions: Set<String> = emptySet(),
    val dismissedAt: Instant? = null,
    val fetchedAt: Instant,
)

@Entity(tableName = "semesters")
data class SemesterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startDate: LocalDate,
    val endDate: LocalDate,
)

@Entity(tableName = "courses", indices = [Index("semesterId")])
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val semesterId: Long,
    val code: String,
    val name: String = "",
    val room: String? = null,
)

/** [dayOfWeek] is ISO (1 = Monday … 7 = Sunday). */
@Entity(tableName = "course_slots", indices = [Index("courseId")])
data class CourseSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val dayOfWeek: Int,
    val start: LocalTime,
    val durationMin: Int,
)

/** Room stores dates as epoch-day and local date-times as seconds (local, no zone). */
class Converters {
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(v: Long?): LocalDate? = v?.let(LocalDate::ofEpochDay)
    @TypeConverter fun dateTimeToLong(d: LocalDateTime?): Long? = d?.toEpochSecond(ZoneOffset.UTC)
    @TypeConverter fun longToDateTime(v: Long?): LocalDateTime? = v?.let { LocalDateTime.ofEpochSecond(it, 0, ZoneOffset.UTC) }
    @TypeConverter fun timeToInt(t: LocalTime?): Int? = t?.toSecondOfDay()
    @TypeConverter fun intToTime(v: Int?): LocalTime? = v?.let { LocalTime.ofSecondOfDay(it.toLong()) }
    @TypeConverter fun instantToLong(i: Instant?): Long? = i?.toEpochMilli()
    @TypeConverter fun longToInstant(v: Long?): Instant? = v?.let(Instant::ofEpochMilli)
    /** Mood reasons: comma-joined (chip labels never contain commas; they are stripped on rename). */
    @TypeConverter fun setToString(s: Set<String>?): String? = s?.joinToString(",")
    @TypeConverter fun stringToSet(v: String?): Set<String> = v?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
}
