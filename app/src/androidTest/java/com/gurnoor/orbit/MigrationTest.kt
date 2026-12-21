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
}
