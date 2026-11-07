package com.gurnoor.orbit.ui.screens.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Compose half of the splash → intro handoff (docs/notes/b-splash-intro-handoff.md).
 * Draws the mark exactly where the system splash icon was ([origin], screen px), removes the
 * system view on the first frame, then: mark rises 56dp and scales to 0.72 → "Orbit" fades up →
 * tagline → hold → crossfade away. A tap anywhere skips to the crossfade.
 */
@Composable
fun IntroOverlay(
    origin: Rect?,
    onFirstFrame: () -> Unit,
    onFinished: () -> Unit,
) {
    val density = LocalDensity.current
    val sizes = OrbitTheme.sizes
    val rise = remember { Animatable(0f) }
    val word = remember { Animatable(0f) }
    val tag = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    var screenOffset by remember { mutableStateOf<Offset?>(null) }
    var skipping by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val firstFrame by rememberUpdatedState(onFirstFrame)
    val finished by rememberUpdatedState(onFinished)

    suspend fun crossfade() {
        fade.animateTo(0f, tween(250, easing = OrbitMotion.Standard))
        finished()
    }

    LaunchedEffect(Unit) {
        withFrameNanos { } // our copy of the mark is on screen now
        firstFrame()
        launch { rise.animateTo(1f, tween(360, easing = OrbitMotion.Standard)) }
        delay(360)
        launch { word.animateTo(1f, tween(300, easing = OrbitMotion.Decelerate)) }
        delay(120)
        launch { tag.animateTo(1f, tween(300, easing = OrbitMotion.Decelerate)) }
        delay(300 + 450)
        if (!skipping) crossfade()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { screenOffset = it.positionOnScreen() }
            .graphicsLayer { alpha = fade.value }
            .background(OrbitTheme.colors.bgBase)
            .pointerInput(Unit) {
                detectTapGestures {
                    if (!skipping) {
                        skipping = true
                        scope.launch { crossfade() }
                    }
                }
            },
    ) {
        val fallbackSize = with(density) { sizes.introMark.toPx() }
        val w = origin?.width?.takeIf { it > 0f } ?: fallbackSize
        val h = origin?.height?.takeIf { it > 0f } ?: fallbackSize
        val rootW = with(density) { maxWidth.toPx() }
        val rootH = with(density) { maxHeight.toPx() }
        val off = screenOffset ?: Offset.Zero
        val left = origin?.left?.minus(off.x) ?: ((rootW - w) / 2f)
        val top = origin?.top?.minus(off.y) ?: ((rootH - h) / 2f)
        val risePx = with(density) { sizes.introRise.toPx() }
        val scale = 1f - 0.28f * rise.value

        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .offset { IntOffset(left.roundToInt(), (top - risePx * rise.value).roundToInt()) }
                .size(with(density) { w.toDp() }, with(density) { h.toDp() })
                .graphicsLayer { scaleX = scale; scaleY = scale },
        )

        // The mark's drawn content spans roughly ±17 of 108 grid units vertically; text sits under it.
        val markCenterY = top + h / 2f - risePx
        val markBottom = markCenterY + h * (17f / 108f) * 0.72f
        val textRise = with(density) { sizes.introTextRise.toPx() }
        val gap = with(density) { OrbitTheme.spacing.xl.toPx() }
        val wordTop = markBottom + gap
        val wordHeight = with(density) { OrbitTheme.type.wordmark.lineHeight.toPx() }
        Text(
            stringResource(R.string.app_name),
            style = OrbitTheme.type.wordmark,
            color = OrbitTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, (wordTop + textRise * (1f - word.value)).roundToInt()) }
                .graphicsLayer { alpha = word.value },
        )
        Text(
            stringResource(R.string.tagline),
            style = OrbitTheme.type.bodyMd.copy(fontSize = OrbitTheme.type.bodyEmphasis.fontSize),
            color = OrbitTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, (wordTop + wordHeight + gap / 3f + textRise * (1f - tag.value)).roundToInt()) }
                .graphicsLayer { alpha = tag.value },
        )
    }
}
