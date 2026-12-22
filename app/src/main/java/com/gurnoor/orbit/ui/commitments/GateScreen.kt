package com.gurnoor.orbit.ui.commitments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CommitmentEntity
import com.gurnoor.orbit.domain.CommitmentLoad
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.domain.GaveWay
import com.gurnoor.orbit.domain.WeeklyHours
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class GateUi(
    val loaded: Boolean = false,
    val active: List<CommitmentEntity> = emptyList(),
    /** Null = no calendar access: that sentence is left out. */
    val freeHours: Int? = null,
    val prefill: String = "",
)

/** What was answered, once it's saved. */
data class GateEnding(val status: CommitmentStatus, val id: Long, val title: String)

class GateViewModel(private val c: AppContainer, private val dumpId: Long) : ViewModel() {
    val today: LocalDate = c.clock.today()
    private val free = MutableStateFlow<Int?>(null)
    private val prefill = MutableStateFlow<String?>(null)
    /** What was carried when it was answered: the new one must not count twice behind the last sheet. */
    private val carried = MutableStateFlow<List<CommitmentEntity>?>(null)
    val ui: StateFlow<GateUi> = combine(c.commitments.active, free, prefill, carried) { a, f, p, kept -> GateUi(p != null, kept ?: a, f, p.orEmpty()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GateUi())

    private val _ending = MutableStateFlow<GateEnding?>(null)
    val ending: StateFlow<GateEnding?> = _ending
    private var saving = false

    init {
        viewModelScope.launch { prefill.value = if (dumpId > 0) c.db.dump().byId(dumpId)?.text.orEmpty() else "" }
        viewModelScope.launch { free.value = runCatching { c.commitments.freeHours() }.getOrNull() }
    }

    /** One answer, saved once: a double tap can't make two. */
    fun answer(status: CommitmentStatus, title: String, hours: Float, until: LocalDate?, gaveWay: List<String>) {
        if (saving || title.isBlank()) return
        saving = true
        carried.value = ui.value.active
        viewModelScope.launch {
            val id = c.commitments.create(title, hours, until, status, GaveWay.encode(gaveWay), dumpId.takeIf { it > 0 })
            _ending.value = GateEnding(status, id, title.trim())
        }
    }
}

/** The gate (§3.3): about a minute before saying yes. It shows; it never blocks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GateScreen(vm: GateViewModel, onClose: () -> Unit, onDecision: ((commitmentId: Long) -> Unit)?) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ending by vm.ending.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    var title by rememberSaveable { mutableStateOf("") }
    var filled by rememberSaveable { mutableStateOf(false) }
    var hours by rememberSaveable { mutableFloatStateOf(WeeklyHours.DEFAULT) }
    var untilDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var gave by rememberSaveable { mutableStateOf(listOf<String>()) }
    val until = untilDay?.let(LocalDate::ofEpochDay)
    LaunchedEffect(ui.loaded) { if (ui.loaded && !filled) { title = ui.prefill; filled = true } }

    val carrying = ui.active.map { it.hoursPerWeek }.sum()
    val nothing = stringResource(R.string.gate_nothing)
    fun pick(name: String) {
        gave = when {
            name in gave -> gave - name
            // "Nothing, there's room" and the others don't go together.
            name == nothing -> listOf(name)
            else -> gave - nothing + name
        }
    }
    fun answer(s: CommitmentStatus) { focus.clearFocus(); haptics.performHapticFeedback(HapticFeedbackType.Confirm); vm.answer(s, title, hours, until, gave) }

    OrbitScreen(showMenu = false) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Kicker(stringResource(R.string.gate_kicker))
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(R.string.gate_title), style = OrbitTheme.type.titleLg, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                }
                CloseButton(onClose)
            }
        }
        item(key = "what") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Question(stringResource(R.string.gate_what))
                OrbitTextField(title, { title = it }, stringResource(R.string.gate_what_hint), style = OrbitTheme.type.bodyLg, focusBorder = true, singleLine = false, onDone = { focus.clearFocus() })
            }
        }
        item(key = "how-much") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Question(stringResource(R.string.gate_how_much))
                HoursStepper(hours, { hours = it })
                Spacer(Modifier.height(sp.md))
                UntilChips(until, vm.today, { untilDay = it?.toEpochDay() })
            }
        }
        item(key = "carrying") {
            HeroCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gate_carrying), style = OrbitTheme.type.titleSm, color = c.textOnPowder, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(sp.sm))
                if (ui.active.isEmpty()) {
                    Text(stringResource(R.string.gate_carrying_none), style = OrbitTheme.type.bodyMd, color = c.textOnPowder)
                }
                Column(verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                    ui.active.forEach { HourRow(it.title, hoursText(it.hoursPerWeek)) }
                    if (title.isNotBlank()) HourRow(stringResource(R.string.gate_new_item), "+" + hoursText(hours))
                }
                ui.freeHours?.let {
                    Spacer(Modifier.height(sp.md))
                    WeekBar(ui.active.map { a -> a.hoursPerWeek }, hours, it)
                }
                val line = listOfNotNull(if (carrying > 0f) stringResource(R.string.gate_about, hoursText(carrying)) else null, freeLine(ui.freeHours)).joinToString(" ")
                if (line.isNotEmpty()) {
                    Spacer(Modifier.height(sp.sm))
                    Text(line, style = OrbitTheme.type.bodyMd, color = c.textOnPowder)
                }
                AnimatedVisibility(
                    CommitmentLoad.moreThanTheWeekHas(carrying, hours, ui.freeHours),
                    enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically(),
                ) {
                    Text(stringResource(R.string.week_more_than), style = OrbitTheme.type.bodyMd, color = c.textOnPowder)
                }
            }
        }
        item(key = "give-way") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gate_give_way), style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Text(stringResource(R.string.gate_give_way_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
                Spacer(Modifier.height(sp.sm))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                    (ui.active.map { it.title } + listOf(stringResource(R.string.gate_sleep), stringResource(R.string.gate_rest), stringResource(R.string.gate_coursework), nothing))
                        .distinct().forEach { name -> OrbitChip(name, name in gave, { pick(name) }) }
                }
            }
        }
        item(key = "answer") {
            Column {
                Text(stringResource(R.string.gate_question), style = OrbitTheme.type.titleMd, color = c.textPrimary)
                if (title.isBlank()) Text(stringResource(R.string.gate_needs_name), style = OrbitTheme.type.caption, color = c.textSecondary)
                Spacer(Modifier.height(sp.md))
                val ready = title.isNotBlank() && ending == null
                OrbitButton(stringResource(R.string.gate_yes), { answer(CommitmentStatus.ACTIVE) }, Modifier.fillMaxWidth(), enabled = ready)
                Spacer(Modifier.height(sp.xs))
                OrbitButton(stringResource(R.string.gate_sleep_on_it), { answer(CommitmentStatus.SLEEPING) }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, enabled = ready)
                Spacer(Modifier.height(sp.xs))
                OrbitButton(stringResource(R.string.gate_not_this_time), { answer(CommitmentStatus.DECLINED) }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, enabled = ready)
            }
        }
    }

    ending?.let { e ->
        OrbitSheet(onDismiss = onClose) {
            when (e.status) {
                CommitmentStatus.ACTIVE -> {
                    Ending(stringResource(R.string.gate_yes_done, e.title), null)
                    if (onDecision == null) { OrbitButton(stringResource(R.string.action_done), onClose, Modifier.fillMaxWidth(), style = ButtonStyle.Raised); return@OrbitSheet }
                    Text(stringResource(R.string.gate_save_decision), style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary)
                    Text(stringResource(R.string.gate_save_decision_caption), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                    Spacer(Modifier.height(sp.lg))
                    OrbitButton(stringResource(R.string.gate_save_decision_yes), { onDecision(e.id) }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
                    CalmLink(stringResource(R.string.gate_skip), onClose, Modifier.fillMaxWidth())
                }
                CommitmentStatus.SLEEPING -> {
                    Ending(stringResource(R.string.gate_slept), stringResource(R.string.gate_slept_caption))
                    OrbitButton(stringResource(R.string.action_done), onClose, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
                }
                else -> {
                    Ending(stringResource(R.string.gate_declined), stringResource(R.string.gate_declined_caption))
                    OrbitButton(stringResource(R.string.action_done), onClose, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
                }
            }
        }
    }
}

@Composable
private fun Ending(title: String, caption: String?) {
    Text(title, style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
    if (caption != null) Text(caption, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
    Spacer(Modifier.height(OrbitTheme.spacing.lg))
}

@Composable
private fun Question(text: String) {
    Text(text, style = OrbitTheme.type.titleSm, color = OrbitTheme.colors.textPrimary)
    Spacer(Modifier.height(OrbitTheme.spacing.sm))
}

@Composable
private fun HourRow(name: String, hours: String) {
    val c = OrbitTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = OrbitTheme.type.bodyMd, color = c.textOnPowder, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        Text("${hours}h", style = OrbitTheme.type.monoNum, color = c.textOnPowder)
    }
}

/** Leaves without saving. The thought it came from stays in the dump. */
@Composable
fun CloseButton(onClose: () -> Unit) {
    val cd = stringResource(R.string.cd_back)
    Box(
        Modifier.size(OrbitTheme.sizes.touchTarget).clip(CircleShape).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) { Icon(OrbitIcons.Close, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconMd)) }
}
