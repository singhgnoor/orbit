package com.gurnoor.orbit.ui.screens.reveal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DropEventEntity
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.sin

data class RevealUi(val drop: DropEventEntity? = null, val treatName: String? = null)

class RevealViewModel(private val c: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(RevealUi())
    val ui: StateFlow<RevealUi> = state

    init {
        viewModelScope.launch {
            val today = c.clock.today()
            // Rolls today's drop if a completion happened without one (e.g. seeded data); no-op otherwise.
            c.drops.onCompletion(today)
            // Opening applies the reward exactly once; reopening just shows it.
            val drop = c.drops.open(today)
            state.value = RevealUi(drop, c.drops.treatName(drop?.treatId))
            OrbitWidgetUpdater.update(c.appContext)
        }
    }
}

@Composable
fun RevealScreen(ui: RevealUi, onBack: () -> Unit) {
    val drop = ui.drop
    OrbitScreen(
        showMenu = false,
        bottom = {
            OrbitButton(stringResource(R.string.reveal_back), onBack, Modifier.fillMaxWidth())
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(
                stringResource(R.string.reveal_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = OrbitTheme.spacing.xs),
            )
        },
    ) {
        item(key = "kicker") {
            Kicker(stringResource(R.string.reveal_kicker), modifier = Modifier.fillMaxWidth().padding(top = OrbitTheme.spacing.xl))
        }
        item(key = "hero") { RevealHero(drop) }
        item(key = "headline") {
            Text(
                stringResource(R.string.reveal_headline), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = OrbitTheme.spacing.xs),
            )
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            Text(
                when (drop?.kind) {
                    DropKind.XP -> stringResource(R.string.reveal_xp, drop.xp)
                    DropKind.TREAT_DISCOUNT -> stringResource(R.string.reveal_treat, ui.treatName ?: "A treat")
                    DropKind.PAST_NOTE -> stringResource(R.string.reveal_note)
                    DropKind.MOMENT -> stringResource(R.string.reveal_moment)
                    null -> ""
                },
                style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
        if (drop?.kind == DropKind.PAST_NOTE && drop.noteText != null) {
            item(key = "note") {
                OrbitCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(OrbitTheme.spacing.lg)) {
                    Text("“${drop.noteText}”", style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    Text(
                        stringResource(R.string.reveal_written, Format.dayName(drop.noteDate ?: LocalDate.now())),
                        style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

/** Powder card, dashed orbit, white core with the reward, and the orange moon gliding a quarter turn. */
@Composable
private fun RevealHero(drop: DropEventEntity?) {
    val c = OrbitTheme.colors
    val s = OrbitTheme.sizes
    // The moon is the one thing allowed a little bounce.
    val angle = remember { Animatable(-140f) }
    LaunchedEffect(drop?.date) {
        if (drop != null) angle.animateTo(-50f, tween(OrbitMotion.REVEAL, easing = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f)))
    }
    val coreText = when (drop?.kind) {
        DropKind.XP -> "+${drop.xp}"
        DropKind.TREAT_DISCOUNT -> "−25%"
        DropKind.PAST_NOTE -> "“ ”"
        DropKind.MOMENT -> "·"
        null -> ""
    }
    Box(
        Modifier.fillMaxWidth().height(s.revealHero).clip(OrbitTheme.shapes.xl).background(c.accentPowder)
            .semantics { contentDescription = coreText },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(s.revealOrbit)) {
            val r = size.minDimension / 2f
            drawCircle(
                color = c.textOnPowder, radius = r,
                style = Stroke(width = s.selectedBorder.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))),
            )
            val rad = Math.toRadians(angle.value.toDouble())
            drawCircle(c.accentRacing, s.revealMoon.toPx() / 2f, Offset(center.x + r * cos(rad).toFloat(), center.y + r * sin(rad).toFloat()))
        }
        Box(Modifier.size(s.revealCore).clip(CircleShape).background(c.bgCard), contentAlignment = Alignment.Center) {
            Text(coreText, style = OrbitTheme.type.monoNum, color = c.textPrimary)
        }
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun RevealPreview() = OrbitTheme {
    RevealScreen(
        RevealUi(DropEventEntity(LocalDate.of(2026, 11, 8), DropKind.PAST_NOTE, noteText = "You said this week would be heavy. You're doing it anyway — gently.", noteDate = LocalDate.of(2026, 11, 1))),
        onBack = {},
    )
}
