package com.gurnoor.orbit.ui.screens.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.HabitCheckEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.SleepEntryEntity
import com.gurnoor.orbit.data.toRow
import com.gurnoor.orbit.domain.AnchorStatus
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.DialMath
import com.gurnoor.orbit.domain.Moment
import com.gurnoor.orbit.domain.Night
import com.gurnoor.orbit.domain.SleepSource
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** A stored night in local time. */
data class NightRow(val date: LocalDate, val bed: LocalDateTime, val wake: LocalDateTime, val confirmed: Boolean, val source: SleepSource, val fallback: Boolean) {
    val night: Night get() = Night(bed, wake)
}

data class MorningUi(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val name: String = "",
    val tonight: NightRow? = null,
    /** Confirmed nights before today, oldest first (baseline, delta, tip). */
    val history: List<NightRow> = emptyList(),
    /** Every stored night in the last 35 days (week chart + 4-week sheet). */
    val recent: List<NightRow> = emptyList(),
    val targetMinutes: Int = 450,
    val targetMidpoint: Int = 255,
    val quietStart: Int = 22 * 60,
    val morningAnchors: List<AnchorUi> = emptyList(),
    val reveal: Boolean = false,
)

class MorningViewModel(private val c: AppContainer) : ViewModel() {
    val today: LocalDate = c.clock.today()
    private val from = today.minusDays(34)

    init {
        viewModelScope.launch { c.sleepSources.ensureGuess(c.log) }
    }

    private val anchors = combine(c.habits.habits, c.habits.rows(today, today)) { hs, rows -> hs to rows }

    val ui: StateFlow<MorningUi> = combine(c.log.sleepBetween(from, today), c.settings.settings, anchors) { entries, s, (habits, rows) ->
        val all = entries.map { it.toRow() }
        MorningUi(
            loaded = true,
            today = today,
            name = s.name,
            tonight = all.firstOrNull { it.date == today },
            history = all.filter { it.confirmed && it.date.isBefore(today) },
            recent = all,
            targetMinutes = s.sleepTargetMinutes,
            targetMidpoint = s.targetMidpointMinutes,
            quietStart = s.quietStartMinutes,
            morningAnchors = habits.filter { it.activeInLog && it.moment == Moment.MORNING }.map { anchorUi(it, rows.filter { r -> r.habitId == it.id }) },
            reveal = s.scoreRevealedFor != today,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MorningUi())

    private fun SleepEntryEntity.toRow() =
        NightRow(date, c.clock.toLocal(bedAt), c.clock.toLocal(wakeAt), confirmedAt != null, source, isFallback)

    private fun anchorUi(h: HabitEntity, rows: List<HabitCheckEntity>): AnchorUi {
        val day = AnchorStatus.days(rows.map { it.toRow() }, mapOf(h.id to h.target))[h.id to today] ?: AnchorStatus.Day(h.target)
        return AnchorUi(h, day, rows.firstOrNull { it.source == CheckSource.MANUAL }?.at?.let(c.clock::toLocal), rows.firstOrNull { it.source == CheckSource.AUTO }?.at?.let(c.clock::toLocal))
    }

    /** Dragging, a pill edit, or a tap outside the dial confirms the night. */
    fun confirm(n: DialMath.Night) = viewModelScope.launch {
        val date = ui.value.tonight?.date ?: today
        c.log.confirm(date, n.bed, n.wake)
    }

    /** M7 plays on the first open each day only. */
    fun markRevealed() = viewModelScope.launch { c.settings.update { it.copy(scoreRevealedFor = today) } }

    fun toggle(a: AnchorUi) = viewModelScope.launch { c.habits.toggle(a.habit, today) }
}
