package com.gurnoor.orbit.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Hand-written migrations. Nothing is ever dropped without being copied first. */
object Migrations {

    /**
     * 1 → 2, the daily log (DAILY_LOG_SPEC §4, docs/notes/f-anchor-merge.md):
     * - habits gain anchor columns (kind, target, unit, moment, icon, activeInLog);
     * - habit_checks get a (habitId, date, source) key; old checks become MANUAL value 1 at noon;
     * - mood_entries and sleep_entries are new; old DayPlan feelings become moods
     *   (Heavy → Drained, Okay → Okay, Good → Happy) with the reflection as the note.
     */
    val M1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `habits_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                    "`scheduleCaption` TEXT NOT NULL, `daysMask` INTEGER, `order` INTEGER NOT NULL, `archived` INTEGER NOT NULL, " +
                    "`kind` TEXT NOT NULL, `target` INTEGER NOT NULL, `unit` TEXT, `moment` TEXT NOT NULL, `icon` TEXT NOT NULL, " +
                    "`activeInLog` INTEGER NOT NULL)",
            )
            db.execSQL(
                "INSERT INTO `habits_new` (id, name, scheduleCaption, daysMask, `order`, archived, kind, target, unit, moment, icon, activeInLog) " +
                    "SELECT id, name, scheduleCaption, daysMask, `order`, archived, 'MANUAL', 1, NULL, 'ANY', 'spark', 1 FROM `habits`",
            )
            db.execSQL("DROP TABLE `habits`")
            db.execSQL("ALTER TABLE `habits_new` RENAME TO `habits`")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `habit_checks_new` (`habitId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `source` TEXT NOT NULL, " +
                    "`value` INTEGER NOT NULL, `at` INTEGER, `overrideAuto` INTEGER NOT NULL, PRIMARY KEY(`habitId`, `date`, `source`))",
            )
            // Dates are epoch days; noon of that day (UTC) in epoch millis is a fine "at" for history.
            db.execSQL(
                "INSERT INTO `habit_checks_new` (habitId, date, source, value, at, overrideAuto) " +
                    "SELECT habitId, date, 'MANUAL', 1, (date * 86400 + 43200) * 1000, 0 FROM `habit_checks`",
            )
            db.execSQL("DROP TABLE `habit_checks`")
            db.execSQL("ALTER TABLE `habit_checks_new` RENAME TO `habit_checks`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_habit_checks_date` ON `habit_checks` (`date`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `mood_entries` (`date` INTEGER NOT NULL, `mood` TEXT, `reasons` TEXT NOT NULL, `note` TEXT, " +
                    "`loggedAt` INTEGER NOT NULL, `sealedAt` INTEGER, PRIMARY KEY(`date`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `sleep_entries` (`date` INTEGER NOT NULL, `bedAt` INTEGER NOT NULL, `wakeAt` INTEGER NOT NULL, " +
                    "`source` TEXT NOT NULL, `confirmedAt` INTEGER, `isFallback` INTEGER NOT NULL, PRIMARY KEY(`date`))",
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `mood_entries` (date, mood, reasons, note, loggedAt, sealedAt) " +
                    "SELECT date, CASE feeling WHEN 'HEAVY' THEN 'DRAINED' WHEN 'OKAY' THEN 'OKAY' WHEN 'GOOD' THEN 'HAPPY' END, '', " +
                    "NULLIF(TRIM(reflection), ''), (date * 86400 + 72000) * 1000, NULL FROM `day_plans` " +
                    "WHERE feeling IS NOT NULL OR (reflection IS NOT NULL AND TRIM(reflection) != '')",
            )
        }
    }

    /**
     * 2 → 3, the calendar addendum (CALENDAR_SPEC §4). Purely additive: new nullable columns on
     * tasks and dump_items, plus five new tables. Nothing existing is rewritten.
     */
    val M2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `calendarEventId` INTEGER")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `scheduledStart` INTEGER")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `scheduledEnd` INTEGER")
            db.execSQL("ALTER TABLE `dump_items` ADD COLUMN `calendarEventId` INTEGER")
            db.execSQL("ALTER TABLE `dump_items` ADD COLUMN `parsedJson` TEXT")
            db.execSQL("ALTER TABLE `dump_items` ADD COLUMN `calendarOfferDismissedAt` INTEGER")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `orbit_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `calendarEventId` INTEGER NOT NULL, " +
                    "`calendarId` INTEGER NOT NULL, `title` TEXT NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER NOT NULL, `allDay` INTEGER NOT NULL, " +
                    "`kind` TEXT NOT NULL, `colorKey` TEXT, `source` TEXT NOT NULL, `sourceRef` TEXT, `createdAt` INTEGER NOT NULL)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_orbit_events_calendarEventId` ON `orbit_events` (`calendarEventId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_orbit_events_sourceRef` ON `orbit_events` (`sourceRef`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_orbit_events_start` ON `orbit_events` (`start`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `contest_cache` (`contestId` INTEGER NOT NULL, `name` TEXT NOT NULL, `startAt` INTEGER NOT NULL, " +
                    "`durationSec` INTEGER NOT NULL, `divisions` TEXT NOT NULL, `dismissedAt` INTEGER, `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`contestId`))",
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS `semesters` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startDate` INTEGER NOT NULL, `endDate` INTEGER NOT NULL)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `courses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `semesterId` INTEGER NOT NULL, " +
                    "`code` TEXT NOT NULL, `name` TEXT NOT NULL, `room` TEXT)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_courses_semesterId` ON `courses` (`semesterId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `course_slots` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `courseId` INTEGER NOT NULL, " +
                    "`dayOfWeek` INTEGER NOT NULL, `start` INTEGER NOT NULL, `durationMin` INTEGER NOT NULL)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_course_slots_courseId` ON `course_slots` (`courseId`)")
        }
    }

    /** 3 → 4, quick capture (QUICK_CAPTURE_SPEC §4). Purely additive; existing dumps read as in-app, typed, not pending. */
    val M3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `dump_items` ADD COLUMN `capturedVia` TEXT NOT NULL DEFAULT 'APP'")
            db.execSQL("ALTER TABLE `dump_items` ADD COLUMN `byVoice` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `dump_items` ADD COLUMN `calendarOfferPending` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * 4 → 5, Orbit 3 (ORBIT_3_SPEC §11.1). Purely additive: six task columns with safe defaults
     * and four new tables. Every v4 row survives unchanged; existing tasks have no size yet.
     */
    val M4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `size` TEXT")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `sizeConfirmed` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `estimateMin` INTEGER")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `carryCount` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `bigThreeNoteDismissed` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `letGoAt` INTEGER")
            CREATE_5.forEach(db::execSQL)
        }
    }

    /** Filled from schemas/…/5.json so the tables match Room exactly. */
    private val CREATE_5 = listOf(
        "CREATE TABLE IF NOT EXISTS `task_reviews` (`taskId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `outcome` TEXT NOT NULL, `reason` TEXT, PRIMARY KEY(`taskId`, `date`))",
        "CREATE INDEX IF NOT EXISTS `index_task_reviews_date` ON `task_reviews` (`date`)",
        "CREATE TABLE IF NOT EXISTS `everyday_blocks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `windowStart` INTEGER NOT NULL, `windowEnd` INTEGER NOT NULL, `daysMask` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `order` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `everyday_overrides` (`blockId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `start` INTEGER, `skipped` INTEGER NOT NULL, PRIMARY KEY(`blockId`, `date`))",
        "CREATE TABLE IF NOT EXISTS `task_durations` (`taskId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `plannedMin` INTEGER NOT NULL, `estimatedMin` INTEGER NOT NULL, `at` INTEGER NOT NULL, PRIMARY KEY(`taskId`))",
        "CREATE INDEX IF NOT EXISTS `index_task_durations_kind` ON `task_durations` (`kind`)",
    )

    /**
     * 5 → 6, Orbit 3.1 (ORBIT_3_1_SPEC §5). Purely additive: one nullable task column and four new
     * tables. Every v5 row survives unchanged.
     */
    val M5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `commitmentId` INTEGER")
            CREATE_6.forEach(db::execSQL)
        }
    }

    /** Copied from schemas/…/6.json so the tables match Room exactly (MigrationSqlTest checks it). */
    internal val CREATE_6 = listOf(
        "CREATE TABLE IF NOT EXISTS `commitments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `hoursPerWeek` REAL NOT NULL, `startDate` INTEGER NOT NULL, `endDate` INTEGER, `status` TEXT NOT NULL, `gaveWay` TEXT, `createdAt` INTEGER NOT NULL, `statusChangedAt` INTEGER NOT NULL, `lastReviewedAt` INTEGER, `decisionId` INTEGER)",
        "CREATE INDEX IF NOT EXISTS `index_commitments_status` ON `commitments` (`status`)",
        "CREATE TABLE IF NOT EXISTS `commitment_changes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `commitmentId` INTEGER NOT NULL, `at` INTEGER NOT NULL, `field` TEXT NOT NULL, `from` TEXT, `to` TEXT)",
        "CREATE INDEX IF NOT EXISTS `index_commitment_changes_commitmentId` ON `commitment_changes` (`commitmentId`)",
        "CREATE TABLE IF NOT EXISTS `decisions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `question` TEXT NOT NULL, `options` TEXT, `choice` TEXT NOT NULL, `why` TEXT, `expectation` TEXT, `confidence` INTEGER NOT NULL, `reviewOn` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `lockedAt` INTEGER, `outcome` TEXT, `reviewedAt` INTEGER, `commitmentId` INTEGER)",
        "CREATE INDEX IF NOT EXISTS `index_decisions_reviewOn` ON `decisions` (`reviewOn`)",
        "CREATE TABLE IF NOT EXISTS `decision_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `decisionId` INTEGER NOT NULL, `at` INTEGER NOT NULL, `text` TEXT NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_decision_notes_decisionId` ON `decision_notes` (`decisionId`)",
    )

    /** 6 → 7: a block's own colour. One nullable task column, nothing else. */
    val M6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE `tasks` ADD COLUMN `colorKey` TEXT")
    }

    /** 7 → 8, classes (CLASSES_SPEC §6): five nullable columns. The old screen saved guessed dates just by being opened; those empty terms go. */
    val M7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `course_slots` ADD COLUMN `room` TEXT")
            db.execSQL("ALTER TABLE `course_slots` ADD COLUMN `fromDate` INTEGER")
            db.execSQL("ALTER TABLE `course_slots` ADD COLUMN `untilDate` INTEGER")
            db.execSQL("ALTER TABLE `courses` ADD COLUMN `colorKey` TEXT")
            db.execSQL("ALTER TABLE `orbit_events` ADD COLUMN `signature` TEXT")
            db.execSQL("DELETE FROM `semesters` WHERE `id` NOT IN (SELECT `semesterId` FROM `courses`)")
        }
    }

    /** 8 → 9, days off (CLASSES_SPEC §8): one new table. */
    val M8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) = CREATE_9.forEach(db::execSQL)
    }

    internal val CREATE_9 = listOf(
        "CREATE TABLE IF NOT EXISTS `days_off` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fromDate` INTEGER NOT NULL, `toDate` INTEGER NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `onCalendar` INTEGER NOT NULL)",
    )

    /** 9 → 10, online courses (COURSES_SPEC): two new tables. */
    val M9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) = CREATE_10.forEach(db::execSQL)
    }

    internal val CREATE_10 = listOf(
        "CREATE TABLE IF NOT EXISTS `study_plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `link` TEXT, `minutesLeft` INTEGER NOT NULL, `countedAt` INTEGER NOT NULL, `firstDay` INTEGER NOT NULL, `daysMask` INTEGER NOT NULL, `start` INTEGER NOT NULL, `sessionMin` INTEGER NOT NULL, `onDaysOff` INTEGER NOT NULL, `colorKey` TEXT, `reminderMin` INTEGER, `removed` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `study_slots` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` INTEGER NOT NULL, `dayOfWeek` INTEGER NOT NULL, `fromDate` INTEGER, `untilDate` INTEGER, `start` INTEGER, `sessionMin` INTEGER, `onDaysOff` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_study_slots_planId` ON `study_slots` (`planId`)",
    )

    /** 10 → 11, plan your week (ORBIT_4_SPEC §10): seven nullable columns and three new tables. */
    val M10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (column in listOf("timesPerWeek", "sessionMin", "windowStart", "windowEnd", "preferredDays")) {
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `$column` INTEGER")
            }
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `weekOf` INTEGER")
            db.execSQL("ALTER TABLE `intentions` ADD COLUMN `habitId` INTEGER")
            CREATE_11.forEach(db::execSQL)
        }
    }

    internal val CREATE_11 = listOf(
        "CREATE TABLE IF NOT EXISTS `rhythm_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `habitId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `start` INTEGER NOT NULL, `minutes` INTEGER NOT NULL, `letGo` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_rhythm_sessions_habitId` ON `rhythm_sessions` (`habitId`)",
        "CREATE INDEX IF NOT EXISTS `index_rhythm_sessions_date` ON `rhythm_sessions` (`date`)",
        "CREATE TABLE IF NOT EXISTS `week_plans` (`weekStart` INTEGER NOT NULL, `setAt` INTEGER, `skippedAt` INTEGER, PRIMARY KEY(`weekStart`))",
        "CREATE TABLE IF NOT EXISTS `week_rhythms` (`weekStart` INTEGER NOT NULL, `habitId` INTEGER NOT NULL, `times` INTEGER NOT NULL, PRIMARY KEY(`weekStart`, `habitId`))",
    )

    val ALL = arrayOf(M1_2, M2_3, M3_4, M4_5, M5_6, M6_7, M7_8, M8_9, M9_10, M10_11)
}
