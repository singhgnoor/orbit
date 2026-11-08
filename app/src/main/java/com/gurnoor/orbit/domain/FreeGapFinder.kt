package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A timed busy thing on a day (all-day events never reach here; they don't block time). */
data class BusyItem(val title: String, val interval: Interval, val isClass: Boolean = false)

/** The calm one-liner above a day's timeline (CALENDAR_SPEC 5.4). */
sealed interface FreeSummary {
    data object WideOpen : FreeSummary
    data class JustOne(val title: String, val start: ZonedDateTime) : FreeSummary
    /** Free minutes between the first and last busy block, rounded to the half hour. */
    data class Between(val roundedMinutes: Long) : FreeSummary
}

/** Pure free-time math. Durations are real elapsed time (DST-safe); windows are wall-clock. */
object FreeGapFinder {

    val MIN_GAP: Duration = Duration.ofMinutes(30)

    /** Wall-clock window on a logical day, e.g. 08:00–23:00. Hours past 24 roll into the next date. */
    fun window(day: LocalDate, from: LocalTime, to: LocalTime, zone: ZoneId): Interval =
        Interval(day.atTime(from).atZone(zone), (if (to <= from) day.plusDays(1) else day).atTime(to).atZone(zone))

    /** Sorted, with overlapping or touching intervals merged. */
    fun merge(busy: List<Interval>): List<Interval> {
        val sorted = busy.filter { it.end > it.start }.sortedBy { it.start.toInstant() }
        val out = ArrayList<Interval>()
        for (i in sorted) {
            val last = out.lastOrNull()
            if (last != null && i.start.toInstant() <= last.end.toInstant()) {
                if (i.end.toInstant() > last.end.toInstant()) out[out.lastIndex] = last.copy(end = i.end)
            } else out += i
        }
        return out
    }

    /** Free gaps inside [window] at least [minGap] long, sorted. */
    fun gaps(busy: List<Interval>, window: Interval, minGap: Duration = MIN_GAP): List<Interval> {
        val merged = merge(busy.mapNotNull { clip(it, window) })
        val out = ArrayList<Interval>()
        var cursor = window.start
        for (b in merged) {
            if (Duration.between(cursor, b.start) >= minGap) out += Interval(cursor, b.start)
            if (b.end.toInstant() > cursor.toInstant()) cursor = b.end
        }
        if (Duration.between(cursor, window.end) >= minGap) out += Interval(cursor, window.end)
        return out
    }

    fun clip(i: Interval, window: Interval): Interval? {
        val s = if (i.start.toInstant() < window.start.toInstant()) window.start else i.start
        val e = if (i.end.toInstant() > window.end.toInstant()) window.end else i.end
        return if (e.toInstant() > s.toInstant()) Interval(s, e) else null
    }

    fun summary(busy: List<BusyItem>): FreeSummary {
        if (busy.isEmpty()) return FreeSummary.WideOpen
        if (busy.size == 1) return FreeSummary.JustOne(busy[0].title, busy[0].interval.start)
        val merged = merge(busy.map { it.interval })
        val span = Interval(merged.first().start, merged.last().end)
        val busyMin = merged.sumOf { it.minutes }
        val free = (span.minutes - busyMin).coerceAtLeast(0)
        return FreeSummary.Between(roundHalfHour(free))
    }

    fun roundHalfHour(minutes: Long): Long = ((minutes + 15) / 30) * 30
}
