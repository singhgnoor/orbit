package com.gurnoor.orbit.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.SeedData
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.data.TreatEntity
import com.gurnoor.orbit.domain.NudgeKind
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUi(
    val settings: Settings = Settings(),
    val treats: List<TreatEntity> = emptyList(),
    val lifetimeXp: Int = 0,
)

class SettingsViewModel(private val c: AppContainer) : ViewModel() {

    val ui: StateFlow<SettingsUi> = combine(c.settings.settings, c.treats.treats, c.xp.lifetime) { s, t, xp ->
        SettingsUi(s, t, xp)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUi())

    /** One-line, calm feedback for debug actions ("Done.", or why a follow-up stayed quiet). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    fun update(transform: (Settings) -> Settings) {
        viewModelScope.launch {
            c.settings.update(transform)
            c.clock.refresh()
            // Any time change takes effect immediately.
            NudgeEngine.reschedule(c.appContext, c)
            OrbitWidgetUpdater.update(c.appContext)
        }
    }

    fun saveTreat(t: TreatEntity) = viewModelScope.launch { c.treats.save(t) }
    fun archiveTreat(t: TreatEntity) = viewModelScope.launch { c.treats.archive(t) }

    // ---- Debug panel ----

    fun fire(kind: NudgeKind, quietMessage: String, doneMessage: String) = viewModelScope.launch {
        val posted = NudgeEngine.fire(c.appContext, c, kind, debug = true)
        messages.emit(if (posted) doneMessage else quietMessage)
    }

    fun shiftDay(days: Int, doneMessage: String) = viewModelScope.launch {
        c.settings.update { it.copy(debugDayOffset = if (days == 0) 0 else it.debugDayOffset + days) }
        c.rollover()
        NudgeEngine.reschedule(c.appContext, c)
        OrbitWidgetUpdater.update(c.appContext)
        messages.emit(doneMessage)
    }

    fun seed(doneMessage: String) = viewModelScope.launch {
        SeedData.seed(c)
        OrbitWidgetUpdater.update(c.appContext)
        messages.emit(doneMessage)
    }

    fun clear(doneMessage: String) = viewModelScope.launch {
        SeedData.clear(c)
        OrbitWidgetUpdater.update(c.appContext)
        messages.emit(doneMessage)
    }
}
