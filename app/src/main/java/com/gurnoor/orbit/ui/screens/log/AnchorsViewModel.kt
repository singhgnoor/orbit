package com.gurnoor.orbit.ui.screens.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DefaultAnchors
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.domain.HabitKind
import com.gurnoor.orbit.domain.Moment
import com.gurnoor.orbit.ui.week.handOver
import com.gurnoor.orbit.ui.week.putRhythmAway
import com.gurnoor.orbit.ui.week.saveRhythm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What an auto anchor needs from the phone. Declining any of them keeps the anchor as a tap. */
enum class Needs { NONE, USAGE, HEALTH, CALENDAR }

data class AnchorIdea(val group: Int, val template: HabitEntity, val needs: Needs = Needs.NONE)

/** "Ideas to try", grouped exactly as in the L4 frame (Body / Mind / Work & study / People). */
object AnchorIdeas {
    const val BODY = 0
    const val MIND = 1
    const val WORK = 2
    const val PEOPLE = 3

    val all = listOf(
        AnchorIdea(BODY, HabitEntity(name = "Sunlight", scheduleCaption = "10 min, morning", moment = Moment.MORNING, icon = "sun")),
        AnchorIdea(BODY, HabitEntity(name = "Walk", scheduleCaption = "20 min", kind = HabitKind.AUTO_STEPS, target = 2000, unit = "steps", icon = "walk"), Needs.HEALTH),
        AnchorIdea(BODY, HabitEntity(name = "Water", scheduleCaption = "2 litres", moment = Moment.MORNING, icon = "droplet")),
        AnchorIdea(BODY, HabitEntity(name = "Stretch", scheduleCaption = "5 min", icon = "spark")),
        AnchorIdea(MIND, HabitEntity(name = "No phone first", scheduleCaption = "30 min after waking", kind = HabitKind.AUTO_NO_PHONE_MORNING, unit = "30", moment = Moment.MORNING, icon = "phone-off"), Needs.USAGE),
        AnchorIdea(MIND, HabitEntity(name = "One line", scheduleCaption = "evening note", kind = HabitKind.AUTO_MOOD_NOTE, moment = Moment.EVENING, icon = "notebook")),
        AnchorIdea(MIND, HabitEntity(name = "Gratitude", scheduleCaption = "one thing", icon = "users")),
        AnchorIdea(MIND, HabitEntity(name = "Screen off", scheduleCaption = "by 00:30", kind = HabitKind.AUTO_SCREEN_OFF, unit = "00:30", moment = Moment.EVENING, icon = "moon"), Needs.USAGE),
        AnchorIdea(WORK, HabitEntity(name = "Deep work", scheduleCaption = "one 90-min block", kind = HabitKind.AUTO_FOCUS_BLOCK, icon = "target"), Needs.CALENDAR),
        AnchorIdea(WORK, HabitEntity(name = "Brain dump cleared", scheduleCaption = "inbox sorted", kind = HabitKind.AUTO_DUMP_CLEARED, moment = Moment.EVENING, icon = "check")),
        AnchorIdea(PEOPLE, HabitEntity(name = "Call family", scheduleCaption = "even 5 minutes", icon = "users")),
        AnchorIdea(PEOPLE, HabitEntity(name = "Message a friend", scheduleCaption = "just say hi", icon = "notebook")),
    )

    /** The defaults can come back too, if removed. */
    val defaults = DefaultAnchors.all.map { AnchorIdea(WORK, it) }

    fun needsFor(kind: HabitKind): Needs = when (kind) {
        HabitKind.AUTO_STEPS -> Needs.HEALTH
        HabitKind.AUTO_NO_PHONE_MORNING, HabitKind.AUTO_SCREEN_OFF -> Needs.USAGE
        HabitKind.AUTO_FOCUS_BLOCK -> Needs.CALENDAR
        else -> Needs.NONE
    }
}

data class AnchorsUi(
    val loaded: Boolean = false,
    val active: List<HabitEntity> = emptyList(),
    val handle: String = "",
    val usageExplained: Boolean = false,
    val healthExplained: Boolean = false,
    val calendarExplained: Boolean = false,
    val hasUsage: Boolean = false,
    val hasHealth: Boolean = false,
    val healthAvailable: Boolean = false,
    val hasCalendar: Boolean = false,
    val everyday: List<EverydayBlockEntity> = emptyList(),
)

class AnchorsViewModel(private val c: AppContainer) : ViewModel() {
    private val perms = MutableStateFlow(Triple(false, false, false))
    private val healthAvailable = MutableStateFlow(false)

    val ui: StateFlow<AnchorsUi> = combine(c.habits.habits, c.settings.settings, perms, healthAvailable, c.db.shape().everyday()) { hs, s, (usage, health, cal), hcAvail, everyday ->
        AnchorsUi(
            loaded = true,
            active = hs.filter { it.activeInLog },
            handle = s.codeforcesHandle,
            usageExplained = s.usageAccessExplained,
            healthExplained = s.healthExplained,
            calendarExplained = s.calendarExplained,
            hasUsage = usage, hasHealth = health, healthAvailable = hcAvail, hasCalendar = cal, everyday = everyday,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnchorsUi())

    init { refreshPermissions() }

    /** Called on resume: the user may have granted access in system settings. */
    fun refreshPermissions() = viewModelScope.launch {
        c.calendar.refreshPermission()
        healthAvailable.value = c.health.available()
        perms.value = Triple(c.sleepSources.hasUsageAccess(), c.health.hasSteps(), c.calendar.hasPermission())
        runCatching { c.autoSync.run() }
    }

    fun add(idea: AnchorIdea) = viewModelScope.launch {
        c.habits.addOrRestore(idea.template, order = ui.value.active.size)
    }

    /** Tapping a checked idea removes it again (archived like a swipe, history kept). */
    fun remove(idea: AnchorIdea) = viewModelScope.launch {
        ui.value.active.firstOrNull { it.name.equals(idea.template.name, ignoreCase = true) }?.let { c.putRhythmAway(it) }
    }

    fun archive(h: HabitEntity) = c.putRhythmAway(h)
    fun save(h: HabitEntity) = c.saveRhythm(h)
    fun handOver(b: EverydayBlockEntity) = c.handOver(b)
    fun undo(u: suspend () -> Unit) = c.scope.launch { u() }
    fun reorder(list: List<HabitEntity>) = viewModelScope.launch { c.habits.reorder(list) }
    fun setHandle(handle: String) = viewModelScope.launch {
        c.settings.update { it.copy(codeforcesHandle = handle.trim()) }
        runCatching { c.autoSync.run() }
    }

    fun markExplained(n: Needs) = viewModelScope.launch {
        c.settings.update {
            when (n) {
                Needs.USAGE -> it.copy(usageAccessExplained = true)
                Needs.HEALTH -> it.copy(healthExplained = true)
                Needs.CALENDAR -> it.copy(calendarExplained = true)
                Needs.NONE -> it
            }
        }
    }

    val healthPermissions: Set<String> get() = c.health.permissions
}
