package com.gurnoor.orbit.domain

import java.time.LocalTime

/**
 * DAILY_LOG_SPEC §5.2. Text only — never a notification.
 * Tonight is modelled as "same bedtime as last night, typical wake"; earlier bedtimes are tried
 * in order and the smallest shift that adds ≥4 points wins.
 */
object TonightTip {
    val SHIFTS = listOf(15, 20, 30)
    const val MIN_GAIN = 4

    enum class Factor { DURATION, CONSISTENCY, TIMING }

    sealed interface Tip {
        data object KeepIt : Tip
        data object SameBedtime : Tip
        data class LightsOut(val at: LocalTime, val minutesEarlier: Int, val projectedScore: Int, val factor: Factor) : Tip
    }

    /**
     * @param nights the last up-to-7 nights, oldest first; the last one is last night.
     * @param lastScore last night's score (≥85 → keep it).
     */
    fun suggest(
        nights: List<Night>,
        lastScore: Int,
        targetMinutes: Int = SleepScore.DEFAULT_TARGET_MIN,
        targetMidpointMinute: Int = SleepScore.DEFAULT_TARGET_MIDPOINT,
    ): Tip {
        if (lastScore >= 85) return Tip.KeepIt
        val last = nights.lastOrNull() ?: return Tip.SameBedtime
        val recent = nights.takeLast(7)
        val typicalWake = LocalTime.ofSecondOfDay(
            (SleepScore.median(recent.map { SleepScore.rel(it.wake.toLocalTime()) }).let { (it + 18 * 60) % 1440 } * 60).toLong(),
        )
        val wake = last.wake.plusDays(1).with(typicalWake)
        val bedTime = last.bed.toLocalTime()
        // Tonight's bed is the evening before tomorrow's wake.
        var bed = wake.toLocalDate().atTime(bedTime)
        if (!bed.isBefore(wake)) bed = bed.minusDays(1)
        val prevBeds = recent.map { it.bed.toLocalTime() }

        val base = SleepScore.score(Night(bed, wake), prevBeds, targetMinutes, targetMidpointMinute)
        for (shift in SHIFTS) {
            val s = SleepScore.score(Night(bed.minusMinutes(shift.toLong()), wake), prevBeds, targetMinutes, targetMidpointMinute)
            if (s.score - base.score >= MIN_GAIN) {
                val gains = mapOf(
                    Factor.DURATION to s.duration - base.duration,
                    Factor.CONSISTENCY to s.consistency - base.consistency,
                    Factor.TIMING to s.timing - base.timing,
                )
                return Tip.LightsOut(bed.minusMinutes(shift.toLong()).toLocalTime(), shift, s.score, gains.maxBy { it.value }.key)
            }
        }
        return Tip.SameBedtime
    }
}
