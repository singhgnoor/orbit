package com.gurnoor.orbit.ui.screens.rhythms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.EverydayBlockEntity
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.data.IntentionEntity
import com.gurnoor.orbit.data.TreatEntity
import com.gurnoor.orbit.data.TreatRepository
import com.gurnoor.orbit.domain.DropPicker
import com.gurnoor.orbit.domain.IntentionCount
import com.gurnoor.orbit.domain.WeekPlanner
import com.gurnoor.orbit.ui.week.handOver
import com.gurnoor.orbit.ui.week.putRhythmAway
import com.gurnoor.orbit.ui.week.saveRhythm
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DayState { DONE, REST, OPEN, FUTURE }

data class HabitRow(val habit: HabitEntity, val week: List<Boolean>, val monthCount: Int, val checkedToday: Boolean)

data class TreatRow(val treat: TreatEntity, val cost: Int, val discounted: Boolean)

data class RhythmsUi(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val week: List<Pair<LocalDate, DayState>> = emptyList(),
    val weekNumber: Int = 0,
    val checkIns: Int = 0,
    val restDays: Int = 0,
    val restToday: Boolean = false,
    val habits: List<HabitRow> = emptyList(),
    val intention: IntentionEntity? = null,
    val intentionProgress: Int = 0,
    val rewardName: String? = null,
    val treats: List<TreatRow> = emptyList(),
    val spendable: Int = 0,
    /** Everyday blocks, to offer handing one over to a weekly rhythm (ORBIT_4_SPEC §3). */
    val everyday: List<EverydayBlockEntity> = emptyList(),
)

class RhythmsViewModel(private val c: AppContainer) : ViewModel() {
    private val today = c.clock.today()
    private val monday = TreatRepository.weekStart(today)
    private val sunday = monday.plusDays(6)
    private val monthStart = today.withDayOfMonth(1)
    private val from = minOf(monday, monthStart)

    private val habitData = combine(c.habits.habits, c.habits.checks(from, sunday), c.habits.restDays(monday, sunday)) { h, checks, rest ->
        Triple(h, checks, rest)
    }
    private val weekData = combine(c.treats.intention(monday), c.plans.plannedBetween(monday, sunday), c.treats.treats, c.treats.discounts(monday), c.xp.spendable) {
            intention, planned, treats, discounts, spendable ->
        WeekData(intention, planned, treats, discounts.mapNotNull { it.treatId }.toSet(), spendable)
    }

    private data class WeekData(val intention: IntentionEntity?, val planned: Int, val treats: List<TreatEntity>, val discounted: Set<Long>, val spendable: Int)

    val ui: StateFlow<RhythmsUi> = combine(habitData, weekData, c.db.shape().everyday()) { (habits, checks, rest), w, everyday ->
        val days = (0..6).map { monday.plusDays(it.toLong()) }
        val restSet = rest.map { it.date }.toSet()
        val checkedDays = checks.filter { !it.date.isBefore(monday) }.map { it.date }.toSet()
        val week = days.map { d ->
            d to when {
                d in restSet -> DayState.REST
                d in checkedDays -> DayState.DONE
                d.isAfter(today) -> DayState.FUTURE
                else -> DayState.OPEN
            }
        }
        val rows = habits.map { h ->
            val mine = checks.filter { it.habitId == h.id }.map { it.date }.toSet()
            HabitRow(
                habit = h,
                week = days.map { it in mine },
                monthCount = mine.count { !it.isBefore(monthStart) && !it.isAfter(today) },
                checkedToday = today in mine,
            )
        }
        RhythmsUi(
            loaded = true,
            today = today,
            week = week,
            weekNumber = today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            checkIns = checks.count { !it.date.isBefore(monday) && !it.date.isAfter(sunday) },
            restDays = restSet.size,
            restToday = today in restSet,
            habits = rows,
            intention = w.intention,
            intentionProgress = IntentionCount.of(w.intention?.habitId, monday, w.planned, checks.map { WeekPlanner.Done(it.habitId, it.date) }),
            rewardName = w.intention?.rewardTreatId?.let { id -> w.treats.firstOrNull { it.id == id }?.name },
            treats = w.treats.map { t ->
                val off = t.id in w.discounted
                TreatRow(t, if (off) DropPicker.discounted(t.cost) else t.cost, off)
            },
            spendable = w.spendable,
            everyday = everyday,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RhythmsUi())

    fun checkIn(h: HabitEntity) = viewModelScope.launch { c.habits.checkIn(h, today); OrbitWidgetUpdater.update(c.appContext) }
    fun toggleRest() = viewModelScope.launch { c.habits.setRestDay(today, !ui.value.restToday) }
    fun saveHabit(h: HabitEntity) = c.saveRhythm(h.copy(order = if (h.id == 0L) ui.value.habits.size else h.order))
    fun archiveHabit(h: HabitEntity) = c.putRhythmAway(h)
    fun handOver(b: EverydayBlockEntity) = c.handOver(b)
    fun undo(u: suspend () -> Unit) = c.scope.launch { u() }
    /** [habitId] = the rhythm it counts; null = the evenings that were planned. */
    fun saveIntention(text: String, target: Int, rewardId: Long?, habitId: Long?) = viewModelScope.launch {
        val words = text.trim().ifBlank { habitId?.let { c.db.habits().byId(it)?.name } ?: "plan most evenings" }
        c.treats.saveIntention(IntentionEntity(monday, words, target.coerceIn(1, 7), rewardId, habitId))
    }
    fun redeem(row: TreatRow) = viewModelScope.launch { c.treats.redeem(row.treat, row.cost) }
}
