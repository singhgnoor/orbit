package com.gurnoor.orbit.data

import com.gurnoor.orbit.domain.BusyItem
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.DumpParser
import com.gurnoor.orbit.domain.EventKind
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.FreeGapFinder
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.domain.OverlapAdvisor
import com.gurnoor.orbit.domain.ParsedDump
import com.gurnoor.orbit.domain.ReminderRule
import com.gurnoor.orbit.domain.SlotSuggester
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.Triage
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * What the C1/C2 sheet edits. [startMinutes] is wall-clock minutes on the logical [date]
 * (01:00 belongs to the same DayClock day). [colourPicked] = the user changed the colour.
 */
data class OfferEdit(
    val title: String,
    val kind: EventKind,
    val date: LocalDate,
    val startMinutes: Int?,
    val lengthMin: Int,
    val allDay: Boolean,
    val colorKind: ColorKind,
    val colour: CalColour,
    val colourPicked: Boolean = false,
)

/**
 * Dump → calendar (CALENDAR_SPEC 6.2/6.3). The dump item is always saved first; nothing is
 * written until a tap. Undo really undoes: the event is deleted and the item restored.
 */
class DumpCalendar(private val c: AppContainer) {

    /** Parses and caches the result on the item. Null = no date or time. */
    suspend fun parse(item: DumpItemEntity): ParsedDump? {
        val s = c.settings.current()
        val parsed = DumpParser.parse(item.text, c.clock.now(), c.clock.dayClock(), s.defaultBlockMinutes) ?: return null
        c.db.dump().update(item.copy(parsedJson = parsed.toJson()))
        return parsed
    }

    /** True when the offer may appear: a date/time, permission + an Orbit calendar, never dismissed, not yet added. */
    suspend fun canOffer(item: DumpItemEntity): Boolean {
        if (item.calendarOfferDismissedAt != null || item.calendarEventId != null) return false
        val s = c.settings.current()
        val svc = c.calendarService
        return s.useFakeCalendar || (svc.provider.canRead() && svc.provider.canWrite() && svc.orbitCalendar() != null)
    }

    /** The sheet's starting values. A block without a time gets the first free slot that day. */
    suspend fun initialEdit(p: ParsedDump): OfferEdit {
        val s = c.settings.current()
        var start = p.start?.let { it.hour * 60 + it.minute }
        var allDay = p.allDay
        val length = p.durationMin ?: if (p.kind == EventKind.BLOCK) s.defaultBlockMinutes else 60
        if (start == null && p.kind == EventKind.BLOCK) {
            val busy = busy(p.date, null).map { it.interval }
            val zone = c.clock.zone()
            val nowFloor = if (p.date == c.clock.today()) listOf(Interval(c.clock.dayClock().startOf(p.date).atZone(zone), c.clock.now().atZone(zone))) else emptyList()
            val slot = SlotSuggester.suggest(listOf(SlotSuggester.Request(0, p.title)), busy + nowFloor, p.date, zone, length).values.firstOrNull()
            if (slot != null) start = slot.start.hour * 60 + slot.start.minute else allDay = true
        }
        val kind = if (allDay && p.kind == EventKind.BLOCK) EventKind.MARKER else p.kind
        return OfferEdit(
            title = p.title, kind = kind, date = p.date, startMinutes = if (allDay) null else start,
            lengthMin = length, allDay = allDay, colorKind = p.colorKind,
            colour = ColourPicker.colourFor(p.colorKind, s.colourMap),
        )
    }

    /** Busy blocks that day (for the gentle note), leaving out [exceptEventId] (this item's own event). */
    suspend fun busy(date: LocalDate, exceptEventId: Long?): List<BusyItem> {
        val view = c.calendarService.dayOnce(date) ?: return emptyList()
        return DayPlanner.busyItems(view.copy(timed = view.timed.filter { it.event.eventId != exceptEventId }))
    }

    fun interval(e: OfferEdit): Interval? {
        val m = e.startMinutes ?: return null
        if (e.allDay) return null
        val start = c.clock.dayClock().at(e.date, LocalTime.of(m / 60 % 24, m % 60)).atZone(c.clock.zone())
        return Interval(start, start.plusMinutes(e.lengthMin.toLong()))
    }

    /** CALENDAR_SPEC 5.8 for C1/C2. Window: the day's 08:00–23:00. */
    suspend fun note(e: OfferEdit, exceptEventId: Long? = null): OverlapAdvisor.Note? {
        val iv = interval(e) ?: return null
        if (e.kind == EventKind.DEADLINE) return null
        val window = FreeGapFinder.window(e.date, LocalTime.of(8, 0), LocalTime.of(23, 0), c.clock.zone())
        return OverlapAdvisor.advise(iv, busy(e.date, exceptEventId), window, isMarker = e.kind == EventKind.MARKER)
    }

    suspend fun draft(e: OfferEdit): EventDraft {
        val fallback = c.settings.current().fallbackReminderMinutes
        val iv = interval(e)
        return if (iv == null) {
            val start = e.date.atStartOfDay().toInstant(ZoneOffset.UTC)
            EventDraft(e.title, start, start.plusSeconds(86_400), allDay = true, colour = e.colour, reminderMinutes = null)
        } else {
            EventDraft(
                e.title, iv.start.toInstant(), iv.end.toInstant(), colour = e.colour,
                reminderMinutes = ReminderRule.minutes(false, e.colorKind == ColorKind.EXAM && e.kind == EventKind.MARKER, EventSource.DUMP, fallback),
            )
        }
    }

    /** Add to calendar. Returns the ledger id for Undo, or null when nothing was written. */
    suspend fun add(item: DumpItemEntity, e: OfferEdit): Long? {
        val row = c.calendarService.add(
            draft(e),
            if (e.kind == EventKind.BLOCK) OrbitEventKind.BLOCK else OrbitEventKind.MARKER,
            EventSource.DUMP, "dump:${item.id}",
        ) ?: return null
        c.db.dump().byId(item.id)?.let { c.db.dump().update(it.copy(calendarEventId = row.calendarEventId, triagedTo = Triage.CALENDAR)) }
        return row.id
    }

    suspend fun undoAdd(itemId: Long, ledgerId: Long) {
        c.calendarService.remove(ledgerId)
        c.db.dump().byId(itemId)?.let { c.db.dump().update(it.copy(calendarEventId = null, triagedTo = Triage.NONE)) }
    }

    /** DEADLINE: "Make it a task due Fri" — a task with dueAt; it shows up as a Plan candidate. */
    suspend fun makeTask(item: DumpItemEntity, e: OfferEdit): Long {
        val due = e.date.atTime(e.startMinutes?.let { LocalTime.of(it / 60 % 24, it % 60) } ?: LocalTime.of(23, 59))
        val id = c.db.tasks().insert(TaskEntity(title = e.title, source = TaskSource.DUMP, dueAt = due, createdAt = item.createdAt).withGuessedSize())
        c.db.dump().byId(item.id)?.let { c.db.dump().update(it.copy(triagedTo = Triage.TASK)) }
        return id
    }

    suspend fun undoTask(itemId: Long, taskId: Long) {
        c.db.tasks().byId(taskId)?.let { c.db.tasks().delete(it) }
        c.db.dump().byId(itemId)?.let { c.db.dump().update(it.copy(triagedTo = Triage.NONE)) }
    }

    /** "Not now" (or drag down): never offered again for this item. */
    suspend fun dismiss(itemId: Long) {
        c.db.dump().byId(itemId)?.let { c.db.dump().update(it.copy(calendarOfferDismissedAt = Instant.now())) }
    }
}
