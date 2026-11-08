package com.gurnoor.orbit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gurnoor.orbit.domain.DialMath
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Copy the dial needs (resolved by the screen). */
data class DialLabels(val asleep: String, val duration: String, val plus5: String, val minus5: String, val bed: String, val wake: String, val description: String)

/**
 * DAILY_LOG_SPEC §3 SleepDial + M6. 00:00 at 12 o'clock, clockwise. Drag either handle (nearest
 * within 28dp); 15-minute crossings tick; each handle has ±5 min accessibility actions.
 */
@Composable
fun SleepDial(
    night: DialMath.Night,
    targetStart: Int,
    targetEnd: Int,
    labels: DialLabels,
    onChange: (DialMath.Night) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    val view = LocalView.current
    val density = LocalDensity.current
    val dialSize = OrbitTheme.sizes.sleepDial
    val handleSize = OrbitTheme.sizes.dialHandle
    val hit = with(density) { OrbitTheme.sizes.dialHitRadius.toPx() }
    val current by rememberUpdatedState(night)
    val change by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onDragEnd)
    var active by remember { mutableStateOf<DialMath.Handle?>(null) }
    val bedMin = DialMath.minuteOfDay(night.bed)
    val wakeMin = DialMath.minuteOfDay(night.wake)

    Box(
        modifier
            .size(dialSize)
            .semantics { contentDescription = labels.description }
            .pointerInput(Unit) {
                val r = size.width / 2f
                val trackR = r * 0.92f
                fun handlePos(m: Int): Offset {
                    val a = DialMath.angleOf(m.toDouble())
                    return Offset(r + trackR * cos(a).toFloat(), r + trackR * sin(a).toFloat())
                }
                detectDragGestures(
                    onDragStart = { o ->
                        val n = current
                        val db = (o - handlePos(DialMath.minuteOfDay(n.bed))).getDistance()
                        val dw = (o - handlePos(DialMath.minuteOfDay(n.wake))).getDistance()
                        active = when {
                            db <= hit && db <= dw -> DialMath.Handle.BED
                            dw <= hit -> DialMath.Handle.WAKE
                            else -> null
                        }
                    },
                    onDrag = { ch, _ ->
                        val h = active ?: return@detectDragGestures
                        ch.consume()
                        val n = current
                        val m = DialMath.minuteAt(ch.position.x - r, ch.position.y - r)
                        val next = DialMath.drag(n, h, m)
                        val before = DialMath.minuteOfDay(if (h == DialMath.Handle.BED) n.bed else n.wake)
                        val after = DialMath.minuteOfDay(if (h == DialMath.Handle.BED) next.bed else next.wake)
                        if (next != n) {
                            if (DialMath.crossedQuarter(before, after)) Haptics.tick(view)
                            change(next)
                        }
                    },
                    onDragEnd = { if (active != null) end(); active = null },
                    onDragCancel = { if (active != null) end(); active = null },
                )
            },
    ) {
        Canvas(Modifier.size(dialSize)) {
            val r = size.minDimension / 2
            val trackW = r * 0.16f
            val trackR = r - trackW / 2
            fun arc(radius: Float) = Offset(center.x - radius, center.y - radius) to Size(radius * 2, radius * 2)
            val (tl, sz) = arc(trackR)
            drawCircle(c.bgCardRaised, trackR, style = Stroke(trackW))
            val start = bedMin / 1440f * 360f - 90f
            val sweep = (night.minutes / 1440f) * 360f
            drawArc(c.accentPowder, start, sweep, false, tl, sz, style = Stroke(trackW, cap = StrokeCap.Round))
            // Target window: a thin powder line just inside the track.
            val inner = trackR - trackW / 2 - 6.dp.toPx()
            val (tl2, sz2) = arc(inner)
            val tStart = targetStart / 1440f * 360f - 90f
            val tSweep = (((targetEnd - targetStart) % 1440 + 1440) % 1440) / 1440f * 360f
            drawArc(c.textPowder.copy(alpha = 0.45f), tStart, tSweep, false, tl2, sz2, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            // 24 hour ticks.
            val tickR = inner - 10.dp.toPx()
            for (h in 0 until 24) {
                val a = DialMath.angleOf(h * 60.0)
                val big = h % 6 == 0
                drawCircle(
                    if (big) c.textMuted else c.lineHairline,
                    radius = if (big) 1.6.dp.toPx() else 1.2.dp.toPx(),
                    center = Offset(center.x + tickR * cos(a).toFloat(), center.y + tickR * sin(a).toFloat()),
                )
            }
        }
        // Hour labels; the one nearest the dragged handle warms to text/secondary.
        val labelR = dialSize / 2 * 0.62f
        listOf(0, 6, 12, 18).forEach { h ->
            val a = DialMath.angleOf(h * 60.0)
            val near = active?.let { ah ->
                val m = if (ah == DialMath.Handle.BED) bedMin else wakeMin
                kotlin.math.abs(DialMath.shortestDelta(m, h * 60)) <= 45
            } ?: false
            val col by animateColorAsState(if (near) c.textSecondary else c.textMuted, motion(LocalAnimationsOn.current, LogMotion.FADE), label = "hour$h")
            Text(
                "%02d".format(h),
                style = OrbitTheme.type.caption, color = col, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).offset(x = labelR * cos(a).toFloat(), y = labelR * sin(a).toFloat()),
            )
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(labels.duration, style = OrbitTheme.type.titleLg, color = c.textPrimary, modifier = Modifier.testTag("dial-duration"))
            Text(labels.asleep, style = OrbitTheme.type.caption, color = c.textSecondary)
        }
        // Handles sit on the track centre line.
        val trackCentre = dialSize / 2 * 0.92f
        listOf(DialMath.Handle.BED to bedMin, DialMath.Handle.WAKE to wakeMin).forEach { (h, m) ->
            val a = DialMath.angleOf(m.toDouble())
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset(x = trackCentre * cos(a).toFloat(), y = trackCentre * sin(a).toFloat())
                    .size(handleSize)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(c.bgCard)
                    .testTag(if (h == DialMath.Handle.BED) "handle-bed" else "handle-wake")
                    .semantics {
                        contentDescription = if (h == DialMath.Handle.BED) labels.bed else labels.wake
                        customActions = listOf(
                            CustomAccessibilityAction(labels.plus5) { change(DialMath.nudge(current, h, 5)); end(); true },
                            CustomAccessibilityAction(labels.minus5) { change(DialMath.nudge(current, h, -5)); end(); true },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (h == DialMath.Handle.BED) OrbitIcons.Moon else OrbitIcons.Sun, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
            }
        }
    }
}

/** "Bed 01:10" / "Woke 08:05" pill: card-raised, icon, label, mono value. */
@Composable
fun TimePill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Row(
        modifier
            .heightIn(min = OrbitTheme.sizes.touchTarget)
            .clip(OrbitTheme.shapes.md)
            .background(c.bgCardRaised)
            .combinedClickableCompat(onClick = onClick, role = androidx.compose.ui.semantics.Role.Button)
            .padding(horizontal = OrbitTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
        Spacer(Modifier.width(OrbitTheme.spacing.xs))
        Text(label, style = OrbitTheme.type.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = OrbitTheme.type.monoNum, color = c.textPrimary)
    }
}

data class Factor(val label: String, val value: String, val fraction: Float)

/**
 * The powder hero: score ring + kicker, label, delta, then three factor bars. On the first open
 * of the day the ring and number count up over 800ms and bars grow staggered (M7).
 */
@Composable
fun SleepScoreHero(score: Int, kicker: String, label: String, delta: String?, factors: List<Factor>, reveal: Boolean, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    val progress = remember { Animatable(if (reveal && on) 0f else 1f) }
    LaunchedEffect(reveal) {
        if (reveal && on) progress.animateTo(1f, tween(LogMotion.SCORE, easing = LogMotion.EaseOutQuart))
    }
    val shown = (score * progress.value).roundToInt()
    HeroCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(OrbitTheme.sizes.scoreRing), contentAlignment = Alignment.Center) {
                val stroke = OrbitTheme.sizes.scoreRingStroke
                Canvas(Modifier.size(OrbitTheme.sizes.scoreRing)) {
                    val st = stroke.toPx()
                    val tl = Offset(st / 2, st / 2)
                    val sz = Size(size.width - st, size.height - st)
                    drawArc(Color.White.copy(alpha = 0.55f), 0f, 360f, false, tl, sz, style = Stroke(st))
                    drawArc(c.textOnPowder, -90f, 360f * (shown / 100f), false, tl, sz, style = Stroke(st, cap = StrokeCap.Butt))
                }
                Text("$shown", style = OrbitTheme.type.titleMd, color = c.textOnPowder, modifier = Modifier.testTag("score"))
            }
            Spacer(Modifier.width(OrbitTheme.spacing.lg))
            Column(Modifier.weight(1f)) {
                Kicker(kicker, color = c.textOnPowder)
                Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                Text(label, style = OrbitTheme.type.titleSm, color = c.textOnPowder)
                if (delta != null) Text(delta, style = OrbitTheme.type.caption, color = c.textOnPowder)
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        factors.forEachIndexed { i, f ->
            val grow = remember { Animatable(if (reveal && on) 0f else 1f) }
            LaunchedEffect(reveal) {
                if (reveal && on) { delay(i * LogMotion.BAR_STAGGER.toLong()); grow.animateTo(1f, tween(LogMotion.SCORE / 2, easing = LogMotion.EaseOutCubic)) }
            }
            Row(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else OrbitTheme.spacing.sm)) {
                Text(f.label, style = OrbitTheme.type.label, color = c.textOnPowder, modifier = Modifier.weight(1f))
                Text(f.value, style = OrbitTheme.type.caption, color = c.textOnPowder)
            }
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            ProgressBar(f.fraction * grow.value, track = Color.White.copy(alpha = 0.55f), fill = c.textOnPowder, height = OrbitTheme.sizes.factorBar)
        }
    }
}

/** One floating bar: bed → wake for a day; null = no night logged (simply absent). */
data class SleepBar(val date: LocalDate, val bed: LocalDateTime?, val wake: LocalDateTime?, val confirmed: Boolean, val isToday: Boolean, val label: String)

/**
 * Floating bars on a 22:00 → 10:00 axis over the powder-wash target band (M8: bars grow from the
 * band centre, 40ms apart, today last). Unconfirmed nights draw at 40%.
 */
@Composable
fun WeekSleepChart(bars: List<SleepBar>, bandStart: Int, bandEnd: Int, axisLabels: List<String>, modifier: Modifier = Modifier, barWidth: androidx.compose.ui.unit.Dp = OrbitTheme.sizes.weekBar) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    val grow = bars.indices.map { i ->
        val a = remember(bars.size) { Animatable(if (on) 0f else 1f) }
        LaunchedEffect(bars.size) {
            if (on) { delay(i * LogMotion.WEEK_STAGGER.toLong()); a.animateTo(1f, tween(LogMotion.WEEK_BAR, easing = LogMotion.EaseOutCubic)) }
        }
        a
    }
    fun rel(m: Int): Float = (((m - 22 * 60) % 1440 + 1440) % 1440).toFloat().coerceAtMost(720f) / 720f
    val h = OrbitTheme.sizes.weekChartHeight
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        // Axis labels sit exactly on 22 / 02 / 06 / 10 (0, ⅓, ⅔, 1 of the plot height).
        Box(Modifier.height(h)) {
            axisLabels.forEachIndexed { i, l ->
                val frac = i / (axisLabels.size - 1f)
                Text(
                    l, style = OrbitTheme.type.caption, color = c.textMuted,
                    modifier = Modifier.align(Alignment.TopStart).offset(y = h * frac - OrbitTheme.spacing.sm + 2.dp),
                )
            }
        }
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(h)) {
                val bandTop = rel(bandStart) * size.height
                val bandBottom = rel(bandEnd) * size.height
                drawRoundRect(c.accentPowderWash, Offset(0f, bandTop), Size(size.width, bandBottom - bandTop), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                val col = size.width / bars.size.coerceAtLeast(1)
                val bw = barWidth.toPx()
                val mid = (bandTop + bandBottom) / 2
                bars.forEachIndexed { i, b ->
                    if (b.bed == null || b.wake == null) return@forEachIndexed
                    val top = rel(DialMath.minuteOfDay(b.bed)) * size.height
                    var bottom = rel(DialMath.minuteOfDay(b.wake)) * size.height
                    if (bottom < top) bottom = size.height
                    val g = grow[i].value
                    val t = mid + (top - mid) * g
                    val btm = mid + (bottom - mid) * g
                    val x = col * i + (col - bw) / 2
                    val color = (if (b.isToday) c.textPowder else c.accentPowder).copy(alpha = if (b.confirmed) 1f else 0.4f)
                    drawRoundRect(color, Offset(x, t), Size(bw, (btm - t).coerceAtLeast(bw)), androidx.compose.ui.geometry.CornerRadius(bw / 2))
                }
            }
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            Row(Modifier.fillMaxWidth()) {
                bars.forEach { b ->
                    Text(
                        b.label, style = OrbitTheme.type.caption, textAlign = TextAlign.Center,
                        color = if (b.isToday) c.textPrimary else c.textMuted, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Morning anchors: a small tile in a 3-column row. */
@Composable
fun MiniAnchorTile(name: String, status: String, icon: String, done: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val shape = OrbitTheme.shapes.lg
    Column(
        modifier
            .heightIn(min = OrbitTheme.sizes.miniTile)
            .clip(shape)
            .background(if (done) c.accentPowderWash else c.bgCard)
            .border(OrbitTheme.sizes.selectedBorder, if (done) c.accentPowder else Color.Transparent, shape)
            .combinedClickableCompat(onClick = onClick, role = androidx.compose.ui.semantics.Role.Checkbox)
            .padding(OrbitTheme.spacing.md),
    ) {
        Icon(OrbitIcons.logIcon(icon), null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(name, style = OrbitTheme.type.bodyStrong, color = c.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(status, style = OrbitTheme.type.caption, color = if (done) c.textPowder else c.textMuted)
    }
}

/** White card with a moon chip: the tonight tip (text only, never a notification). */
@Composable
fun TipCard(title: String, body: String?, modifier: Modifier = Modifier) {
    OrbitCard(modifier.fillMaxWidth()) {
        Row {
            IconTile(OrbitIcons.Moon)
            Spacer(Modifier.width(OrbitTheme.spacing.md))
            Column(Modifier.weight(1f)) {
                Text(title, style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary)
                if (body != null) {
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    Text(body, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                }
            }
        }
    }
}
