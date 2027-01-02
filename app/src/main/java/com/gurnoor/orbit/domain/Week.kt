package com.gurnoor.orbit.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** Plan your week (ORBIT_4_SPEC), pure Kotlin. Dates are DayClock days; times are minutes of the day, as in DayShape. */
object Weeks {
    fun start(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    fun days(weekStart: LocalDate): List<LocalDate> = (0L..6L).map(weekStart::plusDays)

    /** The week "Plan the week" is about: on Sunday the coming one, otherwise this one (§7). */
    fun toPlan(today: LocalDate): LocalDate = start(today.plusDays(1))

    /** A "sometime this week" task belongs to the week of [day]; after that it's an ordinary candidate (§6). */
    fun isFor(weekOf: LocalDate?, day: LocalDate): Boolean = weekOf == start(day)

    /** The evening's extra step (§7): on Sundays, and only when there's a weekly rhythm to place. */
    fun eveningStep(today: LocalDate, hasWeekly: Boolean): Boolean = today.dayOfWeek == DayOfWeek.SUNDAY && hasWeekly
}

/** Parts of the day a session may fall in (§3). */
enum class PartOfDay(val from: Int, val to: Int) {
    MORNING(6 * 60, 12 * 60), AFTERNOON(12 * 60, 17 * 60), EVENING(17 * 60, 22 * 60), ANY(9 * 60, 22 * 60);

    val window: Span get() = Span(from, to)
}

/** A rhythm with a number of times a week. [times] is this week's number: 0 = not this week. */
data class WeeklyRhythm(
    val id: Long,
    val name: String,
    val times: Int,
    val minutes: Int,
    val window: Span = PartOfDay.ANY.window,
    /** Bit 0 = Monday … bit 6 = Sunday. 0 = any day is as good. */
    val preferredDays: Int = 0,
) {
    fun prefers(day: DayOfWeek): Boolean = (preferredDays shr (day.value - 1)) and 1 == 1
}

/** A place in the week for one rhythm. [id] 0 = only a suggestion, not saved. */
data class RhythmSession(val rhythmId: Long, val date: LocalDate, val span: Span, val id: Long = 0, val letGo: Boolean = false)

/** One day as the planner sees it: [busy] is everything on it except the sessions themselves. */
data class WeekDay(val date: LocalDate, val busy: List<Span> = emptyList(), val rest: Boolean = false)

/** How one rhythm stands in a week. Only what's there, never what isn't (§2.6). */
data class RhythmWeek(val done: Int, val planned: Int)

object WeekPlanner {

    /** A rhythm's check-in on a day. */
    data class Done(val rhythmId: Long, val date: LocalDate)

    /**
     * Everything known about a week. [nowMinute] is now on [today]'s clock (after midnight: 1440 and
     * up). [sessions] are the saved ones, [done] the check-ins; both may reach outside the week.
     */
    data class Week(
        val days: List<WeekDay>,
        val today: LocalDate,
        val nowMinute: Int,
        val sessions: List<RhythmSession> = emptyList(),
        val done: Set<Done> = emptySet(),
    ) {
        private val dates = days.map { it.date }.toSet()

        fun doneDates(rhythm: Long): Set<LocalDate> = done.filter { it.rhythmId == rhythm && it.date in dates }.map { it.date }.toSet()

        private fun open(rhythm: Long): List<RhythmSession> {
            val ticked = doneDates(rhythm)
            return sessions.filter { it.rhythmId == rhythm && it.date in dates && it.date !in ticked }
        }

        /** Still to come and not ticked. Today's counts all day, also after its time (§2.5). */
        fun ahead(rhythm: Long): List<RhythmSession> = open(rhythm).filter { !it.letGo && !it.date.isBefore(today) }

        /** Its day went by without a check-in: may be offered another time. Never shown as missed (§2.4). */
        fun passed(rhythm: Long): List<RhythmSession> = open(rhythm).filter { !it.letGo && it.date.isBefore(today) }

        fun letGo(rhythm: Long): Int = open(rhythm).count { it.letGo }
    }

    /** Days, not rows: a second one moved onto the same day in Google is still one day. */
    fun count(rhythm: Long, week: Week): RhythmWeek =
        RhythmWeek(week.doneDates(rhythm).size, week.ahead(rhythm).distinctBy { it.date }.size)

    /** How many more sessions this week could get a place. */
    fun toPlace(r: WeeklyRhythm, week: Week): Int =
        (r.times - week.doneDates(r.id).size - week.ahead(r.id).distinctBy { it.date }.size - week.letGo(r.id)).coerceAtLeast(0)

    /**
     * The week's number once [s] is one fewer. Never more than what's left on screen, so the place that
     * was just given up isn't suggested again when an earlier day went by. [shown] = the dashed ones.
     */
    fun oneFewer(r: WeeklyRhythm, s: RhythmSession, week: Week, shown: List<RhythmSession>): Int {
        val left = week.copy(sessions = week.sessions - s)
        val has = left.doneDates(r.id).size + left.ahead(r.id).distinctBy { it.date }.size + left.letGo(r.id) + (shown - s).count { it.rhythmId == r.id }
        return minOf(r.times - 1, has).coerceAtLeast(0)
    }

    /** Dashed suggestions for whatever has no place yet (§4). Fewer than asked when the week is full. */
    fun suggest(rhythms: List<WeeklyRhythm>, week: Week): List<RhythmSession> {
        val out = ArrayList<RhythmSession>()
        val waiting = rhythms.filter { toPlace(it, week) > 0 }.toMutableList()
        while (waiting.isNotEmpty()) {
            // Worked out again each time: what was just placed may have taken the next one's days.
            val options = waiting.associateWith { openDays(it, week, out) }
            val r = waiting.minBy { options.getValue(it).size - toPlace(it, week) }
            waiting -= r
            out += choose(r, options.getValue(r), toPlace(r, week), week, out)
        }
        return out.sortedWith(ORDER)
    }

    /**
     * Last week's days and times on this week's dates (§4). A taken time moves to the nearest free
     * one that day; whatever finds no place on its day gets a new one from [suggest].
     */
    fun sameAsLastWeek(rhythms: List<WeeklyRhythm>, lastWeek: List<RhythmSession>, week: Week): List<RhythmSession> {
        val out = ArrayList<RhythmSession>()
        val byId = rhythms.associateBy { it.id }
        val byDate = week.days.associateBy { it.date }
        for (old in lastWeek.filter { !it.letGo }.sortedWith(ORDER)) {
            val r = byId[old.rhythmId] ?: continue
            val day = byDate[old.date.plusWeeks(1)] ?: continue
            if (out.count { it.rhythmId == r.id } >= toPlace(r, week) || !isOpen(r, day, week, out)) continue
            val span = near(r, old.span.start, r.minutes, day, week, out) ?: continue
            out += RhythmSession(r.id, day.date, span)
        }
        // The copies count as placed while the rest finds its days.
        return (out + suggest(rhythms, week.copy(sessions = week.sessions + out))).sortedWith(ORDER)
    }

    /**
     * Passed sessions with another time this week (§2.4): one offer each, until answered or the week ends, latest first, and none once
     * check-ins on other days have already made up the number.
     */
    fun moves(rhythms: List<WeeklyRhythm>, week: Week): List<Pair<RhythmSession, RhythmSession>> {
        val free = suggest(rhythms, week).groupBy { it.rhythmId }
        return rhythms.flatMap { r -> week.passed(r.id).sortedByDescending { it.date }.zip(free[r.id].orEmpty()) }
    }

    /** Everyday blocks a weekly rhythm of the same name stands in for, so gym isn't busy twice (§3). */
    fun standIns(blocks: List<EverydayBlock>, rhythms: List<WeeklyRhythm>): Set<Long> {
        val names = rhythms.filter { it.times > 0 }.map { it.name.trim().lowercase() }.toSet()
        return blocks.filter { it.name.trim().lowercase() in names }.map { it.id }.toSet()
    }

    /**
     * Everything on a day except the sessions: events, tasks with a time, and the everyday blocks, which
     * find their place around all of it and around the [sessions] too.
     */
    fun busy(
        date: LocalDate, events: List<Fixed>, tasks: List<Span>, sessions: List<Span>,
        everyday: List<EverydayBlock>, overrides: List<EverydayOverride> = emptyList(),
    ): List<Span> = events.map { it.span } + tasks +
        EverydayPlacer.place(everyday, date.dayOfWeek, events, tasks + sessions, overrides).map { it.span }

    /**
     * The dashed sessions on screen: the [draft] (dragged, or copied from last week) exactly as it was
     * left, and suggestions for whatever still has no place. A draft only goes when its day or its
     * number no longer allows it.
     */
    fun shown(rhythms: List<WeeklyRhythm>, week: Week, draft: List<RhythmSession>): List<RhythmSession> {
        val kept = ArrayList<RhythmSession>()
        for (s in draft) {
            val r = rhythms.firstOrNull { it.id == s.rhythmId } ?: continue
            if (canHold(r.id, s.date, week, kept) && kept.count { it.rhythmId == r.id } < toPlace(r, week)) kept += s
        }
        return (kept + suggest(rhythms, week.copy(sessions = week.sessions + kept))).sortedWith(ORDER)
    }

    /** Whether I can put a session there myself: also on a rest day, but never in the past or twice a day. */
    fun canHold(rhythm: Long, date: LocalDate, week: Week, others: List<RhythmSession>): Boolean =
        week.days.any { it.date == date } && !date.isBefore(week.today) && date !in week.doneDates(rhythm) &&
            (week.sessions + others).none { it.rhythmId == rhythm && it.date == date }

    /**
     * The time a session gets when it's put on [date]: as near as possible to [wanted], or [wanted]
     * itself when nothing is free. [others] = everything else that has a place, saved or dashed.
     */
    fun timeOn(r: WeeklyRhythm, date: LocalDate, wanted: Int, minutes: Int, week: Week, others: List<RhythmSession>): Span {
        val day = week.days.first { it.date == date }
        return near(r, wanted, minutes, day, week.copy(sessions = emptyList()), others) ?: Span(wanted, wanted + minutes)
    }

    /** A time dragged outside the part of the day was a choice too, so it may stay there. */
    private fun near(r: WeeklyRhythm, wanted: Int, minutes: Int, day: WeekDay, week: Week, placed: List<RhythmSession>): Span? {
        val from = maxOf(minOf(r.window.start, wanted), earliest(day, week))
        val to = maxOf(r.window.end, wanted + minutes)
        return ShapeMath.nearestFree(maxOf(wanted, from), minutes, busy(day, week, placed), from, to)?.let { Span(it, it + minutes) }
    }

    /** Something else is on at that time. Only ever a note. */
    fun meets(s: RhythmSession, week: Week, others: List<RhythmSession>): Boolean =
        week.days.firstOrNull { it.date == s.date }?.let { d -> busy(d, week.copy(sessions = emptyList()), others).any { it.overlaps(s.span) } } == true

    // ---------- days ----------

    private fun isOpen(r: WeeklyRhythm, day: WeekDay, week: Week, placed: List<RhythmSession>): Boolean =
        !day.rest && !day.date.isBefore(week.today) && day.date !in week.doneDates(r.id) &&
            (week.sessions + placed).none { it.rhythmId == r.id && it.date == day.date }

    /** Days this rhythm could go on, with the time it would get. */
    private fun openDays(r: WeeklyRhythm, week: Week, placed: List<RhythmSession>): Map<WeekDay, Span> =
        week.days.filter { isOpen(r, it, week, placed) }
            .mapNotNull { d -> fit(r, busy(d, week, placed), earliest(d, week))?.let { d to it } }.toMap()

    private fun choose(r: WeeklyRhythm, open: Map<WeekDay, Span>, need: Int, week: Week, placed: List<RhythmSession>): List<RhythmSession> {
        val taken = week.doneDates(r.id) + week.ahead(r.id).map { it.date }
        val free = open.keys.associateWith { d ->
            // What's already gone of today isn't free any more.
            ShapeMath.summary(busy(d, week, placed) + Span(0, earliest(d, week)), emptyList(), PartOfDay.ANY.from, PartOfDay.ANY.to).freeMinutes
        }
        // At most 35 ways to pick days from seven, so look at all of them. They come earliest first and
        // minWith keeps the first of equals, which is rule 4.
        val best = pick(open.keys.sortedBy { it.date }, minOf(need, open.size)).minWithOrNull(
            compareBy<List<WeekDay>>({ days -> -days.count { r.prefers(it.date.dayOfWeek) } }, { days -> unevenness(taken + days.map { it.date }) })
                .thenByDescending { days -> days.sumOf { free.getValue(it) } },
        ).orEmpty()
        return best.map { RhythmSession(r.id, it.date, open.getValue(it)) }
    }

    /** Sum of the squared gaps around the week, Sunday next to Monday: the smaller, the more even. */
    private fun unevenness(dates: Set<LocalDate>): Int {
        val days = dates.map { it.dayOfWeek.value }.sorted()
        return days.indices.sumOf { i ->
            val gap = if (i == days.lastIndex) days[0] + 7 - days[i] else days[i + 1] - days[i]
            gap * gap
        }
    }

    private fun <T> pick(from: List<T>, n: Int): List<List<T>> = when {
        n == 0 -> listOf(emptyList())
        from.size < n -> emptyList()
        else -> pick(from.drop(1), n - 1).map { listOf(from[0]) + it } + pick(from.drop(1), n)
    }

    // ---------- times ----------

    private fun busy(day: WeekDay, week: Week, placed: List<RhythmSession>): List<Span> =
        day.busy + (week.sessions + placed).filter { it.date == day.date && !it.letGo }.map { it.span }

    private fun earliest(day: WeekDay, week: Week): Int = if (day.date == week.today) ShapeMath.roundUp(week.nowMinute) else 0

    /** The first quarter hour in the part of the day, with breathing room if that's possible at all. */
    private fun fit(r: WeeklyRhythm, busy: List<Span>, notBefore: Int): Span? {
        if (r.minutes <= 0) return null
        fun first(room: Int): Span? =
            generateSequence(ShapeMath.roundUp(maxOf(r.window.start, notBefore))) { it + ShapeMath.STEP }
                .map { Span(it, it + r.minutes) }.takeWhile { it.end <= r.window.end }
                .firstOrNull { s -> busy.none { it.overlaps(Span(s.start - room, s.end + room)) } }
        return first(ShapeMath.BREATHING) ?: first(0)
    }

    private val ORDER = compareBy<RhythmSession>({ it.date }, { it.span.start }, { it.rhythmId })
}

/** Where a rhythm shows on the daily log (§3). The one place that decides it, for every screen. */
enum class LogPlace {
    /** An anchor of the day. */
    ANCHOR,
    /** "Also this week": there to tick, never open. */
    ALSO,
    /** Not this week. */
    HIDDEN;

    companion object {
        /** [times] = this week's number for a weekly rhythm, null for a daily one. */
        fun of(times: Int?, hasSession: Boolean, done: Boolean): LogPlace = when {
            times == null || hasSession -> ANCHOR
            times > 0 || done -> ALSO
            else -> HIDDEN
        }

        /** Whether it counts towards the day. A weekly one only adds once it's done: until then it isn't open. */
        fun counts(weekly: Boolean, done: Boolean): Boolean = !weekly || done

        /** Still open today, for the evening. [daysMask]: bit 0 = Monday, null = every day. Never a weekly one. */
        fun isOpen(weekly: Boolean, daysMask: Int?, day: DayOfWeek, done: Boolean): Boolean =
            !weekly && !done && (daysMask == null || (daysMask shr (day.value - 1)) and 1 == 1)
    }
}

/** What a session does after its event changed in Google (§9). */
sealed interface SessionFollow {
    /** Nothing to do, or no way to tell. */
    data object Keep : SessionFollow
    /** Its calendar is gone from the phone: the session stays, only the link goes. */
    data object Unlink : SessionFollow
    /** The event was deleted in Google: the session goes too. */
    data object Remove : SessionFollow
    data class Move(val date: LocalDate, val start: Int, val minutes: Int) : SessionFollow

    companion object {
        private const val LONGEST = 16 * 60

        /**
         * [written] is when Orbit last saw the event, [now] where it is now (null = not found).
         * [calendarThere] null = the calendars couldn't be read, [removing] = Orbit itself is taking it away.
         */
        fun of(calendarThere: Boolean?, removing: Boolean, written: Pair<LocalDateTime, LocalDateTime>, now: Pair<LocalDateTime, LocalDateTime>?, clock: DayClock): SessionFollow {
            if (removing || calendarThere == null) return Keep
            if (!calendarThere) return Unlink
            if (now == null) return Remove
            if (now == written) return Keep
            val (from, to) = now
            val minutes = Duration.between(from, to).toMinutes().toInt()
            // Made all-day or stretched over days: that's no session any more, so leave Orbit's own time alone.
            if (minutes !in 1..LONGEST) return Keep
            val date = clock.today(from)
            return Move(date, Duration.between(date.atStartOfDay(), from).toMinutes().toInt(), minutes)
        }
    }
}

/** What the weekly intention counts (§8): a rhythm's check-in days, or the evenings that were planned. */
object IntentionCount {
    fun of(rhythm: Long?, weekStart: LocalDate, plannedEvenings: Int, done: Collection<WeekPlanner.Done>): Int =
        if (rhythm == null) plannedEvenings
        else done.filter { it.rhythmId == rhythm && Weeks.start(it.date) == weekStart }.map { it.date }.distinct().size
}
