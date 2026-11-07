package com.gurnoor.orbit.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Pure decisions about the three daily nudges (see docs/notes/a-nudge-scheduling.md).
 * No Android types here so every rule is unit tested.
 */
object NudgePolicy {

    const val MAX_PER_EVENING = 2
    val MAX_WINDOW: Duration = Duration.ofMinutes(10)

    data class Config(
        val eveningMinutes: Int = 20 * 60,
        val followUpEnabled: Boolean = true,
        val followUpMinutes: Int = 21 * 60 + 30,
        val morningMinutes: Int = 7 * 60 + 30,
        val quietStartMinutes: Int = 22 * 60,
        val quietEndMinutes: Int = 7 * 60 + 30,
        val dayStartMinutes: Int = DayClock.DEFAULT_DAY_START,
    )

    /** Everything the policy needs to know about plans and what was already sent. */
    data class State(
        /** A plan with setAt exists for the evening's target date (logical today + 1). */
        val tomorrowPlanned: Boolean,
        /** "Not tonight" was chosen for the target date. */
        val tomorrowSkipped: Boolean,
        /** How many evening notifications were posted for the target date. */
        val eveningSentCount: Int,
        /** The first evening notification was posted. */
        val eveningPosted: Boolean,
        /** The user swiped the first one away. */
        val eveningDismissed: Boolean,
        /** A plan with setAt exists for logical today. */
        val todayPlanned: Boolean,
        /** The morning brief was already posted for logical today. */
        val morningSent: Boolean,
    )

    data class Alarm(val at: LocalDateTime, val kind: NudgeKind, val windowLength: Duration)

    /** Quiet hours are the half-open range [start, end), possibly wrapping midnight. */
    fun inQuietHours(time: LocalTime, cfg: Config): Boolean {
        val m = time.hour * 60 + time.minute
        val s = cfg.quietStartMinutes
        val e = cfg.quietEndMinutes
        return when {
            s == e -> false
            s < e -> m in s until e
            else -> m >= s || m < e
        }
    }

    fun decide(kind: NudgeKind, now: LocalDateTime, cfg: Config, state: State): Boolean {
        if (inQuietHours(now.toLocalTime(), cfg)) return false
        return when (kind) {
            NudgeKind.EVENING ->
                !state.tomorrowPlanned && !state.tomorrowSkipped && state.eveningSentCount < MAX_PER_EVENING &&
                    !state.eveningPosted
            NudgeKind.FOLLOW_UP ->
                cfg.followUpEnabled && !state.tomorrowPlanned && !state.tomorrowSkipped &&
                    state.eveningPosted && !state.eveningDismissed && state.eveningSentCount < MAX_PER_EVENING
            NudgeKind.MORNING -> state.todayPlanned && !state.morningSent
        }
    }

    private fun slots(cfg: Config): List<Pair<Int, NudgeKind>> = buildList {
        add(cfg.eveningMinutes to NudgeKind.EVENING)
        if (cfg.followUpEnabled) add(cfg.followUpMinutes to NudgeKind.FOLLOW_UP)
        add(cfg.morningMinutes to NudgeKind.MORNING)
    }

    /** The next slot strictly after [now] whose start isn't inside quiet hours. */
    fun nextAlarm(now: LocalDateTime, cfg: Config): Alarm? {
        val candidates = (0..2).flatMap { dayOffset ->
            val day = now.toLocalDate().plusDays(dayOffset.toLong())
            slots(cfg).map { (minutes, kind) -> day.atStartOfDay().plusMinutes(minutes.toLong()) to kind }
        }
        val next = candidates
            .filter { (at, _) -> at.isAfter(now) && !inQuietHours(at.toLocalTime(), cfg) }
            .minByOrNull { it.first } ?: return null
        return Alarm(next.first, next.second, windowLength(next.first, cfg))
    }

    /** Up to 10 minutes, shrunk so an inexact delivery can't land inside quiet hours. */
    fun windowLength(at: LocalDateTime, cfg: Config): Duration {
        var probe = Duration.ZERO
        val step = Duration.ofMinutes(1)
        while (probe < MAX_WINDOW) {
            val next = probe.plus(step)
            if (inQuietHours(at.plus(next).toLocalTime(), cfg)) break
            probe = next
        }
        return if (probe.isZero) step else probe
    }

    /** The plan date an evening belongs to: logical today + 1 (so 00:30 is still "tonight"). */
    fun eveningPlanDate(now: LocalDateTime, cfg: Config): LocalDate = DayClock(cfg.dayStartMinutes).tomorrow(now)
}
