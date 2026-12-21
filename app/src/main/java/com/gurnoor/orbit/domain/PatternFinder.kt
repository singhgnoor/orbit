package com.gurnoor.orbit.domain

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * P3 · Patterns (ORBIT_3_SPEC §8.6), pure Kotlin. Observations, never causes: every pattern shows
 * its counts, and the screen adds "A pattern, not proof." Nothing is shown before 14 usable days,
 * with fewer than 5 in either group, or when the difference is small.
 */
object PatternFinder {
    const val MIN_DAYS = 14
    const val MIN_GROUP = 5
    const val MIN_SLEEP_DIFF = 20
    const val MIN_POINTS = 15

    /** One day, as much as is known. Null = unknown (never counted as zero). */
    data class Day(
        val date: LocalDate,
        /** Phone data covers the day. */
        val covered: Boolean,
        /** Minutes of drift after 23:00 (the night that starts this day's evening). */
        val lateDriftMin: Int? = null,
        /** The app most of that late drift was in, for the sentence. */
        val lateDriftApp: String? = null,
        /** Sleep that night (the entry dated the next morning), minutes. */
        val sleepMin: Int? = null,
        val driftMin: Int? = null,
        /** Happy/Calm = good. */
        val moodGood: Boolean? = null,
        /** Unlocks during the day's Deep blocks, and whether those got done. */
        val deepUnlocks: Int? = null,
        val deepDone: Boolean? = null,
        /** Minutes from waking to the first look at the phone. */
        val firstLookMin: Int? = null,
        val doneCount: Int? = null,
    )

    sealed interface Result {
        /** "Still getting to know your days · 9 of 14". */
        data class Learning(val usable: Int, val needed: Int = MIN_DAYS) : Result
        data object NothingClear : Result
        data class Found(val pattern: Pattern) : Result
    }

    enum class Kind { LATE_DRIFT_SLEEP, DRIFT_MOOD, DEEP_UNLOCKS_DONE, FIRST_LOOK_DONE }

    /**
     * [withN]/[withoutN] are the group sizes; [withValue]/[withoutValue] are minutes (sleep) or
     * percentages (rates). [app] names the app for the late-drift sentence.
     */
    data class Pattern(val kind: Kind, val withN: Int, val withoutN: Int, val withValue: Int, val withoutValue: Int, val app: String? = null) {
        val difference: Int get() = abs(withValue - withoutValue)
    }

    const val LATE_DRIFT_MIN = 10
    const val DEEP_UNLOCKS = 3
    const val EARLY_LOOK_MIN = 15
    const val GOOD_DAY_DONE = 2

    fun find(days: List<Day>): Result {
        val usable = days.filter { it.covered }
        if (usable.size < MIN_DAYS) return Result.Learning(usable.size)
        val found = listOfNotNull(lateDriftSleep(usable), driftMood(usable), deepUnlocks(usable), firstLook(usable))
        // The clearest one, by how far past its own threshold it is.
        val best = found.maxByOrNull { p ->
            if (p.kind == Kind.LATE_DRIFT_SLEEP) p.difference / MIN_SLEEP_DIFF.toDouble() else p.difference / MIN_POINTS.toDouble()
        }
        return best?.let { Result.Found(it) } ?: Result.NothingClear
    }

    fun lateDriftSleep(days: List<Day>): Pattern? {
        val d = days.filter { it.lateDriftMin != null && it.sleepMin != null }
        val with = d.filter { it.lateDriftMin!! >= LATE_DRIFT_MIN }
        val without = d.filter { it.lateDriftMin!! < LATE_DRIFT_MIN }
        if (with.size < MIN_GROUP || without.size < MIN_GROUP) return null
        val a = with.map { it.sleepMin!! }.average().roundToInt()
        val b = without.map { it.sleepMin!! }.average().roundToInt()
        if (abs(a - b) < MIN_SLEEP_DIFF) return null
        val app = with.mapNotNull { it.lateDriftApp }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return Pattern(Kind.LATE_DRIFT_SLEEP, with.size, without.size, a, b, app)
    }

    fun driftMood(days: List<Day>): Pattern? {
        val d = days.filter { it.driftMin != null && it.moodGood != null }
        if (d.size < 2 * MIN_GROUP) return null
        val median = d.map { it.driftMin!! }.sorted()[d.size / 2]
        val high = d.filter { it.driftMin!! >= median && it.driftMin > 0 }
        val low = d.filter { it.driftMin!! < median || it.driftMin == 0 }
        return rates(Kind.DRIFT_MOOD, high, low) { it.moodGood!! }
    }

    fun deepUnlocks(days: List<Day>): Pattern? {
        val d = days.filter { it.deepUnlocks != null && it.deepDone != null }
        val many = d.filter { it.deepUnlocks!! >= DEEP_UNLOCKS }
        val few = d.filter { it.deepUnlocks!! < DEEP_UNLOCKS }
        return rates(Kind.DEEP_UNLOCKS_DONE, many, few) { it.deepDone!! }
    }

    fun firstLook(days: List<Day>): Pattern? {
        val d = days.filter { it.firstLookMin != null && it.doneCount != null }
        val early = d.filter { it.firstLookMin!! < EARLY_LOOK_MIN }
        val later = d.filter { it.firstLookMin!! >= EARLY_LOOK_MIN }
        return rates(Kind.FIRST_LOOK_DONE, early, later) { it.doneCount!! >= GOOD_DAY_DONE }
    }

    private fun rates(kind: Kind, with: List<Day>, without: List<Day>, good: (Day) -> Boolean): Pattern? {
        if (with.size < MIN_GROUP || without.size < MIN_GROUP) return null
        val a = (100.0 * with.count(good) / with.size).roundToInt()
        val b = (100.0 * without.count(good) / without.size).roundToInt()
        if (abs(a - b) < MIN_POINTS) return null
        return Pattern(kind, with.size, without.size, a, b)
    }
}
