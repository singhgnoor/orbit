package com.gurnoor.orbit.ui.courses

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.StudyPlanEntity
import com.gurnoor.orbit.data.StudyResult
import com.gurnoor.orbit.data.daySet
import com.gurnoor.orbit.data.daysMask
import com.gurnoor.orbit.data.range
import com.gurnoor.orbit.domain.Busy
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.DayRange
import com.gurnoor.orbit.domain.StudyRhythm
import com.gurnoor.orbit.domain.StudyRules
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.BackTitle
import com.gurnoor.orbit.ui.calendar.ColourSwatchRow
import com.gurnoor.orbit.ui.calendar.DateSheet
import com.gurnoor.orbit.ui.calendar.GentleNote
import com.gurnoor.orbit.ui.calendar.colourName
import com.gurnoor.orbit.ui.calendar.hm
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.classes.ClassSnack
import com.gurnoor.orbit.ui.classes.DayToggles
import com.gurnoor.orbit.ui.classes.LabelTile
import com.gurnoor.orbit.ui.classes.SwitchRow
import com.gurnoor.orbit.ui.classes.TimeGridSheet
import com.gurnoor.orbit.ui.classes.TimeTile
import com.gurnoor.orbit.ui.classes.dayShort
import com.gurnoor.orbit.ui.classes.weekdayDate
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What the page holds while it's open. Null colour = the usual focus colour. */
data class CourseForm(
    val name: String = "",
    val link: String = "",
    val minutesLeft: Int = 10 * 60,
    val days: Set<Int> = emptySet(),
    val start: LocalTime = LocalTime.of(19, 0),
    val sessionMin: Int = 60,
    val firstDay: LocalDate,
    val onDaysOff: Boolean = false,
    val colour: CalColour? = null,
    val reminder: Int? = 10,
) {
    val complete: Boolean get() = name.isNotBlank() && days.isNotEmpty()
    fun rhythm(now: LocalDateTime) = StudyRhythm(minutesLeft, now, firstDay, days, start, sessionMin, onDaysOff)
}

data class CourseContext(
    val saved: CourseForm?,
    val begun: Boolean,
    val usualColour: CalColour,
    val canWrite: Boolean,
    val off: List<DayRange>,
    val now: LocalDateTime,
)

class CoursePageViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    val editing = id != 0L
    var form by mutableStateOf(CourseForm(firstDay = c.clock.now().toLocalDate()))
        private set
    var context by mutableStateOf<CourseContext?>(null)
        private set
    var done by mutableStateOf(false)
        private set
    private var busy = false
    /** An empty name follows the pasted link until it's typed by hand. */
    private var nameFromLink = false

    init {
        viewModelScope.launch {
            val course = if (editing) c.study.courses.first().firstOrNull { it.plan.id == id } else null
            if (editing && course == null) { done = true; return@launch }
            val saved = course?.let { s ->
                val p = s.plan
                CourseForm(p.name, p.link.orEmpty(), s.minutesLeft, p.daySet, p.start, p.sessionMin, p.firstDay, p.onDaysOff, CalColour.ofKey(p.colorKey), p.reminderMin)
            }
            saved?.let { form = it }
            context = CourseContext(
                saved, course?.begun == true, ColourPicker.colourFor(ColorKind.FOCUS, c.settings.current().colourMap),
                c.calendarService.state.first().canWrite, c.db.calendar().daysOffOnce().map { it.range }, c.clock.now(),
            )
        }
    }

    fun change(f: CourseForm) {
        if (f.name != form.name) nameFromLink = false
        form = f
    }

    fun link(text: String) {
        val t = text.take(500)
        val name = if (form.name.isBlank() || nameFromLink) StudyRules.link(t)?.let(StudyRules::nameFrom) else null
        form = form.copy(link = t, name = name ?: form.name)
        if (name != null) nameFromLink = true
    }

    suspend fun busy(until: LocalDate): List<Busy> = c.study.busy(id, until)

    /** Saves in the app's scope, so leaving the page can't cut it short. A second tap does nothing. */
    fun save() {
        val f = form
        if (!f.complete) return
        run(if (editing) R.string.class_snack_saved else R.string.course_snack_added) {
            c.study.save(
                StudyPlanEntity(
                    id, f.name.trim(), StudyRules.link(f.link), f.minutesLeft, c.clock.now(), f.firstDay, daysMask(f.days), f.start, f.sessionMin,
                    f.onDaysOff, f.colour?.key, f.reminder,
                ),
            )
        }
    }

    fun remove() = run(R.string.course_snack_removed) { c.study.remove(id) }

    private fun run(message: Int, block: suspend () -> StudyResult?) {
        if (busy) return
        busy = true
        c.scope.launch {
            val canWrite = context?.canWrite == true
            block()?.let { r ->
                val text = if (message == R.string.course_snack_removed || (r.onCalendar && canWrite)) message else if (canWrite) R.string.class_snack_trouble else R.string.class_snack_local
                CourseSnack.state.value = ClassSnack.Msg(text) { c.study.undo(r.undo) }
            }
            done = true
        }
    }
}

private val LENGTHS = listOf(30, 45, 60, 90, 120)
private val HOURS = listOf(5, 10, 20, 40)

/** O2 · A course: hours left, days and a time become sessions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoursePage(vm: CoursePageViewModel, onClose: () -> Unit) {
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(vm.done) { if (vm.done) onClose() }
    val x = vm.context ?: return
    val form = vm.form
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val ctx = LocalContext.current
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    val sessions = remember(form.minutesLeft, form.firstDay, form.days, form.start, form.sessionMin, form.onDaysOff) { StudyRules.sessions(form.rhythm(x.now), x.off) }
    val until = sessions.lastOrNull()
    var busy by remember { mutableStateOf<List<Busy>>(emptyList()) }
    // A short pause, so tapping + five times asks the calendar once.
    LaunchedEffect(until) { if (until != null) { delay(200); busy = vm.busy(until) } }
    val clashes = remember(sessions, busy) { StudyRules.clashes(sessions, form.start, form.sessionMin, busy) }
    val free = remember(sessions, busy) { if (clashes == 0) null else StudyRules.freeStart(sessions, form.start, form.sessionMin, busy, x.now) }

    OrbitScreen(
        showMenu = false,
        bottom = {
            Text(courseSentence(form, sessions), style = OrbitTheme.type.caption, color = c.textSecondary)
            Spacer(Modifier.height(sp.xs))
            OrbitButton(
                stringResource(if (!x.canWrite) R.string.course_save_local else if (vm.editing) R.string.class_save_edit else R.string.class_save_new),
                { focus.clearFocus(); haptics.performHapticFeedback(HapticFeedbackType.Confirm); vm.save() },
                Modifier.fillMaxWidth(), enabled = form.complete && form != x.saved && (sessions.isNotEmpty() || vm.editing) && !vm.done,
            )
        },
    ) {
        item(key = "title") { BackTitle(stringResource(R.string.course_new_kicker), stringResource(if (vm.editing) R.string.course_edit_title else R.string.course_add), onClose) }
        item(key = "name") {
            Column {
                SectionHeader(stringResource(R.string.course_name_label))
                Spacer(Modifier.height(sp.xs))
                OrbitTextField(form.name, { vm.change(form.copy(name = it.take(60))) }, stringResource(R.string.course_name_hint), style = OrbitTheme.type.bodyLg, fill = c.bgCard, focusBorder = true, onDone = { focus.clearFocus() })
                Spacer(Modifier.height(sp.xs))
                OrbitTextField(form.link, vm::link, stringResource(R.string.course_link_hint), fill = c.bgCard, focusBorder = true, onDone = { focus.clearFocus() })
                val link = StudyRules.link(form.link)
                if (link != null && vm.editing) CalmLink(stringResource(R.string.course_link_open), {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
                if (link == null && form.link.isNotBlank()) {
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(R.string.course_link_odd), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
        }
        item(key = "hours") {
            Column {
                SectionHeader(stringResource(R.string.course_hours_label))
                Spacer(Modifier.height(sp.xs))
                OrbitCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        StepButton(OrbitIcons.Minus, stringResource(R.string.course_less)) { vm.change(form.copy(minutesLeft = StudyRules.step(form.minutesLeft, false))) }
                        Text(if (form.minutesLeft == 0) "0" else ctx.longDuration(form.minutesLeft.toLong()), style = OrbitTheme.type.titleLg, color = c.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        StepButton(OrbitIcons.Plus, stringResource(R.string.course_more)) { vm.change(form.copy(minutesLeft = StudyRules.step(form.minutesLeft, true))) }
                    }
                    Spacer(Modifier.height(sp.sm))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                        HOURS.forEach { h -> OrbitChip(ctx.longDuration(h * 60L), form.minutesLeft == h * 60, { vm.change(form.copy(minutesLeft = h * 60)) }) }
                    }
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(if (x.begun) R.string.course_hours_counted else R.string.course_hours_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
        }
        item(key = "when") {
            Column {
                SectionHeader(stringResource(R.string.course_when))
                Spacer(Modifier.height(sp.xs))
                OrbitCard(Modifier.fillMaxWidth()) {
                    DayToggles(form.days, { focus.clearFocus(); vm.change(form.copy(days = it.toSortedSet())) })
                    Spacer(Modifier.height(sp.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                        TimeTile(stringResource(R.string.class_start), form.start.minuteOfDay, { focus.clearFocus(); pickTime = true }, Modifier.weight(1f))
                        if (!x.begun) LabelTile(stringResource(R.string.course_first_day), weekdayDate(maxOf(form.firstDay, x.now.toLocalDate())), { focus.clearFocus(); pickDay = true }, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(sp.sm))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                        LENGTHS.forEach { m -> OrbitChip(ctx.longDuration(m.toLong()), form.sessionMin == m, { vm.change(form.copy(sessionMin = m)) }) }
                    }
                    SwitchRow(stringResource(R.string.course_days_off), form.onDaysOff) { vm.change(form.copy(onDaysOff = it)) }
                }
            }
        }
        if (clashes > 0) item(key = "clash") {
            GentleNote(
                pluralStringResource(R.plurals.course_clash, clashes, clashes, sessions.size),
                if (free != null) stringResource(R.string.course_clash_free, hm(free.minuteOfDay)) else stringResource(R.string.course_clash_keep),
                free?.let { stringResource(R.string.course_clash_use, hm(it.minuteOfDay)) },
                { free?.let { vm.change(form.copy(start = it)) } },
            )
        }
        item(key = "reminder") {
            Column {
                SectionHeader(stringResource(R.string.course_reminder))
                Spacer(Modifier.height(sp.xs))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                    listOf(null, 5, 10, 15).forEach { m ->
                        OrbitChip(if (m == null) stringResource(R.string.class_reminder_none) else stringResource(R.string.class_reminder_min, m), form.reminder == m, { vm.change(form.copy(reminder = m)) }, large = true)
                    }
                }
                Spacer(Modifier.height(sp.xs))
                Text(stringResource(R.string.class_reminder_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }
        item(key = "colour") {
            Column {
                SectionHeader(stringResource(R.string.class_colour))
                Spacer(Modifier.height(sp.xs))
                val names = CalColour.entries.associateWith { colourName(it) }
                val colour = form.colour ?: x.usualColour
                OrbitCard(Modifier.fillMaxWidth()) {
                    ColourSwatchRow(colour, { vm.change(form.copy(colour = it.takeIf { p -> p != x.usualColour })) }, { names.getValue(it) })
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(if (form.colour == null) R.string.course_colour_default else R.string.course_colour_picked, names.getValue(colour)), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
        }
        if (vm.editing) item(key = "remove") { CalmLink(stringResource(R.string.course_remove), { vm.remove() }, Modifier.fillMaxWidth()) }
    }

    if (pickTime) TimeGridSheet(stringResource(R.string.class_start), form.start.minuteOfDay, { pickTime = false }) { m ->
        vm.change(form.copy(start = LocalTime.of(m / 60 % 24, m % 60))); pickTime = false
    }
    if (pickDay) DateSheet(stringResource(R.string.course_first_day), maxOf(form.firstDay, x.now.toLocalDate()), { pickDay = false }, { vm.change(form.copy(firstDay = it)); pickDay = false }, notBefore = x.now.toLocalDate())
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) = Icon(
    icon, label, tint = OrbitTheme.colors.textPowder,
    modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable(role = Role.Button, onClick = onClick).padding(OrbitTheme.spacing.sm),
)

/** What the button will do, in words. */
@Composable
fun courseSentence(form: CourseForm, sessions: List<LocalDate>): String {
    if (form.name.isBlank()) return stringResource(R.string.class_need_name)
    if (form.days.isEmpty()) return stringResource(R.string.course_need_days)
    if (sessions.isEmpty()) return stringResource(R.string.course_need_hours)
    val names = form.days.sorted().map { dayShort(it) }
    val list = if (names.size == 1) names[0] else stringResource(R.string.class_and, names.dropLast(1).joinToString(", "), names.last())
    return pluralStringResource(R.plurals.course_sentence, sessions.size, sessions.size, LocalContext.current.longDuration(form.sessionMin.toLong()), list, weekdayDate(sessions.first()), weekdayDate(sessions.last()))
}
