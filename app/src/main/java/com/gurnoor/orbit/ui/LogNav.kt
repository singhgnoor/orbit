package com.gurnoor.orbit.ui

import com.gurnoor.orbit.ui.evening.weekCards
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.domain.LogMode
import com.gurnoor.orbit.domain.XpRules
import com.gurnoor.orbit.ui.components.LogMotion
import com.gurnoor.orbit.ui.screens.log.AnchorsScreen
import com.gurnoor.orbit.ui.screens.log.AnchorsViewModel
import com.gurnoor.orbit.ui.screens.log.EveningLog
import com.gurnoor.orbit.ui.screens.log.LogActions
import com.gurnoor.orbit.ui.screens.log.LogViewModel
import com.gurnoor.orbit.ui.screens.log.MorningLog
import com.gurnoor.orbit.ui.screens.log.MorningViewModel
import com.gurnoor.orbit.ui.screens.log.SealedScreen
import com.gurnoor.orbit.ui.screens.log.modeChips
import com.gurnoor.orbit.ui.screens.rhythms.RhythmsActions
import com.gurnoor.orbit.ui.screens.rhythms.RhythmsScreen
import com.gurnoor.orbit.ui.screens.rhythms.RhythmsViewModel
import kotlinx.coroutines.flow.map

/** The Log tab (L1/L2 + Week) and the Day sealed / Month moment. */
fun NavGraphBuilder.logScreens(nav: NavHostController, container: AppContainer) {
    composable<LogRoute> { back ->
        val initial = back.toRoute<LogRoute>().mode?.let { runCatching { LogMode.valueOf(it) }.getOrNull() }
        TabPage { LogEntry(nav, container, initial) }
    }
    composable<AnchorsRoute> {
        val vm: AnchorsViewModel = viewModel { AnchorsViewModel(container) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        // Permissions may change in system settings while we're away.
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshPermissions(); onPauseOrDispose { } }
        TabPage { AnchorsScreen(vm, ui) }
    }
    composable<SealedRoute>(
        // The star flies first; the rest of the moment fades in after it lands (M5).
        enterTransition = { fadeIn(tween(LogMotion.FADE, delayMillis = LogMotion.SEAL_FLIGHT / 2)) },
    ) { back ->
        val r = back.toRoute<SealedRoute>()
        val vm: LogViewModel = viewModel(key = "log-sealed") { LogViewModel(container, null) }
        val ui by vm.ui.collectAsStateWithLifecycle()
        val xpToday by remember { container.xp.earnedOn(vm.today) }.collectAsState(initial = 0)
        val lifetime by container.xp.lifetime.collectAsState(initial = 0)
        val quiet by remember { container.settings.settings.map { Format.minutes(it.quietEndMinutes) } }.collectAsState(initial = "07:30")
        Page {
            if (ui.loaded) {
                SealedScreen(
                    ui = ui,
                    monthOnly = r.monthOnly,
                    celebrate = r.celebrate,
                    quietUntil = quiet,
                    xpToday = xpToday,
                    level = XpRules.level(lifetime),
                    onGoodnight = { nav.goTab(TodayRoute) },
                    onBack = { nav.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun LogEntry(nav: NavHostController, container: AppContainer, initial: LogMode?) {
    val vm: LogViewModel = viewModel(key = "log-${initial ?: "auto"}") { LogViewModel(container, initial) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val pop by vm.pop.collectAsStateWithLifecycle()
    val flight = com.gurnoor.orbit.ui.components.LocalStarFlight.current
    var week by rememberSaveable { mutableStateOf(false) }
    val onMode: (LogMode) -> Unit = { m -> week = false; vm.setMode(m) }

    // Plain paper until the day is read, never a page of zeros.
    if (!ui.loaded) return
    if (week) {
        val rvm: RhythmsViewModel = viewModel { RhythmsViewModel(container) }
        val rui by rvm.ui.collectAsStateWithLifecycle()
        RhythmsScreen(
            rui,
            RhythmsActions(
                onCheckIn = { rvm.checkIn(it) },
                onToggleRest = { rvm.toggleRest() },
                onSaveHabit = { rvm.saveHabit(it) },
                onArchiveHabit = { rvm.archiveHabit(it) },
                onHandOver = { rvm.handOver(it) },
                onUndo = { rvm.undo(it) },
                onSaveIntention = { t, n, r, h -> rvm.saveIntention(t, n, r, h) },
                onRedeem = { rvm.redeem(it) },
            ),
            afterHeader = { modeChips(ui.mode, true, onMode, onWeek = {}); weekCards(container) },
        )
        return
    }
    if (ui.loaded && ui.mode == LogMode.MORNING) {
        val mvm: MorningViewModel = viewModel { MorningViewModel(container) }
        val mui by mvm.ui.collectAsStateWithLifecycle()
        MorningLog(
            ui = mui,
            onConfirm = mvm::confirm,
            onRevealed = mvm::markRevealed,
            onToggleAnchor = mvm::toggle,
            onMode = onMode,
            onWeek = { week = true },
            onEditAnchors = { nav.navigate(AnchorsRoute) },
        )
        return
    }
    EveningLog(
        ui = ui,
        pop = pop,
        a = LogActions(
            onMode = onMode,
            onTap = vm::toggle,
            onStep = vm::step,
            onUndo = vm::undo,
            onMood = vm::setMood,
            onReason = vm::toggleReason,
            onRenameReason = vm::renameReason,
            onRemoveReason = vm::removeReason,
            onNote = vm::setNote,
            onSeal = {
                vm.seal {
                    flight.begin(com.gurnoor.orbit.ui.components.SkyDay(ui.today, ui.mood?.mood, logged = true, sealed = true))
                    nav.navigate(SealedRoute(monthOnly = false, celebrate = true))
                }
            },
            onUnseal = vm::unseal,
            onEditAnchors = { nav.navigate(AnchorsRoute) },
            onMonth = { nav.navigate(SealedRoute(monthOnly = true)) },
            shouldShimmer = vm::shouldShimmer,
        ),
        onWeek = { week = true },
        onLookBack = { nav.navigate(EveningRoute(alone = true)) },
    )
}
