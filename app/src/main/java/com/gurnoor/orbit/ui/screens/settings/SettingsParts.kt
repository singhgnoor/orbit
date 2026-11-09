package com.gurnoor.orbit.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** A white card grouping rows, with hairline dividers between them. */
@Composable
fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(OrbitTheme.colors.bgCard),
        content = content,
    )
}

@Composable
fun GroupDivider() = HorizontalDivider(
    thickness = OrbitTheme.sizes.hairline,
    color = OrbitTheme.colors.lineHairline,
    modifier = Modifier.padding(horizontal = OrbitTheme.spacing.md),
)

/** Label on the left, value (mono for times) on the right. */
@Composable
fun SettingsRow(
    label: String,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    caption: String? = null,
    mono: Boolean = true,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    var m = Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget + OrbitTheme.spacing.xs)
    if (onClick != null) m = m.clickable(role = Role.Button, onClick = onClick)
    Row(m.padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.icon))
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary)
            if (caption != null) Text(caption, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
        if (value != null) {
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
            Text(value, style = if (mono) OrbitTheme.type.monoNum else OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
        }
        trailing?.invoke()
    }
}

/** A calm pill switch: powder when on, card-raised when off. No Material switch styling. */
@Composable
fun OrbitToggle(checked: Boolean, onChange: (Boolean) -> Unit, label: String) = OrbitSwitch(checked, onChange, label)

/**
 * CALENDAR_SPEC §3 OrbitSwitch: 44×26; on = text/powder track, off = card-raised track; a white
 * 20dp knob with a soft shadow. Exposes real on/off semantics for TalkBack.
 */
@Composable
fun OrbitSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val track by animateColorAsState(if (checked) c.textPowder else c.bgCardRaised, tween(OrbitMotion.SHORT), label = "track")
    val sz = OrbitTheme.sizes
    val inset = (sz.toggleHeight - sz.switchKnob) / 2
    val knob by animateDpAsState(if (checked) sz.toggleWidth - sz.switchKnob - inset else inset, tween(OrbitMotion.SHORT), label = "knob")
    Box(
        modifier
            .size(width = sz.toggleWidth, height = sz.toggleHeight)
            .clip(OrbitTheme.shapes.pill)
            .background(track)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label },
    ) {
        Box(
            Modifier.offset(x = knob, y = inset).size(sz.switchKnob)
                .shadow(OrbitTheme.spacing.xxs / 2, CircleShape, ambientColor = c.textPrimary.copy(alpha = 0.25f), spotColor = c.textPrimary.copy(alpha = 0.25f))
                .clip(CircleShape).background(c.bgCard),
        )
    }
}

/** Time picker in Orbit's language: a big Fraunces clock with gentle − / + steps. */
@Composable
fun TimeSheet(title: String, minutes: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit, stepMinutes: Int = 5) {
    var value by remember { mutableIntStateOf(minutes) }
    fun shift(by: Int) { value = ((value + by) % 1440 + 1440) % 1440 }
    OrbitSheet(onDismiss = onDismiss) {
        Text(title, style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Stepper(onMinus = { shift(-60) }, onPlus = { shift(60) }, label = "hour")
            Spacer(Modifier.width(OrbitTheme.spacing.md))
            Text(Format.minutes(value), style = OrbitTheme.type.displayXl.copy(fontSize = OrbitTheme.type.displayXl.fontSize * 0.8f), color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.width(OrbitTheme.spacing.md))
            Stepper(onMinus = { shift(-stepMinutes) }, onPlus = { shift(stepMinutes) }, label = "minutes")
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xl))
        OrbitButton(stringResource(R.string.action_save), onClick = { onSave(value); onDismiss() }, modifier = Modifier.fillMaxWidth(),
            style = com.gurnoor.orbit.ui.components.ButtonStyle.Secondary)
    }
}

@Composable
private fun Stepper(onMinus: () -> Unit, onPlus: () -> Unit, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StepButton("+", "More $label", onPlus)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        StepButton("−", "Less $label", onMinus)
    }
}

@Composable
private fun StepButton(symbol: String, cd: String, onClick: () -> Unit) {
    Box(
        Modifier.size(OrbitTheme.sizes.touchTarget).clip(CircleShape).background(OrbitTheme.colors.bgCardRaised)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textSecondary)
    }
}

