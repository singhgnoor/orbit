package com.gurnoor.orbit.ui.screens.winddown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.Feeling
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.domain.PlanSizing
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WindDownUi(
    val slots: List<String?>,
    val feeling: Feeling?,
    val reflection: String,
    val quietUntil: String,
    val loaded: Boolean,
    val sealed: Boolean = false,
)

class WindDownViewModel(private val c: AppContainer) : ViewModel() {
    private val today = c.clock.today()
    private val tomorrow = c.clock.tomorrow()

    val ui: StateFlow<WindDownUi> = combine(
        c.tasks.plannedFor(tomorrow), c.plans.plan(tomorrow), c.plans.plan(today), c.settings.settings, c.log.mood(today),
    ) { tasks, tPlan, todayPlan, s, mood ->
        val total = PlanSizing.sizeFor(tPlan?.energy ?: Energy.STEADY).total.coerceAtLeast(tasks.count { it.slot != null })
        val bySlot = tasks.filter { it.slot != null }.associateBy { it.slot!! }
        WindDownUi(
            slots = (1..total.coerceAtMost(3)).map { bySlot[it]?.title },
            // The mood entry is the source of truth now (L1 and 09 share it).
            feeling = mood?.mood?.let(Mood::toFeeling) ?: todayPlan?.feeling,
            reflection = mood?.note ?: todayPlan?.reflection.orEmpty(),
            quietUntil = Format.minutes(s.quietEndMinutes),
            loaded = true,
            sealed = mood?.sealedAt != null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WindDownUi(emptyList(), null, "", "07:30", false))

    fun save(feeling: Feeling?, text: String) {
        c.scope.launch { c.plans.saveReflection(today, feeling, text) }
    }
}

@Composable
fun WindDownScreen(
    ui: WindDownUi,
    onSave: (Feeling?, String) -> Unit,
    onDone: () -> Unit,
    onChange: () -> Unit,
    onCloseDay: () -> Unit = {},
) {
    var feeling by rememberSaveable(ui.loaded) { mutableStateOf(ui.feeling) }
    var text by rememberSaveable(ui.loaded) { mutableStateOf(ui.reflection) }
    LaunchedEffect(ui.loaded) { if (ui.loaded) { feeling = ui.feeling; text = ui.reflection } }

    OrbitScreen(
        bottom = {
            OrbitButton(stringResource(R.string.wind_done), onClick = { onSave(feeling, text); onDone() }, modifier = Modifier.fillMaxWidth())
            CalmLink(stringResource(R.string.wind_change), onClick = { onSave(feeling, text); onChange() }, modifier = Modifier.fillMaxWidth())
        },
    ) {
        item(key = "title") {
            ScreenTitle(stringResource(R.string.wind_kicker), stringResource(R.string.wind_title), Modifier.padding(top = OrbitTheme.spacing.xs))
        }
        item(key = "hero") {
            HeroCard(Modifier.fillMaxWidth()) {
                Kicker(stringResource(R.string.wind_tomorrows_three), color = OrbitTheme.colors.textOnPowder)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                ui.slots.forEachIndexed { i, title ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = OrbitTheme.spacing.xxs + OrbitTheme.spacing.xxs / 2)) {
                        Text("${i + 1}", style = OrbitTheme.type.slotNumber, color = OrbitTheme.colors.textOnPowder, modifier = Modifier.width(OrbitTheme.spacing.xl + OrbitTheme.spacing.xxs))
                        Spacer(Modifier.width(OrbitTheme.spacing.xs))
                        Text(
                            title ?: stringResource(R.string.wind_left_open),
                            style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textOnPowder,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        item(key = "reflect") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.feel_question), style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                    listOf(Feeling.HEAVY to R.string.feel_heavy, Feeling.OKAY to R.string.feel_okay, Feeling.GOOD to R.string.feel_good).forEach { (f, label) ->
                        OrbitChip(stringResource(label), feeling == f, onClick = {
                            feeling = if (feeling == f) null else f
                            onSave(feeling, text)
                        })
                    }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                OrbitTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = stringResource(R.string.feel_hint),
                    onDone = { onSave(feeling, text) },
                    focusBorder = true,
                )
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                Text(stringResource(R.string.feel_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
            }
        }
        item(key = "quiet") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = OrbitTheme.spacing.xxs)) {
                Icon(OrbitIcons.Moon, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
                Spacer(Modifier.width(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.wind_quiet_until, ui.quietUntil), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
        }
        if (!ui.sealed) {
            item(key = "close-day") {
                TextAction(stringResource(R.string.wind_close_day), onClick = { onSave(feeling, text); onCloseDay() })
            }
        }
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun WindDownPreview() = OrbitTheme {
    WindDownScreen(
        WindDownUi(listOf("Submit Rime.ai deck draft", "Fix SA portal login bug", null), Feeling.OKAY, "", "07:30", true),
        { _, _ -> }, {}, {},
    )
}
