package com.gurnoor.orbit.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * DAILY_LOG_SPEC §5.5 auto sources as pure rules. Each returns the auto value for the day
 * (1 = happened) or null when it can't be known yet — and auto can only add, so "no" is 0.
 */
object AutoRules {

    /** AUTO_PLAN: tomorrow's plan was set inside today's logical day. */
    fun plan(tomorrowSetAt: LocalDateTime?, today: LocalDate, clock: DayClock): Int =
        if (tomorrowSetAt != null && !tomorrowSetAt.isBefore(clock.startOf(today)) && tomorrowSetAt.isBefore(clock.endOf(today))) 1 else 0

    /** AUTO_DUMP_CLEARED: after 17:00, nothing untriaged — provided something was dumped today. */
    fun dumpCleared(now: LocalDateTime, untriaged: Int, dumpedToday: Int, eveningFrom: Int = 17 * 60, dayStart: Int = DayClock.DEFAULT_DAY_START): Int {
        val m = now.hour * 60 + now.minute
        val evening = m >= eveningFrom || m < dayStart
        return if (evening && untriaged == 0 && dumpedToday > 0) 1 else 0
    }

    /** AUTO_STEPS: the step count itself (done when ≥ target). */
    fun steps(count: Long?): Int? = count?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

    /**
     * AUTO_NO_PHONE_MORNING: no interactive screen event in the first [minutes] after the
     * confirmed wake. Unknown (null) until that window has passed.
     */
    fun noPhoneMorning(wake: LocalDateTime?, minutes: Int, interactive: List<LocalDateTime>, now: LocalDateTime): Int? {
        if (wake == null) return null
        val end = wake.plusMinutes(minutes.toLong())
        if (now.isBefore(end)) return null
        return if (interactive.none { it.isAfter(wake) && it.isBefore(end) }) 1 else 0
    }

    /**
     * AUTO_SCREEN_OFF for [date]: no interactive event between the target clock time (e.g. 00:30,
     * the late part of that logical day) and the day's end. Known only once the day has ended.
     */
    fun screenOff(date: LocalDate, target: LocalTime, interactive: List<LocalDateTime>, now: LocalDateTime, clock: DayClock): Int? {
        val end = clock.endOf(date)
        if (now.isBefore(end)) return null
        val start = if (target.isBefore(LocalTime.of(12, 0))) date.plusDays(1).atTime(target) else date.atTime(target)
        if (!start.isBefore(end)) return null
        return if (interactive.none { !it.isBefore(start) && it.isBefore(end) }) 1 else 0
    }

    /** AUTO_FOCUS_BLOCK: a calendar event of ≥ 90 min titled "Focus" or "Deep work". */
    fun focusBlock(events: List<Pair<String, Long>>): Int =
        if (events.any { (title, minutes) -> minutes >= 90 && (title.contains("focus", true) || title.contains("deep work", true)) }) 1 else 0

    /** AUTO_MOOD_NOTE ("One line"): today's mood note was written. */
    fun moodNote(note: String?): Int = if (!note.isNullOrBlank()) 1 else 0
}
