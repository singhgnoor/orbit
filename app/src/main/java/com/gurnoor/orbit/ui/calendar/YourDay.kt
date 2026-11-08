package com.gurnoor.orbit.ui.calendar

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.Big3Slot
import com.gurnoor.orbit.data.DayEvent
import com.gurnoor.orbit.data.DayPlanner
import com.gurnoor.orbit.data.PlannedDay
import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.FreeSummary
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.theme.CalendarColors
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

enum class DayMode { PLAN, TODAY }

/** "1 h 30 m", "2 h", "45 m". */
fun Context.longDuration(minutes: Long): String {
    val h = (minutes / 60).toInt(); val m = (minutes % 60).toInt()
    return when {
        h > 0 && m > 0 -> getString(R.string.cal_dur_hm, h, m)
        h > 0 -> getString(R.string.cal_dur_h, h)
        else -> getString(R.string.cal_dur_m, m)
    }
}

/** "90m", "2h", "2h 15m" (Big 3 slot lines). */
fun Context.shortDuration(minutes: Long): String {
    val h = (minutes / 60).toInt(); val m = (minutes % 60).toInt()
    return when {
        minutes < 120 && m != 0 -> getString(R.string.cal_dur_short_m, minutes.toInt())
        m == 0 -> getString(R.string.cal_dur_short_h, h)
        else -> getString(R.string.cal_dur_short_hm, h, m)
    }
}

/** An event's bar colour: our cal- token for Google keys, else its own display colour. */
fun CalendarColors.of(e: DayEvent): Color = forKey(e.event.colorKey) ?: Color(e.event.displayColor)

/** Opens the phone's calendar app at [date] (CALENDAR_SPEC 6.4). */
fun Context.openCalendarAt(millis: Long) {
    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, millis) }.build()
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
fun YourDayHeader(mode: DayMode, date: LocalDate, onCalendar: () -> Unit) {
    val title = if (mode == DayMode.TODAY) stringResource(R.string.cal_your_day_today)
    else stringResource(
        R.string.cal_your_day_tomorrow,
        "${date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}".uppercase(),
    )
    SectionHeader(title, action = stringResource(R.string.cal_open_calendar), onAction = onCalendar)
}

/**
 * The "Your day" card (C3 / C4): summary, meta, all-day strip, timeline (+ legend on Plan).
 * Busy blocks are solid; Big 3 times and contests are dashed until tapped.
 */
@Composable
fun YourDayCard(
    day: PlannedDay,
    mode: DayMode,
    slots: List<Big3Slot>,
    big3Colour: Color,
    contestColour: Color,
    onAcceptBig3: (Int) -> Unit,
    onAddContest: (ContestFeed.Contest) -> Unit,
    onContestMenu: (ContestFeed.Contest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val cal = OrbitTheme.colors.calendar
    val now = day.now
    val timed = day.timed

    // Timeline items.
    val items = buildList {
        timed.forEach { e ->
            val big3 = e.isBig3
            add(
                TimelineItem(
                    key = e.ledger?.sourceRef ?: "ev:${e.event.eventId}:${e.start.toEpochSecond()}",
                    title = e.event.title,
                    meta = if (big3) ctx.getString(R.string.cal_meta_big3)
                    else listOfNotNull(e.event.location, ctx.getString(R.string.cal_meta_weekly).takeIf { e.event.recurring }).joinToString(" · ").ifBlank { null },
                    start = e.start, end = e.end,
                    style = if (big3) TimelineStyle.ORBIT else TimelineStyle.BUSY,
                    colour = cal.of(e),
                    past = now != null && !e.end.isAfter(now),
                ),
            )
        }
        day.big3Suggestions.forEach { (index, iv) ->
            val slot = slots.firstOrNull { it.index == index } ?: return@forEach
            add(
                TimelineItem(
                    key = slot.taskId?.let { "task:$it" } ?: "slot:$index",
                    title = ctx.getString(R.string.cal_big3_title, index + 1, slot.title),
                    meta = null, start = iv.start, end = iv.end, style = TimelineStyle.SUGGESTION, colour = big3Colour,
                    onAdd = { onAcceptBig3(index) },
                ),
            )
        }
        day.contests.forEach { c ->
            val zone = day.dayStart.zone
            add(
                TimelineItem(
                    key = c.ref, title = c.name,
                    meta = ctx.getString(R.string.cal_meta_suggested, ctx.longDuration(c.durationSec / 60L)),
                    start = c.startAt.atZone(zone), end = c.endAt.atZone(zone),
                    style = TimelineStyle.SUGGESTION, colour = contestColour,
                    onAdd = { onAddContest(c) }, onLongPress = { onContestMenu(c) },
                ),
            )
        }
    }.sortedBy { it.start.toInstant() }

    val (startHour, endHour, hourHeight) = when (mode) {
        DayMode.PLAN -> Triple(8, 23, OrbitTheme.sizes.timelineHourPlan)
        DayMode.TODAY -> Triple(7, 23, OrbitTheme.sizes.timelineHourToday)
    }
    val occupied = items.filterNot { it.past && mode == DayMode.TODAY }.map { Interval(it.start, it.end) }
    val gaps = DayPlanner.captionGaps(
        occupied, day.dayStart, LocalTime.of(startHour, 0), LocalTime.of(endHour, 0),
        notBefore = now, skipLeading = mode == DayMode.PLAN,
        // Today's 26dp hours leave little room: only the stretches worth naming (≥ 90 min) get a caption.
        minMinutes = if (mode == DayMode.TODAY) 90 else 45,
    ).map { g ->
        val len = ctx.longDuration(DayPlanner.calmMinutes(g.minutes))
        val evening = mode == DayMode.TODAY && g.minutes >= 180 && g.start.hour >= 15
        GapCaption(g.start, g.end, ctx.getString(if (evening) R.string.cal_free_gap_evening else R.string.cal_free_gap, len))
    }

    // Summary + meta.
    val (summary, meta) = when (mode) {
        DayMode.PLAN -> planSummary(day) to planMeta(timed)
        DayMode.TODAY -> todaySummary(timed, now)
    }

    OrbitCard(modifier.fillMaxWidth()) {
        Text(summary, style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
        if (meta != null) {
            Spacer(Modifier.height(OrbitTheme.spacing.xxs / 2))
            Text(meta, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        val allDay = day.view.allDay.map { AllDayItem("ad:${it.event.eventId}", it.event.title, cal.of(it)) }
        if (allDay.isNotEmpty()) {
            AllDayStrip(allDay)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
        }
        DayTimeline(
            dayStart = day.dayStart,
            startHour = startHour, endHour = endHour, hourHeight = hourHeight,
            items = items, gaps = gaps, now = now,
            arriveKey = "${mode.name}:${day.view.date}",
        )
        if (mode == DayMode.PLAN) {
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            DashedLegend()
        }
    }
}

@Composable
private fun planSummary(day: PlannedDay): String {
    val ctx = LocalContext.current
    return when (val s = day.summary) {
        FreeSummary.WideOpen -> stringResource(R.string.cal_summary_wide_open)
        is FreeSummary.JustOne -> stringResource(R.string.cal_summary_one, s.title, s.start.hhmm())
        is FreeSummary.Between -> stringResource(R.string.cal_summary_between, ctx.longDuration(s.roundedMinutes))
    }
}

@Composable
private fun planMeta(timed: List<DayEvent>): String? = when {
    timed.isEmpty() -> null
    timed.size == 1 -> stringResource(R.string.cal_meta_plan_one, timed[0].start.hhmm(), timed[0].end.hhmm())
    else -> stringResource(R.string.cal_meta_plan, timed.size, timed.first().start.hhmm(), timed.maxBy { it.end.toInstant() }.end.hhmm())
}

@Composable
private fun todaySummary(timed: List<DayEvent>, now: java.time.ZonedDateTime?): Pair<String, String?> {
    val ctx = LocalContext.current
    val n = now ?: return stringResource(R.string.cal_today_nothing_next) to null
    val next = timed.firstOrNull { it.start.isAfter(n) }
    if (next == null) {
        return stringResource(R.string.cal_today_nothing_next) to
            (if (timed.isEmpty()) null else ctx.getString(R.string.cal_today_meta_done, timed.size))
    }
    val busyUntil = timed.filter { !it.start.isAfter(n) && it.end.isAfter(n) }.maxOfOrNull { it.end } ?: n
    val free = Duration.between(busyUntil, next.start).toMinutes()
    val meta = if (free < 5) ctx.getString(R.string.cal_today_meta_now, timed.size)
    else ctx.getString(R.string.cal_today_meta, timed.size, ctx.longDuration(DayPlanner.calmMinutes(free)))
    return stringResource(R.string.cal_today_next, next.event.title, next.start.hhmm()) to meta
}

/** Big 3 slot line (C3): "11:00 · 90m" when it has a time, "Suggested 17:00" when suggested. */
@Composable
fun big3SlotLine(day: PlannedDay?, index: Int): Pair<String, Boolean>? {
    val ctx = LocalContext.current
    val d = day ?: return null
    d.big3Times[index]?.let { return ctx.getString(R.string.cal_slot_time, it.start.hhmm(), ctx.shortDuration(it.minutes)) to true }
    d.big3Suggestions[index]?.let { return ctx.getString(R.string.cal_slot_suggested, it.start.hhmm()) to false }
    return null
}

@Suppress("unused")
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
