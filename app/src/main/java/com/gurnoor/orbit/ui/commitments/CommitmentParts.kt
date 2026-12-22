package com.gurnoor.orbit.ui.commitments

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.CommitmentEntity
import com.gurnoor.orbit.domain.WeeklyHours
import com.gurnoor.orbit.ui.calendar.DateSheet
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val HOLD_MS = 450L
private const val REPEAT_MS = 110L

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

/** "15 Feb", with the year once it's more than ten months away or in the past year. */
fun shortDate(d: LocalDate, today: LocalDate): String =
    d.format(if (d.isAfter(today.plusMonths(10)) || d.isBefore(today.minusMonths(10))) dayMonthYear else dayMonth)

/** "5" or "2.5". */
fun hoursText(h: Float): String = if (h % 1f == 0f) h.toInt().toString() else "%.1f".format(Locale.UK, h)

/** "5 h a week · until 15 Feb" */
@Composable
fun commitmentMeta(c: CommitmentEntity, today: LocalDate): String =
    stringResource(R.string.week_hours, hoursText(c.hoursPerWeek)) + " · " +
        (c.endDate?.let { stringResource(R.string.week_until, shortDate(it, today)) } ?: stringResource(R.string.week_open_ended))

/** A calm − 3 h a week + stepper in half hours. */
@Composable
fun HoursStepper(hours: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        RoundStep(OrbitIcons.Minus, stringResource(R.string.hours_less_cd), hours > WeeklyHours.MIN) { onChange(WeeklyHours.less(hours)) }
        Text(
            stringResource(R.string.week_hours, hoursText(hours)), style = OrbitTheme.type.titleMd, color = c.textPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        RoundStep(OrbitIcons.Plus, stringResource(R.string.hours_more_cd), hours < WeeklyHours.MAX) { onChange(WeeklyHours.more(hours)) }
    }
}

@Composable
private fun RoundStep(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    // Holding it keeps going, so 12 h isn't 18 taps. The tap that ends a hold adds nothing.
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val step by rememberUpdatedState(onClick)
    val on by rememberUpdatedState(enabled)
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        held = false
        delay(HOLD_MS)
        while (on) { held = true; step(); delay(REPEAT_MS) }
    }
    Box(
        Modifier.size(OrbitTheme.sizes.touchTarget).clip(CircleShape).background(c.bgCardRaised)
            .clickable(source, LocalIndication.current, enabled = enabled, role = Role.Button) { if (held) held = false else onClick() }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (enabled) c.textPrimary else c.textDone, modifier = Modifier.size(OrbitTheme.sizes.icon)) }
}

/** Open-ended, or a date from the calm month grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UntilChips(until: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit, modifier: Modifier = Modifier) {
    var picking by remember { mutableStateOf(false) }
    val sp = OrbitTheme.spacing
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
        OrbitChip(stringResource(R.string.week_open_ended_chip), until == null, { onChange(null) })
        OrbitChip(until?.let { stringResource(R.string.week_until_chip, shortDate(it, today)) } ?: stringResource(R.string.week_pick_date), until != null, { picking = true })
    }
    if (picking) {
        DateSheet(stringResource(R.string.week_until_title), until ?: today.plusMonths(2), onDismiss = { picking = false }, onPick = { d ->
            // An end date can't be behind us; today is the earliest.
            onChange(if (d.isBefore(today)) today else d); picking = false
        })
    }
}

/**
 * What the week holds against what it has, for the powder hero: each commitment a segment, the
 * new one in white. The light track is the free time. No limit line and no warning colour.
 */
@Composable
fun WeekBar(held: List<Float>, extra: Float, freeHours: Int, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val total = held.sum() + extra
    val scale = maxOf(total, freeHours.toFloat(), 1f)
    val label = stringResource(R.string.week_bar_cd, hoursText(total), freeHours)
    val moving by animateFloatAsState(extra, tween(OrbitMotion.MEDIUM), label = "weekBarExtra")
    Row(
        modifier.fillMaxWidth().height(OrbitTheme.sizes.phoneHeroBar).clip(OrbitTheme.shapes.pill).background(c.accentPowderWash)
            .clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(OrbitTheme.sizes.timelineGap),
    ) {
        held.filter { it > 0f }.forEach { Box(Modifier.weight(it).fillMaxHeight().background(c.textPowder)) }
        if (moving > 0.01f) Box(Modifier.weight(moving).fillMaxHeight().background(c.textOnPowder))
        val rest = scale - held.sum() - moving
        if (rest > 0.01f) Spacer(Modifier.weight(rest))
    }
}

/** "Your calendar has around 22 h free next week.", or null with no calendar access. */
@Composable
fun freeLine(freeHours: Int?): String? = when {
    freeHours == null -> null
    freeHours <= 0 -> stringResource(R.string.week_free_none)
    else -> stringResource(R.string.week_free, freeHours)
}

/** The optional "Part of" row on a task (§3.5). Hidden when nothing is active. Tapping the chosen one clears it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartOfChips(active: List<CommitmentEntity>, selected: Long?, onSelect: (Long?) -> Unit, modifier: Modifier = Modifier) {
    if (active.isEmpty()) return
    val sp = OrbitTheme.spacing
    Column(modifier) {
        Text(stringResource(R.string.part_of), style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(sp.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
            active.forEach { c -> OrbitChip(c.title, selected == c.id, { onSelect(if (selected == c.id) null else c.id) }, Modifier.widthIn(max = OrbitTheme.sizes.drawerWidth)) }
        }
    }
}
