package com.gurnoor.orbit.wellbeing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageCollectorTest {
    /** Android's buffer: events older than [keepFrom] are gone. */
    private class FakeSource(var events: List<RawEvent>, var keepFrom: Long = Long.MIN_VALUE, var access: Boolean = true) : UsageCollector.Source {
        var lastFrom = 0L
        override fun read(from: Long, to: Long): List<RawEvent>? {
            lastFrom = from
            return if (!access) null else events.filter { it.ts in from..to && it.ts >= keepFrom }
        }
    }

    private class FakeStore : UsageCollector.Store {
        val rows = linkedSetOf<RawEvent>() // the unique key: (ts, type, pkg, cls)
        val coverage = mutableListOf<Pair<Long, Long>>()
        override fun lastEventTs() = rows.maxOfOrNull { it.ts }
        override fun insert(events: List<RawEvent>) = events.count { rows.add(it) }
        override fun addCoverage(from: Long, to: Long) { coverage += from to to; val m = mergeIntervals(coverage); coverage.clear(); coverage += m }
    }

    private val min = 60_000L
    private fun e(minute: Long, type: Int = EventType.ACTIVITY_RESUMED, pkg: String = "com.example.reader") = RawEvent(minute * min, type, pkg, "$pkg.Main")

    @Test fun firstRunTakesEverythingAndroidStillHas() {
        val src = FakeSource(listOf(e(10), e(20), e(30)))
        val store = FakeStore()
        val r = UsageCollector(src, store).collect(100 * min)
        assertEquals(3, r.inserted)
        assertEquals(10 * min, r.coveredFrom)
        assertNull(r.gap)
        assertEquals(listOf(10 * min to 100 * min), store.coverage)
    }

    @Test fun overlappingReadsAddNoDuplicates() {
        val src = FakeSource(listOf(e(10), e(95), e(96, EventType.ACTIVITY_PAUSED)))
        val store = FakeStore()
        val c = UsageCollector(src, store)
        c.collect(100 * min)
        assertEquals(3, store.rows.size)
        src.events = src.events + e(101) + e(102)
        val r = c.collect(110 * min)
        assertEquals(96 * min - UsageCollector.OVERLAP_MS, src.lastFrom) // re-reads 10 minutes back
        assertEquals(2, r.inserted)
        assertEquals(5, store.rows.size)
        // A third identical read inserts nothing.
        assertEquals(0, c.collect(111 * min).inserted)
        assertEquals(listOf(10 * min to 111 * min), store.coverage)
    }

    @Test fun lateWrittenEventsInsideTheOverlapArePickedUp() {
        val src = FakeSource(listOf(e(10), e(50)))
        val store = FakeStore(); val c = UsageCollector(src, store)
        c.collect(60 * min)
        src.events = src.events + e(45, EventType.ACTIVITY_PAUSED) // Android wrote it late
        assertEquals(1, c.collect(70 * min).inserted)
    }

    @Test fun aGapIsRecordedWhenAndroidAlreadyDroppedEvents() {
        val src = FakeSource(listOf(e(10), e(20)))
        val store = FakeStore(); val c = UsageCollector(src, store)
        c.collect(30 * min)
        // Days later: Android kept only from minute 5000.
        src.events = src.events + e(5000) + e(5100)
        src.keepFrom = 5000 * min
        val r = c.collect(5200 * min)
        assertNotNull(r.gap)
        assertEquals(20 * min to 5000 * min, r.gap)
        assertEquals(listOf(10 * min to 30 * min, 5000 * min to 5200 * min), store.coverage)
    }

    @Test fun futureStampedEventsAreDroppedThenKeptOnceTheyArePast() {
        val src = FakeSource(listOf(e(10), e(200)))
        val store = FakeStore(); val c = UsageCollector(src, store)
        val r = c.collect(100 * min)
        assertEquals(1, r.inserted); assertEquals(1, r.droppedFuture)
        assertTrue(store.rows.none { it.ts > 100 * min })
        assertEquals(1, c.collect(300 * min).inserted)
    }

    @Test fun noAccessChangesNothing() {
        val src = FakeSource(listOf(e(10)), access = false)
        val store = FakeStore()
        val r = UsageCollector(src, store).collect(100 * min)
        assertTrue(r.noAccess); assertTrue(store.rows.isEmpty()); assertTrue(store.coverage.isEmpty())
    }

    @Test fun mergeIntervalsJoinsTouching() {
        assertEquals(listOf(0L to 20L, 30L to 40L), mergeIntervals(listOf(10L to 20L, 0L to 10L, 30L to 40L)))
    }
}
