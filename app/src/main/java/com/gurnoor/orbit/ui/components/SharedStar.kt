package com.gurnoor.orbit.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * The seal flight (M5): today's star leaves the SkyStrip and lands in the month. The two screens
 * report where their star sits and one small overlay ([StarFlightOverlay]) flies between them.
 * (This was a SharedTransitionLayout around the whole app. That lays every screen out twice, all
 * the time, for one animation a day, and made rows jump ahead of a card that was still opening.)
 */
@Stable
class StarFlight {
    internal var from: Rect? = null
    internal var to by mutableStateOf<Rect?>(null)
    internal var star by mutableStateOf<SkyDay?>(null)

    /** Call right before opening Day sealed. Without a known start there is simply no flight. */
    fun begin(day: SkyDay) {
        if (from == null) return
        to = null
        star = day
    }
}

val LocalStarFlight = staticCompositionLocalOf { StarFlight() }

/** Today's dot in the SkyStrip: where the flight starts. */
@Composable
fun Modifier.starLeavesHere(): Modifier {
    val flight = LocalStarFlight.current
    // Followed until the landing spot is known: sealing shifts the strip a little just before take-off.
    return onGloballyPositioned { if (flight.star == null || flight.to == null) flight.from = it.boundsInRoot() }
}

/** Today's star in the month: where it lands. */
@Composable
fun Modifier.starLandsHere(): Modifier {
    val flight = LocalStarFlight.current
    return onGloballyPositioned { if (flight.star != null) flight.to = it.boundsInRoot() }
}

/** Half the way to a point pushed to the side, then the rest, so the star swings rather than slides. */
internal fun flightCentre(from: Offset, to: Offset, t: Float): Offset {
    val mid = Offset((from.x + to.x) / 2 + (to.y - from.y) * 0.25f, (from.y + to.y) / 2)
    val (a, b, u) = if (t < 0.5f) Triple(from, mid, t * 2) else Triple(mid, to, t * 2 - 1)
    val e = LogMotion.EaseInOutCubic.transform(u)
    return Offset(a.x + (b.x - a.x) * e, a.y + (b.y - a.y) * e)
}

/** Drawn over the pages only while a star is in the air. */
@Composable
fun StarFlightOverlay(flight: StarFlight) {
    val star = flight.star ?: return
    val on = LocalAnimationsOn.current
    val t = remember(star) { Animatable(0f) }
    LaunchedEffect(star) {
        if (on) withTimeoutOrNull(1_000) { snapshotFlow { flight.to }.filterNotNull().first() }?.let {
            t.animateTo(1f, tween(LogMotion.SEAL_FLIGHT, easing = LinearEasing))
            // It stays until the month has faded in underneath with its own star.
            delay(150L + LogMotion.FADE)
        }
        flight.star = null
    }
    val from = flight.from ?: return
    val starSize = OrbitTheme.sizes.monthStar
    Box(Modifier.fillMaxSize()) {
        SkyStar(
            star, false, starSize,
            Modifier
                .offset {
                    val c = flightCentre(from.center, flight.to?.center ?: from.center, t.value)
                    val half = starSize.toPx() / 2
                    IntOffset((c.x - half).roundToInt(), (c.y - half).roundToInt())
                }
                .graphicsLayer {
                    // Starts at the strip's size and grows into the month's.
                    val start = (from.width / size.width).coerceIn(0.2f, 1.5f)
                    val s = start + (1f - start) * t.value
                    scaleX = s; scaleY = s
                },
        )
    }
}
