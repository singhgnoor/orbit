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

    val ALL = arrayOf(M1_2)
}
