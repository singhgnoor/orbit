package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/** Things that take hours every week (ORBIT_3_1_SPEC §3). Nothing is ever deleted, only moved between these. */
enum class CommitmentStatus { ACTIVE, PAUSED, FINISHED, DECLINED, SLEEPING }

/** Hours are kept in half-hour steps (§3.3). */
object WeeklyHours {
    const val MIN = 0.5f
    const val MAX = 40f
    const val STEP = 0.5f
    const val DEFAULT = 3f

    fun snap(h: Float): Float = ((h / STEP).roundToInt() * STEP).coerceIn(MIN, MAX)
    fun more(h: Float): Float = snap(h + STEP)
    fun less(h: Float): Float = snap(h - STEP)
}

/** What a week already holds, and what's left of it (docs/notes/r-commitments-and-decisions.md). */
object CommitmentLoad {
    val FROM: LocalTime = LocalTime.of(9, 0)
    val TO: LocalTime = LocalTime.of(22, 0)
    const val DAYS = 7

    data class Item(val hoursPerWeek: Float, val status: CommitmentStatus)

    /** Only active ones are being carried. */
    fun carrying(items: List<Item>): Float =
        items.filter { it.status == CommitmentStatus.ACTIVE }.sumOf { it.hoursPerWeek.toDouble() }.toFloat()

    data class Event(val title: String, val start: ZonedDateTime, val end: ZonedDateTime)

    data class Day(
        val date: LocalDate,
        val events: List<Event>,
        val everyday: List<EverydayBlock> = emptyList(),
        val overrides: List<EverydayOverride> = emptyList(),
    )

    /** The seven whole days that count: tomorrow onwards, so a half-gone today never shrinks the number. */
    fun days(today: LocalDate): List<LocalDate> = (1L..DAYS).map(today::plusDays)

    /** Free minutes on one day, 09:00–22:00, minus events and the everyday blocks placed around them. */
    fun freeMinutes(day: Day, zone: ZoneId): Long {
        val midnight = day.date.atStartOfDay()
        fun minute(t: ZonedDateTime) = Duration.between(midnight, t.withZoneSameInstant(zone).toLocalDateTime()).toMinutes().toInt()
        fun at(m: Int) = midnight.plusMinutes(m.toLong()).atZone(zone)
        val fixed = day.events.map { Fixed(it.title, Span(minute(it.start), minute(it.end))) }
        val placed = EverydayPlacer.place(day.everyday, day.date.dayOfWeek, fixed, emptyList(), day.overrides)
        val busy = day.events.map { Interval(it.start, it.end) } + placed.map { Interval(at(it.span.start), at(it.span.end)) }
        return FreeGapFinder.gaps(busy, FreeGapFinder.window(day.date, FROM, TO, zone)).sumOf { it.minutes }
    }

    /** Rounded to the hour once, after adding up the days. */
    fun freeHours(days: List<Day>, zone: ZoneId): Int = (days.sumOf { freeMinutes(it, zone) } / 60.0).roundToInt()

    /** "That's more than the week has." Never with no calendar ([freeHours] null), and it never blocks a yes. */
    fun moreThanTheWeekHas(carrying: Float, extra: Float, freeHours: Int?): Boolean =
        freeHours != null && extra > 0f && carrying + extra > freeHours
}

/** Placed time per commitment (§3.5): only what's really on Shape, never a guess. */
object CommitmentHours {
    data class Block(val commitmentId: Long, val start: Instant, val end: Instant)

    /**
     * Minutes placed for each commitment inside [from, to). Overlapping blocks of one commitment
     * count once: quick tasks each store their whole shared block, so adding them up would inflate it.
     */
    fun minutes(blocks: List<Block>, from: Instant, to: Instant): Map<Long, Long> =
        blocks.groupBy { it.commitmentId }.mapValues { (_, list) ->
            var total = 0L
            var reached = from
            list.sortedBy { it.start }.forEach { b ->
                val s = maxOf(b.start, reached)
                val e = minOf(b.end, to)
                if (e > s) { total += Duration.between(s, e).toMinutes(); reached = e }
            }
            total
        }.filterValues { it > 0 }
}

/** "Still worth its 5 h a week?" (§3.6): on screen in the Week view, one card a week, never a notification. */
object CommitmentReview {
    const val EVERY_DAYS = 28L

    data class Item(
        val id: Long,
        val status: CommitmentStatus,
        val startDate: LocalDate,
        val endDate: LocalDate?,
        val lastReviewedOn: LocalDate?,
    )

    enum class Kind { STILL_WORTH_IT, END_PASSED }
    data class Card(val id: Long, val kind: Kind)

    /** Oldest question first. A passed end date asks from the day after it. */
    fun card(items: List<Item>, today: LocalDate, weekStart: LocalDate): Card? {
        // One answer a week is enough.
        if (items.any { it.lastReviewedOn != null && !it.lastReviewedOn.isBefore(weekStart) }) return null
        return items.asSequence().filter { it.status == CommitmentStatus.ACTIVE }.flatMap { i ->
            val again = (i.lastReviewedOn ?: i.startDate).plusDays(EVERY_DAYS)
            val ended = i.endDate?.plusDays(1)
            sequenceOf(
                ended?.takeIf { !it.isAfter(today) }?.let { Triple(it, i.id, Kind.END_PASSED) },
                // Once the end date has passed, that's the question to ask.
                again.takeIf { !it.isAfter(today) && (ended == null || ended.isAfter(today)) }?.let { Triple(it, i.id, Kind.STILL_WORTH_IT) },
            ).filterNotNull()
        }.minWithOrNull(compareBy({ it.first }, { it.second }))?.let { Card(it.second, it.third) }
    }
}

/** "Let me sleep on it" (§3.3): back in evening step 1 after a night, one row at a time. */
object SleepOnIt {
    data class Item(val id: Long, val sleptOn: LocalDate)

    /** [handledOn] = the last evening one was answered or put off; nothing more is asked that evening. */
    fun tonight(items: List<Item>, today: LocalDate, handledOn: LocalDate?): Item? =
        if (handledOn == today) null
        else items.filter { it.sleptOn.isBefore(today) }.minWithOrNull(compareBy({ it.sleptOn }, { it.id }))
}

/** "What would give way?" as one readable column: `Robotics club; Sleep`. */
object GaveWay {
    const val SEPARATOR = "; "
    fun encode(names: List<String>): String? =
        names.map { it.replace(";", ",").trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEPARATOR).ifEmpty { null }
    fun decode(v: String?): List<String> = v?.split(";")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}
