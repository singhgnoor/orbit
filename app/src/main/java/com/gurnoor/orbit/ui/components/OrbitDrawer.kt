package com.gurnoor.orbit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme

/**
 * Opens the side menu from anywhere in the tree. Provided by OrbitRoot once onboarding is done;
 * null means "no menu here" (onboarding), so screens simply don't show the button.
 */
val LocalOpenDrawer = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Every place the side menu can take you. */
enum class DrawerDestination { Today, Week, Plan, Habits, Dump, Notes, Classes, Courses, Phone, Commitments, Decisions, Settings }

/** The three-line menu button at the top-left of a screen. Its glyph lines up with the 24dp text edge. */
@Composable
fun MenuButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cd = stringResource(R.string.cd_open_menu)
    Box(
        modifier
            .offset(x = -OrbitTheme.spacing.xs)
            .size(OrbitTheme.sizes.menuButton)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Menu, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconLg))
    }
}

/**
 * The side menu itself: paper sheet, Fraunces wordmark, quiet list. The current place gets the same
 * powder-wash pill as the nav bar. No counts or badges, on purpose.
 */
@Composable
fun OrbitDrawerContent(
    selected: DrawerDestination?,
    name: String,
    levelLine: String,
    onSelect: (DrawerDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    Column(
        modifier
            .width(OrbitTheme.sizes.drawerWidth)
            .fillMaxHeight()
            .clip(OrbitTheme.shapes.drawer)
            .background(c.bgBase)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.lg),
    ) {
        // Header: the mark, the wordmark, and who's orbiting.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = OrbitTheme.spacing.xs)) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), null,
                // The mark sits inside a 108-unit grid with generous padding; trim it visually.
                modifier = Modifier.size(OrbitTheme.sizes.drawerMark).offset(x = -OrbitTheme.spacing.sm),
            )
            Text(
                stringResource(R.string.app_name),
                style = OrbitTheme.type.drawerWordmark,
                color = c.textPrimary,
                modifier = Modifier.offset(x = -OrbitTheme.spacing.md),
            )
        }
        Column(Modifier.padding(horizontal = OrbitTheme.spacing.sm)) {
            if (name.isNotBlank()) {
                Text(name, style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary)
                Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            }
            Text(levelLine, style = OrbitTheme.type.monoNum, color = c.textSecondary)
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xl))

        DrawerItem(stringResource(R.string.drawer_today), OrbitIcons.Home, selected == DrawerDestination.Today) { onSelect(DrawerDestination.Today) }
        DrawerItem(stringResource(R.string.week_open), OrbitIcons.Calendar, selected == DrawerDestination.Week) { onSelect(DrawerDestination.Week) }
        DrawerItem(stringResource(R.string.drawer_plan), OrbitIcons.CalendarCheck, selected == DrawerDestination.Plan) { onSelect(DrawerDestination.Plan) }
        DrawerItem(stringResource(R.string.drawer_habits), OrbitIcons.Flame, selected == DrawerDestination.Habits) { onSelect(DrawerDestination.Habits) }
        DrawerItem(stringResource(R.string.drawer_dump), OrbitIcons.Pen, selected == DrawerDestination.Dump) { onSelect(DrawerDestination.Dump) }
        DrawerItem(stringResource(R.string.drawer_notes), OrbitIcons.Book, selected == DrawerDestination.Notes) { onSelect(DrawerDestination.Notes) }
        DrawerItem(stringResource(R.string.drawer_classes), OrbitIcons.Grid, selected == DrawerDestination.Classes) { onSelect(DrawerDestination.Classes) }
        DrawerItem(stringResource(R.string.drawer_courses), OrbitIcons.Film, selected == DrawerDestination.Courses) { onSelect(DrawerDestination.Courses) }
        DrawerItem(stringResource(R.string.drawer_phone), OrbitIcons.PhoneOff, selected == DrawerDestination.Phone) { onSelect(DrawerDestination.Phone) }
        DrawerItem(stringResource(R.string.drawer_commitments), OrbitIcons.Layers, selected == DrawerDestination.Commitments) { onSelect(DrawerDestination.Commitments) }
        DrawerItem(stringResource(R.string.drawer_decisions), OrbitIcons.Split, selected == DrawerDestination.Decisions) { onSelect(DrawerDestination.Decisions) }

        HorizontalDivider(
            thickness = OrbitTheme.sizes.hairline, color = c.lineHairline,
            modifier = Modifier.padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.md),
        )
        DrawerItem(stringResource(R.string.drawer_settings), OrbitIcons.Sliders, selected == DrawerDestination.Settings) { onSelect(DrawerDestination.Settings) }

        Spacer(Modifier.height(OrbitTheme.spacing.xxl))
        Text(
            stringResource(R.string.tagline),
            style = OrbitTheme.type.caption, color = c.textMuted,
            modifier = Modifier.padding(horizontal = OrbitTheme.spacing.sm),
        )
    }
}

@Composable
private fun DrawerItem(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val bg by animateColorAsState(if (active) c.accentPowderWash else Color.Transparent, tween(OrbitMotion.MEDIUM), label = "drawerItem")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = OrbitTheme.sizes.touchTarget + OrbitTheme.spacing.xxs)
            .clip(OrbitTheme.shapes.md)
            .background(bg)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = OrbitTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(icon, null, tint = if (active) c.textPowder else c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconMd))
        Spacer(Modifier.width(OrbitTheme.spacing.md))
        Text(label, style = OrbitTheme.type.bodyStrong.copy(fontSize = OrbitTheme.type.bodyEmphasis.fontSize), color = if (active) c.textPowder else c.textPrimary)
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun DrawerPreview() = OrbitTheme {
    OrbitDrawerContent(DrawerDestination.Today, "Singh", "Lv7 · 1,240 XP", {})
}
