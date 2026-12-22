package com.gurnoor.orbit.ui

import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.ui.commitments.CommitmentsScreen
import com.gurnoor.orbit.ui.commitments.CommitmentsViewModel
import com.gurnoor.orbit.ui.commitments.GateScreen
import com.gurnoor.orbit.ui.commitments.GateViewModel

/** Orbit 3.1: commitments (ORBIT_3_1_SPEC §3). */
fun NavGraphBuilder.choiceScreens(nav: NavHostController, container: AppContainer) {
    fun leave() { if (!nav.popBackStack()) nav.goTab(TodayRoute) }

    composable<CommitmentsRoute> {
        val vm: CommitmentsViewModel = viewModel { CommitmentsViewModel(container) }
        // The calendar may have changed while we were away.
        LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
        CommitmentsScreen(vm, onNew = { nav.navigate(GateRoute()) }, onDecision = null)
    }
    composable<GateRoute> { back ->
        val vm: GateViewModel = viewModel { GateViewModel(container, back.toRoute<GateRoute>().dumpId) }
        GateScreen(vm, onClose = ::leave, onDecision = null)
    }
}
