package com.gurnoor.orbit.capture

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.BlockedReason
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.CalendarOffer
import com.gurnoor.orbit.domain.CaptureMachine.State
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.Confidence
import com.gurnoor.orbit.domain.EventKind
import com.gurnoor.orbit.domain.ParsedDump
import com.gurnoor.orbit.domain.TypingReason
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.theme.OrbitMotion as Motion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** The calendar chip's own state after "+ Add to calendar" (CALENDAR_SPEC 5.6). */
data class ChipState(val adding: Boolean = false, val ledgerId: Long? = null)

/** Everything the sheet can ask for. */
class CaptureActions(
    val onDismiss: () -> Unit = {},
    val onTypeInstead: () -> Unit = {},
    val onTapMic: () -> Unit = {},
    val onTextChanged: (String) -> Unit = {},
    val onSubmit: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onTouch: () -> Unit = {},
    val onAllowMic: () -> Unit = {},
    val onAddToCalendar: () -> Unit = {},
    val onRemoveFromCalendar: () -> Unit = {},
)

/**
 * The capture sheet over whatever is behind (QUICK_CAPTURE_SPEC §3, §6). Slides up on open,
 * slides down when [closing], then calls [onExited] (the activity finishes its task there).
 */
@Composable
fun CaptureScreen(
    state: State,
    locked: Boolean,
    hasMic: Boolean,
    rms: Float,
    chip: ChipState,
    closing: Boolean,
    touched: Boolean = false,
    onExited: () -> Unit,
    actions: CaptureActions,
) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = !closing
    LaunchedEffect(visible.currentState, visible.isIdle, closing) {
        if (closing && visible.isIdle && !visible.currentState) onExited()
    }
    val scrimAlpha by animateFloatAsState(if (closing || !visible.targetState) 0f else 1f, tween(Motion.SHORT), label = "scrim")

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .background(OrbitTheme.colors.captureScrim.copy(alpha = OrbitTheme.colors.captureScrim.alpha * scrimAlpha))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = actions.onDismiss),
        )
        AnimatedVisibility(
            visibleState = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(280, easing = Motion.Standard)) { it },
            exit = slideOutVertically(tween(220, easing = Motion.Standard)) { it },
        ) {
            SheetShell(onDismiss = actions.onDismiss, onTouch = if (state is State.Saved) actions.onTouch else null) {
                AnimatedContent(
                    targetState = state,
                    contentKey = { it::class },
                    transitionSpec = { (fadeIn(tween(Motion.SHORT)) togetherWith fadeOut(tween(Motion.SHORT / 2))).using(SizeTransform(clip = false)) },
                    label = "capture-state",
                ) { s ->
                    Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.lg)) {
                        when (s) {
                            is State.Listening -> ListeningContent(s, rms, actions)
                            is State.Typing -> TypingContent(s, hasMic && s.reason != TypingReason.NO_MIC_PERMISSION, actions)
                            is State.Saved -> SavedContent(s, locked, chip, touched, actions)
                            is State.Blocked -> BlockedContent(s.reason, actions)
                            State.Closed -> Unit
                        }
                    }
                }
            }
        }
    }
}

/** White, top radius 28, 24dp sides, a 36×4 handle; drag down past 25% to dismiss (which saves). */
@Composable
private fun SheetShell(onDismiss: () -> Unit, onTouch: (() -> Unit)?, content: @Composable () -> Unit) {
    var drag by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(1) }
    val settle by animateFloatAsState(drag, spring(stiffness = Spring.StiffnessMediumLow), label = "drag")
    var dragging by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(
        Modifier
            .fillMaxWidth()
            .offset { IntOffset(0, (if (dragging) drag else settle).roundToInt()) }
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .clip(OrbitTheme.shapes.sheet)
            .background(OrbitTheme.colors.bgCard)
            .pointerInput(onTouch) {
                if (onTouch != null) awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); onTouch() }
                }
            }
            .draggable(
                rememberDraggableState { d -> drag = (drag + d).coerceAtLeast(0f) },
                Orientation.Vertical,
                onDragStarted = { dragging = true },
                onDragStopped = {
                    dragging = false
                    if (drag > height * 0.25f) onDismiss() else drag = 0f
                },
            )
            // Swallow taps so they don't reach the scrim, without merging the sheet into one button for TalkBack.
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = OrbitTheme.spacing.screen)
            .padding(top = OrbitTheme.spacing.sm, bottom = if (imeVisible) OrbitTheme.spacing.xl else OrbitTheme.spacing.xxl)
            .verticalScroll(rememberScrollState())
            .animateContentSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(OrbitTheme.sizes.sheetHandleWidth, OrbitTheme.sizes.sheetHandleHeight)
                .clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.lineHairline),
        )
        Spacer(Modifier.heightIn(min = OrbitTheme.spacing.lg))
        Box(Modifier.fillMaxWidth()) { content() }
    }
}

// ---------- Q2 · Listening ----------

@Composable
private fun ListeningContent(s: State.Listening, rms: Float, a: CaptureActions) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Kicker(stringResource(R.string.qc_listening), Modifier.weight(1f))
        Row(
            Modifier.clip(OrbitTheme.shapes.sm).clickable(role = Role.Button, onClick = a.onTypeInstead)
                .heightIn(min = OrbitTheme.sizes.touchTarget).padding(horizontal = OrbitTheme.spacing.xxs).testTag("qc-type-instead"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OrbitIcons.Keyboard, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.icon))
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            Text(stringResource(R.string.qc_type_instead), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary)
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ListeningMic(rms, a.onTapMic) }
    if (s.text.isNotEmpty()) {
        LiveTranscript(s.text, Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, onClick = a.onTypeInstead))
    }
    Text(
        stringResource(R.string.qc_listen_hint), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textMuted,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
}

/** 144dp halo, 112dp ring that follows the input level (no idle loop), 80dp powder disc. */
@Composable
fun ListeningMic(rms: Float, onTap: () -> Unit, modifier: Modifier = Modifier) {
    val level = ((rms + 2f) / 12f).coerceIn(0f, 1f)
    val scale by animateFloatAsState(1f + 0.06f * level, spring(stiffness = Spring.StiffnessLow), label = "ring")
    val sz = OrbitTheme.sizes
    Box(modifier.size(sz.captureHalo).clip(CircleShape).background(OrbitTheme.colors.accentPowderWash), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(sz.captureRing).scale(scale)
                .border(BorderStroke(sz.captureRingStroke, OrbitTheme.colors.accentPowder), CircleShape),
        )
        val cd = stringResource(R.string.qc_cd_stop_save)
        Box(
            Modifier.size(sz.captureDisc).clip(CircleShape).background(OrbitTheme.colors.accentPowder)
                .clickable(role = Role.Button, onClick = onTap).semantics { contentDescription = cd }.testTag("qc-mic"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OrbitIcons.Mic, null, tint = OrbitTheme.colors.textOnPowder, modifier = Modifier.size(sz.captureMicIcon))
        }
    }
}

/** Body/lg, centred; the words that changed since the last update are muted. */
@Composable
fun LiveTranscript(text: String, modifier: Modifier = Modifier) {
    var stable by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf("") }
    if (text != shown) {
        val old = shown.split(" ")
        val new = text.split(" ")
        val same = old.zip(new).takeWhile { (x, y) -> x == y }.size
        stable = new.take(same).joinToString(" ")
        shown = text
    }
    val fresh = text.removePrefix(stable)
    Text(
        buildAnnotatedString {
            append(stable)
            withStyle(SpanStyle(color = OrbitTheme.colors.textMuted)) { append(fresh) }
        },
        style = OrbitTheme.type.bodyLg, color = OrbitTheme.colors.textPrimary, textAlign = TextAlign.Center,
        modifier = modifier.testTag("qc-transcript"),
    )
}

// ---------- Q4 · Type it ----------

@Composable
private fun TypingContent(s: State.Typing, showMic: Boolean, a: CaptureActions) {
    val (title, sub) = when (s.reason) {
        TypingReason.USER_CHOSE -> R.string.qc_type_title_user to R.string.qc_type_sub_user
        TypingReason.NOTHING_HEARD -> R.string.qc_type_title_retry to R.string.qc_type_sub_nothing
        TypingReason.SPEECH_UNAVAILABLE -> R.string.qc_type_title_retry to R.string.qc_type_sub_unavailable
        TypingReason.NO_MIC_PERMISSION -> R.string.qc_type_title_nomic to R.string.qc_type_sub_nomic
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary, modifier = Modifier.testTag("qc-type-title"))
            Text(stringResource(sub), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
            if (s.reason == TypingReason.NO_MIC_PERMISSION && !showMic) {
                TextAction(stringResource(R.string.qc_allow_mic), a.onAllowMic)
            }
        }
        if (showMic) {
            val cd = stringResource(R.string.qc_cd_listen_again)
            Box(
                Modifier.size(OrbitTheme.sizes.touchTarget).clip(CircleShape).background(OrbitTheme.colors.accentPowderWash)
                    .clickable(role = Role.Button, onClick = a.onTapMic).semantics { contentDescription = cd },
                contentAlignment = Alignment.Center,
            ) { Icon(OrbitIcons.Mic, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconLg)) }
        }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() }; keyboard?.show() }
    OrbitTextField(
        value = s.text,
        onValueChange = { v -> if (v.contains('\n')) { a.onTextChanged(v.replace("\n", " ").trim()); a.onSubmit() } else a.onTextChanged(v) },
        placeholder = "",
        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("qc-input"),
        style = OrbitTheme.type.bodyLg,
        singleLine = false,
        minLines = 2,
        imeAction = ImeAction.Done,
        onDone = a.onSubmit,
        focusBorder = true,
    )
    Text(stringResource(R.string.qc_type_hint), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
    OrbitButton(stringResource(R.string.qc_save), a.onSubmit, Modifier.fillMaxWidth().testTag("qc-save"), enabled = s.text.isNotBlank())
}

// ---------- Q3 / Q6 · Saved ----------

@Composable
private fun SavedContent(s: State.Saved, locked: Boolean, chip: ChipState, touched: Boolean, a: CaptureActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(OrbitTheme.sizes.captureCheck).clip(CircleShape).background(OrbitTheme.colors.accentPowderWash),
            contentAlignment = Alignment.Center,
        ) { Icon(OrbitIcons.Check, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon)) }
        Spacer(Modifier.width(OrbitTheme.spacing.sm + OrbitTheme.spacing.xxs))
        Column {
            Kicker(stringResource(if (locked) R.string.qc_saved_kicker_locked else R.string.qc_saved_kicker))
            Text(stringResource(R.string.qc_saved_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary, modifier = Modifier.testTag("qc-saved"))
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(OrbitTheme.shapes.lg).background(OrbitTheme.colors.bgBase).padding(OrbitTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xxs),
    ) {
        Text(s.text, style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary, modifier = Modifier.testTag("qc-saved-text"))
        Text(stringResource(if (s.byVoice) R.string.qc_meta_voice else R.string.qc_meta_typed), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textMuted)
    }
    when (val o = s.offer) {
        is CalendarOffer.Chip -> if (!locked) CalendarChip(o, chip, a)
        is CalendarOffer.Later -> LaterNote(o.parsed)
        CalendarOffer.None -> Unit
    }
    if (locked) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(OrbitIcons.Lock, null, tint = OrbitTheme.colors.textMuted, modifier = Modifier.size(OrbitTheme.sizes.iconSm).padding(top = OrbitTheme.spacing.xxs / 2))
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            Text(stringResource(R.string.qc_locked_line), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textMuted, modifier = Modifier.testTag("qc-locked-line"))
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(OrbitTheme.shapes.sm).clickable(role = Role.Button, onClick = a.onUndo)
                .heightIn(min = OrbitTheme.sizes.touchTarget).padding(end = OrbitTheme.spacing.sm).testTag("qc-undo"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OrbitIcons.Undo, null, tint = OrbitTheme.colors.textPrimary, modifier = Modifier.size(OrbitTheme.sizes.icon))
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            Text(stringResource(R.string.qc_undo), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary)
        }
        Spacer(Modifier.weight(1f))
        // Only while it really will close on its own (any touch turns auto-close off for good).
        if (!touched) Text(stringResource(R.string.qc_closes), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textMuted)
    }
}

private val chipDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private fun whenLabel(p: ParsedDump, long: Boolean): String {
    val day = if (long) p.date.format(chipDate) else com.gurnoor.orbit.ui.calendar.weekday(p.date)
    val time = p.start?.let { com.gurnoor.orbit.ui.calendar.hm(it.hour * 60 + it.minute) }
    return listOfNotNull(day, time).joinToString(if (long) " · " else " ")
}

/** Dashed powder border = a suggestion (CALENDAR_SPEC). After adding: "On your calendar · Tue 10:00 · Undo". */
@Composable
fun CalendarChip(o: CalendarOffer.Chip, chip: ChipState, a: CaptureActions) {
    val sz = OrbitTheme.sizes
    Row(
        Modifier.fillMaxWidth()
            .clip(OrbitTheme.shapes.md).background(OrbitTheme.colors.bgCard)
            .dashedBorder(OrbitTheme.colors.accentPowder, sz.hairline, sz.radiusSm + OrbitTheme.spacing.xxs, sz.dashOn, sz.dashOff)
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm).testTag("qc-chip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dot = OrbitTheme.colors.calendar.forKey(o.colour.key) ?: OrbitTheme.colors.accentPowder
        Box(Modifier.size(sz.colourDotLg).clip(CircleShape).background(dot))
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        if (chip.ledgerId != null) {
            Text(
                stringResource(R.string.qc_chip_added, whenLabel(o.parsed, long = false)),
                style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary, modifier = Modifier.weight(1f).testTag("qc-chip-added"),
            )
            TextAction(stringResource(R.string.qc_undo), a.onRemoveFromCalendar)
        } else {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.qc_chip_title), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary)
                Text(whenLabel(o.parsed, long = true), style = OrbitTheme.type.monoNum, color = OrbitTheme.colors.textSecondary)
            }
            Box(
                Modifier.clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.accentPowderWash)
                    .clickable(enabled = !chip.adding, role = Role.Button, onClick = a.onAddToCalendar)
                    .heightIn(min = OrbitTheme.sizes.chip).padding(horizontal = OrbitTheme.spacing.sm).testTag("qc-chip-add"),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.qc_chip_add), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPowder) }
        }
    }
}

/** Locked only: Orbit asks about the calendar later, in the app. */
@Composable
fun LaterNote(p: ParsedDump) {
    Row(
        Modifier.fillMaxWidth().clip(OrbitTheme.shapes.note).background(OrbitTheme.colors.accentPowderWash)
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm).testTag("qc-later"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OrbitIcons.Calendar, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        Column {
            Text(stringResource(R.string.qc_later_title, whenLabel(p, long = false)), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary)
            Text(stringResource(R.string.qc_later_body), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
    }
}

// ---------- Blocked ----------

@Composable
private fun BlockedContent(reason: BlockedReason, a: CaptureActions) {
    Text(
        stringResource(if (reason == BlockedReason.NOT_UNLOCKED_SINCE_BOOT) R.string.qc_blocked_boot else R.string.qc_blocked_mic),
        style = OrbitTheme.type.bodyLg, color = OrbitTheme.colors.textPrimary, modifier = Modifier.testTag("qc-blocked"),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
        if (reason == BlockedReason.MIC_NEEDS_SETUP_LOCKED) {
            OrbitButton(stringResource(R.string.qc_type_instead), a.onTypeInstead, Modifier.weight(1f), style = ButtonStyle.Raised)
        }
        OrbitButton(stringResource(R.string.qc_ok), a.onDismiss, Modifier.weight(1f), style = ButtonStyle.Calm)
    }
}

// ---------- Previews ----------

private val sample = ParsedDump("CS203 quiz", EventKind.MARKER, LocalDate.of(2026, 11, 10), LocalTime.of(10, 0), 60, false, ColorKind.EXAM, Confidence.HIGH)

@Preview(heightDp = 760) @Composable
private fun ListeningPreview() = OrbitTheme {
    CaptureScreen(State.Listening(partial = "CS203 quiz tomorrow at 10 — revise the LUT slides before"), false, true, 4f, ChipState(), false, onExited = {}, actions = CaptureActions())
}

@Preview(heightDp = 760) @Composable
private fun SavedPreview() = OrbitTheme {
    CaptureScreen(State.Saved("CS203 quiz tomorrow at 10 — revise the LUT slides before", true, CalendarOffer.Chip(sample, CalColour.BANANA)), false, true, 0f, ChipState(), false, onExited = {}, actions = CaptureActions())
}

@Preview(heightDp = 760) @Composable
private fun LockedPreview() = OrbitTheme {
    CaptureScreen(State.Saved("CS203 quiz tomorrow at 10 — revise the LUT slides before", true, CalendarOffer.Later(sample)), true, true, 0f, ChipState(), false, onExited = {}, actions = CaptureActions())
}

@Preview(heightDp = 760) @Composable
private fun TypingPreview() = OrbitTheme {
    CaptureScreen(State.Typing("Ask bhaiya about the approval chain for the reimbursement portal", TypingReason.NOTHING_HEARD), false, true, 0f, ChipState(), false, onExited = {}, actions = CaptureActions())
}

