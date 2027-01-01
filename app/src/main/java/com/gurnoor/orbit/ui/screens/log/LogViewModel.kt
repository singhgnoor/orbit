package com.gurnoor.orbit.ui.screens.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.HabitCheckEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.MoodEntryEntity
import com.gurnoor.orbit.data.RhythmToday
import com.gurnoor.orbit.data.toRow
import com.gurnoor.orbit.domain.AnchorStatus
import com.gurnoor.orbit.domain.CheckSource
import com.gurnoor.orbit.domain.LogMode
import com.gurnoor.orbit.domain.LogModes
import com.gurnoor.orbit.domain.LogPlace
import com.gurnoor.orbit.domain.Mood
import com.gurnoor.orbit.ui.WarmPages
import com.gurnoor.orbit.ui.components.SkyDay
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Process-lifetime state: the manual mode switch and which auto tiles already shimmered today. */
object LogSession {
    /** "A manual switch always wins until the next app start" (DAILY_LOG_SPEC §5.6). */
    var manualMode: LogMode? = null
    val shimmered = mutableSetOf<Pair<Long, LocalDate>>()
}

data class AnchorUi(
    val habit: HabitEntity,
    val day: AnchorStatus.Day,
    val manualAt: LocalDateTime?,
    val autoAt: LocalDateTime?,
    /** A weekly rhythm (ORBIT_4_SPEC §3): its session today, if any, and how its week stands. */
    val weekly: RhythmToday? = null,
)

data class XpPop(val habitId: Long, val amount: Int)

data class LogUi(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val mode: LogMode = LogMode.DAY,
    val anchors: List<AnchorUi> = emptyList(),
    /** Weekly rhythms with no session today. Never open, only there to tick. */
    val also: List<AnchorUi> = emptyList(),
    val mood: MoodEntryEntity? = null,
    val strip: List<SkyDay> = emptyList(),
    val month: Map<LocalDate, SkyDay> = emptyMap(),
    val reasons: List<String> = emptyList(),
    val loggedThisMonth: Int = 0,
    /** No Codeforces handle yet: the tile works as a tap and hints where to add one. */
    val cfHandleMissing: Boolean = false,
) {
    val sealed: Boolean get() = mood?.sealedAt != null
    /** What the day's ring counts: a weekly rhythm is in it only once it's done. */
    val counted: List<AnchorUi> get() = (anchors + also).filter { LogPlace.counts(it.weekly != null, it.day.done) }
    val doneCount: Int get() = counted.count { it.day.done }
}

fun MoodEntryEntity.toSky() = SkyDay(date, mood, logged = mood != null || sealedAt != null, sealed = sealedAt != null)

class LogViewModel(private val c: AppContainer, initialMode: LogMode?) : ViewModel() {
    val today: LocalDate = c.clock.today()

    private val _pop = MutableStateFlow<XpPop?>(null)
    val pop: StateFlow<XpPop?> = _pop.asStateFlow()

    private val _mode = MutableStateFlow<LogMode?>(initialMode ?: LogSession.manualMode)

    init {
        if (initialMode != null) LogSession.manualMode = initialMode
        // Auto anchors refresh whenever Log opens (and hourly in the background).
        viewModelScope.launch { runCatching { c.autoSync.run() } }
    }

    /** Starts from what was read ahead ([WarmPages]) when it's still today's, so the page never opens empty. */
    val ui: StateFlow<LogUi> = logUi(c, today, _mode)
        .stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000),
            WarmPages.takeLog(today)?.let { w -> w.copy(mode = _mode.value ?: w.mode) } ?: LogUi(),
        )

    fun setMode(m: LogMode) {
        LogSession.manualMode = m
        _mode.value = m
    }

    private suspend fun afterAnchor(habitId: Long, earned: Int) {
        OrbitWidgetUpdater.update(c.appContext)
        if (earned > 0) {
            _pop.value = XpPop(habitId, earned)
            viewModelScope.launch { delay(1_200); if (_pop.value?.habitId == habitId) _pop.value = null }
        }
    }

    fun toggle(a: AnchorUi) = viewModelScope.launch { afterAnchor(a.habit.id, c.habits.toggle(a.habit, today).xpEarned) }
    fun step(a: AnchorUi, n: Int) = viewModelScope.launch { afterAnchor(a.habit.id, c.habits.step(a.habit, today, n).xpEarned) }
    fun undo(a: AnchorUi) = viewModelScope.launch { c.habits.undoForToday(a.habit, today); OrbitWidgetUpdater.update(c.appContext) }

    fun setMood(m: Mood?) = viewModelScope.launch { c.log.setMood(today, m) }
    fun toggleReason(r: String) = viewModelScope.launch { c.log.toggleReason(today, r) }
    fun setNote(t: String) = viewModelScope.launch { c.log.setNote(today, t) }

    /** Rename keeps past days as they were; today's pick follows the new name. */
    fun renameReason(old: String, new: String) = viewModelScope.launch {
        val clean = new.replace(",", "").replace("|", "").trim()
        if (clean.isBlank() || clean == old) return@launch
        c.settings.update { s -> s.copy(moodReasons = s.moodReasons.map { if (it == old) clean else it }.distinct()) }
        if (ui.value.mood?.reasons?.contains(old) == true) { c.log.toggleReason(today, old); c.log.toggleReason(today, clean) }
    }

    fun removeReason(r: String) = viewModelScope.launch {
        c.settings.update { s -> s.copy(moodReasons = s.moodReasons - r) }
        if (ui.value.mood?.reasons?.contains(r) == true) c.log.toggleReason(today, r)
    }

    fun seal(onSealed: () -> Unit) = viewModelScope.launch {
        c.log.seal(today)
        onSealed()
    }

    fun unseal() = viewModelScope.launch { c.log.unseal(today) }

    /** First view of an auto-done tile today gets one shimmer (M3). */
    fun shouldShimmer(a: AnchorUi): Boolean {
        if (!a.day.autoDone) return false
        return LogSession.shimmered.add(a.habit.id to today)
    }
}

/** Everything the Log shows, from the database. [manual] = the mode the user switched to, or null for the time of day. */
fun logUi(c: AppContainer, today: LocalDate, manual: Flow<LogMode?>): Flow<LogUi> {
    val monthStart = today.withDayOfMonth(1)
    val stripStart = today.minusDays(13)
    val anchorData = combine(c.habits.habits, c.habits.rows(today, today), c.week.standing(today)) { hs, rows, weekly ->
        hs.filter { it.activeInLog }.map { h -> anchorUi(c, today, h, rows.filter { it.habitId == h.id }, weekly[h.id]) }
    }
    return combine(
        anchorData,
        c.log.moods(minOf(monthStart, stripStart), today),
        c.log.sleep(today),
        c.settings.settings,
        manual,
    ) { anchors, moods, sleep, settings, chosen ->
        val byDate = moods.associateBy { it.date }
        val now = c.clock.now()
        val auto = LogModes.mode(
            now.toLocalTime(), sleepConfirmed = sleep?.confirmedAt != null,
            morningUntil = settings.logMorningUntil, eveningFrom = settings.logEveningFrom, dayStartMinutes = settings.dayStartMinutes,
        )
        val month = (0 until today.lengthOfMonth()).map { monthStart.plusDays(it.toLong()) }
            .associateWith { d -> byDate[d]?.toSky() ?: SkyDay(d, null, logged = false, sealed = false) }
        LogUi(
            loaded = true,
            today = today,
            mode = chosen ?: auto,
            anchors = anchors.filter { it.place == LogPlace.ANCHOR },
            also = anchors.filter { it.place == LogPlace.ALSO },
            mood = byDate[today],
            strip = (0..13).map { stripStart.plusDays(it.toLong()) }.map { d -> byDate[d]?.toSky() ?: SkyDay(d, null, false, false) },
            month = month,
            reasons = settings.moodReasons,
            loggedThisMonth = month.values.count { it.logged },
            cfHandleMissing = settings.codeforcesHandle.isBlank(),
        )
    }.flowOn(Dispatchers.Default)
}

val AnchorUi.place: LogPlace get() = LogPlace.of(weekly?.times, weekly?.session != null, day.done)

internal fun anchorUi(c: AppContainer, today: LocalDate, h: HabitEntity, rows: List<HabitCheckEntity>, weekly: RhythmToday? = null): AnchorUi {
    val day = AnchorStatus.days(rows.map { it.toRow() }, mapOf(h.id to h.target))[h.id to today] ?: AnchorStatus.Day(h.target)
    return AnchorUi(
        habit = h,
        day = day,
        manualAt = rows.firstOrNull { it.source == CheckSource.MANUAL }?.at?.let(c.clock::toLocal),
        autoAt = rows.firstOrNull { it.source == CheckSource.AUTO }?.at?.let(c.clock::toLocal),
        weekly = weekly,
    )
}
