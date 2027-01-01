package com.gurnoor.orbit.data

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Colors
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import androidx.core.content.ContextCompat
import com.gurnoor.orbit.domain.CalColour
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A calendar synced to the phone. */
data class CalendarSource(
    val id: Long,
    val name: String,
    val account: String,
    val accountType: String,
    val color: Int,
    val accessLevel: Int,
    val visible: Boolean,
) {
    val isGoogle: Boolean get() = accountType == "com.google"
    val writable: Boolean get() = accessLevel >= Calendars.CAL_ACCESS_CONTRIBUTOR
    /** Holidays, birthdays and "important dates" don't count by default (CALENDAR_SPEC §4). */
    val defaultVisible: Boolean get() = visible && !NOISE.containsMatchIn(name) && !name.contains("#holiday@") && !name.contains("#contacts@")

    companion object {
        private val NOISE = Regex("(?i)holiday|birthday|important dates|phases of the moon|week numbers")
    }
}

/** One event instance on a day, as read from the provider (or the fake calendar). */
data class ProviderEvent(
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val begin: Instant,
    val end: Instant,
    val allDay: Boolean,
    val colorKey: String?,
    val displayColor: Int,
    val location: String?,
    val recurring: Boolean = false,
) {
    /** All-day rows are UTC-midnight bounds; read them as dates. [start, end). */
    val allDayDates: Pair<LocalDate, LocalDate>
        get() = begin.atZone(ZoneOffset.UTC).toLocalDate() to end.atZone(ZoneOffset.UTC).toLocalDate()

    /** The Orbit cal- colour for our seven keys; null means "use [displayColor]". */
    val calColour: CalColour? get() = CalColour.ofKey(colorKey)
}

/** What to write. Timed: [start]/[end]. All-day: [allDayDate]. Recurring: [rrule] (weekly). */
data class EventDraft(
    val title: String,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean = false,
    val colour: CalColour?,
    val rrule: String? = null,
    /** Null = let the calendar's default notification apply. */
    val reminderMinutes: Int? = null,
    val description: String = DESCRIPTION,
    /** Null = leave the event's location alone (it may have been set in Google); "" clears it. */
    val location: String? = null,
    /** True = an update also makes the reminders match [reminderMinutes]. */
    val syncReminder: Boolean = false,
    /** Starts of a weekly event that don't happen (EXDATE): days off. */
    val skip: List<Instant> = emptyList(),
    /** True = shown as free time, so a day off never looks busy. */
    val free: Boolean = false,
) {
    companion object {
        const val DESCRIPTION = "Added from Orbit"
    }
}

/** Where an Orbit event now sits in the provider (null from [CalendarProvider.eventTimes] = gone). */
data class EventTimes(val begin: Instant, val end: Instant)

/**
 * Thin ContentResolver layer over CalendarContract (docs/notes/g-calendar-writes.md,
 * docs/notes/i-reading-a-day.md). Writes as the app, never as a sync adapter. Every call is
 * safe without permission: it returns empty/null instead of throwing.
 */
class CalendarProvider(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver
    private val colourKeyCache = HashMap<Pair<String, String>, Set<String>>()

    fun canRead(): Boolean = granted(Manifest.permission.READ_CALENDAR)
    fun canWrite(): Boolean = granted(Manifest.permission.WRITE_CALENDAR)
    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<CalendarSource> {
        if (!canRead()) return emptyList()
        val out = mutableListOf<CalendarSource>()
        runCatching {
            resolver.query(
                Calendars.CONTENT_URI,
                arrayOf(
                    Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
                    Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.VISIBLE, Calendars.SYNC_EVENTS,
                ),
                null, null, Calendars.CALENDAR_DISPLAY_NAME,
            )?.use { c ->
                while (c.moveToNext()) {
                    // Calendars that don't sync events to the phone hold nothing to show.
                    if (c.getInt(7) == 0) continue
                    out += CalendarSource(
                        id = c.getLong(0),
                        name = c.getString(1)?.trim().orEmpty().ifEmpty { "Calendar" },
                        account = c.getString(2).orEmpty(),
                        accountType = c.getString(3).orEmpty(),
                        color = c.getInt(4),
                        accessLevel = c.getInt(5),
                        visible = c.getInt(6) == 1,
                    )
                }
            }
        }
        return out
    }

    /** Instances overlapping [from, to), recurring events expanded; cancelled and declined dropped. */
    fun instances(from: Instant, to: Instant, calendarIds: Set<Long>): List<ProviderEvent> {
        if (!canRead() || calendarIds.isEmpty()) return emptyList()
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.toEpochMilli())
            ContentUris.appendId(it, to.toEpochMilli())
        }.build()
        val out = mutableListOf<ProviderEvent>()
        runCatching {
            resolver.query(
                uri,
                arrayOf(
                    Instances.EVENT_ID, Instances.CALENDAR_ID, Instances.TITLE, Instances.BEGIN, Instances.END,
                    Instances.ALL_DAY, Instances.EVENT_COLOR_KEY, Instances.DISPLAY_COLOR, Instances.EVENT_LOCATION,
                    Instances.STATUS, Instances.SELF_ATTENDEE_STATUS, Instances.RRULE,
                ),
                null, null, "${Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getLong(1) !in calendarIds) continue
                    if (!c.isNull(9) && c.getInt(9) == Events.STATUS_CANCELED) continue
                    if (!c.isNull(10) && c.getInt(10) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    out += ProviderEvent(
                        eventId = c.getLong(0),
                        calendarId = c.getLong(1),
                        title = c.getString(2)?.trim()?.ifBlank { null } ?: "(No title)",
                        begin = Instant.ofEpochMilli(c.getLong(3)),
                        end = Instant.ofEpochMilli(c.getLong(4)),
                        allDay = c.getInt(5) == 1,
                        colorKey = c.getString(6)?.ifBlank { null },
                        displayColor = c.getInt(7),
                        location = c.getString(8)?.trim()?.ifBlank { null },
                        recurring = !c.getString(11).isNullOrBlank(),
                    )
                }
            }
        }
        return out
    }

    /** Event colour keys this account offers (Google: "1".."11"). Cached per account. */
    fun colourKeys(account: String, accountType: String): Set<String> {
        if (!canRead()) return emptySet()
        return colourKeyCache.getOrPut(account to accountType) {
            val keys = mutableSetOf<String>()
            runCatching {
                resolver.query(
                    Colors.CONTENT_URI, arrayOf(Colors.COLOR_KEY),
                    "${Colors.ACCOUNT_NAME} = ? AND ${Colors.ACCOUNT_TYPE} = ? AND ${Colors.COLOR_TYPE} = ?",
                    arrayOf(account, accountType, Colors.TYPE_EVENT.toString()), null,
                )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { keys += it } }
            }
            keys
        }
    }

    /** Inserts into [calendar]; returns the new event id, or null on any failure. */
    fun insert(calendar: CalendarSource, draft: EventDraft): Long? {
        if (!canWrite()) return null
        val v = values(calendar, draft)
        val id = runCatching { resolver.insert(Events.CONTENT_URI, v)?.let(ContentUris::parseId) }.getOrNull() ?: return null
        draft.reminderMinutes?.let { addReminder(id, it) }
        requestSync(calendar)
        return id
    }

    /** Updates in place. Returns false when the event no longer exists (deleted in Google). */
    fun update(calendar: CalendarSource, eventId: Long, draft: EventDraft): Boolean {
        if (!canWrite()) return false
        if (eventTimes(eventId) == null) return false
        val v = values(calendar, draft).apply { remove(Events.CALENDAR_ID) }
        val n = runCatching { resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), v, null, null) }.getOrDefault(0)
        if (n > 0 && draft.syncReminder && reminders(eventId) != listOfNotNull(draft.reminderMinutes)) {
            runCatching { resolver.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID} = ?", arrayOf(eventId.toString())) }
            draft.reminderMinutes?.let { addReminder(eventId, it) }
        }
        if (n > 0) requestSync(calendar)
        return n > 0
    }

    /**
     * Only the left-out weeks change: for a weekly event whose time was moved in Google. The provider
     * lays the weeks out again only when the start is written too (seen on Android 17), so the event's
     * own start, length and rule go back in unchanged.
     */
    fun setSkipped(calendar: CalendarSource, eventId: Long, skip: List<Instant>): Boolean {
        if (!canWrite() || eventTimes(eventId) == null) return false
        val v = runCatching {
            resolver.query(
                ContentUris.withAppendedId(Events.CONTENT_URI, eventId),
                arrayOf(Events.DTSTART, Events.DURATION, Events.RRULE, Events.EVENT_TIMEZONE, Events.ALL_DAY), null, null, null,
            )?.use { c ->
                if (!c.moveToFirst() || c.isNull(2)) null else ContentValues().apply {
                    put(Events.DTSTART, c.getLong(0)); put(Events.DURATION, c.getString(1)); put(Events.RRULE, c.getString(2))
                    put(Events.EVENT_TIMEZONE, c.getString(3)); put(Events.ALL_DAY, c.getInt(4))
                }
            }
        }.getOrNull() ?: return false
        v.putSkip(skip)
        val n = runCatching { resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), v, null, null) }.getOrDefault(0)
        if (n > 0) requestSync(calendar)
        return n > 0
    }

    private fun ContentValues.putSkip(skip: List<Instant>) =
        if (skip.isEmpty()) putNull(Events.EXDATE) else put(Events.EXDATE, skip.joinToString(",") { EXDATE.format(it.atOffset(ZoneOffset.UTC)) })

    fun delete(calendar: CalendarSource?, eventId: Long): Boolean {
        if (!canWrite()) return false
        val n = runCatching { resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null) }.getOrDefault(0)
        calendar?.let(::requestSync)
        return n > 0
    }

    /** Where the event is now, or null when it's gone (absent or marked deleted). */
    fun eventTimes(eventId: Long): EventTimes? {
        if (!canRead()) return null
        return runCatching {
            resolver.query(
                ContentUris.withAppendedId(Events.CONTENT_URI, eventId),
                arrayOf(Events.DTSTART, Events.DTEND, Events.DURATION, Events.DELETED, Events.RRULE),
                null, null, null,
            )?.use { c ->
                if (!c.moveToFirst() || c.getInt(3) == 1) null else {
                    val start = c.getLong(0)
                    val end = if (!c.isNull(1)) c.getLong(1) else start + durationMillis(c.getString(2))
                    EventTimes(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end))
                }
            }
        }.getOrNull()
    }

    /** [eventTimes] for many events in as few queries as possible. Null = couldn't read (never "all gone"). */
    fun eventTimes(ids: Collection<Long>): Map<Long, EventTimes>? {
        if (!canRead()) return null
        val out = HashMap<Long, EventTimes>()
        for (chunk in ids.distinct().chunked(200)) {
            val ok = runCatching {
                resolver.query(
                    Events.CONTENT_URI,
                    arrayOf(Events._ID, Events.DTSTART, Events.DTEND, Events.DURATION, Events.DELETED),
                    "${Events._ID} IN (${chunk.joinToString(",")})", null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        if (c.getInt(4) == 1) continue
                        val start = c.getLong(1)
                        val end = if (!c.isNull(2)) c.getLong(2) else start + durationMillis(c.getString(3))
                        out[c.getLong(0)] = EventTimes(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end))
                    }
                    true
                }
            }.getOrNull() ?: false
            if (!ok) return null
        }
        return out
    }

    /** True once the provider no longer holds the row at all (its deletion reached Google). */
    fun isPurged(eventId: Long): Boolean {
        if (!canRead()) return false
        return runCatching {
            resolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), arrayOf(Events._ID), null, null, null)?.use { !it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    /** Minutes of each Reminders row for an event (used by the CM2 default-reminder check). */
    fun reminders(eventId: Long): List<Int> {
        if (!canRead()) return emptyList()
        val out = mutableListOf<Int>()
        runCatching {
            resolver.query(Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES), "${Reminders.EVENT_ID} = ?", arrayOf(eventId.toString()), null)
                ?.use { c -> while (c.moveToNext()) out += c.getInt(0) }
        }
        return out
    }

    /**
     * A courtesy nudge. Verified on the device: Android ignores sync requests for accounts an app
     * can't see, so uploads are really carried by the calendar provider's own upload sync, which
     * runs whenever rows turn dirty. Harmless either way.
     */
    fun requestSync(calendar: CalendarSource) {
        if (calendar.account.isBlank() || calendar.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL) return
        runCatching {
            ContentResolver.requestSync(
                Account(calendar.account, calendar.accountType), CalendarContract.AUTHORITY,
                Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                },
            )
        }
    }

    private fun addReminder(eventId: Long, minutes: Int) {
        runCatching {
            resolver.insert(
                Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(Reminders.EVENT_ID, eventId)
                    put(Reminders.METHOD, Reminders.METHOD_ALERT)
                    put(Reminders.MINUTES, minutes)
                },
            )
        }
    }

    private fun values(calendar: CalendarSource, d: EventDraft) = ContentValues().apply {
        put(Events.CALENDAR_ID, calendar.id)
        put(Events.TITLE, d.title)
        put(Events.DESCRIPTION, d.description)
        d.location?.let { if (it.isBlank()) putNull(Events.EVENT_LOCATION) else put(Events.EVENT_LOCATION, it) }
        if (d.allDay) {
            // The provider requires UTC for all-day events.
            put(Events.ALL_DAY, 1)
            put(Events.EVENT_TIMEZONE, "UTC")
        } else {
            put(Events.ALL_DAY, 0)
            put(Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }
        put(Events.DTSTART, d.start.toEpochMilli())
        if (d.rrule != null) {
            // Recurring rows take DURATION instead of DTEND.
            put(Events.RRULE, d.rrule)
            put(Events.DURATION, "P${(d.end.epochSecond - d.start.epochSecond).coerceAtLeast(60)}S")
            putNull(Events.DTEND)
            putSkip(d.skip)
        } else {
            put(Events.DTEND, d.end.toEpochMilli())
            putNull(Events.RRULE)
            putNull(Events.DURATION)
        }
        if (d.free) put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
        val key = d.colour?.key?.takeIf { it in colourKeys(calendar.account, calendar.accountType) }
        if (key != null) put(Events.EVENT_COLOR_KEY, key) else putNull(Events.EVENT_COLOR_KEY)
    }

    companion object {
        private val EXDATE = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

        /** "P3600S", "PT1H30M", "P1D" → millis (enough for the forms the provider writes). */
        fun durationMillis(rfc: String?): Long {
            if (rfc.isNullOrBlank()) return 0
            val m = Regex("P(?:(\\d+)W)?(?:(\\d+)D)?(?:T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?").matchEntire(rfc.trim()) ?: return 0
            val (w, d, h, mi, s) = m.destructured
            fun n(x: String) = x.toLongOrNull() ?: 0
            return ((n(w) * 7 + n(d)) * 86_400 + n(h) * 3600 + n(mi) * 60 + n(s)) * 1000
        }
    }
}
