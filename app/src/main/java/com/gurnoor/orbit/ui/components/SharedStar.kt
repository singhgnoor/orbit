package com.gurnoor.orbit.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** Provided around the NavHost so screens can share the "today" star (M5). */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

const val TODAY_STAR_KEY = "today-star"

/**
 * The seal flight: 600ms EaseInOutCubic along an arc (a curved keyframe halfway, pushed to the
 * side so the star swings rather than slides). Snaps when animations are off.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
private fun arcTransform(on: Boolean) = BoundsTransform { initial: Rect, target: Rect ->
    if (!on) return@BoundsTransform snap()
    val mid = Rect(
        offset = Offset(
            (initial.left + target.left) / 2 + (target.top - initial.top) * 0.25f,
            (initial.top + target.top) / 2,
        ),
        size = initial.size,
    )
    keyframes {
        durationMillis = LogMotion.SEAL_FLIGHT
        initial at 0 using LogMotion.EaseInOutCubic
        mid at LogMotion.SEAL_FLIGHT / 2 using LogMotion.EaseInOutCubic
        target at LogMotion.SEAL_FLIGHT
    }
}

/** Marks the today star so it flies between the SkyStrip (L1) and the MonthSky (L3). */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.todayStar(): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val nav = LocalNavScope.current ?: return this
    val on = LocalAnimationsOn.current
    return with(shared) {
        this@todayStar.sharedElement(rememberSharedContentState(TODAY_STAR_KEY), nav, boundsTransform = arcTransform(on))
    }
}
