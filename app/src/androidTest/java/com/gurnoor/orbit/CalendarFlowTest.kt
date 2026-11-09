package com.gurnoor.orbit

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DumpItemEntity
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * CALENDAR_SPEC §9 flows on Orbit dev's own container, always on the FAKE calendar (the real
 * Google calendar is never touched). Settings are restored afterwards; created rows are removed.
 * Run with `am instrument` against com.gurnoor.orbit.dev.test.
 */
@RunWith(AndroidJUnit4::class)
class CalendarFlowTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as OrbitApp
    private val c: AppContainer get() = app.container
    private lateinit var saved: Settings
    private val createdDumps = mutableListOf<Long>()
    private val createdTasks = mutableListOf<Long>()
    private val createdLedger = mutableListOf<Long>()

    @Before fun setUp() = runBlocking {
        saved = c.settings.current()
        c.settings.update { it.copy(useFakeCalendar = true, calendarFeatureExplained = true) }
    }

    @After fun tearDown() = runBlocking {
        createdLedger.forEach { c.calendarService.remove(it) }
        createdDumps.forEach { id -> c.db.dump().byId(id)?.let { c.db.dump().delete(it) } }
        createdTasks.forEach { id -> c.db.tasks().byId(id)?.let { c.db.tasks().delete(it) } }
        c.settings.update { saved }
    }

    private suspend fun dump(text: String): DumpItemEntity {
        val id = c.dump.capture(text, DumpTag.NONE)!!
        createdDumps += id
        return c.db.dump().byId(id)!!
    }

    @Test fun notNowNeverOffersAgain() = runBlocking {
        val item = dump("quiz tomorrow at 10 (flow test)")
        assertNotNull(c.dumpCalendar.parse(item))
        assertTrue(c.dumpCalendar.canOffer(c.db.dump().byId(item.id)!!))
        c.dumpCalendar.dismiss(item.id)
        assertFalse(c.dumpCalendar.canOffer(c.db.dump().byId(item.id)!!))
    }

    @Test fun addShowsSolidOnTheDayAndUndoRemovesIt() = runBlocking {
        val item = dump("flow test block tomorrow at 9pm")
        val parsed = c.dumpCalendar.parse(item)!!
        val edit = c.dumpCalendar.initialEdit(parsed)
        val ledgerId = c.dumpCalendar.add(item, edit)!!
        val day = c.calendarService.dayOnce(edit.date)!!
        val ev = day.timed.single { it.ledger?.id == ledgerId }
        assertEquals(LocalTime.of(21, 0), ev.start.toLocalTime())
        assertEquals("dump:${item.id}", ev.ledger?.sourceRef)

        c.dumpCalendar.undoAdd(item.id, ledgerId)
        assertTrue(c.calendarService.dayOnce(edit.date)!!.timed.none { it.ledger?.id == ledgerId })
        assertNull(c.db.dump().byId(item.id)!!.calendarEventId)
    }

    @Test fun doubleTapAddMakesOneEvent() = runBlocking {
        val item = dump("flow test double tap tomorrow at 8pm")
        val edit = c.dumpCalendar.initialEdit(c.dumpCalendar.parse(item)!!)
        val ids = listOf(async { c.dumpCalendar.add(item, edit) }, async { c.dumpCalendar.add(item, edit) }).awaitAll()
        val day = c.calendarService.dayOnce(edit.date)!!
        assertEquals(1, day.timed.count { it.ledger?.sourceRef == "dump:${item.id}" })
        ids.filterNotNull().distinct().forEach { createdLedger += it }
    }

    @Test fun movedInGoogleIsFollowedAndDeletedIsCleanedUp() = runBlocking {
        val taskId = c.db.tasks().insert(TaskEntity(title = "Flow test task", createdAt = LocalDateTime.now()))
        createdTasks += taskId
        val date = c.clock.tomorrow()
        val start = c.clock.dayClock().at(date, LocalTime.of(11, 0)).atZone(c.clock.zone()).toInstant()
        val row = c.calendarService.add(
            EventDraft("1 · Flow test task", start, start.plusSeconds(3600), colour = CalColour.SAGE),
            OrbitEventKind.BLOCK, EventSource.BIG3, "task:$taskId",
        )!!
        c.db.tasks().byId(taskId)!!.let { c.db.tasks().update(it.copy(calendarEventId = row.calendarEventId, scheduledStart = row.start, scheduledEnd = row.end)) }

        // Someone moves it to 15:00 in Google.
        val moved = start.plusSeconds(4 * 3600)
        c.fakeCalendar.move(row.calendarEventId, moved, moved.plusSeconds(3600))
        c.calendarService.reconcile()
        assertEquals(moved, c.db.tasks().byId(taskId)!!.scheduledStart)

        // Someone deletes it in Google: the ledger row goes quietly and nothing is recreated.
        c.fakeCalendar.delete(null, row.calendarEventId)
        c.calendarService.reconcile()
        assertNull(c.db.calendar().event(row.id))
        assertNull(c.db.tasks().byId(taskId)!!.calendarEventId)
        assertTrue(c.calendarService.dayOnce(date)!!.timed.none { it.event.eventId == row.calendarEventId })
    }

    @Test fun noOrbitCalendarMeansReadButNoWrites() = runBlocking {
        c.settings.update { it.copy(useFakeCalendar = false, orbitCalendarId = -424242L) }
        assertNull(c.calendarService.orbitCalendar())
        val item = dump("flow test no calendar tomorrow at 7pm")
        c.dumpCalendar.parse(item)
        assertFalse(c.dumpCalendar.canOffer(c.db.dump().byId(item.id)!!))
        // Reading still works whenever the permission is there.
        if (c.calendarService.provider.canRead()) assertNotNull(c.calendarService.dayOnce(LocalDate.now()))
        assertNull(c.calendarService.add(EventDraft("x", Instant.now(), Instant.now().plusSeconds(60), colour = null), OrbitEventKind.BLOCK, EventSource.DUMP, null))
    }
}
