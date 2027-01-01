package com.gurnoor.orbit.ui.screens.log

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.HabitKind
import com.gurnoor.orbit.domain.LogMode
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.components.AnchorTile
import com.gurnoor.orbit.ui.components.AnchorTileState
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.DayRing
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.LogMotion
import com.gurnoor.orbit.ui.components.MoodOrbs
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ReasonChip
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.SkyStrip
import com.gurnoor.orbit.ui.components.motion
import com.gurnoor.orbit.ui.components.starLeavesHere
import com.gurnoor.orbit.ui.shape.hhmm
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.ui.week.rhythmCaption
import com.gurnoor.orbit.ui.week.weekLine
import kotlinx.coroutines.delay

data class LogActions(
    val onMode: (LogMode) -> Unit = {},
    val onTap: (AnchorUi) -> Unit = {},
    val onStep: (AnchorUi, Int) -> Unit = { _, _ -> },
    val onUndo: (AnchorUi) -> Unit = {},
    val onMood: (Mood?) -> Unit = {},
    val onReason: (String) -> Unit = {},
    val onRenameReason: (String, String) -> Unit = { _, _ -> },
    val onRemoveReason: (String) -> Unit = {},
    val onNote: (String) -> Unit = {},
    val onSeal: () -> Unit = {},
    val onUnseal: () -> Unit = {},
    val onEditAnchors: () -> Unit = {},
    val onMonth: () -> Unit = {},
    val shouldShimmer: (AnchorUi) -> Boolean = { false },
)

/** Mode chips under the title: Morning · Evening · Week (DAILY_LOG_SPEC §6.1). */
fun LazyListScope.modeChips(mode: LogMode?, week: Boolean, onMode: (LogMode) -> Unit, onWeek: () -> Unit) {
    item(key = "mode-chips") {
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            OrbitChip(stringResource(R.string.log_mode_morning), !week && mode == LogMode.MORNING, onClick = { onMode(LogMode.MORNING) })
            OrbitChip(stringResource(R.string.log_mode_evening), !week && mode != LogMode.MORNING, onClick = { onMode(LogMode.EVENING) })
            OrbitChip(stringResource(R.string.log_mode_week), week, onClick = onWeek)
        }
    }
}

/** L1 · Close the day (`33:472`). DAY mode drops the Seal button and the sky caption. */
@Composable
fun EveningLog(ui: LogUi, pop: XpPop?, a: LogActions, onWeek: () -> Unit, onLookBack: (() -> Unit)? = null) {
    val evening = ui.mode == LogMode.EVENING
    val day = Format.weekday(ui.today)
    var undoFor by remember { mutableStateOf<Long?>(null) }
    var stepper by rememberSaveable { mutableStateOf<Long?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }

    val tiles: @Composable (List<AnchorUi>) -> Unit = { list ->
        Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
            list.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                    pair.forEach { an ->
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            val counted = an.habit.target > 1
                            AnchorTile(
                                s = tileState(an, ui.cfHandleMissing),
                                onTap = {
                                    if (counted) stepper = if (stepper == an.habit.id) null else an.habit.id
                                    else a.onTap(an)
                                },
                                onLongPress = if (an.day.autoDone || (an.habit.kind.isAuto && an.day.done)) ({ undoFor = an.habit.id }) else null,
                                modifier = Modifier.fillMaxHeight().testTag("anchor-${an.habit.name}"),
                                shimmer = remember(an.habit.id, an.day.autoDone) { a.shouldShimmer(an) },
                                stepperOpen = stepper == an.habit.id,
                                onStep = { n -> a.onStep(an, n) },
                                xpPop = pop?.takeIf { it.habitId == an.habit.id }?.amount,
                                stateDone = stringResource(R.string.log_state_done),
                                stateOpen = stringResource(R.string.log_state_open),
                                undoLabel = stringResource(R.string.log_undo_today),
                            )
                            DropdownMenu(
                                expanded = undoFor == an.habit.id,
                                onDismissRequest = { undoFor = null },
                                containerColor = OrbitTheme.colors.bgCard,
                                shape = OrbitTheme.shapes.md,
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(stringResource(R.string.log_undo_today), style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary)
                                            Text(stringResource(R.string.log_undo_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                                        }
                                    },
                                    onClick = { undoFor = null; a.onUndo(an) },
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    OrbitScreen {
        item(key = "header") {
            Column(Modifier.padding(top = OrbitTheme.spacing.xs)) {
                Kicker(stringResource(if (evening) R.string.log_kicker_close else R.string.log_kicker_day, day))
                Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                Text(stringResource(R.string.log_title), style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary)
            }
        }
        modeChips(ui.mode, false, a.onMode, onWeek)
        // Orbit 3 · One evening: Look back lives in its step 1 (§7).
        if (evening && onLookBack != null) item(key = "look-back") {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(OrbitTheme.colors.bgCard)
                    .clickable(onClick = onLookBack).padding(OrbitTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.evening_title_1), style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.log_look_back), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPowder)
            }
        }
        item(key = "hero") { DayHero(ui) }
        item(key = "anchors-header") {
            SectionHeader(stringResource(R.string.log_anchors_header), action = stringResource(R.string.action_edit), onAction = a.onEditAnchors)
        }
        item(key = "anchors") {
            if (ui.loaded && ui.anchors.isEmpty()) {
                Column {
                    Text(stringResource(R.string.log_anchors_empty), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
                    CalmLink(stringResource(R.string.log_add_anchor), a.onEditAnchors)
                }
            }
            tiles(ui.anchors)
        }
        if (ui.also.isNotEmpty()) item(key = "also") {
            Column {
                SectionHeader(stringResource(R.string.week_also))
                Text(stringResource(R.string.week_also_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                tiles(ui.also)
            }
        }
        item(key = "mood") { MoodCard(ui, a, onRename = { renaming = it }) }
        item(key = "sky-header") {
            SectionHeader(
                stringResource(R.string.log_sky_header, Format.monthName(ui.today)),
                action = stringResource(R.string.log_sky_month), onAction = a.onMonth,
            )
        }
        item(key = "sky") {
            SkyStrip(
                ui.strip, ui.today,
                caption = if (evening) stringResource(R.string.log_sky_caption) else null,
                todayModifier = Modifier.starLeavesHere(),
            )
        }
        if (evening) {
            item(key = "seal") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    if (!ui.sealed) {
                        OrbitButton(stringResource(R.string.log_seal), onClick = a.onSeal, modifier = Modifier.fillMaxWidth().testTag("seal"))
                        Spacer(Modifier.height(OrbitTheme.spacing.sm))
                        Text(
                            stringResource(R.string.log_seal_caption), style = OrbitTheme.type.caption,
                            color = OrbitTheme.colors.textMuted, textAlign = TextAlign.Center,
                        )
                    } else {
                        CalmLink(stringResource(R.string.log_sealed_undo), a.onUnseal)
                    }
                }
            }
        }
    }

    renaming?.let { r ->
        RenameSheet(r, onDismiss = { renaming = null }, onSave = { a.onRenameReason(r, it); renaming = null }, onRemove = { a.onRemoveReason(r); renaming = null })
    }
}

@Composable
private fun tileState(an: AnchorUi, cfHandleMissing: Boolean): AnchorTileState {
    val h = an.habit
    val counted = h.target > 1
    val ctx = LocalContext.current
    val detail = when {
        !counted && an.weekly?.session != null -> an.weekly.session.let { stringResource(R.string.week_session_line, hhmm(it.start), ctx.longDuration(it.minutes.toLong())) }
        !counted && an.weekly != null -> weekLine(an.weekly.week) ?: rhythmCaption(h)
        !counted -> h.scheduleCaption
        an.day.effective > h.target -> stringResource(R.string.log_count_over, an.day.effective, h.unit ?: "")
        else -> stringResource(R.string.log_count_of, an.day.effective, h.target, h.unit ?: "")
    }
    val status = when {
        an.day.autoDone -> when (h.kind) {
            HabitKind.AUTO_CODEFORCES -> stringResource(R.string.log_auto_codeforces)
            HabitKind.AUTO_PLAN -> an.autoAt?.let { stringResource(R.string.log_auto_plan_at, Format.time(it)) } ?: stringResource(R.string.log_done)
            HabitKind.AUTO_DUMP_CLEARED -> stringResource(R.string.log_auto_dump)
            HabitKind.AUTO_STEPS -> stringResource(R.string.log_auto_health)
            HabitKind.AUTO_NO_PHONE_MORNING, HabitKind.AUTO_SCREEN_OFF -> stringResource(R.string.log_auto_screen)
            HabitKind.AUTO_FOCUS_BLOCK -> stringResource(R.string.log_auto_calendar)
            HabitKind.AUTO_MOOD_NOTE -> stringResource(R.string.log_auto_mood)
            HabitKind.MANUAL -> stringResource(R.string.log_done)
        }
        an.day.done -> an.manualAt?.let { stringResource(R.string.log_done_at, Format.time(it)) } ?: stringResource(R.string.log_done)
        h.kind == HabitKind.AUTO_CODEFORCES && cfHandleMissing -> stringResource(R.string.log_cf_add_handle)
        else -> stringResource(R.string.log_tap_when_done)
    }
    return AnchorTileState(h.name, detail, status, h.icon, an.day.done, an.day.autoDone, h.target, an.day.effective)
}

/** The one powder block: DayRing + an adaptive line. */
@Composable
private fun DayHero(ui: LogUi) {
    val total = ui.counted.size
    val done = ui.doneCount
    val autoNames = ui.counted.filter { it.day.autoDone }.map {
        if (it.habit.kind == HabitKind.AUTO_PLAN) stringResource(R.string.log_the_plan) else it.habit.name
    }
    val title = stringResource(
        when {
            total > 0 && done == total -> R.string.log_hero_full
            done * 2 >= total && done > 0 -> R.string.log_hero_nearly
            done > 0 -> R.string.log_hero_some
            else -> R.string.log_hero_none
        },
    )
    val body = when {
        total > 0 && done == total -> stringResource(R.string.log_body_full)
        done == 0 -> stringResource(R.string.log_body_none)
        autoNames.isEmpty() -> stringResource(R.string.log_body_rest)
        autoNames.size == 1 -> stringResource(R.string.log_body_auto_one, autoNames[0])
        else -> stringResource(
            R.string.log_body_auto_many,
            stringResource(R.string.log_and, autoNames.dropLast(1).joinToString(", "), autoNames.last()),
        )
    }
    HeroCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DayRing(ui.counted.map { it.day.done }, label = stringResource(R.string.log_ring_label))
            Spacer(Modifier.width(OrbitTheme.spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(title, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textOnPowder)
                Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                Text(body, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textOnPowder)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodCard(ui: LogUi, a: LogActions, onRename: (String) -> Unit) {
    val on = LocalAnimationsOn.current
    val mood = ui.mood?.mood
    var note by rememberSaveable(ui.loaded) { mutableStateOf(ui.mood?.note ?: "") }
    LaunchedEffect(ui.mood?.note) { if (ui.mood?.note != null && note.isEmpty()) note = ui.mood.note }
    OrbitCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(OrbitTheme.spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.log_mood_title), style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.log_one_tap), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textMuted)
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        MoodOrbs(mood, a.onMood)
        AnimatedVisibility(
            visible = mood != null,
            enter = expandVertically(motion(on, LogMotion.FADE)) + fadeIn(motion(on, LogMotion.FADE)),
            exit = shrinkVertically(motion(on, LogMotion.FADE)) + fadeOut(motion(on, LogMotion.FADE)),
        ) {
            Column {
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                Text(stringResource(R.string.log_shaped), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs),
                ) {
                    ui.reasons.forEachIndexed { i, r ->
                        StaggerIn(i) {
                            ReasonChip(r, ui.mood?.reasons?.contains(r) == true, onClick = { a.onReason(r) }, onLongClick = { onRename(r) })
                        }
                    }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                OrbitTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = stringResource(R.string.log_note_hint),
                    onDone = { a.onNote(note) },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused && note != (ui.mood?.note ?: "")) a.onNote(note) },
                )
            }
        }
    }
}

/** Chips stagger in 30ms apart (M4). */
@Composable
private fun StaggerIn(index: Int, content: @Composable () -> Unit) {
    val on = LocalAnimationsOn.current
    var shown by remember { mutableStateOf(!on) }
    LaunchedEffect(Unit) { if (on) { delay(index * LogMotion.CHIP_STAGGER.toLong()); shown = true } }
    val alpha = androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, tween(LogMotion.FADE), label = "chipIn")
    Box(Modifier.graphicsLayer { this.alpha = alpha.value }) { content() }
}

@Composable
private fun RenameSheet(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit, onRemove: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(current) }
    OrbitSheet(onDismiss) {
        Text(stringResource(R.string.log_rename_title), style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(text, { text = it.take(24) }, placeholder = current, onDone = { onSave(text) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitButton(stringResource(R.string.log_rename_save), onClick = { onSave(text) }, modifier = Modifier.fillMaxWidth())
        CalmLink(stringResource(R.string.log_rename_remove), onRemove, Modifier.fillMaxWidth())
    }
}
