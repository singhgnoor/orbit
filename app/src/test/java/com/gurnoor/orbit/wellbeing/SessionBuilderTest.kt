package com.gurnoor.orbit.wellbeing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class SessionBuilderTest {
    private val zone = ZoneOffset.UTC
    private val base = LocalDateTime.of(2026, 11, 10, 10, 0).toInstant(zone).toEpochMilli()
    private fun t(min: Int, sec: Int = 0) = base + min * 60_000L + sec * 1000L
    private val home = "com.example.launcher"
    private val A = "com.example.reader"
    private val B = "com.example.feed"
    private fun res(ts: Long, pkg: String, cls: String = "$pkg.Main") = RawEvent(ts, EventType.ACTIVITY_RESUMED, pkg, cls)
    private fun pau(ts: Long, pkg: String, cls: String = "$pkg.Main") = RawEvent(ts, EventType.ACTIVITY_PAUSED, pkg, cls)
    private fun ev(ts: Long, type: Int) = RawEvent(ts, type, "android")
    private fun build(vararg e: RawEvent, now: Long? = null) = SessionBuilder.sessions(e.toList(), setOf(home), now)

    @Test fun appSwitchEndsOneAndStartsTheOther() {
        val s = build(res(t(0), A), pau(t(5), A), res(t(5), B), pau(t(9), B))
        assertEquals(listOf(Session(A, t(0), t(5)), Session(B, t(5), t(9))), s)
    }

    @Test fun homeScreenIsNotAnApp() {
        val s = build(res(t(0), home), pau(t(1), home), res(t(1), A), pau(t(2), A))
        assertEquals(listOf(Session(A, t(1), t(2))), s)
    }

    @Test fun gapOf59sJoinsTheStretchAnd61sDoesNot() {
        val join = SessionBuilder.stretches(build(res(t(0), A), pau(t(10), A), res(t(10, 59), A), pau(t(15), A)))
        assertEquals(1, join.size)
        assertEquals(t(15) - t(10, 59) + t(10) - t(0), join[0].activeMs)
        val split = SessionBuilder.stretches(build(res(t(0), A), pau(t(10), A), res(t(11, 1), A), pau(t(15), A)))
        assertEquals(2, split.size)
    }

    @Test fun glanceAtAnotherAppKeepsTheStretch() {
        val s = build(res(t(0), A), pau(t(7), A), res(t(7), B), pau(t(7, 30), B), res(t(7, 30), A), pau(t(15), A))
        val a = SessionBuilder.stretches(s).filter { it.pkg == A }
        assertEquals(1, a.size)
        assertEquals(t(15) - t(0) - 30_000, a[0].activeMs) // the 30 s away isn't counted
    }

    @Test fun screenOffEndsEverything() {
        val s = build(res(t(0), A), ev(t(4), EventType.SCREEN_NON_INTERACTIVE), pau(t(9), A))
        assertEquals(listOf(Session(A, t(0), t(4))), s)
    }

    @Test fun lockEndsEverything() {
        val s = build(res(t(0), A), ev(t(3), EventType.KEYGUARD_SHOWN))
        assertEquals(listOf(Session(A, t(0), t(3))), s)
    }

    @Test fun splitScreenCountsOnceInTotal() {
        val s = build(res(t(0), A), res(t(2), B), pau(t(6), B), pau(t(10), A))
        assertEquals(2, s.size)
        val d = SessionBuilder.day(t(-60), t(600), s, SessionBuilder.stretches(s), emptyList(), { AppKind.NEUTRAL })
        assertEquals(t(10) - t(0), d.screenMs)
        assertEquals(t(10) - t(0), d.apps.first { it.pkg == A }.ms)
        assertEquals(t(6) - t(2), d.apps.first { it.pkg == B }.ms)
    }

    @Test fun missingPauseIsClosedByScreenOff() {
        // A's pause never arrives; another app comes and goes; the screen turns off at 20.
        val s = build(res(t(0), A), res(t(5), B), pau(t(8), B), ev(t(20), EventType.SCREEN_NON_INTERACTIVE))
        assertEquals(Session(A, t(0), t(20)), s.first { it.pkg == A })
    }

    @Test fun missingPauseInsideTheSameAppIsReplaced() {
        val s = build(res(t(0), A, "a.One"), res(t(3), A, "a.Two"), pau(t(6), A, "a.Two"))
        assertEquals(listOf(Session(A, t(0), t(6))), s)
    }

    @Test fun rebootEndsWhatWasOpenAtTheLastEventSeen() {
        val s = build(res(t(0), A), RawEvent(t(5), 7, A), ev(t(30), EventType.DEVICE_STARTUP), res(t(31), B), pau(t(33), B))
        assertEquals(Session(A, t(0), t(5)), s.first { it.pkg == A })
        assertEquals(Session(B, t(31), t(33)), s.first { it.pkg == B })
    }

    @Test fun shutdownEndsEverything() {
        val s = build(res(t(0), A), ev(t(2), EventType.DEVICE_SHUTDOWN), ev(t(10), EventType.DEVICE_STARTUP))
        assertEquals(listOf(Session(A, t(0), t(2))), s)
    }

    @Test fun openSessionRunsToNow() {
        val s = build(res(t(0), A), now = t(12))
        assertEquals(listOf(Session(A, t(0), t(12), open = true)), s)
        val cur = SessionBuilder.currentStretch(listOf(res(t(0), A)), setOf(home), t(12))!!
        assertEquals(t(12) - t(0), cur.activeMs)
        assertNull(SessionBuilder.currentStretch(listOf(res(t(0), A), pau(t(3), A)), setOf(home), t(12)))
    }

    @Test fun crossingTheDayBoundarySplitsTheTime() {
        val z = ZoneOffset.UTC
        val (d1s, d1e) = DayCutter.bounds(LocalDate.of(2026, 11, 10), 240, emptyList(), z)
        val start = d1e - 20 * 60_000L
        val s = listOf(Session(A, start, d1e + 10 * 60_000L))
        val st = SessionBuilder.stretches(s)
        val day1 = SessionBuilder.day(d1s, d1e, s, st, emptyList(), { AppKind.NEUTRAL })
        val (d2s, d2e) = DayCutter.bounds(LocalDate.of(2026, 11, 11), 240, emptyList(), z)
        val day2 = SessionBuilder.day(d2s, d2e, s, st, emptyList(), { AppKind.NEUTRAL })
        assertEquals(20 * 60_000L, day1.screenMs)
        assertEquals(10 * 60_000L, day2.screenMs)
        assertEquals(1, day1.apps.single().opens)
        assertEquals(0, day2.apps.single().opens) // the stretch began on day 1
    }

    @Test fun timeZoneChangeMovesTheBoundary() {
        val ist = ZoneId.of("Asia/Kolkata"); val utc = ZoneOffset.UTC
        // Travelled at 12:00 UTC on 10 Nov: from IST to UTC.
        val change = LocalDateTime.of(2026, 11, 10, 12, 0).toInstant(utc).toEpochMilli()
        val zones = listOf(0L to ist, change to utc)
        val (s10, e10) = DayCutter.bounds(LocalDate.of(2026, 11, 10), 240, zones, ist)
        assertEquals(LocalDateTime.of(2026, 11, 10, 4, 0).atZone(ist).toInstant().toEpochMilli(), s10)
        assertEquals(LocalDateTime.of(2026, 11, 11, 4, 0).toInstant(utc).toEpochMilli(), e10)
        assertEquals(LocalDate.of(2026, 11, 10), DayCutter.dateOf(e10 - 1, 240, zones, ist))
        assertEquals(LocalDate.of(2026, 11, 11), DayCutter.dateOf(e10, 240, zones, ist))
    }

    @Test fun dayMeasures() {
        val unlocks = listOf(t(0), t(30), t(90))
        val s = build(res(t(0), A), pau(t(10), A), res(t(30), B), pau(t(55), B), res(t(90), B), pau(t(95), B))
        val st = SessionBuilder.stretches(s)
        val kinds = mapOf(B to AppKind.DRIFT, A to AppKind.HELPS)
        val d = SessionBuilder.day(t(-60), t(600), s, st, unlocks, { kinds[it] ?: AppKind.NEUTRAL },
            chattingStretchStarts = setOf(t(90)), bedtime = t(50))
        assertEquals(3, d.unlocks)
        assertEquals(25 * 60_000L, d.longestStretchMs); assertEquals(B, d.longestStretchPkg)
        assertEquals(25 * 60_000L, d.driftMs) // the 5-minute "Chatting" stretch isn't drift
        assertEquals(10 * 60_000L, d.helpsMs)
        assertEquals(t(0), d.firstUse); assertEquals(t(95), d.lastUse)
        assertEquals(10 * 60_000L, d.afterBedMs) // 50→55 and 90→95
        assertEquals(2, d.apps.first { it.pkg == B }.opens)
    }

    @Test fun unionMsHandlesOverlapAndGaps() {
        assertEquals(15L, SessionBuilder.unionMs(listOf(0L to 10L, 5L to 12L, 20L to 23L)))
        assertTrue(SessionBuilder.unionMs(emptyList()) == 0L)
    }

    // ---------- Fast paths must equal the plain ones ----------

    /** Twenty invented days of five apps, with glances, short breaks and screen-offs. */
    private fun history(): List<RawEvent> {
        val r = java.util.Random(11)
        val apps = listOf(A, B, "com.example.mail", "com.example.maps", home)
        var ts = t(0)
        return buildList {
            repeat(4_000) {
                val app = apps[r.nextInt(apps.size)]
                add(res(ts, app))
                ts += 5_000L + r.nextInt(400_000)
                if (r.nextInt(9) == 0) add(ev(ts, EventType.SCREEN_NON_INTERACTIVE)) else add(pau(ts, app))
                ts += r.nextInt(130_000)
            }
        }
    }

    @Test fun stretchIndexFindsWhatAScanFinds() {
        val s = SessionBuilder.sessions(history(), setOf(home))
        val stretches = SessionBuilder.stretches(s)
        val index = SessionBuilder.StretchIndex(stretches)
        for (x in s) assertEquals(stretches.firstOrNull { it.pkg == x.pkg && x.start >= it.start && x.start <= it.end }, index.of(x))
        assertNull(index.of(Session("com.example.none", t(0), t(1))))
    }

    @Test fun aDayFromItsOwnPartEqualsADayFromEverything() {
        val s = SessionBuilder.sessions(history(), setOf(home))
        val stretches = SessionBuilder.stretches(s)
        val chatting = stretches.filter { it.pkg == B }.take(40).map { it.start }.toSet()
        val kinds: (String) -> AppKind = { if (it == B) AppKind.DRIFT else if (it == A) AppKind.HELPS else AppKind.NEUTRAL }
        val longest = maxOf(s.maxOf { it.ms }, stretches.maxOf { it.end - it.start })
        val day = 86_400_000L
        for (d in -1L..20L) {
            val ds = t(0) + d * day; val de = ds + day
            val unlocks = s.map { it.start }
            val all = SessionBuilder.day(ds, de, s, stretches, unlocks, kinds, chatting, ds + day / 2)
            val part = SessionBuilder.day(
                ds, de, SessionBuilder.between(s, ds - longest, de) { it.start }, SessionBuilder.between(stretches, ds - longest, de) { it.start },
                SessionBuilder.between(unlocks, ds, de) { it }, kinds, chatting, ds + day / 2,
            )
            assertEquals("day $d", all, part)
        }
    }

    @Test fun relabelEqualsARebuildWithTheNewLabels() {
        val s = SessionBuilder.sessions(history(), setOf(home))
        val stretches = SessionBuilder.stretches(s)
        val index = SessionBuilder.StretchIndex(stretches)
        val ids = s.map { it.pkg }.distinct().withIndex().associate { it.value to it.index.toLong() }
        val names = ids.entries.associate { it.value to it.key }
        val chatting = stretches.filter { it.pkg == B }.take(40).map { it.start }.toSet()
        val day = 86_400_000L
        val new: (String) -> AppKind = { if (it == B || it == A) AppKind.DRIFT else AppKind.HELPS }
        val rebuilt = (0L..20L).associateWith { d -> SessionBuilder.day(t(0) + d * day, t(0) + (d + 1) * day, s, stretches, emptyList(), new, chatting) }
        val appMs = rebuilt.flatMap { (d, r) -> r.apps.map { SessionBuilder.AppMs(d, ids[it.pkg]!!, it.ms) } }
        val pieces = s.filter { index.of(it)!!.start in chatting }.flatMap { x ->
            (0L..20L).mapNotNull { d ->
                (minOf(x.end, t(0) + (d + 1) * day) - maxOf(x.start, t(0) + d * day)).takeIf { it > 0 }?.let { SessionBuilder.ChattingPiece(d, ids[x.pkg]!!, it) }
            }
        }
        val got = SessionBuilder.relabel(appMs, pieces) { new(names[it]!!) }
        for ((d, r) in rebuilt) if (r.apps.isNotEmpty()) assertEquals("day $d", SessionBuilder.KindTotals(r.driftMs, r.helpsMs), got[d])
    }

    @Test fun betweenIsHalfOpen() {
        val l = listOf(1L, 3L, 3L, 5L, 9L)
        assertEquals(listOf(3L, 3L, 5L), SessionBuilder.between(l, 3, 9) { it })
        assertEquals(emptyList<Long>(), SessionBuilder.between(l, 6, 9) { it })
        assertEquals(l, SessionBuilder.between(l, Long.MIN_VALUE, Long.MAX_VALUE) { it })
    }
}
