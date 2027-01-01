package com.gurnoor.orbit.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.components.SizeChips
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.data.sizeIsGuess
import com.gurnoor.orbit.data.minutes
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.domain.TaskSizer
import androidx.compose.foundation.layout.fillMaxSize
import com.gurnoor.orbit.ui.todayEvents
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** One-shot requests from outside the screen (the widget). */
object TodayRequests { val pickOne = kotlinx.coroutines.flow.MutableStateFlow(false) }

/** Today tab: wires [TodayViewModel] to [TodayScreen] plus its two small sheets. */
@Composable
fun TodayEntry(
    container: AppContainer,
    onSettings: () -> Unit,
    onPlan: (forToday: Boolean) -> Unit,
    onReveal: () -> Unit,
    onDump: () -> Unit,
    onCloseDay: () -> Unit = {},
    onShape: (shift: Boolean) -> Unit = {},
    onWeek: (current: Boolean) -> Unit = {},
) {
    val vm: TodayViewModel = viewModel { TodayViewModel(container, container.todayEvents()) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val day by vm.dayPlan.collectAsStateWithLifecycle()
    val undo by vm.undo.collectAsStateWithLifecycle()
    var contestMenu by remember { mutableStateOf<com.gurnoor.orbit.domain.ContestFeed.Contest?>(null) }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    val commitments by vm.commitments.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    // The widget's "Pick one thing" opens the sheet straight away.
    val pickRequest by TodayRequests.pickOne.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(pickRequest) { if (pickRequest) { picking = true; TodayRequests.pickOne.value = false } }

    // Coming back after 04:00 re-keys Today to the new day.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshDay() }

    TodayScreen(
        ui,
        TodayActions(
            onSettings = onSettings,
            onToggle = vm::toggle,
            onOpenTask = { editing = it },
            onEditPlan = { onPlan(true) },
            onReveal = onReveal,
            onPickOne = { picking = true },
            onTakeAsItComes = { vm.takeAsItComes() },
            onCompleteThought = { vm.completeThought(it) },
            onSeeDump = onDump,
            onAdd = vm::addToday,
            onMoveQuick = vm::moveToQuickOnes,
            onShape = onShape,
            onKeepBig3 = vm::keepInBigThree,
            onCloseDay = onCloseDay,
            onAddContest = { vm.addContest(it) },
            onContestMenu = { contestMenu = it },
            onSession = { vm.toggleSession(it) },
            onMoveSession = { vm.moveSession(it) },
            onLetSessionGo = { vm.letSessionGo(it) },
            onWeek = onWeek,
        ),
        day = day,
        overlay = {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
                com.gurnoor.orbit.ui.calendar.UndoSnackbar(undo?.let { stringResource(it.message) }, onUndo = vm::undoLast, onTimeout = vm::undoGone)
            }
        },
    )

    contestMenu?.let { contest ->
        OrbitSheet(onDismiss = { contestMenu = null }) {
            Text(contest.name, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(
                stringResource(R.string.cal_contest_not_this),
                { vm.dismissContest(contest); contestMenu = null },
                Modifier.fillMaxWidth(), style = ButtonStyle.Raised,
            )
            CalmLink(stringResource(R.string.cal_sheet_not_now), { contestMenu = null }, Modifier.fillMaxWidth())
        }
    }

    editing?.let { task ->
        EditTaskSheet(
            task,
            onDismiss = { editing = null },
            commitments = commitments,
            today = ui.today,
            onSave = { title, note, size, part, week -> vm.edit(task, title, note, size, part, week) },
            onMove = { vm.moveToTomorrow(task) },
            onLetGo = { vm.letGo(task) },
        )
    }
    if (picking) {
        PickOneSheet(
            candidates = ui.openTasks,
            inbox = ui.inbox.map { it.id to it.text },
            onDismiss = { picking = false },
            onPick = { vm.pickOne(it); picking = false },
        )
    }
}

@Composable
private fun EditTaskSheet(task: TaskEntity, commitments: List<com.gurnoor.orbit.data.CommitmentEntity>, today: java.time.LocalDate, onDismiss: () -> Unit, onSave: (String, String, TaskSize?, Long?, java.time.LocalDate?) -> Unit, onMove: () -> Unit, onLetGo: () -> Unit) {
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var note by rememberSaveable(task.id) { mutableStateOf(task.note) }
    // Null until a chip is tapped: an untouched size stays as it was (or keeps following the words).
    var picked by rememberSaveable(task.id) { mutableStateOf<TaskSize?>(null) }
    val shown = picked ?: if (task.sizeConfirmed) task.effectiveSize else (if (title != task.title) TaskSizer.guess(title).size else task.effectiveSize)
    var part by rememberSaveable(task.id) { mutableStateOf(task.commitmentId) }
    // "Sometime this week" (ORBIT_4_SPEC §6); on Sunday the coming one. Untouched, it stays as it was.
    val planning = com.gurnoor.orbit.domain.Weeks.toPlan(today)
    var week by rememberSaveable(task.id) { mutableStateOf(task.weekOf?.toEpochDay()) }
    val save = { onSave(title, note, picked, part, week?.let(java.time.LocalDate::ofEpochDay)) }
    OrbitSheet(onDismiss = { save(); onDismiss() }) {
        // The fields scroll, so Save stays in reach with the keyboard open or larger text.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.edit_task_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitTextField(title, { title = it }, stringResource(R.string.edit_task_name_hint), focusBorder = true, style = OrbitTheme.type.bodyLg)
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            OrbitTextField(
                note, { note = it }, stringResource(R.string.edit_task_note_hint),
                singleLine = false, minLines = 3, focusBorder = true,
                imeAction = androidx.compose.ui.text.input.ImeAction.Default,
            )
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            Text(stringResource(R.string.size_label), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            SizeChips(shown, { picked = it })
            com.gurnoor.orbit.ui.commitments.PartOfChips(commitments, part, { part = it }, Modifier.padding(top = OrbitTheme.spacing.md))
            if (task.status == com.gurnoor.orbit.domain.TaskStatus.OPEN) {
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                val on = week == planning.toEpochDay()
                com.gurnoor.orbit.ui.components.OrbitChip(
                    stringResource(if (planning.isAfter(today)) R.string.week_sometime_next else R.string.week_sometime), on,
                    { week = if (on) null else planning.toEpochDay() },
                )
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(stringResource(R.string.action_save), { save(); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
        if (task.status == com.gurnoor.orbit.domain.TaskStatus.OPEN) {
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            OrbitButton(stringResource(R.string.edit_task_move), { save(); onMove(); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Calm)
            // Orbit 3: never a delete. Let go = off every list, kept in history.
            CalmLink(stringResource(R.string.edit_task_let_go), { save(); onLetGo(); onDismiss() }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PickOneSheet(
    candidates: List<TaskEntity>,
    inbox: List<Pair<Long, String>>,
    onDismiss: () -> Unit,
    onPick: (PlanPick) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.pick_one_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(
            text, { text = it }, stringResource(R.string.pick_one_hint), focusBorder = true,
            onDone = { if (text.isNotBlank()) onPick(PlanPick.NewText(text)) },
        )
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Column(
            Modifier.heightIn(max = OrbitTheme.sizes.revealHero * 2).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs),
        ) {
            if (candidates.isEmpty() && inbox.isEmpty()) {
                Text(stringResource(R.string.pick_one_empty), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
            candidates.take(8).forEach { t ->
                TaskRow(t.title, null, false, { onPick(PlanPick.Existing(t.id)) }, onClick = { onPick(PlanPick.Existing(t.id)) })
            }
            inbox.take(8).forEach { (id, label) ->
                TaskRow(label, stringResource(R.string.task_meta_dump), false, { onPick(PlanPick.FromDump(id)) }, onClick = { onPick(PlanPick.FromDump(id)) })
            }
        }
        if (text.isNotBlank()) {
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitButton(stringResource(R.string.pick_one_confirm), { onPick(PlanPick.NewText(text)) }, Modifier.fillMaxWidth())
        }
    }
}
