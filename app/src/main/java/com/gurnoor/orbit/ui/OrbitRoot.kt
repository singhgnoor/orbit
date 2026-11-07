package com.gurnoor.orbit.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.gurnoor.orbit.DeepLink
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.ui.components.NavItem
import com.gurnoor.orbit.ui.components.NavTab
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitNavBar
import com.gurnoor.orbit.ui.screens.onboarding.OnboardingScreen
import com.gurnoor.orbit.ui.screens.plan.PlanScreen
import com.gurnoor.orbit.ui.screens.plan.PlanViewModel
import com.gurnoor.orbit.ui.screens.settings.SettingsScreen
import com.gurnoor.orbit.ui.screens.settings.SettingsViewModel
import com.gurnoor.orbit.ui.screens.today.TodayEntry
import com.gurnoor.orbit.ui.screens.winddown.WindDownScreen
import com.gurnoor.orbit.ui.screens.winddown.WindDownViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// Type-safe routes.
@Serializable object TodayRoute
@Serializable data class PlanRoute(val forToday: Boolean = false)
@Serializable object WindDownRoute
@Serializable object RevealRoute
@Serializable object RhythmsRoute
@Serializable object DumpRoute
@Serializable object NotesRoute
@Serializable data class NoteEditorRoute(val id: Long = 0)
@Serializable object SettingsRoute
@Serializable object OnboardingRoute

private fun NavDestination?.tab(): NavTab? = when {
    this == null -> null
    hasRoute<TodayRoute>() -> NavTab.Today
    hasRoute<RhythmsRoute>() -> NavTab.Habits
    hasRoute<DumpRoute>() || hasRoute<NotesRoute>() -> NavTab.Dump
    else -> null
}

/**
 * Switch tabs without stacking copies; each tab keeps its scroll state.
 * Today is the start destination, so going "home" just pops back to it — navigating to it with
 * restoreState would bring back whatever stack was saved under it (e.g. Wind-down).
 */
internal fun NavHostController.goTab(route: Any) {
    if (route == TodayRoute) {
        if (!popBackStack<TodayRoute>(inclusive = false)) navigate(TodayRoute)
        return
    }
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun OrbitRoot(
    container: AppContainer,
    onboardingDone: Boolean,
    deepLink: DeepLink?,
    onDeepLinkHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val tab = entry?.destination.tab()
    var onboarded by remember { mutableStateOf(onboardingDone) }

    LaunchedEffect(deepLink, onboarded) {
        if (deepLink == null || !onboarded) return@LaunchedEffect
        when (deepLink) {
            DeepLink.PLAN -> nav.navigate(PlanRoute()) { launchSingleTop = true }
            DeepLink.TODAY -> nav.goTab(TodayRoute)
        }
        onDeepLinkHandled()
    }

    val items = listOf(
        NavItem(NavTab.Today, stringResource(R.string.nav_today), OrbitIcons.Home),
        NavItem(NavTab.Plan, stringResource(R.string.nav_plan), OrbitIcons.CalendarCheck),
        NavItem(NavTab.Habits, stringResource(R.string.nav_habits), OrbitIcons.Flame),
        NavItem(NavTab.Dump, stringResource(R.string.nav_dump), OrbitIcons.Pen),
    )

    Column(Modifier.fillMaxSize().background(com.gurnoor.orbit.ui.theme.OrbitTheme.colors.bgBase)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            NavHost(
                navController = nav,
                startDestination = if (onboardingDone) TodayRoute else OnboardingRoute,
                enterTransition = { fadeIn(tween(220)) },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { fadeOut(tween(180)) },
            ) {
                composable<OnboardingRoute> {
                    OnboardingScreen(onFinish = { name ->
                        container.scope.launch {
                            container.settings.update { it.copy(name = name.trim(), onboardingDone = true) }
                            NudgeEngine.reschedule(container.appContext, container)
                        }
                        onboarded = true
                        nav.navigate(TodayRoute) { popUpTo(OnboardingRoute) { inclusive = true } }
                    })
                }
                composable<TodayRoute> {
                    TodayEntry(
                        container = container,
                        onSettings = { nav.navigate(SettingsRoute) },
                        onPlan = { forToday -> nav.navigate(PlanRoute(forToday)) },
                        onReveal = { nav.navigate(RevealRoute) },
                        onDump = { nav.goTab(DumpRoute) },
                    )
                }
                composable<PlanRoute> { back ->
                    val forToday = back.toRoute<PlanRoute>().forToday
                    val vm: PlanViewModel = viewModel(key = "plan-$forToday") { PlanViewModel(container, forToday) }
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    val calendar by remember { container.calendarSummary(forToday) }.collectAsState(initial = null)
                    PlanScreen(
                        ui = ui,
                        calendar = calendar,
                        today = container.clock.today(),
                        onEnergy = vm::setEnergy,
                        onCapture = vm::captureThought,
                        onFinishEmptyHead = vm::finishEmptyHead,
                        onToggle = vm::toggle,
                        onClearSlot = vm::clearSlot,
                        onAddNew = vm::addNew,
                        onSet = {
                            vm.setPlan {
                                if (forToday) nav.popBackStack()
                                else nav.navigate(WindDownRoute) { popUpTo<PlanRoute> { inclusive = true } }
                            }
                        },
                        onNotTonight = { vm.notTonight { if (!nav.popBackStack()) nav.goTab(TodayRoute) } },
                    )
                }
                composable<WindDownRoute> {
                    val vm: WindDownViewModel = viewModel { WindDownViewModel(container) }
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    WindDownScreen(
                        ui = ui,
                        onSave = vm::save,
                        onDone = { nav.goTab(TodayRoute) },
                        onChange = { nav.navigate(PlanRoute()) { popUpTo<WindDownRoute> { inclusive = true } } },
                    )
                }
                composable<SettingsRoute> {
                    val vm: SettingsViewModel = viewModel { SettingsViewModel(container) }
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    val message by vm.messages.collectAsState(initial = null)
                    val done = stringResource(R.string.debug_done)
                    val quiet = stringResource(R.string.debug_quiet)
                    SettingsScreen(
                        ui = ui,
                        message = message,
                        onBack = { nav.popBackStack() },
                        onUpdate = vm::update,
                        onSaveTreat = { vm.saveTreat(it) },
                        onArchiveTreat = { vm.archiveTreat(it) },
                        onFire = { vm.fire(it, quiet, done) },
                        onShiftDay = { vm.shiftDay(it, done) },
                        onSeed = { vm.seed(done) },
                        onClear = { vm.clear(done) },
                        integrations = settingsIntegrations(container),
                    )
                }
                extraScreens(nav, container)
            }
        }
        if (tab != null) {
            OrbitNavBar(items, tab, onSelect = { t ->
                when (t) {
                    NavTab.Today -> nav.goTab(TodayRoute)
                    NavTab.Plan -> nav.navigate(PlanRoute()) { launchSingleTop = true }
                    NavTab.Habits -> nav.goTab(RhythmsRoute)
                    NavTab.Dump -> nav.goTab(DumpRoute)
                }
            })
        }
    }
}
