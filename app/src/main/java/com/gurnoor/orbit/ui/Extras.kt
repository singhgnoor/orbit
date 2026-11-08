package com.gurnoor.orbit.ui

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
        DumpScreen(ui, onCapture = { t, tag -> vm.capture(t, tag) }, onTriage = { i, t -> vm.triage(i, t) }, onNotes = { nav.navigate(NotesRoute) })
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
