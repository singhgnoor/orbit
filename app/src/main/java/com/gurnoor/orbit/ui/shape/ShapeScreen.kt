package com.gurnoor.orbit.ui.shape

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ShapeMath
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.ui.calendar.ColourSwatchRow
import com.gurnoor.orbit.ui.calendar.calendarDot
import com.gurnoor.orbit.ui.calendar.colourName
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.SizeMark
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.components.sizeName
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

// ---------- formatting ----------

fun hhmm(m: Int): String { val x = Math.floorMod(m, 1440); return "%02d:%02d".format(x / 60, x % 60) }

/** "1 h 30 m", "45 m", "3 h". */
fun hm(min: Int): String {
    val h = min / 60; val m = min % 60
    return when { h == 0 -> "$m m"; m == 0 -> "$h h"; else -> "$h h $m m" }
}

/** "90 min" style for chips (§5.1: each chip shows the minutes). */
fun minLabel(min: Int): String = "$min min"

/** What's being dragged. Coordinates are in the root. */
private data class Drag(
    val key: String,
    val title: String,
    val lengthMin: Int,
    val kind: Kind,
    val grabDyPx: Float,
    val pointer: Offset,
    val originalStart: Int?,
) {
    enum class Kind { TASK, EVERYDAY }
}

@Composable
fun ShapeScreen(vm: ShapeViewModel, onDone: () -> Unit, onEveryday: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val undo by vm.undo.collectAsStateWithLifecycle()
    val shift by vm.shift.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val s = OrbitTheme.sizes
    val sp = OrbitTheme.spacing
    val density = LocalDensity.current
    val view = LocalView.current
    val pxPerMin = with(density) { s.shapeHour.toPx() } / 60f
    val dpPerMin: Dp = s.shapeHour / 60f
    val scroll = rememberScrollState()

    var selected by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var contentTop by remember { mutableFloatStateOf(0f) }
    var viewportTop by remember { mutableFloatStateOf(0f) }
    var viewportBottom by remember { mutableFloatStateOf(0f) }
    var trayTop by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var lastTick by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var quickSheet by remember { mutableStateOf(false) }
    var exact by remember { mutableStateOf<BlockItem?>(null) }

    fun minuteAt(pointerY: Float, grab: Float): Int = ShapeMath.DAY_FROM + ((pointerY - grab - contentTop) / pxPerMin).roundToInt()
    val overTray: Boolean = drag?.let { it.pointer.y > trayTop } == true
    val dragStart: Int? = drag?.let { ShapeMath.snap(minuteAt(it.pointer.y, it.grabDyPx)).coerceIn(ShapeMath.DAY_FROM, ShapeMath.DAY_TO - ShapeMath.STEP) }

    // Opens at now (today) or at the first event (tomorrow).
    LaunchedEffect(ui.loaded) {
        if (!ui.loaded) return@LaunchedEffect
        val target = if (ui.isToday) ui.nowMin - 60 else (ui.fixed.map { it.span.start } + ui.blocks.map { it.span.start }).minOrNull()?.minus(30) ?: (9 * 60)
        scroll.scrollTo(((target - ShapeMath.DAY_FROM).coerceAtLeast(0) * pxPerMin).roundToInt())
    }
    // A tick on every quarter hour while dragging.
    LaunchedEffect(dragStart) {
        if (dragStart != null && lastTick != Int.MIN_VALUE && dragStart != lastTick) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        lastTick = dragStart ?: Int.MIN_VALUE
    }
    // Auto-scroll near the top and bottom edges.
    val dragNow by rememberUpdatedState(drag)
    LaunchedEffect(drag != null) {
        val edge = with(density) { s.shapeEdge.toPx() }
        while (dragNow != null) {
            val y = dragNow!!.pointer.y
            val bottom = minOf(viewportBottom, trayTop)
            val dy = when {
                y < viewportTop + edge -> -((viewportTop + edge - y) / edge * 18f)
                y > bottom - edge && y < trayTop -> ((y - (bottom - edge)) / edge * 18f)
                else -> 0f
            }
            if (dy != 0f) scroll.scrollBy(dy)
            kotlinx.coroutines.delay(16)
        }
    }

    fun startDrag(key: String, title: String, len: Int, kind: Drag.Kind, pointer: Offset, grab: Float, original: Int?) {
        selected = null
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        drag = Drag(key, title, len, kind, grab, pointer, original)
    }

    fun endDrag() {
        val d = drag ?: return
        drag = null
        val start = ShapeMath.snap(minuteAt(d.pointer.y, d.grabDyPx)).coerceIn(ShapeMath.DAY_FROM, ShapeMath.DAY_TO - ShapeMath.STEP)
        if (d.pointer.y > trayTop) {
            // Back to the tray: the time goes, the task stays. An everyday block is off for today.
            if (d.kind == Drag.Kind.EVERYDAY) vm.skipEveryday(d.key.removePrefix("everyday:").toLong())
            else if (d.originalStart != null) vm.backToTray(d.key)
            return
        }
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (d.kind == Drag.Kind.EVERYDAY) vm.moveEveryday(d.key.removePrefix("everyday:").toLong(), start)
        else vm.drop(d.key, start)
    }

    Box(Modifier.fillMaxSize().background(c.bgBase)) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Column(Modifier.padding(horizontal = sp.screen).padding(top = sp.md)) {
                val day = "${ui.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${ui.date.dayOfMonth} ${ui.date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}".uppercase()
                Kicker(if (ui.isToday) stringResource(R.string.shape_kicker_today, day) else day)
                Spacer(Modifier.height(sp.xs))
                Text(stringResource(if (shift != null) R.string.shift_title else R.string.shape_title), style = OrbitTheme.type.titleLg, color = c.textPrimary)
                Spacer(Modifier.height(sp.md))
                if (shift != null) ShiftHero() else ShapeHero(ui, dragging = drag != null)
                if (!ui.canWrite && ui.loaded) {
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(R.string.shape_local_only), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
            Spacer(Modifier.height(sp.sm))
            // ---------- the day ----------
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .onGloballyPositioned { val p = it.positionInRoot().y; viewportTop = p; viewportBottom = p + it.size.height },
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().height(dpPerMin * (ShapeMath.DAY_TO - ShapeMath.DAY_FROM) + sp.xl)
                            .padding(horizontal = sp.screen)
                            .onGloballyPositioned { contentTop = it.positionInRoot().y },
                    ) {
                        val axis = s.timelineAxis
                        val laneWidth = maxWidth - axis
                        fun y(m: Int): Dp = dpPerMin * (m - ShapeMath.DAY_FROM)
                        // Hours.
                        for (hh in 7..23) {
                            val top = y(hh * 60)
                            Box(Modifier.offset(y = top).padding(start = axis).fillMaxWidth().height(s.hairline).background(c.lineHairline))
                            Text(
                                "%02d:00".format(hh), style = OrbitTheme.type.mono11, color = c.textSecondary,
                                modifier = Modifier.offset(y = top - sp.xs).clearAndSetSemantics { },
                            )
                        }
                        // Side by side when things overlap (TimelineLayout): fixed + everyday + blocks.
                        val all: List<Pair<String, Span>> = ui.fixed.map { it.key to it.span } +
                            ui.everyday.map { "everyday:${it.blockId}" to it.span } +
                            ui.blocks.filter { it.key != drag?.key }.map { it.key to it.span }
                        val lanes = com.gurnoor.orbit.domain.TimelineLayout.place(
                            all.map { com.gurnoor.orbit.domain.TimelineLayout.Span(it.second.start.toFloat(), it.second.end.toFloat()) },
                            minMinutes = 15f,
                        )
                        val laneOf = all.mapIndexed { i, p -> p.first to lanes[i] }.toMap()
                        fun place(key: String, span: Span): Modifier {
                            val l = laneOf[key]
                            val w = if (l?.lanes == 2) laneWidth / 2 else laneWidth
                            val x = axis + if (l?.lane == 1) laneWidth / 2 else 0.dp
                            return Modifier.offset(x = x, y = y(span.start)).width(w - s.timelineGap).height(dpPerMin * maxOf(15, span.minutes) - s.timelineGap)
                        }
                        ui.fixed.forEach { f ->
                            FixedBlock(f, place(f.key, f.span))
                        }
                        ui.everyday.forEach { e ->
                            val curE by androidx.compose.runtime.rememberUpdatedState(e)
                            val key = "everyday:${e.blockId}"
                            var pos by remember(key) { mutableStateOf(Offset.Zero) }
                            EverydayBlockView(
                                e,
                                place(key, e.span).onGloballyPositioned { pos = it.positionInRoot() }
                                    .pointerInput(key) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { o -> startDrag(key, curE.name, curE.span.minutes, Drag.Kind.EVERYDAY, pos + o, o.y, curE.span.start) },
                                            onDrag = { ch, a -> ch.consume(); drag = drag?.copy(pointer = drag!!.pointer + a) },
                                            onDragEnd = { endDrag() }, onDragCancel = { drag = null },
                                        )
                                    },
                                onSkip = { vm.skipEveryday(e.blockId) },
                            )
                        }
                        // The dragged block stays composed (hidden) so its own gesture keeps running.
                        ui.blocks.forEach { b ->
                            // Gestures are keyed by block, so they read the latest block through this.
                            val cur by androidx.compose.runtime.rememberUpdatedState(b)
                            var pos by remember(b.key) { mutableStateOf(Offset.Zero) }
                            var resizePx by remember(b.key) { mutableFloatStateOf(0f) }
                            val liveLen = (b.span.minutes + (resizePx / pxPerMin)).roundToInt().let { ShapeMath.clampLength(ShapeMath.snap(it)) }
                            val shown = if (resizePx != 0f) Span(b.span.start, b.span.start + liveLen) else b.span
                            OrbitBlock(
                                b, shown, selected = selected == b.key,
                                modifier = place(b.key, shown).onGloballyPositioned { pos = it.positionInRoot() }
                                    .alpha(if (drag?.key == b.key) 0f else 1f)
                                    .pointerInput(b.key) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { o -> startDrag(cur.key, cur.title, cur.span.minutes, Drag.Kind.TASK, pos + o, o.y, cur.span.start) },
                                            onDrag = { ch, a -> ch.consume(); drag = drag?.copy(pointer = drag!!.pointer + a) },
                                            onDragEnd = { endDrag() }, onDragCancel = { drag = null },
                                        )
                                    },
                                onTap = { if (b.isQuick) quickSheet = true else selected = if (selected == b.key) null else b.key },
                                handle = Modifier.pointerInput(b.key) {
                                    detectVerticalDragGestures(
                                        onDragStart = { resizePx = 0f },
                                        onVerticalDrag = { ch, dy ->
                                            ch.consume()
                                            fun len() = (cur.span.minutes + (resizePx / pxPerMin)).roundToInt().let { ShapeMath.clampLength(ShapeMath.snap(it)) }
                                            val before = len()
                                            resizePx += dy
                                            if (len() != before) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        },
                                        onDragEnd = {
                                            val len = (cur.span.minutes + (resizePx / pxPerMin)).roundToInt().let { ShapeMath.clampLength(ShapeMath.snap(it)) }
                                            vm.resize(cur.key, len); resizePx = 0f
                                        },
                                        onDragCancel = { resizePx = 0f },
                                    )
                                },
                                a11y = listOf(
                                    CustomAccessibilityAction(stringResource(R.string.shape_a11y_earlier)) { vm.nudge(b.key, -15); true },
                                    CustomAccessibilityAction(stringResource(R.string.shape_a11y_later)) { vm.nudge(b.key, 15); true },
                                    CustomAccessibilityAction(stringResource(R.string.shape_a11y_longer)) { vm.nudgeLength(b.key, 15); true },
                                    CustomAccessibilityAction(stringResource(R.string.shape_a11y_shorter)) { vm.nudgeLength(b.key, -15); true },
                                    CustomAccessibilityAction(stringResource(R.string.shape_act_tray)) { vm.backToTray(b.key); true },
                                ),
                            )
                        }
                        // Where it will land (dashed), while dragging over the day.
                        if (drag != null && dragStart != null && !overTray) {
                            val d = drag!!
                            Box(
                                Modifier.offset(x = axis, y = y(dragStart)).width(laneWidth - s.timelineGap).height(dpPerMin * d.lengthMin - s.timelineGap)
                                    .dashed(c.accentMist, OrbitTheme.sizes.dashedStroke),
                            )
                        }
                        // Shift preview: dashed blocks where they'd go.
                        shift?.let { p ->
                            p.result.moves.forEach { (id, span) ->
                                val key = p.titles[id] ?: return@forEach
                                val b = ui.blocks.firstOrNull { it.key == key } ?: return@forEach
                                Box(
                                    Modifier.offset(x = axis, y = y(span.start)).width(laneWidth - s.timelineGap).height(dpPerMin * span.minutes - s.timelineGap)
                                        .clip(OrbitTheme.shapes.md).background(c.bgCard).dashed(c.accentMist, OrbitTheme.sizes.dashedStroke)
                                        .padding(horizontal = sp.sm, vertical = sp.xs),
                                ) {
                                    Row(Modifier.fillMaxWidth()) {
                                        Text(if (b.isQuick) pluralQuick(b.quick.size) else b.title, style = OrbitTheme.type.label, color = c.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(hhmm(span.start), style = OrbitTheme.type.monoNum, color = c.textSecondary)
                                    }
                                    Text(
                                        stringResource(R.string.shift_was, hhmm(b.span.start), hm(b.span.minutes)), style = OrbitTheme.type.caption, color = c.textSecondary,
                                        modifier = Modifier.padding(top = sp.lg),
                                    )
                                }
                            }
                        }
                        // Now line (today).
                        if (ui.isToday && ui.nowMin in ShapeMath.DAY_FROM until ShapeMath.DAY_TO) {
                            Box(Modifier.offset(x = axis - OrbitTheme.sizes.nowDot / 2, y = y(ui.nowMin) - OrbitTheme.sizes.nowDot / 2)) {
                                Box(Modifier.size(OrbitTheme.sizes.nowDot).clip(CircleShape).background(c.textPowder))
                            }
                            Box(Modifier.offset(x = axis, y = y(ui.nowMin)).width(laneWidth).height(OrbitTheme.sizes.nowLine).background(c.textPowder))
                        }
                    }
                }
            }
            // ---------- the tray ----------
            Box(Modifier.fillMaxWidth().onGloballyPositioned { trayTop = it.positionInRoot().y }) {
                Tray(
                    ui = ui, vm = vm, selected = ui.blocks.firstOrNull { it.key == selected }, shift = shift,
                    onDone = onDone, onEveryday = onEveryday,
                    onStartDrag = { item, pointer, grab -> startDrag(item.key, item.title, item.minutes, Drag.Kind.TASK, pointer, grab, null) },
                    onDrag = { a -> drag = drag?.copy(pointer = drag!!.pointer + a) },
                    onEndDrag = { endDrag() }, onCancelDrag = { drag = null },
                    onDeselect = { selected = null },
                    onExact = { exact = it },
                    onOpenQuick = { quickSheet = true },
                    hidden = drag != null,
                )
                // While dragging the tray collapses into a drop target.
                androidx.compose.animation.AnimatedVisibility(drag != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.matchParentSize()) {
                    Box(
                        Modifier.fillMaxSize().clip(OrbitTheme.shapes.sheet).background(if (overTray) c.accentPowderWash else c.bgCard),
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(R.string.shape_tray_drop), style = OrbitTheme.type.bodyMd, color = c.textSecondary) }
                }
            }
        }

        // The lifted block follows the finger at its real height, with a live time label.
        drag?.let { d ->
            val start = dragStart ?: d.originalStart ?: ShapeMath.DAY_FROM
            val top = with(density) { (d.pointer.y - d.grabDyPx).toDp() }
            Column(Modifier.offset(y = top - sp.xxl).padding(start = sp.screen + s.timelineAxis + sp.xs, end = sp.screen)) {
                if (!overTray) {
                    Text(
                        "${hhmm(start)} – ${hhmm(start + d.lengthMin)}", style = OrbitTheme.type.monoNum, color = c.bgCard,
                        modifier = Modifier.align(Alignment.End).clip(OrbitTheme.shapes.pill).background(c.textPrimary)
                            .padding(horizontal = sp.sm, vertical = sp.xxs),
                    )
                } else Spacer(Modifier.height(sp.lg))
                Spacer(Modifier.height(sp.xxs))
                Box(
                    Modifier.fillMaxWidth().height(dpPerMin * d.lengthMin).rotate(s.shapeTilt)
                        .shadow(s.shapeLift, OrbitTheme.shapes.md)
                        .clip(OrbitTheme.shapes.md).background(c.accentPowderWash)
                        .border(s.selectedBorder, c.textPowder, OrbitTheme.shapes.md),
                ) {
                    Box(Modifier.width(s.calendarBar).fillMaxSize().background(c.calendar.forKey(ui.blocks.firstOrNull { it.key == d.key }?.colour?.key) ?: c.calendar.sage))
                    Row(Modifier.padding(start = sp.sm, end = sp.sm, top = sp.xs)) {
                        Column(Modifier.weight(1f)) {
                            Text(d.title.ifEmpty { stringResource(R.string.shape_quick_ones_event) }, style = OrbitTheme.type.label, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(hm(d.lengthMin), style = OrbitTheme.type.caption, color = c.textSecondary)
                        }
                        Text(hhmm(start), style = OrbitTheme.type.monoNum, color = c.textSecondary)
                    }
                }
            }
        }

        // Undo, at the bottom, above everything.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            com.gurnoor.orbit.ui.calendar.UndoSnackbar(
                undo?.let { u -> stringResource(if (u.message == R.string.shape_snack_placed && !ui.canWrite) R.string.shape_snack_placed_local else u.message) },
                onUndo = vm::undoLast, onTimeout = vm::undoGone,
                modifier = Modifier.padding(bottom = sp.xxxl * 3),
            )
        }
    }

    if (quickSheet) {
        val quick = ui.blocks.firstOrNull { it.isQuick }?.quick ?: ui.tray.firstOrNull { it.isQuick }?.let { emptyList() } ?: emptyList()
        QuickOnesSheet(quick, onToggle = { vm.complete(it) }, onDismiss = { quickSheet = false },
            onTray = ui.blocks.firstOrNull { it.isQuick }?.let { b -> { vm.backToTray(b.key); quickSheet = false } },
            colour = ui.blocks.firstOrNull { it.isQuick }?.colour,
            onColour = { col -> ui.blocks.firstOrNull { it.isQuick }?.let { vm.setColour(it.key, col) } })
    }
    exact?.let { b ->
        com.gurnoor.orbit.ui.calendar.BlockSheet(
            com.gurnoor.orbit.ui.calendar.BlockRequest(0, b.title, b.span.start, b.span.minutes, timed = !b.local, ownRef = b.key),
            day = null,
            onDismiss = { exact = null },
            onSave = { start, len -> vm.setExact(b.key, start, len); exact = null },
            onRemove = { vm.backToTray(b.key); exact = null },
        )
    }
}

@Composable
private fun pluralQuick(n: Int): String = stringResource(R.string.shape_quick_ones, n)

@Composable
private fun ShapeHero(ui: ShapeUi, dragging: Boolean) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.accentPowder).padding(sp.md)) {
        Text(
            if (ui.overfull) stringResource(R.string.shape_hero_overfull) else stringResource(R.string.shape_hero, hm(ui.placedMinutes), hm(ui.openMinutes)),
            style = OrbitTheme.type.titleSm, color = c.textOnPowder,
        )
        Spacer(Modifier.height(sp.sm))
        val total = maxOf(1, maxOf(ui.freeMinutes, ui.placedMinutes))
        Bar(listOf(ui.placedMinutes.toFloat() / total to c.textOnPowder))
        Spacer(Modifier.height(sp.sm))
        Text(stringResource(if (dragging) R.string.shape_hero_dragging else R.string.shape_hero_caption), style = OrbitTheme.type.caption, color = c.textOnPowder)
    }
}

@Composable
private fun ShiftHero() {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.accentPowder).padding(sp.md)) {
        Text(stringResource(R.string.shift_hero), style = OrbitTheme.type.titleSm, color = c.textOnPowder)
        Spacer(Modifier.height(sp.sm))
        Bar(listOf(0.33f to c.textOnPowder, 0.33f to c.textPowder))
        Spacer(Modifier.height(sp.sm))
        Text(stringResource(R.string.shift_caption), style = OrbitTheme.type.caption, color = c.textOnPowder)
    }
}

/** A calm progress bar: segments on a light track. */
@Composable
private fun Bar(parts: List<Pair<Float, Color>>) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().height(OrbitTheme.sizes.shapeHeroBar).clip(OrbitTheme.shapes.pill).background(c.accentPowderWash)) {
        parts.forEach { (f, col) -> if (f > 0f) Box(Modifier.weight(f.coerceIn(0.001f, 1f)).fillMaxSize().background(col)) }
        val rest = 1f - parts.sumOf { it.first.toDouble() }.toFloat()
        if (rest > 0.001f) Spacer(Modifier.weight(rest))
    }
}

@Composable
private fun FixedBlock(f: FixedItem, modifier: Modifier) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val bar = c.calendar.forKey(f.colorKey) ?: Color(f.displayColor)
    Box(
        modifier.clip(OrbitTheme.shapes.md).background(c.bgCardRaised)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.width(OrbitTheme.sizes.calendarBar).fillMaxSize().background(bar))
        // Short blocks centre their one line, so a 15-minute block never clips its title.
        val short = f.span.minutes < 30
        Column(Modifier.align(if (short) Alignment.CenterStart else Alignment.TopStart).padding(horizontal = sp.sm).then(if (short) Modifier else Modifier.padding(top = sp.xs))) {
            Row {
                Text(f.title, style = OrbitTheme.type.label, color = c.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hhmm(f.span.start), style = OrbitTheme.type.monoNum, color = c.textSecondary)
            }
            if (f.span.minutes >= 45) Text(stringResource(R.string.shape_fixed_sub), style = OrbitTheme.type.caption, color = c.textSecondary)
        }
    }
}

@Composable
private fun EverydayBlockView(e: EverydayItem, modifier: Modifier, onSkip: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val skip = stringResource(R.string.shape_a11y_skip_today)
    Box(
        modifier.clip(OrbitTheme.shapes.md).background(c.lineHairline)
            .semantics(mergeDescendants = true) { customActions = listOf(CustomAccessibilityAction(skip) { onSkip(); true }) },
    ) {
        Column(Modifier.padding(horizontal = sp.sm, vertical = sp.xs)) {
            Row {
                Text(e.name, style = OrbitTheme.type.label, color = c.textSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hhmm(e.span.start), style = OrbitTheme.type.monoNum, color = c.textSecondary)
            }
            if (e.span.minutes >= 40) Text(stringResource(R.string.shape_everyday_sub, hhmm(e.window.start), hhmm(e.window.end)), style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun OrbitBlock(
    b: BlockItem,
    span: Span,
    selected: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
    handle: Modifier,
    a11y: List<CustomAccessibilityAction>,
) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val s = OrbitTheme.sizes
    val title = if (b.isQuick) pluralQuick(b.quick.size) else b.title
    val desc = stringResource(R.string.shape_a11y_block, title, hhmm(span.start), hhmm(span.end))
    Box(modifier) {
        Box(
            Modifier.fillMaxSize().clip(OrbitTheme.shapes.md).background(if (b.done) c.bgCard else c.accentPowderWash)
                .then(if (selected) Modifier.border(s.selectedBorder, c.textPowder, OrbitTheme.shapes.md) else Modifier)
                .clickable(onClick = onTap)
                .semantics(mergeDescendants = true) { contentDescription = desc; customActions = a11y },
        ) {
            Box(Modifier.width(s.calendarBar).fillMaxSize().background(c.calendar.forKey(b.colour.key) ?: c.calendar.sage))
            val short = span.minutes < 30
            Column(Modifier.align(if (short) Alignment.CenterStart else Alignment.TopStart).padding(horizontal = sp.sm).then(if (short) Modifier else Modifier.padding(top = sp.xs))) {
                Row {
                    Text(
                        title, style = OrbitTheme.type.label, color = if (b.done) c.textDone else c.textPrimary,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(hhmm(span.start), style = OrbitTheme.type.monoNum, color = c.textSecondary)
                }
                if (span.minutes >= 45) {
                    Text(
                        if (selected) stringResource(R.string.shape_selected_sub, hm(span.minutes)) else hm(span.minutes),
                        style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 2,
                    )
                }
            }
        }
        if (selected && !b.isQuick) {
            // The bottom handle: pull to stretch, 15 min to 8 h.
            Box(
                Modifier.align(Alignment.BottomCenter).offset(y = s.shapeHandleHit / 2 - s.shapeHandleHeight / 2)
                    .size(width = s.shapeHandleWidth * 2, height = s.shapeHandleHit).then(handle),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(s.shapeHandleWidth, s.shapeHandleHeight).clip(OrbitTheme.shapes.pill).background(c.textPowder),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(s.shapeHandleBar, s.hairline * 2).background(c.bgCard)) }
            }
        }
    }
}

@Composable
private fun Tray(
    ui: ShapeUi,
    vm: ShapeViewModel,
    selected: BlockItem?,
    shift: ShiftPreview?,
    onDone: () -> Unit,
    onEveryday: () -> Unit,
    onStartDrag: (TrayItem, Offset, Float) -> Unit,
    onDrag: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onDeselect: () -> Unit,
    onExact: (BlockItem) -> Unit,
    onOpenQuick: () -> Unit,
    hidden: Boolean,
) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val s = OrbitTheme.sizes
    Column(
        Modifier.fillMaxWidth().shadow(sp.xs, OrbitTheme.shapes.sheet).clip(OrbitTheme.shapes.sheet).background(c.bgCard)
            .padding(horizontal = sp.screen).padding(top = sp.xs),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).size(s.sheetHandleWidth, s.sheetHandleHeight).clip(OrbitTheme.shapes.pill).background(c.lineHairline))
        Spacer(Modifier.height(sp.md))
        when {
            shift != null -> ShiftTray(ui, shift, vm)
            selected != null -> {
                Text(if (selected.isQuick) pluralQuick(selected.quick.size) else selected.title, style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${hhmm(selected.span.start)} – ${hhmm(selected.span.end)}", style = OrbitTheme.type.monoNum, color = c.textSecondary)
                // P4 · Block quiet: only on a finished Deep block, only on tap, never a score.
                val quiet by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null, selected.key, selected.done) {
                    value = if (selected.done && selected.task?.effectiveSize == com.gurnoor.orbit.domain.TaskSize.DEEP) vm.blockQuiet(selected.span) else null
                }
                quiet?.let { (away, pickups) ->
                    Text(
                        stringResource(R.string.block_quiet, hm(selected.span.minutes), hm(away), androidx.compose.ui.res.pluralStringResource(R.plurals.pickups, pickups, pickups)),
                        style = OrbitTheme.type.caption, color = c.textSecondary,
                    )
                }
                Spacer(Modifier.height(sp.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                    selected.task?.let { t ->
                        com.gurnoor.orbit.ui.components.OrbitChip(stringResource(R.string.shape_act_done), false, { vm.complete(t); onDeselect() }, Modifier.weight(1f), large = true)
                    }
                    com.gurnoor.orbit.ui.components.OrbitChip(stringResource(R.string.shape_act_exact), false, { onExact(selected) }, Modifier.weight(1f), large = true)
                    com.gurnoor.orbit.ui.components.OrbitChip(stringResource(R.string.shape_act_tray), false, { vm.backToTray(selected.key); onDeselect() }, Modifier.weight(1f), large = true)
                }
                Spacer(Modifier.height(sp.sm))
                BlockColours(selected.colour) { vm.setColour(selected.key, it) }
                Spacer(Modifier.height(sp.sm))
                OrbitButton(stringResource(R.string.shape_done), onDone, Modifier.fillMaxWidth())
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.shape_tray_title), style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.shape_tray_hint), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
                Spacer(Modifier.height(sp.sm))
                if (ui.tray.isEmpty()) {
                    Text(stringResource(R.string.shape_tray_empty), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState(), enabled = !hidden), horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
                        ui.tray.forEach { item ->
                            TrayChip(item, onStartDrag, onDrag, onEndDrag, onCancelDrag, onPlace = { vm.placeNextFree(item.key) }, onOpenQuick = onOpenQuick)
                        }
                    }
                }
                if (!ui.hasEveryday) {
                    CalmLink(stringResource(R.string.shape_everyday_link), onEveryday, Modifier.fillMaxWidth())
                } else Spacer(Modifier.height(sp.md))
                OrbitButton(stringResource(R.string.shape_done), onDone, Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(sp.md))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun ShiftTray(ui: ShapeUi, shift: ShiftPreview, vm: ShapeViewModel) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val waiting = shift.result.tray.mapNotNull { id -> shift.titles[id]?.let { k -> ui.blocks.firstOrNull { it.key == k } } }
    if (shift.result.nothing) {
        Text(stringResource(R.string.shift_nothing), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
        Spacer(Modifier.height(sp.md))
        OrbitButton(stringResource(R.string.shift_leave), vm::cancelShift, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        return
    }
    if (waiting.isNotEmpty()) {
        Text(stringResource(if (waiting.size == 1) R.string.shift_wait_title else R.string.shift_wait_title_n), style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary)
        Spacer(Modifier.height(sp.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val b = waiting.first()
            Row(
                Modifier.width(OrbitTheme.sizes.shapeTrayChip).heightIn(min = OrbitTheme.sizes.shapeTrayChipHeight).clip(OrbitTheme.shapes.lg).background(c.accentPowderWash).padding(sp.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                b.task?.let { SizeMark(it.size ?: com.gurnoor.orbit.domain.TaskSize.MEDIUM) }
                Spacer(Modifier.width(sp.xs))
                Column {
                    Text(if (b.isQuick) pluralQuick(b.quick.size) else b.task?.title ?: b.title, style = OrbitTheme.type.label, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(minLabel(b.span.minutes), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
            Spacer(Modifier.width(sp.sm))
            Text(stringResource(if (waiting.size == 1) R.string.shift_wait_body else R.string.shift_wait_body_n), style = OrbitTheme.type.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(sp.md))
    }
    OrbitButton(stringResource(R.string.shift_move), vm::applyShift, Modifier.fillMaxWidth())
    CalmLink(stringResource(R.string.shift_leave), vm::cancelShift, Modifier.fillMaxWidth())
}

@Composable
private fun TrayChip(
    item: TrayItem,
    onStartDrag: (TrayItem, Offset, Float) -> Unit,
    onDrag: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onPlace: () -> Unit,
    onOpenQuick: () -> Unit,
) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val density = LocalDensity.current
    var pos by remember { mutableStateOf(Offset.Zero) }
    val curItem by androidx.compose.runtime.rememberUpdatedState(item)
    val title = if (item.isQuick) pluralQuick(item.quickCount) else item.title
    val meta = listOfNotNull(minLabel(item.minutes), if (item.bigThree) stringResource(R.string.shape_big3) else null).joinToString(" · ")
    val place = stringResource(R.string.shape_a11y_place)
    val sizeText = sizeName(item.size)
    val grabPx = with(density) { OrbitTheme.sizes.shapeGrab.toPx() }
    Row(
        Modifier.width(OrbitTheme.sizes.shapeTrayChip).heightIn(min = OrbitTheme.sizes.shapeTrayChipHeight)
            .clip(OrbitTheme.shapes.lg).background(c.accentPowderWash)
            .onGloballyPositioned { pos = it.positionInRoot() }
            .pointerInput(item.key) {
                detectDragGesturesAfterLongPress(
                    // Lift at the block's real height, held near its top.
                    onDragStart = { o -> onStartDrag(curItem, pos + o, grabPx) },
                    onDrag = { ch, a -> ch.consume(); onDrag(a) },
                    onDragEnd = onEndDrag, onDragCancel = onCancelDrag,
                )
            }
            .clickable { if (item.isQuick) onOpenQuick() }
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $sizeText, $meta"
                customActions = listOf(CustomAccessibilityAction(place) { onPlace(); true })
            }
            .padding(sp.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SizeMark(item.size, guess = item.task?.size == null)
        Spacer(Modifier.width(sp.xs))
        Column {
            Text(title, style = OrbitTheme.type.label, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(meta, style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 1)
        }
    }
}


@Composable
private fun QuickOnesSheet(quick: List<TaskEntity>, onToggle: (TaskEntity) -> Unit, onDismiss: () -> Unit, onTray: (() -> Unit)?, colour: CalColour? = null, onColour: (CalColour) -> Unit = {}) {
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.quick_sheet_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Text(stringResource(R.string.quick_sheet_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
            quick.forEach { t ->
                TaskRow(t.title, null, t.status == TaskStatus.DONE, { onToggle(t) }, size = com.gurnoor.orbit.domain.TaskSize.QUICK)
            }
        }
        // Only once the block is on the day.
        if (colour != null) {
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            BlockColours(colour, onColour)
        }
        if (onTray != null) CalmLink(stringResource(R.string.shape_act_tray), onTray, Modifier.fillMaxWidth())
    }
}

/** A dashed rounded outline: dashed still means "not real yet". */
@Composable
private fun Modifier.dashed(color: Color, width: Dp): Modifier {
    val s = OrbitTheme.sizes
    return drawBehind {
        drawRoundRect(
            color, style = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(s.dashOn.toPx(), s.dashOff.toPx()))),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(s.shapeCorner.toPx()),
        )
    }
}

/** The block's colour, one tap. The same seven as everywhere else in Orbit (never red). */
@Composable
private fun BlockColours(selected: CalColour, onPick: (CalColour) -> Unit) {
    val names = CalColour.entries.associateWith { colourName(it) }
    ColourSwatchRow(selected, onPick, { names.getValue(it) })
}
