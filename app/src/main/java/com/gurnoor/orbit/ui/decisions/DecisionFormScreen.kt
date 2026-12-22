package com.gurnoor.orbit.ui.decisions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DecisionDraft
import com.gurnoor.orbit.domain.HowSure
import com.gurnoor.orbit.domain.ReviewIn
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.commitments.CloseButton
import com.gurnoor.orbit.ui.commitments.hoursText
import com.gurnoor.orbit.ui.commitments.shortDate
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One form for a new decision (blank, from a thought, or from the gate) and for changing one that's still open. */
class DecisionFormViewModel(private val c: AppContainer, private val id: Long, private val dumpId: Long, private val commitmentId: Long) : ViewModel() {
    val today: LocalDate = c.clock.today()
    val editing get() = id > 0
    /** The day "1 month" counts from: when it was made. */
    val madeOn = MutableStateFlow(today)
    private val _start = MutableStateFlow<DecisionDraft?>(null)
    val start: StateFlow<DecisionDraft?> = _start
    /** Null = still open; true = saved; false = the 24 hours ended meanwhile, nothing changed. */
    private val _saved = MutableStateFlow<Boolean?>(null)
    val saved: StateFlow<Boolean?> = _saved
    private var saving = false

    init { viewModelScope.launch { _start.value = load() } }

    private suspend fun load(): DecisionDraft {
        val blank = DecisionDraft(reviewOn = ReviewIn.ONE_MONTH.from(today))
        val ctx = c.appContext
        if (editing) return c.db.decisions().byId(id)?.let { d ->
            madeOn.value = c.clock.dayClock().today(c.clock.toLocal(d.createdAt))
            DecisionDraft(d.question, d.options.orEmpty(), d.choice, d.why.orEmpty(), d.expectation.orEmpty(), d.confidence, d.reviewOn)
        } ?: blank
        if (dumpId > 0) return blank.copy(question = c.db.dump().byId(dumpId)?.text.orEmpty())
        val x = (if (commitmentId > 0) c.db.commitments().byId(commitmentId) else null) ?: return blank
        val length = x.endDate?.let { ctx.getString(R.string.week_until, shortDate(it, today)) } ?: ctx.getString(R.string.week_open_ended)
        return blank.copy(
            question = ctx.getString(R.string.decision_from_gate_question, x.title.trimEnd('?', ' ')), choice = ctx.getString(R.string.gate_yes),
            why = listOfNotNull(
                ctx.getString(R.string.decision_from_gate_why, hoursText(x.hoursPerWeek), length),
                x.gaveWay?.let { ctx.getString(R.string.decision_from_gate_gave, it) },
            ).joinToString(" "),
        )
    }

    fun save(d: DecisionDraft) {
        if (saving || !d.complete) return
        saving = true
        viewModelScope.launch {
            _saved.value = if (editing) c.decisions.edit(id, d) else { c.decisions.create(d, dumpId.takeIf { it > 0 }, commitmentId.takeIf { it > 0 }); true }
        }
    }
}

@Composable
fun DecisionFormScreen(vm: DecisionFormViewModel, onClose: () -> Unit) {
    val start by vm.start.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val madeOn by vm.madeOn.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    var filled by rememberSaveable { mutableStateOf(false) }
    var question by rememberSaveable { mutableStateOf("") }
    var options by rememberSaveable { mutableStateOf("") }
    var choice by rememberSaveable { mutableStateOf("") }
    var why by rememberSaveable { mutableStateOf("") }
    var expect by rememberSaveable { mutableStateOf("") }
    var sure by rememberSaveable { mutableIntStateOf(HowSure.DEFAULT) }
    var reviewDay by rememberSaveable { mutableLongStateOf(ReviewIn.ONE_MONTH.from(vm.today).toEpochDay()) }
    LaunchedEffect(start) {
        val s = start
        if (s != null && !filled) {
            question = s.question; options = s.options; choice = s.choice; why = s.why; expect = s.expectation
            sure = s.confidence; reviewDay = s.reviewOn.toEpochDay(); filled = true
        }
    }
    LaunchedEffect(saved) { if (saved == true) onClose() }
    val draft = DecisionDraft(question, options, choice, why, expect, sure, LocalDate.ofEpochDay(reviewDay))

    OrbitScreen(
        showMenu = false,
        bottom = {
            Column {
                if (saved == false) Text(stringResource(R.string.decision_locked_meanwhile), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                OrbitButton(
                    stringResource(if (vm.editing) R.string.action_save else R.string.decision_save),
                    { focus.clearFocus(); haptics.performHapticFeedback(HapticFeedbackType.Confirm); vm.save(draft) },
                    Modifier.fillMaxWidth(), enabled = draft.complete && saved == null,
                )
            }
        },
    ) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Kicker(stringResource(R.string.decision_kicker))
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(if (vm.editing) R.string.decision_edit_title else R.string.decision_new_title), style = OrbitTheme.type.titleLg, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                }
                CloseButton(onClose)
            }
        }
        item(key = "must") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Field(R.string.decision_question, question, { question = it }, R.string.decision_question_hint)
                Spacer(Modifier.height(sp.md))
                Field(R.string.decision_choice, choice, { choice = it }, R.string.decision_choice_hint)
            }
        }
        item(key = "sure") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.decision_sure), style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Spacer(Modifier.height(sp.xs))
                HowSureSlider(sure) { if (it != sure) { sure = it; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) } }
            }
        }
        item(key = "more") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.decision_optional), style = OrbitTheme.type.caption, color = c.textSecondary)
                Spacer(Modifier.height(sp.sm))
                Field(R.string.decision_why, why, { why = it }, R.string.decision_why_hint)
                Spacer(Modifier.height(sp.md))
                Field(R.string.decision_expect, expect, { expect = it }, R.string.decision_expect_hint)
                Spacer(Modifier.height(sp.md))
                Field(R.string.decision_options, options, { options = it }, R.string.decision_options_hint)
            }
        }
        item(key = "when") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.decision_review_when), style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Spacer(Modifier.height(sp.sm))
                ReviewOnChips(madeOn, vm.today, LocalDate.ofEpochDay(reviewDay)) { reviewDay = it.toEpochDay() }
            }
        }
        item(key = "note") { Text(stringResource(R.string.decision_lock_note), style = OrbitTheme.type.caption, color = c.textSecondary) }
    }
}

@Composable
private fun Field(label: Int, value: String, onChange: (String) -> Unit, hint: Int) {
    Text(stringResource(label), style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    OrbitTextField(value, onChange, stringResource(hint), style = OrbitTheme.type.bodyLg, focusBorder = true, singleLine = false, imeAction = ImeAction.Next)
}
