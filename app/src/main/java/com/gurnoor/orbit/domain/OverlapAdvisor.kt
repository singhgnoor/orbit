package com.gurnoor.orbit.domain

import java.time.Duration

/**
 * A clash is a note, never a warning (CALENDAR_SPEC 5.8). Never blocks Add.
 */
object OverlapAdvisor {

    sealed interface Note {
        /** "Your <title> block is HH:MM–HH:MM." + either "<alt> is free. Keeping both is fine too." or just the last sentence. */
        data class Clash(val with: BusyItem, val alternative: Interval?) : Note
        /** C1 special case: an exam-like marker inside a class — "the same slot". Information only. */
        data class DuringClass(val with: BusyItem) : Note
    }

    /**
     * @param window where an alternative may sit (e.g. the day's 08:00–23:00).
     * @param isMarker true for a MARKER (enables the in-class wording).
     */
    fun advise(proposed: Interval, busy: List<BusyItem>, window: Interval, isMarker: Boolean): Note? {
        val clashes = busy.filter { it.interval.overlaps(proposed) }.sortedBy { it.interval.start.toInstant() }
        if (clashes.isEmpty()) return null
        if (isMarker) clashes.firstOrNull { it.isClass && it.interval.contains(proposed) }?.let { return Note.DuringClass(it) }
        val need = Duration.between(proposed.start, proposed.end)
        val alt = FreeGapFinder.gaps(busy.map { it.interval }, window, need)
            .firstOrNull { it.end.toInstant() > proposed.start.toInstant() && Duration.between(maxOf(it.start, proposed.start), it.end) >= need }
            ?.let { g ->
                val s = maxOf(g.start, proposed.start)
                Interval(s, s.plus(need))
            }
        return Note.Clash(clashes.first(), alt)
    }
}
