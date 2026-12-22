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
import com.gurnoor.orbit.ui.calendar.BlockRequest
import com.gurnoor.orbit.ui.calendar.BlockSheet
import com.gurnoor.orbit.ui.calendar.UndoSnackbar
import java.time.LocalDate

/** Calendar summary for the plan date, or null when calendar access isn't granted. (Widget/legacy.) */
data class PlanCalendar(val count: Int, val firstAt: String?)

/** Calendar callbacks for C3 (CALENDAR_SPEC 6.4). */
data class PlanDayActions(
    val onAcceptBig3: (Int) -> Unit = {},
    /** Slot index, start (minutes after midnight), length in minutes. */
    val onScheduleAt: (Int, Int, Int) -> Unit = { _, _, _ -> },
    val onRemoveTime: (Int) -> Unit = {},
    val onAddContest: (ContestFeed.Contest) -> Unit = {},
    val onDismissContest: (ContestFeed.Contest) -> Unit = {},
)

/** To-dos and tidying the candidate list. */
data class PlanListActions(
    val onCompleteTodo: (Candidate) -> Unit = {},
    val onAddTodo: (String) -> Unit = {},
    val onAlreadyDone: (Candidate) -> Unit = {},
    val onLetGo: (Candidate) -> Unit = {},
    val undo: com.gurnoor.orbit.ui.UndoLine? = null,
    val onUndo: () -> Unit = {},
    val onUndoGone: () -> Unit = {},
    val onMoveQuick: (Int) -> Unit = {},
    val onKeepBig3: (Int) -> Unit = {},
    /** 3.1: active commitments a candidate can be part of. */
    val commitments: List<com.gurnoor.orbit.data.CommitmentEntity> = emptyList(),
    val onPartOf: (Candidate, Long?) -> Unit = { _, _ -> },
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
    listActions: PlanListActions = PlanListActions(),
    /** Step 2 of the one evening (§7): its header, "Next: place them", and the short night link. */
    evening: Boolean = false,
    onShortNight: (() -> Unit)? = null,
) {
    val size = ui.size
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var slotMenu by remember { mutableStateOf<Int?>(null) }
    var blockFor by remember { mutableStateOf<BlockRequest?>(null) }
    var contestMenu by remember { mutableStateOf<ContestFeed.Contest?>(null) }
    var candMenu by remember { mutableStateOf<String?>(null) }
    var partOf by remember { mutableStateOf<String?>(null) }
    // Every way of giving a slot a time opens the block sheet: start + any length, then one tap to add.
    val openBlock: (Int) -> Unit = { i ->
        val cand = ui.slots.getOrNull(i)
        if (cand != null) {
            val real = day?.big3Times?.get(i)
            val sug = day?.big3Suggestions?.get(i)
            val iv = real ?: sug
            blockFor = BlockRequest(
                index = i,
                title = "${i + 1} · ${cand.title}",
                startMinutes = iv?.start?.let { it.hour * 60 + it.minute } ?: (17 * 60),
                lengthMinutes = iv?.minutes?.toInt() ?: 60,
                timed = real != null,
                ownRef = cand.task?.id?.let { "task:$it" } ?: (cand.pick as? PlanPick.Existing)?.let { "task:${it.taskId}" },
            )
        }
    }
    val accept: (Int) -> Unit = openBlock
    val big3Slots = ui.slots.mapIndexedNotNull { i, cand -> cand?.let { Big3Slot(i, it.task?.id, it.title) } }
    OrbitScreen(
        showMenu = !evening,
        bottom = {
            if (listActions.undo != null) {
                val u = listActions.undo
                UndoSnackbar(
                    if (u.arg != null) stringResource(u.message, u.arg) else stringResource(u.message),
                    onUndo = listActions.onUndo, onTimeout = listActions.onUndoGone,
                )
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
            }
            OrbitButton(
                text = stringResource(if (ui.forToday) R.string.plan_cta_today else if (evening) R.string.evening_next_place else R.string.plan_cta),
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
                if (onShortNight != null) CalmLink(stringResource(R.string.evening_short_link), onShortNight, Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
            }
        },
    ) {
        if (evening) item(key = "evening-steps") { com.gurnoor.orbit.ui.evening.EveningSteps(2, stringResource(R.string.evening_title_2)) }
        if (!evening) item(key = "header") {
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

        // In the evening flow, placing is step 3 (Shape), so the day card stays out of step 2.
        if (day != null && !evening) {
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

        if (!evening) item(key = "steps") { StepBar(ui.step) }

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
                            onTimeLine = { if (canWrite) openBlock(i) },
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
                                onClick = { slotMenu = null; openBlock(i) },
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
        ui.smallNoteSlot?.let { i ->
            item(key = "small-note-$i") {
                com.gurnoor.orbit.ui.calendar.GentleNote(
                    title = stringResource(R.string.small_note_title),
                    body = stringResource(R.string.small_note_body),
                    action = stringResource(R.string.small_note_move),
                    onAction = { listActions.onMoveQuick(i) },
                )
                com.gurnoor.orbit.ui.components.CalmLink(stringResource(R.string.small_note_keep), { listActions.onKeepBig3(i) }, Modifier.fillMaxWidth())
            }
        }

        // ---------- To-dos: their own checklist (ticked = done, tap = make it a Big 3) ----------
        item(key = "todo-header") {
            Column {
                SectionHeader(
                    stringResource(R.string.todos_header),
                    action = if (ui.todos.isEmpty()) null else pluralStringResource(R.plurals.todos_open, ui.todos.size, ui.todos.size),
                    onAction = {},
                )
                if (ui.todos.isNotEmpty()) {
                    Text(stringResource(R.string.todos_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                }
            }
        }
        if (ui.todos.isNotEmpty()) {
            item(key = "todo-list") {
                Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
                    ui.todos.forEach { cand ->
                        key(cand.key) {
                            val slot = ui.slots.indexOfFirst { it?.key == cand.key }
                            Box {
                                TaskRow(
                                    title = cand.title,
                                    meta = candidateMeta(cand, today),
                                    done = false,
                                    onToggle = { listActions.onCompleteTodo(cand) },
                                    onClick = { onToggle(cand) },
                                    toggleLabel = stringResource(R.string.todo_done_cd, cand.title),
                                    tag = if (slot >= 0) stringResource(R.string.todo_in_slot, slot + 1) else null,
                                    onLongClick = { candMenu = cand.key },
                                    trailing = if (slot >= 0) null else ({
                                        Text(stringResource(R.string.todo_to_big3), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPowder)
                                    }),
                                )
                                CandidateMenu(
                                    expanded = candMenu == cand.key,
                                    canLetGo = true,
                                    onDismiss = { candMenu = null },
                                    onDone = { candMenu = null; listActions.onCompleteTodo(cand) },
                                    onLetGo = { candMenu = null; listActions.onLetGo(cand) },
                                    onPartOf = if (cand.task != null && listActions.commitments.isNotEmpty()) ({ candMenu = null; partOf = cand.key }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "todo-new") { NewTodoField(listActions.onAddTodo) }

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
                            Box {
                                TaskRow(
                                    title = cand.title,
                                    meta = candidateMeta(cand, today),
                                    done = false,
                                    onToggle = { onToggle(cand) },
                                    onClick = { onToggle(cand) },
                                    tag = cand.task?.priority?.let { stringResource(R.string.tag_priority, it) },
                                    checked = picked,
                                    onLongClick = { candMenu = cand.key },
                                    size = cand.size, sizeGuess = cand.sizeGuess, sizeMinutes = cand.minutes,
                                )
                                CandidateMenu(
                                    expanded = candMenu == cand.key,
                                    canLetGo = cand.task?.source != TaskSource.NOTION,
                                    onDismiss = { candMenu = null },
                                    onDone = { candMenu = null; listActions.onAlreadyDone(cand) },
                                    onLetGo = { candMenu = null; listActions.onLetGo(cand) },
                                    // A thought becomes a task first; then it can belong somewhere.
                                    onPartOf = if (cand.task != null && listActions.commitments.isNotEmpty()) ({ candMenu = null; partOf = cand.key }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "new") { NewCandidateField(onAddNew) }
        if (ui.candidates.isNotEmpty()) {
            item(key = "cand-hint") {
                Text(stringResource(R.string.cand_hold_hint), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textMuted)
            }
        }


    }

    blockFor?.let { req ->
        BlockSheet(
            request = req,
            day = day,
            onDismiss = { blockFor = null },
            onSave = { start, len ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                dayActions.onScheduleAt(req.index, start, len)
                blockFor = null
            },
            onRemove = { dayActions.onRemoveTime(req.index); blockFor = null },
        )
    }
    ui.candidates.firstOrNull { it.key == partOf }?.let { cand ->
        OrbitSheet(onDismiss = { partOf = null }) {
            Text(cand.title, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
            Text(stringResource(R.string.part_of_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            com.gurnoor.orbit.ui.commitments.PartOfChips(listActions.commitments, cand.task?.commitmentId, { listActions.onPartOf(cand, it) })
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(stringResource(R.string.action_done), { partOf = null }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        }
    }
    contestMenu?.let { contest ->
        OrbitSheet(onDismiss = { contestMenu = null }) {
            Text(contest.name, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(
                stringResource(R.string.cal_contest_not_this),
                onClick = { dayActions.onDismissContest(contest); contestMenu = null },
                modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Raised,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}", style = OrbitTheme.type.slotNumber, color = if (filled) c.textPowder else c.textMuted)
            if (candidate != null) {
                Spacer(Modifier.weight(1f))
                com.gurnoor.orbit.ui.components.SizeMark(
                    candidate.size, guess = candidate.sizeGuess,
                    description = com.gurnoor.orbit.ui.components.sizeDescription(candidate.size, candidate.minutes, candidate.sizeGuess),
                )
            }
        }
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
                // Suggested or real, tapping the time opens the block sheet (move, resize, remove).
                modifier = Modifier.clip(OrbitTheme.shapes.xs).clickable(role = Role.Button, onClick = onTimeLine),
            )
        }
    }
}

@Composable
private fun CandidateMenu(expanded: Boolean, canLetGo: Boolean, onDismiss: () -> Unit, onDone: () -> Unit, onLetGo: () -> Unit, onPartOf: (() -> Unit)? = null) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = OrbitTheme.colors.bgCard, shape = OrbitTheme.shapes.md) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.cand_already_done), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary) },
            onClick = onDone,
        )
        if (onPartOf != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.cand_part_of), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary) },
                onClick = onPartOf,
            )
        }
        if (canLetGo) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.cand_let_go), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary) },
                onClick = onLetGo,
            )
        }
    }
}

@Composable
private fun NewTodoField(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    OrbitTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = stringResource(R.string.todo_add_hint),
        fill = OrbitTheme.colors.bgCard,
        leadingIcon = OrbitIcons.Plus,
        onDone = { onAdd(text); text = "" },
        focusBorder = true,
    )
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
    val c1 = Candidate("t1", "Draft project report", PlanPick.Existing(1), task = t(1, "Draft project report", 1, "Project · due Mon"))
    val c2 = Candidate("t2", "Reply to Sam", PlanPick.Existing(2), task = t(2, "Reply to Sam", 2, null).copy(source = TaskSource.DUMP))
    val c3 = Candidate("t3", "Order a desk lamp", PlanPick.Existing(3), task = t(3, "Order a desk lamp", 3, null).copy(source = TaskSource.DUMP))
    PlanScreen(
        ui = PlanUi(false, now.toLocalDate().plusDays(1), Energy.STEADY, 2, listOf(c1.copy(title = "Draft project report"), c2.copy(title = "Reply to Sam"), null), listOf(c1, c2, c3), true),
        day = null,
        today = now.toLocalDate(),
        onEnergy = {}, onCapture = {}, onFinishEmptyHead = {}, onToggle = {}, onClearSlot = {}, onAddNew = {}, onSet = {}, onNotTonight = {},
    )
}
