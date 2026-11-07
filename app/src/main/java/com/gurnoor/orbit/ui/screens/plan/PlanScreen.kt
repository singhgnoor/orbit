package com.gurnoor.orbit.ui.screens.plan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.PlanSizing
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.IconTile
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.MonoChip
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate

/** Calendar summary for the plan date, or null when calendar access isn't granted. */
data class PlanCalendar(val count: Int, val firstAt: String?)

@Composable
fun PlanScreen(
    ui: PlanUi,
    calendar: PlanCalendar?,
    today: LocalDate,
    onEnergy: (Energy) -> Unit,
    onCapture: (String) -> Unit,
    onFinishEmptyHead: () -> Unit,
    onToggle: (Candidate) -> Unit,
    onClearSlot: (Int) -> Unit,
    onAddNew: (String) -> Unit,
    onSet: () -> Unit,
    onNotTonight: () -> Unit,
) {
    val size = ui.size
    OrbitScreen(
        bottom = {
            OrbitButton(
                text = stringResource(if (ui.forToday) R.string.plan_cta_today else R.string.plan_cta),
                onClick = onSet,
                modifier = Modifier.fillMaxWidth(),
                enabled = ui.ready,
            ) {
                MonoChip(
                    stringResource(R.string.xp_plus, com.gurnoor.orbit.domain.XpRules.PLAN_SET),
                    background = OrbitTheme.colors.bgCard,
                    color = OrbitTheme.colors.textPrimary,
                )
                Spacer(Modifier.width(OrbitTheme.spacing.xs))
                Icon(OrbitIcons.ArrowRight, null, tint = OrbitTheme.colors.textOnRacing, modifier = Modifier.size(OrbitTheme.sizes.icon))
            }
            if (!ui.forToday) {
                CalmLink(stringResource(R.string.plan_not_tonight), onNotTonight, Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
            }
        },
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = OrbitTheme.spacing.xs)) {
                IconTile(if (ui.forToday) OrbitIcons.Sun else OrbitIcons.Moon, Modifier.size(OrbitTheme.sizes.iconTile + OrbitTheme.spacing.sm))
                Spacer(Modifier.width(OrbitTheme.spacing.md))
                Column {
                    Kicker(stringResource(if (ui.forToday) R.string.plan_kicker_today else R.string.plan_kicker))
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    Text(
                        stringResource(if (ui.forToday) R.string.plan_title_today else R.string.plan_title),
                        style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary,
                    )
                }
            }
        }

        item(key = "energy") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(if (ui.forToday) R.string.energy_question_today else R.string.energy_question),
                    style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary,
                )
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                    listOf(Energy.LIGHT to R.string.energy_light, Energy.STEADY to R.string.energy_steady, Energy.FULL to R.string.energy_full)
                        .forEach { (e, label) ->
                            OrbitChip(stringResource(label), ui.energy == e, { onEnergy(e) }, Modifier.weight(1f), large = true)
                        }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                Text(
                    stringResource(
                        when (ui.energy) {
                            Energy.LIGHT -> R.string.energy_caption_light
                            Energy.STEADY -> R.string.energy_caption_steady
                            Energy.FULL -> R.string.energy_caption_full
                        },
                    ),
                    style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                )
            }
        }

        item(key = "steps") { StepBar(ui.step) }

        item(key = "emptyhead") {
            AnimatedVisibility(ui.step == 1, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                EmptyHeadCard(onCapture, onFinishEmptyHead)
            }
        }

        item(key = "slots") {
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm), modifier = Modifier.fillMaxWidth()) {
                for (i in 0 until size.total) {
                    SlotTile(
                        index = i,
                        candidate = ui.slots.getOrNull(i),
                        optional = PlanSizing.isOptional(ui.energy, i),
                        onClear = { onClearSlot(i) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // Keep tiles the same width as a three-slot row, so Light/Full don't stretch oddly.
                if (size.total < 3) Spacer(Modifier.weight((3 - size.total).toFloat()))
            }
        }

        item(key = "cand-header") {
            if (ui.candidates.isEmpty()) {
                SectionHeader(stringResource(R.string.candidates_header_short))
            } else {
                SectionHeader(
                    stringResource(R.string.candidates_header_short),
                    action = pluralStringResource(R.plurals.candidates_count, ui.candidates.size, ui.candidates.size),
                    onAction = {},
                )
            }
        }

        if (ui.candidates.isEmpty()) {
            item(key = "cand-empty") {
                Text(stringResource(R.string.candidates_empty), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
        }
        if (ui.candidates.isNotEmpty()) {
            item(key = "cand-list") {
                Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
                    ui.candidates.forEach { cand ->
                        key(cand.key) {
                            val picked = cand.key in ui.pickedKeys
                            TaskRow(
                                title = cand.title,
                                meta = candidateMeta(cand, today),
                                done = false,
                                onToggle = { onToggle(cand) },
                                onClick = { onToggle(cand) },
                                tag = cand.task?.priority?.let { stringResource(R.string.tag_priority, it) }
                                    ?: cand.dump?.let { stringResource(R.string.tag_todo) },
                                checked = picked,
                            )
                        }
                    }
                }
            }
        }

        item(key = "new") { NewCandidateField(onAddNew) }

        if (calendar != null) {
            item(key = "calendar") {
                OrbitCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(OrbitIcons.Calendar, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.icon))
                        Spacer(Modifier.width(OrbitTheme.spacing.sm))
                        Text(
                            when {
                                calendar.count == 0 || calendar.firstAt == null -> stringResource(R.string.plan_calendar_line_none)
                                ui.forToday -> stringResource(R.string.plan_calendar_today, calendar.count, calendar.firstAt)
                                calendar.count == 1 -> stringResource(R.string.plan_calendar_line_one, calendar.firstAt)
                                else -> stringResource(R.string.plan_calendar_line, calendar.count, calendar.firstAt)
                            },
                            style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun candidateMeta(c: Candidate, today: LocalDate): String {
    val ctx = LocalContext.current
    c.dump?.let { return Format.dumpAge(ctx, it.createdAt, today) }
    val t = c.task ?: return ""
    val parts = buildList {
        when (t.source) {
            TaskSource.DUMP -> add(Format.dumpAge(ctx, t.createdAt, today))
            TaskSource.NOTION -> add(t.context ?: stringResource(R.string.task_meta_notion))
            else -> t.context?.let(::add)
        }
        if (t.carriedFrom != null && t.source != TaskSource.DUMP) add(stringResource(R.string.task_meta_from_earlier))
        t.dueAt?.let { add(stringResource(R.string.task_meta_due, Format.longDate(it.toLocalDate()).substringBefore(","))) }
    }
    return parts.joinToString(" · ").ifBlank { stringResource(R.string.candidate_meta_task) }
}

@Composable
private fun StepBar(step: Int) {
    val c = OrbitTheme.colors
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            for (i in 1..3) {
                val color by animateColorAsState(
                    when {
                        i < step -> c.textPowder
                        i == step -> c.accentPowder
                        else -> c.lineHairline
                    },
                    tween(OrbitMotion.LONG), label = "step$i",
                )
                Box(Modifier.weight(1f).height(OrbitTheme.sizes.stepBar).clip(OrbitTheme.shapes.pill).background(color))
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(
            (if (step <= 1) stringResource(R.string.step_text_1) else stringResource(R.string.step_text, step)).uppercase(),
            style = OrbitTheme.type.labelCaps, color = OrbitTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun EmptyHeadCard(onCapture: (String) -> Unit, onFinish: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var captured by remember { mutableStateOf(0) }
    OrbitCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.empty_head_question), style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        OrbitTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = stringResource(R.string.empty_head_hint),
            onDone = {
                if (text.isNotBlank()) { onCapture(text); text = ""; captured++ }
            },
            focusBorder = true,
        )
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            CalmLink(
                stringResource(if (captured > 0) R.string.empty_head_continue else R.string.empty_head_skip),
                onClick = {
                    if (text.isNotBlank()) { onCapture(text); text = "" }
                    onFinish()
                },
            )
        }
    }
}

@Composable
private fun SlotTile(index: Int, candidate: Candidate?, optional: Boolean, onClear: () -> Unit, modifier: Modifier) {
    val c = OrbitTheme.colors
    val shape = OrbitTheme.shapes.lg
    val filled = candidate != null
    val label = candidate?.title
    var m = modifier.heightIn(min = OrbitTheme.sizes.slotTileHeight).clip(shape)
    m = if (filled) {
        m.background(c.accentPowderWash)
            .border(OrbitTheme.sizes.selectedBorder, c.accentPowder, shape)
            .clickable(role = Role.Button, onClick = onClear)
            .semantics { contentDescription = "Slot ${index + 1}: $label. Tap to remove." }
    } else {
        m.dashedBorder(c.textMuted.copy(alpha = 0.6f), OrbitTheme.sizes.selectedBorder, OrbitTheme.spacing.md, OrbitTheme.spacing.xxs, OrbitTheme.spacing.xxs)
    }
    Column(m.padding(OrbitTheme.spacing.md), verticalArrangement = Arrangement.SpaceBetween) {
        Text("${index + 1}", style = OrbitTheme.type.slotNumber, color = if (filled) c.textPowder else c.textMuted)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(
            label ?: stringResource(if (optional) R.string.slot_optional else R.string.slot_pick),
            style = if (filled) OrbitTheme.type.label else OrbitTheme.type.caption,
            color = if (filled) c.textPrimary else c.textSecondary,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NewCandidateField(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    OrbitTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = stringResource(R.string.candidate_new_hint),
        fill = OrbitTheme.colors.bgCard,
        leadingIcon = OrbitIcons.Plus,
        onDone = { onAdd(text); text = "" },
        focusBorder = true,
    )
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun PlanPreview() = OrbitTheme {
    val now = java.time.LocalDateTime.of(2026, 11, 8, 20, 4)
    val t = { id: Long, title: String, p: Int, ctx: String? ->
        com.gurnoor.orbit.data.TaskEntity(id = id, title = title, priority = p, context = ctx, createdAt = now.minusDays(id))
    }
    val c1 = Candidate("t1", "Submit Rime.ai deck draft", PlanPick.Existing(1), task = t(1, "Submit Rime.ai deck draft", 1, "Inter IIT · due Mon"))
    val c2 = Candidate("t2", "Fix SA portal login bug", PlanPick.Existing(2), task = t(2, "Fix SA portal login bug", 2, null).copy(source = TaskSource.DUMP))
    val c3 = Candidate("t3", "Order ESP32 + HX711", PlanPick.Existing(3), task = t(3, "Order ESP32 + HX711", 3, null).copy(source = TaskSource.DUMP))
    PlanScreen(
        ui = PlanUi(false, now.toLocalDate().plusDays(1), Energy.STEADY, 2, listOf(c1.copy(title = "Rime.ai deck"), c2.copy(title = "SA portal bug"), null), listOf(c1, c2, c3), true),
        calendar = PlanCalendar(3, "09:00"),
        today = now.toLocalDate(),
        onEnergy = {}, onCapture = {}, onFinishEmptyHead = {}, onToggle = {}, onClearSlot = {}, onAddNew = {}, onSet = {}, onNotTonight = {},
    )
}
