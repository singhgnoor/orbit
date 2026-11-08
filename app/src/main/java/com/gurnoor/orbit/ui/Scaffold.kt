package com.gurnoor.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import com.gurnoor.orbit.ui.components.LocalOpenDrawer
import com.gurnoor.orbit.ui.components.MenuButton
import com.gurnoor.orbit.ui.theme.OrbitTheme

/**
 * A paper screen: scrolling content with 24dp side padding and 18dp section gaps, drawn under
 * the status bar (edge-to-edge) with a soft paper fade so content never collides with the clock.
 * [bottom] is a sticky area (CTA) that sits above the keyboard and gesture bar.
 */
@Composable
fun OrbitScreen(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    overlay: (@Composable () -> Unit)? = null,
    /** Show the side-menu button above the title (hidden on moments like the reveal). */
    showMenu: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val spacing = OrbitTheme.spacing
    val openDrawer = LocalOpenDrawer.current
    Box(modifier.fillMaxSize().background(OrbitTheme.colors.bgBase)) {
        Column(Modifier.fillMaxSize().then(if (bottom != null) Modifier.imePadding() else Modifier)) {
            LazyColumn(
                state = state,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = spacing.screen, end = spacing.screen, bottom = spacing.xl),
                verticalArrangement = Arrangement.spacedBy(spacing.section),
            ) {
                item(key = "status-space") {
                    Column {
                        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars).padding(bottom = spacing.xs))
                        // Same spot on every screen, so the way around the app is always one tap away.
                        if (showMenu && openDrawer != null) MenuButton(openDrawer)
                    }
                }
                content()
            }
            if (bottom != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(OrbitTheme.colors.bgBase)
                        .navigationBarsPadding()
                        .padding(start = spacing.screen, end = spacing.screen, top = spacing.sm, bottom = spacing.xs),
                    content = bottom,
                )
            }
        }
        // Paper fade under the status bar.
        Box(
            Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                .background(Brush.verticalGradient(listOf(OrbitTheme.colors.bgBase, OrbitTheme.colors.bgBase.copy(alpha = 0.85f)))),
        )
        overlay?.invoke()
    }
}

/** Small vertical gap inside a section (between header and content). */
@Composable
fun Gap() = Spacer(Modifier.height(OrbitTheme.spacing.sm))
