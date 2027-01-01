package com.gurnoor.orbit.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** The dates classes run between, both included. */
data class Term(val start: LocalDate, val end: LocalDate) {
    companion object {
        /** A first guess: next Monday (or today) until the end of the fourth month. */
        fun guess(today: LocalDate): Term {
            val start = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
            return Term(start, start.plusMonths(3).with(TemporalAdjusters.lastDayOfMonth()))
        }
    }
}

/**
 * One weekly class: one calendar event. [from]/[until] narrow the term when a class changed or was
 * dropped partway (CLASSES_SPEC §5.3), so the weeks that already happened stay as they were.
 */
data class ClassSlot(
    val id: Long,
    val day: Int,
    val start: LocalTime,
    val minutes: Int,
    val room: String? = null,
    val from: LocalDate? = null,
    val until: LocalDate? = null,
) {
    fun first(term: Term): LocalDate =
        maxOf(term.start, from ?: term.start).with(TemporalAdjusters.nextOrSame(DayOfWeek.of(day)))

    fun last(term: Term): LocalDate = minOf(term.end, until ?: term.end)

    /** False when the weekday never comes round between the dates. */
    fun meets(term: Term): Boolean = !first(term).isAfter(last(term))

    /** At least one class has already begun. */
    fun hasMet(term: Term, now: LocalDateTime): Boolean = meets(term) && !first(term).atTime(start).isAfter(now)

    /** Still part of the timetable: an end date is only ever set when a class is dropped or replaced. */
    val isLive: Boolean get() = until == null

    fun overlaps(o: ClassSlot): Boolean = day == o.day && startMin < o.startMin + o.minutes && o.startMin < startMin + minutes

    val startMin: Int get() = start.hour * 60 + start.minute
}

/** What the page edits: several days sharing one time. A subject has one or more of these. */
data class ClassTime(val days: Set<Int>, val startMin: Int, val minutes: Int, val room: String = "")

/** What to do with the slots so they match the page. */
data class SlotChanges(val insert: List<ClassSlot>, val update: List<ClassSlot>, val delete: List<ClassSlot>) {
    val isEmpty: Boolean get() = insert.isEmpty() && update.isEmpty() && delete.isEmpty()
}

/** The timetable's rules (CLASSES_SPEC §5). No Android, no clock of its own. */
object ClassRules {

    fun group(slots: List<ClassSlot>): List<ClassTime> =
        slots.groupBy { Triple(it.startMin, it.minutes, it.room.orEmpty()) }
            .map { (k, list) -> ClassTime(list.map { it.day }.toSortedSet(), k.first, k.second, k.third) }
            .sortedWith(compareBy({ it.days.min() }, { it.startMin }))

    /** The first day a class may start on when it's added at [now]: never in the past. Null = the term's start. */
    private fun startFrom(day: Int, start: LocalTime, term: Term, now: LocalDateTime): LocalDate? {
        val today = now.toLocalDate()
        val from = if (today.dayOfWeek.value == day && !today.atTime(start).isAfter(now)) today.plusDays(1) else today
        return from.takeIf { it.isAfter(term.start) }
    }

    /** The last day the old times still count: today only when today's class has already begun. */
    private fun lastKept(slot: ClassSlot, now: LocalDateTime): LocalDate {
        val today = now.toLocalDate()
        return if (today.dayOfWeek.value == slot.day && !today.atTime(slot.start).isAfter(now)) today else today.minusDays(1)
    }

    /**
     * Turns the edited [times] into slot changes. Slots keep their ids, so their events are updated
     * in place; a class that has already met is ended and a new one takes over (§5.3).
     * [old] = the subject's live slots.
     */
    fun changes(old: List<ClassSlot>, times: List<ClassTime>, term: Term, now: LocalDateTime): SlotChanges {
        val wanted = times.flatMap { t ->
            t.days.sorted().map { d -> ClassSlot(0, d, LocalTime.of(t.startMin / 60 % 24, t.startMin % 60), t.minutes, t.room.trim().ifBlank { null }) }
        }.distinctBy { it.day to it.start }.toMutableList()
        val left = old.toMutableList()
        val insert = mutableListOf<ClassSlot>(); val update = mutableListOf<ClassSlot>(); val delete = mutableListOf<ClassSlot>()

        fun pair(match: (ClassSlot, ClassSlot) -> Boolean, then: (ClassSlot, ClassSlot) -> Unit) {
            for (w in wanted.toList()) {
                val o = left.firstOrNull { match(it, w) } ?: continue
                left.remove(o); wanted.remove(w); then(o, w)
            }
        }
        // Same time: at most the room changed.
        pair({ o, w -> o.day == w.day && o.start == w.start && o.minutes == w.minutes }) { o, w -> if (o.room != w.room) update += o.copy(room = w.room) }
        // Moved: the same weekday first, then whatever is left.
        val moved: (ClassSlot, ClassSlot) -> Unit = { o, w ->
            if (o.hasMet(term, now)) {
                update += o.copy(until = lastKept(o, now))
                val next = maxOf(lastKept(o, now).plusDays(1), startFrom(w.day, w.start, term, now) ?: term.start)
                insert += w.copy(from = next)
            } else {
                // In the term's first week the new day may already be behind us (§5.4).
                update += w.copy(id = o.id, from = listOfNotNull(o.from, startFrom(w.day, w.start, term, now)).maxOrNull(), until = o.until)
            }
        }
        pair({ o, w -> o.day == w.day }, moved)
        pair({ _, _ -> true }, moved)
        wanted.forEach { w -> insert += w.copy(from = startFrom(w.day, w.start, term, now)) }
        val gone = drop(left, term, now)
        return SlotChanges(insert, update + gone.update, delete + gone.delete)
    }

    /** Dropping classes from now on: past weeks stay, ones that never met just go (§5.5). */
    fun drop(slots: List<ClassSlot>, term: Term, now: LocalDateTime): SlotChanges {
        val (met, unmet) = slots.partition { it.hasMet(term, now) }
        return SlotChanges(emptyList(), met.map { it.copy(until = lastKept(it, now)) }, unmet)
    }

    /**
     * The term's dates moved from [old] to [new]. Classes that haven't met yet still don't land in
     * the past when the new start is already behind us (§5.4).
     */
    fun retime(slots: List<ClassSlot>, old: Term, new: Term, now: LocalDateTime): List<ClassSlot> = slots.map { s ->
        if (s.from != null || s.hasMet(old, now) || !s.hasMet(new, now)) s else s.copy(from = startFrom(s.day, s.start, new, now))
    }

    /** The first of [others] that shares a time with [times], for the gentle note. */
    fun <T> clash(times: List<ClassTime>, others: List<Pair<T, ClassSlot>>): Pair<T, ClassSlot>? {
        val mine = times.flatMap { t -> t.days.map { d -> ClassSlot(0, d, LocalTime.of(t.startMin / 60 % 24, t.startMin % 60), t.minutes) } }
        return others.sortedWith(compareBy({ it.second.day }, { it.second.start })).firstOrNull { (_, o) -> mine.any(o::overlaps) }
    }

    /** Moving the start keeps the length. An end before the start moves the start instead, unless it's past midnight. */
    fun withEnd(t: ClassTime, endMin: Int): ClassTime = when {
        endMin > t.startMin -> t.copy(minutes = endMin - t.startMin)
        endMin <= DayClock.DEFAULT_DAY_START && t.startMin >= 18 * 60 -> t.copy(minutes = endMin + 1440 - t.startMin)
        else -> t.copy(startMin = (endMin - t.minutes).coerceAtLeast(0)).let { it.copy(minutes = maxOf(5, endMin - it.startMin)) }
    }

    /** What fits a grid cell: a code when there is one ("CS301"), else a short word or initials. */
    fun shortLabel(code: String, name: String): String {
        if (code.isNotBlank()) return code
        val words = name.trim().split(Regex("[\\s·:,-]+")).filter { it.isNotBlank() }
        words.firstOrNull { w -> w.length <= 8 && w.any(Char::isDigit) && w.any(Char::isLetter) }?.let { return it.uppercase() }
        val big = words.filter { it.length > 3 || words.size == 1 }
        return when {
            big.size >= 2 -> big.take(4).joinToString("") { it.first().uppercase() }
            else -> (big.firstOrNull() ?: words.firstOrNull().orEmpty()).let { if (it.length <= 6) it else it.take(4) }
        }
    }

    /** UNTIL = the end of the last local day, in UTC (§5.11). */
    fun rrule(last: LocalDate, zone: ZoneId): String =
        "FREQ=WEEKLY;UNTIL=" + last.plusDays(1).atStartOfDay(zone).minusSeconds(1).withZoneSameInstant(ZoneOffset.UTC).format(UNTIL)

    private val UNTIL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
}

/** Everything one weekly event says. [signature] is what decides whether it must be written again. */
data class ClassEvent(
    val title: String,
    val first: LocalDate,
    val last: LocalDate,
    val start: LocalTime,
    val minutes: Int,
    val room: String?,
    val colour: CalColour,
    val reminder: Int?,
    /** Weeks left out between [first] and [last]: days off. */
    val skip: List<LocalDate> = emptyList(),
) {
    /** Local values only, so a time-zone change never looks like an edit. Days off are only named when there are some, so events from 3.3 still match. */
    val signature: String get() = (if (skip.isEmpty()) "" else "off=${skip.joinToString(",")}|") +
        listOf(first, last, start, minutes, colour.key, reminder ?: "-", room.orEmpty(), title).joinToString("|")
}
