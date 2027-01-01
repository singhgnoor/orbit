package com.gurnoor.orbit.domain

import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** How a course is studied: [minutesLeft] counted at [countedAt], in sessions of [minutes] (COURSES_SPEC). */
data class StudyRhythm(
    val minutesLeft: Int,
    val countedAt: LocalDateTime,
    val firstDay: LocalDate,
    val days: Set<Int>,
    val start: LocalTime,
    val minutes: Int,
    val onDaysOff: Boolean = false,
)

/** A busy stretch on the clock. */
data class Busy(val start: LocalDateTime, val end: LocalDateTime)

/** The course planner's rules. No Android, no clock of its own. */
object StudyRules {
    const val MAX_MINUTES = 300 * 60

    fun sessionsNeeded(minutesLeft: Int, minutes: Int): Int = if (minutesLeft <= 0) 0 else (minutesLeft + minutes - 1) / minutes

    /** Every session's date, in order: from [StudyRhythm.countedAt] on, days off skipped, until the hours are used up. */
    fun sessions(r: StudyRhythm, off: List<DayRange>): List<LocalDate> {
        if (r.days.isEmpty()) return emptyList()
        val skip = if (r.onDaysOff) emptyList() else off
        return generateSequence(maxOf(r.firstDay, r.countedAt.toLocalDate())) { it.plusDays(1) }
            .filter { it.dayOfWeek.value in r.days && it.atTime(r.start).isAfter(r.countedAt) && skip.none { o -> it in o } }
            .take(sessionsNeeded(r.minutesLeft, r.minutes)).toList()
    }

    fun begun(sessions: List<LocalDate>, start: LocalTime, now: LocalDateTime): List<LocalDate> = sessions.filter { !it.atTime(start).isAfter(now) }

    /** What's still left at [now]; sessions that went by count as done. */
    fun minutesLeft(r: StudyRhythm, off: List<DayRange>, now: LocalDateTime): Int =
        (r.minutesLeft - begun(sessions(r, off), r.start, now).size * r.minutes).coerceAtLeast(0)

    fun clashes(sessions: List<LocalDate>, start: LocalTime, minutes: Int, busy: List<Busy>): Int {
        if (busy.isEmpty()) return 0
        return sessions.count { d -> val a = d.atTime(start); val b = a.plusMinutes(minutes.toLong()); busy.any { it.start < b && a < it.end } }
    }

    /** The start nearest to the chosen one where no session meets anything, between 06:00 and 23:00. */
    fun freeStart(sessions: List<LocalDate>, start: LocalTime, minutes: Int, busy: List<Busy>, now: LocalDateTime): LocalTime? {
        val at = start.toSecondOfDay() / 60
        return (6 * 60..23 * 60 - minutes step 30).sortedBy { kotlin.math.abs(it - at) }.map { LocalTime.of(it / 60, it % 60) }
            .firstOrNull { t -> t != start && (sessions.isEmpty() || sessions.first().atTime(t).isAfter(now)) && clashes(sessions, t, minutes, busy) == 0 }
    }

    /** − / +: whole hours, so 7 h 30 goes to 7 or 8. */
    fun step(minutesLeft: Int, up: Boolean): Int =
        (if (up) (minutesLeft / 60 + 1) * 60 else (minutesLeft - 1).coerceAtLeast(0) / 60 * 60).coerceIn(60, MAX_MINUTES)

    /** The web address in what was pasted, or null. Only http(s), so a tap can never open anything else. */
    fun link(text: String): String? {
        val t = text.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val u = if ("://" in t) t else "https://$t"
        val uri = runCatching { URI(u) }.getOrNull() ?: return null
        return u.takeIf { uri.scheme?.lowercase() in setOf("http", "https") && uri.host?.contains('.') == true }
    }

    /** "coursera.org/learn/machine-learning" → "Machine learning". Null when the address doesn't say. */
    fun nameFrom(link: String): String? {
        val parts = runCatching { URI(link).path }.getOrNull()?.split('/')?.filter { it.isNotBlank() } ?: return null
        val i = parts.indexOfFirst { it in setOf("learn", "specializations", "professional-certificates", "projects", "course", "courses") }
        val slug = parts.getOrNull(i + 1)?.takeIf { i >= 0 } ?: return null
        return slug.replace(Regex("[-_]+"), " ").trim().replaceFirstChar { it.uppercase() }.take(60).ifBlank { null }
    }
}
