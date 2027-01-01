package com.gurnoor.orbit.ui.week

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DEFAULT_SESSION_MIN
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.daysMask
import com.gurnoor.orbit.data.isWeekly
import com.gurnoor.orbit.domain.PartOfDay
import com.gurnoor.orbit.domain.RhythmWeek
import com.gurnoor.orbit.ui.calendar.GentleNote
import com.gurnoor.orbit.ui.calendar.UndoSnackbar
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.classes.DayToggles
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The line shown after a change to the week, on whichever screen is open then. */
object WeekSnack {
    data class Msg(val text: Int, val undo: (suspend () -> Unit)?) { val at: Long = System.currentTimeMillis() }
    val state = MutableStateFlow<Msg?>(null)
    /** A line about something done a while ago on another screen has nothing to say here. */
    fun dropOld() { if (state.value?.let { System.currentTimeMillis() - it.at > 5_000 } == true) state.value = null }
}

// Changes to a rhythm run in the app's scope, so leaving the screen never stops one halfway.

fun AppContainer.saveRhythm(h: HabitEntity) = scope.launch {
    val r = week.saveRhythm(h)
    if (r.removed) WeekSnack.state.value = WeekSnack.Msg(R.string.week_snack_daily) { week.undo(r.undo) }
    else if (!r.onCalendar) WeekSnack.state.value = WeekSnack.Msg(R.string.week_snack_trouble, null)
}

fun AppContainer.putRhythmAway(h: HabitEntity) = scope.launch {
    val r = week.putAway(h)
    WeekSnack.state.value = WeekSnack.Msg(R.string.week_snack_away) { week.undo(r.undo) }
}

fun AppContainer.handOver(b: EverydayBlockEntity) = scope.launch {
    val r = week.handOver(b)
    WeekSnack.state.value = WeekSnack.Msg(R.string.week_snack_handed) { week.undo(r.undo) }
}

/** [WeekSnack] at the bottom of a screen without a bottom area of its own. */
@Composable
fun WeekSnackbar(onUndo: (suspend () -> Unit) -> Unit) {
    val snack by WeekSnack.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { WeekSnack.dropOld() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        UndoSnackbar(
            snack?.let { stringResource(it.text) }, onUndo = { snack?.undo?.let(onUndo); WeekSnack.state.value = null },
            onTimeout = { WeekSnack.state.value = null }, showUndo = snack?.undo != null,
        )
    }
}

/** A session's length: a quarter of an hour to four hours. */
object SessionLength {
    const val MIN = 15
    const val MAX = 4 * 60
    fun step(minutes: Int, by: Int): Int = (minutes + by).coerceIn(MIN, MAX)
}

/** "2 done · 1 planned". Only what's there; null when there's nothing yet. */
@Composable
fun weekLine(w: RhythmWeek): String? = listOfNotNull(
    w.done.takeIf { it > 0 }?.let { stringResource(R.string.week_done, it) },
    w.planned.takeIf { it > 0 }?.let { stringResource(R.string.week_planned, it) },
).joinToString(" · ").ifBlank { null }

/** What a rhythm's tile says under its name. */
@Composable
fun rhythmCaption(h: HabitEntity): String {
    val n = h.timesPerWeek ?: return h.scheduleCaption
    val ctx = LocalContext.current
    return pluralStringResource(R.plurals.week_times, n, n) + " · " + ctx.longDuration((h.sessionMin ?: DEFAULT_SESSION_MIN).toLong())
}

@Composable
fun partLabel(p: PartOfDay): String = stringResource(
    when (p) {
        PartOfDay.MORNING -> R.string.week_part_morning
        PartOfDay.AFTERNOON -> R.string.week_part_afternoon
        PartOfDay.EVENING -> R.string.week_part_evening
        PartOfDay.ANY -> R.string.week_part_any
    },
)

/** −  1 h  + */
@Composable
fun SessionLengthRow(minutes: Int, onChange: (Int) -> Unit) {
    val ctx = LocalContext.current
    val less = stringResource(R.string.week_shorter_cd)
    val more = stringResource(R.string.week_longer_cd)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
        OrbitChip("−", false, { onChange(SessionLength.step(minutes, -15)) }, Modifier.semantics { contentDescription = less }, large = true)
        Text(ctx.longDuration(minutes.toLong()), style = OrbitTheme.type.monoMd, color = OrbitTheme.colors.textPrimary)
        OrbitChip("+", false, { onChange(SessionLength.step(minutes, 15)) }, Modifier.semantics { contentDescription = more }, large = true)
    }
}

/**
 * The one sheet a rhythm is edited in, from Log's Week view and from "Choose your anchors" (§3).
 * [everyday]: the everyday blocks that are on, to offer handing one of the same name over.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RhythmSheet(
    habit: HabitEntity,
    everyday: List<EverydayBlockEntity>,
    onDismiss: () -> Unit,
    onSave: (HabitEntity) -> Unit,
    onPutAway: (HabitEntity) -> Unit,
    onHandOver: (EverydayBlockEntity) -> Unit,
) {
    val sp = OrbitTheme.spacing
    var name by rememberSaveable { mutableStateOf(habit.name) }
    var schedule by rememberSaveable { mutableStateOf(habit.scheduleCaption) }
    var weekly by rememberSaveable { mutableStateOf(habit.isWeekly) }
    var times by rememberSaveable { mutableIntStateOf(habit.timesPerWeek ?: 3) }
    var minutes by rememberSaveable { mutableIntStateOf(habit.sessionMin ?: DEFAULT_SESSION_MIN) }
    var part by rememberSaveable { mutableStateOf(PartOfDay.entries.firstOrNull { it.from == habit.windowStart && it.to == habit.windowEnd } ?: PartOfDay.ANY) }
    var days by rememberSaveable { mutableIntStateOf(habit.preferredDays ?: 0) }
    OrbitSheet(onDismiss = onDismiss) {
        // The fields scroll, so Save stays in reach with the keyboard open or larger text.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.habit_edit_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(sp.md))
            OrbitTextField(name, { name = it }, stringResource(R.string.habit_name_hint), focusBorder = true)
            Spacer(Modifier.height(sp.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                OrbitChip(stringResource(R.string.week_every_day), !weekly, { weekly = false }, Modifier.weight(1f), large = true)
                OrbitChip(stringResource(R.string.week_times_a_week), weekly, { weekly = true }, Modifier.weight(1f), large = true)
            }
            if (!weekly) {
                Spacer(Modifier.height(sp.sm))
                OrbitTextField(schedule, { schedule = it }, stringResource(R.string.habit_schedule_hint), focusBorder = true)
            } else {
                Label(R.string.week_how_often)
                Row(horizontalArrangement = Arrangement.spacedBy(sp.xxs)) {
                    (1..7).forEach { n -> OrbitChip("$n", times == n, { times = n }, Modifier.weight(1f), large = true) }
                }
                Label(R.string.week_how_long)
                SessionLengthRow(minutes) { minutes = it }
                Label(R.string.week_when)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                    PartOfDay.entries.forEach { p -> OrbitChip(partLabel(p), part == p, { part = p }) }
                }
                Label(R.string.week_favourite_days)
                DayToggles((1..7).filter { (days shr (it - 1)) and 1 == 1 }.toSet(), { days = daysMask(it) })
                everyday.firstOrNull { it.enabled && it.name.trim().equals(name.trim(), ignoreCase = true) }?.let { b ->
                    GentleNote(
                        stringResource(R.string.week_twice_title, b.name), stringResource(R.string.week_twice_body), stringResource(R.string.week_twice_action),
                        { onHandOver(b) }, Modifier.padding(top = sp.md),
                    )
                }
            }
        }
        Spacer(Modifier.height(sp.lg))
        OrbitButton(stringResource(R.string.action_save), {
            if (name.isNotBlank()) onSave(
                // Everything else it holds (kind, target, icon, place in the list) stays.
                if (weekly) habit.copy(name = name.trim(), timesPerWeek = times, sessionMin = minutes, windowStart = part.from, windowEnd = part.to, preferredDays = days.takeIf { it != 0 })
                else habit.copy(name = name.trim(), scheduleCaption = schedule.trim(), timesPerWeek = null),
            )
            onDismiss()
        }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
        if (habit.id != 0L) CalmLink(stringResource(R.string.habit_archive), { onPutAway(habit); onDismiss() }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Label(res: Int) {
    Spacer(Modifier.height(OrbitTheme.spacing.md))
    Text(stringResource(res), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
}
