package com.gurnoor.orbit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme

enum class NavTab { Today, Plan, Habits, Dump }

data class NavItem(val tab: NavTab, val label: String, val icon: ImageVector)

/** Four tabs on white. Active tab: powder-wash pill behind the icon, primary label. */
@Composable
fun OrbitNavBar(items: List<NavItem>, selected: NavTab?, onSelect: (NavTab) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(OrbitTheme.colors.bgCard)) {
        Row(Modifier.fillMaxWidth().height(OrbitTheme.sizes.navBarHeight), horizontalArrangement = Arrangement.SpaceEvenly) {
            items.forEach { item ->
                NavButton(item, item.tab == selected, onClick = { onSelect(item.tab) }, modifier = Modifier.weight(1f))
            }
        }
        // White continues under the gesture/nav bar (edge-to-edge).
        Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
    }
}

@Composable
private fun NavButton(item: NavItem, active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = OrbitTheme.colors
    val pill by animateColorAsState(if (active) c.accentPowderWash else Color.Transparent, tween(OrbitMotion.MEDIUM), label = "navPill")
    val tint by animateColorAsState(if (active) c.textPowder else c.textMuted, tween(OrbitMotion.MEDIUM), label = "navTint")
    Column(
        modifier
            .fillMaxHeight()
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = active },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.width(OrbitTheme.sizes.navPillWidth).height(OrbitTheme.sizes.navPillHeight)
                .clip(OrbitTheme.shapes.pill).background(pill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(OrbitTheme.sizes.iconMd))
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(
            item.label,
            style = OrbitTheme.type.label,
            color = if (active) c.textPrimary else c.textMuted,
        )
    }
}
