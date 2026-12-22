package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** How a choice turned out (ORBIT_3_1_SPEC §4). About deciding, not about being right. */
enum class DecisionOutcome(val credit: Double) { AS_EXPECTED(1.0), PARTLY(0.5), DIFFERENTLY(0.0) }

/** "How sure are you?": 50% (a coin flip) to 95% (very sure), in fives. */
object HowSure {
    const val MIN = 50
    const val MAX = 95
    const val STEP = 5
    const val DEFAULT = 70
    fun snap(v: Int): Int = ((v / STEP.toDouble()).roundToInt() * STEP).coerceIn(MIN, MAX)
}

/** The original words can change for 24 hours, then never again (§4.3). Elapsed time, so time zones don't matter. */
object DecisionLock {
    val WINDOW: Duration = Duration.ofHours(24)

    fun locksAt(createdAt: Instant): Instant = createdAt.plus(WINDOW)
    fun editable(createdAt: Instant, lockedAt: Instant?, now: Instant): Boolean = lockedAt == null && now.isBefore(locksAt(createdAt))
}

enum class ReviewIn { TWO_WEEKS, ONE_MONTH, THREE_MONTHS;
    fun from(day: LocalDate): LocalDate = when (this) {
        TWO_WEEKS -> day.plusWeeks(2)
        ONE_MONTH -> day.plusMonths(1)
        THREE_MONTHS -> day.plusMonths(3)
    }
}

/** At most one review an evening, oldest first, never in Short night, never a notification (§4.4). */
object ReviewQueue {
    data class Item(val id: Long, val reviewOn: LocalDate, val createdAt: Instant)

    /** [handledOn] = the last evening one was answered or put off with "Not tonight". */
    fun tonight(waiting: List<Item>, today: LocalDate, handledOn: LocalDate?, shortNight: Boolean = false): Item? =
        if (shortNight || handledOn == today) null
        else waiting.filter { !it.reviewOn.isAfter(today) }.minWithOrNull(compareBy({ it.reviewOn }, { it.createdAt }, { it.id }))
}

/** How sure you felt next to how it went (§4.5). Counts always shown; no score, no grade. */
object Calibration {
    const val NEEDED = 10
    const val BAND_MIN = 3
    private val BANDS = listOf(50..65, 70..80, 85..95)

    data class Item(val confidence: Int, val outcome: DecisionOutcome)

    /** "When you felt about [felt]% sure, it went as expected about [inTen] times in 10 ([count] decisions)." */
    data class Band(val felt: Int, val inTen: Int, val count: Int)

    sealed interface Result {
        data class NotYet(val remaining: Int) : Result
        data class Ready(val bands: List<Band>) : Result
    }

    fun of(reviewed: List<Item>): Result {
        if (reviewed.size < NEEDED) return Result.NotYet(NEEDED - reviewed.size)
        return Result.Ready(
            BANDS.mapNotNull { range ->
                val xs = reviewed.filter { it.confidence in range }
                if (xs.size < BAND_MIN) null else Band(
                    // What was really felt in this band, to the nearest five.
                    felt = HowSure.snap(xs.map { it.confidence }.average().roundToInt()),
                    inTen = (xs.sumOf { it.outcome.credit } / xs.size * 10).roundToInt(),
                    count = xs.size,
                )
            },
        )
    }
}
