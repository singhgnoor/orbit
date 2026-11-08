package com.gurnoor.orbit.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.gurnoor.orbit.ui.todayEvents
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** Today tab: wires [TodayViewModel] to [TodayScreen] plus its two small sheets. */
@Composable
fun TodayEntry(
    container: AppContainer,
    onSettings: () -> Unit,
    onPlan: (forToday: Boolean) -> Unit,
    onReveal: () -> Unit,
    onDump: () -> Unit,
    onCloseDay: () -> Unit = {},
) {
    val vm: TodayViewModel = viewModel { TodayViewModel(container, container.todayEvents()) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val day by vm.dayPlan.collectAsStateWithLifecycle()
    var contestMenu by remember { mutableStateOf<com.gurnoor.orbit.domain.ContestFeed.Contest?>(null) }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }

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
            onCloseDay = onCloseDay,
            onAddContest = { vm.addContest(it) },
            onContestMenu = { contestMenu = it },
        ),
        day = day,
    )

    contestMenu?.let { contest ->
        OrbitSheet(onDismiss = { contestMenu = null }) {
            Text(contest.name, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(
                stringResource(R.string.cal_contest_not_this),
                { vm.dismissContest(contest); contestMenu = null },
                Modifier.fillMaxWidth(), style = ButtonStyle.Secondary,
            )
            CalmLink(stringResource(R.string.cal_sheet_not_now), { contestMenu = null }, Modifier.fillMaxWidth())
        }
    }

    editing?.let { task ->
        EditTaskSheet(
            task,
            onDismiss = { editing = null },
            onSave = { title, note -> vm.edit(task, title, note) },
            onMove = { vm.moveToTomorrow(task) },
            onDelete = { vm.delete(task) },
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
private fun EditTaskSheet(task: TaskEntity, onDismiss: () -> Unit, onSave: (String, String) -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var note by rememberSaveable(task.id) { mutableStateOf(task.note) }
    OrbitSheet(onDismiss = { onSave(title, note); onDismiss() }) {
        Text(stringResource(R.string.edit_task_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(title, { title = it }, stringResource(R.string.edit_task_name_hint), focusBorder = true, style = OrbitTheme.type.bodyLg)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        OrbitTextField(
            note, { note = it }, stringResource(R.string.edit_task_note_hint),
            singleLine = false, minLines = 3, focusBorder = true,
            imeAction = androidx.compose.ui.text.input.ImeAction.Default,
        )
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(stringResource(R.string.action_save), { onSave(title, note); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
        if (task.status == com.gurnoor.orbit.domain.TaskStatus.OPEN) {
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            OrbitButton(stringResource(R.string.edit_task_move), { onSave(title, note); onMove(); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Calm)
        }
        CalmLink(stringResource(R.string.action_delete), { onDelete(); onDismiss() }, Modifier.fillMaxWidth())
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
