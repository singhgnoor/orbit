package com.gurnoor.orbit.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.composable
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

/** Calendar + Notion sections in Settings (filled in later milestones). */
fun settingsIntegrations(container: AppContainer): LazyListScope.() -> Unit = {}

/** Screens beyond the evening ritual. */
fun NavGraphBuilder.extraScreens(nav: NavHostController, container: AppContainer) {
    composable<RevealRoute> {
        val vm: RevealViewModel = viewModel { RevealViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        RevealScreen(ui, onBack = { nav.popBackStack() })
    }
}
