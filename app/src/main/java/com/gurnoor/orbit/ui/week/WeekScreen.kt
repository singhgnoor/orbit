package com.gurnoor.orbit.ui.week

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.DEFAULT_SESSION_MIN
import com.gurnoor.orbit.data.DayEvent
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.data.WeekDayState
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.data.minutes
import com.gurnoor.orbit.data.sizeIsGuess
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.GentleNote
import com.gurnoor.orbit.ui.calendar.UndoSnackbar
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.calendar.of
import com.gurnoor.orbit.ui.classes.TimeGridSheet
import com.gurnoor.orbit.ui.classes.TimeTile
import com.gurnoor.orbit.ui.classes.shortDay
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.evening.EveningSteps
import com.gurnoor.orbit.ui.rows
import com.gurnoor.orbit.ui.shape.hhmm
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

data class WeekActions(
    val onShow: (LocalDate) -> Unit = {},
    val onSet: () -> Unit = {},
    val onSameAsLastWeek: () -> Unit = {},
    val onSuggestAgain: () -> Unit = {},
    val onMoveTo: (WeekItem, LocalDate) -> Unit = { _, _ -> },
    val onPlace: (WeekItem, LocalDate, Span) -> Unit = { _, _, _ -> },
    val onOneFewer: (WeekItem) -> Unit = {},
    val onLetGo: (WeekItem) -> Unit = {},
    val onTimes: (Long, Int) -> Unit = { _, _ -> },
    val onSaveRhythm: (HabitEntity) -> Unit = {},
    val onPutAway: (HabitEntity) -> Unit = {},
    val onHandOver: (EverydayBlockEntity) -> Unit = {},
    val onAddMissing: () -> Unit = {},
    val onUndo: (suspend () -> Unit) -> Unit = {},
    val onAddThing: (String) -> Unit = {},
    val onToggleThing: (TaskEntity) -> Unit = {},
    val onAnyWeek: (TaskEntity) -> Unit = {},
    val onSkip: () -> Unit = {},
)

/** W1, wired. [onNext] = it's Sunday's step in the evening (W2), and where that goes on. */
@Composable
fun WeekEntry(vm: WeekViewModel, onNext: (() -> Unit)? = null) {
    val state by vm.ui.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    val ui = state ?: return
    WeekScreen(
        ui, vm.thisWeek,
        WeekActions(
            onShow = vm::show, onSet = { vm.set() }, onSameAsLastWeek = vm::sameAsLastWeek, onSuggestAgain = vm::suggestAgain,
            onMoveTo = vm::moveTo, onPlace = vm::place, onOneFewer = vm::oneFewer, onLetGo = vm::letGo, onTimes = vm::setTimes,
            onSaveRhythm = { vm.saveRhythm(it) }, onPutAway = { vm.putAway(it) }, onHandOver = { vm.handOver(it) },
            onAddMissing = vm::addMissing, onUndo = { vm.undo(it) },
            onAddThing = vm::addThing, onToggleThing = { vm.toggleThing(it) }, onAnyWeek = { vm.anyWeek(it) }, onSkip = vm::skip,
        ),
        onNext,
    )
}

/** A session in the hand: where the finger is, and where on the pill it was picked up. */
private data class Carry(val item: WeekItem, val pointer: Offset, val grab: Offset)

/** W1 · Your week: seven days, what's on them, and a place for each rhythm. */
@Composable
fun WeekScreen(ui: WeekUi, thisWeek: LocalDate, a: WeekActions, onNext: (() -> Unit)? = null) {
    val sp = OrbitTheme.spacing
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val list = rememberLazyListState()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var number by rememberSaveable { mutableStateOf<Long?>(null) }
    var rhythm by rememberSaveable { mutableStateOf<Long?>(null) }
    var thing by rememberSaveable { mutableStateOf("") }
    var carry by remember { mutableStateOf<Carry?>(null) }
    val rows = remember { mutableStateMapOf<LocalDate, Rect>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var bottomEdge by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(ui)
    val act by rememberUpdatedState(a)
    val snack by WeekSnack.state.collectAsStateWithLifecycle()

    fun dayUnder(p: Offset): LocalDate? = rows.entries.firstOrNull { p.y >= it.value.top && p.y < it.value.bottom }?.key
    val target = carry?.let { k -> dayUnder(k.pointer)?.takeIf { it in ui.days(k.item) } }
    LaunchedEffect(target) { if (target != null && target != carry?.item?.date) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }

    LaunchedEffect(Unit) { WeekSnack.dropOld() }

    // Near the top or bottom edge the list follows the finger.
    val held by rememberUpdatedState(carry)
    val edge = with(LocalDensity.current) { OrbitTheme.sizes.shapeEdge.toPx() }
    LaunchedEffect(carry != null) {
        while (held != null) {
            val y = held!!.pointer.y
            val dy = when {
                y < origin.y + edge -> -(origin.y + edge - y) / edge * 18f
                y > bottomEdge - edge -> (y - (bottomEdge - edge)) / edge * 18f
                else -> 0f
            }
            if (dy != 0f) list.scrollBy(dy)
            delay(16)
        }
    }

    OrbitScreen(
        Modifier.onGloballyPositioned { origin = it.positionInRoot(); bottomEdge = origin.y + it.size.height },
        state = list,
        showMenu = onNext == null,
        bottom = {
            UndoSnackbar(
                snack?.let { stringResource(it.text) }, onUndo = { snack?.undo?.let(a.onUndo); WeekSnack.state.value = null },
                onTimeout = { WeekSnack.state.value = null }, showUndo = snack?.undo != null, inset = false,
            )
            // The one orange thing, there only while something is dashed.
            if (ui.shown.isNotEmpty()) OrbitButton(
                stringResource(R.string.week_set), { haptics.performHapticFeedback(HapticFeedbackType.Confirm); a.onSet() },
                Modifier.fillMaxWidth().testTag("set-week"),
            )
            if (onNext != null) {
                if (ui.shown.isEmpty()) OrbitButton(stringResource(R.string.week_evening_next), onNext, Modifier.fillMaxWidth())
                else CalmLink(stringResource(R.string.week_evening_skip), { a.onSkip(); onNext() }, Modifier.fillMaxWidth())
            }
        },
        overlay = {
            carry?.let { k ->
                SessionPill(
                    k.item,
                    Modifier.offset { IntOffset((k.pointer.x - k.grab.x - origin.x).roundToInt(), (k.pointer.y - k.grab.y - origin.y).roundToInt()) }
                        .shadow(OrbitTheme.sizes.shapeLift, OrbitTheme.shapes.pill).clearAndSetSemantics { },
                )
            }
        },
    ) {
        if (onNext != null) item(key = "title") { EveningSteps(3, stringResource(R.string.week_evening_title), weekStep = true) }
        else item(key = "title") {
            Column {
                ScreenTitle(stringResource(R.string.week_range, shortDay(ui.state.start), shortDay(ui.state.start.plusDays(6))), stringResource(R.string.week_open))
                Spacer(Modifier.height(sp.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                    OrbitChip(stringResource(R.string.week_this), ui.state.start == thisWeek, { a.onShow(thisWeek) })
                    OrbitChip(stringResource(R.string.week_next), ui.state.start == thisWeek.plusWeeks(1), { a.onShow(thisWeek.plusWeeks(1)) })
                }
            }
        }
        weekBody(ui, a, target, carry?.item, onNumber = { number = it }, onAdd = { rhythm = 0L }) {
            Column(verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                ui.state.days.forEach { d ->
                    key(d.date) {
                        DayRow(d, ui, target == d.date && carry?.item?.date != d.date, Modifier.onGloballyPositioned { rows[d.date] = it.boundsInRoot() }) { item ->
                            CarriedPill(
                                item, ui, lifted = carry?.item?.key == item.key,
                                onTap = { editing = item.key },
                                onMoveTo = { a.onMoveTo(item, it) },
                                onLift = { p, g -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); carry = Carry(item, p, g) },
                                onDrag = { by -> carry = carry?.let { it.copy(pointer = it.pointer + by) } },
                                onDrop = {
                                    val k = carry
                                    carry = null
                                    val day = k?.let { dayUnder(it.pointer) }
                                    if (k != null && day != null && day != k.item.date && day in now.days(k.item)) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                        act.onMoveTo(k.item, day)
                                    }
                                },
                                onCancel = { if (carry?.item?.key == item.key) carry = null },
                            )
                        }
                    }
                }
            }
        }
        item(key = "things-header") {
            Column {
                SectionHeader(stringResource(if (ui.state.start.isAfter(ui.today)) R.string.week_things_next else R.string.week_things))
                Text(stringResource(R.string.week_things_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
            }
        }
        rows(ui.things, "thing", { it.id }) { t ->
            TaskRow(
                t.title, t.plannedFor?.let { Format.weekday(it) }, t.status == TaskStatus.DONE, { a.onToggleThing(t) },
                size = t.effectiveSize, sizeGuess = t.sizeIsGuess, sizeMinutes = t.minutes,
                trailing = if (t.status == TaskStatus.DONE) null else ({ TextAction(stringResource(R.string.week_things_any), { a.onAnyWeek(t) }, color = OrbitTheme.colors.textSecondary) }),
            )
        }
        item(key = "things-add") {
            OrbitTextField(
                thing, { thing = it }, stringResource(R.string.week_things_hint), fill = OrbitTheme.colors.bgCard, leadingIcon = OrbitIcons.Plus, focusBorder = true,
                onDone = { a.onAddThing(thing); thing = "" },
            )
        }
    }

    ui.items.values.flatten().firstOrNull { it.key == editing }?.let { item ->
        SessionSheet(item, ui, onDismiss = { editing = null }, a = a)
    }
    ui.lines.firstOrNull { it.rhythm.id == number }?.let { line ->
        NumberSheet(line, onDismiss = { number = null }, onPick = { a.onTimes(line.rhythm.id, it); number = null }, onEdit = { rhythm = line.rhythm.id; number = null })
    }
    rhythm?.let { id ->
        val h = ui.state.habits.firstOrNull { it.id == id } ?: HabitEntity(name = "", timesPerWeek = 3, sessionMin = DEFAULT_SESSION_MIN).takeIf { id == 0L }
        if (h != null) RhythmSheet(h, ui.everyday, onDismiss = { rhythm = null }, onSave = a.onSaveRhythm, onPutAway = a.onPutAway, onHandOver = a.onHandOver)
    }
}

/** Hero, notes and the seven days: the part W1 and Sunday's step share. */
private fun androidx.compose.foundation.lazy.LazyListScope.weekBody(
    ui: WeekUi, a: WeekActions, target: LocalDate?, lifted: WeekItem?, onNumber: (Long) -> Unit, onAdd: () -> Unit, days: @Composable () -> Unit,
) {
    item(key = "hero") { WeekHeroCard(ui, onNumber, onAdd) }
    if (ui.state.canWrite && ui.state.isSet && ui.state.onlyInOrbit > 0) item(key = "only-orbit") {
        GentleNote(
            pluralStringResource(R.plurals.week_only_orbit, ui.state.onlyInOrbit, ui.state.onlyInOrbit), stringResource(R.string.week_only_orbit_body),
            stringResource(R.string.week_only_orbit_action), a.onAddMissing,
        )
    }
    item(key = "days-header") {
        Column {
            val copy = ui.canCopy && !ui.drafted
            SectionHeader(
                stringResource(R.string.week_days),
                action = when { copy -> stringResource(R.string.week_same_as_last); ui.drafted && ui.shown.isNotEmpty() -> stringResource(R.string.week_suggest_again); else -> null },
                onAction = if (copy) a.onSameAsLastWeek else a.onSuggestAgain,
            )
            if (ui.shown.isNotEmpty()) Text(stringResource(R.string.week_dashed_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
    }
    // One item, so a day stays a place to drop on while the list scrolls under the finger.
    item(key = "days") { days() }
}

/** The one powder block: each rhythm and what its week holds. */
@Composable
private fun WeekHeroCard(ui: WeekUi, onNumber: (Long) -> Unit, onAdd: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    HeroCard(Modifier.fillMaxWidth()) {
        if (ui.lines.isEmpty()) {
            Text(stringResource(R.string.week_hero_empty), style = OrbitTheme.type.titleMd, color = c.textOnPowder)
            Spacer(Modifier.height(sp.xs))
            Text(stringResource(R.string.week_hero_empty_body), style = OrbitTheme.type.bodyMd, color = c.textOnPowder)
            Spacer(Modifier.height(sp.md))
            OrbitButton(stringResource(R.string.week_add_rhythm), onAdd, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
            return@HeroCard
        }
        Kicker(stringResource(R.string.week_hero_kicker), color = c.textOnPowder)
        Spacer(Modifier.height(sp.xs))
        ui.lines.forEach { l ->
            val line = when {
                l.rhythm.times == 0 && l.week.done == 0 && l.week.planned == 0 -> stringResource(R.string.week_not_this_week)
                else -> weekLine(l.week) ?: pluralStringResource(R.plurals.week_times, l.rhythm.times, l.rhythm.times)
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.sm)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.week_number_cd)) { onNumber(l.rhythm.id) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = sp.xxs)) {
                    Text(l.rhythm.name, style = OrbitTheme.type.titleSm, color = c.textOnPowder)
                    l.fit?.let { Text(pluralStringResource(R.plurals.week_fit, it, it), style = OrbitTheme.type.caption, color = c.textOnPowder) }
                }
                Spacer(Modifier.width(sp.sm))
                Text(line, style = OrbitTheme.type.monoNum, color = c.textOnPowder)
            }
        }
        Text(
            stringResource(R.string.week_add_another), style = OrbitTheme.type.label, color = c.textOnPowder,
            modifier = Modifier.clip(OrbitTheme.shapes.sm).clickable(role = Role.Button, onClick = onAdd).padding(vertical = sp.sm),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayRow(d: WeekDayState, ui: WeekUi, target: Boolean, modifier: Modifier, pill: @Composable (WeekItem) -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val past = d.date.isBefore(ui.today)
    val items = ui.items[d.date].orEmpty()
    val events = d.events.filter { it.session == null }
    OrbitCard(modifier.fillMaxWidth(), selected = target) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(if (past) 0.6f else 1f).semantics(mergeDescendants = true) {}) {
            Text(
                if (d.date == ui.today) stringResource(R.string.week_today) else Format.weekday(d.date),
                style = OrbitTheme.type.bodyStrong, color = c.textPrimary, modifier = Modifier.weight(1f),
            )
            val note = when {
                d.rest -> stringResource(R.string.rest_day)
                past || d.freeMinutes == null -> null
                d.freeMinutes < 30 -> stringResource(R.string.week_full_day)
                else -> stringResource(R.string.week_free_day, (d.freeMinutes / 60f).roundToInt().coerceAtLeast(1))
            }
            if (note != null) Text(note, style = OrbitTheme.type.caption, color = c.textSecondary)
            if (events.isNotEmpty()) {
                val n = pluralStringResource(R.plurals.week_things_cd, events.size, events.size)
                Spacer(Modifier.width(sp.xxs).semantics { contentDescription = n })
            }
        }
        if (events.isNotEmpty()) {
            Spacer(Modifier.height(sp.xs))
            DayStrip(events, Modifier.alpha(if (past) 0.6f else 1f))
        }
        d.allDay.firstOrNull()?.let {
            Spacer(Modifier.height(sp.xxs))
            Text(it.event.title, style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 1)
        }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(sp.xs))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                items.forEach { key(it.key) { pill(it) } }
            }
            items.firstOrNull { it.meets }?.let {
                Spacer(Modifier.height(sp.xxs))
                Text(stringResource(R.string.week_meets, it.rhythm.name), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }
    }
}

/** 07:00 to midnight as a thin line, with a bar for each thing on it. */
@Composable
private fun DayStrip(events: List<DayEvent>, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val s = OrbitTheme.sizes
    BoxWithConstraints(modifier.fillMaxWidth().height(s.factorBar).clip(OrbitTheme.shapes.pill).background(c.bgCardRaised).clearAndSetSemantics { }) {
        val from = STRIP_FROM
        val perMin = maxWidth / (STRIP_TO - from).toFloat()
        events.forEach { e ->
            val midnight = e.start.toLocalDate().atStartOfDay()
            val a = java.time.Duration.between(midnight, e.start.toLocalDateTime()).toMinutes().toInt().coerceIn(from, STRIP_TO)
            val b = java.time.Duration.between(midnight, e.end.toLocalDateTime()).toMinutes().toInt().coerceIn(from, STRIP_TO)
            if (b > a) Box(Modifier.offset(x = perMin * (a - from)).width(maxOf(perMin * (b - a), s.calendarBar)).height(s.factorBar).clip(OrbitTheme.shapes.pill).background(c.calendar.of(e)))
        }
    }
}

private const val STRIP_FROM = 7 * 60
private const val STRIP_TO = 24 * 60

/** "18:00 Gym". Dashed = only a suggestion; a check = done. */
@Composable
private fun SessionPill(item: WeekItem, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val s = OrbitTheme.sizes
    val dashed = item.kind == ItemKind.SUGGESTED
    val bg = when (item.kind) { ItemKind.SUGGESTED -> c.bgCard; ItemKind.PASSED -> c.bgCardRaised; else -> c.accentPowderWash }
    Row(
        modifier.heightIn(min = s.touchTarget - OrbitTheme.spacing.xs).clip(OrbitTheme.shapes.pill).background(bg)
            .then(if (dashed) Modifier.dashedBorder(c.accentMist, s.dashedStroke, s.touchTarget / 2, s.dashOn, s.dashOff) else Modifier)
            .padding(horizontal = OrbitTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.kind == ItemKind.DONE) {
            Icon(OrbitIcons.Check, null, tint = c.textPowder, modifier = Modifier.size(s.iconSm))
            Spacer(Modifier.width(OrbitTheme.spacing.xxs))
        }
        item.session?.takeIf { item.kind != ItemKind.DONE }?.let {
            Text(hhmm(it.span.start), style = OrbitTheme.type.monoNum, color = c.textSecondary)
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
        }
        Text(item.rhythm.name, style = OrbitTheme.type.label, color = if (item.kind == ItemKind.PASSED) c.textSecondary else c.textPrimary, maxLines = 1)
    }
}

/** A pill that can be picked up. With TalkBack each day it may go to is an action instead. */
@Composable
private fun CarriedPill(
    item: WeekItem, ui: WeekUi, lifted: Boolean, onTap: () -> Unit, onMoveTo: (LocalDate) -> Unit,
    onLift: (pointer: Offset, grab: Offset) -> Unit, onDrag: (Offset) -> Unit, onDrop: () -> Unit, onCancel: () -> Unit,
) {
    if (item.session == null || item.kind == ItemKind.DONE) { SessionPill(item); return }
    val ctx = LocalContext.current
    var at by remember { mutableStateOf(Offset.Zero) }
    val lift by rememberUpdatedState(onLift)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val cancel by rememberUpdatedState(onCancel)
    // Gone while it's held (scrolled away, or the week changed): a cancelled gesture says nothing, so let go here.
    DisposableEffect(item.key) { onDispose { cancel() } }
    val s = item.session
    val label = stringResource(
        if (item.kind == ItemKind.SUGGESTED) R.string.week_pill_suggested_cd else R.string.week_pill_cd,
        item.rhythm.name, Format.weekday(item.date), hhmm(s.span.start), ctx.longDuration(s.span.minutes.toLong()),
    )
    val moves = if (!item.movable) emptyList() else ui.days(item).filter { it != item.date }.map { it to stringResource(R.string.week_move_to, Format.weekday(it)) }
    SessionPill(
        item,
        Modifier.alpha(if (lifted) 0.3f else 1f).onGloballyPositioned { at = it.positionInRoot() }.testTag("session-${item.key}")
            .clip(OrbitTheme.shapes.pill).clickable(role = Role.Button, onClick = onTap)
            .then(
                if (!item.movable) Modifier else Modifier.pointerInput(item.key) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { lift(at + it, it) },
                        onDrag = { change, by -> change.consume(); drag(by) },
                        onDragEnd = { drop() }, onDragCancel = { cancel() },
                    )
                },
            )
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { onTap(); true }
                customActions = moves.map { (d, text) -> CustomAccessibilityAction(text) { onMoveTo(d); true } }
            },
    )
}

// ---------- sheets ----------

/** One session: day, time and length, or one fewer. For a day that went by: only "Let it go". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionSheet(item: WeekItem, ui: WeekUi, onDismiss: () -> Unit, a: WeekActions) {
    val s = item.session ?: return
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    var day by rememberSaveable { mutableLongStateOf(item.date.toEpochDay()) }
    var start by rememberSaveable { mutableIntStateOf(s.span.start) }
    var minutes by rememberSaveable { mutableIntStateOf(s.span.minutes) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    OrbitSheet(onDismiss) {
        Text(item.rhythm.name, style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Text(stringResource(R.string.week_session_line, Format.longDate(item.date), hhmm(s.span.start)), style = OrbitTheme.type.caption, color = c.textSecondary)
        if (!item.movable) {
            Spacer(Modifier.height(sp.lg))
            OrbitButton(stringResource(R.string.week_offer_let_go), { a.onLetGo(item); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
            CalmLink(stringResource(R.string.cal_sheet_not_now), onDismiss, Modifier.fillMaxWidth())
            return@OrbitSheet
        }
        Spacer(Modifier.height(sp.md))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
            ui.days(item).forEach { d -> OrbitChip(Format.weekday(d).take(3), d == date, { day = d.toEpochDay() }) }
        }
        Spacer(Modifier.height(sp.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(sp.sm), verticalAlignment = Alignment.CenterVertically) {
            TimeTile(stringResource(R.string.cal_edit_start), start, { picking = true }, Modifier.weight(1f))
            SessionLengthRow(minutes) { minutes = it }
        }
        val span = Span(start, start + minutes)
        if (ui.meets(item, date, span)) {
            val free = ui.timeOn(item, date, start, minutes)
            Spacer(Modifier.height(sp.sm))
            GentleNote(
                null, if (free != span) stringResource(R.string.week_note_free, hhmm(free.start)) else stringResource(R.string.week_note_meets),
                if (free != span) stringResource(R.string.cal_note_use, hhmm(free.start)) else null, { start = free.start },
            )
        }
        Spacer(Modifier.height(sp.lg))
        OrbitButton(stringResource(R.string.action_save), { a.onPlace(item, date, span); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        CalmLink(stringResource(R.string.week_one_fewer), { a.onOneFewer(item); onDismiss() }, Modifier.fillMaxWidth())
    }
    if (picking) TimeGridSheet(stringResource(R.string.cal_edit_start), start, { picking = false }) { start = it; picking = false }
}

/** "Only twice this week." The rhythm itself stays as it is. */
@Composable
private fun NumberSheet(line: RhythmLine, onDismiss: () -> Unit, onPick: (Int) -> Unit, onEdit: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    OrbitSheet(onDismiss) {
        Text(stringResource(R.string.week_number_title, line.rhythm.name), style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Text(pluralStringResource(R.plurals.week_number_caption, line.usual, line.usual), style = OrbitTheme.type.caption, color = c.textSecondary)
        Spacer(Modifier.height(sp.md))
        Row(horizontalArrangement = Arrangement.spacedBy(sp.xxs)) {
            (1..7).forEach { n -> OrbitChip("$n", line.rhythm.times == n, { onPick(n) }, Modifier.weight(1f), large = true) }
        }
        Spacer(Modifier.height(sp.sm))
        OrbitChip(stringResource(R.string.week_not_this_week), line.rhythm.times == 0, { onPick(0) }, Modifier.fillMaxWidth(), large = true)
        Spacer(Modifier.height(sp.sm))
        CalmLink(stringResource(R.string.week_change_rhythm), onEdit, Modifier.fillMaxWidth())
    }
}
