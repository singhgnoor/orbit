package com.gurnoor.orbit.ui.screens.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DumpItemEntity
import com.gurnoor.orbit.data.PlanPick
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.PlanSizing
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A row the user can pick into a slot. */
data class Candidate(
    val key: String,
    val title: String,
    val pick: PlanPick,
    val task: TaskEntity? = null,
    val dump: DumpItemEntity? = null,
)

data class PlanUi(
    val forToday: Boolean,
    val date: LocalDate,
    val energy: Energy,
    val step: Int,
    val slots: List<Candidate?>,
    val candidates: List<Candidate>,
    val ready: Boolean,
) {
    val size: PlanSizing.Size get() = PlanSizing.sizeFor(energy)
    val pickedKeys: Set<String> get() = slots.filterNotNull().map { it.key }.toSet()
}

class PlanViewModel(private val c: AppContainer, private val forToday: Boolean) : ViewModel() {

    private val date: LocalDate = if (forToday) c.clock.today() else c.clock.tomorrow()
    private val energy = MutableStateFlow(Energy.STEADY)
    private val step = MutableStateFlow(1)
    private val slots = MutableStateFlow<List<Candidate?>>(listOf(null, null, null))
    private val ready = MutableStateFlow(false)

    /** Planned-for-this-date tasks + unscheduled open tasks + untriaged thoughts. */
    private val candidates = combine(c.tasks.plannedFor(date), c.tasks.candidates, c.dump.inbox) { planned, open, inbox ->
        val tasks = (planned.filter { it.status == TaskStatus.OPEN } + open).distinctBy { it.id }
        tasks.map { Candidate("t${it.id}", it.title, PlanPick.Existing(it.id), task = it) } +
            inbox.map { Candidate("d${it.id}", it.text, PlanPick.FromDump(it.id), dump = it) }
    }

    val ui: StateFlow<PlanUi> = combine(energy, step, slots, candidates, ready) { e, s, sl, cands, r ->
        PlanUi(forToday, date, e, s, sl, cands, r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUi(forToday, date, Energy.STEADY, 1, listOf(null, null, null), emptyList(), false))

    init {
        // Fresh Notion candidates when the plan opens (no-op without a token).
        com.gurnoor.orbit.data.NotionSync.syncNow(c.appContext)
        viewModelScope.launch {
            val existing = c.db.plans().planOnce(date)
            energy.value = existing?.energy ?: c.settings.current().lastEnergy
            // Editing an existing plan: its tasks start in their slots and we skip straight to choosing.
            val planned = c.db.tasks().plannedForOnce(date).filter { it.status == TaskStatus.OPEN && it.slot != null }
            if (planned.isNotEmpty()) {
                val filled = MutableList<Candidate?>(3) { null }
                planned.take(3).forEachIndexed { i, t -> filled[i] = Candidate("t${t.id}", t.title, PlanPick.Existing(t.id), task = t) }
                slots.value = filled
                step.value = 2
            }
            if (forToday) step.value = 2
            ready.value = true
        }
    }

    fun setEnergy(e: Energy) {
        energy.value = e
        val total = PlanSizing.sizeFor(e).total
        // Shrinking energy hands extra picks back to the list; nothing is lost.
        slots.update { list -> list.mapIndexed { i, c -> if (i < total) c else null } }
    }

    /** Step 1 capture: lands in the dump and shows up as a candidate right away. */
    fun captureThought(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch { c.dump.capture(text, DumpTag.NONE) }
    }

    fun finishEmptyHead() { step.value = 2 }

    /** Tap a candidate: fill the next free slot, or take it back out if already picked. */
    fun toggle(candidate: Candidate) {
        val total = PlanSizing.sizeFor(energy.value).total
        slots.update { list ->
            val idx = list.indexOfFirst { it?.key == candidate.key }
            if (idx >= 0) {
                list.toMutableList().also { it[idx] = null }
            } else {
                val free = list.indexOfFirst { it == null }
                if (free in 0 until total) list.toMutableList().also { it[free] = candidate } else list
            }
        }
        if (step.value == 1) step.value = 2
    }

    fun clearSlot(index: Int) = slots.update { it.toMutableList().also { l -> l[index] = null } }

    /** "Something else…": goes straight into the next free slot. */
    fun addNew(text: String) {
        if (text.isBlank()) return
        val cand = Candidate("n${System.nanoTime()}", text.trim(), PlanPick.NewText(text.trim()))
        val total = PlanSizing.sizeFor(energy.value).total
        val free = slots.value.indexOfFirst { it == null }
        if (free in 0 until total) {
            slots.update { it.toMutableList().also { l -> l[free] = cand } }
        } else {
            viewModelScope.launch { c.dump.capture(text, DumpTag.TODO) }
        }
    }

    fun setPlan(onDone: () -> Unit) {
        val picks = slots.value.filterNotNull().map { it.pick }
        viewModelScope.launch {
            c.plans.setPlan(date, energy.value, picks)
            NudgeEngine.planned(c.appContext, c)
            OrbitWidgetUpdater.update(c.appContext)
            onDone()
        }
    }

    fun notTonight(onDone: () -> Unit) {
        viewModelScope.launch {
            NudgeEngine.notTonight(c.appContext, c)
            onDone()
        }
    }
}
