package com.gurnoor.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.HabitTile
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.MonoChip
import com.gurnoor.orbit.ui.components.NavItem
import com.gurnoor.orbit.ui.components.NavTab
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitNavBar
import com.gurnoor.orbit.ui.components.OrbitRing
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** Every component in one scroll — mirrors Figma "Components" (2:19). Debug/preview only. */
@Composable
fun ComponentGallery(modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(NavTab.Today) }
    var done by remember { mutableStateOf(false) }
    var chip by remember { mutableStateOf(1) }
    Column(modifier.fillMaxSize().background(OrbitTheme.colors.bgBase)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()
                .padding(horizontal = OrbitTheme.spacing.screen, vertical = OrbitTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.section),
        ) {
            Text("Components", style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary)
            SectionHeader("Section", action = "See all")
            TaskRow("Task title", "Due today · Notion", done, onToggle = { done = !done }, tag = "P1")
            HabitTile("Habit", "Daily", listOf(true, true, true, true, true, false, false), "12 this month", {}, {})
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                listOf("Light", "Steady", "Full").forEachIndexed { i, t ->
                    OrbitChip(t, chip == i, { chip = i }, Modifier.weight(1f), large = true)
                }
            }
            OrbitButton("Lock in tomorrow", {}, Modifier.fillMaxWidth()) {
                MonoChip("+50 XP", background = OrbitTheme.colors.bgCard, color = OrbitTheme.colors.textPrimary)
                Icon(OrbitIcons.ArrowRight, null, tint = OrbitTheme.colors.textOnRacing)
            }
            OrbitButton("Lock in tomorrow", {}, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
            OrbitButton("Lock in tomorrow", {}, Modifier.fillMaxWidth(), style = ButtonStyle.Calm)
            HeroCard(Modifier.fillMaxWidth()) {
                Row {
                    OrbitRing(1, 3, "done")
                    Spacer(Modifier.padding(OrbitTheme.spacing.sm))
                    Column {
                        Text("Day 23 in orbit", style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textOnPowder)
                        Text("Last night you planned today at 21:12", style = OrbitTheme.type.caption, color = OrbitTheme.colors.textOnPowder)
                    }
                }
            }
            Spacer(Modifier.height(OrbitTheme.spacing.xl))
        }
        OrbitNavBar(
            listOf(
                NavItem(NavTab.Today, "Today", OrbitIcons.Home),
                NavItem(NavTab.Plan, "Plan", OrbitIcons.CalendarCheck),
                NavItem(NavTab.Habits, "Habits", OrbitIcons.Flame),
                NavItem(NavTab.Dump, "Dump", OrbitIcons.Pen),
            ),
            selected = tab,
            onSelect = { tab = it },
        )
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun GalleryPreview() = OrbitTheme { ComponentGallery() }
