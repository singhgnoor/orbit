package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Suggested times for the Big 3 (CALENDAR_SPEC 5.5). First fit, in slot order, between 09:00
 * and 22:00 (quiet hours start at 22:00 and we don't plan into them). No fit → no suggestion.
 */
object SlotSuggester {
    val EARLIEST: LocalTime = LocalTime.of(9, 0)
    val LATEST_END: LocalTime = LocalTime.of(22, 0)
    private val FOCUS = Regex("(?i)\\b(deep\\s+work|focus)\\b")

    data class Request(val id: Long, val title: String)

    fun minutesFor(title: String, defaultBlockMinutes: Int): Int = if (FOCUS.containsMatchIn(title)) 90 else defaultBlockMinutes

    /**
     * [busy] = timed events + Orbit blocks for [day]. Items in [requests] that already have a time
     * should be left out by the caller (their block is already in [busy]).
     */
    fun suggest(
        requests: List<Request>,
        busy: List<Interval>,
        day: LocalDate,
        zone: ZoneId,
        defaultBlockMinutes: Int,
    ): Map<Long, Interval> {
        val window = FreeGapFinder.window(day, EARLIEST, LATEST_END, zone)
        val taken = busy.toMutableList()
        val out = LinkedHashMap<Long, Interval>()
        for (r in requests) {
            val need = Duration.ofMinutes(minutesFor(r.title, defaultBlockMinutes).toLong())
            val gap = FreeGapFinder.gaps(taken, window, need).firstOrNull() ?: continue
            val slot = Interval(gap.start, gap.start.plus(need))
            out[r.id] = slot
            taken += slot
        }
        return out
    }
}
