package com.gurnoor.orbit.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** An OrbitTheme month picker for one date. */
@Composable
fun DateSheet(title: String, selected: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit, notBefore: LocalDate? = null) {
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    OrbitSheet(onDismiss = onDismiss) {
        Text(title, style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        MonthGrid(month, { month = it }, isOn = { it == selected }, isOpen = { notBefore == null || !it.isBefore(notBefore) }, onPick = onPick)
    }
}

/** ‹ Month › and a calm 7-column grid. */
@Composable
fun MonthGrid(month: YearMonth, onMonth: (YearMonth) -> Unit, isOn: (LocalDate) -> Boolean, isOpen: (LocalDate) -> Boolean, onPick: (LocalDate) -> Unit) {
    val c = OrbitTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(OrbitIcons.ArrowLeft, stringResource(R.string.cd_month_before), tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable(role = Role.Button) { onMonth(month.minusMonths(1)) }.padding(OrbitTheme.spacing.sm))
        Text(
            "${month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${month.year}",
            style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
        )
        Icon(OrbitIcons.ArrowRight, stringResource(R.string.cd_month_after), tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable(role = Role.Button) { onMonth(month.plusMonths(1)) }.padding(OrbitTheme.spacing.sm))
    }
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
        DayOfWeek.entries.forEach { d ->
            Text(d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), style = OrbitTheme.type.label11, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
    }
    val lead = month.atDay(1).dayOfWeek.value - 1
    val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            (0 until 7).forEach { i ->
                val d = week.getOrNull(i)
                Box(Modifier.weight(1f).height(OrbitTheme.sizes.touchTarget), contentAlignment = Alignment.Center) {
                    if (d != null) {
                        val on = isOn(d)
                        val open = isOpen(d)
                        Text(
                            "${d.dayOfMonth}", style = OrbitTheme.type.bodyMd, color = if (on) c.textPowder else if (open) c.textPrimary else c.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.size(OrbitTheme.sizes.touchTarget - OrbitTheme.spacing.xs).clip(OrbitTheme.shapes.pill)
                                .background(if (on) c.accentPowderWash else Color.Transparent)
                                .clickable(enabled = open, role = Role.Button) { onPick(d) }
                                .semantics { selected = on }
                                .padding(top = OrbitTheme.spacing.sm),
                        )
                    }
                }
            }
        }
    }
}
