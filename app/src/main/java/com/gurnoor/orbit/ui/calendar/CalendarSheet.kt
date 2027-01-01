package com.gurnoor.orbit.ui.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.Tag
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Opens [CalendarSheet] and closes it with the same motion (CM1). */
class SheetController {
    var closing by mutableStateOf(false)
        internal set
    internal var onClosed: (() -> Unit)? = null

    /** Slides out, then calls [then]. */
    fun close(then: () -> Unit) {
        onClosed = then
        closing = true
    }
}

@Composable
fun rememberSheetController() = remember { SheetController() }

/**
 * CALENDAR_SPEC §3 CalendarSheet: white, top radius 28, 24dp sides, a 36×4 hairline handle and a
 * ~30% umber scrim. Never full-screen: the content scrolls inside 90% of the height.
 * CM1: slides up 280 ms FastOutSlowIn while the scrim fades in over 200 ms; dragging down dismisses
 * (= [onDismiss], which C1 treats as "Not now"). Snaps when animations are off.
 */
@Composable
fun CalendarSheet(
    controller: SheetController,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val on = LocalAnimationsOn.current
    Dialog(
        onDismissRequest = { controller.close(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        val scope = rememberCoroutineScope()
        val scrim = remember { Animatable(0f) }
        val slide = remember { Animatable(1f) } // 1 = fully below, 0 = open
        var sheetHeight by remember { mutableStateOf(1f) }
        val drag = remember { Animatable(0f) }

        LaunchedEffect(Unit) {
            if (on) {
                launch { scrim.animateTo(0.3f, tween(200)) }
                slide.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            } else {
                scrim.snapTo(0.3f); slide.snapTo(0f)
            }
        }
        LaunchedEffect(controller.closing) {
            if (!controller.closing) return@LaunchedEffect
            if (on) {
                launch { scrim.animateTo(0f, tween(200)) }
                slide.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            }
            controller.onClosed?.invoke()
            controller.onClosed = null
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val maxH = maxHeight
            Box(
                Modifier.fillMaxSize()
                    .background(OrbitTheme.colors.textPrimary.copy(alpha = scrim.value))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { controller.close(onDismiss) },
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxH * 0.92f)
                    .offset { IntOffset(0, (slide.value * sheetHeight + drag.value).roundToInt()) }
                    .graphicsLayer { }
                    .clip(OrbitTheme.shapes.sheet)
                    .background(OrbitTheme.colors.bgCard)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .onSizeChanged { sheetHeight = it.height.toFloat() }
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { d -> scope.launch { drag.snapTo((drag.value + d).coerceAtLeast(0f)) } },
                        onDragStopped = { v ->
                            if (drag.value > sheetHeight * 0.25f || v > 1800f) controller.close(onDismiss)
                            else scope.launch { drag.animateTo(0f, tween(if (on) OrbitMotion.SHORT else 0)) }
                        },
                    )
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = OrbitTheme.spacing.sm), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(OrbitTheme.sizes.sheetHandleWidth, OrbitTheme.sizes.sheetHandleHeight)
                            .clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.lineHairline),
                    )
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = OrbitTheme.spacing.screen)
                        .padding(top = OrbitTheme.spacing.lg, bottom = OrbitTheme.spacing.md),
                    content = content,
                )
            }
        }
    }
}


/** The kicker row with the calendar icon chip: "FROM YOUR DUMP" / title. */
@Composable
fun SheetTitle(kicker: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(OrbitTheme.sizes.iconTile + OrbitTheme.spacing.xxs).clip(OrbitTheme.shapes.md).background(OrbitTheme.colors.accentPowderWash),
            contentAlignment = Alignment.Center,
        ) {
            Icon(com.gurnoor.orbit.ui.components.OrbitIcons.Calendar, stringResource(R.string.cal_icon_cd), tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
        }
        Spacer(Modifier.width(OrbitTheme.spacing.md))
        Column {
            Text(kicker, style = OrbitTheme.type.labelCaps, color = OrbitTheme.colors.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.xxs / 2))
            Text(title, style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary)
        }
    }
}

/**
 * C1 EventPreviewCard: paper card, radius lg, 4dp colour bar, title, neutral kind tag, mono
 * date/time line and the caption. CM4: [shrink] 0 → 1 folds it into the inbox item's dot.
 */
@Composable
fun EventPreviewCard(title: String, kindTag: String?, whenLine: String, caption: String, colour: Color, modifier: Modifier = Modifier, shrink: Float = 0f) {
    val c = OrbitTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .graphicsLayer {
                val s = 1f - shrink * 0.96f
                scaleX = s; scaleY = s
                alpha = 1f - shrink * shrink
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.04f, 0f)
                translationY = -shrink * size.height * 3f
            }
            .clip(OrbitTheme.shapes.lg)
            .background(c.bgBase),
    ) {
        Box(Modifier.fillMaxHeight().width(OrbitTheme.sizes.previewBar).background(colour))
        Column(Modifier.padding(start = OrbitTheme.spacing.md, end = OrbitTheme.spacing.md, top = OrbitTheme.spacing.md, bottom = OrbitTheme.spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, style = OrbitTheme.type.bodyLg.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                    color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (kindTag != null) {
                    Spacer(Modifier.width(OrbitTheme.spacing.xs))
                    Tag(kindTag)
                }
            }
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            Text(whenLine, style = OrbitTheme.type.monoMd, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            Text(caption, style = OrbitTheme.type.caption, color = c.textSecondary)
        }
    }
}


/** C2 ColourSwatchRow: seven 24dp dots in 36dp touch frames; the selected one gets a 2dp powder ring. */
@Composable
fun ColourSwatchRow(selected: CalColour, onPick: (CalColour) -> Unit, names: (CalColour) -> String, modifier: Modifier = Modifier) {
    val cal = OrbitTheme.colors.calendar
    val s = OrbitTheme.sizes
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        CalColour.entries.forEach { colour ->
            val isSel = colour == selected
            val name = names(colour)
            Box(
                Modifier.size(s.swatchFrame + OrbitTheme.spacing.xs)
                    .clip(OrbitTheme.shapes.pill)
                    .clickable(role = Role.RadioButton) { onPick(colour) }
                    .semantics { contentDescription = name; this.selected = isSel },
                contentAlignment = Alignment.Center,
            ) {
                if (isSel) Box(Modifier.size(s.swatch + (s.swatchRing + s.swatchRingGap) * 2).border(s.swatchRing, OrbitTheme.colors.textPowder, OrbitTheme.shapes.pill))
                Box(Modifier.size(s.swatch).clip(OrbitTheme.shapes.pill).background(cal.forKey(colour.key)!!))
            }
        }
    }
}

/** C2 GentleNote: powder-wash, radius 14, Label + Caption and an optional white pill ("Use 16:00"). */
@Composable
fun GentleNote(title: String?, body: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(OrbitTheme.shapes.note).background(OrbitTheme.colors.accentPowderWash)
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (title != null) Text(title, style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary)
            Text(body, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
        if (action != null) {
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
            Text(
                action, style = OrbitTheme.type.label, color = OrbitTheme.colors.textPowder,
                modifier = Modifier.clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.bgCard)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xs),
            )
        }
    }
}

/** A calm snackbar: white card on paper, one line and "Undo". Disappears after [millis]. */
@Composable
fun UndoSnackbar(message: String?, onUndo: () -> Unit, onTimeout: () -> Unit, modifier: Modifier = Modifier, millis: Long = 5_000, showUndo: Boolean = true,
    /** False inside a screen's bottom area, which already has the side padding. */
    inset: Boolean = true,
) {
    val on = LocalAnimationsOn.current
    LaunchedEffect(message) {
        if (message != null) { delay(millis); onTimeout() }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = if (on) fadeIn(tween(OrbitMotion.SHORT)) + slideInVertically(tween(OrbitMotion.MEDIUM)) { it / 2 } else fadeIn(tween(0)),
        exit = if (on) fadeOut(tween(OrbitMotion.SHORT)) + slideOutVertically(tween(OrbitMotion.SHORT)) { it / 2 } else fadeOut(tween(0)),
        modifier = modifier,
    ) {
        var last by remember { mutableStateOf(message ?: "") }
        if (message != null) last = message
        Row(
            Modifier.padding(horizontal = if (inset) OrbitTheme.spacing.screen else OrbitTheme.spacing.xxs * 0, vertical = OrbitTheme.spacing.sm)
                .fillMaxWidth()
                .shadow(OrbitTheme.spacing.xs, OrbitTheme.shapes.lg, ambientColor = OrbitTheme.colors.textPrimary.copy(alpha = 0.2f), spotColor = OrbitTheme.colors.textPrimary.copy(alpha = 0.2f))
                .clip(OrbitTheme.shapes.lg)
                .background(OrbitTheme.colors.bgCard)
                .padding(start = OrbitTheme.spacing.md, end = OrbitTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(last, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary, modifier = Modifier.weight(1f).padding(vertical = OrbitTheme.spacing.md))
            if (showUndo) Text(
                stringResource(R.string.cal_snack_undo), style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPowder,
                modifier = Modifier.clip(OrbitTheme.shapes.sm).clickable(role = Role.Button, onClick = onUndo)
                    .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.sm),
            )
        }
    }
}

@Preview(widthDp = 412, showBackground = true)
@Composable
private fun PartsPreview() = OrbitTheme {
    Column(Modifier.background(OrbitTheme.colors.bgCard).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SheetTitle("FROM YOUR DUMP", "Add to your calendar?")
        EventPreviewCard("CS101 quiz", "Quiz", "Tue 10 Nov · 10:00 – 11:00", "Orbit calendar · Banana · reminder 30 min before", OrbitTheme.colors.calendar.banana)
        ColourSwatchRow(CalColour.SAGE, {}, { it.name })
        GentleNote("Your Fix login page block is 14:00–16:00.", "16:00–17:30 is free. Keeping both is fine too.", "Use 16:00", {})
        UndoSnackbar("Added to Orbit calendar", {}, {})
    }
}
