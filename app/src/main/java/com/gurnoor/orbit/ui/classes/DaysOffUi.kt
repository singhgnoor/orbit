package com.gurnoor.orbit.ui.classes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.DayOffEntity
import com.gurnoor.orbit.data.range
import com.gurnoor.orbit.domain.DayOffKind
import com.gurnoor.orbit.domain.DayRange
import com.gurnoor.orbit.domain.DaysOff
import com.gurnoor.orbit.ui.calendar.MonthGrid
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.screens.settings.OrbitSwitch
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import java.time.YearMonth

/** A day off being added (id 0) or changed. [range] is null until a day is tapped. */
data class DayOffForm(
    val id: Long = 0,
    val kind: DayOffKind,
    val name: String = "",
    val range: DayRange? = null,
    val onCalendar: Boolean = kind == DayOffKind.MIDSEM,
    val clearBlocks: Boolean = false,
    /** It has already begun: its first day is history. */
    val fixedFrom: LocalDate? = null,
) {
    fun toRow(): DayOffEntity? = range?.let { DayOffEntity(id, it.from, it.to, kind, name.trim(), onCalendar) }

    companion object {
        fun of(d: DayOffEntity, today: LocalDate) = DayOffForm(d.id, d.kind, d.name, d.range, d.onCalendar, fixedFrom = d.fromDate.takeIf { it.isBefore(today) })
    }
}

/** What the days would do: classes that make way, blocks Orbit planned there, and study sessions that move later. */
data class DayOffEffect(val classes: Int, val blocks: Int, val sessions: Int = 0)

@Composable
fun kindName(k: DayOffKind): String = stringResource(if (k == DayOffKind.MIDSEM) R.string.off_midsem else R.string.off_holiday)

fun weekdayDate(d: LocalDate) = "${dayShort(d.dayOfWeek.value)} ${shortDay(d)}"

@Composable
fun rangeText(r: DayRange): String =
    if (r.days == 1) weekdayDate(r.from) else stringResource(R.string.off_range, weekdayDate(r.from), weekdayDate(r.to))

/** K1 · Days off: one card each, and two dashed ways to add one. */
@Composable
fun DaysOffSection(days: List<Pair<DayOffEntity, Int>>, onAdd: (DayOffKind) -> Unit, onOpen: (DayOffEntity) -> Unit) {
    val sp = OrbitTheme.spacing
    val c = OrbitTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(sp.xs)) {
        SectionHeader(stringResource(R.string.off_section))
        days.forEach { (d, classes) ->
            val title = d.name.ifBlank { kindName(d.kind) }
            val cd = stringResource(R.string.class_edit_cd, title)
            OrbitCard(Modifier.fillMaxWidth().semantics { contentDescription = cd }, onClick = { onOpen(d) }) {
                Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(OrbitTheme.sizes.calendarBar).fillMaxHeight().clip(OrbitTheme.shapes.pill).background(c.accentPowder))
                    Spacer(Modifier.width(sp.sm))
                    Column(verticalArrangement = Arrangement.spacedBy(sp.xxs)) {
                        Text(title, style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary)
                        Text(rangeText(d.range), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                        Text(classesText(classes), style = OrbitTheme.type.caption, color = c.textSecondary)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
            DashedAdd(stringResource(R.string.off_add_midsem), Modifier.weight(1f)) { onAdd(DayOffKind.MIDSEM) }
            DashedAdd(stringResource(R.string.off_add_holiday), Modifier.weight(1f)) { onAdd(DayOffKind.HOLIDAY) }
        }
    }
}

@Composable
private fun classesText(n: Int): String = if (n == 0) stringResource(R.string.off_classes_none) else pluralStringResource(R.plurals.off_classes, n, n)

/** Dashed = not there yet. */
@Composable
fun DashedAdd(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val sp = OrbitTheme.spacing
    val c = OrbitTheme.colors
    Box(
        modifier.heightIn(min = OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.lg)
            .dashedBorder(c.accentPowder, OrbitTheme.sizes.hairline, sp.md, OrbitTheme.sizes.dashOn, OrbitTheme.sizes.dashOff)
            .clickable(role = Role.Button, onClick = onClick).padding(sp.sm),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = OrbitTheme.type.bodyStrong, color = c.textPowder) }
}

/** K3 · A day off: tap the days, clear them. */
@Composable
fun DayOffSheet(
    form: DayOffForm, today: LocalDate, effect: DayOffEffect?,
    onChange: (DayOffForm) -> Unit, onSave: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit,
) {
    val sp = OrbitTheme.spacing
    val c = OrbitTheme.colors
    val focus = LocalFocusManager.current
    var month by remember { mutableStateOf(YearMonth.from(form.range?.to ?: today)) }
    val range = form.range
    fun pick(r: DayRange) { focus.clearFocus(); month = YearMonth.from(r.to); onChange(form.copy(range = r)) }
    OrbitSheet(onDismiss = onDismiss) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(kindName(form.kind), style = OrbitTheme.type.titleMd, color = c.textPrimary)
            Spacer(Modifier.height(sp.xxs))
            Text(
                stringResource(if (form.fixedFrom != null) R.string.off_hint_begun else if (form.kind == DayOffKind.MIDSEM) R.string.off_hint_midsem else R.string.off_hint_holiday),
                style = OrbitTheme.type.bodyMd, color = c.textSecondary,
            )
            Spacer(Modifier.height(sp.sm))
            if (form.kind == DayOffKind.HOLIDAY && form.fixedFrom == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                    OrbitChip(stringResource(R.string.off_today), range == DayRange(today, today), { pick(DayRange(today, today)) })
                    today.plusDays(1).let { t -> OrbitChip(stringResource(R.string.off_tomorrow), range == DayRange(t, t), { pick(DayRange(t, t)) }) }
                }
                Spacer(Modifier.height(sp.sm))
            }
            MonthGrid(month, { month = it }, isOn = { d -> range != null && d in range }, isOpen = { !it.isBefore(today) }, onPick = { pick(DaysOff.tap(range, it, form.fixedFrom)) })
            Spacer(Modifier.height(sp.sm))
            OrbitTextField(form.name, { onChange(form.copy(name = it.take(40))) }, stringResource(if (form.kind == DayOffKind.MIDSEM) R.string.off_name_midsem else R.string.off_name_holiday), focusBorder = true, onDone = { focus.clearFocus() })
            Spacer(Modifier.height(sp.sm))
            SwitchRow(stringResource(R.string.off_show), form.onCalendar) { onChange(form.copy(onCalendar = it)) }
            if (range != null && (effect?.blocks ?: 0) > 0) {
                SwitchRow(pluralStringResource(R.plurals.off_clear_blocks, effect!!.blocks, effect.blocks), form.clearBlocks) { onChange(form.copy(clearBlocks = it)) }
            }
        }
        Spacer(Modifier.height(sp.sm))
        Text(
            if (range == null) stringResource(R.string.off_need_day)
            else rangeText(range) + ". " + classesText(effect?.classes ?: 0) + "." +
                (effect?.sessions?.takeIf { it > 0 }?.let { " " + pluralStringResource(R.plurals.off_sessions, it, it) + "." } ?: ""),
            style = OrbitTheme.type.caption, color = c.textSecondary,
        )
        Spacer(Modifier.height(sp.xs))
        OrbitButton(stringResource(if (form.id == 0L) R.string.off_save else R.string.class_save_edit), { focus.clearFocus(); onSave() }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised, enabled = range != null)
        if (form.id != 0L) CalmLink(stringResource(R.string.off_remove), onRemove, Modifier.fillMaxWidth())
    }
}

@Composable
fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        OrbitSwitch(on, onChange, text)
    }
}

/** Asks for the effect whenever the days change. */
@Composable
fun rememberEffect(form: DayOffForm, load: suspend (DayOffForm) -> DayOffEffect?): DayOffEffect? {
    var e by remember { mutableStateOf<DayOffEffect?>(null) }
    LaunchedEffect(form.range) { e = load(form) }
    return e
}
