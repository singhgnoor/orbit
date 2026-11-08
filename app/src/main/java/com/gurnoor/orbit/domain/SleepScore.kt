package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One night, bed → wake, in local time. */
data class Night(val bed: LocalDateTime, val wake: LocalDateTime) {
    val asleepMinutes: Double get() = Duration.between(bed, wake).seconds / 60.0
    val midpoint: LocalDateTime get() = bed.plusSeconds(Duration.between(bed, wake).seconds / 2)
}

/**
 * DAILY_LOG_SPEC §5.1. All times are compared as minutes relative to 18:00 so the night never
 * wraps (23:50 → 350, 00:20 → 380). Minutes are fractional: the Figma sample (midpoint 04:37:30)
 * must land on 78, which truncated minutes would round to 79.
 */
object SleepScore {
    const val DEFAULT_TARGET_MIN = 450
    const val DEFAULT_TARGET_MIDPOINT = 4 * 60 + 15
    const val BASELINE_NIGHTS = 3
    const val NEUTRAL_CONSISTENCY = 24.0

    enum class Label { GREAT, SOLID, OKAY, LIGHT }

    data class Result(
        val score: Int,
        val duration: Double,
        val consistency: Double,
        val timing: Double,
        val asleepMinutes: Double,
        /** Null while the baseline is still building. */
        val bedOffsetMinutes: Double?,
        val midpointLateMinutes: Double,
        /** Nights still needed for a baseline (0 once there are 3). */
        val baselineNightsLeft: Int,
    ) {
        val label: Label get() = labelFor(score)
    }

    /** Minutes after 18:00, fractional, in [0, 1440). */
    fun rel(t: LocalTime): Double {
        val m = t.toSecondOfDay() / 60.0 - 18 * 60
        return ((m % 1440) + 1440) % 1440
    }

    fun rel(minuteOfDay: Int): Double = rel(LocalTime.ofSecondOfDay(((minuteOfDay % 1440 + 1440) % 1440) * 60L))

    /** Circular distance between two clock times, in minutes (0..720). */
    fun circularDiff(a: LocalTime, b: LocalTime): Double {
        val d = abs(rel(a) - rel(b))
        return min(d, 1440 - d)
    }

    fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /**
     * @param prevBedtimes bedtimes of up to the previous 7 confirmed nights (any order).
     */
    fun score(
        night: Night,
        prevBedtimes: List<LocalTime>,
        targetMinutes: Int = DEFAULT_TARGET_MIN,
        targetMidpointMinute: Int = DEFAULT_TARGET_MIDPOINT,
    ): Result {
        val asleep = night.asleepMinutes
        val duration = 45.0 * min(asleep / targetMinutes, 1.0)

        val prev = prevBedtimes.takeLast(7)
        val (consistency, offset) = if (prev.size < BASELINE_NIGHTS) {
            NEUTRAL_CONSISTENCY to null
        } else {
            val med = median(prev.map(::rel))
            val off = abs(rel(night.bed.toLocalTime()) - med).let { min(it, 1440 - it) }
            30.0 * max(0.0, 1 - off / 90.0) to off
        }

        val late = max(0.0, rel(night.midpoint.toLocalTime()) - rel(targetMidpointMinute))
        val timing = 25.0 * max(0.0, 1 - late / 120.0)

        return Result(
            score = (duration + consistency + timing).roundToInt().coerceIn(0, 100),
            duration = duration,
            consistency = consistency,
            timing = timing,
            asleepMinutes = asleep,
            bedOffsetMinutes = offset,
            midpointLateMinutes = late,
            baselineNightsLeft = max(0, BASELINE_NIGHTS - prev.size),
        )
    }

    fun labelFor(score: Int): Label = when {
        score >= 85 -> Label.GREAT
        score >= 70 -> Label.SOLID
        score >= 55 -> Label.OKAY
        else -> Label.LIGHT
    }

    /** Scores for a run of nights, oldest first; each uses the up-to-7 nights before it. */
    fun history(nights: List<Night>, targetMinutes: Int = DEFAULT_TARGET_MIN, targetMidpointMinute: Int = DEFAULT_TARGET_MIDPOINT): List<Int> =
        nights.mapIndexed { i, n ->
            score(n, nights.subList(max(0, i - 7), i).map { it.bed.toLocalTime() }, targetMinutes, targetMidpointMinute).score
        }

    sealed interface Delta {
        data class Up(val points: Int) : Delta
        data object Lighter : Delta
        data object None : Delta
    }

    /** "+N on your 7-day average" only with ≥3 previous scores and N ≥ 1. */
    fun delta(score: Int, previousScores: List<Int>): Delta {
        val prev = previousScores.takeLast(7)
        if (prev.size < BASELINE_NIGHTS) return Delta.None
        val avg = prev.average()
        val n = (score - avg).roundToInt()
        return when {
            n >= 1 -> Delta.Up(n)
            score < avg -> Delta.Lighter
            else -> Delta.None
        }
    }
}
