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
import com.gurnoor.orbit.ui.decisions.DecisionFormScreen
import com.gurnoor.orbit.ui.decisions.DecisionFormViewModel
import com.gurnoor.orbit.ui.decisions.DecisionScreen
import com.gurnoor.orbit.ui.decisions.DecisionViewModel
import com.gurnoor.orbit.ui.decisions.DecisionsScreen
import com.gurnoor.orbit.ui.decisions.DecisionsViewModel

/** Orbit 3.1: commitments and decisions (ORBIT_3_1_SPEC §3, §4). */
fun NavGraphBuilder.choiceScreens(nav: NavHostController, container: AppContainer) {
    fun leave() { if (!nav.popBackStack()) nav.goTab(TodayRoute) }

    composable<CommitmentsRoute> {
        val vm: CommitmentsViewModel = viewModel { CommitmentsViewModel(container) }
        // The calendar may have changed while we were away.
        LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
        CommitmentsScreen(vm, onNew = { nav.navigate(GateRoute()) }, onDecision = { nav.navigate(DecisionRoute(it)) })
    }
    composable<GateRoute> { back ->
        val vm: GateViewModel = viewModel { GateViewModel(container, back.toRoute<GateRoute>().dumpId) }
        // The gate is answered by now: the form takes its place.
        GateScreen(vm, onClose = ::leave, onDecision = { id -> nav.navigate(DecisionFormRoute(commitmentId = id)) { popUpTo<GateRoute> { inclusive = true } } })
    }
    composable<DecisionsRoute> {
        val vm: DecisionsViewModel = viewModel { DecisionsViewModel(container) }
        DecisionsScreen(vm, onNew = { nav.navigate(DecisionFormRoute()) }, onOpen = { nav.navigate(DecisionRoute(it)) })
    }
    composable<DecisionRoute> { back ->
        val id = back.toRoute<DecisionRoute>().id
        val vm: DecisionViewModel = viewModel { DecisionViewModel(container, id) }
        DecisionScreen(vm, onClose = ::leave, onEdit = { nav.navigate(DecisionFormRoute(id = id)) })
    }
    composable<DecisionFormRoute> { back ->
        val r = back.toRoute<DecisionFormRoute>()
        val vm: DecisionFormViewModel = viewModel { DecisionFormViewModel(container, r.id, r.dumpId, r.commitmentId) }
        DecisionFormScreen(vm, onClose = ::leave)
    }
}
