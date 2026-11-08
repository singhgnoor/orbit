package com.gurnoor.orbit.ui.screens.plan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.PlanSizing
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.IconTile
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.MonoChip
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.gurnoor.orbit.data.Big3Slot
import com.gurnoor.orbit.data.PlannedDay
import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.ui.calendar.DayMode
import com.gurnoor.orbit.ui.calendar.YourDayCard
import com.gurnoor.orbit.ui.calendar.YourDayHeader
import com.gurnoor.orbit.ui.calendar.big3SlotLine
import com.gurnoor.orbit.ui.calendar.openCalendarAt
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.screens.settings.TimeSheet
import java.time.LocalDate

/** Calendar summary for the plan date, or null when calendar access isn't granted. (Widget/legacy.) */
data class PlanCalendar(val count: Int, val firstAt: String?)

/** Calendar callbacks for C3 (CALENDAR_SPEC 6.4). */
data class PlanDayActions(
    val onAcceptBig3: (Int) -> Unit = {},
    val onScheduleAt: (Int, Int) -> Unit = { _, _ -> },
    val onRemoveTime: (Int) -> Unit = {},
    val onAddContest: (ContestFeed.Contest) -> Unit = {},
    val onDismissContest: (ContestFeed.Contest) -> Unit = {},
)

@Composable
fun PlanScreen(
    ui: PlanUi,
    day: PlannedDay?,
    today: LocalDate,
    onEnergy: (Energy) -> Unit,
    onCapture: (String) -> Unit,
    onFinishEmptyHead: () -> Unit,
    onToggle: (Candidate) -> Unit,
    onClearSlot: (Int) -> Unit,
    onAddNew: (String) -> Unit,
    onSet: () -> Unit,
    onNotTonight: () -> Unit,
    dayActions: PlanDayActions = PlanDayActions(),
    canWrite: Boolean = false,
) {
    val size = ui.size
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var slotMenu by remember { mutableStateOf<Int?>(null) }
    var timeFor by remember { mutableStateOf<Int?>(null) }
    var contestMenu by remember { mutableStateOf<ContestFeed.Contest?>(null) }
    val accept: (Int) -> Unit = { i -> haptics.performHapticFeedback(HapticFeedbackType.Confirm); dayActions.onAcceptBig3(i) }
    val big3Slots = ui.slots.mapIndexedNotNull { i, cand -> cand?.let { Big3Slot(i, it.task?.id, it.title) } }
    OrbitScreen(
        bottom = {
            OrbitButton(
                text = stringResource(if (ui.forToday) R.string.plan_cta_today else R.string.plan_cta),
                onClick = onSet,
                modifier = Modifier.fillMaxWidth(),
                enabled = ui.ready,
            ) {
                MonoChip(
                    stringResource(R.string.xp_plus, com.gurnoor.orbit.domain.XpRules.PLAN_SET),
                    background = OrbitTheme.colors.bgCard,
                    color = OrbitTheme.colors.textPrimary,
                )
                Spacer(Modifier.width(OrbitTheme.spacing.xs))
                Icon(OrbitIcons.ArrowRight, null, tint = OrbitTheme.colors.textOnRacing, modifier = Modifier.size(OrbitTheme.sizes.icon))
            }
            if (!ui.forToday) {
                CalmLink(stringResource(R.string.plan_not_tonight), onNotTonight, Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
            }
        },
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = OrbitTheme.spacing.xs)) {
                IconTile(if (ui.forToday) OrbitIcons.Sun else OrbitIcons.Moon, Modifier.size(OrbitTheme.sizes.iconTile + OrbitTheme.spacing.sm))
                Spacer(Modifier.width(OrbitTheme.spacing.md))
                Column {
                    Kicker(stringResource(if (ui.forToday) R.string.plan_kicker_today else R.string.plan_kicker))
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    Text(
                        stringResource(if (ui.forToday) R.string.plan_title_today else R.string.plan_title),
                        style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary,
                    )
                }
            }
        }

        item(key = "energy") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(if (ui.forToday) R.string.energy_question_today else R.string.energy_question),
                    style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary,
                )
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                    listOf(Energy.LIGHT to R.string.energy_light, Energy.STEADY to R.string.energy_steady, Energy.FULL to R.string.energy_full)
                        .forEach { (e, label) ->
                            OrbitChip(stringResource(label), ui.energy == e, { onEnergy(e) }, Modifier.weight(1f), large = true)
                        }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                Text(
                    stringResource(
                        when (ui.energy) {
                            Energy.LIGHT -> R.string.energy_caption_light
                            Energy.STEADY -> R.string.energy_caption_steady
                            Energy.FULL -> R.string.energy_caption_full
                        },
                    ),
                    style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                )
            }
        }

        if (day != null) {
            item(key = "day-header") {
                YourDayHeader(DayMode.PLAN, ui.date) {
                    ctx.openCalendarAt(day.dayStart.toInstant().toEpochMilli() + 5 * 3_600_000L)
                }
            }
            item(key = "day") {
                val cal = OrbitTheme.colors.calendar
                YourDayCard(
                    day = day,
                    mode = DayMode.PLAN,
                    slots = big3Slots,
                    big3Colour = cal.sage,
                    contestColour = cal.grape,
                    onAcceptBig3 = accept,
                    onAddContest = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); dayActions.onAddContest(it) },
                    onContestMenu = { contestMenu = it },
                )
            }
        }

        item(key = "steps") { StepBar(ui.step) }

        item(key = "emptyhead") {
            AnimatedVisibility(ui.step == 1, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                EmptyHeadCard(onCapture, onFinishEmptyHead)
            }
        }

        item(key = "slots") {
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm), modifier = Modifier.fillMaxWidth()) {
                for (i in 0 until size.total) {
                    Box(Modifier.weight(1f)) {
                        SlotTile(
                            index = i,
                            candidate = ui.slots.getOrNull(i),
                            optional = PlanSizing.isOptional(ui.energy, i),
                            onClear = { onClearSlot(i) },
                            timeLine = big3SlotLine(day, i),
                            onTimeLine = { accept(i) },
                            onLongPress = if (canWrite && day != null && ui.slots.getOrNull(i) != null) ({ slotMenu = i }) else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        DropdownMenu(
                            expanded = slotMenu == i,
                            onDismissRequest = { slotMenu = null },
                            containerColor = OrbitTheme.colors.bgCard,
                            shape = OrbitTheme.shapes.md,
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.cal_slot_give_time), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary) },
                                onClick = {
                                    slotMenu = null
                                    if (day?.big3Suggestions?.containsKey(i) == true && day.big3Times[i] == null) accept(i) else timeFor = i
                                },
                            )
                            if (day?.big3Times?.containsKey(i) == true) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.cal_slot_remove_time), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary) },
                                    onClick = { slotMenu = null; dayActions.onRemoveTime(i) },
                                )
                            }
                        }
                    }
                }
                // Keep tiles the same width as a three-slot row, so Light/Full don't stretch oddly.
                if (size.total < 3) Spacer(Modifier.weight((3 - size.total).toFloat()))
            }
        }

        item(key = "cand-header") {
            if (ui.candidates.isEmpty()) {
                SectionHeader(stringResource(R.string.candidates_header_short))
            } else {
                SectionHeader(
                    stringResource(R.string.candidates_header_short),
                    action = pluralStringResource(R.plurals.candidates_count, ui.candidates.size, ui.candidates.size),
                    onAction = {},
                )
            }
        }

        if (ui.candidates.isEmpty()) {
            item(key = "cand-empty") {
                Text(stringResource(R.string.candidates_empty), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
        }
        if (ui.candidates.isNotEmpty()) {
            item(key = "cand-list") {
                Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
                    ui.candidates.forEach { cand ->
                        key(cand.key) {
                            val picked = cand.key in ui.pickedKeys
                            TaskRow(
                                title = cand.title,
                                meta = candidateMeta(cand, today),
                                done = false,
                                onToggle = { onToggle(cand) },
                                onClick = { onToggle(cand) },
                                tag = cand.task?.priority?.let { stringResource(R.string.tag_priority, it) }
                                    ?: cand.dump?.let { stringResource(R.string.tag_todo) },
                                checked = picked,
                            )
                        }
                    }
                }
            }
        }

        item(key = "new") { NewCandidateField(onAddNew) }

    }

    timeFor?.let { i ->
        val initial = day?.big3Times?.get(i)?.start?.let { it.hour * 60 + it.minute }
            ?: day?.big3Suggestions?.get(i)?.start?.let { it.hour * 60 + it.minute } ?: (17 * 60)
        TimeSheet(stringResource(R.string.cal_pick_time), initial, onDismiss = { timeFor = null }, onSave = { m ->
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            dayActions.onScheduleAt(i, m)
            timeFor = null
        }, stepMinutes = 15)
    }
    contestMenu?.let { contest ->
        OrbitSheet(onDismiss = { contestMenu = null }) {
            Text(contest.name, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(
                stringResource(R.string.cal_contest_not_this),
                onClick = { dayActions.onDismissContest(contest); contestMenu = null },
                modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Secondary,
            )
            CalmLink(stringResource(R.string.cal_sheet_not_now), { contestMenu = null }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun candidateMeta(c: Candidate, today: LocalDate): String {
    val ctx = LocalContext.current
    c.dump?.let { return Format.dumpAge(ctx, it.createdAt, today) }
    val t = c.task ?: return ""
    val parts = buildList {
        when (t.source) {
            TaskSource.DUMP -> add(Format.dumpAge(ctx, t.createdAt, today))
            TaskSource.NOTION -> add(t.context ?: stringResource(R.string.task_meta_notion))
            else -> t.context?.let(::add)
        }
        if (t.carriedFrom != null && t.source != TaskSource.DUMP) add(stringResource(R.string.task_meta_from_earlier))
        t.dueAt?.let { add(stringResource(R.string.task_meta_due, Format.longDate(it.toLocalDate()).substringBefore(","))) }
    }
    return parts.joinToString(" · ").ifBlank { stringResource(R.string.candidate_meta_task) }
}

@Composable
private fun StepBar(step: Int) {
    val c = OrbitTheme.colors
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            for (i in 1..3) {
                val color by animateColorAsState(
                    when {
                        i < step -> c.textPowder
                        i == step -> c.accentPowder
                        else -> c.lineHairline
                    },
                    tween(OrbitMotion.LONG), label = "step$i",
                )
                Box(Modifier.weight(1f).height(OrbitTheme.sizes.stepBar).clip(OrbitTheme.shapes.pill).background(color))
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(
            (if (step <= 1) stringResource(R.string.step_text_1) else stringResource(R.string.step_text, step)).uppercase(),
            style = OrbitTheme.type.labelCaps, color = OrbitTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun EmptyHeadCard(onCapture: (String) -> Unit, onFinish: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var captured by remember { mutableStateOf(0) }
    OrbitCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.empty_head_question), style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        OrbitTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = stringResource(R.string.empty_head_hint),
            onDone = {
                if (text.isNotBlank()) { onCapture(text); text = ""; captured++ }
            },
            focusBorder = true,
        )
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            CalmLink(
                stringResource(if (captured > 0) R.string.empty_head_continue else R.string.empty_head_skip),
                onClick = {
                    if (text.isNotBlank()) { onCapture(text); text = "" }
                    onFinish()
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlotTile(
    index: Int,
    candidate: Candidate?,
    optional: Boolean,
    onClear: () -> Unit,
    modifier: Modifier,
    timeLine: Pair<String, Boolean>? = null,
    onTimeLine: () -> Unit = {},
    onLongPress: (() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    val shape = OrbitTheme.shapes.lg
    val filled = candidate != null
    val label = candidate?.title
    var m = modifier.heightIn(min = OrbitTheme.sizes.slotTileHeight).clip(shape)
    m = if (filled) {
        m.background(c.accentPowderWash)
            .border(OrbitTheme.sizes.selectedBorder, c.accentPowder, shape)
            .combinedClickable(role = Role.Button, onClick = onClear, onLongClick = onLongPress)
            .semantics { contentDescription = "Slot ${index + 1}: $label. Tap to remove." }
    } else {
        m.dashedBorder(c.textMuted.copy(alpha = 0.6f), OrbitTheme.sizes.selectedBorder, OrbitTheme.spacing.md, OrbitTheme.spacing.xxs, OrbitTheme.spacing.xxs)
    }
    Column(m.padding(OrbitTheme.spacing.md), verticalArrangement = Arrangement.SpaceBetween) {
        Text("${index + 1}", style = OrbitTheme.type.slotNumber, color = if (filled) c.textPowder else c.textMuted)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(
            label ?: stringResource(if (optional) R.string.slot_optional else R.string.slot_pick),
            style = if (filled) OrbitTheme.type.label else OrbitTheme.type.caption,
            color = if (filled) c.textPrimary else c.textSecondary,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (filled && timeLine != null) {
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            val (text, real) = timeLine
            Text(
                text,
                style = if (real) OrbitTheme.type.mono11 else OrbitTheme.type.label11,
                color = c.textPowder,
                maxLines = 2,
                modifier = if (real) Modifier else Modifier.clip(OrbitTheme.shapes.xs).clickable(role = Role.Button, onClick = onTimeLine),
            )
        }
    }
}

@Composable
private fun NewCandidateField(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    OrbitTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = stringResource(R.string.candidate_new_hint),
        fill = OrbitTheme.colors.bgCard,
        leadingIcon = OrbitIcons.Plus,
        onDone = { onAdd(text); text = "" },
        focusBorder = true,
    )
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun PlanPreview() = OrbitTheme {
    val now = java.time.LocalDateTime.of(2026, 11, 8, 20, 4)
    val t = { id: Long, title: String, p: Int, ctx: String? ->
        com.gurnoor.orbit.data.TaskEntity(id = id, title = title, priority = p, context = ctx, createdAt = now.minusDays(id))
    }
    val c1 = Candidate("t1", "Submit Rime.ai deck draft", PlanPick.Existing(1), task = t(1, "Submit Rime.ai deck draft", 1, "Inter IIT · due Mon"))
    val c2 = Candidate("t2", "Fix SA portal login bug", PlanPick.Existing(2), task = t(2, "Fix SA portal login bug", 2, null).copy(source = TaskSource.DUMP))
    val c3 = Candidate("t3", "Order ESP32 + HX711", PlanPick.Existing(3), task = t(3, "Order ESP32 + HX711", 3, null).copy(source = TaskSource.DUMP))
    PlanScreen(
        ui = PlanUi(false, now.toLocalDate().plusDays(1), Energy.STEADY, 2, listOf(c1.copy(title = "Rime.ai deck"), c2.copy(title = "SA portal bug"), null), listOf(c1, c2, c3), true),
        day = null,
        today = now.toLocalDate(),
        onEnergy = {}, onCapture = {}, onFinishEmptyHead = {}, onToggle = {}, onClearSlot = {}, onAddNew = {}, onSet = {}, onNotTonight = {},
    )
}
