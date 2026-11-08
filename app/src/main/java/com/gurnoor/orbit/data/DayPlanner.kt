package com.gurnoor.orbit.data

import com.gurnoor.orbit.domain.BusyItem
import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.FreeGapFinder
import com.gurnoor.orbit.domain.FreeSummary
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.domain.SlotSuggester
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A Big 3 slot as Plan/Today knows it. [taskId] is null for picks that aren't tasks yet. */
data class Big3Slot(val index: Int, val taskId: Long?, val title: String)

/** Everything the "Your day" card needs, before strings and colours. */
data class PlannedDay(
    val view: DayView,
    val dayStart: ZonedDateTime,
    /** Slot index → its real Orbit event time (follows moves made in Google). */
    val big3Times: Map<Int, Interval>,
    /** Slot index → suggested time (dashed). */
    val big3Suggestions: Map<Int, Interval>,
    val contests: List<ContestFeed.Contest>,
    val summary: FreeSummary,
    val now: ZonedDateTime?,
) {
    val timed: List<DayEvent> get() = view.timed
}

/** Pure assembly of a day: busy blocks, Big 3 times and suggestions, contest suggestions. */
object DayPlanner {

    fun isClassTitle(title: String): Boolean = Regex("(?i)\\b(lecture|class|lab|tutorial)\\b").containsMatchIn(title)

    fun busyItems(view: DayView): List<BusyItem> = view.timed.map {
        BusyItem(it.event.title, Interval(it.start, it.end), isClass = isClassTitle(it.event.title) || it.event.colorKey == "9")
    }

    fun plan(
        view: DayView,
        dayStart: ZonedDateTime,
        slots: List<Big3Slot>,
        contests: List<ContestFeed.Cached>,
        addedRefs: Set<String>,
        suggestContests: Boolean,
        divisions: Set<com.gurnoor.orbit.domain.Division>,
        defaultBlockMinutes: Int,
        now: Instant,
        zone: ZoneId,
        showNow: Boolean,
    ): PlannedDay {
        val byRef = view.timed.mapNotNull { e -> e.ledger?.sourceRef?.let { it to e } }.toMap()
        val times = slots.mapNotNull { s -> s.taskId?.let { byRef["task:$it"] }?.let { s.index to Interval(it.start, it.end) } }.toMap()
        val needing = slots.filter { it.index !in times }.map { SlotSuggester.Request(it.index.toLong(), it.title) }
        val busy = view.timed.map { Interval(it.start, it.end) }
        val day = view.date
        // Never suggest a time that has already passed today.
        val futureBusy = if (showNow) busy + Interval(dayStart, now.atZone(zone)) else busy
        val suggestions = SlotSuggester.suggest(needing, futureBusy, day, zone, defaultBlockMinutes)
            .mapKeys { it.key.toInt() }
        val window = Interval(dayStart, dayStart.plusDays(1))
        val cs = ContestFeed.suggestions(contests, now, suggestContests, divisions, addedRefs)
            .filter { it.startAt >= window.start.toInstant() && it.startAt < window.end.toInstant() }
        return PlannedDay(
            view = view,
            dayStart = dayStart,
            big3Times = times,
            big3Suggestions = suggestions,
            contests = cs,
            summary = FreeGapFinder.summary(busyItems(view)),
            now = if (showNow) now.atZone(zone) else null,
        )
    }

    /** Gap captions: free time ≥ 45 min among busy blocks and suggestions, within [from, to). */
    fun captionGaps(
        occupied: List<Interval>,
        dayStart: ZonedDateTime,
        from: LocalTime,
        to: LocalTime,
        notBefore: ZonedDateTime?,
        skipLeading: Boolean,
        minMinutes: Long = 45,
    ): List<Interval> {
        val w = FreeGapFinder.window(dayStart.toLocalDate(), from, to, dayStart.zone)
        val window = if (notBefore != null && notBefore > w.start) Interval(minOf(notBefore, w.end), w.end) else w
        if (window.end <= window.start) return emptyList()
        val gaps = FreeGapFinder.gaps(occupied, window, Duration.ofMinutes(minMinutes))
        // The open stretch before the first or after the last block isn't a "gap" (Figma C3/C4).
        return gaps.filterNot { (skipLeading && it.start == window.start) || (occupied.isNotEmpty() && it.end == window.end) }
    }

    /** Captions read calmly: 2 h 17 m → "2 h 15 m", 1 h 5 m → "1 h". */
    fun calmMinutes(m: Long): Long = (m / 15) * 15
}
