package com.gurnoor.orbit.wellbeing

/**
 * Pure Kotlin: raw usage events → foreground sessions → stretches → per-day measures
 * (ORBIT_3_SPEC §8.3, docs/notes/n-usage-collection.md). No Android types, no logging.
 */

/** One event exactly as Android reported it. [cls] is null when Android gave no class. */
data class RawEvent(val ts: Long, val type: Int, val pkg: String, val cls: String? = null)

/** android.app.usage.UsageEvents.Event constants, copied so this file stays pure. */
object EventType {
    const val ACTIVITY_RESUMED = 1
    const val ACTIVITY_PAUSED = 2
    const val SCREEN_INTERACTIVE = 15
    const val SCREEN_NON_INTERACTIVE = 16
    const val KEYGUARD_SHOWN = 17
    const val KEYGUARD_HIDDEN = 18
    const val ACTIVITY_STOPPED = 23
    const val DEVICE_SHUTDOWN = 26
    const val DEVICE_STARTUP = 27
}

/** An app in front from [start] to [end] (epoch ms). [open] = still in front at "now". */
data class Session(val pkg: String, val start: Long, val end: Long, val open: Boolean = false) {
    val ms: Long get() = end - start
}

/** Sessions of one app joined across short breaks; [activeMs] doesn't count the time away. */
data class Stretch(val pkg: String, val start: Long, val end: Long, val activeMs: Long, val open: Boolean, val sessionCount: Int)

enum class AppKind { HELPS, NEUTRAL, DRIFT }

data class AppDay(val pkg: String, val ms: Long, val opens: Int)

data class DaySummary(
    val screenMs: Long,
    val apps: List<AppDay>,
    val unlocks: Int,
    val longestStretchMs: Long,
    val longestStretchPkg: String?,
    val driftMs: Long,
    val helpsMs: Long,
    val firstUse: Long?,
    val lastUse: Long?,
    val afterBedMs: Long,
)

object SessionBuilder {
    const val JOIN_GAP_MS = 60_000L

    /** System pieces that are never "apps", whatever the phone. Home screens and Orbit are added by the caller. */
    val ALWAYS_EXCLUDED = setOf("com.android.systemui", "android")

    /**
     * Builds sessions from events sorted by time. [excluded] packages never form sessions.
     * Sessions still open at the end close at [now] (marked open) when given, else are dropped.
     */
    fun sessions(events: List<RawEvent>, excluded: Set<String>, now: Long? = null): List<Session> {
        val out = mutableListOf<Session>()
        // pkg → (start, resumed classes)
        val front = LinkedHashMap<String, Pair<Long, MutableSet<String>>>()
        var lastTs = Long.MIN_VALUE

        fun endAll(at: Long) {
            for ((pkg, st) in front) if (at > st.first) out += Session(pkg, st.first, at)
            front.clear()
        }

        for (e in events.sortedWith(compareBy<RawEvent> { it.ts }.thenBy { order(it.type) })) {
            when (e.type) {
                EventType.ACTIVITY_RESUMED -> if (e.pkg !in excluded && e.pkg !in ALWAYS_EXCLUDED) {
                    val cls = e.cls ?: ""
                    val st = front[e.pkg]
                    if (st == null) {
                        front[e.pkg] = e.ts to mutableSetOf(cls)
                    } else {
                        // Another activity of the same app came up: any earlier one whose pause
                        // never arrived is over. The session itself continues.
                        st.second.clear(); st.second += cls
                    }
                }
                EventType.ACTIVITY_PAUSED, EventType.ACTIVITY_STOPPED -> {
                    val st = front[e.pkg] ?: continue
                    if (e.cls == null) st.second.clear() else st.second.remove(e.cls)
                    if (st.second.isEmpty()) {
                        if (e.ts > st.first) out += Session(e.pkg, st.first, e.ts)
                        front.remove(e.pkg)
                    }
                }
                EventType.SCREEN_NON_INTERACTIVE, EventType.KEYGUARD_SHOWN, EventType.DEVICE_SHUTDOWN -> endAll(e.ts)
                // After a reboot nothing from before is still in front; end it at the last thing we saw.
                EventType.DEVICE_STARTUP -> if (lastTs != Long.MIN_VALUE) endAll(lastTs) else front.clear()
            }
            lastTs = maxOf(lastTs, e.ts)
        }
        if (now != null) for ((pkg, st) in front) if (now > st.first) out += Session(pkg, st.first, now, open = true)
        return out.sortedBy { it.start }
    }

    /** Within the same timestamp, endings come before beginnings so a handover doesn't overlap. */
    private fun order(type: Int) = when (type) {
        EventType.DEVICE_SHUTDOWN, EventType.SCREEN_NON_INTERACTIVE, EventType.KEYGUARD_SHOWN -> 0
        EventType.ACTIVITY_PAUSED, EventType.ACTIVITY_STOPPED -> 1
        EventType.DEVICE_STARTUP -> 2
        else -> 3
    }

    /** Same-app sessions separated by at most [gapMs] form one stretch. */
    fun stretches(sessions: List<Session>, gapMs: Long = JOIN_GAP_MS): List<Stretch> {
        val out = mutableListOf<Stretch>()
        for ((pkg, list) in sessions.groupBy { it.pkg }) {
            var cur: Stretch? = null
            for (s in list.sortedBy { it.start }) {
                val c = cur
                cur = if (c != null && s.start - c.end <= gapMs) {
                    c.copy(end = maxOf(c.end, s.end), activeMs = c.activeMs + s.ms, open = s.open, sessionCount = c.sessionCount + 1)
                } else {
                    if (c != null) out += c
                    Stretch(pkg, s.start, s.end, s.ms, s.open, 1)
                }
            }
            cur?.let { out += it }
        }
        return out.sortedBy { it.start }
    }

    /** Total length of the union of intervals, so overlapping (split-screen) time counts once. */
    fun unionMs(intervals: List<Pair<Long, Long>>): Long {
        var total = 0L
        var curS = Long.MIN_VALUE; var curE = Long.MIN_VALUE
        for ((s, e) in intervals.filter { it.second > it.first }.sortedBy { it.first }) {
            if (s > curE) { if (curE > curS) total += curE - curS; curS = s; curE = e } else if (e > curE) curE = e
        }
        if (curE > curS) total += curE - curS
        return total
    }

    private fun clip(s: Long, e: Long, from: Long, to: Long): Pair<Long, Long>? {
        val a = maxOf(s, from); val b = minOf(e, to)
        return if (b > a) a to b else null
    }

    /**
     * Measures for one day [dayStart, dayEnd) (the caller cuts days at 04:00 in the right zone).
     * [unlockTimes] are KEYGUARD_HIDDEN timestamps. [chattingStretchStarts]: stretches the user
     * answered "Chatting" for, which don't count as drift. [bedtime]: confirmed bed (or 00:00).
     */
    fun day(
        dayStart: Long, dayEnd: Long,
        sessions: List<Session>, stretches: List<Stretch>, unlockTimes: List<Long>,
        kindOf: (String) -> AppKind,
        chattingStretchStarts: Set<Long> = emptySet(),
        bedtime: Long? = null,
    ): DaySummary {
        val clipped = sessions.mapNotNull { s -> clip(s.start, s.end, dayStart, dayEnd)?.let { s to it } }
        val perApp = clipped.groupBy { it.first.pkg }.mapValues { (_, v) -> v.sumOf { it.second.second - it.second.first } }
        val startedHere = stretches.filter { it.start in dayStart until dayEnd }
        val opens = startedHere.groupingBy { it.pkg }.eachCount()
        val apps = perApp.map { (pkg, ms) -> AppDay(pkg, ms, opens[pkg] ?: 0) }.sortedByDescending { it.ms }
        val longest = startedHere.maxByOrNull { it.activeMs }
        // A session belongs to the stretch that contains its start.
        val chatting = stretches.filter { it.start in chattingStretchStarts }
        fun inChatting(s: Session) = chatting.any { it.pkg == s.pkg && s.start >= it.start && s.start <= it.end }
        val drift = clipped.filter { kindOf(it.first.pkg) == AppKind.DRIFT && !inChatting(it.first) }.sumOf { it.second.second - it.second.first }
        val helps = clipped.filter { kindOf(it.first.pkg) == AppKind.HELPS }.sumOf { it.second.second - it.second.first }
        val afterBed = bedtime?.let { b -> unionMs(clipped.mapNotNull { clip(it.second.first, it.second.second, b, dayEnd) }) } ?: 0L
        return DaySummary(
            screenMs = unionMs(clipped.map { it.second }),
            apps = apps,
            unlocks = unlockTimes.count { it in dayStart until dayEnd },
            longestStretchMs = longest?.activeMs ?: 0L,
            longestStretchPkg = longest?.pkg,
            driftMs = drift,
            helpsMs = helps,
            firstUse = clipped.minOfOrNull { it.second.first },
            lastUse = clipped.maxOfOrNull { it.second.second },
            afterBedMs = afterBed,
        )
    }

    /** The part of [sorted] (ascending by [key]) with [from] <= key < [to], found by binary search. */
    fun <T> between(sorted: List<T>, from: Long, to: Long, key: (T) -> Long): List<T> {
        fun firstAtLeast(x: Long): Int {
            var lo = 0; var hi = sorted.size
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (key(sorted[mid]) < x) lo = mid + 1 else hi = mid }
            return lo
        }
        val a = firstAtLeast(from)
        return sorted.subList(a, maxOf(a, firstAtLeast(to)))
    }

    /** Finds the stretch a session belongs to without scanning them all (a year holds tens of thousands). */
    class StretchIndex(stretches: List<Stretch>) {
        private val byPkg = stretches.groupBy { it.pkg }.mapValues { (_, l) -> l.sortedBy { it.start } }

        fun of(s: Session): Stretch? {
            val list = byPkg[s.pkg] ?: return null
            // The last one starting at or before the session; stretches of one app never overlap.
            val upTo = between(list, Long.MIN_VALUE, s.start + 1) { it.start }
            return upTo.lastOrNull()?.takeIf { s.start <= it.end }
        }
    }

    /** One stored session of a check-in answered "Chatting", for [relabel]. */
    data class ChattingPiece(val day: Long, val appId: Long, val ms: Long)
    data class AppMs(val day: Long, val appId: Long, val ms: Long)
    data class KindTotals(val driftMs: Long, val helpsMs: Long)

    /**
     * New drift / helps totals per day after a label change, from the stored per-app minutes. The raw
     * events don't change when a label does, so nothing needs rebuilding.
     */
    fun relabel(appMs: List<AppMs>, chatting: List<ChattingPiece>, kindOf: (Long) -> AppKind): Map<Long, KindTotals> {
        val chat = chatting.groupBy { it.day }
        return appMs.groupBy { it.day }.mapValues { (day, rows) ->
            val drift = rows.filter { kindOf(it.appId) == AppKind.DRIFT }.sumOf { it.ms } -
                chat[day].orEmpty().filter { kindOf(it.appId) == AppKind.DRIFT }.sumOf { it.ms }
            KindTotals(drift.coerceAtLeast(0), rows.filter { kindOf(it.appId) == AppKind.HELPS }.sumOf { it.ms })
        }
    }

    /** The stretch of [pkg] that is open at [now], if that app is in front right now. */
    fun currentStretch(events: List<RawEvent>, excluded: Set<String>, now: Long): Stretch? =
        stretches(sessions(events, excluded, now)).filter { it.open }.maxByOrNull { it.start }
}

/** Cuts days at the day boundary in whichever time zone applied then (usage_offsets). */
object DayCutter {
    /**
     * [zones] = (from-epoch-ms, zone) changes in time order; before the first, [fallback] applies.
     * Returns [start, end) of [date]'s day, each edge in the zone in effect at that edge.
     */
    fun bounds(date: java.time.LocalDate, dayStartMinutes: Int, zones: List<Pair<Long, java.time.ZoneId>>, fallback: java.time.ZoneId): Pair<Long, Long> {
        fun edge(d: java.time.LocalDate): Long {
            val local = d.atStartOfDay().plusMinutes(dayStartMinutes.toLong())
            var z = fallback
            // Two passes: guess with the zone in effect at the first guess, then settle.
            repeat(2) {
                val t = local.atZone(z).toInstant().toEpochMilli()
                z = zoneAt(t, zones, fallback)
            }
            return local.atZone(z).toInstant().toEpochMilli()
        }
        return edge(date) to edge(date.plusDays(1))
    }

    fun zoneAt(ms: Long, zones: List<Pair<Long, java.time.ZoneId>>, fallback: java.time.ZoneId): java.time.ZoneId =
        zones.lastOrNull { it.first <= ms }?.second ?: zones.firstOrNull()?.second ?: fallback

    fun dateOf(ms: Long, dayStartMinutes: Int, zones: List<Pair<Long, java.time.ZoneId>>, fallback: java.time.ZoneId): java.time.LocalDate =
        java.time.Instant.ofEpochMilli(ms).atZone(zoneAt(ms, zones, fallback)).minusMinutes(dayStartMinutes.toLong()).toLocalDate()
}
