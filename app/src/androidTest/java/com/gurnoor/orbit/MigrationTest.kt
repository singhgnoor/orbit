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
}
