package com.gurnoor.orbit.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

data class CalendarInfo(val id: String, val name: String, val account: String)

data class CalendarEvent(val title: String, val begin: LocalDateTime, val end: LocalDateTime, val allDay: Boolean, val location: String?)

/**
 * Read-only access to the calendars already synced to the phone (Google Calendar included),
 * through CalendarContract. No OAuth, no network. Everything is null/empty without READ_CALENDAR.
 */
class CalendarRepository(private val context: Context, private val settings: SettingsStore) {

    /** Re-checked on every resume, since the permission can change in system settings. */
    val permission = MutableStateFlow(hasPermission())

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun refreshPermission() { permission.value = hasPermission() }

    /** Emits whenever the calendar provider's data changes (sync, edits). */
    private val changes: Flow<Unit> = callbackFlow {
        trySend(Unit)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        }.isSuccess
        awaitClose { if (registered) context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    suspend fun calendars(): List<CalendarInfo> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val out = mutableListOf<CalendarInfo>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME),
                "${CalendarContract.Calendars.VISIBLE} = 1", null, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            )?.use { c -> while (c.moveToNext()) out += CalendarInfo(c.getLong(0).toString(), c.getString(1) ?: "Calendar", c.getString(2) ?: "") }
        }
        out
    }

    /** Event instances overlapping [from, to), recurring events expanded, filtered to the chosen calendars. */
    suspend fun events(from: LocalDateTime, to: LocalDateTime, calendarIds: Set<String>): List<CalendarEvent> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val zone = ZoneId.systemDefault()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.atZone(zone).toInstant().toEpochMilli())
            ContentUris.appendId(it, to.atZone(zone).toInstant().toEpochMilli())
        }.build()
        val out = mutableListOf<CalendarEvent>()
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.CALENDAR_ID,
                ),
                "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (calendarIds.isNotEmpty() && c.getLong(5).toString() !in calendarIds) continue
                    val allDay = c.getInt(3) == 1
                    // All-day events are stored in UTC midnight; read them as local dates.
                    val z = if (allDay) ZoneId.of("UTC") else zone
                    out += CalendarEvent(
                        title = c.getString(0)?.ifBlank { null } ?: "(No title)",
                        begin = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong(1)), z),
                        end = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong(2)), z),
                        allDay = allDay,
                        location = c.getString(4)?.ifBlank { null },
                    )
                }
            }
        }
        out
    }

    /** Reactive events for a window; null when there's no permission (sections hide). */
    fun eventsFlow(window: () -> Pair<LocalDateTime, LocalDateTime>): Flow<List<CalendarEvent>?> =
        combine(permission, settings.settings.map { it.calendarIds }, changes) { granted, ids, _ -> granted to ids }
            .map { (granted, ids) ->
                if (!granted) null else {
                    val (from, to) = window()
                    events(from, to, ids)
                }
            }
            .flowOn(Dispatchers.IO)

    companion object {
        /** "1h", "45m", "1h 30m" — the meta under an event. */
        fun duration(e: CalendarEvent): String {
            val d = Duration.between(e.begin, e.end)
            val h = d.toHours()
            val m = d.toMinutes() % 60
            return when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        }
    }
}
