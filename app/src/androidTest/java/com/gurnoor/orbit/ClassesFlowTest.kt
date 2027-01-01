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
import com.gurnoor.orbit.data.ClassResult
import com.gurnoor.orbit.data.CourseEntity
import com.gurnoor.orbit.data.CourseSlotEntity
import com.gurnoor.orbit.data.DayOffEntity
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.domain.DayOffKind
import com.gurnoor.orbit.data.SemesterEntity
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.domain.ClassTime
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * CLASSES_SPEC §5 on Orbit dev's own container, against a LOCAL calendar in the real calendar
 * provider that is made for the test and deleted afterwards. No account is touched. Everything
 * the timetable held before is removed, so run it only where Orbit dev has sample data.
 */
@RunWith(AndroidJUnit4::class)
class ClassesFlowTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val c: AppContainer get() = (ctx.applicationContext as OrbitApp).container
    private val account = "orbit-classes-test"
    private var calId = 0L
    private lateinit var saved: Settings
    private val dao get() = c.db.calendar()
    private val zone get() = c.clock.zone()
    private val today: LocalDate get() = c.clock.now().toLocalDate()
    private val monday get() = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    private val mwf = ClassTime(setOf(1, 3, 5), 600, 60, "L3")
    private val algorithms = CourseEntity(semesterId = 0, code = "", name = "Algorithms")

    private fun adapter(u: Uri) = u.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, account).appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()

    @Before fun setUp() = runBlocking {
        assumeTrue("needs calendar permission", c.calendarService.provider.canWrite())
        removeCalendar()
        val uri = ctx.contentResolver.insert(adapter(Calendars.CONTENT_URI), ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, account); put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, "Classes test"); put(Calendars.CALENDAR_DISPLAY_NAME, "Classes test"); put(Calendars.CALENDAR_COLOR, -13388167)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, account); put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1)
        })!!
        calId = ContentUris.parseId(uri)
        saved = c.settings.current()
        dao.clearSlots(); dao.clearCourses(); dao.clearSemesters(); dao.clearDaysOff()
        c.settings.update { it.copy(useFakeCalendar = false, orbitCalendarId = calId, classReminderMinutes = null, pendingRemovals = emptySet(), colourMap = emptyMap()) }
        term(monday, monday.plusWeeks(4).minusDays(1))
    }

    @After fun tearDown() = runBlocking {
        if (calId == 0L) return@runBlocking
        (dao.eventsBySource(EventSource.TIMETABLE) + dao.eventsBySource(EventSource.DAY_OFF)).forEach { dao.deleteEvent(it.id) }
        dao.clearSlots(); dao.clearCourses(); dao.clearSemesters(); dao.clearDaysOff()
        removeCalendar()
        c.settings.update { saved }
    }

    private fun removeCalendar() {
        ctx.contentResolver.delete(adapter(Calendars.CONTENT_URI), "${Calendars.ACCOUNT_NAME} = ?", arrayOf(account))
    }

    private suspend fun term(start: LocalDate, end: LocalDate) { dao.clearSemesters(); dao.insertSemester(SemesterEntity(startDate = start, endDate = end)) }

    /** Every class in the calendar app, as "date time", over a year around now. */
    private fun classes(): List<String> = c.calendarService.provider.instances(
        today.minusWeeks(20).atStartOfDay(zone).toInstant(), today.plusWeeks(30).atStartOfDay(zone).toInstant(), setOf(calId),
    ).map { it.begin.atZone(zone).toLocalDateTime().toString() }.sorted()

    /** Removals run in the background, two at a time. */
    private suspend fun settle() = withTimeout(15_000) { c.settings.settings.first { it.pendingRemovals.isEmpty() }; Unit }
    private suspend fun id() = dao.coursesOnce(dao.latestSemesterOnce()!!.id).last().id
    private suspend fun add(vararg t: ClassTime = arrayOf(mwf)): ClassResult = c.timetable.save(algorithms, t.toList())
    private fun rows(): List<Pair<Long, String?>> = buildList {
        ctx.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID, Events.EVENT_LOCATION), "${Events.CALENDAR_ID} = $calId AND ${Events.DELETED} = 0", null, Events._ID)!!
            .use { while (it.moveToNext()) add(it.getLong(0) to it.getString(1)) }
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

    @Test fun threeTimesAWeekForFourWeeksAndUndo() = runBlocking {
        val r = add()
        assertTrue(r.onCalendar)
        assertEquals(12, classes().size)
        assertEquals(monday.atTime(10, 0).toString(), classes().first())
        assertEquals(listOf("L3", "L3", "L3"), rows().map { it.second })
        val tt = c.timetable.current.first()
        assertEquals(3, tt.written); assertEquals(0, tt.pending)
        c.timetable.undo(r.undo); settle()
        assertEquals(emptyList<String>(), classes())
        assertTrue(c.timetable.current.first().subjects.isEmpty())
        // Adding it straight away again makes new events that stay.
        add(); settle()
        assertEquals(12, classes().size)
    }

    @Test fun anEditUpdatesTheSameEventsAndUndoPutsThemBack() = runBlocking {
        add(); val before = classes(); val ids = rows().map { it.first }
        val r = c.timetable.save(c.timetable.subject(id())!!.course, listOf(mwf.copy(startMin = 11 * 60)))
        assertEquals(ids, rows().map { it.first })
        assertTrue(classes().all { it.endsWith("T11:00") })
        c.timetable.undo(r.undo); settle()
        assertEquals(before, classes()); assertEquals(ids, rows().map { it.first })
    }

    @Test fun droppingADayAndUndo() = runBlocking {
        add(); val before = classes()
        val r = c.timetable.save(c.timetable.subject(id())!!.course, listOf(mwf.copy(days = setOf(1, 3)))); settle()
        assertEquals(8, classes().size)
        c.timetable.undo(r.undo); settle()
        assertEquals(before, classes())
    }

    @Test fun removingAndUndoingBeforeTheRemovalFinishesLosesNothing() = runBlocking {
        add(); val before = classes()
        val r = c.timetable.drop(id(), wholeTerm = true)!!
        c.timetable.undo(r.undo); settle()
        assertEquals(before, classes())
        assertEquals(3, c.timetable.current.first().written)
    }

    @Test fun midTermThePastStaysAndTheNewTimeTakesOver() = runBlocking {
        val start = monday.minusWeeks(5)
        term(start, start.plusWeeks(10).minusDays(1))
        // A class that has been running for weeks, as if it had been added back then.
        val sem = dao.latestSemesterOnce()!!
        val course = dao.insertCourse(algorithms.copy(semesterId = sem.id))
        listOf(1, 3, 5).forEach { dao.insertSlot(CourseSlotEntity(courseId = course, dayOfWeek = it, start = LocalTime.of(10, 0), durationMin = 60)) }
        assertTrue(c.timetable.addMissing())
        val before = classes()
        assertEquals(30, before.size)
        val now = c.clock.now()
        val r = c.timetable.save(c.timetable.subject(course)!!.course, listOf(mwf.copy(startMin = 11 * 60))); settle()
        assertEquals(listOf(11 * 60), c.timetable.subject(course)!!.times.map { it.startMin })
        val after = classes()
        assertEquals(before.filter { it < now.toString() }, after.filter { it < now.toString() })
        assertTrue(after.filter { it > now.toString() }.all { it.endsWith("T11:00") })
        assertEquals("one class per day, no gaps", before.map { it.take(10) }, after.map { it.take(10) })
        c.timetable.undo(r.undo); settle()
        assertEquals(before, classes())
        // Dropped from today: the weeks that happened stay.
        val d = c.timetable.drop(course, wholeTerm = false)!!; settle()
        assertEquals(before.filter { it < now.toString() }, classes())
        assertTrue(c.timetable.current.first().subjects.isEmpty())
        c.timetable.undo(d.undo); settle()
        assertEquals(before, classes())
    }

    @Test fun termDatesMoveEveryClassAndUndo() = runBlocking {
        add(); val before = classes()
        val r = c.timetable.setTerm(monday, monday.plusWeeks(2).minusDays(1))
        assertEquals(6, classes().size)
        c.timetable.undo(r.undo); settle()
        assertEquals(before, classes())
    }

    @Test fun savingOneClassLeavesOneMovedInGoogleAlone() = runBlocking {
        add()
        val moved = rows()[1].first
        val t = c.calendarService.provider.eventTimes(moved)!!.begin.plusSeconds(3 * 3600)
        moveInGoogle(moved, t)
        c.timetable.save(CourseEntity(semesterId = 0, code = "", name = "Probability"), listOf(ClassTime(setOf(2), 540, 50)))
        val course = dao.coursesOnce(dao.latestSemesterOnce()!!.id).first()
        c.timetable.save(c.timetable.subject(course.id)!!.course, listOf(mwf.copy(days = setOf(1, 3)), mwf.copy(days = setOf(5), startMin = 900)))
        assertEquals(t, c.calendarService.provider.eventTimes(moved)!!.begin)
    }

    @Test fun deletedInGoogleIsNotRecreatedOnItsOwn() = runBlocking {
        add()
        ctx.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, rows()[0].first), null, null)
        c.calendarService.reconcile()
        val tt = c.timetable.current.first()
        assertEquals(1, tt.pending); assertEquals(2, tt.written)
        c.timetable.setReminder(10)
        assertEquals(8, classes().size)
        assertTrue(rows().all { c.calendarService.provider.reminders(it.first) == listOf(10) })
        assertTrue(c.timetable.addMissing())
        assertEquals(12, classes().size)
    }

    @Test fun withoutACalendarItWaitsInOrbit() = runBlocking {
        c.settings.update { it.copy(orbitCalendarId = -424242L) }
        assertFalse(add().onCalendar)
        assertEquals(3, c.timetable.current.first().pending)
        c.settings.update { it.copy(orbitCalendarId = calId) }
        assertTrue(c.timetable.addMissing())
        assertEquals(12, classes().size)
    }

    @Test fun removeAllTakesOnlyThisTermsClasses() = runBlocking {
        add(); c.timetable.save(CourseEntity(semesterId = 0, code = "", name = "Probability"), listOf(ClassTime(setOf(2, 4), 540, 90)))
        val other = monday.atTime(20, 0).atZone(zone).toInstant()
        val row = c.calendarService.add(EventDraft("Call home", other, other.plusSeconds(1800), colour = null), OrbitEventKind.BLOCK, EventSource.DUMP, "dump:classes-test")!!
        c.timetable.removeAll(); settle()
        assertEquals(listOf(monday.atTime(20, 0).toString()), classes())
        dao.deleteEvent(row.id)
    }

    @Test fun twoSavesAtOnceStayTwoClassesNotDoubled() = runBlocking {
        add(); val course = c.timetable.subject(id())!!.course
        listOf(async { c.timetable.save(course, listOf(mwf.copy(startMin = 660))) }, async { c.timetable.save(course, listOf(mwf.copy(startMin = 660))) }).awaitAll()
        assertEquals(12, classes().size)
        assertNull(classes().firstOrNull { !it.endsWith("T11:00") })
    }

    // ---------- days off (CLASSES_SPEC §8) ----------

    private fun off(from: LocalDate, to: LocalDate = from, line: Boolean = false, id: Long = 0) =
        DayOffEntity(id, from, to, if (line) DayOffKind.MIDSEM else DayOffKind.HOLIDAY, onCalendar = line)
    private fun List<String>.without(from: LocalDate, to: LocalDate = from) = filter { it.take(10) < from.toString() || it.take(10) > to.toString() }

    @Test fun midsemsClearTheWeekKeepTheEventsAndUndo() = runBlocking {
        add(); val before = classes(); val ids = rows().map { it.first }
        val mon = monday.plusWeeks(1)
        val r = c.daysOff.save(off(mon, mon.plusDays(5), line = true), false)
        assertTrue(r.onCalendar)
        val after = classes()
        assertEquals(before.without(mon, mon.plusDays(5)), after.filter { "T10:00" in it })
        assertEquals(1, after.size - 9)
        assertEquals("the same weekly events", ids, rows().map { it.first }.filter { it in ids })
        assertEquals(0, c.timetable.current.first().pending)
        assertTrue(c.daysOff.undo(r.undo)); settle()
        assertEquals(before, classes()); assertEquals(ids, rows().map { it.first })
        assertEquals(0, c.timetable.current.first().pending)
    }

    @Test fun aHolidayIsChangedThenRemoved() = runBlocking {
        add(); val before = classes()
        c.daysOff.save(off(monday), false)
        assertEquals("the very first class can be off", before.without(monday), classes())
        val saved = dao.daysOffOnce().single()
        val moved = c.daysOff.save(saved.copy(fromDate = monday.plusDays(2), toDate = monday.plusDays(4)), false)
        assertEquals(before.without(monday.plusDays(2), monday.plusDays(4)), classes())
        c.daysOff.undo(moved.undo)
        assertEquals(before.without(monday), classes())
        c.daysOff.remove(saved.id)
        assertEquals(before, classes())
        assertTrue(dao.daysOffOnce().isEmpty())
    }

    @Test fun aClassAddedOrEditedLaterSkipsTheDayToo() = runBlocking {
        c.daysOff.save(off(monday.plusWeeks(1)), false)
        add()
        assertEquals(11, classes().size)
        c.timetable.save(c.timetable.subject(id())!!.course, listOf(mwf.copy(startMin = 11 * 60)))
        assertEquals(11, classes().size)
        assertTrue(classes().all { it.endsWith("T11:00") } && classes().none { it.startsWith(monday.plusWeeks(1).toString()) })
    }

    @Test fun whenEveryWeekIsOffTheClassGoesAndComesBack() = runBlocking {
        add(); val before = classes()
        c.daysOff.save(off(monday, monday.plusWeeks(5)), false); settle()
        assertEquals(emptyList<String>(), classes())
        assertEquals(0, c.timetable.current.first().pending)
        c.daysOff.remove(dao.daysOffOnce().single().id)
        assertEquals(before, classes())
    }

    @Test fun aClassMovedInGoogleKeepsItsTimeAndStillGetsTheDayOff() = runBlocking {
        add()
        val ev = rows()[0].first
        val t = c.calendarService.provider.eventTimes(ev)!!.begin.plusSeconds(3 * 3600)
        moveInGoogle(ev, t)
        val before = classes()
        val r = c.daysOff.save(off(monday.plusWeeks(1)), false)
        assertEquals(before.without(monday.plusWeeks(1)), classes())
        assertEquals(t, c.calendarService.provider.eventTimes(ev)!!.begin)
        c.daysOff.undo(r.undo)
        assertEquals(before, classes())
    }

    /** One that has begun: taking it away brings back classes from today, not the ones already missed. */
    @Test fun removingOneThatHasBegunLeavesThePast() = runBlocking {
        val start = monday.minusWeeks(3)
        term(start, start.plusWeeks(6).minusDays(1))
        val course = dao.insertCourse(algorithms.copy(semesterId = dao.latestSemesterOnce()!!.id))
        (1..7).forEach { dao.insertSlot(CourseSlotEntity(courseId = course, dayOfWeek = it, start = LocalTime.of(10, 0), durationMin = 60)) }
        c.timetable.addMissing()
        val before = classes()
        c.daysOff.save(off(today.minusDays(2), today.plusDays(2)), false)
        assertEquals(before.size - 5, classes().size)
        c.daysOff.remove(dao.daysOffOnce().single().id)
        assertEquals(before.without(today.minusDays(2), today.minusDays(1)), classes())
        assertTrue(c.daysOff.upcoming.first().isEmpty())
    }

    @Test fun plannedBlocksMakeWayOnlyWhenAskedAndUndoRestoresThem() = runBlocking {
        val at = monday.atTime(15, 0).atZone(zone).toInstant()
        val task = c.db.tasks().insert(com.gurnoor.orbit.data.TaskEntity(title = "Read chapter 4", createdAt = c.clock.now(), plannedFor = monday))
        val row = c.calendarService.add(EventDraft("Read chapter 4", at, at.plusSeconds(3600), colour = null), OrbitEventKind.BLOCK, EventSource.TASK, "task:$task")!!
        c.db.tasks().update(c.db.tasks().byId(task)!!.copy(calendarEventId = row.calendarEventId, scheduledStart = row.start, scheduledEnd = row.end))
        val quiz = c.calendarService.add(EventDraft("Quiz", at.plusSeconds(7200), at.plusSeconds(9000), colour = null), OrbitEventKind.MARKER, EventSource.DUMP, "dump:off-test")!!
        try {
            assertEquals(1, c.daysOff.blocks(com.gurnoor.orbit.domain.DayRange(monday, monday)).size)
            val r = c.daysOff.save(off(monday), clearBlocks = true); settle()
            assertEquals("the quiz stays", listOf(monday.atTime(17, 0).toString()), classes())
            assertNull(c.db.tasks().byId(task)!!.scheduledStart)
            assertEquals(monday, c.db.tasks().byId(task)!!.plannedFor)
            c.daysOff.undo(r.undo)
            assertEquals(2, classes().size)
            assertEquals(at, c.db.tasks().byId(task)!!.scheduledStart)
        } finally {
            dao.eventByRef("task:$task")?.let { dao.deleteEvent(it.id) }; dao.deleteEvent(quiz.id)
            c.db.openHelper.writableDatabase.execSQL("DELETE FROM tasks WHERE id = $task")
        }
    }

    @Test fun withoutACalendarDaysOffWaitInOrbit() = runBlocking {
        c.settings.update { it.copy(orbitCalendarId = -424242L) }
        add(); c.daysOff.save(off(monday, line = true), false)
        c.settings.update { it.copy(orbitCalendarId = calId) }
        assertTrue(c.timetable.addMissing())
        assertEquals(11, classes().filter { "T10:00" in it }.size)
        c.daysOff.addMissing()
        assertEquals("the Midsems line follows", 12, classes().size)
    }

    /** The queue of events to remove lives in the settings: no change may overwrite another. */
    @Test fun settingsChangedAtOnceAllCount() = runBlocking {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            (1L..40L).map { n -> async { c.settings.update { it.copy(visibleCalendarIds = it.visibleCalendarIds.orEmpty() + (900_000 + n)) } } }.awaitAll()
        }
        assertEquals(40, c.settings.current().visibleCalendarIds!!.count { it > 900_000 })
    }
}
