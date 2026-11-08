package com.gurnoor.orbit.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate

@Composable
fun moodColor(m: Mood?): Color {
    val c = OrbitTheme.colors
    return when (m) {
        Mood.HAPPY -> c.moodHappy
        Mood.CALM -> c.moodCalm
        Mood.OKAY, null -> c.moodOkay
        Mood.SAD -> c.moodSad
        Mood.DRAINED -> c.moodDrained
    }
}

fun moodLabel(m: Mood): Int = when (m) {
    Mood.HAPPY -> R.string.mood_happy
    Mood.CALM -> R.string.mood_calm
    Mood.OKAY -> R.string.mood_okay
    Mood.SAD -> R.string.mood_sad
    Mood.DRAINED -> R.string.mood_drained
}

// ---------- DayRing ----------

/** One arc per active anchor, 0.16 rad gaps, stroke 18% of the radius (M2: segments sweep in). */
@Composable
fun DayRing(done: List<Boolean>, modifier: Modifier = Modifier, label: String) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    val n = done.size.coerceAtLeast(1)
    val fractions = done.mapIndexed { i, d ->
        animateFloatAsState(if (d) 1f else 0f, motion(on, LogMotion.RING, easing = LogMotion.EaseOutCubic), label = "seg$i")
    }
    val count = done.count { it }
    Box(modifier.size(OrbitTheme.sizes.dayRing).semantics(mergeDescendants = true) { contentDescription = "$count/${done.size} $label" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(OrbitTheme.sizes.dayRing)) {
            val r = size.minDimension / 2
            val stroke = r * 0.18f
            val rr = r - stroke / 2
            val gapDeg = Math.toDegrees(0.16).toFloat()
            val seg = 360f / n
            val topLeft = Offset(center.x - rr, center.y - rr)
            val arcSize = Size(rr * 2, rr * 2)
            for (i in 0 until n) {
                val start = -90f + i * seg + gapDeg / 2
                val sweep = seg - gapDeg
                drawArc(Color.White.copy(alpha = 0.55f), start, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
                val f = fractions.getOrNull(i)?.value ?: 0f
                if (f > 0f) drawArc(c.textOnPowder, start, sweep * f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = count,
                transitionSpec = {
                    if (on) (slideInVertically(tween(LogMotion.FADE)) { it / 3 } + fadeIn(tween(LogMotion.FADE)))
                        .togetherWith(slideOutVertically(tween(LogMotion.FADE)) { -it / 3 } + fadeOut(tween(LogMotion.FADE)))
                    else fadeIn(tween(0)).togetherWith(fadeOut(tween(0)))
                },
                label = "ringCount",
            ) { k ->
                Text("$k/${done.size}", style = OrbitTheme.type.titleMd, color = c.textOnPowder)
            }
            Text(label, style = OrbitTheme.type.caption, color = c.textOnPowder)
        }
    }
}

// ---------- MoodOrbs ----------

/** Five orbs. The picked one springs 36→40dp and its halo draws in; the rest fade to 60% (M4). */
@Composable
fun MoodOrbs(selected: Mood?, onPick: (Mood?) -> Unit, modifier: Modifier = Modifier) {
    val s = OrbitTheme.sizes
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Mood.entries.forEach { m ->
            MoodOrb(m, selected == m, selected != null && selected != m, onClick = { onPick(if (selected == m) null else m) }, halo = s.moodHalo)
        }
    }
}

@Composable
private fun MoodOrb(m: Mood, picked: Boolean, faded: Boolean, onClick: () -> Unit, halo: Dp) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    val orbSize by animateDpAsState(
        if (picked) OrbitTheme.sizes.moodOrbSelected else OrbitTheme.sizes.moodOrb,
        if (on) androidx.compose.animation.core.spring(dampingRatio = 0.6f) else tween(0),
        label = "orb",
    )
    val sweep by animateFloatAsState(if (picked) 360f else 0f, motion(on, LogMotion.HALO), label = "halo")
    val alpha by animateFloatAsState(if (faded) 0.6f else 1f, motion(on, LogMotion.FADE), label = "orbAlpha")
    val color = moodColor(m)
    val label = stringResource(moodLabel(m))
    val haloStroke = OrbitTheme.sizes.moodHaloStroke
    Column(
        Modifier
            .clip(OrbitTheme.shapes.md)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = picked }
            .graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(halo), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(halo)) {
                if (sweep > 0f) {
                    val st = haloStroke.toPx()
                    drawArc(c.textPowder, -90f, sweep, false, Offset(st / 2, st / 2), Size(size.width - st, size.height - st), style = Stroke(st))
                }
            }
            Box(Modifier.size(orbSize).clip(CircleShape).background(color))
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(
            label,
            style = if (picked) OrbitTheme.type.label else OrbitTheme.type.caption,
            color = if (picked) c.textPrimary else c.textSecondary,
        )
    }
}

// ---------- Sky ----------

/** One day in a sky. [logged] = a mood or a seal exists; unlogged days are soft outlines, never gaps. */
data class SkyDay(val date: LocalDate, val mood: Mood?, val logged: Boolean, val sealed: Boolean)

/** A single star: filled mood dot, hairline ring (unlogged), or dashed powder ring (today, open). */
@Composable
fun SkyStar(day: SkyDay?, isToday: Boolean, dot: Dp, modifier: Modifier = Modifier, todayRing: Dp = dot) {
    val c = OrbitTheme.colors
    val stroke = OrbitTheme.sizes.skyRingStroke
    val color = moodColor(day?.mood)
    Canvas(modifier.size(if (isToday && day?.sealed != true) todayRing else dot)) {
        val r = size.minDimension / 2
        val st = stroke.toPx()
        when {
            isToday && day?.sealed != true -> drawCircle(
                c.textPowder, r - st / 2,
                style = Stroke(st, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.5.dp.toPx()))),
            )
            day?.logged == true -> drawCircle(color, r)
            else -> drawCircle(c.lineHairline, r - st / 2, style = Stroke(st))
        }
    }
}

/** The last 14 days as dots in a white card, plus an optional caption. */
@Composable
fun SkyStrip(days: List<SkyDay>, today: LocalDate, caption: String?, modifier: Modifier = Modifier, todayModifier: Modifier = Modifier) {
    OrbitCard(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            days.forEach { d ->
                val isToday = d.date == today
                Box(Modifier.size(OrbitTheme.sizes.skyToday), contentAlignment = Alignment.Center) {
                    SkyStar(d, isToday, OrbitTheme.sizes.skyDot, if (isToday) todayModifier else Modifier, todayRing = OrbitTheme.sizes.skyToday)
                }
            }
        }
        if (caption != null) {
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(caption, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
    }
}

/**
 * Monday-first month grid. Logged days are mood dots, unlogged past days hairline rings,
 * future days 4dp hairline dots. [highlightToday] draws the 28dp orange ring (the one orange
 * element), popped in after the seal flight when [celebrate] is set (M5).
 * Every 7 logged days quietly join into a constellation — it only ever grows.
 */
@Composable
fun MonthSky(
    month: LocalDate,
    days: Map<LocalDate, SkyDay>,
    today: LocalDate,
    highlightToday: Boolean,
    celebrate: Boolean,
    modifier: Modifier = Modifier,
    todayModifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    val first = month.withDayOfMonth(1)
    val offset = first.dayOfWeek.value - 1
    val length = month.lengthOfMonth()
    val rows = (offset + length + 6) / 7
    val cell = OrbitTheme.sizes.monthCell
    val pop = remember { Animatable(if (celebrate && on) 0f else 1f) }
    val ring = remember { Animatable(if (celebrate && on) 0f else 1f) }
    LaunchedEffect(celebrate) {
        if (!celebrate || !on) return@LaunchedEffect
        kotlinx.coroutines.delay(LogMotion.SEAL_FLIGHT.toLong())
        pop.animateTo(1f, keyframes { durationMillis = LogMotion.SEAL_POP; 0.5f at LogMotion.SEAL_POP / 2 })
        ring.animateTo(1f, tween(LogMotion.FADE))
    }
    val popScale = 1f + 0.12f * kotlin.math.sin(Math.PI * pop.value).toFloat()
    val weekdays = stringResource(R.string.weekday_letters).split(",")
    val logged = (1..length).map { first.plusDays(it - 1L) }.filter { days[it]?.logged == true }
    val constellations = logged.chunked(com.gurnoor.orbit.domain.SkyRules.STARS_PER_CONSTELLATION).filter { it.size == com.gurnoor.orbit.domain.SkyRules.STARS_PER_CONSTELLATION }
    val lineColor = c.textPowder.copy(alpha = 0.22f)

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach { w ->
                Text(w, style = OrbitTheme.type.caption, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Box(Modifier.fillMaxWidth()) {
            // Constellation lines sit under the stars.
            Canvas(Modifier.matchParentSize()) {
                val colW = size.width / 7
                val rowH = size.height / rows
                fun centre(d: LocalDate): Offset {
                    val idx = offset + d.dayOfMonth - 1
                    return Offset(colW * (idx % 7 + 0.5f), rowH * (idx / 7 + 0.5f))
                }
                // Only neighbouring stars join, so lines never cross the month or run through empty days.
                fun cellOf(d: LocalDate) = (offset + d.dayOfMonth - 1).let { it % 7 to it / 7 }
                constellations.forEach { group ->
                    group.zipWithNext().forEach { (a, b) ->
                        val (ax, ay) = cellOf(a); val (bx, by) = cellOf(b)
                        if (kotlin.math.abs(ax - bx) <= 1 && kotlin.math.abs(ay - by) <= 1) {
                            drawLine(lineColor, centre(a), centre(b), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (col in 0 until 7) {
                            val idx = r * 7 + col
                            val dayNum = idx - offset + 1
                            Box(Modifier.weight(1f).height(cell), contentAlignment = Alignment.Center) {
                                if (dayNum in 1..length) {
                                    val d = first.plusDays(dayNum - 1L)
                                    val sd = days[d]
                                    when {
                                        d.isAfter(today) -> Box(Modifier.size(OrbitTheme.sizes.monthFuture).clip(CircleShape).background(c.lineHairline))
                                        d == today && highlightToday -> {
                                            Canvas(Modifier.size(cell).graphicsLayer { alpha = ring.value }) {
                                                val st = 1.5.dp.toPx()
                                                drawCircle(c.accentRacing, size.minDimension / 2 - st / 2, style = Stroke(st))
                                            }
                                            SkyStar(sd?.copy(logged = true, sealed = true), false, OrbitTheme.sizes.monthStar,
                                                todayModifier.graphicsLayer { scaleX = popScale; scaleY = popScale })
                                        }
                                        else -> SkyStar(sd, d == today, OrbitTheme.sizes.monthStar, todayRing = OrbitTheme.sizes.monthStar)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        MoodLegend()
    }
}

@Composable
fun MoodLegend(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().wrapContentSize(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
        Mood.entries.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(OrbitTheme.sizes.legendDot).clip(CircleShape).background(moodColor(m)))
                Spacer(Modifier.width(OrbitTheme.spacing.xxs))
                Text(stringResource(moodLabel(m)), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
            }
        }
    }
}

/** Reason chip with long-press to rename (DAILY_LOG_SPEC §6.2). Same look as [OrbitChip]. */
@Composable
fun ReasonChip(text: String, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val shape = OrbitTheme.shapes.pill
    Box(
        modifier
            .heightIn(min = OrbitTheme.sizes.chip)
            .clip(shape)
            .background(if (selected) c.accentPowderWash else c.bgCardRaised)
            .border(OrbitTheme.sizes.selectedBorder, if (selected) c.accentPowder else Color.Transparent, shape)
            .combinedClickableCompat(onClick = onClick, onLongClick = onLongClick, role = Role.Checkbox)
            .semantics { this.selected = selected }
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OrbitTheme.type.label, color = if (selected) c.textPowder else c.textSecondary)
    }
}
