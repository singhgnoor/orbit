package com.gurnoor.orbit.domain

/**
 * Lengths for a Big 3 block on the calendar (Plan → "Give it a time"). Any length in 15-minute
 * steps from 15 min to 8 h; the chips are just the common ones. Pure, so it's unit-tested.
 */
object BlockLength {
    const val STEP = 15
    const val MIN = 15
    const val MAX = 8 * 60

    /** The chips shown in the sheet. Anything else reads as "custom" and is reached with −/+. */
    val CHIPS: List<Int> = listOf(30, 45, 60, 90, 120, 180)

    fun clamp(minutes: Int): Int {
        val snapped = ((minutes + STEP / 2) / STEP) * STEP
        return snapped.coerceIn(MIN, MAX)
    }

    fun shorter(minutes: Int): Int = clamp(minutes - STEP)
    fun longer(minutes: Int): Int = clamp(minutes + STEP)

    /**
     * Length from a start and an end given as minutes after midnight. An end at or before the
     * start means it runs past midnight (22:30 → 00:30 is 2 h).
     */
    fun between(startMinutes: Int, endMinutes: Int): Int {
        val raw = ((endMinutes - startMinutes) % 1440 + 1440) % 1440
        return clamp(if (raw == 0) 1440 else raw)
    }

    /** End as minutes after midnight (wraps past 24:00). */
    fun endOf(startMinutes: Int, lengthMinutes: Int): Int = (startMinutes + lengthMinutes) % 1440
}
