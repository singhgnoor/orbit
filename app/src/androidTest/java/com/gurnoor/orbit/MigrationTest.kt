package com.gurnoor.orbit

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gurnoor.orbit.data.Migrations
import com.gurnoor.orbit.data.OrbitDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Uses its own database file; never touches orbit.db. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), OrbitDatabase::class.java)

    @Test fun v1ToV2KeepsHabitsAndChecksAndMapsFeelings() {
        val d1 = LocalDate.of(2026, 11, 2).toEpochDay()
        val d2 = LocalDate.of(2026, 11, 3).toEpochDay()
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("INSERT INTO habits (id, name, scheduleCaption, daysMask, `order`, archived) VALUES (1, 'Gym', 'Mon–Sat', 63, 0, 0)")
            db.execSQL("INSERT INTO habits (id, name, scheduleCaption, daysMask, `order`, archived) VALUES (2, 'Read', '', NULL, 1, 1)")
            db.execSQL("INSERT INTO habit_checks (habitId, date) VALUES (1, $d1), (1, $d2), (2, $d1)")
            db.execSQL("INSERT INTO day_plans (date, energy, setAt, skippedAt, feeling, reflection) VALUES ($d1, 'STEADY', NULL, NULL, 'HEAVY', 'long day')")
            db.execSQL("INSERT INTO day_plans (date, energy, setAt, skippedAt, feeling, reflection) VALUES ($d2, 'STEADY', NULL, NULL, 'GOOD', NULL)")
            db.execSQL("INSERT INTO day_plans (date, energy, setAt, skippedAt, feeling, reflection) VALUES (${d2 + 1}, 'STEADY', NULL, NULL, NULL, NULL)")
        }
        helper.runMigrationsAndValidate(name, 2, true, *Migrations.ALL).use { db ->
            db.query("SELECT name, kind, target, moment, archived FROM habits ORDER BY id").use { c ->
                assertEquals(2, c.count)
                c.moveToFirst()
                assertEquals("Gym", c.getString(0)); assertEquals("MANUAL", c.getString(1)); assertEquals(1, c.getInt(2)); assertEquals("ANY", c.getString(3))
                c.moveToNext()
                assertEquals(1, c.getInt(4))
            }
            db.query("SELECT habitId, source, value, overrideAuto FROM habit_checks ORDER BY habitId, date").use { c ->
                assertEquals(3, c.count)
                c.moveToFirst()
                assertEquals("MANUAL", c.getString(1)); assertEquals(1, c.getInt(2)); assertEquals(0, c.getInt(3))
            }
            db.query("SELECT date, mood, note FROM mood_entries ORDER BY date").use { c ->
                assertEquals(2, c.count)
                c.moveToFirst()
                assertEquals("DRAINED", c.getString(1)); assertEquals("long day", c.getString(2))
                c.moveToNext()
                assertEquals("HAPPY", c.getString(1))
            }
        }
    }

    @Test fun v2ToV3KeepsTasksDumpsAndHabitsWithNullCalendarColumns() {
        val d = LocalDate.of(2026, 11, 9).toEpochDay()
        helper.createDatabase(name, 2).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, note, source, externalId, priority, dueAt, plannedFor, slot, status, completedAt, createdAt, carriedFrom, context, suggestNext) " +
                    "VALUES (1, 'Draft project report', '', 'MANUAL', NULL, 2, NULL, $d, 1, 'OPEN', NULL, 1000, NULL, NULL, 0)",
            )
            db.execSQL("INSERT INTO dump_items (id, text, tag, createdAt, triagedTo) VALUES (1, 'CS101 quiz tomorrow at 10', 'NONE', 2000, 'NONE')")
            db.execSQL(
                "INSERT INTO habits (id, name, scheduleCaption, daysMask, `order`, archived, kind, target, unit, moment, icon, activeInLog) " +
                    "VALUES (1, 'Gym', '', NULL, 0, 0, 'MANUAL', 1, NULL, 'ANY', 'spark', 1)",
            )
            db.execSQL("INSERT INTO habit_checks (habitId, date, source, value, at, overrideAuto) VALUES (1, $d, 'MANUAL', 1, NULL, 0)")
        }
        helper.runMigrationsAndValidate(name, 3, true, *Migrations.ALL).use { db ->
            db.query("SELECT title, slot, calendarEventId, scheduledStart, scheduledEnd FROM tasks").use { c ->
                assertEquals(1, c.count); c.moveToFirst()
                assertEquals("Draft project report", c.getString(0)); assertEquals(1, c.getInt(1))
                assert(c.isNull(2) && c.isNull(3) && c.isNull(4))
            }
            db.query("SELECT text, triagedTo, calendarEventId, parsedJson, calendarOfferDismissedAt FROM dump_items").use { c ->
                assertEquals(1, c.count); c.moveToFirst()
                assertEquals("CS101 quiz tomorrow at 10", c.getString(0)); assertEquals("NONE", c.getString(1))
                assert(c.isNull(2) && c.isNull(3) && c.isNull(4))
            }
            db.query("SELECT COUNT(*) FROM habits").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
            db.query("SELECT COUNT(*) FROM habit_checks").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
            db.query("SELECT COUNT(*) FROM orbit_events").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
    }

    @Test fun v3ToV4KeepsDumpsAsInAppTypedNotPending() {
        helper.createDatabase(name, 3).use { db ->
            db.execSQL("INSERT INTO dump_items (id, text, tag, createdAt, triagedTo, calendarEventId, parsedJson, calendarOfferDismissedAt) VALUES (1, 'CS101 quiz tomorrow at 10', 'NONE', 2000, 'NONE', NULL, NULL, NULL)")
            db.execSQL("INSERT INTO dump_items (id, text, tag, createdAt, triagedTo, calendarEventId, parsedJson, calendarOfferDismissedAt) VALUES (2, 'deep work', 'IDEA', 3000, 'CALENDAR', 42, NULL, NULL)")
        }
        helper.runMigrationsAndValidate(name, 4, true, *Migrations.ALL).use { db ->
            db.query("SELECT text, triagedTo, calendarEventId, capturedVia, byVoice, calendarOfferPending FROM dump_items ORDER BY id").use { c ->
                assertEquals(2, c.count); c.moveToFirst()
                assertEquals("CS101 quiz tomorrow at 10", c.getString(0)); assertEquals("NONE", c.getString(1))
                assertEquals("APP", c.getString(3)); assertEquals(0, c.getInt(4)); assertEquals(0, c.getInt(5))
                c.moveToNext()
                assertEquals("CALENDAR", c.getString(1)); assertEquals(42, c.getInt(2)); assertEquals("APP", c.getString(3))
            }
        }
    }
    /** ORBIT_3_SPEC §11.1: every v4 row survives 4 → 5, in every table. */
    @Test fun v4ToV5KeepsEveryRowAndAddsSafeDefaults() {
        val d = LocalDate.of(2026, 11, 10).toEpochDay()
        val tables = listOf(
            "tasks", "dump_items", "notes", "habits", "habit_checks", "rest_days", "day_plans", "xp_events", "treats",
            "treat_redemptions", "intentions", "drop_events", "mood_entries", "sleep_entries", "orbit_events", "contest_cache",
            "semesters", "courses", "course_slots",
        )
        val before = mutableMapOf<String, Int>()
        helper.createDatabase(name, 4).use { db ->
            db.execSQL("INSERT INTO tasks (id, title, note, source, externalId, priority, dueAt, plannedFor, slot, status, completedAt, createdAt, carriedFrom, context, suggestNext, calendarEventId, scheduledStart, scheduledEnd) VALUES (1, 'Read chapter 4', 'n', 'MANUAL', NULL, 1, NULL, $d, 1, 'OPEN', NULL, 1000, NULL, NULL, 0, 77, 5000, 6000)")
            db.execSQL("INSERT INTO tasks (id, title, note, source, externalId, priority, dueAt, plannedFor, slot, status, completedAt, createdAt, carriedFrom, context, suggestNext, calendarEventId, scheduledStart, scheduledEnd) VALUES (2, 'Reply to Sam', '', 'DUMP', NULL, 2, NULL, NULL, NULL, 'DONE', 2000, 1000, $d, 'Project', 1, NULL, NULL, NULL)")
            db.execSQL("INSERT INTO dump_items (id, text, tag, createdAt, triagedTo, calendarEventId, parsedJson, calendarOfferDismissedAt, capturedVia, byVoice, calendarOfferPending) VALUES (1, 'Dentist friday 3pm', 'TODO', 2000, 'NONE', NULL, NULL, NULL, 'WIDGET', 1, 1)")
            db.execSQL("INSERT INTO notes (id, title, body, tag, pinned, fromDump, createdAt, updatedAt) VALUES (1, 'Project report — notes', 'Start with the results', 'PROJECT', 1, 0, 1000, 2000)")
            db.execSQL("INSERT INTO habits (id, name, scheduleCaption, daysMask, `order`, archived, kind, target, unit, moment, icon, activeInLog) VALUES (1, 'Read', '', NULL, 0, 0, 'MANUAL', 1, NULL, 'ANY', 'book', 1)")
            db.execSQL("INSERT INTO habit_checks (habitId, date, source, value, at, overrideAuto) VALUES (1, $d, 'MANUAL', 1, 3000, 0)")
            db.execSQL("INSERT INTO rest_days (date) VALUES ($d)")
            db.execSQL("INSERT INTO day_plans (date, energy, setAt, skippedAt, feeling, reflection) VALUES ($d, 'STEADY', 4000, NULL, NULL, NULL)")
            db.execSQL("INSERT INTO xp_events (id, `key`, amount, reason, at) VALUES (1, 'task:2', 30, 'Done: Reply to Sam', 2000)")
            db.execSQL("INSERT INTO treats (id, name, icon, cost, archived) VALUES (1, 'Movie night', 'film', 600, 0)")
            db.execSQL("INSERT INTO treat_redemptions (id, treatId, cost, at) VALUES (1, 1, 600, 5000)")
            db.execSQL("INSERT INTO mood_entries (date, mood, reasons, note, loggedAt, sealedAt) VALUES ($d, 'HAPPY', 'People', NULL, 6000, 7000)")
            db.execSQL("INSERT INTO sleep_entries (date, bedAt, wakeAt, source, confirmedAt, isFallback) VALUES ($d, 1000, 2000, 'MANUAL', 3000, 0)")
            for (t in tables) db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); before[t] = c.getInt(0) }
        }
        helper.runMigrationsAndValidate(name, 5, true, *Migrations.ALL).use { db ->
            for (t in tables) db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); assertEquals(t, before[t], c.getInt(0)) }
            db.query("SELECT title, calendarEventId, scheduledStart, size, sizeConfirmed, estimateMin, carryCount, bigThreeNoteDismissed, letGoAt, status FROM tasks ORDER BY id").use { c ->
                c.moveToFirst()
                assertEquals("Read chapter 4", c.getString(0)); assertEquals(77, c.getInt(1)); assertEquals(5000L, c.getLong(2))
                assert(c.isNull(3)); assertEquals(0, c.getInt(4)); assert(c.isNull(5)); assertEquals(0, c.getInt(6)); assertEquals(0, c.getInt(7)); assert(c.isNull(8))
                c.moveToNext(); assertEquals("DONE", c.getString(9))
            }
            db.query("SELECT amount FROM xp_events WHERE `key` = 'task:2'").use { c -> c.moveToFirst(); assertEquals(30, c.getInt(0)) }
            for (t in listOf("task_reviews", "everyday_blocks", "everyday_overrides", "task_durations")) {
                db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            }
        }
    }

    /** ORBIT_3_1_SPEC §5: every v5 row survives 5 → 6, column by column, in every table. */
    @Test fun v5ToV6KeepsEveryRowAndColumn() {
        val d = LocalDate.of(2026, 12, 20).toEpochDay()
        fun dump(db: androidx.sqlite.db.SupportSQLiteDatabase, columns: Map<String, List<String>>? = null): Map<String, Pair<List<String>, List<List<String?>>>> {
            val names = db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY name").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }.filter { columns == null || it in columns }
            return names.associateWith { t ->
                val cols = columns?.get(t) ?: db.query("SELECT * FROM `$t` LIMIT 0").use { it.columnNames.toList() }
                cols to db.query("SELECT ${cols.joinToString { "`$it`" }} FROM `$t` ORDER BY rowid").use { c ->
                    buildList { while (c.moveToNext()) add(cols.indices.map { i -> c.getString(i) }) }
                }
            }
        }
        val before = helper.createDatabase(name, 5).use { db ->
            // One row in every v5 table, filled from the schema itself, so a new column can't be forgotten.
            val tables = dump(db)
            for (t in tables.keys) {
                val cols = db.query("PRAGMA table_info(`$t`)").use { c -> buildList { while (c.moveToNext()) add(c.getString(1) to c.getString(2)) } }
                db.execSQL("INSERT INTO `$t` (${cols.joinToString { "`${it.first}`" }}) VALUES (${cols.joinToString { (n, type) -> if (type == "TEXT") "'$n é'" else "$d" }})")
            }
            dump(db)
        }
        assert(before.size >= 23 && before.values.all { it.second.size == 1 })
        helper.runMigrationsAndValidate(name, 6, true, *Migrations.ALL).use { db ->
            assertEquals(before, dump(db, before.mapValues { it.value.first }))
            db.query("SELECT commitmentId FROM tasks").use { c -> c.moveToFirst(); assert(c.isNull(0)) }
            for (t in listOf("commitments", "commitment_changes", "decisions", "decision_notes")) {
                db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            }
        }
    }

    @Test fun v6ToV7KeepsTasksAndLeavesTheColourUnset() {
        helper.createDatabase(name, 6).use { db ->
            db.execSQL("INSERT INTO tasks (id, title, note, source, priority, status, createdAt, suggestNext) VALUES (1, 'Read chapter 4', 'p. 80', 'MANUAL', 2, 'OPEN', 1000, 0)")
        }
        helper.runMigrationsAndValidate(name, 7, true, *Migrations.ALL).use { db ->
            db.query("SELECT title, note, colorKey FROM tasks").use { c ->
                c.moveToFirst(); assertEquals(1, c.count); assertEquals("Read chapter 4", c.getString(0)); assertEquals("p. 80", c.getString(1)); assert(c.isNull(2))
            }
        }
    }

    /** CLASSES_SPEC §6: a timetable from 3.2.1, already on the calendar, survives with the new columns empty. */
    @Test fun v7ToV8KeepsTheTimetable() {
        helper.createDatabase(name, 7).use { db ->
            db.execSQL("INSERT INTO semesters (id, startDate, endDate) VALUES (1, 20822, 20938), (2, 20794, 20914)")
            db.execSQL("INSERT INTO courses (id, semesterId, code, name, room) VALUES (1, 1, 'CS301', 'Algorithms', 'L3')")
            db.execSQL("INSERT INTO course_slots (id, courseId, dayOfWeek, start, durationMin) VALUES (1, 1, 1, 32400, 60)")
            db.execSQL("INSERT INTO orbit_events (id, calendarEventId, calendarId, title, start, `end`, allDay, kind, source, sourceRef, createdAt) VALUES (1, 77, 5, 'CS301', 1000, 2000, 0, 'CLASS', 'TIMETABLE', 'slot:1', 500)")
        }
        helper.runMigrationsAndValidate(name, 8, true, *Migrations.ALL).use { db ->
            db.query("SELECT c.code, c.room, c.colorKey, s.start, s.room, s.fromDate, s.untilDate, e.calendarEventId, e.signature FROM courses c JOIN course_slots s ON s.courseId = c.id JOIN orbit_events e ON e.sourceRef = 'slot:' || s.id").use { c ->
                c.moveToFirst(); assertEquals(1, c.count)
                assertEquals("CS301", c.getString(0)); assertEquals("L3", c.getString(1)); assertEquals(32400, c.getInt(3)); assertEquals(77, c.getInt(7))
                for (i in listOf(2, 4, 5, 6, 8)) assert(c.isNull(i))
            }
            // The term with classes stays; dates that were only ever a guess go.
            db.query("SELECT id, startDate FROM semesters").use { c -> c.moveToFirst(); assertEquals(1, c.count); assertEquals(1, c.getInt(0)); assertEquals(20822, c.getInt(1)) }
        }
    }

    /** CLASSES_SPEC §8: an empty new table; the timetable and its events stay. */
    @Test fun v8ToV9AddsDaysOff() {
        helper.createDatabase(name, 8).use { db ->
            db.execSQL("INSERT INTO semesters (id, startDate, endDate) VALUES (1, 20822, 20938)")
            db.execSQL("INSERT INTO course_slots (id, courseId, dayOfWeek, start, durationMin, room) VALUES (1, 1, 1, 32400, 60, 'L3')")
            db.execSQL("INSERT INTO orbit_events (id, calendarEventId, calendarId, title, start, `end`, allDay, kind, source, sourceRef, createdAt, signature) VALUES (1, 77, 5, 'CS301', 1000, 2000, 0, 'CLASS', 'TIMETABLE', 'slot:1', 500, 'sig')")
        }
        helper.runMigrationsAndValidate(name, 9, true, *Migrations.ALL).use { db ->
            db.query("SELECT COUNT(*) FROM days_off").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            db.query("SELECT s.room, e.signature FROM course_slots s JOIN orbit_events e ON e.sourceRef = 'slot:' || s.id JOIN semesters m").use { c ->
                c.moveToFirst(); assertEquals("L3", c.getString(0)); assertEquals("sig", c.getString(1))
            }
        }
    }

    /** COURSES_SPEC: two empty new tables; days off stay. Also straight from 8, as 3.3 updates. */
    @Test fun v9ToV10AddsCourses() {
        helper.createDatabase(name, 9).use { db -> db.execSQL("INSERT INTO days_off (id, fromDate, toDate, kind, name, onCalendar) VALUES (1, 20878, 20883, 'MIDSEM', '', 1)") }
        helper.runMigrationsAndValidate(name, 10, true, *Migrations.ALL).use { db ->
            db.query("SELECT toDate FROM days_off").use { c -> c.moveToFirst(); assertEquals(20883, c.getInt(0)) }
            for (t in listOf("study_plans", "study_slots")) db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
        helper.createDatabase(name, 8).close()
        helper.runMigrationsAndValidate(name, 10, true, *Migrations.ALL).close()
    }

    /** ORBIT_4_SPEC §10: rhythms, tasks and the intention stay as they were, with the new columns empty. */
    @Test fun v10ToV11AddsTheWeek() {
        helper.createDatabase(name, 10).use { db ->
            db.execSQL("INSERT INTO habits (id, name, scheduleCaption, `order`, archived, kind, target, moment, icon, activeInLog) VALUES (1, 'Read', '10 pages', 0, 0, 'MANUAL', 1, 'EVENING', 'book', 1)")
            db.execSQL("INSERT INTO tasks (id, title, note, source, priority, status, createdAt, suggestNext) VALUES (1, 'Read chapter 4', '', 'MANUAL', 2, 'OPEN', 1000, 0)")
            db.execSQL("INSERT INTO intentions (weekStart, text, target) VALUES (20822, 'plan most evenings', 5)")
        }
        helper.runMigrationsAndValidate(name, 11, true, *Migrations.ALL).use { db ->
            db.query("SELECT h.name, t.title, i.target, h.timesPerWeek, h.sessionMin, h.windowStart, h.windowEnd, h.preferredDays, t.weekOf, i.habitId FROM habits h, tasks t, intentions i").use { c ->
                c.moveToFirst(); assertEquals(1, c.count)
                assertEquals("Read", c.getString(0)); assertEquals("Read chapter 4", c.getString(1)); assertEquals(5, c.getInt(2))
                for (i in 3..9) assert(c.isNull(i))
            }
            for (t in listOf("rhythm_sessions", "week_plans", "week_rhythms")) db.query("SELECT COUNT(*) FROM `$t`").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
    }
}
