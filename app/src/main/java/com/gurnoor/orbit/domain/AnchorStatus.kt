package com.gurnoor.orbit.domain

import java.time.LocalDate

/**
 * DAILY_LOG_SPEC §5.5 and docs/notes/f-anchor-merge.md. Auto can only add:
 * effective = override ? manual : max(manual, auto).
 */
object AnchorStatus {

    data class Day(val target: Int, val manual: Int = 0, val auto: Int = 0, val override: Boolean = false) {
        val effective: Int get() = if (override) manual else maxOf(manual, auto)
        val done: Boolean get() = effective >= target
        val autoDone: Boolean get() = !override && auto >= target && manual < target
    }

    enum class Xp { AWARD, REVOKE, NONE }

    /**
     * Tap: off ↔ target. Clearing the manual value never hides an auto check (that is what
     * "Undo for today" is for), so tapping an auto-done tile changes nothing.
     */
    fun toggle(d: Day): Day = if (d.done) d.copy(manual = 0) else d.copy(manual = d.target)

    /** Counted anchors: the stepper sets the manual count. Lowering below auto means "not that many". */
    fun step(d: Day, n: Int): Day {
        val v = n.coerceIn(0, d.target)
        return d.copy(manual = v, override = d.override || v < d.auto)
    }

    /** Long-press "Undo for today" on an auto-done tile. */
    fun undo(d: Day): Day = d.copy(manual = 0, override = true)

    /** Auto values only rise within a day (a failed later fetch never lowers it). */
    fun applyAuto(d: Day, value: Int): Day = d.copy(auto = maxOf(d.auto, value))

    /**
     * XP for a transition. Award on reaching the target (the key makes it once per day).
     * Only "Undo for today" revokes; un-toggling a manual tile keeps the +15 (§1).
     */
    fun xp(before: Day, after: Day, isUndo: Boolean): Xp = when {
        !before.done && after.done -> Xp.AWARD
        isUndo && before.done && !after.done -> Xp.REVOKE
        else -> Xp.NONE
    }

    data class Row(val habitId: Long, val date: LocalDate, val source: CheckSource, val value: Int, val override: Boolean)

    /** Merge stored rows into per-day state. */
    fun days(rows: List<Row>, targets: Map<Long, Int>): Map<Pair<Long, LocalDate>, Day> =
        rows.groupBy { it.habitId to it.date }.mapNotNull { (key, rs) ->
            val target = targets[key.first] ?: return@mapNotNull null
            val m = rs.firstOrNull { it.source == CheckSource.MANUAL }
            val a = rs.firstOrNull { it.source == CheckSource.AUTO }
            key to Day(target, m?.value ?: 0, a?.value ?: 0, m?.override ?: false)
        }.toMap()

    /** Distinct (habit, date) pairs that reached their target — what Rhythms counts. */
    fun doneDays(rows: List<Row>, targets: Map<Long, Int>): Set<Pair<Long, LocalDate>> =
        days(rows, targets).filterValues { it.done }.keys
}
