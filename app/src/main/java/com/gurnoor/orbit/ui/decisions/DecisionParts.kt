package com.gurnoor.orbit.ui.decisions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.DecisionEntity
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.domain.HowSure
import com.gurnoor.orbit.domain.ReviewIn
import com.gurnoor.orbit.ui.calendar.DateSheet
import com.gurnoor.orbit.ui.commitments.shortDate
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import kotlin.math.roundToInt

val DecisionOutcome.label: Int
    get() = when (this) {
        DecisionOutcome.AS_EXPECTED -> R.string.outcome_as_expected
        DecisionOutcome.PARTLY -> R.string.outcome_partly
        DecisionOutcome.DIFFERENTLY -> R.string.outcome_differently
    }

/** "a coin flip" at 50, "very sure" at 95, the number in between. */
@Composable
fun sureText(confidence: Int): String = when {
    confidence <= HowSure.MIN -> stringResource(R.string.sure_coin_flip)
    confidence >= HowSure.MAX -> stringResource(R.string.sure_very)
    else -> stringResource(R.string.sure_about, confidence)
}

@Composable
fun HowSureSlider(value: Int, onChange: (Int) -> Unit) {
    val c = OrbitTheme.colors
    val label = stringResource(R.string.decision_sure)
    val state = sureText(value)
    Column {
        Text(state, style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Slider(
            value = value.toFloat(), onValueChange = { onChange(HowSure.snap(it.roundToInt())) },
            valueRange = HowSure.MIN.toFloat()..HowSure.MAX.toFloat(), steps = (HowSure.MAX - HowSure.MIN) / HowSure.STEP - 1,
            colors = SliderDefaults.colors(
                thumbColor = c.textPowder, activeTrackColor = c.accentPowder, inactiveTrackColor = c.bgCardRaised,
                activeTickColor = c.accentPowder, inactiveTickColor = c.lineHairline,
            ),
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                // One node for a screen reader: the question, the answer in words, and swipes in fives.
                contentDescription = label
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), HowSure.MIN.toFloat()..HowSure.MAX.toFloat(), (HowSure.MAX - HowSure.MIN) / HowSure.STEP - 1)
                setProgress { onChange(HowSure.snap(it.roundToInt())); true }
            },
        )
        Row {
            Text(stringResource(R.string.sure_low_end), style = OrbitTheme.type.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.sure_high_end), style = OrbitTheme.type.caption, color = c.textSecondary)
        }
    }
}

/** 2 weeks · 1 month · 3 months, counted from [from], or a date. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewOnChips(from: LocalDate, today: LocalDate, value: LocalDate, onChange: (LocalDate) -> Unit) {
    val sp = OrbitTheme.spacing
    var picking by remember { mutableStateOf(false) }
    val preset = ReviewIn.entries.firstOrNull { it.from(from) == value }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
        ReviewIn.entries.forEach { r ->
            val label = when (r) { ReviewIn.TWO_WEEKS -> R.string.review_two_weeks; ReviewIn.ONE_MONTH -> R.string.review_one_month; ReviewIn.THREE_MONTHS -> R.string.review_three_months }
            OrbitChip(stringResource(label), preset == r, { onChange(r.from(from)) })
        }
        OrbitChip(if (preset == null) shortDate(value, today) else stringResource(R.string.week_pick_date), preset == null, { picking = true })
    }
    if (picking) DateSheet(stringResource(R.string.decision_review_when), value, onDismiss = { picking = false }, onPick = { d ->
        // Looking back needs at least a night in between.
        onChange(if (d.isAfter(today)) d else today.plusDays(1)); picking = false
    })
}

/** The original words, exactly as they were written. Empty fields are left out. */
@Composable
fun OriginalWords(d: DecisionEntity, showOptions: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
        Word(R.string.word_choice, d.choice)
        if (showOptions) d.options?.let { Word(R.string.word_options, it) }
        d.why?.let { Word(R.string.word_why, it) }
        d.expectation?.let { Word(R.string.word_expected, it) }
        Word(R.string.word_sure, sureText(d.confidence))
    }
}

@Composable
private fun Word(label: Int, text: String) {
    Column {
        Text(stringResource(label), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        Text(text, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary)
    }
}

/** "How did it go?" Pick one, add a line if there is one, save. No answer is better than another. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HowDidItGo(
    outcome: DecisionOutcome?, learned: String, onOutcome: (DecisionOutcome?) -> Unit, onLearned: (String) -> Unit, onSave: () -> Unit,
    saveStyle: ButtonStyle, onNotTonight: (() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Text(stringResource(R.string.review_how), style = OrbitTheme.type.titleSm, color = c.textPrimary)
    Spacer(Modifier.height(sp.sm))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
        DecisionOutcome.entries.forEach { o -> OrbitChip(stringResource(o.label), outcome == o, { onOutcome(if (outcome == o) null else o) }) }
        if (onNotTonight != null && outcome == null) OrbitChip(stringResource(R.string.review_not_tonight), false, onNotTonight)
    }
    AnimatedVisibility(outcome != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Column {
            Spacer(Modifier.height(sp.sm))
            OrbitTextField(learned, onLearned, stringResource(R.string.review_learned_hint), focusBorder = true, singleLine = false)
            Spacer(Modifier.height(sp.sm))
            OrbitButton(stringResource(R.string.action_save), onSave, Modifier.fillMaxWidth(), style = saveStyle)
        }
    }
}
