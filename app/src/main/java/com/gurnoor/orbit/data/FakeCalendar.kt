package com.gurnoor.orbit.data

import android.content.Context
import com.gurnoor.orbit.domain.CalColour
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

/**
 * Debug "Use fake calendar" (CALENDAR_SPEC §8): an in-app calendar behind the same
 * [CalendarBackend] as the real provider, so seeded screenshots never depend on (or touch)
 * the real Google calendar. Saved to a small file so it survives process death.
 * Event ids start at [ID_BASE] so they can never be mistaken for real provider ids.
 */
class FakeCalendar(context: Context) : CalendarBackend {

    @Serializable
    data class Event(
        val id: Long,
        val calendarId: Long,
        val title: String,
        val begin: Long,
        val end: Long,
        val allDay: Boolean = false,
        val colorKey: String? = null,
        val rrule: String? = null,
        val location: String? = null,
        val skip: List<Long> = emptyList(),
    )

    @Serializable
    private data class Store(val nextId: Long = ID_BASE, val events: List<Event> = emptyList())

    private val file = File(context.filesDir, "fake_calendar.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(load())

    val changes: Flow<Unit> = state.drop(1).map { }

    private fun load(): Store = runCatching { json.decodeFromString(Store.serializer(), file.readText()) }.getOrDefault(Store())

    @Synchronized private fun save(s: Store) {
        state.value = s
        runCatching { file.writeText(json.encodeToString(Store.serializer(), s)) }
    }

    val events: List<Event> get() = state.value.events

    override fun calendars(): List<CalendarSource> = CALENDARS

    override fun instances(from: Instant, to: Instant, calendarIds: Set<Long>): List<ProviderEvent> {
        val f = from.toEpochMilli(); val t = to.toEpochMilli()
        val out = ArrayList<ProviderEvent>()
        for (e in state.value.events) {
            if (e.calendarId !in calendarIds) continue
            val occurrences = if (e.rrule == null) listOf(e.begin to e.end) else weekly(e, f, t)
            for ((b, en) in occurrences) if (en > f && b < t) out += ProviderEvent(
                eventId = e.id, calendarId = e.calendarId, title = e.title,
                begin = Instant.ofEpochMilli(b), end = Instant.ofEpochMilli(en), allDay = e.allDay,
                colorKey = e.colorKey, displayColor = CALENDARS.first { it.id == e.calendarId }.color, location = e.location, recurring = e.rrule != null,
            )
        }
        return out.sortedBy { it.begin }
    }

    private fun weekly(e: Event, f: Long, t: Long): List<Pair<Long, Long>> {
        val week = 7L * 86_400_000
        val until = Regex("UNTIL=(\\d{8}T\\d{6})Z").find(e.rrule.orEmpty())?.groupValues?.get(1)?.let {
            java.time.LocalDateTime.parse(it, java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() + 1
        } ?: Long.MAX_VALUE
        val len = e.end - e.begin
        val out = ArrayList<Pair<Long, Long>>()
        var b = e.begin + maxOf(0L, (f - e.begin) / week - 1) * week
        while (b < t && b < until) {
            if (b >= e.begin && b !in e.skip) out += b to b + len
            b += week
        }
        return out
    }

    override fun insert(calendar: CalendarSource, draft: EventDraft): Long? {
        val s = state.value
        val e = Event(s.nextId, calendar.id, draft.title, draft.start.toEpochMilli(), draft.end.toEpochMilli(), draft.allDay, draft.colour?.key, draft.rrule, draft.location?.ifBlank { null }, draft.skip.map { it.toEpochMilli() })
        save(s.copy(nextId = s.nextId + 1, events = s.events + e))
        return e.id
    }

    override fun update(calendar: CalendarSource, eventId: Long, draft: EventDraft): Boolean {
        val s = state.value
        if (s.events.none { it.id == eventId }) return false
        save(s.copy(events = s.events.map {
            if (it.id == eventId) it.copy(title = draft.title, begin = draft.start.toEpochMilli(), end = draft.end.toEpochMilli(), allDay = draft.allDay, colorKey = draft.colour?.key, rrule = draft.rrule, skip = draft.skip.map { d -> d.toEpochMilli() },
                location = if (draft.location == null) it.location else draft.location.ifBlank { null }) else it
        }))
        return true
    }

    override fun setSkipped(calendar: CalendarSource, eventId: Long, skip: List<Instant>): Boolean {
        val s = state.value
        if (s.events.none { it.id == eventId }) return false
        save(s.copy(events = s.events.map { if (it.id == eventId) it.copy(skip = skip.map { d -> d.toEpochMilli() }) else it }))
        return true
    }

    override fun delete(calendar: CalendarSource?, eventId: Long): Boolean {
        val s = state.value
        if (s.events.none { it.id == eventId }) return false
        save(s.copy(events = s.events.filterNot { it.id == eventId }))
        return true
    }

    override fun eventTimes(eventId: Long): EventTimes? =
        state.value.events.firstOrNull { it.id == eventId }?.let { EventTimes(Instant.ofEpochMilli(it.begin), Instant.ofEpochMilli(it.end)) }

    override fun eventTimes(ids: Collection<Long>): Map<Long, EventTimes> = ids.mapNotNull { id -> eventTimes(id)?.let { id to it } }.toMap()

    /** Debug: "someone moved it in Google". */
    fun move(eventId: Long, begin: Instant, end: Instant) {
        val s = state.value
        save(s.copy(events = s.events.map { if (it.id == eventId) it.copy(begin = begin.toEpochMilli(), end = end.toEpochMilli()) else it }))
    }

    /** Seed: replaces everything with [events] (ids assigned in order). Returns the new ids. */
    fun replaceAll(events: List<Event>): List<Long> {
        var next = ID_BASE
        val withIds = events.map { it.copy(id = next++) }
        save(Store(next, withIds))
        return withIds.map { it.id }
    }

    fun clear() = save(Store())

    companion object {
        const val ID_BASE = 9_000_000_000_000L
        const val ORBIT_ID = -9001L
        const val PERSONAL_ID = -9002L
        const val UNI_ID = -9003L
        const val HOLIDAYS_ID = -9004L

        fun isFakeId(eventId: Long) = eventId >= ID_BASE

        val CALENDARS = listOf(
            CalendarSource(ORBIT_ID, "Orbit", "you@gmail.com", "com.google", 0xFF33B679.toInt(), 700, true),
            CalendarSource(PERSONAL_ID, "you@gmail.com", "you@gmail.com", "com.google", 0xFF7986CB.toInt(), 700, true),
            CalendarSource(UNI_ID, "University", "you@college.example.com", "com.google", 0xFF3F51B5.toInt(), 700, true),
            CalendarSource(HOLIDAYS_ID, "Holidays in India", "you@gmail.com", "com.google", 0xFF0B8043.toInt(), 200, true),
        )

        fun event(calendarId: Long, title: String, begin: Instant, end: Instant, colour: CalColour?, allDay: Boolean = false, rrule: String? = null, location: String? = null) =
            Event(0, calendarId, title, begin.toEpochMilli(), end.toEpochMilli(), allDay, colour?.key, rrule, location)
    }
}
