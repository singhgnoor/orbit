package com.gurnoor.orbit.ui.courses

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CalendarState
import com.gurnoor.orbit.data.StudyCourse
import com.gurnoor.orbit.data.daySet
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.GentleNote
import com.gurnoor.orbit.ui.calendar.UndoSnackbar
import com.gurnoor.orbit.ui.calendar.hm
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.classes.CalendarOffNote
import com.gurnoor.orbit.ui.classes.ClassSnack
import com.gurnoor.orbit.ui.classes.dayShort
import com.gurnoor.orbit.ui.classes.weekdayDate
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.LocalTime

/** The line shown on Courses after something changed, also when it was changed on the course page. */
object CourseSnack {
    val state = MutableStateFlow<ClassSnack.Msg?>(null)
}

data class CoursesUi(val courses: List<StudyCourse>, val calendar: CalendarState, val now: LocalDateTime) {
    val pending: Boolean get() = courses.any { it.pending > 0 }
}

class CoursesViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<CoursesUi?> = combine(c.study.courses, c.calendarService.state) { list, cal -> CoursesUi(list, cal, c.clock.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() { c.calendarService.refreshAccess(); c.calendarService.resumeRemovals() }

    // Writes run in the app's scope: leaving the screen never stops one halfway.
    fun addMissing() = c.scope.launch {
        CourseSnack.state.value = ClassSnack.Msg(if (c.study.addMissing()) R.string.course_snack_added else R.string.class_snack_trouble, null)
    }
    fun undo(u: suspend () -> Unit) = c.scope.launch { u() }
}

val LocalTime.minuteOfDay: Int get() = hour * 60 + minute

/** O1 · Courses. */
@Composable
fun CoursesScreen(vm: CoursesViewModel, onAdd: () -> Unit, onOpen: (Long) -> Unit, onPickCalendar: () -> Unit) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val snack by CourseSnack.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    val ui = state ?: return
    OrbitScreen(
        bottom = {
            UndoSnackbar(
                snack?.let { stringResource(it.text) },
                onUndo = { snack?.undo?.let { vm.undo(it) }; CourseSnack.state.value = null },
                onTimeout = { CourseSnack.state.value = null }, showUndo = snack?.undo != null, inset = false,
            )
            OrbitButton(stringResource(R.string.course_add), onAdd, Modifier.fillMaxWidth())
        },
    ) {
        item(key = "title") { ScreenTitle(stringResource(R.string.course_kicker), stringResource(R.string.course_title)) }
        when {
            !ui.calendar.canRead || (!ui.calendar.fake && !ui.calendar.access.write) -> item(key = "note") { CalendarOffNote(stringResource(R.string.course_off_body), vm::refresh) }
            !ui.calendar.canWrite -> item(key = "note") {
                GentleNote(stringResource(R.string.class_no_calendar_title), stringResource(R.string.course_no_calendar_body), stringResource(R.string.class_no_calendar_action), onPickCalendar)
            }
            ui.pending -> item(key = "note") {
                GentleNote(stringResource(R.string.course_pending_title), stringResource(R.string.class_pending_body), stringResource(R.string.class_pending_action), { vm.addMissing() })
            }
        }
        item(key = "hero") { CoursesHero(ui.courses, ui.now) }
        if (ui.courses.isNotEmpty()) {
            item(key = "section") { SectionHeader(stringResource(R.string.course_section)) }
            ui.courses.forEach { s -> item(key = "c-${s.plan.id}") { CourseCard(s, ui.now) { onOpen(s.plan.id) } } }
        }
    }
}

/** The one powder hero: what the next seven days hold. */
@Composable
fun CoursesHero(courses: List<StudyCourse>, now: LocalDateTime) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val ctx = LocalContext.current
    val week = now.plusDays(7)
    val soon = courses.flatMap { s -> s.ahead(now).map { s to it.atTime(s.plan.start) } }.sortedBy { it.second }
    val inWeek = soon.filter { it.second < week }
    HeroCard(Modifier.fillMaxWidth()) {
        Kicker(stringResource(R.string.course_hero_kicker), color = c.textOnPowder)
        Spacer(Modifier.height(sp.sm))
        Text(
            when {
                courses.isEmpty() -> stringResource(R.string.course_hero_empty)
                inWeek.isEmpty() -> stringResource(R.string.course_hero_quiet)
                else -> pluralStringResource(R.plurals.course_hero_title, inWeek.size, inWeek.size, ctx.longDuration(inWeek.sumOf { it.first.plan.sessionMin }.toLong()))
            },
            style = OrbitTheme.type.titleMd, color = c.textOnPowder,
        )
        Spacer(Modifier.height(sp.xs))
        val next = soon.firstOrNull()
        Text(
            when {
                courses.isEmpty() -> stringResource(R.string.course_hero_empty_body)
                next == null -> stringResource(R.string.course_hero_done_body)
                else -> stringResource(R.string.course_hero_next, next.first.plan.name, weekdayDate(next.second.toLocalDate()), hm(next.first.plan.start.minuteOfDay))
            },
            style = OrbitTheme.type.caption, color = c.textOnPowder,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseCard(s: StudyCourse, now: LocalDateTime, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val cd = stringResource(R.string.class_edit_cd, s.plan.name)
    val last = s.ahead(now).lastOrNull()
    OrbitCard(Modifier.fillMaxWidth().semantics { contentDescription = cd }, onClick = onClick) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(OrbitTheme.sizes.calendarBar).fillMaxHeight().clip(OrbitTheme.shapes.pill).background(c.calendar.forKey(s.colour.key)!!))
            Spacer(Modifier.width(sp.sm))
            Column(verticalArrangement = Arrangement.spacedBy(sp.xxs)) {
                Text(s.plan.name, style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary)
                if (last != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
                    Text(s.plan.daySet.sorted().joinToString(" · ") { dayShort(it) }, style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                    val m = s.plan.start.minuteOfDay
                    Text(stringResource(R.string.class_time_line, hm(m), hm(m + s.plan.sessionMin)), style = OrbitTheme.type.monoNum, color = c.textPrimary)
                }
                Text(if (last == null) stringResource(R.string.course_done) else stringResource(R.string.course_until, weekdayDate(last)), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }
    }
}
