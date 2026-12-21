package com.gurnoor.orbit.domain

import java.time.LocalDate

/**
 * §7.2 · Is Orbit helping? A check on Orbit, not on the person: how often tasks with a time got
 * done on their day against tasks without one. Shown once after 28 days of 3.0, then every 4 weeks.
 */
object HelpingCheck {
    const val MIN_EACH = 10
    const val PERIOD_DAYS = 28L
    /** "No difference" below this many percentage points. */
    const val SAME_POINTS = 10

    /** One planned task: its day, whether it had a time, whether it got done on that day. */
    data class Item(val day: LocalDate, val placed: Boolean, val doneOnDay: Boolean)

    data class Counts(val placedDone: Int, val placedN: Int, val unplacedDone: Int, val unplacedN: Int) {
        val enough: Boolean get() = placedN >= MIN_EACH && unplacedN >= MIN_EACH
        val placedPct: Int get() = if (placedN == 0) 0 else 100 * placedDone / placedN
        val unplacedPct: Int get() = if (unplacedN == 0) 0 else 100 * unplacedDone / unplacedN
        val noDifference: Boolean get() = kotlin.math.abs(placedPct - unplacedPct) < SAME_POINTS
    }

    data class Result(val now: Counts, val before: Counts?)

    fun counts(items: List<Item>, from: LocalDate, to: LocalDate): Counts {
        val inRange = items.filter { !it.day.isBefore(from) && !it.day.isAfter(to) }
        val placed = inRange.filter { it.placed }
        val unplaced = inRange.filterNot { it.placed }
        return Counts(placed.count { it.doneOnDay }, placed.size, unplaced.count { it.doneOnDay }, unplaced.size)
    }

    /** Whether the Week view shows the check this week: 28 days after [since], then every 28 days, for 7 days. */
    fun due(since: LocalDate?, today: LocalDate): Boolean {
        if (since == null) return false
        val days = java.time.temporal.ChronoUnit.DAYS.between(since, today)
        return days >= PERIOD_DAYS && days % PERIOD_DAYS < 7
    }

    /** The last 28 days, and the 28 before 3.0 when the old data allows it. Null when the counts are too small. */
    fun check(items: List<Item>, since: LocalDate, today: LocalDate): Result? {
        val now = counts(items, today.minusDays(PERIOD_DAYS), today.minusDays(1))
        if (!now.enough) return null
        val before = counts(items, since.minusDays(PERIOD_DAYS), since.minusDays(1)).takeIf { it.enough }
        return Result(now, before)
    }
}
