package com.gurnoor.orbit

import android.content.ContentValues
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Colors
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gurnoor.orbit.data.CalendarProvider
import com.gurnoor.orbit.data.CalendarSource
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.domain.CalColour
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * CALENDAR_SPEC §9 instrumented tests. Runs inside Orbit dev (testBuildType = dev) against a
 * LOCAL test calendar created as a sync adapter and deleted afterwards — never a real calendar.
 * Run with `am instrument`, never connectedAndroidTest.
 */
@RunWith(AndroidJUnit4::class)
class CalendarProviderTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val provider = CalendarProvider(ctx)
    private val account = "orbit-instrumented-test"
    private val type = CalendarContract.ACCOUNT_TYPE_LOCAL
    private lateinit var cal: CalendarSource
    private val zone = ZoneId.systemDefault()

    private fun asSyncAdapter(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, type)
        .build()

    @Before fun setUp() {
        assumeTrue("needs calendar permission granted to Orbit dev", provider.canRead() && provider.canWrite())
        cleanup()
        val uri = ctx.contentResolver.insert(
            asSyncAdapter(Calendars.CONTENT_URI),
            ContentValues().apply {
                put(Calendars.ACCOUNT_NAME, account); put(Calendars.ACCOUNT_TYPE, type)
                put(Calendars.NAME, "Orbit test"); put(Calendars.CALENDAR_DISPLAY_NAME, "Orbit test")
                put(Calendars.CALENDAR_COLOR, 0xFF33B679.toInt()); put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
                put(Calendars.OWNER_ACCOUNT, account); put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1)
                put(Calendars.CALENDAR_TIME_ZONE, zone.id)
            },
        )!!
        // The Grape colour key for this test account only.
        ctx.contentResolver.insert(
            asSyncAdapter(Colors.CONTENT_URI),
            ContentValues().apply {
                put(Colors.ACCOUNT_NAME, account); put(Colors.ACCOUNT_TYPE, type)
                put(Colors.COLOR_TYPE, Colors.TYPE_EVENT); put(Colors.COLOR_KEY, "3"); put(Colors.COLOR, 0xFF8E24AA.toInt())
            },
        )
        val id = uri.lastPathSegment!!.toLong()
        cal = provider.calendars().first { it.id == id }
    }

    @After fun tearDown() = cleanup()

    private fun cleanup() {
        runCatching {
            ctx.contentResolver.delete(asSyncAdapter(Calendars.CONTENT_URI), "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?", arrayOf(account, type))
            ctx.contentResolver.delete(asSyncAdapter(Colors.CONTENT_URI), "${Colors.ACCOUNT_NAME} = ? AND ${Colors.ACCOUNT_TYPE} = ?", arrayOf(account, type))
        }
    }

    private val day = LocalDate.now(zone).plusDays(3)
    private fun at(h: Int, m: Int = 0) = day.atTime(LocalTime.of(h, m)).atZone(zone).toInstant()
    private fun dayInstances() = provider.instances(at(4), at(4).plus(Duration.ofDays(1)), setOf(cal.id))

    @Test fun insertReadUpdateDelete() {
        val id = provider.insert(cal, EventDraft("CS101 quiz", at(10), at(11), colour = CalColour.GRAPE, reminderMinutes = 30))
        assertNotNull(id)
        val read = dayInstances().single { it.eventId == id }
        assertEquals("CS101 quiz", read.title)
        assertEquals(at(10), read.begin)
        assertEquals(listOf(30), provider.reminders(id!!))

        assertTrue(provider.update(cal, id, EventDraft("CS101 quiz", at(14), at(15), colour = CalColour.GRAPE)))
        assertEquals(at(14), dayInstances().single { it.eventId == id }.begin)
        assertEquals(at(14), provider.eventTimes(id)!!.begin)

        assertTrue(provider.delete(cal, id))
        assertNull(provider.eventTimes(id))
        assertTrue(dayInstances().none { it.eventId == id })
        // Gone in Google = update reports false, never recreates.
        assertTrue(!provider.update(cal, id, EventDraft("CS101 quiz", at(14), at(15), colour = null)))
    }

    /** Reconcile asks for all events at once: same answers as one by one, and a deleted one is simply missing. */
    @Test fun manyEventTimesInOneQuery() {
        val ids = (9..12).map { h -> provider.insert(cal, EventDraft("Block $h", at(h), at(h + 1), colour = null))!! }
        provider.delete(cal, ids[1])
        val many = provider.eventTimes(ids)!!
        assertEquals(ids.toSet() - ids[1], many.keys)
        for (id in ids) assertEquals(provider.eventTimes(id), many[id])
    }

    @Test fun colourKeyIsAppliedWhenTheAccountHasIt() {
        val id = provider.insert(cal, EventDraft("Codeforces Round", at(20, 5), at(22, 20), colour = CalColour.GRAPE))!!
        assertEquals("3", dayInstances().single { it.eventId == id }.colorKey)
        // Banana (5) isn't defined for this account: omitted, so the calendar colour shows.
        val id2 = provider.insert(cal, EventDraft("Quiz", at(12), at(13), colour = CalColour.BANANA))!!
        assertNull(dayInstances().single { it.eventId == id2 }.colorKey)
    }

    @Test fun rruleExpandsWeekly() {
        val until = day.plusWeeks(3)
        val rrule = "FREQ=WEEKLY;UNTIL=${until.toString().replace("-", "")}T235959Z"
        val id = provider.insert(cal, EventDraft("CS301 · Algorithms", at(9), at(10), colour = CalColour.BLUEBERRY, rrule = rrule))!!
        val all = provider.instances(at(0), until.plusWeeks(2).atStartOfDay(zone).toInstant(), setOf(cal.id)).filter { it.eventId == id }
        assertEquals(4, all.size) // day, +1w, +2w, +3w
        assertEquals(Duration.ofDays(7), Duration.between(all[0].begin, all[1].begin))
        assertEquals(Duration.ofHours(1), Duration.between(all[0].begin, all[0].end))
    }

    @Test fun allDayIsUtcDates() {
        val start = day.atStartOfDay(ZoneId.of("UTC")).toInstant()
        val id = provider.insert(cal, EventDraft("Midsem", start, start.plus(Duration.ofDays(1)), allDay = true, colour = null))!!
        val e = dayInstances().single { it.eventId == id }
        assertTrue(e.allDay)
        assertEquals(day, e.allDayDates.first)
    }

    private fun weekly(h: Int, weeks: Long, d: LocalDate = day, room: String? = null, reminder: Int? = null, sync: Boolean = false) = EventDraft(
        "Algorithms", d.atTime(h, 0).atZone(zone).toInstant(), d.atTime(h, 0).atZone(zone).plusHours(1).toInstant(), colour = null,
        rrule = com.gurnoor.orbit.domain.ClassRules.rrule(day.plusWeeks(weeks), zone), location = room, reminderMinutes = reminder, syncReminder = sync,
    )
    private fun series(id: Long) = provider.instances(at(0), day.plusWeeks(20).atStartOfDay(zone).toInstant(), setOf(cal.id)).filter { it.eventId == id }

    /** CLASSES_SPEC §5: a weekly event really changes time, weekday and last week in place. */
    @Test fun aWeeklyEventIsUpdatedInPlace() {
        val id = provider.insert(cal, weekly(9, 3))!!
        assertEquals(4, series(id).size)
        assertTrue(provider.update(cal, id, weekly(23, 1)))
        // 23:00 on the very last day still counts.
        assertEquals(listOf(day, day.plusWeeks(1)), series(id).map { it.begin.atZone(zone).toLocalDate() })
        assertTrue(series(id).all { it.begin.atZone(zone).hour == 23 && it.recurring })
        assertTrue(provider.update(cal, id, weekly(9, 2, day.plusDays(1))))
        assertEquals(listOf(day.plusDays(1), day.plusDays(8)), series(id).map { it.begin.atZone(zone).toLocalDate() })
    }

    @Test fun locationAndRemindersFollowOnlyWhenAsked() {
        val id = provider.insert(cal, weekly(9, 3, room = "L3", reminder = 10))!!
        assertEquals("L3", series(id).first().location)
        // A draft that says nothing about them leaves both alone.
        provider.update(cal, id, weekly(10, 3))
        assertEquals("L3", series(id).first().location); assertEquals(listOf(10), provider.reminders(id))
        provider.update(cal, id, weekly(10, 3, room = "", reminder = 5, sync = true))
        assertNull(series(id).first().location); assertEquals(listOf(5), provider.reminders(id))
        provider.update(cal, id, weekly(10, 3, sync = true))
        assertEquals(emptyList<Int>(), provider.reminders(id))
    }

    /** CLASSES_SPEC §8: left-out weeks really disappear, also the first one, and really come back. */
    @Test fun weeksLeftOutDisappearAndReturn() {
        val id = provider.insert(cal, weekly(9, 4))!!
        fun start(w: Long) = day.plusWeeks(w).atTime(9, 0).atZone(zone).toInstant()
        fun weeks() = series(id).map { Duration.between(start(0), it.begin).toDays() / 7 }
        assertEquals(listOf(0L, 1, 2, 3, 4), weeks())
        assertTrue(provider.update(cal, id, weekly(9, 4).copy(skip = listOf(start(1), start(3)))))
        assertEquals(listOf(0L, 2, 4), weeks())
        assertTrue(provider.setSkipped(cal, id, listOf(start(0))))
        assertEquals(listOf(1L, 2, 3, 4), weeks())
        assertTrue(provider.update(cal, id, weekly(9, 4)))
        assertEquals(listOf(0L, 1, 2, 3, 4), weeks())
    }

    @Test fun aDayOffLineIsFreeTimeAndCoversEveryDay() {
        val start = day.atStartOfDay(ZoneId.of("UTC")).toInstant()
        val id = provider.insert(cal, EventDraft("Midsems", start, start.plus(Duration.ofDays(6)), allDay = true, colour = null, free = true))!!
        assertEquals(day to day.plusDays(6), series(id).single().allDayDates)
        ctx.contentResolver.query(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), arrayOf(CalendarContract.Events.AVAILABILITY), null, null, null)!!
            .use { it.moveToFirst(); assertEquals(CalendarContract.Events.AVAILABILITY_FREE, it.getInt(0)) }
    }
}
