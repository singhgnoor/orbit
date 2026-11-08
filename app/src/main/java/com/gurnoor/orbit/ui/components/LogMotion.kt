package com.gurnoor.orbit.ui.components

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Daily log motion (DAILY_LOG_SPEC §7). With "Remove animations" (animator scale 0) every log
 * animation snaps; nothing loops anywhere.
 */
object LogMotion {
    val EaseOutCubic: Easing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)
    val EaseInOutCubic: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    val EaseOutQuart: Easing = CubicBezierEasing(0.25f, 1f, 0.5f, 1f)

    const val TILE_FILL = 320
    const val CHECK_DRAW = 220
    const val CHECK_DELAY = 80
    const val RING = 450
    const val SHIMMER = 600
    const val HALO = 260
    const val FADE = 200
    const val CHIP_STAGGER = 30
    const val SEAL_FLIGHT = 600
    const val SEAL_POP = 240
    const val SCORE = 800
    const val BAR_STAGGER = 80
    const val WEEK_BAR = 400
    const val WEEK_STAGGER = 40
    const val XP_FLOAT = 900
}

val LocalAnimationsOn: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { true }

@Composable
fun rememberAnimationsOn(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) != 0f
    }
}

/** A tween that snaps when animations are off. */
fun <T> motion(on: Boolean, duration: Int, delay: Int = 0, easing: Easing = FastOutSlowInEasing): FiniteAnimationSpec<T> =
    if (on) tween(duration, delay, easing) else snap()

object Haptics {
    fun confirm(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
    }

    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}
