package com.gurnoor.orbit.ui.shape

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.domain.EverydayPlacer
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.screens.settings.OrbitSwitch
import com.gurnoor.orbit.ui.screens.settings.TimeSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EverydayUi(val blocks: List<EverydayBlockEntity> = emptyList(), val breathing: Boolean = true, val loaded: Boolean = false) {
    /** "About 3 h 15 m of your day is life": everything switched on. */
    val lifeMinutes: Int get() = blocks.filter { it.enabled }.sumOf { it.minutes }
}

/** S4: set once; nothing is on until switched on. They never go to Google Calendar. */
class EverydayViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<EverydayUi> = combine(c.db.shape().everyday(), c.settings.settings) { b, s -> EverydayUi(b, s.breathingRoom, true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EverydayUi())

    init {
        viewModelScope.launch {
            // The suggested ones appear switched off, once. Nothing is ever removed afterwards.
            if (c.db.shape().everydayOnce().isEmpty()) {
                EverydayPlacer.SUGGESTED.forEachIndexed { i, (b, icon) ->
                    c.db.shape().insertEveryday(EverydayBlockEntity(name = b.name, icon = icon, minutes = b.minutes, windowStart = b.windowStart, windowEnd = b.windowEnd, daysMask = b.daysMask, enabled = false, order = i))
                }
            }
            c.settings.update { it.copy(everydaySeen = true) }
        }
    }

    fun update(b: EverydayBlockEntity) = viewModelScope.launch { c.db.shape().updateEveryday(b) }

    fun add(name: String) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        val n = c.db.shape().everydayOnce().size
        c.db.shape().insertEveryday(EverydayBlockEntity(name = name.trim(), icon = "spark", minutes = 30, windowStart = 9 * 60, windowEnd = 18 * 60, daysMask = 0b1111111, enabled = true, order = n))
    }

    fun breathing(on: Boolean) = viewModelScope.launch { c.settings.update { it.copy(breathingRoom = on) } }
}

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@Composable
fun EverydayScreen(vm: EverydayViewModel, onDone: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by remember { mutableStateOf(false) }
    var timePick by remember { mutableStateOf<Pair<EverydayBlockEntity, Boolean>?>(null) }

    OrbitScreen(
        bottom = {
            Column(Modifier.padding(horizontal = sp.screen).padding(bottom = sp.md)) {
                OrbitButton(stringResource(R.string.everyday_done), onDone, Modifier.fillMaxWidth())
            }
        },
        showMenu = false,
    ) {
        item(key = "head") {
            Column {
                Kicker(stringResource(R.string.everyday_kicker))
                Spacer(Modifier.height(sp.xs))
                Text(stringResource(R.string.everyday_title), style = OrbitTheme.type.titleLg, color = c.textPrimary)
            }
        }
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.accentPowder).padding(sp.md)) {
                Text(
                    if (ui.lifeMinutes == 0) stringResource(R.string.everyday_hero_none) else stringResource(R.string.everyday_hero, hm(ui.lifeMinutes)),
                    style = OrbitTheme.type.titleSm, color = c.textOnPowder,
                )
                Spacer(Modifier.height(sp.xxs))
                Text(stringResource(R.string.everyday_hero_caption), style = OrbitTheme.type.caption, color = c.textOnPowder)
            }
        }
        item(key = "list") {
            Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md)) {
                ui.blocks.forEachIndexed { i, b ->
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = sp.sm).height(OrbitTheme.sizes.hairline).background(c.lineHairline))
                    EverydayRow(b, open == b.id, onOpen = { open = if (open == b.id) null else b.id }, onChange = vm::update, onPickTime = { start -> timePick = b to start })
                }
                CalmLink(stringResource(R.string.everyday_add), { adding = true }, Modifier.fillMaxWidth())
            }
        }
        item(key = "breathing") {
            Row(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(c.bgCard).padding(sp.md), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.everyday_breathing), style = OrbitTheme.type.bodyMd, color = c.textPrimary)
                    Text(stringResource(R.string.everyday_breathing_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
                OrbitSwitch(ui.breathing, vm::breathing, stringResource(R.string.everyday_breathing))
            }
        }
        item(key = "footer") { Text(stringResource(R.string.everyday_footer), style = OrbitTheme.type.caption, color = c.textSecondary) }
    }

    timePick?.let { (b, isStart) ->
        TimeSheet(
            stringResource(R.string.everyday_between), if (isStart) b.windowStart else b.windowEnd,
            onDismiss = { timePick = null },
            onSave = { m ->
                val nb = if (isStart) b.copy(windowStart = m, windowEnd = maxOf(b.windowEnd, m + b.minutes)) else b.copy(windowEnd = maxOf(m, b.windowStart + b.minutes))
                vm.update(nb); timePick = null
            },
            stepMinutes = 15,
        )
    }
    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        OrbitSheet(onDismiss = { adding = false }) {
            Text(stringResource(R.string.everyday_add).removePrefix("+ "), style = OrbitTheme.type.titleMd, color = c.textPrimary)
            Spacer(Modifier.height(sp.md))
            OrbitTextField(name, { name = it }, stringResource(R.string.everyday_new_name), focusBorder = true, onDone = { vm.add(name); adding = false })
            Spacer(Modifier.height(sp.md))
            OrbitButton(stringResource(R.string.action_save), { vm.add(name); adding = false }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
}

@Composable
private fun EverydayRow(b: EverydayBlockEntity, open: Boolean, onOpen: () -> Unit, onChange: (EverydayBlockEntity) -> Unit, onPickTime: (Boolean) -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val s = OrbitTheme.sizes
    val days = (0..6).filter { (b.daysMask shr it) and 1 == 1 }
    val name = if (days.size == 7) b.name else stringResource(R.string.everyday_days_some, b.name, days.joinToString(", ") { DAY_NAMES[it] })
    Column {
        Row(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.md).clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(s.iconTile).clip(OrbitTheme.shapes.md).background(c.accentPowderWash), contentAlignment = Alignment.Center) {
                Icon(OrbitIcons.logIcon(b.icon), null, tint = c.textPowder, modifier = Modifier.size(s.icon))
            }
            Spacer(Modifier.width(sp.sm))
            Column(Modifier.weight(1f)) {
                Text(name, style = OrbitTheme.type.bodyLg, color = c.textPrimary)
                Text(stringResource(R.string.everyday_row, hm(b.minutes), hhmm(b.windowStart), hhmm(b.windowEnd)), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
            OrbitSwitch(b.enabled, { onChange(b.copy(enabled = it)) }, b.name)
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(top = sp.sm).fillMaxWidth().clip(OrbitTheme.shapes.lg).background(c.bgCardRaised).padding(sp.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.everyday_how_long), style = OrbitTheme.type.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                        listOf(30, 45, 60).forEach { m -> OrbitChip(hm(m), b.minutes == m, { onChange(b.copy(minutes = m, windowEnd = maxOf(b.windowEnd, b.windowStart + m))) }) }
                    }
                }
                Spacer(Modifier.height(sp.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.everyday_between), style = OrbitTheme.type.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
                    TimePill(hhmm(b.windowStart)) { onPickTime(true) }
                    Spacer(Modifier.width(sp.xs))
                    TimePill(hhmm(b.windowEnd)) { onPickTime(false) }
                }
                Spacer(Modifier.height(sp.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                    DAY_LETTERS.forEachIndexed { i, l ->
                        val on = (b.daysMask shr i) and 1 == 1
                        Box(
                            Modifier.size(s.weekCircle).clip(CircleShape).background(if (on) c.accentPowderWash else c.bgCard)
                                .then(if (on) Modifier.border(s.selectedBorder, c.accentPowder, CircleShape) else Modifier)
                                .clickable(role = Role.Checkbox) {
                                    val mask = b.daysMask xor (1 shl i)
                                    if (mask != 0) onChange(b.copy(daysMask = mask))
                                }
                                .semantics { contentDescription = DAY_NAMES[i]; stateDescription = if (on) "on" else "off" },
                            contentAlignment = Alignment.Center,
                        ) { Text(l, style = OrbitTheme.type.label, color = if (on) c.textPowder else c.textSecondary) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimePill(text: String, onClick: () -> Unit) {
    Text(
        text, style = OrbitTheme.type.monoNum, color = OrbitTheme.colors.textPrimary,
        modifier = Modifier.clip(OrbitTheme.shapes.md).background(OrbitTheme.colors.bgCard).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xs),
    )
}
