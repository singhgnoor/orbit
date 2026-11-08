package com.gurnoor.orbit.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * The 04:00 day boundary (see docs/notes/c-day-boundary.md).
 * "Today" is the local date of (now − dayStart), so late nights count as the previous day.
 */
class DayClock(private val dayStartMinutes: Int = DEFAULT_DAY_START) {

    fun today(now: LocalDateTime): LocalDate = now.minusMinutes(dayStartMinutes.toLong()).toLocalDate()

    /** The date an evening plan targets. */
    fun tomorrow(now: LocalDateTime): LocalDate = today(now).plusDays(1)

    /** Wall-clock start of a logical day, e.g. 2026-11-08 → 2026-11-08T04:00. */
    fun startOf(date: LocalDate): LocalDateTime = date.atStartOfDay().plusMinutes(dayStartMinutes.toLong())

    /** Wall-clock end (exclusive) of a logical day. */
    fun endOf(date: LocalDate): LocalDateTime = startOf(date.plusDays(1))

    /** Wall-clock moment of [time] on logical day [date]: 01:00 on Mon's logical day is Tue 01:00. */
    fun at(date: LocalDate, time: LocalTime): LocalDateTime =
        if (time.toSecondOfDay() < dayStartMinutes * 60) date.plusDays(1).atTime(time) else date.atTime(time)

    val dayStartMinutesValue: Int get() = dayStartMinutes

    companion object {
        const val DEFAULT_DAY_START = 4 * 60
    }
}
