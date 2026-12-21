package com.gurnoor.orbit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme

// ---------- Chips ----------

/**
 * Pill chip. Unselected: card-raised fill, secondary text.
 * Selected: powder-wash fill, 1dp powder border, powder text.
 * [large] is the energy / feeling chip size used on Plan and Wind-down.
 */
@Composable
fun OrbitChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    val bg by animateColorAsState(if (selected) c.accentPowderWash else c.bgCardRaised, tween(OrbitMotion.SHORT), label = "chipBg")
    val fg by animateColorAsState(if (selected) c.textPowder else c.textSecondary, tween(OrbitMotion.SHORT), label = "chipFg")
    val shape = if (large) OrbitTheme.shapes.md else OrbitTheme.shapes.pill
    Row(
        modifier = modifier
            .heightIn(min = if (large) OrbitTheme.sizes.chipLarge else OrbitTheme.sizes.chip)
            .clip(shape)
            .background(bg)
            .border(BorderStroke(OrbitTheme.sizes.selectedBorder, if (selected) c.accentPowder else Color.Transparent), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "selected" else "not selected" }
            .padding(horizontal = OrbitTheme.spacing.sm),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            if (text.isNotEmpty()) Spacer(Modifier.width(OrbitTheme.spacing.xs))
        }
        if (text.isNotEmpty()) Text(text, style = if (large) OrbitTheme.type.bodyMd else OrbitTheme.type.label, color = fg, maxLines = 1)
    }
}

// ---------- Checkbox ----------

@Composable
fun OrbitCheckbox(checked: Boolean, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val fill by animateColorAsState(if (checked) c.textPowder else Color.Transparent, tween(OrbitMotion.MEDIUM), label = "checkFill")
    val stroke by animateColorAsState(if (checked) c.textPowder else c.textMuted, tween(OrbitMotion.MEDIUM), label = "checkStroke")
    Box(
        modifier
            .size(OrbitTheme.sizes.checkbox)
            .clip(OrbitTheme.shapes.check)
            .background(fill)
            .border(OrbitTheme.sizes.checkboxStroke, stroke, OrbitTheme.shapes.check),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(OrbitIcons.Check, contentDescription = null, tint = c.bgCard, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
        }
    }
}

// ---------- Task row ----------

/**
 * White 64dp card: checkbox · title + meta · neutral tag.
 * Tapping the checkbox toggles; tapping the row opens the edit sheet.
 * Done = strikethrough title in text/done, animated over 240ms.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TaskRow(
    title: String,
    meta: String?,
    done: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
    onClick: (() -> Unit)? = null,
    toggleLabel: String = title,
    /** Checkbox state; defaults to [done]. Plan candidates are checked without being done. */
    checked: Boolean = done,
    /** Optional hold action on the row (e.g. "Already done" / "Let it go" on Plan). */
    onLongClick: (() -> Unit)? = null,
    /** A trailing text action instead of a tag (e.g. "+ Big 3" on a to-do). */
    trailing: (@Composable () -> Unit)? = null,
    /** Orbit 3: the size mark before the title (faded when [sizeGuess]). */
    size: com.gurnoor.orbit.domain.TaskSize? = null,
    sizeGuess: Boolean = false,
    sizeMinutes: Int? = null,
) {
    val c = OrbitTheme.colors
    val haptics = LocalHapticFeedback.current
    val titleColor by animateColorAsState(if (done) c.textDone else c.textPrimary, tween(OrbitMotion.MEDIUM), label = "taskTitle")
    var row = modifier
        .fillMaxWidth()
        .heightIn(min = OrbitTheme.sizes.taskRowHeight)
        .clip(OrbitTheme.shapes.xl)
        .background(c.bgCard)
    if (onLongClick != null) {
        row = row.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongClick()
        })
    } else if (onClick != null) row = row.clickable(onClick = onClick)
    Row(row.padding(end = OrbitTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        // The checkbox gets its own 48dp hit area so it never fights the row tap.
        Box(
            Modifier
                .padding(start = OrbitTheme.spacing.xxs)
                .size(OrbitTheme.sizes.touchTarget + OrbitTheme.spacing.xxs)
                .clip(CircleShape)
                .clickable(role = Role.Checkbox) {
                    if (!checked) haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    onToggle()
                }
                .semantics {
                    contentDescription = toggleLabel
                    stateDescription = if (checked) "checked" else "not checked"
                },
            contentAlignment = Alignment.Center,
        ) { OrbitCheckbox(checked) }
        if (size != null) {
            SizeMark(
                size, done = done, guess = sizeGuess,
                description = sizeDescription(size, sizeMinutes ?: size.defaultMinutes, sizeGuess),
            )
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
        }
        Column(Modifier.weight(1f).padding(vertical = OrbitTheme.spacing.sm)) {
            Text(
                title,
                style = OrbitTheme.type.bodyStrong,
                color = titleColor,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!meta.isNullOrBlank()) {
                Spacer(Modifier.height(OrbitTheme.spacing.xxs / 2))
                Text(meta, style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (tag != null) {
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            Tag(tag)
        }
        if (trailing != null) {
            Spacer(Modifier.width(OrbitTheme.spacing.xs))
            trailing()
        }
    }
}

// ---------- Habit tile ----------

/** Seven week dots: done = powder, rest/empty = card-raised. */
@Composable
fun WeekDots(days: List<Boolean>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(OrbitTheme.sizes.weekDotGap)) {
        days.forEach { done ->
            Box(
                Modifier.size(OrbitTheme.sizes.weekDot).clip(CircleShape)
                    .background(if (done) OrbitTheme.colors.accentPowder else OrbitTheme.colors.bgCardRaised),
            )
        }
    }
}

@Composable
fun HabitTile(
    name: String,
    schedule: String,
    week: List<Boolean>,
    monthLabel: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    checkedToday: Boolean = false,
    stateLabel: String = "",
) {
    OrbitCard(
        modifier = modifier.semantics(mergeDescendants = true) { stateDescription = stateLabel },
        onClick = onClick,
        onLongClick = onLongClick,
        padding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = OrbitTheme.spacing.md,
            vertical = OrbitTheme.spacing.lg,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name, style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (checkedToday) {
                Icon(OrbitIcons.Check, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(schedule, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        WeekDots(week)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(OrbitIcons.Flame, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
            Spacer(Modifier.width(OrbitTheme.spacing.xxs))
            Text(monthLabel, style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
        }
    }
}

/** Calendar line: mono time · 3dp powder bar · title + meta. */
@Composable
fun CalendarLine(time: String, title: String, meta: String?, modifier: Modifier = Modifier, faded: Boolean = false) {
    Row(modifier.fillMaxWidth().heightIn(min = OrbitTheme.spacing.xxxl), verticalAlignment = Alignment.CenterVertically) {
        Text(time, style = OrbitTheme.type.monoNum, color = OrbitTheme.colors.textSecondary, modifier = Modifier.width(OrbitTheme.spacing.xxxl + OrbitTheme.spacing.sm))
        Box(
            Modifier.width(OrbitTheme.sizes.calendarBar).height(OrbitTheme.spacing.xxxl - OrbitTheme.spacing.xxs / 2)
                .clip(OrbitTheme.shapes.pill)
                .background(if (faded) OrbitTheme.colors.accentPowder else OrbitTheme.colors.accentMist),
        )
        Spacer(Modifier.width(OrbitTheme.spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!meta.isNullOrBlank()) {
                Text(meta, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
