package com.gurnoor.orbit.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gurnoor.orbit.container
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/** One open item from the Notion database. */
data class NotionItem(val id: String, val title: String, val due: LocalDateTime?, val priority: Int)

/**
 * Minimal read-only Notion client: queries one database with an internal-integration token.
 * The only network call in the app. Token and database id live in DataStore on the device.
 */
object NotionClient {
    private const val VERSION = "2022-06-28"
    private val json = Json { ignoreUnknownKeys = true }

    class NotionError(message: String) : Exception(message)

    /** Accepts a raw id, a dashed UUID, or a full notion.so URL and returns the 32-hex id. */
    fun normaliseId(input: String): String {
        val hex = Regex("[0-9a-fA-F]{32}").find(input.replace("-", ""))?.value
        return hex ?: input.trim()
    }

    suspend fun query(token: String, databaseId: String): List<NotionItem> = withContext(Dispatchers.IO) {
        if (token.isBlank() || databaseId.isBlank()) throw NotionError("Add a token and database ID.")
        val items = mutableListOf<NotionItem>()
        var cursor: String? = null
        do {
            val body = buildString {
                append("{\"page_size\":100")
                if (cursor != null) append(",\"start_cursor\":\"").append(cursor).append('"')
                append('}')
            }
            val conn = (URL("https://api.notion.com/v1/databases/${normaliseId(databaseId)}/query").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer ${token.trim()}")
                setRequestProperty("Notion-Version", VERSION)
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw NotionError(
                        when (code) {
                            401 -> "Notion didn't accept the token."
                            404 -> "Database not found — share it with your integration."
                            else -> "Notion said $code. It'll try again later."
                        },
                    )
                }
                val root = json.parseToJsonElement(conn.inputStream.bufferedReader().readText()).jsonObject
                root["results"]?.jsonArray?.mapNotNullTo(items) { parse(it.jsonObject) }
                cursor = if (root["has_more"]?.jsonPrimitive?.booleanOrNull == true) root["next_cursor"]?.jsonPrimitive?.contentOrNull else null
            } finally {
                conn.disconnect()
            }
        } while (cursor != null && items.size < 500)
        items
    }

    /** Picks title, first date, a priority-like select, and skips anything marked done. */
    internal fun parse(page: JsonObject): NotionItem? {
        if ((page["archived"] as? JsonPrimitive)?.booleanOrNull == true) return null
        val id = page["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val props = page["properties"]?.jsonObject ?: return null
        var title = ""
        var due: LocalDateTime? = null
        var priority = 2
        for ((name, value) in props) {
            val p = value.jsonObject
            when (p["type"]?.jsonPrimitive?.contentOrNull) {
                "title" -> title = (p["title"] as? JsonArray)?.joinToString("") { it.jsonObject["plain_text"]?.jsonPrimitive?.contentOrNull.orEmpty() }.orEmpty()
                "date" -> if (due == null) due = parseDate((p["date"] as? JsonObject)?.get("start"))
                "checkbox" -> if (name.lowercase(Locale.ROOT).let { "done" in it || "complete" in it } && p["checkbox"]?.jsonPrimitive?.booleanOrNull == true) return null
                "status" -> {
                    val s = ((p["status"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT)
                    if (s != null && (s == "done" || s == "complete" || s == "completed" || s == "archived")) return null
                }
                "select" -> if ("prior" in name.lowercase(Locale.ROOT)) {
                    val opt = ((p["select"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT).orEmpty()
                    priority = when {
                        opt.contains("1") || opt.contains("high") || opt.contains("urgent") -> 1
                        opt.contains("3") || opt.contains("low") -> 3
                        else -> 2
                    }
                }
            }
        }
        if (title.isBlank()) return null
        return NotionItem(id, title.trim(), due, priority)
    }

    private fun parseDate(e: JsonElement?): LocalDateTime? {
        val s = (e as? JsonPrimitive)?.contentOrNull ?: return null
        return runCatching { OffsetDateTime.parse(s).toLocalDateTime() }.getOrNull()
            ?: runCatching { LocalDate.parse(s).atTime(23, 59) }.getOrNull()
    }
}

/** Pulls open Notion items into unscheduled tasks (source NOTION). Fails quietly with one hint. */
object NotionSync {
    private const val PERIODIC = "orbit-notion-sync"
    private const val NOW = "orbit-notion-sync-now"
    private val dueFmt = DateTimeFormatter.ofPattern("EEE", Locale.UK)

    /** [explicit] = the Settings "Test connection" button: missing fields are reported, not skipped. */
    suspend fun run(c: AppContainer, explicit: Boolean = false): Result<Int> {
        val s = c.settings.current()
        if (s.notionToken.isBlank() || s.notionDatabaseId.isBlank()) {
            if (!explicit) return Result.success(0)
            val e = NotionClient.NotionError("Add both the token and the database ID.")
            c.settings.update { it.copy(notionHint = e.message.orEmpty()) }
            return Result.failure(e)
        }
        return runCatching {
            val items = NotionClient.query(s.notionToken, s.notionDatabaseId)
            val now = c.clock.now()
            c.db.withTransaction {
                val seen = items.map { it.id }.toSet()
                for (item in items) {
                    val meta = item.due?.let { "due ${it.format(dueFmt)}" }
                    val existing = c.db.tasks().byNotionId(item.id)
                    if (existing == null) {
                        c.db.tasks().insert(
                            TaskEntity(title = item.title, source = TaskSource.NOTION, externalId = item.id, priority = item.priority, dueAt = item.due, context = meta, createdAt = now).withGuessedSize(),
                        )
                    } else if (existing.status == TaskStatus.OPEN) {
                        c.db.tasks().update(existing.copy(title = item.title, priority = item.priority, dueAt = item.due, context = meta))
                    }
                }
                // Closed in Notion and not planned here: let it go quietly (Orbit 3: kept in history, never deleted).
                c.db.tasks().openNotionUnplanned().filter { it.externalId !in seen }.forEach {
                    c.db.tasks().update(it.copy(status = TaskStatus.LET_GO, letGoAt = java.time.Instant.now()))
                }
            }
            if (s.notionHint.isNotEmpty()) c.settings.update { it.copy(notionHint = "") }
            items.size
        }.onFailure { e ->
            Log.d("Orbit", "notion sync failed: ${e.message}")
            c.settings.update { it.copy(notionHint = (e as? NotionClient.NotionError)?.message ?: "Couldn't reach Notion. It'll try again later.") }
        }
    }

    fun schedule(context: Context) {
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NotionSyncWorker>(6, TimeUnit.HOURS).setConstraints(net).build(),
        )
    }

    /** On opening Plan: a one-off pull so candidates are fresh. */
    fun syncNow(context: Context) {
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<NotionSyncWorker>().setConstraints(net).build(),
        )
    }
}

class NotionSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        NotionSync.run(applicationContext.container)
        return Result.success() // never retry loudly; the next periodic run will try again
    }
}
