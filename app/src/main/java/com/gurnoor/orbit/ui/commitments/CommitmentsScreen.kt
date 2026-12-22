package com.gurnoor.orbit.ui.commitments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CommitmentChangeEntity
import com.gurnoor.orbit.data.CommitmentEntity
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.shape.hm
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

data class CommitmentsUi(val loaded: Boolean = false, val all: List<CommitmentEntity> = emptyList(), val freeHours: Int? = null) {
    fun of(s: CommitmentStatus) = all.filter { it.status == s }
    /** History sections: the latest change first. */
    fun past(s: CommitmentStatus) = of(s).sortedByDescending { it.statusChangedAt }
}

class CommitmentsViewModel(private val c: AppContainer) : ViewModel() {
    val today: LocalDate get() = c.clock.today()
    private val free = MutableStateFlow<Int?>(null)
    val ui: StateFlow<CommitmentsUi> = combine(c.commitments.all, free) { a, f -> CommitmentsUi(true, a, f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CommitmentsUi())

    fun refresh() = viewModelScope.launch { free.value = runCatching { c.commitments.freeHours() }.getOrNull() }
    fun save(id: Long, title: String, hours: Float, until: LocalDate?) = c.scope.launch { c.commitments.edit(id, title, hours, until) }
    fun move(id: Long, to: CommitmentStatus) = c.scope.launch { c.commitments.setStatus(id, to) }
    fun localDate(i: java.time.Instant): LocalDate = c.clock.toLocal(i).toLocalDate()
    suspend fun details(id: Long): Pair<List<CommitmentChangeEntity>, Long> = c.db.commitments().changes(id) to c.commitments.placedMinutes(id)
}

@Composable
fun CommitmentsScreen(vm: CommitmentsViewModel, onNew: () -> Unit, onDecision: ((Long) -> Unit)?) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    var shown by rememberSaveable { mutableStateOf(listOf<String>()) }
    val active = ui.of(CommitmentStatus.ACTIVE)

    OrbitScreen(bottom = { OrbitButton(stringResource(R.string.commit_new), onNew, Modifier.fillMaxWidth()) }) {
        item(key = "title") { ScreenTitle(stringResource(R.string.commit_kicker), stringResource(R.string.commit_title), Modifier.padding(top = sp.xs)) }
        if (!ui.loaded) return@OrbitScreen
        item(key = "hero") {
            HeroCard(Modifier.fillMaxWidth()) {
                val hours = active.map { it.hoursPerWeek }
                Text(
                    if (active.isEmpty()) stringResource(R.string.commit_hero_none) else pluralStringResource(R.plurals.commit_hero, active.size, active.size, hoursText(hours.sum())),
                    style = OrbitTheme.type.titleMd, color = c.textOnPowder,
                )
                ui.freeHours?.let {
                    Spacer(Modifier.height(sp.md))
                    WeekBar(hours, 0f, it)
                }
                freeLine(ui.freeHours)?.let {
                    Spacer(Modifier.height(sp.sm))
                    Text(it, style = OrbitTheme.type.bodyMd, color = c.textOnPowder)
                }
            }
        }
        if (active.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.commit_empty), style = OrbitTheme.type.bodyMd, color = c.textSecondary) }
        } else {
            item(key = "active-header") { SectionHeader(stringResource(R.string.commit_active)) }
            item(key = "active") { CommitmentList(active, vm.today) { open = it } }
        }
        // Everything else stays, quietly folded away. No counts.
        item(key = "folded") { Column { listOf(
            CommitmentStatus.SLEEPING to R.string.commit_sleeping, CommitmentStatus.PAUSED to R.string.commit_paused,
            CommitmentStatus.FINISHED to R.string.commit_finished, CommitmentStatus.DECLINED to R.string.commit_declined,
        ).forEach { (s, label) ->
            val list = ui.past(s)
            if (list.isNotEmpty()) {
                val on = s.name in shown
                FoldHeader(stringResource(label), on) { shown = if (on) shown - s.name else shown + s.name }
                AnimatedVisibility(on, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    CommitmentList(list, vm.today, Modifier.padding(bottom = sp.sm)) { open = it }
                }
            }
        } } }
    }

    ui.all.firstOrNull { it.id == open }?.let { CommitmentSheet(it, vm, onDismiss = { open = null }, onDecision = onDecision?.let { go -> { id -> open = null; go(id) } }) }
}

/** A section header that opens and closes: caps label and a chevron, 48dp tall. */
@Composable
fun FoldHeader(label: String, open: Boolean, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.sm)
            .clickable(role = Role.Button, onClickLabel = stringResource(if (open) R.string.section_close_cd else R.string.section_open_cd, label), onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), style = OrbitTheme.type.labelCaps, color = c.textSecondary, modifier = Modifier.weight(1f).semantics { heading() })
        Icon(OrbitIcons.ChevronRight, null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconSm).rotate(if (open) 90f else 0f))
    }
}

@Composable
private fun CommitmentList(list: List<CommitmentEntity>, today: LocalDate, modifier: Modifier = Modifier, onOpen: (Long) -> Unit) {
    val c = OrbitTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
        list.forEach { x ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.taskRowHeight).clip(OrbitTheme.shapes.xl).background(c.bgCard)
                    .clickable(role = Role.Button) { onOpen(x.id) }.padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(x.title, style = OrbitTheme.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(commitmentMeta(x, today), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
                Icon(OrbitIcons.ChevronRight, null, tint = c.textMuted, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
            }
        }
    }
}

/** Change its hours or end date, pause, finish or pick it up again, and see how it went so far. */
@Composable
private fun CommitmentSheet(x: CommitmentEntity, vm: CommitmentsViewModel, onDismiss: () -> Unit, onDecision: ((Long) -> Unit)?) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    var title by rememberSaveable(x.id) { mutableStateOf(x.title) }
    var hours by rememberSaveable(x.id) { mutableFloatStateOf(x.hoursPerWeek) }
    var untilDay by rememberSaveable(x.id) { mutableStateOf(x.endDate?.toEpochDay()) }
    val until = untilDay?.let(LocalDate::ofEpochDay)
    val details by produceState<Pair<List<CommitmentChangeEntity>, Long>?>(null, x.id) { value = vm.details(x.id) }
    val changed = title.trim() != x.title && title.isNotBlank() || hours != x.hoursPerWeek || until != x.endDate
    fun close() { if (changed) vm.save(x.id, title, hours, until); onDismiss() }
    fun move(to: CommitmentStatus) { if (changed) vm.save(x.id, title, hours, until).invokeOnCompletion { vm.move(x.id, to) } else vm.move(x.id, to); onDismiss() }

    // Like the task sheet, closing it keeps what was changed.
    OrbitSheet(onDismiss = ::close) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            OrbitTextField(title, { title = it }, stringResource(R.string.commit_name_hint), style = OrbitTheme.type.bodyLg, focusBorder = true)
            Spacer(Modifier.height(sp.md))
            HoursStepper(hours, { hours = it })
            Spacer(Modifier.height(sp.md))
            UntilChips(until, vm.today, { untilDay = it?.toEpochDay() })
            Spacer(Modifier.height(sp.md))
            details?.second?.takeIf { it > 0 }?.let {
                Text(stringResource(R.string.commit_placed, aboutHours(it)), style = OrbitTheme.type.bodyMd, color = c.textPrimary)
            }
            x.gaveWay?.let { Text(stringResource(R.string.commit_gave_way, it), style = OrbitTheme.type.bodyMd, color = c.textSecondary) }
            if (onDecision != null) x.decisionId?.let { id -> TextAction(stringResource(R.string.commit_see_decision), { close(); onDecision(id) }) }
            details?.first?.takeIf { it.isNotEmpty() }?.let { list ->
                Spacer(Modifier.height(sp.sm))
                Text(stringResource(R.string.commit_history).uppercase(), style = OrbitTheme.type.labelCaps, color = c.textSecondary)
                Spacer(Modifier.height(sp.xxs))
                list.takeLast(8).forEach { ch ->
                    Text(stringResource(R.string.commit_change_line, shortDate(vm.localDate(ch.at), vm.today), changeText(ch, vm.today)), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(sp.lg))
        if (x.status == CommitmentStatus.ACTIVE) {
            Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                OrbitButton(stringResource(R.string.commit_pause), { move(CommitmentStatus.PAUSED) }, Modifier.weight(1f), style = ButtonStyle.Raised)
                OrbitButton(stringResource(R.string.commit_finish), { move(CommitmentStatus.FINISHED) }, Modifier.weight(1f), style = ButtonStyle.Raised)
            }
        } else {
            val first = x.status == CommitmentStatus.SLEEPING || x.status == CommitmentStatus.DECLINED
            OrbitButton(stringResource(if (first) R.string.commit_make_active else R.string.commit_make_active_again), { move(CommitmentStatus.ACTIVE) }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        }
        Spacer(Modifier.height(sp.xs))
        OrbitButton(stringResource(R.string.action_save), ::close, Modifier.fillMaxWidth(), style = ButtonStyle.Calm)
    }
}

/** "About 11 h", or minutes when it's under two hours. */
fun aboutHours(minutes: Long): String = if (minutes < 120) hm(minutes.toInt()) else "${(minutes / 60.0).roundToInt()} h"

@Composable
private fun changeText(ch: CommitmentChangeEntity, today: LocalDate): String = when (ch.field) {
    "status" -> stringResource(
        when (ch.to) {
            CommitmentStatus.ACTIVE.name -> if (ch.from == CommitmentStatus.PAUSED.name || ch.from == CommitmentStatus.FINISHED.name) R.string.commit_change_again else R.string.commit_change_yes
            CommitmentStatus.PAUSED.name -> R.string.commit_change_paused
            CommitmentStatus.FINISHED.name -> R.string.commit_change_finished
            CommitmentStatus.SLEEPING.name -> R.string.commit_change_sleeping
            else -> R.string.commit_change_declined
        },
    )
    "hoursPerWeek" -> stringResource(R.string.commit_change_hours, hoursText(ch.from?.toFloatOrNull() ?: 0f), hoursText(ch.to?.toFloatOrNull() ?: 0f))
    "endDate" -> ch.to?.let { stringResource(R.string.commit_change_until, shortDate(LocalDate.parse(it), today)) } ?: stringResource(R.string.commit_change_open)
    else -> stringResource(R.string.commit_change_title, ch.from.orEmpty())
}
