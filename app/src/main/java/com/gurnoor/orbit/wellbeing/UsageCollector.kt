package com.gurnoor.orbit.wellbeing

/**
 * Copies Android's short-lived usage events into Orbit's own store (ORBIT_3_SPEC §8.2,
 * docs/notes/n-usage-collection.md). Pure: the Android reader and the Room store come in
 * through the two interfaces, so overlap, gaps and future-stamped events are unit tested.
 */
class UsageCollector(private val source: Source, private val store: Store) {

    interface Source {
        /** Events in [from, to], or null when usage access is off. */
        fun read(from: Long, to: Long): List<RawEvent>?
    }

    interface Store {
        fun lastEventTs(): Long?
        /** Inserts with IGNORE on (ts, type, app, class); returns how many were new. */
        fun insert(events: List<RawEvent>): Int
        /** Records that events are complete for [from, to]; touching intervals merge. */
        fun addCoverage(from: Long, to: Long)
    }

    data class Result(val inserted: Int, val gap: Pair<Long, Long>?, val coveredFrom: Long?, val droppedFuture: Int, val noAccess: Boolean = false)

    fun collect(now: Long): Result {
        val cursor = store.lastEventTs()
        val from = if (cursor == null) now - FIRST_RUN_LOOKBACK_MS else cursor - OVERLAP_MS
        // A day past now, then drop anything stamped after now (a wrong clock files events ahead).
        val events = source.read(from, now + FUTURE_MS) ?: return Result(0, null, null, 0, noAccess = true)
        val (past, future) = events.partition { it.ts <= now }
        val inserted = if (past.isEmpty()) 0 else store.insert(past)
        val oldest = past.minOfOrNull { it.ts }

        var gap: Pair<Long, Long>? = null
        val coveredFrom: Long? = when {
            cursor == null -> oldest
            // Nothing at or before the cursor came back: Android already dropped what followed it.
            past.none { it.ts <= cursor } -> {
                gap = cursor to (oldest ?: now)
                oldest
            }
            else -> cursor
        }
        if (coveredFrom != null && now > coveredFrom) store.addCoverage(coveredFrom, now)
        return Result(inserted, gap, coveredFrom, future.size)
    }

    companion object {
        const val OVERLAP_MS = 10 * 60_000L
        const val FUTURE_MS = 24 * 60 * 60_000L
        /** The first run asks for everything; Android answers with what it still has (a few days). */
        const val FIRST_RUN_LOOKBACK_MS = 30L * 24 * 60 * 60_000L
    }
}

/** Merges touching or overlapping [from, to] intervals (coverage bookkeeping). */
fun mergeIntervals(list: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
    val out = mutableListOf<Pair<Long, Long>>()
    for ((s, e) in list.sortedBy { it.first }) {
        val last = out.lastOrNull()
        if (last != null && s <= last.second) out[out.size - 1] = last.first to maxOf(last.second, e) else out += s to e
    }
    return out
}
