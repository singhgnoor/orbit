package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** DAILY_LOG_SPEC §5.3 and docs/notes/d-sleep-guessing.md. Pure: Android readers feed it data. */
object SleepGuesser {
    const val MERGE_MINUTES = 5L

    data class ScreenEvent(val at: LocalDateTime, val interactive: Boolean)

    data class Guess(val bed: LocalDateTime, val wake: LocalDateTime, val source: SleepSource, val isFallback: Boolean)

    data class Gap(val start: LocalDateTime, val end: LocalDateTime) {
        val minutes: Long get() = Duration.between(start, end).toMinutes()
    }

    /** OFF → next ON gaps, with phone checks shorter than 5 minutes merged away. */
    fun gaps(events: List<ScreenEvent>): List<Gap> {
        val raw = mutableListOf<Gap>()
        var offAt: LocalDateTime? = null
        for (e in events.sortedBy { it.at }) {
            if (!e.interactive) {
                if (offAt == null) offAt = e.at
            } else if (offAt != null) {
                raw += Gap(offAt, e.at)
                offAt = null
            }
        }
        val merged = mutableListOf<Gap>()
        for (g in raw) {
            val prev = merged.lastOrNull()
            if (prev != null && Duration.between(prev.end, g.start).toMinutes() < MERGE_MINUTES) {
                merged[merged.lastIndex] = Gap(prev.start, g.end)
            } else {
                merged += g
            }
        }
        return merged
    }

    private fun startsAtNight(t: LocalTime) = t.hour >= 21 || t.hour < 5
    private fun endsInMorning(t: LocalTime) = !t.isBefore(LocalTime.of(4, 0)) && !t.isAfter(LocalTime.of(13, 0))

    fun qualifies(g: Gap): Boolean =
        startsAtNight(g.start.toLocalTime()) && endsInMorning(g.end.toLocalTime()) && g.minutes in 180..840

    /** The longest qualifying night, ties to the later end. */
    fun fromScreen(events: List<ScreenEvent>): Gap? =
        gaps(events).filter(::qualifies).maxWithOrNull(compareBy<Gap> { it.minutes }.thenBy { it.end })

    /**
     * @param healthSession a Health Connect session that ended in the last 18 h, if any.
     * @param lastConfirmed clock times of the last confirmed night, for the fallback.
     */
    fun guess(
        now: LocalDateTime,
        dayClock: DayClock,
        healthSession: Night?,
        events: List<ScreenEvent>,
        lastConfirmed: Pair<LocalTime, LocalTime>?,
    ): Guess {
        if (healthSession != null) return Guess(healthSession.bed, healthSession.wake, SleepSource.HEALTH_CONNECT, false)
        fromScreen(events)?.let { return Guess(it.start, it.end, SleepSource.SCREEN_GUESS, false) }
        val (bedT, wakeT) = lastConfirmed ?: (LocalTime.of(0, 30) to LocalTime.of(7, 30))
        val wake = dayClock.today(now).atTime(wakeT)
        var bed = wake.toLocalDate().atTime(bedT)
        if (!bed.isBefore(wake)) bed = bed.minusDays(1)
        return Guess(bed, wake, SleepSource.MANUAL, true)
    }

    /** The entry belongs to the wake date via the 04:00 boundary. */
    fun entryDate(wake: LocalDateTime, dayClock: DayClock) = dayClock.today(wake)

    /** Health Connect beats screen guesses beats the fallback. Confirmed entries are never replaced. */
    fun strength(source: SleepSource, isFallback: Boolean): Int = when {
        source == SleepSource.HEALTH_CONNECT -> 3
        source == SleepSource.SCREEN_GUESS -> 2
        isFallback -> 0
        else -> 1
    }
}
