package com.gurnoor.orbit.ui.decisions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DecisionEntity
import com.gurnoor.orbit.domain.Calibration
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.commitments.shortDate
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class DecisionsUi(
    val loaded: Boolean = false,
    /** Next to look back at first. */
    val waiting: List<DecisionEntity> = emptyList(),
    /** Most recent first. */
    val reviewed: List<DecisionEntity> = emptyList(),
    val calibration: Calibration.Result = Calibration.Result.NotYet(Calibration.NEEDED),
)

class DecisionsViewModel(private val c: AppContainer) : ViewModel() {
    val today: LocalDate get() = c.clock.today()
    val ui: StateFlow<DecisionsUi> = c.decisions.all.map { all ->
        val (done, waiting) = all.partition { it.reviewedAt != null }
        DecisionsUi(
            true, waiting.sortedWith(compareBy({ it.reviewOn }, { it.createdAt })), done.sortedByDescending { it.reviewedAt },
            Calibration.of(done.mapNotNull { d -> d.outcome?.let { Calibration.Item(d.confidence, it) } }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecisionsUi())
}

@Composable
fun DecisionsScreen(vm: DecisionsViewModel, onNew: () -> Unit, onOpen: (Long) -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val today = vm.today
    OrbitScreen(bottom = { OrbitButton(stringResource(R.string.decision_add), onNew, Modifier.fillMaxWidth()) }) {
        item(key = "title") { ScreenTitle(stringResource(R.string.decisions_kicker), stringResource(R.string.decisions_title), Modifier.padding(top = sp.xs)) }
        if (!ui.loaded) return@OrbitScreen
        val empty = ui.waiting.isEmpty() && ui.reviewed.isEmpty()
        item(key = "hero") {
            HeroCard(Modifier.fillMaxWidth()) {
                when (val r = ui.calibration) {
                    is Calibration.Result.NotYet -> Text(pluralStringResource(R.plurals.calibration_more, r.remaining, r.remaining), style = OrbitTheme.type.titleSm, color = c.textOnPowder)
                    is Calibration.Result.Ready -> Column(verticalArrangement = Arrangement.spacedBy(sp.sm)) {
                        r.bands.forEach { b -> Text(calibrationLine(b), style = OrbitTheme.type.bodyLg, color = c.textOnPowder) }
                    }
                }
            }
        }
        if (empty || ui.calibration is Calibration.Result.Ready) {
            item(key = "about") { Text(stringResource(R.string.calibration_about), style = OrbitTheme.type.bodyMd, color = c.textSecondary) }
        }
        if (ui.waiting.isNotEmpty()) {
            item(key = "waiting-header") { SectionHeader(stringResource(R.string.decisions_waiting)) }
            item(key = "waiting") {
                Column(verticalArrangement = Arrangement.spacedBy(sp.stack)) {
                    ui.waiting.forEach { d ->
                        // Never late: once the day is here it's simply ready.
                        val line = if (d.reviewOn.isAfter(today)) stringResource(R.string.decision_review_on, shortDate(d.reviewOn, today)) else stringResource(R.string.decision_review_ready)
                        DecisionRow(d.question, "${d.choice} · $line", null) { onOpen(d.id) }
                    }
                }
            }
        }
        if (ui.reviewed.isNotEmpty()) {
            item(key = "reviewed-header") { SectionHeader(stringResource(R.string.decisions_reviewed)) }
            item(key = "reviewed") {
                Column(verticalArrangement = Arrangement.spacedBy(sp.stack)) {
                    ui.reviewed.forEach { d -> DecisionRow(d.question, d.choice, d.outcome?.let { stringResource(it.label) }) { onOpen(d.id) } }
                }
            }
        }
    }
}

@Composable
private fun calibrationLine(b: Calibration.Band): String {
    // The two rows that would read oddly as "about 0 times" and "about 10 times".
    val times = when (b.inTen) {
        0 -> stringResource(R.string.calibration_none)
        10 -> stringResource(R.string.calibration_all)
        else -> pluralStringResource(R.plurals.calibration_times, b.inTen, b.inTen)
    }
    return stringResource(R.string.calibration_line, b.felt, times, pluralStringResource(R.plurals.calibration_count, b.count, b.count))
}

@Composable
private fun DecisionRow(question: String, line: String, outcome: String?, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Row(
        Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.taskRowHeight).clip(OrbitTheme.shapes.xl).background(c.bgCard)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = sp.md, vertical = sp.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(question, style = OrbitTheme.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = OrbitTheme.type.caption, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(sp.sm))
        // Every outcome looks the same: none is a better answer.
        if (outcome != null) OutcomeTag(outcome) else Icon(OrbitIcons.ChevronRight, null, tint = c.textMuted, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
    }
}

@Composable
fun OutcomeTag(label: String) {
    Text(
        label, style = OrbitTheme.type.label, color = OrbitTheme.colors.textSecondary,
        modifier = Modifier.clip(OrbitTheme.shapes.pill).background(OrbitTheme.colors.bgCardRaised).padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xxs),
    )
}
