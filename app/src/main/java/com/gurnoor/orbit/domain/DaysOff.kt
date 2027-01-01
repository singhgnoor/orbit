package com.gurnoor.orbit.domain

import java.time.LocalDate

enum class DayOffKind { MIDSEM, HOLIDAY }

/** Days without classes, both ends included (CLASSES_SPEC §8). */
data class DayRange(val from: LocalDate, val to: LocalDate) {
    val days: Int get() = (to.toEpochDay() - from.toEpochDay() + 1).toInt()
    operator fun contains(d: LocalDate): Boolean = !d.isBefore(from) && !d.isAfter(to)
}

object DaysOff {

    /** Every week's date from [first] to [last], days off left out. Empty when nothing is left. */
    fun weekly(first: LocalDate, last: LocalDate, off: List<DayRange>): List<LocalDate> =
        generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(last) }.filter { d -> off.none { d in it } }.toList()

    /** The dates a class really meets in this term. */
    fun dates(slot: ClassSlot, term: Term, off: List<DayRange>): List<LocalDate> =
        if (slot.meets(term)) weekly(slot.first(term), slot.last(term), off) else emptyList()

    /** How many classes [range] takes out, not counting the ones [others] already took. */
    fun classesIn(range: DayRange, slots: List<ClassSlot>, term: Term, others: List<DayRange>): Int =
        slots.sumOf { s -> dates(s, term, others).count { it in range } }

    /**
     * Tapping days on the month: the first tap is one day, a later one stretches it, and the next
     * starts over. With [fixedFrom] (it has already begun) a tap only moves the end.
     */
    fun tap(now: DayRange?, d: LocalDate, fixedFrom: LocalDate? = null): DayRange = when {
        fixedFrom != null -> DayRange(fixedFrom, maxOf(fixedFrom, d))
        now == null || now.days > 1 || d.isBefore(now.from) -> DayRange(d, d)
        else -> DayRange(now.from, d)
    }
}
