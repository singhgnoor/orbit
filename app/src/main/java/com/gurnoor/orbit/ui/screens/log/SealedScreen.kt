package com.gurnoor.orbit.ui.screens.log

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.SkyRules
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.LogMotion
import com.gurnoor.orbit.ui.components.MonthSky
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.moodColor
import com.gurnoor.orbit.ui.components.moodLabel
import com.gurnoor.orbit.ui.components.starLandsHere
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay

/**
 * L3 · Day sealed (`35:603`), and the plain Month view ([monthOnly]) that reuses its grid.
 * No confetti, no particles, no badge: the star lands, pops once, and the orange ring fades in.
 */
@Composable
fun SealedScreen(
    ui: LogUi,
    monthOnly: Boolean,
    celebrate: Boolean,
    quietUntil: String,
    xpToday: Int,
    level: Int,
    onGoodnight: () -> Unit,
    onBack: () -> Unit,
) {
    val c = OrbitTheme.colors
    val on = LocalAnimationsOn.current
    // Everything except the star fades in 150ms after it lands.
    var contentIn by remember { mutableStateOf(!(celebrate && on)) }
    LaunchedEffect(celebrate) {
        if (celebrate && on) { delay((LogMotion.SEAL_FLIGHT + 150).toLong()); contentIn = true }
    }
    val alpha by animateFloatAsState(if (contentIn) 1f else 0f, androidx.compose.animation.core.tween(LogMotion.FADE), label = "sealedIn")
    val day = Format.weekday(ui.today)
    val doneNames = ui.anchors.filter { it.day.done }.map { it.habit.name }
    val stars = ui.loggedThisMonth
    val constellations = SkyRules.constellations(stars)

    Column(
        Modifier.fillMaxSize().background(c.bgBase).navigationBarsPadding().padding(horizontal = OrbitTheme.spacing.screen),
    ) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.section),
        ) {
            Spacer(Modifier.height(OrbitTheme.spacing.xxl))
            Column(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }, horizontalAlignment = Alignment.CenterHorizontally) {
                Kicker(if (monthOnly) stringResource(R.string.month_kicker) else stringResource(R.string.sealed_kicker, day))
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                Text(
                    if (monthOnly) Format.monthName(ui.today) else stringResource(R.string.sealed_title),
                    style = OrbitTheme.type.titleLg, color = c.textPrimary, modifier = Modifier.semantics { heading() },
                )
                if (!monthOnly) {
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    Text(stringResource(R.string.sealed_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary, textAlign = TextAlign.Center)
                }
            }
            if (!monthOnly) {
                HeroCard(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(OrbitTheme.sizes.sealedStar).clip(CircleShape).background(c.bgCard), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(OrbitTheme.sizes.sealedStarCore).clip(CircleShape).background(moodColor(ui.mood?.mood)).testTag("sealed-star"))
                        }
                        Spacer(Modifier.width(OrbitTheme.spacing.lg))
                        Column(Modifier.weight(1f)) {
                            val m = ui.mood?.mood
                            Text(
                                if (m != null) stringResource(R.string.sealed_hero, stringResource(moodLabel(m)), ui.doneCount, ui.anchors.size)
                                else stringResource(R.string.sealed_hero_no_mood, ui.doneCount, ui.anchors.size),
                                style = OrbitTheme.type.titleSm, color = c.textOnPowder,
                            )
                            if (doneNames.isNotEmpty()) {
                                Text(doneNames.joinToString(" · "), style = OrbitTheme.type.caption, color = c.textOnPowder)
                            }
                            val reasons = ui.mood?.reasons.orEmpty().map { it.lowercase() }
                            if (reasons.isNotEmpty()) {
                                val joined = if (reasons.size == 1) reasons[0]
                                else stringResource(R.string.log_and, reasons.dropLast(1).joinToString(", "), reasons.last())
                                Text(stringResource(R.string.sealed_shaped, joined), style = OrbitTheme.type.caption, color = c.textOnPowder)
                            }
                        }
                    }
                }
            }
            // The card fades in with the rest; the flying star renders above it until it lands.
            OrbitCard(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }, padding = androidx.compose.foundation.layout.PaddingValues(OrbitTheme.spacing.lg)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Format.monthName(ui.today), style = OrbitTheme.type.titleSm, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            constellations == 1 -> stringResource(R.string.sealed_constellations, stars, constellations)
                            constellations > 1 -> stringResource(R.string.sealed_constellations_many, stars, constellations)
                            stars == 1 -> stringResource(R.string.sealed_star_one)
                            else -> stringResource(R.string.sealed_stars, stars)
                        },
                        style = OrbitTheme.type.caption, color = c.textSecondary,
                    )
                }
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                MonthSky(
                    month = ui.today,
                    days = ui.month,
                    today = ui.today,
                    highlightToday = ui.sealed,
                    celebrate = celebrate,
                    todayModifier = Modifier.starLandsHere(),
                )
            }
            if (!monthOnly && stars > 0) {
                Text(
                    stringResource(R.string.sealed_next_constellation, SkyRules.toNext(stars)) + "  " +
                        stringResource(R.string.sealed_xp_today, Format.number(xpToday), level),
                    style = OrbitTheme.type.caption, color = c.textMuted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha },
                )
            }
        }
        Column(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }.padding(bottom = OrbitTheme.spacing.md)) {
            if (!monthOnly) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(OrbitIcons.Moon, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
                    Spacer(Modifier.width(OrbitTheme.spacing.xs))
                    Text(stringResource(R.string.sealed_quiet, quietUntil), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                OrbitButton(stringResource(R.string.sealed_goodnight), onClick = onGoodnight, style = ButtonStyle.Soft, modifier = Modifier.fillMaxWidth())
            } else {
                CalmLink(stringResource(R.string.month_back), onBack, Modifier.fillMaxWidth())
            }
        }
    }
}
