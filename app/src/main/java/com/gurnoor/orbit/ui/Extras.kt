package com.gurnoor.orbit.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gurnoor.orbit.ui.screens.dump.DumpScreen
import com.gurnoor.orbit.ui.screens.rhythms.RhythmsActions
import com.gurnoor.orbit.ui.screens.rhythms.RhythmsScreen
import com.gurnoor.orbit.ui.screens.rhythms.RhythmsViewModel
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
import com.gurnoor.orbit.ui.screens.plan.PlanCalendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Calendar summary for the Plan screen (filled in with the calendar milestone). */
fun AppContainer.calendarSummary(forToday: Boolean): Flow<PlanCalendar?> = flowOf(null)

/** Today's upcoming events (null = no calendar access → section hidden). */
fun AppContainer.todayEvents(): Flow<List<com.gurnoor.orbit.ui.screens.today.EventLine>?> = flowOf(null)

/** Today's remaining events, for the widget. */
suspend fun AppContainer.todayEventsOnce(): List<com.gurnoor.orbit.ui.screens.today.EventLine> = emptyList()

/** Calendar + Notion sections in Settings (filled in later milestones). */
fun settingsIntegrations(container: AppContainer): LazyListScope.() -> Unit = {}

/** Screens beyond the evening ritual. */
fun NavGraphBuilder.extraScreens(nav: NavHostController, container: AppContainer) {
    composable<RevealRoute> {
        val vm: RevealViewModel = viewModel { RevealViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        RevealScreen(ui, onBack = { nav.popBackStack() })
    }
    composable<RhythmsRoute> {
        val vm: RhythmsViewModel = viewModel { RhythmsViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        RhythmsScreen(
            ui,
            RhythmsActions(
                onCheckIn = { vm.checkIn(it) },
                onToggleRest = { vm.toggleRest() },
                onSaveHabit = { vm.saveHabit(it) },
                onArchiveHabit = { vm.archiveHabit(it) },
                onSaveIntention = { t, n, r -> vm.saveIntention(t, n, r) },
                onRedeem = { vm.redeem(it) },
            ),
        )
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
