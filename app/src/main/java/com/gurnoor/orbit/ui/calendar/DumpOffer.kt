package com.gurnoor.orbit.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.OfferEdit
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.EventKind
import com.gurnoor.orbit.domain.OverlapAdvisor
import com.gurnoor.orbit.domain.ReminderRule
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.screens.settings.TimeSheet
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The offer as the sheet sees it. */
data class OfferUi(
    val itemId: Long,
    val text: String,
    val edit: OfferEdit,
    val editing: Boolean = false,
    val note: OverlapAdvisor.Note? = null,
    val writing: Boolean = false,
    /** Write succeeded: CM4 folds the preview into the inbox dot, then the sheet closes. */
    val added: Boolean = false,
    val fallbackReminder: Int = 10,
    val today: LocalDate = LocalDate.now(),
)

data class OfferActions(
    val onEdit: () -> Unit = {},
    val onChange: (OfferEdit) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onNotNow: () -> Unit = {},
    val onKeepThought: () -> Unit = {},
    val onClosed: () -> Unit = {},
)

@Composable
fun colourName(c: CalColour): String = stringResource(
    when (c) {
        CalColour.LAVENDER -> R.string.cal_colour_lavender
        CalColour.SAGE -> R.string.cal_colour_sage
        CalColour.GRAPE -> R.string.cal_colour_grape
        CalColour.BANANA -> R.string.cal_colour_banana
        CalColour.PEACOCK -> R.string.cal_colour_peacock
        CalColour.GRAPHITE -> R.string.cal_colour_graphite
        CalColour.BLUEBERRY -> R.string.cal_colour_blueberry
    },
)

@Composable
private fun reason(k: ColorKind): String = stringResource(
    when (k) {
        ColorKind.FOCUS -> R.string.cal_reason_focus
        ColorKind.EXAM -> R.string.cal_reason_exam
        ColorKind.CONTEST -> R.string.cal_reason_contest
        ColorKind.CLASS -> R.string.cal_reason_class
        ColorKind.PEOPLE -> R.string.cal_reason_people
        ColorKind.PERSONAL -> R.string.cal_reason_personal
        ColorKind.DEADLINE -> R.string.cal_reason_deadline
    },
)

fun shortDay(d: LocalDate): String = "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"
fun weekday(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
fun hm(m: Int): String = "%02d:%02d".format(m / 60 % 24, m % 60)

/** C1 + C2 in one CalendarSheet; Edit swaps the content in place (taller). */
@Composable
fun DumpOfferSheet(offer: OfferUi, a: OfferActions) {
    val controller = rememberSheetController()
    val on = LocalAnimationsOn.current
    val shrink = remember { Animatable(0f) }
    LaunchedEffect(offer.added) {
        if (offer.added) {
            // CM4: the preview card folds into the dump item's dot, then the sheet closes.
            if (on) shrink.animateTo(1f, tween(360, easing = OrbitMotion.Standard))
            controller.close(a.onClosed)
        }
    }
    CalendarSheet(controller, onDismiss = { if (!offer.added) { if (offer.editing) a.onKeepThought() else a.onNotNow() }; a.onClosed() }) {
        AnimatedContent(
            targetState = offer.editing,
            transitionSpec = { fadeIn(tween(if (on) OrbitMotion.MEDIUM else 0)) togetherWith fadeOut(tween(if (on) OrbitMotion.SHORT else 0)) },
            label = "offer",
        ) { editing ->
            Column {
                if (!editing) OfferC1(offer, a, controller, shrink.value) else OfferC2(offer, a, controller)
            }
        }
    }
}

@Composable
private fun OfferC1(offer: OfferUi, a: OfferActions, controller: SheetController, shrink: Float) {
    val e = offer.edit
    val c = OrbitTheme.colors
    val task = e.kind == EventKind.DEADLINE
    val colour = if (task) c.calendar.graphite else c.calendar.forKey(e.colour.key) ?: c.textMuted
    val whenLine = when {
        task -> stringResource(R.string.cal_sheet_task_due, shortDay(e.date))
        e.allDay || e.startMinutes == null -> stringResource(R.string.cal_preview_all_day, shortDay(e.date))
        else -> "${shortDay(e.date)} · ${hm(e.startMinutes)} – ${hm(e.startMinutes + e.lengthMin)}"
    }
    val reminder = ReminderRule.minutes(e.allDay, e.colorKind == ColorKind.EXAM && e.kind == EventKind.MARKER, com.gurnoor.orbit.domain.EventSource.DUMP, offer.fallbackReminder)
    val caption = when {
        task -> stringResource(R.string.cal_preview_caption_task, weekday(e.date))
        reminder == null -> stringResource(R.string.cal_preview_caption_quiet, stringResource(R.string.cal_orbit_calendar), colourName(e.colour))
        else -> stringResource(R.string.cal_preview_caption, stringResource(R.string.cal_orbit_calendar), colourName(e.colour), reminder)
    }
    val kindTag = com.gurnoor.orbit.domain.DumpParser.kindWord(offer.text)
        ?: stringResource(if (e.kind == EventKind.BLOCK) R.string.cal_kind_block else R.string.cal_kind_marker)

    SheetTitle(stringResource(R.string.cal_sheet_kicker), stringResource(if (task) R.string.cal_sheet_title_task else R.string.cal_sheet_title))
    Spacer(Modifier.height(OrbitTheme.spacing.lg))
    EventPreviewCard(e.title, kindTag, whenLine, caption, colour, shrink = shrink)
    Spacer(Modifier.height(OrbitTheme.spacing.md))
    val special = (offer.note as? OverlapAdvisor.Note.DuringClass)?.let { n ->
        " " + stringResource(R.string.cal_sheet_same_slot, n.with.title, n.with.interval.start.hhmm())
    }.orEmpty()
    Text(stringResource(R.string.cal_sheet_saved) + special, style = OrbitTheme.type.caption, color = c.textSecondary)
    Spacer(Modifier.height(OrbitTheme.spacing.lg))
    Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
        OrbitButton(
            stringResource(R.string.cal_sheet_edit), onClick = a.onEdit,
            modifier = Modifier.width(OrbitTheme.sizes.editButtonWidth), style = ButtonStyle.Raised,
        )
        OrbitButton(
            if (task) stringResource(R.string.cal_sheet_task_due, weekday(e.date)) else stringResource(R.string.cal_sheet_add),
            onClick = { if (!offer.writing && !offer.added) a.onAdd() },
            modifier = Modifier.weight(1f),
            enabled = !offer.writing,
        )
    }
    CalmLink(stringResource(R.string.cal_sheet_not_now), { controller.close { a.onNotNow(); a.onClosed() } }, Modifier.fillMaxWidth())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfferC2(offer: OfferUi, a: OfferActions, controller: SheetController) {
    val e = offer.edit
    val c = OrbitTheme.colors
    var pickTime by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }
    var title by remember(offer.itemId) { mutableStateOf(e.title) }
    fun change(f: (OfferEdit) -> OfferEdit) = a.onChange(f(e.copy(title = title)))

    Text(stringResource(R.string.cal_edit_kicker), style = OrbitTheme.type.labelCaps, color = c.textSecondary)
    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
    Text(stringResource(R.string.cal_edit_title), style = OrbitTheme.type.titleLg, color = c.textPrimary)
    Spacer(Modifier.height(OrbitTheme.spacing.md))
    OrbitTextField(
        title, { title = it; a.onChange(e.copy(title = it)) }, stringResource(R.string.cal_edit_name_hint),
        style = OrbitTheme.type.bodyLg, focusBorder = true,
    )

    Label(R.string.cal_edit_kind)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
        OrbitChip(stringResource(R.string.cal_kind_block), e.kind == EventKind.BLOCK, {
            change { it.copy(kind = EventKind.BLOCK, allDay = false, startMinutes = it.startMinutes ?: 9 * 60) }
        })
        OrbitChip(stringResource(R.string.cal_kind_marker), e.kind == EventKind.MARKER, { change { it.copy(kind = EventKind.MARKER) } })
        OrbitChip(stringResource(R.string.cal_kind_task), e.kind == EventKind.DEADLINE, { change { it.copy(kind = EventKind.DEADLINE) } })
    }

    Label(R.string.cal_edit_when)
    val today = offer.today
    FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
        OrbitChip(stringResource(R.string.cal_today), e.date == today, { change { it.copy(date = today) } })
        OrbitChip(stringResource(R.string.cal_tomorrow), e.date == today.plusDays(1), { change { it.copy(date = today.plusDays(1)) } })
        val picked = e.date != today && e.date != today.plusDays(1)
        OrbitChip(if (picked) shortDay(e.date) else stringResource(R.string.cal_pick_day), picked, { pickDay = true })
    }

    if (e.kind != EventKind.DEADLINE || e.startMinutes != null) {
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Row(verticalAlignment = Alignment.Top) {
            if (!e.allDay) {
                Column {
                    Text(stringResource(R.string.cal_edit_start), style = OrbitTheme.type.labelCaps, color = c.textSecondary)
                    Spacer(Modifier.height(OrbitTheme.spacing.xs))
                    Text(
                        hm(e.startMinutes ?: 9 * 60), style = OrbitTheme.type.monoMd, color = c.textPrimary,
                        modifier = Modifier.clip(OrbitTheme.shapes.md).background(c.bgCardRaised)
                            .clickable(role = Role.Button) { pickTime = true }
                            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
                    )
                }
                Spacer(Modifier.width(OrbitTheme.spacing.md))
            }
            if (e.kind != EventKind.DEADLINE) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cal_edit_length), style = OrbitTheme.type.labelCaps, color = c.textSecondary)
                    Spacer(Modifier.height(OrbitTheme.spacing.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                        listOf(30 to "30m", 60 to "60m", 90 to "90m", 120 to "2h").forEach { (m, label) ->
                            OrbitChip(label, !e.allDay && e.lengthMin == m, {
                                change { it.copy(lengthMin = m, allDay = false, startMinutes = it.startMinutes ?: 9 * 60) }
                            })
                        }
                        if (e.kind == EventKind.MARKER) {
                            OrbitChip(stringResource(R.string.cal_all_day), e.allDay, { change { it.copy(allDay = true) } })
                        }
                    }
                }
            }
        }
    }

    // The gentle note: a clash is a note, never a warning. Never blocks Add.
    (offer.note as? OverlapAdvisor.Note.Clash)?.takeIf { e.kind != EventKind.DEADLINE && !e.allDay }?.let { n ->
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        val busyTitle = n.with.title.replace(Regex("^\\d+\\s*·\\s*"), "").substringBefore(" — ")
        val alt = n.alternative
        GentleNote(
            title = stringResource(R.string.cal_note_clash, busyTitle, n.with.interval.start.hhmm(), n.with.interval.end.hhmm()),
            body = if (alt != null) stringResource(R.string.cal_note_free, alt.start.hhmm(), alt.end.hhmm()) else stringResource(R.string.cal_note_keep_both),
            action = alt?.let { stringResource(R.string.cal_note_use, it.start.hhmm()) },
            onAction = { alt?.let { iv -> change { it.copy(startMinutes = iv.start.hour * 60 + iv.start.minute) } } },
        )
    }

    if (e.kind != EventKind.DEADLINE) {
        Label(R.string.cal_edit_colour)
        val names = CalColour.entries.associateWith { colourName(it) }
        ColourSwatchRow(e.colour, { picked -> change { it.copy(colour = picked, colourPicked = true) } }, { names.getValue(it) })
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(
            stringResource(R.string.cal_colour_caption, colourName(e.colour), if (e.colourPicked) stringResource(R.string.cal_reason_picked) else reason(e.colorKind)),
            style = OrbitTheme.type.caption, color = c.textSecondary,
        )
    }

    Spacer(Modifier.height(OrbitTheme.spacing.lg))
    val label = when {
        e.kind == EventKind.DEADLINE -> stringResource(R.string.cal_edit_make_task)
        e.allDay || e.startMinutes == null -> stringResource(R.string.cal_edit_add_all_day)
        else -> stringResource(R.string.cal_edit_add_range, hm(e.startMinutes), hm(e.startMinutes + e.lengthMin))
    }
    OrbitButton(label, onClick = { if (!offer.writing && !offer.added) a.onAdd() }, modifier = Modifier.fillMaxWidth(), enabled = !offer.writing && title.isNotBlank())
    CalmLink(stringResource(R.string.cal_edit_keep), { controller.close { a.onKeepThought(); a.onClosed() } }, Modifier.fillMaxWidth())

    if (pickTime) {
        TimeSheet(stringResource(R.string.cal_pick_time), e.startMinutes ?: 9 * 60, onDismiss = { pickTime = false }, onSave = { m ->
            change { it.copy(startMinutes = m, allDay = false) }; pickTime = false
        }, stepMinutes = 15)
    }
    if (pickDay) DayPickerSheet(today, e.date, onDismiss = { pickDay = false }, onPick = { d -> change { it.copy(date = d) }; pickDay = false })
}

@Composable
private fun Label(res: Int) {
    Spacer(Modifier.height(OrbitTheme.spacing.md))
    Text(stringResource(res), style = OrbitTheme.type.labelCaps, color = OrbitTheme.colors.textSecondary)
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
}

/** An OrbitTheme day picker: the next three weeks as calm chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayPickerSheet(today: LocalDate, selected: LocalDate?, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit, days: Int = 28) {
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.cal_pick_date), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            (0 until days).map { today.plusDays(it.toLong()) }.forEach { d ->
                OrbitChip(shortDay(d), d == selected, { onPick(d) })
            }
        }
    }
}

/** The inbox item's calendar meta dot colour. */
@Composable
fun calendarDot(key: String?): Color = OrbitTheme.colors.calendar.forKey(key) ?: OrbitTheme.colors.textMuted

/** Debug only: ask the Dump screen to open the offer for an item whose text contains [first] (C1/C2 screenshots). */
object DebugOffer {
    val request = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Boolean>?>(null)
}
