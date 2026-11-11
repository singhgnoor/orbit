package com.gurnoor.orbit.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.DayPlanner
import com.gurnoor.orbit.data.PlannedDay
import com.gurnoor.orbit.domain.BlockLength
import com.gurnoor.orbit.domain.FreeGapFinder
import com.gurnoor.orbit.domain.Interval
import com.gurnoor.orbit.domain.OverlapAdvisor
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.screens.settings.TimeSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalTime

/** What the block sheet is editing: a Big 3 slot and where its block starts out. */
data class BlockRequest(
    val index: Int,
    val title: String,
    val startMinutes: Int,
    val lengthMinutes: Int,
    /** Already on the calendar: the sheet moves/resizes it and offers "Remove". */
    val timed: Boolean,
    /** The slot's own ledger ref ("task:12"), left out of the clash check. */
    val ownRef: String?,
)

/** Start minutes after midnight on [day]'s date → a real interval (before 04:00 = the next morning). */
fun PlannedDay.intervalFor(startMinutes: Int, lengthMinutes: Int): Interval {
    val boundary = dayStart.hour * 60 + dayStart.minute
    val date = dayStart.toLocalDate().let { if (startMinutes < boundary) it.plusDays(1) else it }
    val start = date.atTime(LocalTime.of(startMinutes / 60, startMinutes % 60)).atZone(dayStart.zone)
    return Interval(start, start.plusMinutes(lengthMinutes.toLong()))
}

/**
 * "Give it a time" for a Big 3 slot: any start, any length (15 min steps, up to 8 h).
 * Nothing is written until the button is tapped (CALENDAR_SPEC: only when I tap).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockSheet(
    request: BlockRequest,
    day: PlannedDay?,
    onDismiss: () -> Unit,
    onSave: (startMinutes: Int, lengthMinutes: Int) -> Unit,
    onRemove: () -> Unit,
) {
    val c = OrbitTheme.colors
    val ctx = LocalContext.current
    var start by remember(request) { mutableIntStateOf(request.startMinutes) }
    var length by remember(request) { mutableIntStateOf(BlockLength.clamp(request.lengthMinutes)) }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    val end = BlockLength.endOf(start, length)
    val boundary = day?.let { it.dayStart.hour * 60 + it.dayStart.minute } ?: (4 * 60)
    // Crosses midnight (and isn't already an after-midnight start): say so quietly.
    val nextDay = start >= boundary && start + length >= 1440

    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.block_kicker), style = OrbitTheme.type.labelCaps, color = c.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(request.title, style = OrbitTheme.type.titleMd, color = c.textPrimary, maxLines = 2)
        Spacer(Modifier.height(OrbitTheme.spacing.lg))

        Row(verticalAlignment = Alignment.Top) {
            TimeField(stringResource(R.string.cal_edit_start), hm(start)) { pickStart = true }
            Spacer(Modifier.width(OrbitTheme.spacing.md))
            TimeField(stringResource(R.string.block_end), hm(end) + if (nextDay) " · " + stringResource(R.string.block_next_day) else "") { pickEnd = true }
        }

        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Text(stringResource(R.string.cal_edit_length), style = OrbitTheme.type.labelCaps, color = c.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            BlockLength.CHIPS.forEach { m -> OrbitChip(ctx.shortDuration(m.toLong()), length == m, { length = m }) }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            OrbitChip(stringResource(R.string.block_shorter), false, { length = BlockLength.shorter(length) })
            OrbitChip(stringResource(R.string.block_longer), false, { length = BlockLength.longer(length) })
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            if (length !in BlockLength.CHIPS) {
                Text(stringResource(R.string.block_length_custom, ctx.longDuration(length.toLong())), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }

        // A clash is a note, never a warning; it never blocks the button.
        day?.let { d ->
            val proposed = d.intervalFor(start, length)
            val busy = DayPlanner.busyItems(d.view.copy(timed = d.view.timed.filter { e -> request.ownRef == null || e.ledger?.sourceRef != request.ownRef }))
            val window = FreeGapFinder.window(proposed.start.toLocalDate(), LocalTime.of(8, 0), LocalTime.of(23, 0), d.dayStart.zone)
            (OverlapAdvisor.advise(proposed, busy, window, isMarker = false) as? OverlapAdvisor.Note.Clash)?.let { n ->
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                val busyTitle = n.with.title.replace(Regex("^\\d+\\s*·\\s*"), "").substringBefore(" — ")
                val alt = n.alternative
                GentleNote(
                    title = stringResource(R.string.cal_note_clash, busyTitle, n.with.interval.start.hhmm(), n.with.interval.end.hhmm()),
                    body = if (alt != null) stringResource(R.string.cal_note_free, alt.start.hhmm(), alt.end.hhmm()) else stringResource(R.string.cal_note_keep_both),
                    action = alt?.let { stringResource(R.string.cal_note_use, it.start.hhmm()) },
                    onAction = { alt?.let { iv -> start = iv.start.hour * 60 + iv.start.minute } },
                )
            }
        }

        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(
            stringResource(if (request.timed) R.string.block_move else R.string.block_add, hm(start), hm(end)),
            onClick = { onSave(start, length) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (request.timed) {
            CalmLink(stringResource(R.string.block_remove), onRemove, Modifier.fillMaxWidth())
        } else {
            CalmLink(stringResource(R.string.cal_sheet_not_now), onDismiss, Modifier.fillMaxWidth())
        }
    }

    if (pickStart) {
        TimeSheet(stringResource(R.string.cal_pick_time), start, onDismiss = { pickStart = false }, onSave = { m ->
            start = m; pickStart = false
        }, stepMinutes = 15)
    }
    if (pickEnd) {
        TimeSheet(stringResource(R.string.block_pick_end), end, onDismiss = { pickEnd = false }, onSave = { m ->
            length = BlockLength.between(start, m); pickEnd = false
        }, stepMinutes = 15)
    }
}

@Composable
private fun TimeField(label: String, value: String, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Column {
        Text(label, style = OrbitTheme.type.labelCaps, color = c.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(
            value, style = OrbitTheme.type.monoMd, color = c.textPrimary,
            modifier = Modifier.clip(OrbitTheme.shapes.md).background(c.bgCardRaised)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
        )
    }
}
