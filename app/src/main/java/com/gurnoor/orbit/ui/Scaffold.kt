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
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.motion
import com.gurnoor.orbit.ui.theme.OrbitMotion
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

/**
 * The rows of one section, each its own lazy item, so only the ones on screen are built (a single
 * item holding a Column of 300 notes froze the screen for half a second). Rows sit a "stack" gap
 * apart inside the section gap of [OrbitScreen]; when one leaves, the others glide into place.
 * [prefix] keeps keys apart from other sections in the same list.
 */
fun <T> LazyListScope.rows(
    list: List<T>,
    prefix: String,
    key: (T) -> Any,
    /** False while a row is opening or closing: its neighbours then follow its edge instead of chasing it. */
    glide: Boolean = true,
    row: @Composable LazyItemScope.(T) -> Unit,
) {
    val last = list.lastOrNull()?.let(key)
    items(list, key = { "$prefix-${key(it)}" }, contentType = { prefix }) { item ->
        val on = LocalAnimationsOn.current
        val gap = if (key(item) == last) null else OrbitTheme.spacing.section - OrbitTheme.spacing.stack
        Box(
            Modifier
                .animateItem(
                    fadeInSpec = motion(on, OrbitMotion.SHORT),
                    placementSpec = if (glide) motion(on, OrbitMotion.MEDIUM) else null,
                    fadeOutSpec = motion(on, OrbitMotion.SHORT / 2),
                )
                .then(if (gap != null) Modifier.pullUpNext(gap) else Modifier),
        ) { row(item) }
    }
}

/** Reports a height [by] shorter than drawn, so the next item sits that much closer. */
private fun Modifier.pullUpNext(by: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    layout(p.width, (p.height - by.roundToPx()).coerceAtLeast(0)) { p.place(0, 0) }
}
