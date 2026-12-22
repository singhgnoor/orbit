package com.gurnoor.orbit.ui

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gurnoor.orbit.ui.screens.dump.DumpScreen
import com.gurnoor.orbit.ui.screens.dump.DumpViewModel
import com.gurnoor.orbit.ui.screens.notes.NoteEditorScreen
import com.gurnoor.orbit.ui.screens.notes.NoteEditorViewModel
import com.gurnoor.orbit.ui.screens.notes.NotesScreen
import com.gurnoor.orbit.ui.screens.notes.NotesViewModel
import com.gurnoor.orbit.ui.screens.reveal.RevealScreen
import com.gurnoor.orbit.ui.screens.reveal.RevealViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.gurnoor.orbit.data.AppContainer

/** Screens beyond the evening ritual. */
fun NavGraphBuilder.extraScreens(nav: NavHostController, container: AppContainer) {
    composable<ShapeRoute> { back ->
        val r = back.toRoute<ShapeRoute>()
        val date = java.time.LocalDate.ofEpochDay(r.epochDay)
        val vm: com.gurnoor.orbit.ui.shape.ShapeViewModel = viewModel(key = "shape-${r.epochDay}") { com.gurnoor.orbit.ui.shape.ShapeViewModel(container, date) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        if (r.shift) androidx.compose.runtime.LaunchedEffect(ui.loaded) { if (ui.loaded) vm.previewShift() }
        com.gurnoor.orbit.ui.shape.ShapeScreen(
            vm,
            onDone = {
                if (r.thenWindDown) nav.navigate(WindDownRoute) { popUpTo<ShapeRoute> { inclusive = true } }
                else if (!nav.popBackStack()) nav.goTab(TodayRoute)
            },
            onEveryday = { nav.navigate(EverydayRoute) },
        )
    }
    composable<EverydayRoute> {
        val vm: com.gurnoor.orbit.ui.shape.EverydayViewModel = viewModel { com.gurnoor.orbit.ui.shape.EverydayViewModel(container) }
        com.gurnoor.orbit.ui.shape.EverydayScreen(vm, onDone = { nav.popBackStack() })
    }
    composable<RevealRoute> {
        val vm: RevealViewModel = viewModel { RevealViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        RevealScreen(ui, onBack = { nav.popBackStack() })
    }
    composable<DumpRoute> { TabPage {
        val vm: DumpViewModel = viewModel { DumpViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val offer by vm.offer.collectAsStateWithLifecycle()
        val snack by vm.snack.collectAsStateWithLifecycle()
        DumpScreen(
            ui, onCapture = { t, tag -> vm.capture(t, tag) }, onTriage = { i, t, size -> vm.triage(i, t, size) }, onNotes = { nav.navigate(NotesRoute) },
            onPending = vm::openPending,
            onDone = { vm.done(it) },
            onCommitment = { nav.navigate(GateRoute(dumpId = it)) },
            onDecision = { nav.navigate(DecisionFormRoute(dumpId = it)) },
            overlay = {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
                    com.gurnoor.orbit.ui.calendar.UndoSnackbar(
                        snack?.let { androidx.compose.ui.res.stringResource(it.message) },
                        onUndo = vm::undo, onTimeout = vm::snackGone,
                    )
                }
            },
        )
        offer?.let { com.gurnoor.orbit.ui.calendar.DumpOfferSheet(it, vm.offerActions) }
        // Quick capture: one calm explainer, the first time this tab opens after the update.
        if (ui.explainQuickCapture && offer == null) com.gurnoor.orbit.capture.QuickCaptureExplainer(onDone = vm::quickCaptureExplained)
        // Debug entry for C1/C2 screenshots: the dev build can open the offer for the newest dated item.
        DumpDebugHook(vm, ui)
    } }
    composable<CalendarSettingsRoute> {
        val vm: com.gurnoor.orbit.ui.calendar.CalendarSettingsViewModel = viewModel { com.gurnoor.orbit.ui.calendar.CalendarSettingsViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val snack by com.gurnoor.orbit.ui.calendar.CalendarSnack.state.collectAsStateWithLifecycle()
        val removed = androidx.compose.ui.res.stringResource(com.gurnoor.orbit.R.string.cal_snack_removed)
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshAccess(); onPauseOrDispose { } }
        com.gurnoor.orbit.ui.calendar.CalendarSettingsScreen(
            ui = ui, vm = vm,
            onBack = { nav.popBackStack() },
            onSetUpWeek = { nav.navigate(SetUpWeekRoute) },
            snack = snack?.let { androidx.compose.ui.res.stringResource(it.message) },
            onSnackGone = { com.gurnoor.orbit.ui.calendar.CalendarSnack.state.value = null },
            onRemoved = { com.gurnoor.orbit.ui.calendar.CalendarSnack.state.value = com.gurnoor.orbit.ui.calendar.CalendarSnack.Msg(com.gurnoor.orbit.R.string.cal_snack_removed, null) },
            onUndo = { com.gurnoor.orbit.ui.calendar.CalendarSnack.state.value?.undo?.invoke() },
            hasUndo = snack?.undo != null,
        )
        @Suppress("UNUSED_VARIABLE") val r = removed
    }
    composable<SetUpWeekRoute> {
        val vm: com.gurnoor.orbit.ui.calendar.SetUpWeekViewModel = viewModel { com.gurnoor.orbit.ui.calendar.SetUpWeekViewModel(container) }
        val tt by vm.timetable.collectAsStateWithLifecycle()
        com.gurnoor.orbit.ui.calendar.SetUpWeekScreen(tt, vm, onBack = { nav.popBackStack() }, onWritten = { ids ->
            com.gurnoor.orbit.ui.calendar.CalendarSnack.state.value = com.gurnoor.orbit.ui.calendar.CalendarSnack.Msg(com.gurnoor.orbit.R.string.cal_week_snack) { vm.undo(ids) }
            nav.popBackStack()
        })
    }
    composable<NotesRoute> {
        val vm: NotesViewModel = viewModel { NotesViewModel(container) }
        val notes by vm.notes.collectAsStateWithLifecycle()
        TabPage { NotesScreen(notes, vm.today, onOpen = { nav.navigate(NoteEditorRoute(it)) }, onNew = { nav.navigate(NoteEditorRoute()) }) }
    }
    composable<NoteEditorRoute> { back ->
        val id = back.toRoute<NoteEditorRoute>().id
        val vm: NoteEditorViewModel = viewModel { NoteEditorViewModel(container, id) }
        val draft by vm.draft.collectAsStateWithLifecycle()
        Page { if (draft.loaded) NoteEditorScreen(vm, draft, onBack = { nav.popBackStack() }) }
    }
}

/** Debug only: long-hold on nothing — opens the offer for the newest untriaged item with a date (C1/C2 screenshots). */
@androidx.compose.runtime.Composable
private fun DumpDebugHook(vm: com.gurnoor.orbit.ui.screens.dump.DumpViewModel, ui: com.gurnoor.orbit.ui.screens.dump.DumpUi) {
    if (!com.gurnoor.orbit.BuildConfig.DEBUG) return
    val request by com.gurnoor.orbit.ui.calendar.DebugOffer.request.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(request, ui.inbox) {
        val r = request ?: return@LaunchedEffect
        val item = ui.inbox.firstOrNull { it.text.contains(r.first, ignoreCase = true) } ?: return@LaunchedEffect
        com.gurnoor.orbit.ui.calendar.DebugOffer.request.value = null
        vm.offerExisting(item.id, r.second)
    }
}
