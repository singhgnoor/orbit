package com.gurnoor.orbit.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.gurnoor.orbit.ui.theme.OrbitTheme

// ---------- Buttons ----------

/** Raised = card-raised fill, for a secondary button that sits on a white sheet (C1 "Edit"). */
enum class ButtonStyle { Primary, Secondary, Calm, Soft, Raised }

/**
 * Primary = the one orange CTA on a screen. Secondary = white. Calm = transparent text button.
 * [trailing] lets the plan CTA show its "+50 XP" chip and arrow.
 */
@Composable
fun OrbitButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    enabled: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    val (bg, fg) = when (style) {
        ButtonStyle.Primary -> c.accentRacing to c.textOnRacing
        ButtonStyle.Secondary -> c.bgCard to c.textPrimary
        ButtonStyle.Calm -> Color.Transparent to c.textPrimary
        // Powder fill for quiet endings ("Goodnight" on Day sealed).
        ButtonStyle.Soft -> c.accentPowder to c.textOnPowder
        ButtonStyle.Raised -> c.bgCardRaised to c.textPrimary
    }
    Row(
        modifier = modifier
            .heightIn(min = OrbitTheme.sizes.button)
            .clip(OrbitTheme.shapes.md)
            .background(if (enabled) bg else bg.copy(alpha = 0.5f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = OrbitTheme.spacing.lg),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = OrbitTheme.type.button, color = if (enabled) fg else fg.copy(alpha = 0.6f))
        if (trailing != null) {
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
            trailing()
        }
    }
}

/**
 * Small text action (Edit, Open, See all, Sort now), powder text. It lays out at the header's
 * 24dp height; Compose extends touch handling for small pointer targets to the 48dp minimum,
 * so it stays easy to hit without inflating the header.
 */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = OrbitTheme.colors.textPowder) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = OrbitTheme.spacing.xl, minWidth = OrbitTheme.sizes.touchTarget)
            .clip(OrbitTheme.shapes.sm)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = OrbitTheme.spacing.xxs),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OrbitTheme.type.bodyMd, color = color)
    }
}

/** Underline-free secondary link, e.g. "Not tonight — tomorrow morning works too". */
@Composable
fun CalmLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = OrbitTheme.sizes.touchTarget)
            .clip(OrbitTheme.shapes.sm)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = OrbitTheme.spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary, textAlign = TextAlign.Center)
    }
}

// ---------- Section header ----------

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = OrbitTheme.spacing.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(),
            style = OrbitTheme.type.labelCaps,
            color = OrbitTheme.colors.textSecondary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (action != null) TextAction(action, onAction)
    }
}

/** The small caps kicker above screen titles ("SUN · 8 NOV", "BRAIN DUMP"). */
@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = OrbitTheme.colors.textSecondary) {
    Text(text.uppercase(), style = OrbitTheme.type.labelCaps, color = color, modifier = modifier)
}

/** Kicker + serif title block used at the top of every screen. */
@Composable
fun ScreenTitle(kicker: String, title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Kicker(kicker)
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(
            title,
            style = OrbitTheme.type.titleLg,
            color = OrbitTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
    }
}

// ---------- Surfaces ----------

/** White card on paper. No border unless [selected] (1dp powder). */
@Composable
fun OrbitCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(OrbitTheme.spacing.md),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = OrbitTheme.shapes.xl
    var m = modifier.clip(shape).background(OrbitTheme.colors.bgCard)
    if (selected) m = m.border(BorderStroke(OrbitTheme.sizes.selectedBorder, OrbitTheme.colors.accentPowder), shape)
    if (onClick != null || onLongClick != null) {
        m = m.combinedClickableCompat(onClick = onClick ?: {}, onLongClick = onLongClick)
    }
    Column(m.padding(padding), content = content)
}

/** The one solid powder block on a screen. */
@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(OrbitTheme.spacing.lg),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(OrbitTheme.shapes.xl)
            .background(OrbitTheme.colors.accentPowder)
            .padding(padding),
        content = content,
    )
}

/** Rounded square tile holding an icon (moon on Plan, gift on Today). */
@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier, background: Color = OrbitTheme.colors.accentPowderWash) {
    Box(
        modifier.size(OrbitTheme.sizes.iconTile).clip(OrbitTheme.shapes.md).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconMd))
    }
}

/** Neutral tag ("P1", "Todo"): card-raised fill, secondary text. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(OrbitTheme.shapes.sm).background(OrbitTheme.colors.bgCardRaised)
            .padding(horizontal = OrbitTheme.spacing.xs, vertical = OrbitTheme.spacing.xxs),
    ) {
        Text(text, style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary)
    }
}

/** Mono cost/XP chip ("500 XP", "+50 XP"). */
@Composable
fun MonoChip(text: String, modifier: Modifier = Modifier, background: Color = OrbitTheme.colors.bgCardRaised, color: Color = OrbitTheme.colors.textSecondary) {
    Box(
        modifier.clip(OrbitTheme.shapes.sm).background(background)
            .padding(horizontal = OrbitTheme.spacing.xs, vertical = OrbitTheme.spacing.xxs),
    ) {
        Text(text, style = OrbitTheme.type.monoNum, color = color, maxLines = 1)
    }
}

/** Level badge: powder-wash circle with "Lv7" in Fraunces. */
@Composable
fun LevelBadge(level: Int, onClick: () -> Unit, contentDescription: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(OrbitTheme.sizes.levelBadge)
            .clip(CircleShape)
            .background(OrbitTheme.colors.accentPowderWash)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text("Lv$level", style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textOnPowder, maxLines = 1)
    }
}

/** Thin rounded progress bar. */
@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    track: Color = OrbitTheme.colors.bgCardRaised,
    fill: Color = OrbitTheme.colors.textOnPowder,
    height: Dp = OrbitTheme.sizes.progressBar,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(height).clip(OrbitTheme.shapes.pill).background(track)) {
        Box(
            Modifier.width(maxWidth * progress.coerceIn(0f, 1f)).height(height)
                .clip(OrbitTheme.shapes.pill).background(fill),
        )
    }
}

/** One calm sentence for empty states. */
@Composable
fun EmptyLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = OrbitTheme.type.bodyMd,
        color = OrbitTheme.colors.textSecondary,
        modifier = modifier.fillMaxWidth().padding(vertical = OrbitTheme.spacing.sm),
        overflow = TextOverflow.Ellipsis,
    )
}
