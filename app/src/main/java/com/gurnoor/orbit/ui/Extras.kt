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
    composable<RevealRoute> {
        val vm: RevealViewModel = viewModel { RevealViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        RevealScreen(ui, onBack = { nav.popBackStack() })
    }
    composable<DumpRoute> {
        val vm: DumpViewModel = viewModel { DumpViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val offer by vm.offer.collectAsStateWithLifecycle()
        val snack by vm.snack.collectAsStateWithLifecycle()
        DumpScreen(
            ui, onCapture = { t, tag -> vm.capture(t, tag) }, onTriage = { i, t -> vm.triage(i, t) }, onNotes = { nav.navigate(NotesRoute) },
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
        // Debug entry for C1/C2 screenshots: the dev build can open the offer for the newest dated item.
        DumpDebugHook(vm, ui)
    }
    composable<NotesRoute> {
        val vm: NotesViewModel = viewModel { NotesViewModel(container) }
        val notes by vm.notes.collectAsStateWithLifecycle()
        NotesScreen(notes, vm.today, onOpen = { nav.navigate(NoteEditorRoute(it)) }, onNew = { nav.navigate(NoteEditorRoute()) })
    }
    composable<NoteEditorRoute> { back ->
        val id = back.toRoute<NoteEditorRoute>().id
        val vm: NoteEditorViewModel = viewModel { NoteEditorViewModel(container, id) }
        val draft by vm.draft.collectAsStateWithLifecycle()
        if (draft.loaded) NoteEditorScreen(vm, draft, onBack = { nav.popBackStack() })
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
