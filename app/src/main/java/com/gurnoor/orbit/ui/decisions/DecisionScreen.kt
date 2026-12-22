package com.gurnoor.orbit.ui.decisions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DecisionEntity
import com.gurnoor.orbit.data.DecisionNoteEntity
import com.gurnoor.orbit.domain.DecisionLock
import com.gurnoor.orbit.domain.DecisionOutcome
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.commitments.CloseButton
import com.gurnoor.orbit.ui.commitments.shortDate
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.shape.hhmm
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

data class DecisionUi(val decision: DecisionEntity, val notes: List<DecisionNoteEntity>, val editable: Boolean)

class DecisionViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    val today: LocalDate = c.clock.today()
    val ui: StateFlow<DecisionUi?> = combine(c.decisions.decision(id), c.decisions.notes(id)) { d, n -> d?.let { DecisionUi(it, n, c.decisions.editable(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun day(i: Instant): LocalDate = c.clock.toLocal(i).toLocalDate()
    fun time(i: Instant): String = c.clock.toLocal(i).let { hhmm(it.hour * 60 + it.minute) }
    fun addThought(text: String) = c.scope.launch { c.decisions.addThought(id, text) }
    fun review(o: DecisionOutcome, learned: String) = c.scope.launch { c.decisions.review(id, o, learned) }
}

/** One decision: the original words, how it went, and the thoughts added since. */
@Composable
fun DecisionScreen(vm: DecisionViewModel, onClose: () -> Unit, onEdit: () -> Unit) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val focus = LocalFocusManager.current
    var outcome by rememberSaveable { mutableStateOf<DecisionOutcome?>(null) }
    var early by rememberSaveable { mutableStateOf(false) }
    var learned by rememberSaveable { mutableStateOf("") }
    var thought by rememberSaveable { mutableStateOf("") }
    val add = { if (thought.isNotBlank()) { vm.addThought(thought); thought = "" }; focus.clearFocus() }

    OrbitScreen(showMenu = false) {
        item(key = "close") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Kicker(stringResource(R.string.decision_kicker), Modifier.weight(1f))
                CloseButton(onClose)
            }
        }
        val u = state ?: return@OrbitScreen
        val d = u.decision
        item(key = "question") { Text(d.question, style = OrbitTheme.type.titleLg, color = c.textPrimary, modifier = Modifier.semantics { heading() }) }
        item(key = "words") {
            OrbitCard(Modifier.fillMaxWidth()) {
                OriginalWords(d)
                Spacer(Modifier.height(sp.md))
                Row(verticalAlignment = Alignment.CenterVertically) { Text(
                    if (u.editable) DecisionLock.locksAt(d.createdAt).let { at ->
                        stringResource(if (vm.day(at) == vm.day(Instant.now())) R.string.decision_open_today else R.string.decision_open_tomorrow, vm.time(at))
                    } else stringResource(R.string.decision_written, shortDate(vm.day(d.createdAt), vm.today)),
                    style = OrbitTheme.type.caption, color = c.textSecondary, modifier = Modifier.weight(1f),
                )
                if (u.editable) TextAction(stringResource(R.string.action_edit), onEdit) }
            }
        }
        item(key = "review") {
            OrbitCard(Modifier.fillMaxWidth()) {
                val o = d.outcome
                if (o != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.review_went), style = OrbitTheme.type.titleSm, color = c.textPrimary, modifier = Modifier.weight(1f))
                        OutcomeTag(stringResource(o.label))
                    }
                    d.reviewedAt?.let { Text(stringResource(R.string.review_looked_back, shortDate(vm.day(it), vm.today)), style = OrbitTheme.type.caption, color = c.textSecondary) }
                } else if (d.reviewOn.isAfter(vm.today) && !early) {
                    // Not asked before its day, but always possible.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.review_early, shortDate(d.reviewOn, vm.today)), style = OrbitTheme.type.bodyMd, color = c.textPrimary, modifier = Modifier.weight(1f))
                        TextAction(stringResource(R.string.review_now), { early = true })
                    }
                } else {
                    HowDidItGo(outcome, learned, { outcome = it }, { learned = it }, { focus.clearFocus(); outcome?.let { vm.review(it, learned) } }, ButtonStyle.Primary)
                }
            }
        }
        item(key = "thoughts") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.thoughts_title), style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Spacer(Modifier.height(sp.sm))
                u.notes.forEach { n ->
                    Column {
                        Text(shortDate(vm.day(n.at), vm.today), style = OrbitTheme.type.caption, color = c.textSecondary)
                        Text(n.text, style = OrbitTheme.type.bodyMd, color = c.textPrimary)
                        Spacer(Modifier.height(sp.sm))
                    }
                }
                OrbitTextField(thought, { thought = it }, stringResource(R.string.thoughts_hint), focusBorder = true, singleLine = false, onDone = add)
                if (thought.isNotBlank()) {
                    Spacer(Modifier.height(sp.sm))
                    OrbitButton(stringResource(R.string.action_add), add, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
                }
            }
        }
    }
}
