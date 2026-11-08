package com.gurnoor.orbit.domain

/**
 * Side-by-side lanes for overlapping timeline items (CALENDAR_SPEC §9 row 9): at most two lanes;
 * anything beyond folds into a "+n" chip on the second lane. Works on *visual* spans, so tiny
 * events stretched to the minimum height still never overlap on screen.
 */
object TimelineLayout {

    /** [start]/[end] in minutes on the timeline axis. */
    data class Span(val start: Float, val end: Float)

    data class Placement(
        val lane: Int,
        /** 1 = full width, 2 = half width. */
        val lanes: Int,
        val hidden: Boolean,
        /** Items folded into this one's "+n" chip. */
        val more: Int = 0,
    )

    const val MAX_LANES = 2

    /** [minMinutes] = the minimum visual length (min height expressed in minutes). Order of [spans] is kept. */
    fun place(spans: List<Span>, minMinutes: Float): List<Placement> {
        if (spans.isEmpty()) return emptyList()
        val visual = spans.map { Span(it.start, maxOf(it.end, it.start + minMinutes)) }
        val order = visual.indices.sortedWith(compareBy({ visual[it].start }, { -(visual[it].end - visual[it].start) }))
        val out = arrayOfNulls<Placement>(spans.size)

        var i = 0
        while (i < order.size) {
            // A cluster: items chained together by overlap.
            val cluster = mutableListOf(order[i])
            var clusterEnd = visual[order[i]].end
            var j = i + 1
            while (j < order.size && visual[order[j]].start < clusterEnd) {
                cluster += order[j]
                clusterEnd = maxOf(clusterEnd, visual[order[j]].end)
                j++
            }
            if (cluster.size == 1) {
                out[cluster[0]] = Placement(0, 1, false)
            } else {
                val laneEnds = FloatArray(MAX_LANES) { Float.NEGATIVE_INFINITY }
                val laneLast = IntArray(MAX_LANES) { -1 }
                val more = IntArray(spans.size)
                val assigned = mutableListOf<Pair<Int, Int>>() // index → lane (−1 = hidden)
                for (idx in cluster) {
                    val s = visual[idx]
                    val lane = (0 until MAX_LANES).firstOrNull { laneEnds[it] <= s.start }
                    if (lane != null) {
                        laneEnds[lane] = s.end; laneLast[lane] = idx
                        assigned += idx to lane
                    } else {
                        // Fold into whichever visible item in lane 2 covers it (or the last one there).
                        val host = laneLast[MAX_LANES - 1].takeIf { it >= 0 } ?: laneLast[0]
                        more[host]++
                        assigned += idx to -1
                    }
                }
                val lanes = if (assigned.any { it.second == 1 }) 2 else 1
                for ((idx, lane) in assigned) {
                    out[idx] = if (lane < 0) Placement(0, lanes, true) else Placement(lane, lanes, false, more[idx])
                }
            }
            i = j
        }
        return out.map { it!! }
    }
}
