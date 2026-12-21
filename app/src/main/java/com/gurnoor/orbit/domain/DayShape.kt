package com.gurnoor.orbit.domain

import java.time.DayOfWeek
import kotlin.math.max
import kotlin.math.min

/**
 * Shape your day (ORBIT_3_SPEC §5), pure Kotlin. Times are minutes on the logical day's wall
 * clock: 0 = 00:00 of the date, 1440 = 24:00 (later values are after midnight, before 04:00).
 */
data class Span(val start: Int, val end: Int) {
    val minutes: Int get() = end - start
    fun overlaps(o: Span): Boolean = start < o.end && o.start < end
    fun shift(by: Int) = Span(start + by, end + by)
}

/** Something on the day that is not an Orbit task block (a class, an event, an everyday block). */
data class Fixed(val title: String, val span: Span)

object ShapeMath {
    const val STEP = 15
    const val DAY_FROM = 7 * 60
    const val DAY_TO = 24 * 60
    const val MIN_BLOCK = 15
    const val MAX_BLOCK = 8 * 60
    /** §5.5 breathing room: at least 10 minutes, rounded up to the next quarter hour. */
    const val BREATHING = 10

    fun snap(m: Int): Int = Math.floorDiv(m + STEP / 2, STEP) * STEP
    fun roundUp(m: Int, step: Int = STEP): Int = Math.floorDiv(m + step - 1, step) * step

    fun clampLength(m: Int): Int = m.coerceIn(MIN_BLOCK, MAX_BLOCK)

    /** §5.4: all of a day's Quick tasks share one block, their sum rounded up to 15 minutes. */
    fun quickOnesMinutes(minutes: List<Int>): Int = if (minutes.isEmpty()) 0 else max(STEP, roundUp(minutes.sum()))

    /** Merged, sorted, clipped to [window]. */
    fun merge(spans: List<Span>, window: Span? = null): List<Span> {
        val clipped = spans.mapNotNull { s ->
            if (window == null) s.takeIf { it.end > it.start }
            else Span(max(s.start, window.start), min(s.end, window.end)).takeIf { it.end > it.start }
        }.sortedBy { it.start }
        val out = ArrayList<Span>()
        for (s in clipped) {
            val last = out.lastOrNull()
            if (last != null && s.start <= last.end) out[out.lastIndex] = Span(last.start, max(last.end, s.end)) else out += s
        }
        return out
    }

    fun busyMinutes(spans: List<Span>, window: Span): Int = merge(spans, window).sumOf { it.minutes }

    /**
     * "4 h 30 m free · 3 h planned". Free = the visible day ([from] → 24:00) minus classes, events
     * and everyday blocks. Planned = the Orbit blocks inside it. Information only.
     */
    data class Summary(val freeMinutes: Int, val plannedMinutes: Int) {
        val overfull: Boolean get() = plannedMinutes > freeMinutes
    }

    fun summary(fixed: List<Span>, planned: List<Span>, from: Int = DAY_FROM, to: Int = DAY_TO): Summary {
        val w = Span(from, max(from, to))
        return Summary(w.minutes - busyMinutes(fixed, w), busyMinutes(planned, w))
    }

    /** The nearest free start for a block of [length] near [wanted] (§5.2 note after a clash), or null. */
    fun nearestFree(wanted: Int, length: Int, busy: List<Span>, from: Int = DAY_FROM, to: Int = DAY_TO): Int? {
        val merged = merge(busy)
        fun free(s: Int) = s >= from && s + length <= to && merged.none { it.overlaps(Span(s, s + length)) }
        var d = 0
        while (d <= (to - from)) {
            if (free(wanted - d)) return wanted - d
            if (free(wanted + d)) return wanted + d
            d += STEP
        }
        return null
    }
}

// ---------- Everyday blocks (§5.5) ----------

data class EverydayBlock(
    val id: Long,
    val name: String,
    val minutes: Int,
    val windowStart: Int,
    val windowEnd: Int,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val daysMask: Int,
    val enabled: Boolean = true,
) {
    fun on(day: DayOfWeek): Boolean = enabled && (daysMask shr (day.value - 1)) and 1 == 1
}

/** One day's change: dragged to [start], or [skipped] for that day only. */
data class EverydayOverride(val blockId: Long, val start: Int? = null, val skipped: Boolean = false)

object EverydayPlacer {
    const val STEP = 5

    data class Placed(
        val blockId: Long,
        val name: String,
        val span: Span,
        /** Nothing in the window was free: it sits at the window's start beside the clash. */
        val clash: Boolean = false,
        /** A calendar event with the same name inside the window stands in for it. */
        val fromEvent: Boolean = false,
        /** Moved by hand for this day. */
        val moved: Boolean = false,
    )

    /**
     * Puts each of the day's everyday blocks in its window: the earliest spot touching no event,
     * class, task block or earlier everyday block. Never moves tasks. Order = [blocks] order.
     */
    fun place(
        blocks: List<EverydayBlock>,
        day: DayOfWeek,
        events: List<Fixed>,
        tasks: List<Span>,
        overrides: List<EverydayOverride> = emptyList(),
    ): List<Placed> {
        val byId = overrides.associateBy { it.blockId }
        val taken = ArrayList<Span>()
        val out = ArrayList<Placed>()
        for (b in blocks) {
            if (!b.on(day) || b.minutes <= 0) continue
            val o = byId[b.id]
            if (o?.skipped == true) continue
            val window = Span(b.windowStart, max(b.windowStart, b.windowEnd))
            if (o?.start != null) {
                val s = Span(o.start, o.start + b.minutes)
                out += Placed(b.id, b.name, s, moved = true); taken += s
                continue
            }
            val same = events.firstOrNull { it.title.trim().equals(b.name.trim(), ignoreCase = true) && it.span.overlaps(window) }
            if (same != null) {
                out += Placed(b.id, b.name, same.span, fromEvent = true)
                continue
            }
            val busy = events.map { it.span } + tasks + taken
            var start: Int? = null
            var s = window.start
            while (s + b.minutes <= window.end) {
                val cand = Span(s, s + b.minutes)
                if (busy.none { it.overlaps(cand) }) { start = s; break }
                s += STEP
            }
            val span = Span(start ?: window.start, (start ?: window.start) + b.minutes)
            out += Placed(b.id, b.name, span, clash = start == null)
            taken += span
        }
        return out
    }

    /** Suggested ones (§5.5, S4): nothing is on until switched on. Times are minutes of day. */
    val SUGGESTED: List<Pair<EverydayBlock, String>> = listOf(
        EverydayBlock(0, "Getting ready", 30, 7 * 60 + 30, 8 * 60 + 30, 0b1111111, enabled = false) to "sun",
        EverydayBlock(0, "Breakfast", 30, 8 * 60, 9 * 60 + 30, 0b1111111, enabled = false) to "droplet",
        EverydayBlock(0, "Lunch", 45, 12 * 60 + 30, 14 * 60 + 30, 0b1111111, enabled = false) to "spark",
        EverydayBlock(0, "Gym", 45, 18 * 60, 20 * 60 + 30, 0b0010101, enabled = false) to "walk",
        EverydayBlock(0, "Dinner", 45, 19 * 60 + 30, 21 * 60 + 30, 0b1111111, enabled = false) to "moon",
    )
}

// ---------- Shift the rest (§5.7) ----------

object DayShifter {
    const val END_BY = 22 * 60

    data class Block(val id: Long, val span: Span, val done: Boolean = false)

    data class Result(
        /** New spans for the blocks that move (dashed until "Move them"). */
        val moves: Map<Long, Span>,
        /** Didn't fit by 22:00: back to the tray. "These can wait. Nothing is lost." */
        val tray: List<Long>,
        /** The block being worked on right now: stays put. */
        val running: Long?,
    ) {
        val nothing: Boolean get() = moves.isEmpty() && tray.isEmpty()
    }

    /** True when an unfinished Orbit block's end has passed (the quiet "Shift the rest →" link). */
    fun slipped(blocks: List<Block>, now: Int): Boolean = blocks.any { !it.done && it.span.end <= now }

    /**
     * Today's open blocks that haven't finished keep their order and lengths, each placed in the
     * first free gap from now (rounded up to 15 min), ending by [endBy]. Breathing room is used
     * when it fits and given up before a block is.
     */
    fun shift(blocks: List<Block>, fixed: List<Span>, now: Int, endBy: Int = END_BY, breathing: Int = ShapeMath.BREATHING): Result {
        val running = blocks.firstOrNull { !it.done && it.span.start <= now && now < it.span.end }
        val toMove = blocks.filter { !it.done && it.id != running?.id }.sortedBy { it.span.start }
        val busy = ArrayList<Span>(fixed)
        running?.let { busy += it.span }
        blocks.filter { it.done && it.span.end > now }.forEach { busy += it.span }
        var cursor = ShapeMath.roundUp(now)
        val moves = LinkedHashMap<Long, Span>()
        val tray = ArrayList<Long>()
        for (b in toMove) {
            val len = b.span.minutes
            val placed = (if (breathing > 0) firstFit(cursor, len, busy, endBy, breathing) else null) ?: firstFit(cursor, len, busy, endBy, 0)
            if (placed == null) { tray += b.id; continue }
            if (placed != b.span) moves[b.id] = placed
            busy += placed
            cursor = placed.end
        }
        return Result(moves, tray, running?.id)
    }

    private fun firstFit(from: Int, len: Int, busy: List<Span>, endBy: Int, breathing: Int): Span? {
        val padded = busy.map { Span(it.start - breathing, it.end + breathing) }
        var s = ShapeMath.roundUp(from)
        while (s + len <= endBy) {
            val cand = Span(s, s + len)
            val hit = padded.filter { it.overlaps(cand) }
            if (hit.isEmpty()) return cand
            s = ShapeMath.roundUp(hit.maxOf { it.end })
        }
        return null
    }
}

// ---------- How long things take (§5.6) ----------

object DurationLearner {
    const val MIN_SAMPLES = 5

    data class Sample(val kind: TaskSizer.Kind, val plannedMin: Int, val estimatedMin: Int)

    /**
     * Minutes a ticked, placed task took: tick − start, where start is the block's start or the end
     * of whatever came before it that day if later; other events in between and long drift
     * stretches inside the block are taken off. Null when it isn't believable: outside a quarter
     * to three times the plan, or ticked after Look back (late ticks teach nothing).
     * Times in epoch milliseconds.
     */
    fun estimate(
        blockStart: Long,
        tickAt: Long,
        plannedMin: Int,
        previousEnd: Long? = null,
        between: List<LongRange> = emptyList(),
        driftMs: Long = 0,
        lookBackAt: Long? = null,
    ): Int? {
        if (plannedMin <= 0) return null
        if (lookBackAt != null && tickAt >= lookBackAt) return null
        val start = max(blockStart, previousEnd ?: Long.MIN_VALUE)
        if (tickAt <= start) return null
        var ms = tickAt - start
        mergeRanges(between).forEach { r ->
            val s = max(r.first, start); val e = min(r.last, tickAt)
            if (e > s) ms -= (e - s)
        }
        ms -= driftMs.coerceAtLeast(0)
        val minutes = (ms / 60_000L).toInt()
        val lo = plannedMin / 4.0; val hi = plannedMin * 3.0
        return minutes.takeIf { it >= lo && it <= hi }
    }

    /** "Bigger than it looked" counts as a sign this kind runs long: half as long again. */
    fun biggerThanItLooked(plannedMin: Int): Int = ShapeMath.roundUp(plannedMin * 3 / 2)

    /** After [MIN_SAMPLES] believable samples of a kind: their median, rounded to 15 minutes. */
    fun suggestion(kind: TaskSizer.Kind, samples: List<Sample>): Int? {
        val xs = samples.filter { it.kind == kind }.map { it.estimatedMin }.sorted()
        if (xs.size < MIN_SAMPLES) return null
        val median = if (xs.size % 2 == 1) xs[xs.size / 2].toDouble() else (xs[xs.size / 2 - 1] + xs[xs.size / 2]) / 2.0
        return max(ShapeMath.STEP, (Math.round(median / ShapeMath.STEP) * ShapeMath.STEP).toInt())
    }

    private fun mergeRanges(rs: List<LongRange>): List<LongRange> {
        val sorted = rs.filter { it.last > it.first }.sortedBy { it.first }
        val out = ArrayList<LongRange>()
        for (r in sorted) {
            val last = out.lastOrNull()
            if (last != null && r.first <= last.last) out[out.lastIndex] = last.first..max(last.last, r.last) else out += r
        }
        return out
    }
}
