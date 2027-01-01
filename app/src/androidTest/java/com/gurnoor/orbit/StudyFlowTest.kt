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
import com.gurnoor.orbit.data.DayOffEntity
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.data.StudyCourse
import com.gurnoor.orbit.data.StudyPlanEntity
import com.gurnoor.orbit.data.StudySlotEntity
import com.gurnoor.orbit.data.daysMask
import com.gurnoor.orbit.domain.DayOffKind
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * COURSES_SPEC on Orbit dev's own container, against a LOCAL calendar made for the test and deleted
 * afterwards. No account is touched. Courses, days off and weekly sessions Orbit dev held before are removed.
 */
@RunWith(AndroidJUnit4::class)
class StudyFlowTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val c: AppContainer get() = (ctx.applicationContext as OrbitApp).container
    private val account = "orbit-study-test"
    private var calId = 0L
    private lateinit var saved: Settings
    private val dao get() = c.db.study()
    private val cal get() = c.db.calendar()
    private val zone get() = c.clock.zone()
    private val now get() = c.clock.now()
    private val today: LocalDate get() = now.toLocalDate()
    private val monday get() = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    private val six = LocalTime.of(18, 0)

    private fun adapter(u: Uri) = u.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, account).appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
    private fun removeCalendar() { ctx.contentResolver.delete(adapter(Calendars.CONTENT_URI), "${Calendars.ACCOUNT_NAME} = ?", arrayOf(account)) }

    @Before fun setUp() = runBlocking {
        assumeTrue("needs calendar permission", c.calendarService.provider.canWrite())
        removeCalendar()
        calId = ContentUris.parseId(ctx.contentResolver.insert(adapter(Calendars.CONTENT_URI), ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, account); put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, "Study test"); put(Calendars.CALENDAR_DISPLAY_NAME, "Study test"); put(Calendars.CALENDAR_COLOR, -13388167)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, account); put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1)
        })!!)
        saved = c.settings.current()
        dao.clearSlots(); dao.clearPlans(); cal.clearDaysOff()
        // Sample sessions are busy time too, and would count as clashes.
        c.db.week().clearSessions()
        c.settings.update { it.copy(useFakeCalendar = false, orbitCalendarId = calId, visibleCalendarIds = setOf(calId), pendingRemovals = emptySet(), colourMap = emptyMap()) }
    }

    @After fun tearDown() = runBlocking {
        if (calId == 0L) return@runBlocking
        (cal.eventsBySource(EventSource.STUDY) + cal.eventsBySource(EventSource.DAY_OFF)).forEach { cal.deleteEvent(it.id) }
        dao.clearSlots(); dao.clearPlans(); cal.clearDaysOff()
        removeCalendar()
        c.settings.update { saved }
    }

    private fun sessions(): List<String> = c.calendarService.provider.instances(
        today.minusWeeks(20).atStartOfDay(zone).toInstant(), today.plusWeeks(40).atStartOfDay(zone).toInstant(), setOf(calId),
    ).map { it.begin.atZone(zone).toLocalDateTime().toString() }.sorted()
    private suspend fun settle() = withTimeout(15_000) { c.settings.settings.first { it.pendingRemovals.isEmpty() }; Unit }
    private suspend fun course(): StudyCourse = c.study.courses.first().single()
    private fun ids(): List<Long> = buildList {
        ctx.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID), "${Events.CALENDAR_ID} = $calId AND ${Events.DELETED} = 0", null, Events._ID)!!.use { while (it.moveToNext()) add(it.getLong(0)) }
    }
    private fun new(hours: Int = 6, days: Set<Int> = setOf(1, 3), first: LocalDate = monday) =
        StudyPlanEntity(0, "Machine Learning", "https://www.coursera.org/learn/machine-learning", hours * 60, now, first, daysMask(days), six, 60, reminderMin = 10)

    /** A course on every day at 00:00 for [back] days, as if it had been added then; today's session has begun. */
    private suspend fun running(back: Long, hours: Int): StudyPlanEntity {
        val start = today.minusDays(back)
        val p = new(hours, (1..7).toSet(), start).copy(countedAt = start.minusDays(1).atTime(12, 0), start = LocalTime.MIDNIGHT)
        val id = dao.insertPlan(p)
        (1..7).forEach { dao.insertSlot(StudySlotEntity(planId = id, dayOfWeek = it)) }
        assertTrue(c.study.addMissing())
        return p.copy(id = id)
    }

    /** As a calendar app writes it: the start together with the rule, so every week moves. */
    private fun moveInGoogle(id: Long, to: java.time.Instant) {
        val uri = ContentUris.withAppendedId(Events.CONTENT_URI, id)
        val v = ctx.contentResolver.query(uri, arrayOf(Events.RRULE, Events.DURATION, Events.EVENT_TIMEZONE), null, null, null)!!.use {
            it.moveToFirst()
            ContentValues().apply { put(Events.DTSTART, to.toEpochMilli()); put(Events.RRULE, it.getString(0)); put(Events.DURATION, it.getString(1)); put(Events.EVENT_TIMEZONE, it.getString(2)) }
        }
        ctx.contentResolver.update(uri, v, null, null)
    }

    @Test fun sixHoursOnTwoDaysAndUndo() = runBlocking {
        val r = c.study.save(new())
        assertTrue(r.onCalendar)
        val want = (0L..2).flatMap { listOf(monday.plusWeeks(it), monday.plusWeeks(it).plusDays(2)) }.map { it.atTime(six).toString() }
        assertEquals(want, sessions())
        assertEquals(2, ids().size)
        assertEquals(0, course().pending)
        assertTrue(ids().all { c.calendarService.provider.reminders(it) == listOf(10) })
        ctx.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, ids()[0]), arrayOf(Events.DESCRIPTION), null, null, null)!!
            .use { it.moveToFirst(); assertTrue(it.getString(0).endsWith("coursera.org/learn/machine-learning")) }
        c.study.undo(r.undo); settle()
        assertTrue(sessions().isEmpty() && c.study.courses.first().isEmpty())
    }

    @Test fun anEditBeforeItBeginsKeepsTheEvents() = runBlocking {
        c.study.save(new()); val before = sessions(); val ids = ids()
        val r = c.study.save(course().plan.copy(start = LocalTime.of(20, 0), daysMask = daysMask(setOf(2, 3))))
        assertEquals(ids, ids())
        assertEquals(6, sessions().size); assertTrue(sessions().all { it.endsWith("T20:00") })
        c.study.undo(r.undo); settle()
        assertEquals(before, sessions()); assertEquals(ids, ids())
        // Name only: nothing is laid out again.
        c.study.save(course().plan.copy(name = "ML", minutesLeft = course().minutesLeft))
        assertEquals(before, sessions())
    }

    @Test fun fewerHoursThanDaysThenMore() = runBlocking {
        c.study.save(new(hours = 1))
        assertEquals(listOf(monday.atTime(six).toString()), sessions())
        assertEquals(0, course().pending)
        c.study.save(course().plan.copy(minutesLeft = 240)); settle()
        assertEquals(4, sessions().size)
    }

    @Test fun aDayOffMovesTheFinishAndUndoBringsItBack() = runBlocking {
        c.study.save(new()); val before = sessions()
        val r = c.daysOff.save(DayOffEntity(0, monday.plusWeeks(1), monday.plusWeeks(1).plusDays(5), DayOffKind.HOLIDAY), false)
        val after = sessions()
        assertEquals("same number of sessions", 6, after.size)
        assertTrue(after.none { it.take(10) in monday.plusWeeks(1).toString()..monday.plusWeeks(1).plusDays(5).toString() })
        assertEquals(monday.plusWeeks(3).plusDays(2).atTime(six).toString(), after.last())
        assertEquals(0, course().pending)
        c.daysOff.undo(r.undo)
        assertEquals(before, sessions())
    }

    @Test fun midwayThePastStaysAndHoursAreCounted() = runBlocking {
        val p = running(back = 9, hours = 20)
        val before = sessions()
        assertEquals(20, before.size)
        assertEquals("ten went by, today's included", 10 * 60, course().minutesLeft)
        val r = c.study.save(p.copy(minutesLeft = 5 * 60, start = LocalTime.of(23, 30), sessionMin = 30)); settle()
        val after = sessions()
        assertEquals(before.take(10), after.take(10))
        assertTrue(after.drop(10).all { it.endsWith("T23:30") }); assertEquals(10, after.drop(10).size)
        assertEquals(300, course().minutesLeft); assertEquals(0, course().pending)
        // Days off never touch what happened.
        c.daysOff.save(DayOffEntity(0, today.plusDays(1), today.plusDays(2), DayOffKind.HOLIDAY), false)
        assertEquals(before.take(10), sessions().take(10)); assertEquals(20, sessions().size)
        c.daysOff.remove(cal.daysOffOnce().single().id)
        assertEquals(after, sessions())
        c.study.undo(r.undo); settle()
        assertEquals(before, sessions())
        val gone = c.study.remove(p.id)!!; settle()
        assertEquals(before.take(10), sessions()); assertTrue(c.study.courses.first().isEmpty())
        c.study.undo(gone.undo); settle()
        assertEquals(before, sessions())
    }

    /** A course that ended weeks ago, picked up again: the weeks in between stay empty. */
    @Test fun pickingAFinishedCourseUpAgainInventsNothing() = runBlocking {
        val p = running(back = 21, hours = 5)
        val before = sessions()
        assertEquals(5, before.size); assertEquals(0, course().minutesLeft)
        c.study.save(p.copy(minutesLeft = 180, firstDay = p.firstDay)); settle()
        assertEquals(before, sessions().take(5)); assertEquals(8, sessions().size)
        assertTrue(sessions()[5] > now.toString())
    }

    @Test fun aTimeMovedInGoogleSurvivesTwoDaysOff() = runBlocking {
        c.study.save(new())
        val ev = ids()[0]
        val t = c.calendarService.provider.eventTimes(ev)!!.begin.plusSeconds(3600)
        moveInGoogle(ev, t)
        for (w in 1L..2) c.daysOff.save(DayOffEntity(0, monday.plusWeeks(w), monday.plusWeeks(w), DayOffKind.HOLIDAY), false)
        assertEquals(t, c.calendarService.provider.eventTimes(ev)!!.begin)
        assertEquals(6, sessions().size)
        assertTrue(sessions().none { it.startsWith(monday.plusWeeks(1).toString()) || it.startsWith(monday.plusWeeks(2).toString()) })
    }

    @Test fun deletedInGoogleComesBackOnlyOnATap() = runBlocking {
        c.study.save(new()); val before = sessions()
        ctx.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, ids()[0]), null, null)
        c.calendarService.reconcile()
        assertEquals(1, course().pending)
        c.daysOff.save(DayOffEntity(0, monday.plusWeeks(9), monday.plusWeeks(9), DayOffKind.HOLIDAY), false)
        assertEquals(3, sessions().size)
        assertTrue(c.study.addMissing()); assertEquals(before, sessions()); assertEquals(0, course().pending)
    }

    @Test fun clashesSeeTheCalendarButNotTheCourseItself() = runBlocking {
        c.study.save(new())
        val at = monday.atTime(18, 30).atZone(zone).toInstant()
        val row = c.calendarService.add(EventDraft("Call home", at, at.plusSeconds(1800), colour = null), OrbitEventKind.BLOCK, EventSource.DUMP, "dump:study-test")!!
        assertEquals(listOf(monday.atTime(18, 30)), c.study.busy(course().plan.id, monday.plusWeeks(3)).map { it.start })
        cal.deleteEvent(row.id)
    }
}
