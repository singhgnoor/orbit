package com.gurnoor.orbit.ui.calendar

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.TimelineLayout
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class TimelineStyle { BUSY, ORBIT, SUGGESTION }

/**
 * One block on the day. [key] stays the same when a suggestion becomes a real event
 * ("task:12", "cf:2100"), so CM3 can animate dashed → solid in place.
 */
@Immutable
data class TimelineItem(
    val key: String,
    val title: String,
    val meta: String?,
    val start: ZonedDateTime,
    val end: ZonedDateTime,
    val style: TimelineStyle,
    /** Bar / dot colour (already resolved from the cal- tokens or the event's own colour). */
    val colour: Color,
    val past: Boolean = false,
    val onAdd: (() -> Unit)? = null,
    val onLongPress: (() -> Unit)? = null,
)

@Immutable
data class AllDayItem(val key: String, val title: String, val colour: Color)

/** A free gap caption: centred in [start, end). */
@Immutable
data class GapCaption(val start: ZonedDateTime, val end: ZonedDateTime, val text: String)

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
fun ZonedDateTime.hhmm(): String = format(HHMM)

/** Remembers which (screen, day) already played the arrive animation (CM2: first composition per day only). */
private object ArrivePlayed {
    val keys = mutableSetOf<String>()
}

/**
 * CALENDAR_SPEC §3 DayTimeline. Left 44dp axis with mono hour labels every 2 hours; hairline rows
 * every hour; items at x = 48dp; free gaps ≥ 45 min captioned; optional now line (Today only).
 */
@Composable
fun DayTimeline(
    dayStart: ZonedDateTime,
    startHour: Int,
    endHour: Int,
    hourHeight: Dp,
    items: List<TimelineItem>,
    gaps: List<GapCaption>,
    now: ZonedDateTime?,
    arriveKey: String,
    modifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    val s = OrbitTheme.sizes
    val animationsOn = LocalAnimationsOn.current
    val labelPad = OrbitTheme.spacing.xs
    val hours = endHour - startHour
    val origin = dayStart.toLocalDate().atTime(LocalTime.of(startHour, 0)).atZone(dayStart.zone)

    /** Wall-clock minutes from the top of the axis (positions are wall time; see note i). */
    fun minutesOf(t: ZonedDateTime): Float {
        val dayOffset = Duration.between(origin.toLocalDate().atStartOfDay(), t.toLocalDate().atStartOfDay()).toDays()
        return (dayOffset * 1440 + t.hour * 60 + t.minute - startHour * 60 + t.second / 60f).toFloat()
    }

    fun yOf(minutes: Float): Dp = labelPad + hourHeight * (minutes.coerceIn(0f, hours * 60f) / 60f)

    val totalHeight = labelPad * 2 + hourHeight * hours
    val minMinutes = s.timelineMinItem.value / hourHeight.value * 60f
    val spans = items.map { TimelineLayout.Span(minutesOf(it.start), minutesOf(it.end)) }
    val placements = remember(items, hourHeight) { TimelineLayout.place(spans, minMinutes) }
    val playArrive = animationsOn && remember(arriveKey) { ArrivePlayed.keys.add(arriveKey) }

    BoxWithConstraints(modifier.fillMaxWidth().height(totalHeight)) {
        val width = maxWidth
        val itemsWidth = width - s.timelineItemX
        // Hour rows + labels.
        for (h in 0..hours) {
            val y = labelPad + hourHeight * h
            val labelled = (startHour + h) % 2 == 0
            Box(
                Modifier.offset(x = s.timelineAxis, y = y).width(width - s.timelineAxis).height(s.hairline)
                    .background(c.lineHairline.copy(alpha = if (labelled) 1f else 0.55f)),
            )
            if (labelled && h < hours) {
                Text(
                    "%02d:00".format(startHour + h),
                    style = OrbitTheme.type.mono11, color = c.textMuted,
                    modifier = Modifier.offset(y = y - labelPad).height(labelPad * 2).width(s.timelineAxis),
                )
            }
        }
        // Free gap captions.
        for (g in gaps) {
            val mid = (minutesOf(g.start) + minutesOf(g.end)) / 2f
            Text(
                g.text, style = OrbitTheme.type.caption, color = c.textMuted, maxLines = 1,
                modifier = Modifier.offset(x = s.timelineItemX + OrbitTheme.spacing.xs, y = yOf(mid) - labelPad),
            )
        }
        // Items.
        items.forEachIndexed { i, item ->
            val p = placements[i]
            if (p.hidden) return@forEachIndexed
            val top = yOf(spans[i].start) + s.timelineInset
            val rawHeight = yOf(spans[i].end) - yOf(spans[i].start) - s.timelineGap
            val height = maxOf(rawHeight, s.timelineMinItem)
            val laneWidth = if (p.lanes == 2) (itemsWidth - s.timelineGap) / 2 else itemsWidth
            val x = s.timelineItemX + if (p.lane == 1) laneWidth + s.timelineGap else s.timelineGap * 0
            androidx.compose.runtime.key(item.key) {
                val rise = remember { Animatable(if (playArrive) 1f else 0f) }
                LaunchedEffect(Unit) {
                    if (playArrive) {
                        kotlinx.coroutines.delay(25L * i)
                        rise.animateTo(0f, tween(OrbitMotion.MEDIUM, easing = OrbitMotion.Standard))
                    }
                }
                val risePx = with(LocalDensity.current) { OrbitTheme.sizes.timelineRise.toPx() }
                TimelineEvent(
                    item = item,
                    height = height,
                    more = p.more,
                    modifier = Modifier
                        .offset(x = x, y = top)
                        .width(laneWidth)
                        .height(height)
                        .graphicsLayer {
                            alpha = 1f - rise.value
                            translationY = rise.value * risePx
                        },
                )
            }
        }
        // Now line (Today only): powder, never orange. Moves once a minute with a 300 ms tween (CM5).
        if (now != null) {
            val m = minutesOf(now)
            if (m in 0f..(hours * 60f)) {
                val target = yOf(m)
                val y by animateDpAsState(target, if (animationsOn) tween(OrbitMotion.LONG) else tween(0), label = "now")
                Box(Modifier.offset(x = s.timelineAxis - s.nowDot / 2, y = y - s.nowDot / 2).size(s.nowDot).clip(OrbitTheme.shapes.pill).background(c.textPowder))
                Box(Modifier.offset(x = s.timelineAxis, y = y - s.nowLine / 2).width(width - s.timelineAxis).height(s.nowLine).background(c.textPowder))
                Text(
                    stringResource(R.string.cal_now), style = OrbitTheme.type.label11, color = c.textPowder,
                    modifier = Modifier.align(Alignment.TopEnd).offset(y = y - labelPad * 2),
                )
            }
        }
    }
}

/**
 * CALENDAR_SPEC §3 TimelineEvent. Busy: card-raised + 3dp bar. Orbit: powder-wash. Suggestion:
 * white with a dashed powder border, bar at 55% and a "+ Add" pill. CM3 animates suggestion → solid.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimelineEvent(item: TimelineItem, height: Dp, modifier: Modifier = Modifier, more: Int = 0) {
    val c = OrbitTheme.colors
    val s = OrbitTheme.sizes
    val on = LocalAnimationsOn.current
    val spec = { if (on) tween<Float>(OrbitMotion.MEDIUM) else tween(0) }
    val suggestion = item.style == TimelineStyle.SUGGESTION
    val fill by animateColorAsState(
        when (item.style) {
            TimelineStyle.BUSY -> c.bgCardRaised
            TimelineStyle.ORBIT -> c.accentPowderWash
            TimelineStyle.SUGGESTION -> c.bgCard
        },
        if (on) tween(OrbitMotion.MEDIUM) else tween(0), label = "fill",
    )
    val borderAlpha by animateFloatAsState(if (suggestion) 1f else 0f, spec(), label = "border")
    val barAlpha by animateFloatAsState(if (suggestion) 0.55f else 1f, spec(), label = "bar")
    val shape = OrbitTheme.shapes.sm
    val twoLines = height >= s.timelineTwoLine && item.meta != null
    val cd = if (suggestion) stringResource(R.string.cal_suggestion_cd, item.title, item.start.hhmm(), item.end.hhmm())
    else stringResource(R.string.cal_item_cd, item.title, item.start.hhmm(), item.end.hhmm())

    var m = modifier
        .alpha(if (item.past) 0.55f else 1f)
        .clip(shape)
        .background(fill)
        .semantics { contentDescription = cd }
    if (borderAlpha > 0f) m = m.dashedBorder(c.accentPowder.copy(alpha = borderAlpha), s.hairline, s.radiusSm, s.dashOn, s.dashOff)
    if (item.onAdd != null || item.onLongPress != null) {
        m = m.combinedClickable(role = Role.Button, onClick = { item.onAdd?.invoke() }, onLongClick = item.onLongPress)
    }
    Box(m) {
        Box(Modifier.width(s.calendarBar).fillMaxHeight().background(item.colour.copy(alpha = item.colour.alpha * barAlpha)))
        Row(
            Modifier.fillMaxWidth().padding(start = s.calendarBar + OrbitTheme.spacing.sm - OrbitTheme.spacing.xxs / 2, end = OrbitTheme.spacing.xs)
                .padding(vertical = if (height < s.timelineCompact) OrbitTheme.spacing.xxs * 0 else OrbitTheme.spacing.xxs + OrbitTheme.spacing.xxs / 2)
                .let { if (height < s.timelineCompact) it.fillMaxHeight() else it },
            verticalAlignment = if (height < s.timelineCompact) Alignment.CenterVertically else Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.title, style = OrbitTheme.type.label,
                    color = if (suggestion) c.textSecondary else c.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (twoLines) {
                    Text(item.meta!!, style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            if (more > 0) {
                Text(
                    stringResource(R.string.cal_more, more), style = OrbitTheme.type.label11, color = c.textSecondary,
                    modifier = Modifier.clip(OrbitTheme.shapes.pill).background(c.bgCard).padding(horizontal = OrbitTheme.spacing.xs - OrbitTheme.sizes.nudge),
                )
                Spacer(Modifier.width(OrbitTheme.spacing.xxs))
            }
            Crossfade(suggestion, animationSpec = if (on) tween(OrbitMotion.MEDIUM) else tween(0), label = "pill") { sug ->
                if (sug) AddPill() else Text(item.start.hhmm(), style = OrbitTheme.type.mono11, color = c.textMuted)
            }
        }
    }
}

@Composable
fun AddPill(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.cal_add),
        style = OrbitTheme.type.label11, color = OrbitTheme.colors.textPowder,
        modifier = modifier.clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.accentPowderWash)
            .padding(horizontal = OrbitTheme.spacing.xs, vertical = OrbitTheme.spacing.xxs / 2),
    )
}

/** All-day events: one row of small chips above the timeline. Hidden when empty. */
@Composable
fun AllDayStrip(items: List<AllDayItem>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs),
    ) {
        items.forEach { a ->
            Row(
                Modifier.clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.bgCardRaised)
                    .padding(horizontal = OrbitTheme.spacing.sm - OrbitTheme.sizes.nudge, vertical = OrbitTheme.spacing.xxs + OrbitTheme.sizes.hairline),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(OrbitTheme.sizes.colourDot).clip(OrbitTheme.shapes.pill).background(a.colour))
                Spacer(Modifier.width(OrbitTheme.spacing.xs - OrbitTheme.sizes.nudge))
                Text(a.title, style = OrbitTheme.type.label11, color = OrbitTheme.colors.textPrimary, maxLines = 1)
            }
        }
    }
}

/** The legend under the Plan timeline: a small dashed swatch + the promise. */
@Composable
fun DashedLegend(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = OrbitTheme.sizes.nudge).size(OrbitTheme.sizes.legendSwatch, OrbitTheme.sizes.legendSwatch - OrbitTheme.spacing.xxs)
                .dashedBorder(OrbitTheme.colors.accentPowder, OrbitTheme.sizes.hairline, OrbitTheme.sizes.legendDash, OrbitTheme.sizes.legendDash, OrbitTheme.sizes.legendGap),
        )
        Spacer(Modifier.width(OrbitTheme.spacing.sm - OrbitTheme.sizes.nudge))
        Text(stringResource(R.string.cal_legend), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
    }
}

// ---------- previews ----------

@Preview(widthDp = 364, heightDp = 560, showBackground = true)
@Composable
private fun TimelinePreview() = OrbitTheme {
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    val d = java.time.LocalDate.of(2026, 11, 10)
    fun t(h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone)
    val cal = OrbitTheme.colors.calendar
    val items = listOf(
        TimelineItem("a", "MA101 · Lecture", null, t(9), t(10), TimelineStyle.BUSY, cal.blueberry),
        TimelineItem("b", "CS101 quiz", null, t(10), t(11), TimelineStyle.BUSY, cal.banana),
        TimelineItem("c", "1 · Draft project report", "Big 3 · via Orbit", t(11), t(12, 30), TimelineStyle.ORBIT, cal.sage),
        TimelineItem("d", "CS101 · Lab", "Lab 2 · weekly", t(14), t(17), TimelineStyle.BUSY, cal.blueberry),
        TimelineItem("e", "2 · Reply to Sam", null, t(17), t(18), TimelineStyle.SUGGESTION, cal.sage, onAdd = {}),
        TimelineItem("f", "Robotics club sync", null, t(18), t(19), TimelineStyle.BUSY, cal.peacock),
        TimelineItem("g", "Codeforces Round (Div. 2)", "Suggested · 2 h 15 m", t(20, 5), t(22, 20), TimelineStyle.SUGGESTION, cal.grape, onAdd = {}),
    )
    Column(Modifier.background(OrbitTheme.colors.bgCard).padding(16.dp)) {
        AllDayStrip(listOf(AllDayItem("x", "Guru Nanak Jayanti", cal.basil)))
        DayTimeline(t(4), 8, 23, OrbitTheme.sizes.timelineHourPlan, items, listOf(GapCaption(t(12, 30), t(14), "1 h 30 m free")), null, "preview")
        DashedLegend()
    }
}

@Preview(widthDp = 364, heightDp = 300, showBackground = true)
@Composable
private fun TimelineEventPreview() = OrbitTheme {
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    val d = java.time.LocalDate.of(2026, 11, 10)
    val cal = OrbitTheme.colors.calendar
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TimelineEvent(TimelineItem("a", "Busy", "Second line", d.atTime(9, 0).atZone(zone), d.atTime(10, 0).atZone(zone), TimelineStyle.BUSY, cal.blueberry), 48.dp, Modifier.fillMaxWidth().height(48.dp))
        TimelineEvent(TimelineItem("b", "1 · Orbit block", "Big 3 · via Orbit", d.atTime(11, 0).atZone(zone), d.atTime(12, 0).atZone(zone), TimelineStyle.ORBIT, cal.sage), 48.dp, Modifier.fillMaxWidth().height(48.dp))
        TimelineEvent(TimelineItem("c", "2 · Suggestion", null, d.atTime(17, 0).atZone(zone), d.atTime(18, 0).atZone(zone), TimelineStyle.SUGGESTION, cal.sage, onAdd = {}), 30.dp, Modifier.fillMaxWidth().height(30.dp))
        TimelineEvent(TimelineItem("d", "Past", null, d.atTime(7, 0).atZone(zone), d.atTime(7, 30).atZone(zone), TimelineStyle.BUSY, cal.lavender, past = true), 24.dp, Modifier.fillMaxWidth().height(24.dp), more = 2)
    }
}
