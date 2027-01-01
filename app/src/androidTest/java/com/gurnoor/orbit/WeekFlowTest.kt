package com.gurnoor.orbit

import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.data.WeekRepository
import com.gurnoor.orbit.data.WeekState
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.PartOfDay
import com.gurnoor.orbit.domain.RhythmSession
import com.gurnoor.orbit.domain.Span
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * ORBIT_4_SPEC on Orbit dev's own container, against a LOCAL calendar made for the test and deleted
 * afterwards. No account is touched. Only the test's own rhythm and next week's rows are written.
 */
@RunWith(AndroidJUnit4::class)
class WeekFlowTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val c: AppContainer get() = (ctx.applicationContext as OrbitApp).container
    private val account = "orbit-week-test"
    private var calId = 0L
    private var gym = 0L
    private lateinit var saved: Settings
    private val dao get() = c.db.week()
    private val cal get() = c.db.calendar()
    private val monday: LocalDate get() = c.clock.today().with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    private val plan get() = listOf(RhythmSession(gym, monday, Span(1080, 1140)), RhythmSession(gym, monday.plusDays(2), Span(1080, 1140)))

    private fun adapter(u: Uri) = u.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, account).appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
    private fun removeCalendar() { ctx.contentResolver.delete(adapter(Calendars.CONTENT_URI), "${Calendars.ACCOUNT_NAME} = ?", arrayOf(account)) }

    @Before fun setUp() = runBlocking {
        assumeTrue("needs calendar permission", c.calendarService.provider.canWrite())
        removeCalendar()
        calId = ContentUris.parseId(ctx.contentResolver.insert(adapter(Calendars.CONTENT_URI), ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, account); put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, "Week test"); put(Calendars.CALENDAR_DISPLAY_NAME, "Week test"); put(Calendars.CALENDAR_COLOR, -13388167)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, account); put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1)
        })!!)
        saved = c.settings.current()
        c.settings.update { it.copy(useFakeCalendar = false, orbitCalendarId = calId, visibleCalendarIds = setOf(calId), pendingRemovals = emptySet(), colourMap = emptyMap()) }
        gym = c.db.habits().insert(HabitEntity(name = "Week test gym", timesPerWeek = 2, sessionMin = 60, windowStart = PartOfDay.EVENING.from, windowEnd = PartOfDay.EVENING.to))
    }

    @After fun tearDown() = runBlocking {
        if (calId == 0L) return@runBlocking
        dao.sessionsOnce(LocalDate.of(2000, 1, 1), LocalDate.of(9999, 1, 1)).filter { it.habitId == gym }.forEach { dao.deleteSession(it) }
        dao.deletePlan(monday); dao.deleteRhythms(monday)
        cal.eventsBySource(EventSource.RHYTHM).filter { it.calendarId == calId }.forEach { cal.deleteEvent(it.id) }
        c.db.habits().byId(gym)?.let { c.db.habits().update(it.copy(archived = true, name = "Week test (done)")) }
        removeCalendar()
        c.settings.update { saved }
    }

    private suspend fun rows() = dao.sessionsOnce(monday, monday.plusDays(6)).filter { it.habitId == gym }
    private suspend fun event(id: Long) = cal.eventByRef(WeekRepository.REF + id)
    private fun provider(): List<Triple<Long, Long, String>> = ctx.contentResolver.query(
        Events.CONTENT_URI, arrayOf(Events._ID, Events.DTSTART, Events.TITLE), "${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0", arrayOf("$calId"), Events.DTSTART,
    )!!.use { q -> buildList { while (q.moveToNext()) add(Triple(q.getLong(0), q.getLong(1), q.getString(2))) } }
    private suspend fun state(until: (WeekState) -> Boolean) = withTimeout(20_000) { c.week.week(monday).first(until) }

    @Test fun settingTheWeekWritesOneEventEachAndOneUndoTakesThemBack() = runBlocking {
        val r = c.week.set(monday, plan)
        assertTrue(r.onCalendar)
        assertEquals(2, rows().size)
        assertEquals(2, provider().size)
        assertNotNull(dao.planOnce(monday)?.setAt)
        assertEquals(2, dao.rhythmsOnce(monday).first { it.habitId == gym }.times)
        // The same tap again changes nothing.
        c.week.set(monday, plan)
        assertEquals(2, provider().size)
        // On screen each shows once, as a session and not as its calendar copy.
        val s = state { it.week.sessions.count { x -> x.rhythmId == gym } == 2 }
        assertEquals(1, s.days.first().events.count { it.event.title == "Week test gym" })
        assertEquals(0, s.onlyInOrbit)

        c.week.undo(r.undo)
        withTimeout(20_000) { while (provider().isNotEmpty()) kotlinx.coroutines.delay(100) }
        assertEquals(emptyList<Any>(), rows())
        assertNull(dao.planOnce(monday))
    }

    @Test fun movingKeepsTheEventAndUndoPutsItBack() = runBlocking {
        c.week.set(monday, plan)
        val first = rows().first()
        val event = event(first.id)!!
        assertNull("That day already has one", c.week.move(first.id, monday.plusDays(2), 1080))
        val r = c.week.move(first.id, monday.plusDays(4), 1140)!!
        assertEquals(event.calendarEventId, event(first.id)!!.calendarEventId)
        assertEquals(2, provider().size)
        c.week.undo(r.undo)
        assertEquals(first, dao.session(first.id))
        assertEquals(event.start, event(first.id)!!.start)
    }

    @Test fun aChangeInGoogleIsFollowed() = runBlocking {
        c.week.set(monday, plan)
        val (a, b) = rows()
        val ea = event(a.id)!!
        ctx.contentResolver.update(
            ContentUris.withAppendedId(Events.CONTENT_URI, ea.calendarEventId),
            ContentValues().apply { put(Events.DTSTART, ea.start.plusSeconds(86_400 + 3_600).toEpochMilli()); put(Events.DTEND, ea.end.plusSeconds(86_400 + 3_600).toEpochMilli()) }, null, null,
        )
        ctx.contentResolver.delete(ContentUris.withAppendedId(adapter(Events.CONTENT_URI), event(b.id)!!.calendarEventId), null, null)
        c.calendarService.reconcile()
        assertEquals(monday.plusDays(1) to 1140, dao.session(a.id)!!.let { it.date to it.start })
        assertNull(dao.session(b.id))
    }

    @Test fun aLostCalendarNeverEmptiesTheWeek() = runBlocking {
        c.week.set(monday, plan)
        removeCalendar()
        c.calendarService.reconcile()
        assertEquals(2, rows().size)
    }

    @Test fun puttingARhythmAwayTakesItsSessionsAlongAndUndoBringsThemBack() = runBlocking {
        c.week.set(monday, plan)
        val before = rows()
        val r = c.week.putAway(c.db.habits().byId(gym)!!)
        assertEquals(emptyList<Any>(), rows())
        withTimeout(20_000) { while (provider().isNotEmpty()) kotlinx.coroutines.delay(100) }
        c.week.undo(r.undo)
        assertEquals(before, rows())
        assertFalse(c.db.habits().byId(gym)!!.archived)
        assertEquals(2, provider().size)
    }

    @Test fun withoutACalendarItAllStaysInOrbit() = runBlocking {
        c.settings.update { it.copy(orbitCalendarId = -1L) }
        assertTrue(c.week.set(monday, plan).onCalendar)
        assertEquals(2, rows().size)
        assertEquals(0, provider().size)
        assertTrue(c.calendarService.dayInOrbitOnce(monday).timed.any { it.session?.habitId == gym })
        c.settings.update { it.copy(orbitCalendarId = calId) }
        withTimeout(20_000) { c.calendarService.state.first { it.canWrite } }
        assertTrue(c.week.addMissing(monday))
        assertEquals(2, provider().size)
    }
}
