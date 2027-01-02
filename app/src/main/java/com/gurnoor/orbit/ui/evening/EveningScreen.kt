package com.gurnoor.orbit.ui.evening

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.Span
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.MoodOrbs
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SizeChips
import com.gurnoor.orbit.ui.components.SizeMark
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.shape.hhmm
import com.gurnoor.orbit.ui.shape.hm
import com.gurnoor.orbit.ui.shape.minLabel
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** "EVENING · 1 TODAY → 2 TOMORROW → 3 PLACE" and three short bars (E1). */
@Composable
fun EveningSteps(step: Int, title: String, weekStep: Boolean = false) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Column {
        Kicker(stringResource(if (weekStep) R.string.week_evening_kicker else R.string.evening_kicker))
        Spacer(Modifier.height(sp.xs))
        Text(title, style = OrbitTheme.type.titleLg, color = c.textPrimary)
        Spacer(Modifier.height(sp.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
            for (i in 1..if (weekStep) 4 else 3) {
                Box(
                    Modifier.weight(1f).height(OrbitTheme.sizes.stepBar).clip(OrbitTheme.shapes.pill)
                        .background(if (i <= step) c.textPowder else c.lineHairline),
                )
            }
        }
    }
}

/** Step 1 (E1): Look back, mood, one phone line. [alone] = opened from Log after planning: just this step. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EveningTodayScreen(vm: EveningViewModel, alone: Boolean, onNext: () -> Unit, onShortNight: () -> Unit, onAnchors: () -> Unit, onPhone: () -> Unit, weekStep: Boolean = false) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    var smaller by remember { mutableStateOf<LookRow?>(null) }
    OrbitScreen(
        showMenu = false,
        bottom = {
            Column {
                OrbitButton(stringResource(if (alone) R.string.evening_done else R.string.evening_next_tomorrow), { vm.leaveStepOne(); onNext() }, Modifier.fillMaxWidth())
                if (!alone) CalmLink(stringResource(R.string.evening_short_link), { vm.leaveStepOne(); onShortNight() }, Modifier.fillMaxWidth())
            }
        },
    ) {
        item(key = "head") { EveningSteps(1, stringResource(R.string.evening_title_1), weekStep) }
        // Look back: skipped automatically when nothing was planned.
        if (ui.rows.isNotEmpty()) {
            item(key = "hero") {
                val done = ui.rows.count { it.done }
                val moves = ui.rows.size - done
                Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.accentPowder).padding(sp.md)) {
                    Text(lookBackHeadline(done, moves), style = OrbitTheme.type.titleSm, color = c.textOnPowder)
                    Text(stringResource(R.string.evening_hero_caption), style = OrbitTheme.type.caption, color = c.textOnPowder)
                }
            }
            item(key = "rows") {
                Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md), verticalArrangement = Arrangement.spacedBy(sp.sm)) {
                    ui.rows.forEach { row ->
                        LookBackRow(row, ui.reasons[row.key], vm, onSmaller = { smaller = row })
                    }
                }
            }
        }
        // 3.1: one thing slept on, after a night. Never a notification.
        ui.sleepRow?.let { row -> item(key = "slept") { SleptOnRow(row, ui.today, vm::answerSleep) } }
        // 3.1: one decision to look back at, never in Short night.
        ui.reviewRow?.let { row -> item(key = "decision") { DecisionReviewRow(row, ui.today, vm) } }
        item(key = "mood") {
            Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md)) {
                Text(stringResource(R.string.evening_and_you), style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Spacer(Modifier.height(sp.sm))
                MoodOrbs(ui.mood, vm::mood)
            }
        }
        if (ui.openAnchors > 0) {
            item(key = "anchors") {
                Row(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).clickable(onClick = onAnchors).padding(sp.md), verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.evening_anchors_open, ui.openAnchors, ui.openAnchors), style = OrbitTheme.type.bodyMd, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.evening_anchors_link), style = OrbitTheme.type.label, color = c.textPowder)
                }
            }
        }
        ui.phone?.let { p ->
            item(key = "phone") {
                Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).clickable(onClick = onPhone).padding(sp.md)) {
                    Text(stringResource(R.string.evening_phone_line, hm(p.screenMinutes)), style = OrbitTheme.type.bodyMd, color = c.textPrimary)
                    Text(
                        if (p.driftMinutes != null) stringResource(R.string.evening_phone_drift, hm(p.driftMinutes)) else stringResource(R.string.evening_phone_see),
                        style = OrbitTheme.type.caption, color = c.textPowder,
                    )
                }
            }
        }
    }
    smaller?.let { row ->
        var title by rememberSaveable(row.key) { mutableStateOf(row.title) }
        var size by rememberSaveable(row.key) { mutableStateOf(TaskSize.QUICK) }
        OrbitSheet(onDismiss = { smaller = null }) {
            Text(stringResource(R.string.evening_smaller_title), style = OrbitTheme.type.titleMd, color = c.textPrimary)
            Text(stringResource(R.string.evening_smaller_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
            Spacer(Modifier.height(sp.md))
            OrbitTextField(title, { title = it }, row.title, focusBorder = true)
            Spacer(Modifier.height(sp.sm))
            SizeChips(size, { size = it })
            Spacer(Modifier.height(sp.lg))
            OrbitButton(stringResource(R.string.action_save), { vm.makeSmaller(row, title, size); smaller = null }, Modifier.fillMaxWidth())
        }
    }
}

/** "Two done. One moves on." Small counts are words, like the Figma copy. */
@Composable
private fun word(n: Int): String {
    val words = androidx.compose.ui.res.stringArrayResource(R.array.number_words)
    return if (n in 1..words.size) words[n - 1] else n.toString()
}

@Composable
private fun lookBackHeadline(done: Int, moves: Int): String = when {
    moves == 0 -> pluralStringResource(R.plurals.evening_all_done, done, word(done))
    done == 0 -> pluralStringResource(R.plurals.evening_none_done, moves, word(moves))
    else -> stringResource(R.string.evening_some_done, pluralStringResource(R.plurals.evening_n_done, done, word(done)), pluralStringResource(R.plurals.evening_n_move, moves, word(moves)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookBackRow(row: LookRow, reason: Reason?, vm: EveningViewModel, onSmaller: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val ask by produceState(false, row.key, if (row.quick) null else row.tasks.first().carryCount) { value = vm.shouldAsk(row) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SizeMark(row.size, done = row.done)
            Spacer(Modifier.width(sp.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    if (row.quick) stringResource(R.string.shape_quick_ones, row.tasks.size) else row.title,
                    style = OrbitTheme.type.bodyMd, color = if (row.done) c.textDone else c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        row.quick -> stringResource(R.string.evening_quick_meta, row.doneCount, row.tasks.size)
                        row.done -> row.completedAt?.let { stringResource(R.string.evening_ticked_at, Format.time(it)) } ?: stringResource(R.string.evening_done_chip)
                        else -> stringResource(R.string.evening_moves_on)
                    },
                    style = OrbitTheme.type.caption, color = c.textSecondary,
                )
            }
            if (!row.quick) {
                val done = row.done
                Text(
                    stringResource(if (done) R.string.evening_done_chip else R.string.evening_not_today),
                    style = OrbitTheme.type.label, color = if (done) c.textPowder else c.textSecondary,
                    modifier = Modifier.clip(OrbitTheme.shapes.pill).background(if (done) c.accentPowderWash else c.bgCardRaised)
                        .then(if (done) Modifier.border(OrbitTheme.sizes.selectedBorder, c.accentPowder, OrbitTheme.shapes.pill) else Modifier)
                        .clickable(role = Role.Switch) { vm.toggleDone(row) }
                        .semantics { stateDescription = if (done) "done" else "not today" }
                        .padding(horizontal = sp.sm, vertical = sp.xs),
                )
            }
        }
        // "Not today" offers one optional tap.
        AnimatedVisibility(!row.done, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(top = sp.sm).fillMaxWidth().clip(OrbitTheme.shapes.lg).background(c.bgBase).padding(sp.sm)) {
                if (ask) {
                    Text(stringResource(R.string.evening_keeps_moving), style = OrbitTheme.type.label, color = c.textPrimary)
                    Spacer(Modifier.height(sp.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                        OrbitChip(stringResource(R.string.evening_make_smaller), false, onSmaller)
                        OrbitChip(stringResource(R.string.evening_give_time), false, { vm.giveItATime(row) })
                        OrbitChip(stringResource(R.string.evening_let_go), false, { vm.letGo(row) })
                        OrbitChip(stringResource(R.string.evening_ask_later), false, { vm.askLater(row) })
                    }
                } else {
                    Text(stringResource(R.string.evening_what_got_in_way), style = OrbitTheme.type.caption, color = c.textSecondary)
                    Spacer(Modifier.height(sp.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                        listOf(Reason.DAY_FULL to R.string.reason_day_full, Reason.BIGGER to R.string.reason_bigger, Reason.CAME_UP to R.string.reason_came_up, Reason.DIDNT_FEEL to R.string.reason_didnt_feel)
                            .forEach { (r, label) -> OrbitChip(stringResource(label), reason == r, { vm.reason(row, r) }) }
                    }
                }
            }
        }
    }
}

/** E2 · Short night: three suggestions, one tap, placed inside Orbit (no calendar write until touched). */
@Composable
fun ShortNightScreen(vm: EveningViewModel, onDone: () -> Unit, onFull: (() -> Unit)?, onNotTonight: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val suggestions by produceState<List<EveningViewModel.Suggestion>?>(null) { value = vm.shortNightSuggestions() }
    var picked by rememberSaveable { mutableStateOf(0) }
    val pick = suggestions?.getOrNull(picked)
    val slot by produceState<Span?>(null, pick?.minutes) { value = pick?.let { vm.firstFreeTomorrow(it.minutes) } }
    OrbitScreen(
        showMenu = false,
        bottom = {
            Column {
                OrbitButton(stringResource(R.string.short_cta), { pick?.let { vm.shortNight(it, slot, onDone) } }, Modifier.fillMaxWidth(), enabled = pick != null)
                CalmLink(stringResource(R.string.short_not_tonight), { vm.notTonight(onNotTonight) }, Modifier.fillMaxWidth())
                if (onFull != null) CalmLink(stringResource(R.string.short_full), onFull, Modifier.fillMaxWidth())
            }
        },
    ) {
        item(key = "head") {
            Column {
                Kicker(stringResource(R.string.short_kicker))
                Spacer(Modifier.height(sp.xs))
                Text(stringResource(R.string.short_title), style = OrbitTheme.type.titleLg, color = c.textPrimary)
                Text(stringResource(R.string.short_caption), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            }
        }
        val list = suggestions
        if (list != null && list.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.short_empty), style = OrbitTheme.type.bodyMd, color = c.textSecondary) }
        }
        list?.forEachIndexed { i, s ->
            item(key = "s$i") {
                val on = i == picked
                Row(
                    Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.taskRowHeight).clip(OrbitTheme.shapes.xl)
                        .background(if (on) c.accentPowderWash else c.bgCard)
                        .then(if (on) Modifier.border(OrbitTheme.sizes.selectedBorder, c.accentPowder, OrbitTheme.shapes.xl) else Modifier)
                        .clickable(role = Role.RadioButton) { picked = i }
                        .semantics { stateDescription = if (on) "selected" else "not selected" }
                        .padding(horizontal = sp.md, vertical = sp.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SizeMark(s.size)
                    Spacer(Modifier.width(sp.sm))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = OrbitTheme.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (s.movedOn) stringResource(R.string.short_moved_on, minLabel(s.minutes)) else minLabel(s.minutes),
                            style = OrbitTheme.type.caption, color = c.textSecondary,
                        )
                    }
                    if (on) Icon(OrbitIcons.Check, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                }
            }
        }
        if (pick != null) {
            item(key = "place") {
                Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.accentPowder).padding(sp.md)) {
                    Text(stringResource(R.string.short_place_title), style = OrbitTheme.type.titleSm, color = c.textOnPowder)
                    Text(
                        slot?.let { stringResource(R.string.short_place_body, hhmm(it.start), hhmm(it.end)) } ?: stringResource(R.string.short_place_none),
                        style = OrbitTheme.type.bodyMd, color = c.textOnPowder,
                    )
                }
            }
        }
    }
}
