package com.gurnoor.orbit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** What a tile shows. Strings are resolved by the screen. */
data class AnchorTileState(
    val name: String,
    val detail: String,
    val status: String,
    val icon: String,
    val done: Boolean,
    /** Done through an auto source (status in powder, M3 shimmer on arrival). */
    val auto: Boolean,
    /** Counted anchor: 0…target dots instead of a toggle. */
    val target: Int = 1,
    val value: Int = 0,
)

/**
 * DAILY_LOG_SPEC §3 AnchorTile + motion M1 (press, circular reveal, check trim, haptic) and M3
 * (single shimmer when an auto tile arrives). [shimmer] is true only on the first view that day.
 */
@Composable
fun AnchorTile(
    s: AnchorTileState,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    shimmer: Boolean = false,
    stepperOpen: Boolean = false,
    onStep: (Int) -> Unit = {},
    xpPop: Int? = null,
    stateDone: String,
    stateOpen: String,
    undoLabel: String? = null,
) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    var touch by remember { mutableStateOf<Offset?>(null) }
    val scale by animateFloatAsState(
        if (pressed) 0.97f else 1f,
        if (on) spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium) else tween(0),
        label = "tilePress",
    )
    // Fill: circular reveal from the touch point (0 → diagonal), reversed on un-toggle.
    val fill = remember { Animatable(if (s.done) 1f else 0f) }
    val check = remember { Animatable(if (s.done) 1f else 0f) }
    val wasDone = remember { mutableStateOf(s.done) }
    LaunchedEffect(s.done) {
        if (s.done == wasDone.value) return@LaunchedEffect
        val becameDone = s.done
        wasDone.value = s.done
        if (becameDone && touch != null) Haptics.confirm(view)
        if (becameDone) {
            launchBoth(fill, check, on)
        } else {
            check.animateTo(0f, motion(on, LogMotion.CHECK_DRAW))
            fill.animateTo(0f, motion(on, LogMotion.TILE_FILL))
        }
        touch = null
    }
    val shimmerX = remember { Animatable(if (shimmer && on) 0f else 1f) }
    LaunchedEffect(shimmer) {
        if (shimmer && on) {
            shimmerX.snapTo(0f)
            shimmerX.animateTo(1f, tween(LogMotion.SHIMMER, easing = LinearEasing))
        }
    }
    val statusColor by animateColorAsState(if (s.done) c.textPowder else c.textMuted, motion(on, LogMotion.FADE), label = "status")
    val borderColor by animateColorAsState(if (s.done) c.accentPowder else Color.Transparent, motion(on, LogMotion.FADE), label = "border")
    val chipBg by animateColorAsState(if (s.done) c.bgCard else c.accentPowderWash, motion(on, LogMotion.TILE_FILL), label = "chip")
    val shape = OrbitTheme.shapes.xl
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)

    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .drawBehind {
                drawRect(c.bgCard)
                val r = fill.value * hypot(size.width, size.height)
                if (r > 0f) drawCircle(c.accentPowderWash, radius = r, center = touch ?: Offset(size.width, 0f))
            }
            .drawWithContent {
                drawContent()
                if (shimmerX.value in 0.001f..0.999f) {
                    val w = size.width
                    val x = -w + shimmerX.value * w * 3
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, c.bgCard.copy(alpha = 0.55f), Color.Transparent),
                            start = Offset(x, 0f), end = Offset(x + w * 0.6f, size.height),
                        ),
                    )
                }
            }
            .border(OrbitTheme.sizes.selectedBorder, borderColor, shape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { o ->
                        touch = o
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { tap() },
                    onLongPress = { if (long != null) long?.invoke() },
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Checkbox
                stateDescription = if (s.done) stateDone else stateOpen
                onClick { tap(); true }
                if (undoLabel != null && onLongPress != null) {
                    customActions = listOf(CustomAccessibilityAction(undoLabel) { onLongPress(); true })
                }
            }
            .padding(OrbitTheme.spacing.md),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(OrbitTheme.sizes.anchorIconChip).clip(OrbitTheme.shapes.md).background(chipBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OrbitIcons.logIcon(s.icon), null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                }
                Spacer(Modifier.weight(1f))
                DoneMark(fill = fill.value, check = check.value)
            }
            Spacer(Modifier.height(OrbitTheme.spacing.xl))
            Text(s.name, style = OrbitTheme.type.bodyStrong, color = c.textPrimary, maxLines = 2)
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            Text(s.detail, style = OrbitTheme.type.caption, color = c.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            if (stepperOpen && s.target > 1) {
                Stepper(s.target, s.value, onStep)
            } else {
                Text(s.status, style = OrbitTheme.type.caption, color = statusColor)
            }
        }
        // A tiny "+15" that drifts up once when a check-in earns XP.
        XpFloat(xpPop, Modifier.align(Alignment.TopEnd).padding(end = OrbitTheme.sizes.anchorMark + OrbitTheme.spacing.xs))
    }
}

private suspend fun launchBoth(fill: Animatable<Float, *>, check: Animatable<Float, *>, on: Boolean) = coroutineScope {
    launch { fill.animateTo(1f, motion(on, LogMotion.TILE_FILL)) }
    launch { check.animateTo(1f, motion(on, LogMotion.CHECK_DRAW, LogMotion.CHECK_DELAY)) }
}

/** Empty: dashed hairline circle. Done: filled powder circle with a white check drawn by path trim. */
@Composable
fun DoneMark(fill: Float, check: Float, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val dash = OrbitTheme.sizes.dashedStroke
    Canvas(modifier.size(OrbitTheme.sizes.anchorMark)) {
        val r = size.minDimension / 2
        if (fill < 1f) {
            drawCircle(
                c.lineHairline.copy(alpha = 1f - fill), radius = r - dash.toPx() / 2,
                style = Stroke(dash.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
            )
        }
        if (fill > 0f) drawCircle(c.textPowder, radius = r * fill.coerceIn(0f, 1f))
        if (check > 0f) {
            val p = Path().apply {
                moveTo(size.width * 0.30f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.65f)
                lineTo(size.width * 0.71f, size.height * 0.37f)
            }
            val m = PathMeasure().apply { setPath(p, false) }
            val seg = Path()
            m.getSegment(0f, m.length * check, seg, true)
            drawPath(seg, c.bgCard, style = Stroke(1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** 0…target dots for counted anchors (Codeforces 2 of 3). Tapping the current dot steps back one. */
@Composable
private fun Stepper(target: Int, value: Int, onStep: (Int) -> Unit) {
    val c = OrbitTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
        (1..target).forEach { i ->
            val filled = i <= value
            Box(
                Modifier
                    .size(OrbitTheme.sizes.stepperDot)
                    .clip(CircleShape)
                    .background(if (filled) c.textPowder else c.bgCardRaised)
                    .pointerInput(i, value) { detectTapGestures { onStep(if (i == value) i - 1 else i) } }
                    .semantics { role = Role.Button; stateDescription = "$i" },
                contentAlignment = Alignment.Center,
            ) {
                Text("$i", style = OrbitTheme.type.monoNum, color = if (filled) c.bgCard else c.textSecondary)
            }
        }
    }
}

/** "+15" in mono that rises 18dp and fades once (gentle reward; never loops). */
@Composable
fun XpFloat(amount: Int?, modifier: Modifier = Modifier) {
    val on = LocalAnimationsOn.current
    val t = remember { Animatable(1f) }
    var shown by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(amount) {
        if (amount == null || !on) return@LaunchedEffect
        shown = amount
        t.snapTo(0f)
        t.animateTo(1f, tween(LogMotion.XP_FLOAT, easing = LogMotion.EaseOutCubic))
        shown = null
    }
    val v = shown ?: return
    val rise = OrbitTheme.sizes.xpFloat
    Text(
        "+$v",
        style = OrbitTheme.type.monoNum,
        color = OrbitTheme.colors.textPowder,
        modifier = modifier
            .offset(y = -rise * t.value)
            .graphicsLayer { alpha = 1f - t.value * t.value },
    )
}
