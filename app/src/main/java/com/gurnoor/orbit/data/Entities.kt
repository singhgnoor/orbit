package com.gurnoor.orbit.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.DayOffKind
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
import com.gurnoor.orbit.domain.TaskSize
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
    /** Free-form meta from the source (e.g. "Project"), shown under the title. */
    val context: String? = null,
    /** Sent here with "→ Tomorrow": shown first among tomorrow's candidates. */
    val suggestNext: Boolean = false,
    // Calendar addendum (CALENDAR_SPEC §4): a Big 3 item with a time.
    val calendarEventId: Long? = null,
    val scheduledStart: Instant? = null,
    val scheduledEnd: Instant? = null,
    // Orbit 3 (ORBIT_3_SPEC §11.1).
    /** Null on tasks from before 3.0: the screens show the guess, faded, until it's confirmed. */
    val size: TaskSize? = null,
    /** The user chose the size: it's never guessed over again. */
    @ColumnInfo(defaultValue = "0") val sizeConfirmed: Boolean = false,
    /** Exact minutes from the text ("90 min") or the length chip; null = the size's default. */
    val estimateMin: Int? = null,
    /** How many times rollover moved it on (Look back asks after three). */
    @ColumnInfo(defaultValue = "0") val carryCount: Int = 0,
    /** "This one's small…" was answered for this task: never asked twice. */
    @ColumnInfo(defaultValue = "0") val bigThreeNoteDismissed: Boolean = false,
    /** Set with status LET_GO: off the list, kept in history. */
    val letGoAt: Instant? = null,
    /** 3.1 · "Part of": the commitment this task belongs to, if any. */
    val commitmentId: Long? = null,
    /** The colour picked for its block on Shape (a [com.gurnoor.orbit.domain.CalColour] key); null = the usual one. */
    val colorKey: String? = null,
    /** 4.0 · "sometime this week": the Monday of that week (ORBIT_4_SPEC §6). Once it's over this means nothing. */
    val weekOf: LocalDate? = null,
)

/** The size to show and award: the chosen one, or TaskSizer's guess for tasks from before 3.0. */
val TaskEntity.effectiveSize: TaskSize get() = size ?: com.gurnoor.orbit.domain.TaskSizer.guess(title).size

/** True when the size is only a guess (shown faded until confirmed or placed, §4.3). */
val TaskEntity.sizeIsGuess: Boolean get() = size == null || (!sizeConfirmed && scheduledStart == null)

/** A new task without a size gets TaskSizer's guess (unconfirmed) and any explicit minutes. */
fun TaskEntity.withGuessedSize(): TaskEntity {
    if (size != null) return this
    val g = com.gurnoor.orbit.domain.TaskSizer.guess(title)
    return copy(size = g.size, estimateMin = estimateMin ?: g.minutes)
}

/** Minutes this task takes: the exact estimate, else the size's default. */
val TaskEntity.minutes: Int get() = estimateMin ?: effectiveSize.defaultMinutes

/** Look back (§7.1): one row per planned task per day. */
@Entity(tableName = "task_reviews", primaryKeys = ["taskId", "date"], indices = [Index("date")])
data class TaskReviewEntity(
    val taskId: Long,
    val date: LocalDate,
    /** DONE | NOT_TODAY */
    val outcome: String,
    /** DAY_FULL | BIGGER | CAME_UP | DIDNT_FEEL (optional) */
    val reason: String? = null,
)

/** Everyday blocks (§5.5): meals, getting ready, the gym. Stay in Orbit, never on Google Calendar. */
@Entity(tableName = "everyday_blocks")
data class EverydayBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val minutes: Int,
    /** Minutes of the day. */
    val windowStart: Int,
    val windowEnd: Int,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val daysMask: Int,
    val enabled: Boolean,
    val order: Int,
)

/** One day's change to an everyday block: dragged elsewhere ([start], minutes of day) or taken off. */
@Entity(tableName = "everyday_overrides", primaryKeys = ["blockId", "date"])
data class EverydayOverrideEntity(val blockId: Long, val date: LocalDate, val start: Int? = null, val skipped: Boolean = false)

/** DurationLearner samples (§5.6): how long a placed task took, from the tick. */
@Entity(tableName = "task_durations", indices = [Index("kind")])
data class TaskDurationEntity(
    @PrimaryKey val taskId: Long,
    val kind: String,
    val plannedMin: Int,
    val estimatedMin: Int,
    val at: Instant,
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
    // 4.0 (ORBIT_4_SPEC §3): a rhythm with a number of times a week. Not [target], which is what one day needs.
    /** 1..7; null = a daily rhythm. One week can differ: [WeekRhythmEntity]. */
    val timesPerWeek: Int? = null,
    val sessionMin: Int? = null,
    /** The part of the day for its sessions, in minutes of the day. */
    val windowStart: Int? = null,
    val windowEnd: Int? = null,
    /** Favourite days, bit 0 = Monday … bit 6 = Sunday. A wish, unlike [daysMask]. */
    val preferredDays: Int? = null,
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
    /** 4.0 · the rhythm it counts; null = evenings planned. */
    val habitId: Long? = null,
)

// ---------- Orbit 4: plan your week (ORBIT_4_SPEC §10) ----------

/** A rhythm's place in the week. Whether it happened is only ever in habit_checks. Suggestions are never saved. */
@Entity(tableName = "rhythm_sessions", indices = [Index("habitId"), Index("date")])
data class RhythmSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val date: LocalDate,
    /** Minutes of [date]'s clock; after midnight it goes past 1440. */
    val start: Int,
    val minutes: Int,
    /** "Let it go": not offered another time this week. */
    val letGo: Boolean = false,
)

/** A session with its rhythm's name: a place taken in the day. */
data class LiveSession(val id: Long, val habitId: Long, val name: String, val date: LocalDate, val start: Int, val minutes: Int)

/** A week that was set, or left for now. [weekStart] is its Monday. */
@Entity(tableName = "week_plans")
data class WeekPlanEntity(
    @PrimaryKey val weekStart: LocalDate,
    val setAt: LocalDateTime? = null,
    val skippedAt: LocalDateTime? = null,
)

/** How many times a rhythm was set to in one week; 0 = not that week. No row = [HabitEntity.timesPerWeek]. */
@Entity(tableName = "week_rhythms", primaryKeys = ["weekStart", "habitId"])
data class WeekRhythmEntity(val weekStart: LocalDate, val habitId: Long, val times: Int)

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
    /** Classes only: what Orbit last wrote (ClassEvent.signature). Null = written before 3.3. */
    val signature: String? = null,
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
    /** Before 3.3 a subject had one room; now each [CourseSlotEntity] has its own and this is the fallback. */
    val room: String? = null,
    /** The colour picked for this subject; null follows Settings → Event colours → Classes. */
    val colorKey: String? = null,
)

/** [dayOfWeek] is ISO (1 = Monday … 7 = Sunday). */
@Entity(tableName = "course_slots", indices = [Index("courseId")])
data class CourseSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val dayOfWeek: Int,
    val start: LocalTime,
    val durationMin: Int,
    val room: String? = null,
    /** Narrow the term when a class changed or was dropped partway (CLASSES_SPEC §5.3). */
    val fromDate: LocalDate? = null,
    val untilDate: LocalDate? = null,
)

/** Midsems or a holiday (CLASSES_SPEC §8). Dates of any term; both ends included. */
@Entity(tableName = "days_off")
data class DayOffEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromDate: LocalDate,
    val toDate: LocalDate,
    val kind: DayOffKind,
    val name: String = "",
    /** Also an all-day line on the Orbit calendar. */
    val onCalendar: Boolean = false,
)

/** An online course being studied (COURSES_SPEC). [minutesLeft] was true at [countedAt]. */
@Entity(tableName = "study_plans")
data class StudyPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val link: String? = null,
    val minutesLeft: Int,
    val countedAt: LocalDateTime,
    val firstDay: LocalDate,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val daysMask: Int,
    val start: LocalTime,
    val sessionMin: Int,
    val onDaysOff: Boolean = false,
    /** Null follows Settings → Event colours → Focus. */
    val colorKey: String? = null,
    val reminderMin: Int? = null,
    /** Taken away, but it has sessions in the past that stay on the calendar. */
    val removed: Boolean = false,
)

/** One weekly event of a course. With an [untilDate] it's history and carries its own times. */
@Entity(tableName = "study_slots", indices = [Index("planId")])
data class StudySlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val dayOfWeek: Int,
    val fromDate: LocalDate? = null,
    val untilDate: LocalDate? = null,
    val start: LocalTime? = null,
    val sessionMin: Int? = null,
    val onDaysOff: Boolean = false,
)

// ---------- Orbit 3.1 (ORBIT_3_1_SPEC §3–§5). Never deleted, never synced. ----------

@Entity(tableName = "commitments", indices = [Index("status")])
data class CommitmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val hoursPerWeek: Float,
    val startDate: LocalDate,
    /** Null = open-ended. */
    val endDate: LocalDate? = null,
    val status: CommitmentStatus,
    /** "What would give way?", as chosen at the gate (GaveWay). */
    val gaveWay: String? = null,
    val createdAt: Instant,
    val statusChangedAt: Instant,
    val lastReviewedAt: Instant? = null,
    val decisionId: Long? = null,
)

/** Every change of status, hours, end date or title, so history is honest. */
@Entity(tableName = "commitment_changes", indices = [Index("commitmentId")])
data class CommitmentChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val commitmentId: Long,
    val at: Instant,
    val field: String,
    val from: String? = null,
    val to: String? = null,
)

@Entity(tableName = "decisions", indices = [Index("reviewOn")])
data class DecisionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val question: String,
    val options: String? = null,
    val choice: String,
    val why: String? = null,
    val expectation: String? = null,
    /** 50–95 in fives. */
    val confidence: Int,
    val reviewOn: LocalDate,
    val createdAt: Instant,
    /** From here on the original words can't change (DecisionLock). */
    val lockedAt: Instant? = null,
    val outcome: DecisionOutcome? = null,
    val reviewedAt: Instant? = null,
    val commitmentId: Long? = null,
)

/** "Add a thought" and "What did you learn?": only ever appended. */
@Entity(tableName = "decision_notes", indices = [Index("decisionId")])
data class DecisionNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val decisionId: Long,
    val at: Instant,
    val text: String,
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
