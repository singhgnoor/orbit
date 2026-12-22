package com.gurnoor.orbit.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme

/**
 * How screens change. Between the main places (tabs, side menu) a light fade: they sit side by side.
 * Going *into* something slides the new page over, and back slides it away; on Android 14+ the back
 * gesture drags that same slide with the finger. Slides only move finished pages (no fading of whole
 * screens), which is the cheapest thing to draw on an old phone.
 */
internal object NavMotion {
    private const val SLIDE_MS = 300
    private const val FADE_IN_MS = 180
    private const val FADE_OUT_MS = 120

    /** Starts fast and settles gently, so the page answers the tap at once. Nothing bounces. */
    private val Settle = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private val slide: FiniteAnimationSpec<IntOffset> = tween(SLIDE_MS, easing = Settle)

    /** The page underneath moves a quarter as far, which reads as depth. */
    private const val UNDER = 4

    private fun NavBackStackEntry.isMainPlace(): Boolean = with(destination) {
        when {
            // Step 2 of the evening comes after step 1, so it slides.
            hasRoute<PlanRoute>() -> !toRoute<PlanRoute>().evening
            else -> hasRoute<TodayRoute>() || hasRoute<EveningRoute>() || hasRoute<LogRoute>() || hasRoute<DumpRoute>() ||
                hasRoute<NotesRoute>() || hasRoute<PhoneRoute>() || hasRoute<CommitmentsRoute>() || hasRoute<DecisionsRoute>() ||
                hasRoute<SettingsRoute>()
        }
    }

    /** The reveal and the sealed day are moments of their own (the star flies between screens); they fade. */
    private fun NavBackStackEntry.isMoment(): Boolean = with(destination) {
        hasRoute<RevealRoute>() || hasRoute<SealedRoute>() || hasRoute<OnboardingRoute>()
    }

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.fades(): Boolean =
        initialState.isMoment() || targetState.isMoment() || (initialState.isMainPlace() && targetState.isMainPlace())

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { if (fades()) fadeIn(tween(FADE_IN_MS, easing = OrbitMotion.Decelerate)) else slideInHorizontally(slide) { it } }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { if (fades()) fadeOut(tween(FADE_OUT_MS)) else slideOutHorizontally(slide) { -it / UNDER } }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { if (fades()) fadeIn(tween(FADE_IN_MS, easing = OrbitMotion.Decelerate)) else slideInHorizontally(slide) { -it / UNDER } }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { if (fades()) fadeOut(tween(FADE_OUT_MS)) else slideOutHorizontally(slide) { it } }

    /** The same slide under the finger during a back gesture: even steps, so the page stays with the thumb. */
    private val drag: FiniteAnimationSpec<IntOffset> = tween(SLIDE_MS, easing = LinearEasing)
    val dragEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { if (fades()) popEnter() else slideInHorizontally(drag) { -it / UNDER } }
    val dragExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { if (fades()) popExit() else slideOutHorizontally(drag) { it } }

    /** The nav bar slips down as a page opens and comes back up with the tab. */
    val barEnter: EnterTransition = slideInVertically(slide) { it }
    val barExit: ExitTransition = slideOutVertically(slide) { it }
}

/** Room the floating nav bar takes from a tab page (0 while the keyboard is open). */
internal val LocalBarSpace = compositionLocalOf { 0.dp }

/** A page with the nav bar under it. */
@Composable
internal fun TabPage(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().background(OrbitTheme.colors.bgBase).padding(bottom = LocalBarSpace.current)) { content() }

/** A page that may still be loading: solid paper from the first frame, so there is something to slide. */
@Composable
internal fun Page(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(OrbitTheme.colors.bgBase)) { content() }
