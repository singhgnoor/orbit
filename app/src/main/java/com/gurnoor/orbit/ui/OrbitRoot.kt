package com.gurnoor.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.activity.compose.BackHandler
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import com.gurnoor.orbit.domain.XpRules
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.gurnoor.orbit.ui.components.DrawerDestination
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.LocalStarFlight
import com.gurnoor.orbit.ui.components.StarFlight
import com.gurnoor.orbit.ui.components.StarFlightOverlay
import com.gurnoor.orbit.ui.components.rememberAnimationsOn
import com.gurnoor.orbit.ui.components.LocalOpenDrawer
import com.gurnoor.orbit.ui.components.OrbitDrawerContent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

private const val MENU_DELAY_MS = 900L

// Type-safe routes.
@Serializable object TodayRoute
/** [evening] = step 2 of the one evening flow (ORBIT_3_SPEC §7). */
@Serializable data class PlanRoute(val forToday: Boolean = false, val evening: Boolean = false)
@Serializable object WindDownRoute
@Serializable object RevealRoute
@Serializable data class LogRoute(val mode: String? = null)
@Serializable data class SealedRoute(val monthOnly: Boolean = false, val celebrate: Boolean = false)
@Serializable object AnchorsRoute
@Serializable object DumpRoute
@Serializable object NotesRoute
@Serializable data class NoteEditorRoute(val id: Long = 0)
@Serializable object SettingsRoute
@Serializable object OnboardingRoute
@Serializable object CalendarSettingsRoute
/** Classes (CLASSES_SPEC K1), and one class ([id] 0 = a new one). */
@Serializable object ClassesRoute
@Serializable data class ClassRoute(val id: Long = 0)
/** Online courses (COURSES_SPEC O1), and one course ([id] 0 = a new one). */
@Serializable object CoursesRoute
@Serializable data class CourseRoute(val id: Long = 0)
/** Orbit 3 · Shape your day (full screen, no nav bar). [epochDay] = the logical date; [shift] opens Shift the rest. */
@Serializable data class ShapeRoute(val epochDay: Long, val shift: Boolean = false, val thenWindDown: Boolean = false)
@Serializable object EverydayRoute
/** Orbit 4 · Your week (W1). [current] = this week also on a Sunday, when it opens on the coming one otherwise. */
@Serializable data class WeekRoute(val current: Boolean = false, val evening: Boolean = false)
/** Orbit 3 · Phone (P1), from the drawer and the evening's phone line. */
@Serializable object PhoneRoute
/** Orbit 3.1 · What your week holds, and the gate before a new yes ([dumpId] = the thought it came from). */
@Serializable object CommitmentsRoute
@Serializable data class GateRoute(val dumpId: Long = 0)
/** How your choices turned out; one of them; and the form ([id] = changing one that is still open). */
@Serializable object DecisionsRoute
@Serializable data class DecisionRoute(val id: Long)
@Serializable data class DecisionFormRoute(val id: Long = 0, val dumpId: Long = 0, val commitmentId: Long = 0)
/** The one evening: step 1 (or just step 1 when [alone]); [short] opens the short night. */
@Serializable data class EveningRoute(val alone: Boolean = false, val short: Boolean = false)

private fun NavDestination?.tab(): NavTab? = when {
    this == null -> null
    hasRoute<TodayRoute>() -> NavTab.Today
    hasRoute<LogRoute>() || hasRoute<AnchorsRoute>() -> NavTab.Habits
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

/**
 * Jump to a place without piling up history: everything sits directly on top of Today, so one
 * Back always returns home. Used by the side menu, the Plan tab and notification deep links.
 */
internal fun NavHostController.goTop(route: Any) {
    if (route == TodayRoute) { goTab(TodayRoute); return }
    navigate(route) {
        popUpTo<TodayRoute> { inclusive = false }
        launchSingleTop = true
    }
}

private fun NavDestination?.drawerDestination(): DrawerDestination? = when {
    this == null -> null
    hasRoute<TodayRoute>() -> DrawerDestination.Today
    hasRoute<PlanRoute>() || hasRoute<WindDownRoute>() || hasRoute<EveningRoute>() || hasRoute<ShapeRoute>() -> DrawerDestination.Plan
    hasRoute<WeekRoute>() -> DrawerDestination.Week
    hasRoute<PhoneRoute>() -> DrawerDestination.Phone
    hasRoute<ClassesRoute>() || hasRoute<ClassRoute>() -> DrawerDestination.Classes
    hasRoute<CoursesRoute>() || hasRoute<CourseRoute>() -> DrawerDestination.Courses
    hasRoute<CommitmentsRoute>() || hasRoute<GateRoute>() -> DrawerDestination.Commitments
    hasRoute<DecisionsRoute>() || hasRoute<DecisionRoute>() || hasRoute<DecisionFormRoute>() -> DrawerDestination.Decisions
    hasRoute<LogRoute>() || hasRoute<SealedRoute>() || hasRoute<AnchorsRoute>() -> DrawerDestination.Habits
    hasRoute<DumpRoute>() -> DrawerDestination.Dump
    hasRoute<NotesRoute>() || hasRoute<NoteEditorRoute>() -> DrawerDestination.Notes
    hasRoute<SettingsRoute>() || hasRoute<CalendarSettingsRoute>() -> DrawerDestination.Settings
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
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
            DeepLink.PLAN -> nav.goTop(EveningRoute())
            DeepLink.TODAY -> nav.goTab(TodayRoute)
            DeepLink.PICK_ONE -> { com.gurnoor.orbit.ui.screens.today.TodayRequests.pickOne.value = true; nav.goTab(TodayRoute) }
            DeepLink.LOG -> nav.goTop(LogRoute())
            DeepLink.LOG_MORNING -> nav.goTop(LogRoute(com.gurnoor.orbit.domain.LogMode.MORNING.name))
            DeepLink.LOG_EVENING -> nav.goTop(LogRoute(com.gurnoor.orbit.domain.LogMode.EVENING.name))
        }
        onDeepLinkHandled()
    }

    val items = listOf(
        NavItem(NavTab.Today, stringResource(R.string.nav_today), OrbitIcons.Home),
        NavItem(NavTab.Plan, stringResource(R.string.nav_plan), OrbitIcons.CalendarCheck),
        NavItem(NavTab.Habits, stringResource(R.string.nav_habits), OrbitIcons.Flame),
        NavItem(NavTab.Dump, stringResource(R.string.nav_dump), OrbitIcons.Pen),
    )

    val animationsOn = rememberAnimationsOn()
    val starFlight = remember { StarFlight() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val name by remember { container.settings.settings.map { it.name }.distinctUntilChanged() }.collectAsState(initial = "")
    val xp by container.xp.lifetime.collectAsState(initial = 0)
    // System back closes the menu first.
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    // Any navigation (a notification, a widget, a deep link) lands on a closed menu.
    LaunchedEffect(entry?.id) { if (drawerState.isOpen) drawerState.snapTo(DrawerValue.Closed) }

    // The menu is built a moment after the first screen, not with it (or at once when opened early).
    var menuReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(MENU_DELAY_MS)
        menuReady = true
        // Read the next likely pages while nothing is moving.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { WarmPages.load(container) } }
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        // Opens from the menu button only (swiping from the edge is Android's back gesture); swipe closes it.
        gesturesEnabled = drawerState.isOpen,
        scrimColor = com.gurnoor.orbit.ui.theme.OrbitTheme.colors.scrim,
        drawerContent = {
            if (!menuReady && drawerState.targetValue == DrawerValue.Closed) {
                // Same width, so the drawer already knows how far it slides.
                Box(Modifier.width(com.gurnoor.orbit.ui.theme.OrbitTheme.sizes.drawerWidth).fillMaxHeight())
            } else OrbitDrawerContent(
                selected = entry?.destination.drawerDestination(),
                name = name,
                levelLine = stringResource(R.string.drawer_level, XpRules.level(xp), Format.number(xp)),
                onSelect = { d ->
                    scope.launch { drawerState.close() }
                    nav.goTop(
                        when (d) {
                            DrawerDestination.Today -> TodayRoute
                            DrawerDestination.Week -> WeekRoute()
                            DrawerDestination.Plan -> PlanRoute()
                            DrawerDestination.Habits -> LogRoute()
                            DrawerDestination.Dump -> DumpRoute
                            DrawerDestination.Notes -> NotesRoute
                            DrawerDestination.Phone -> PhoneRoute
                            DrawerDestination.Classes -> ClassesRoute
                            DrawerDestination.Courses -> CoursesRoute
                            DrawerDestination.Commitments -> CommitmentsRoute
                            DrawerDestination.Decisions -> DecisionsRoute
                            DrawerDestination.Settings -> SettingsRoute
                        },
                    )
                },
            )
        },
    ) {
    CompositionLocalProvider(LocalOpenDrawer provides if (onboarded) ({ scope.launch { drawerState.open() } }) else null) {
    // Edge-to-edge means adjustResize no longer shrinks the window, so lift everything above the
    // keyboard here. Inner imePadding() calls see the insets as consumed and add nothing extra.
    val imeOpen = WindowInsets.isImeVisible
    // The nav bar floats over the pages and each tab page keeps room for it (TabPage). So when a page
    // opens, nothing already on screen changes size: the page slides and the bar slips away.
    val barSpace = if (imeOpen) 0.dp else com.gurnoor.orbit.ui.theme.OrbitTheme.sizes.navBarHeight +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().background(com.gurnoor.orbit.ui.theme.OrbitTheme.colors.bgBase).imePadding()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalStarFlight provides starFlight, LocalAnimationsOn provides animationsOn, LocalBarSpace provides barSpace) {
            NavHost(
                navController = nav,
                startDestination = if (onboardingDone) TodayRoute else OnboardingRoute,
                enterTransition = NavMotion.enter,
                exitTransition = NavMotion.exit,
                popEnterTransition = NavMotion.popEnter,
                popExitTransition = NavMotion.popExit,
                // The back gesture drags the same slide (the default shrinks the page to a card).
                predictivePopEnterTransition = { NavMotion.dragEnter(this) },
                predictivePopExitTransition = { NavMotion.dragExit(this) },
            ) {
                composable<OnboardingRoute> {
                    var restoring by remember { mutableStateOf(false) }
                    if (restoring) com.gurnoor.orbit.backup.RestoreSheet(container, onDismiss = { restoring = false })
                    OnboardingScreen(onRestore = { restoring = true }, onFinish = { name ->
                        container.scope.launch {
                            container.settings.update { it.copy(name = name.trim(), onboardingDone = true) }
                            NudgeEngine.reschedule(container.appContext, container)
                        }
                        onboarded = true
                        nav.navigate(TodayRoute) { popUpTo(OnboardingRoute) { inclusive = true } }
                    })
                }
                composable<TodayRoute> { TabPage {
                    TodayEntry(
                        container = container,
                        onSettings = { nav.navigate(SettingsRoute) },
                        onPlan = { forToday -> nav.navigate(PlanRoute(forToday)) },
                        onReveal = { nav.navigate(RevealRoute) },
                        onDump = { nav.goTab(DumpRoute) },
                        onCloseDay = { nav.navigate(EveningRoute(alone = true)) },
                        onShape = { shift -> nav.navigate(ShapeRoute(container.clock.today().toEpochDay(), shift = shift)) },
                        onWeek = { current -> nav.navigate(WeekRoute(current)) },
                    )
                } }
                composable<PhoneRoute> {
                    val vm: com.gurnoor.orbit.ui.phone.PhoneViewModel = viewModel { com.gurnoor.orbit.ui.phone.PhoneViewModel(container) }
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    com.gurnoor.orbit.ui.phone.PhoneScreen(vm, onOpenAccess = {
                        runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                    // Coming back from usage access settings: read again.
                    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refresh(collect = true); onPauseOrDispose { } }
                }
                composable<EveningRoute> { back ->
                    val r = back.toRoute<EveningRoute>()
                    val vm: com.gurnoor.orbit.ui.evening.EveningViewModel = viewModel { com.gurnoor.orbit.ui.evening.EveningViewModel(container) }
                    val evUi by vm.ui.collectAsStateWithLifecycle()
                    val weekStep by container.week.eveningStep.collectAsStateWithLifecycle(false)
                    // After 23:00 the flow opens on the short night, with "Do the full evening" as the link.
                    val late = remember { container.clock.now().let { it.hour >= 23 || it.hour * 60 + it.minute < 4 * 60 } }
                    var short by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(r.short || (!r.alone && late)) }
                    if (short) {
                        com.gurnoor.orbit.ui.evening.ShortNightScreen(
                            vm, onDone = { nav.goTab(TodayRoute) }, onFull = if (r.short && !late) null else ({ short = false }),
                            onNotTonight = { nav.goTab(TodayRoute) },
                        )
                    } else {
                        // Log → Evening (or Today's "Close the day") after tomorrow is planned: step 1 alone (§7).
                        val alone = r.alone && evUi.tomorrowPlanned
                        com.gurnoor.orbit.ui.evening.EveningTodayScreen(
                            vm, alone = alone,
                            onNext = { if (alone) { if (!nav.popBackStack()) nav.goTab(TodayRoute) } else nav.navigate(PlanRoute(evening = true)) },
                            onShortNight = { short = true },
                            onAnchors = { nav.goTop(LogRoute(com.gurnoor.orbit.domain.LogMode.EVENING.name)) },
                            onPhone = { nav.navigate(PhoneRoute) },
                            weekStep = weekStep,
                        )
                    }
                }
                composable<PlanRoute> { back ->
                    val forToday = back.toRoute<PlanRoute>().forToday
                    val evening = back.toRoute<PlanRoute>().evening
                    val weekStep by container.week.eveningStep.collectAsStateWithLifecycle(false)
                    val vm: PlanViewModel = viewModel(key = "plan-$forToday-$evening") { PlanViewModel(container, forToday) }
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    val day by vm.day.collectAsStateWithLifecycle()
                    val calState by vm.calendarState.collectAsStateWithLifecycle()
                    val undoLine by vm.undo.collectAsStateWithLifecycle()
                    val commitments by vm.commitments.collectAsStateWithLifecycle()
                    PlanScreen(
                        ui = ui,
                        day = day,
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
                                // Sundays: the coming week first (ORBIT_4_SPEC §7).
                                else if (evening && weekStep) nav.navigate(WeekRoute(evening = true))
                                // Step 3 · Place: Shape tomorrow, then the wind-down.
                                else nav.navigate(ShapeRoute(container.clock.tomorrow().toEpochDay(), thenWindDown = true))
                            }
                        },
                        evening = evening,
                        weekStep = weekStep,
                        onShortNight = if (evening) ({ nav.navigate(EveningRoute(short = true)) }) else null,
                        onNotTonight = { vm.notTonight { if (!nav.popBackStack()) nav.goTab(TodayRoute) } },
                        dayActions = com.gurnoor.orbit.ui.screens.plan.PlanDayActions(
                            onAcceptBig3 = vm::acceptSuggestion,
                            onScheduleAt = { i, m, len -> vm.scheduleAt(i, m, len) },
                            onRemoveTime = { vm.removeTime(it) },
                            onAddContest = { vm.addContest(it) },
                            onDismissContest = { vm.dismissContest(it) },
                        ),
                        canWrite = calState?.canWrite == true,
                        listActions = com.gurnoor.orbit.ui.screens.plan.PlanListActions(
                            onCompleteTodo = vm::completeTodo,
                            onAddTodo = vm::addTodo,
                            onAlreadyDone = vm::alreadyDone,
                            onLetGo = vm::letGo,
                            onMoveQuick = vm::moveToQuickOnes,
                            onKeepBig3 = vm::keepInBigThree,
                            undo = undoLine,
                            onUndo = vm::undoLast,
                            onUndoGone = vm::undoGone,
                            commitments = commitments,
                            onPartOf = vm::partOf,
                        ),
                    )
                }
                composable<WindDownRoute> {
                    val vm: WindDownViewModel = viewModel { WindDownViewModel(container) }
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    WindDownScreen(
                        ui = ui,
                        onSave = vm::save,
                        onCloseDay = { nav.navigate(EveningRoute(alone = true)) },
                        onDone = { nav.goTab(TodayRoute) },
                        onChange = { nav.navigate(PlanRoute(evening = true)) { popUpTo<WindDownRoute> { inclusive = true } } },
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
                        integrations = settingsIntegrations(container) { nav.navigate(CalendarSettingsRoute) },
                        debugExtra = { com.gurnoor.orbit.ui.calendar.CalendarDebug(container) },
                    )
                }
                extraScreens(nav, container)
                logScreens(nav, container)
                choiceScreens(nav, container)
            }
            Box(Modifier.fillMaxSize().padding(bottom = if (tab != null) barSpace else 0.dp)) {
                com.gurnoor.orbit.ui.calendar.CalendarGate(
                    container,
                    active = entry?.destination?.let { it.hasRoute<TodayRoute>() || it.hasRoute<PlanRoute>() } == true,
                )
            }
            StarFlightOverlay(starFlight)
            }
        }
        // Tucked away while typing so the field keeps the room.
        AnimatedVisibility(
            visible = tab != null && !imeOpen,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = if (imeOpen) EnterTransition.None else NavMotion.barEnter,
            exit = if (imeOpen) ExitTransition.None else NavMotion.barExit,
        ) {
            OrbitNavBar(items, tab, onSelect = { t ->
                when (t) {
                    NavTab.Today -> nav.goTab(TodayRoute)
                    NavTab.Plan -> nav.goTop(EveningRoute())
                    NavTab.Habits -> nav.goTab(LogRoute())
                    NavTab.Dump -> nav.goTab(DumpRoute)
                }
            })
        }
    }
    }
    }
}
