package com.gurnoor.orbit.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The hand-written 5 → 6 SQL is exactly what Room expects, and the shipped v5 schema didn't move. */
class MigrationSqlTest {
    private val dir = listOf(File("schemas"), File("app/schemas")).first { it.exists() }.resolve("com.gurnoor.orbit.data.OrbitDatabase")
    private fun db(v: Int) = Json.parseToJsonElement(dir.resolve("$v.json").readText()).jsonObject["database"]!!.jsonObject
    private fun tables(v: Int) = db(v)["entities"]!!.jsonArray.map { it.jsonObject }.associateBy { it["tableName"]!!.jsonPrimitive.content }

    @Test fun createStatementsMatchTheExportedSchema() {
        val v6 = tables(6)
        val expected = (v6.keys - tables(5).keys).flatMap { t ->
            val e = v6.getValue(t)
            (listOf(e) + e["indices"]!!.jsonArray.map { it.jsonObject }).map { it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t) }
        }
        assertEquals(expected.toSet(), Migrations.CREATE_6.toSet())
    }

    @Test fun onlyTasksChangedAndOnlyByOneNullableColumn() {
        val v5 = tables(5); val v6 = tables(6)
        assertEquals(setOf("commitments", "commitment_changes", "decisions", "decision_notes"), v6.keys - v5.keys)
        assertEquals(emptySet<String>(), v5.keys - v6.keys)
        assertEquals(listOf("tasks"), v5.keys.filter { v5[it] != v6[it] })
        val added = v6.getValue("tasks")["fields"]!!.jsonArray.toSet() - v5.getValue("tasks")["fields"]!!.jsonArray.toSet()
        assertEquals(1, added.size)
        assertEquals("commitmentId", added.single().jsonObject["columnName"]!!.jsonPrimitive.content)
        assertEquals("INTEGER", added.single().jsonObject["affinity"]!!.jsonPrimitive.content)
        assertEquals(false, added.single().jsonObject["notNull"]?.jsonPrimitive?.content?.toBoolean() ?: false)
    }

    @Test fun theV5SchemaIsTheOneThatShipped() =
        assertEquals("44d4a7c3ddc6d80d4952c727ef41bcac", db(5)["identityHash"]!!.jsonPrimitive.content)

    @Test fun v7AddsOnlyTheBlockColour() {
        val v6 = tables(6); val v7 = tables(7)
        assertEquals(v6.keys, v7.keys)
        assertEquals(listOf("tasks"), v6.keys.filter { v6[it] != v7[it] })
        val added = v7.getValue("tasks")["fields"]!!.jsonArray.toSet() - v6.getValue("tasks")["fields"]!!.jsonArray.toSet()
        assertEquals("colorKey", added.single().jsonObject["columnName"]!!.jsonPrimitive.content)
        assertEquals("TEXT", added.single().jsonObject["affinity"]!!.jsonPrimitive.content)
        assertEquals(false, added.single().jsonObject["notNull"]?.jsonPrimitive?.content?.toBoolean() ?: false)
    }

    @Test fun v8AddsOnlyNullableClassColumns() {
        val v7 = tables(7); val v8 = tables(8)
        assertEquals(v7.keys, v8.keys)
        val added = v8.keys.filter { v7[it] != v8[it] }.associateWith { t ->
            (v8.getValue(t)["fields"]!!.jsonArray.toSet() - v7.getValue(t)["fields"]!!.jsonArray.toSet()).map { it.jsonObject }
        }
        assertEquals(
            mapOf("course_slots" to setOf("room", "fromDate", "untilDate"), "courses" to setOf("colorKey"), "orbit_events" to setOf("signature")),
            added.mapValues { (_, f) -> f.map { it["columnName"]!!.jsonPrimitive.content }.toSet() },
        )
        assertEquals(true, added.values.flatten().none { it["notNull"]?.jsonPrimitive?.content?.toBoolean() ?: false })
    }

    /** Only [added] is new between two versions, and [sql] creates it exactly as Room expects. */
    private fun onlyNewTables(from: Int, to: Int, added: Set<String>, sql: List<String>) {
        val a = tables(from); val b = tables(to)
        assertEquals(added, b.keys - a.keys)
        assertEquals(emptyList<String>(), a.keys.filter { a[it] != b[it] })
        val expected = added.flatMap { t ->
            val e = b.getValue(t)
            (listOf(e) + e["indices"]?.jsonArray.orEmpty().map { it.jsonObject }).map { it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t) }
        }
        assertEquals(expected.toSet(), sql.toSet())
    }

    @Test fun v9AddsOnlyDaysOff() = onlyNewTables(8, 9, setOf("days_off"), Migrations.CREATE_9)

    @Test fun v10AddsOnlyCourses() = onlyNewTables(9, 10, setOf("study_plans", "study_slots"), Migrations.CREATE_10)

    /** ORBIT_4_SPEC §10: three tables exactly as Room expects, and only nullable columns elsewhere. */
    @Test fun v11AddsTheWeek() {
        val a = tables(10); val b = tables(11)
        val new = setOf("rhythm_sessions", "week_plans", "week_rhythms")
        assertEquals(new, b.keys - a.keys)
        assertEquals(emptySet<String>(), a.keys - b.keys)
        val expected = new.flatMap { t ->
            val e = b.getValue(t)
            (listOf(e) + e["indices"]?.jsonArray.orEmpty().map { it.jsonObject }).map { it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t) }
        }
        assertEquals(expected.toSet(), Migrations.CREATE_11.toSet())
        val added = a.keys.filter { a[it] != b[it] }.associateWith { t ->
            (b.getValue(t)["fields"]!!.jsonArray.toSet() - a.getValue(t)["fields"]!!.jsonArray.toSet()).map { it.jsonObject }
        }
        assertEquals(
            mapOf("habits" to setOf("timesPerWeek", "sessionMin", "windowStart", "windowEnd", "preferredDays"), "tasks" to setOf("weekOf"), "intentions" to setOf("habitId")),
            added.mapValues { (_, f) -> f.map { it["columnName"]!!.jsonPrimitive.content }.toSet() },
        )
        assertEquals(true, added.values.flatten().all { it["affinity"]!!.jsonPrimitive.content == "INTEGER" })
        assertEquals(true, added.values.flatten().none { it["notNull"]?.jsonPrimitive?.content?.toBoolean() ?: false })
    }
}
