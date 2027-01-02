package com.gurnoor.orbit.ui.screens.rhythms

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.IntentionEntity
import com.gurnoor.orbit.data.TreatEntity
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.HabitTile
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.MonoChip
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ProgressBar
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.ui.week.RhythmSheet
import com.gurnoor.orbit.ui.week.WeekSnackbar
import com.gurnoor.orbit.ui.week.rhythmCaption
import java.time.LocalDate

data class RhythmsActions(
    val onCheckIn: (HabitEntity) -> Unit = {},
    val onToggleRest: () -> Unit = {},
    val onSaveHabit: (HabitEntity) -> Unit = {},
    val onArchiveHabit: (HabitEntity) -> Unit = {},
    val onHandOver: (EverydayBlockEntity) -> Unit = {},
    val onUndo: (suspend () -> Unit) -> Unit = {},
    val onSaveIntention: (String, Int, Long?, Long?) -> Unit = { _, _, _, _ -> },
    val onRedeem: (TreatRow) -> Unit = {},
)

@Composable
fun RhythmsScreen(ui: RhythmsUi, a: RhythmsActions, afterHeader: (LazyListScope.() -> Unit)? = null) {
    var editingHabit by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingIntention by rememberSaveable { mutableStateOf(false) }
    var redeeming by rememberSaveable { mutableStateOf<Long?>(null) }

    OrbitScreen(overlay = { WeekSnackbar(a.onUndo) }) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(top = OrbitTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Kicker(
                        when {
                            ui.restDays == 0 -> stringResource(R.string.rhythms_kicker_no_rest, ui.weekNumber, ui.checkIns)
                            ui.restDays == 1 -> stringResource(R.string.rhythms_kicker, ui.weekNumber, ui.checkIns, ui.restDays)
                            else -> stringResource(R.string.rhythms_kicker_plural_rest, ui.weekNumber, ui.checkIns, ui.restDays)
                        },
                    )
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    Text(stringResource(R.string.rhythms_title), style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary)
                }
                RestChip(ui.restToday, a.onToggleRest)
            }
        }
        afterHeader?.invoke(this)
        item(key = "week") { WeekStrip(ui.week, ui.today) }

        if (ui.loaded && ui.habits.isEmpty()) {
            item(key = "habits-empty") {
                Text(stringResource(R.string.habits_empty), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
        }
        item(key = "habits") {
            Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                ui.habits.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                        pair.forEach { row ->
                            HabitTile(
                                name = row.habit.name,
                                schedule = rhythmCaption(row.habit),
                                week = row.week,
                                monthLabel = stringResource(R.string.month_count, row.monthCount),
                                onClick = { a.onCheckIn(row.habit) },
                                onLongClick = { editingHabit = row.habit.id },
                                checkedToday = row.checkedToday,
                                stateLabel = stringResource(if (row.checkedToday) R.string.habit_checked else R.string.habit_not_checked),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                CalmLink(stringResource(R.string.add_habit), { editingHabit = 0L }, Modifier.fillMaxWidth())
            }
        }

        item(key = "intent-header") {
            SectionHeader(stringResource(R.string.intentions_header), action = stringResource(R.string.action_edit), onAction = { editingIntention = true })
        }
        item(key = "intent") { IntentionHero(ui) }
        item(key = "treats") { TreatsCard(ui.treats, onRedeem = { redeeming = it.treat.id }) }
        item(key = "spendable") {
            Text(
                stringResource(R.string.spendable_xp, Format.number(ui.spendable)),
                style = OrbitTheme.type.monoNum, color = OrbitTheme.colors.textSecondary,
            )
        }
    }

    editingHabit?.let { id ->
        val h = ui.habits.firstOrNull { it.habit.id == id }?.habit ?: HabitEntity(name = "")
        RhythmSheet(h, ui.everyday, onDismiss = { editingHabit = null }, onSave = a.onSaveHabit, onPutAway = a.onArchiveHabit, onHandOver = a.onHandOver)
    }
    if (editingIntention) {
        IntentionSheet(ui.intention, ui.treats.map { it.treat }, ui.habits.map { it.habit }, onDismiss = { editingIntention = false }, onSave = a.onSaveIntention)
    }
    redeeming?.let { id ->
        ui.treats.firstOrNull { it.treat.id == id }?.let { row ->
            RedeemSheet(row, ui.spendable, onDismiss = { redeeming = null }, onRedeem = { a.onRedeem(row); redeeming = null })
        }
    }
}

@Composable
private fun RestChip(active: Boolean, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val shape = OrbitTheme.shapes.md
    Row(
        Modifier.heightIn(min = OrbitTheme.sizes.chipLarge).clip(shape)
            .background(if (active) c.accentPowderWash else c.bgCard)
            .border(BorderStroke(OrbitTheme.sizes.hairline, if (active) c.accentPowder else c.lineHairline), shape)
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = OrbitTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OrbitIcons.Moon, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm + OrbitTheme.spacing.xxs / 2))
        Spacer(Modifier.width(OrbitTheme.spacing.xs))
        Text(stringResource(if (active) R.string.rest_day_on else R.string.rest_day), style = OrbitTheme.type.bodyMd, color = c.textPowder)
    }
}

@Composable
private fun WeekStrip(week: List<Pair<LocalDate, DayState>>, today: LocalDate) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard)
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        week.forEach { (d, state) ->
            val isToday = d == today
            val stateText = stringResource(
                when (state) {
                    DayState.DONE -> R.string.week_state_done
                    DayState.REST -> R.string.week_state_rest
                    else -> R.string.week_state_open
                },
            )
            val cd = stringResource(R.string.cd_week_day, Format.dayName(d), stateText)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd }) {
                Text(
                    Format.weekdayLetter(d),
                    style = OrbitTheme.type.label.copy(fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium),
                    color = if (isToday) c.textPrimary else c.textSecondary,
                )
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                val size = OrbitTheme.sizes.weekCircle
                var m = Modifier.size(size).clip(CircleShape)
                m = when (state) {
                    DayState.DONE -> m.background(c.accentPowder)
                    DayState.REST -> m.background(c.bgCardRaised).dashedBorder(c.textMuted.copy(alpha = 0.5f), OrbitTheme.sizes.dashedStroke, size / 2, OrbitTheme.spacing.xxs - OrbitTheme.spacing.xxs / 4, OrbitTheme.spacing.xxs / 2)
                    else -> m.background(c.bgCardRaised)
                }
                if (isToday) m = m.border(OrbitTheme.sizes.todayRing, c.textPowder, CircleShape)
                Box(m)
            }
        }
    }
}

@Composable
private fun IntentionHero(ui: RhythmsUi) {
    val c = OrbitTheme.colors
    val target = ui.intention?.target ?: 5
    val text = ui.intention?.text ?: stringResource(R.string.intention_default)
    val left = (target - ui.intentionProgress).coerceAtLeast(0)
    HeroCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(OrbitTheme.spacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(OrbitIcons.Trophy, null, tint = c.textOnPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
            Text(stringResource(R.string.intention_week, text), style = OrbitTheme.type.bodyEmphasis, color = c.textOnPowder, modifier = Modifier.weight(1f))
            Text("${ui.intentionProgress.coerceAtMost(target)}/$target", style = OrbitTheme.type.monoNum, color = c.textOnPowder)
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        ProgressBar(ui.intentionProgress / target.toFloat(), track = c.accentPowderWash.copy(alpha = 0.7f), fill = c.textOnPowder)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(
            when {
                left == 0 && ui.rewardName != null -> stringResource(R.string.intention_reward_reached, ui.rewardName)
                left == 0 -> stringResource(R.string.intention_reached)
                ui.rewardName != null -> stringResource(R.string.intention_reward_left, left, ui.rewardName.lowercase())
                else -> stringResource(R.string.intention_no_reward_left, left)
            },
            style = OrbitTheme.type.bodyMd, color = c.textOnPowder,
        )
    }
}

@Composable
private fun TreatsCard(treats: List<TreatRow>, onRedeem: (TreatRow) -> Unit) {
    val c = OrbitTheme.colors
    if (treats.isEmpty()) {
        Text(stringResource(R.string.treats_empty), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
        return
    }
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard)) {
        treats.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(thickness = OrbitTheme.sizes.hairline, color = c.lineHairline)
            Row(
                Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget + OrbitTheme.spacing.xs)
                    .clickable(role = Role.Button) { onRedeem(row) }
                    .padding(horizontal = OrbitTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OrbitIcons.treat(row.treat.icon), null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.icon))
                Spacer(Modifier.width(OrbitTheme.spacing.md))
                Text(row.treat.name, style = OrbitTheme.type.bodyMd.copy(fontSize = OrbitTheme.type.bodyEmphasis.fontSize), color = c.textPrimary, modifier = Modifier.weight(1f))
                MonoChip(
                    stringResource(R.string.xp_amount, Format.number(row.cost)),
                    background = if (row.discounted) c.accentPowderWash else c.bgCardRaised,
                    color = if (row.discounted) c.textPowder else c.textSecondary,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntentionSheet(current: IntentionEntity?, treats: List<TreatEntity>, rhythms: List<HabitEntity>, onDismiss: () -> Unit, onSave: (String, Int, Long?, Long?) -> Unit) {
    var counts by rememberSaveable { mutableStateOf(current?.habitId) }
    var text by rememberSaveable { mutableStateOf(current?.text.orEmpty()) }
    var target by rememberSaveable { mutableIntStateOf(current?.target ?: 5) }
    // The words follow what it counts, until they're my own.
    val usual = stringResource(R.string.intention_default)
    val follow = { name: String -> if (text.isBlank() || text == usual || rhythms.any { it.name == text }) text = name }
    var reward by rememberSaveable { mutableStateOf(current?.rewardTreatId) }
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.intention_edit_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(text, { text = it }, stringResource(R.string.intention_text_hint), focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Text(stringResource(R.string.intention_target), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            (1..7).forEach { n -> OrbitChip("$n", target == n, { target = n }, Modifier.weight(1f)) }
        }
        if (rhythms.isNotEmpty()) {
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            Text(stringResource(R.string.intention_counts), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                OrbitChip(stringResource(R.string.intention_counts_evenings), counts == null, { counts = null; follow(usual) })
                rhythms.forEach { h -> OrbitChip(h.name, counts == h.id, { counts = h.id; follow(h.name); h.timesPerWeek?.let { target = it } }) }
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Text(stringResource(R.string.intention_reward), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            OrbitChip(stringResource(R.string.intention_reward_none), reward == null, { reward = null })
            treats.forEach { t -> OrbitChip(t.name, reward == t.id, { reward = t.id }) }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(stringResource(R.string.action_save), { onSave(text, target, reward, counts); onDismiss() }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
    }
}

@Composable
private fun RedeemSheet(row: TreatRow, spendable: Int, onDismiss: () -> Unit, onRedeem: () -> Unit) {
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.treat_redeem_title, row.treat.name), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        val enough = spendable >= row.cost
        Text(
            if (enough) stringResource(R.string.treat_redeem_body, Format.number(row.cost), Format.number(spendable))
            else stringResource(R.string.treat_redeem_short, Format.number(spendable)),
            style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary,
        )
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        if (enough) {
            OrbitButton(stringResource(R.string.treat_redeem_confirm), onRedeem, Modifier.fillMaxWidth())
        }
        CalmLink(stringResource(R.string.action_cancel), onDismiss, Modifier.fillMaxWidth())
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun RhythmsPreview() = OrbitTheme {
    val today = LocalDate.of(2026, 11, 8)
    val monday = today.minusDays(6)
    val week = (0..6).map { monday.plusDays(it.toLong()) to if (it == 2) DayState.REST else if (it < 6) DayState.DONE else DayState.OPEN }
    fun h(id: Long, n: String, s: String, w: List<Boolean>, m: Int) = HabitRow(HabitEntity(id, n, s), w, m, false)
    RhythmsScreen(
        RhythmsUi(
            true, today, week, 45, 19, 1, false,
            listOf(
                h(1, "Codeforces", "Daily · 2 problems", listOf(true, true, true, true, true, true, false), 12),
                h(2, "Gym", "Mon–Sat", listOf(true, false, true, true, true, false, false), 16),
                h(3, "Read 20 pages", "Most days · before bed", listOf(true, true, true, true, true, false, false), 9),
                h(4, "Phone down 1 AM", "Daily", listOf(true, true, true, true, true, true, false), 15),
            ),
            IntentionEntity(monday, "plan most evenings", 5, 3), 4, "Movie night",
            listOf(TreatRow(TreatEntity(1, "Gaming hour", "zap", 500), 500, false), TreatRow(TreatEntity(2, "Favourite meal out", "gift", 800), 800, false)),
            1240,
        ),
        RhythmsActions(),
    )
}
