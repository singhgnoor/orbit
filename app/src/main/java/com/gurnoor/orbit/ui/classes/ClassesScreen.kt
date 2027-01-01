package com.gurnoor.orbit.ui.classes

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.gurnoor.orbit.data.DayOffEntity
import com.gurnoor.orbit.data.DayOffResult
import com.gurnoor.orbit.data.Subject
import com.gurnoor.orbit.data.Timetable
import com.gurnoor.orbit.data.range
import com.gurnoor.orbit.data.term
import com.gurnoor.orbit.domain.DayOffKind
import com.gurnoor.orbit.domain.DaysOff
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.DateSheet
import com.gurnoor.orbit.ui.calendar.GentleNote
import com.gurnoor.orbit.ui.calendar.UndoSnackbar
import com.gurnoor.orbit.ui.calendar.hm
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The line shown on Classes after something changed, also when it was changed on the class page. */
object ClassSnack {
    data class Msg(val text: Int, val undo: (suspend () -> Unit)?)
    val state = MutableStateFlow<Msg?>(null)
}

data class ClassesUi(val timetable: Timetable, val calendar: CalendarState, val reminder: Int?, val leaving: Int, val today: LocalDate, val daysOff: List<Pair<DayOffEntity, Int>>)

class ClassesViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<ClassesUi?> = combine(
        c.timetable.current, c.calendarService.state,
        c.settings.settings.map { it.classReminderMinutes to it.pendingRemovals.size }.distinctUntilChanged(),
        c.daysOff.upcoming,
    ) { tt, cal, (reminder, leaving), off ->
        // Each card counts the classes its own days hold.
        ClassesUi(tt, cal, reminder, leaving, c.clock.now().toLocalDate(), off.map { it to DaysOff.classesIn(it.range, tt.slots, tt.semester.term, emptyList()) })
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() { c.calendarService.refreshAccess(); c.calendarService.resumeRemovals() }

    // Writes run in the app's scope: leaving the screen never stops one halfway.
    fun setTerm(start: LocalDate, end: LocalDate) = c.scope.launch {
        val r = c.timetable.setTerm(start, end)
        ClassSnack.state.value = ClassSnack.Msg(if (r.onCalendar) R.string.class_snack_dates else R.string.class_snack_trouble, { c.timetable.undo(r.undo) })
    }

    fun addMissing() = c.scope.launch {
        ClassSnack.state.value = ClassSnack.Msg(if (c.timetable.addMissing() and c.daysOff.addMissing()) R.string.class_snack_added else R.string.class_snack_trouble, null)
    }

    fun setReminder(minutes: Int?) = c.scope.launch { if (!c.timetable.setReminder(minutes)) ClassSnack.state.value = ClassSnack.Msg(R.string.class_snack_trouble, null) }
    fun startNextTerm() = c.scope.launch { c.timetable.startNextTerm() }
    fun removeAll() = c.scope.launch { c.timetable.removeAll(); ClassSnack.state.value = ClassSnack.Msg(R.string.cal_snack_removed, null) }
    fun undo(u: suspend () -> Unit) = c.scope.launch { u() }

    // ---------- days off ----------

    /** The open sheet; kept here so turning the phone doesn't lose it. */
    var dayOff by mutableStateOf<DayOffForm?>(null)

    fun addDayOff(k: DayOffKind) { dayOff = DayOffForm(kind = k) }
    fun openDayOff(d: DayOffEntity) { dayOff = DayOffForm.of(d, c.clock.now().toLocalDate()) }

    suspend fun effect(f: DayOffForm): DayOffEffect? {
        val r = f.range ?: return null
        val tt = c.timetable.current.first()
        return DayOffEffect(DaysOff.classesIn(r, tt.slots, tt.semester.term, emptyList()), c.daysOff.blocks(r).size, c.study.sessionsIn(r))
    }

    fun saveDayOff() {
        val f = dayOff ?: return
        val row = f.toRow() ?: return
        dayOff = null
        report(if (f.id == 0L) R.string.off_snack_added else R.string.class_snack_saved) { c.daysOff.save(row, f.clearBlocks) }
    }

    fun removeDayOff() {
        val f = dayOff ?: return
        dayOff = null
        report(R.string.off_snack_removed) { c.daysOff.remove(f.id) }
    }

    private fun report(message: Int, block: suspend () -> DayOffResult?) = c.scope.launch {
        val canWrite = c.calendarService.state.first().canWrite
        val r = block() ?: return@launch
        ClassSnack.state.value = ClassSnack.Msg(
            if (!canWrite) R.string.class_snack_local else if (r.onCalendar) message else R.string.class_snack_trouble,
        ) { c.daysOff.undo(r.undo) }
    }
}

/** K1 · Classes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassesScreen(vm: ClassesViewModel, onAdd: () -> Unit, onOpen: (Long) -> Unit, onPickCalendar: () -> Unit) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val snack by ClassSnack.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    val ui = state ?: return
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val tt = ui.timetable
    var pickDate by rememberSaveable { mutableStateOf<Boolean?>(null) } // true = starts, false = ends
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    OrbitScreen(
        bottom = {
            UndoSnackbarInline(snack, onUndo = { vm.undo(it) })
            OrbitButton(
                stringResource(if (tt.ended) R.string.class_next_term else R.string.class_add),
                { if (tt.ended) vm.startNextTerm() else onAdd() }, Modifier.fillMaxWidth(),
            )
        },
    ) {
        item(key = "title") { ScreenTitle(stringResource(R.string.class_kicker), stringResource(R.string.class_title)) }
        item(key = "dates") {
            Row(horizontalArrangement = Arrangement.spacedBy(sp.sm)) {
                DateCard(stringResource(R.string.class_starts), tt.semester.startDate, Modifier.weight(1f)) { pickDate = true }
                DateCard(stringResource(R.string.class_ends), tt.semester.endDate, Modifier.weight(1f)) { pickDate = false }
            }
        }
        // One calm line at most, and only when it's true.
        when {
            tt.ended -> item(key = "note") { GentleNote(stringResource(R.string.class_ended_title), stringResource(R.string.class_ended_body), null, {}) }
            !ui.calendar.canRead || (!ui.calendar.fake && !ui.calendar.access.write) -> item(key = "note") { CalendarOffNote(stringResource(R.string.class_off_body), vm::refresh) }
            !ui.calendar.canWrite -> item(key = "note") {
                GentleNote(stringResource(R.string.class_no_calendar_title), stringResource(R.string.class_no_calendar_body), stringResource(R.string.class_no_calendar_action), onPickCalendar)
            }
            tt.pending > 0 -> item(key = "note") {
                GentleNote(pluralStringResource(R.plurals.class_pending_title, tt.pending, tt.pending), stringResource(R.string.class_pending_body), stringResource(R.string.class_pending_action), { vm.addMissing() })
            }
        }
        item(key = "hero") { WeekHero(tt.subjects) }
        if (tt.subjects.isNotEmpty()) {
            item(key = "subjects") { SectionHeader(stringResource(R.string.class_subjects)) }
            tt.subjects.forEach { s -> item(key = "s-${s.course.id}") { SubjectCard(s) { onOpen(s.course.id) } } }
        }
        if (!tt.ended) item(key = "daysOff") { DaysOffSection(ui.daysOff, vm::addDayOff, vm::openDayOff) }
        if (tt.subjects.isNotEmpty()) {
            item(key = "reminder") {
                Column {
                    SectionHeader(stringResource(R.string.class_reminder))
                    Spacer(Modifier.height(sp.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                        listOf(null, 5, 10, 15).forEach { m ->
                            OrbitChip(if (m == null) stringResource(R.string.class_reminder_none) else stringResource(R.string.class_reminder_min, m), ui.reminder == m, { vm.setReminder(m) }, large = true)
                        }
                    }
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(R.string.class_reminder_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
            item(key = "remove") { CalmLink(stringResource(R.string.class_remove_all), { confirmRemove = true }, Modifier.fillMaxWidth()) }
        }
        if (ui.leaving > 0) item(key = "leaving") {
            Text(stringResource(R.string.cal_settings_removing, ui.leaving), style = OrbitTheme.type.caption, color = c.textSecondary)
        }
    }

    pickDate?.let { start ->
        DateSheet(
            title = stringResource(if (start) R.string.class_first_day else R.string.class_last_day),
            selected = if (start) tt.semester.startDate else tt.semester.endDate,
            onDismiss = { pickDate = null },
            onPick = { d ->
                pickDate = null
                val (s, e) = tt.semester.startDate to tt.semester.endDate
                // A start past the end takes the end along, so the term keeps its length.
                if (start) vm.setTerm(d, if (d.isAfter(e)) d.plusDays(e.toEpochDay() - s.toEpochDay()) else e) else vm.setTerm(s, d)
            },
            notBefore = if (start) null else tt.semester.startDate,
        )
    }
    vm.dayOff?.let { f ->
        DayOffSheet(f, ui.today, rememberEffect(f, vm::effect), { vm.dayOff = it }, vm::saveDayOff, vm::removeDayOff, { vm.dayOff = null })
    }
    if (confirmRemove) OrbitSheet(onDismiss = { confirmRemove = false }) {
        Text(stringResource(R.string.cal_remove_all_title), style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Spacer(Modifier.height(sp.xs))
        Text(stringResource(R.string.cal_remove_all_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
        Spacer(Modifier.height(sp.lg))
        OrbitButton(stringResource(R.string.cal_remove_all_yes), { confirmRemove = false; vm.removeAll() }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        CalmLink(stringResource(R.string.cal_remove_all_keep), { confirmRemove = false }, Modifier.fillMaxWidth())
    }
}

/** Above the button, not over it. */
@Composable
private fun UndoSnackbarInline(snack: ClassSnack.Msg?, onUndo: (suspend () -> Unit) -> Unit) = UndoSnackbar(
    snack?.let { stringResource(it.text) },
    onUndo = { snack?.undo?.let(onUndo); ClassSnack.state.value = null },
    onTimeout = { ClassSnack.state.value = null },
    showUndo = snack?.undo != null,
    inset = false,
)

@Composable
fun CalendarOffNote(body: String, onAnswered: () -> Unit) {
    val ctx = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        onAnswered()
        // Declined for good: Android won't ask again, so the second tap opens Orbit's settings page.
        if (asked && res.values.any { !it }) runCatching {
            ctx.startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        asked = true
    }
    GentleNote(stringResource(R.string.class_off_title), body, stringResource(R.string.class_off_action), {
        ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    })
}

@Composable
private fun DateCard(label: String, date: LocalDate, modifier: Modifier, onClick: () -> Unit) {
    OrbitCard(modifier, onClick = onClick) {
        Text(label, style = OrbitTheme.type.labelCaps, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text("${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${shortDay(date)}", style = OrbitTheme.type.bodyLg, color = OrbitTheme.colors.textPrimary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectCard(s: Subject, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val cd = stringResource(R.string.class_edit_cd, s.title)
    OrbitCard(Modifier.fillMaxWidth().semantics { contentDescription = cd }, onClick = onClick) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(OrbitTheme.sizes.calendarBar).fillMaxHeight().clip(OrbitTheme.shapes.pill).background(c.calendar.forKey(s.colour.key)!!))
            Spacer(Modifier.width(OrbitTheme.spacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xxs)) {
                Text(s.title, style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary)
                s.times.forEach { t ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                        Text(t.days.joinToString(" · ") { dayShort(it) }, style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                        Text(stringResource(R.string.class_time_line, hm(t.startMin), hm(t.startMin + t.minutes)), style = OrbitTheme.type.monoNum, color = c.textPrimary)
                        if (t.room.isNotBlank()) Text(t.room, style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                    }
                }
            }
        }
    }
}
