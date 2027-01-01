package com.gurnoor.orbit.ui.classes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.ClassResult
import com.gurnoor.orbit.data.CourseEntity
import com.gurnoor.orbit.data.Timetable
import com.gurnoor.orbit.data.term
import com.gurnoor.orbit.data.title
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ClassRules
import com.gurnoor.orbit.domain.ClassSlot
import com.gurnoor.orbit.domain.ClassTime
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.BackTitle
import com.gurnoor.orbit.ui.calendar.ColourSwatchRow
import com.gurnoor.orbit.ui.calendar.GentleNote
import com.gurnoor.orbit.ui.calendar.colourName
import com.gurnoor.orbit.ui.calendar.hm
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.LocalTime

/** What the page holds while it's open. Null colour = the usual class colour. */
data class ClassForm(val title: String = "", val times: List<ClassTime> = emptyList(), val colour: CalColour? = null) {
    val named: Boolean get() = title.isNotBlank()
    val complete: Boolean get() = named && times.isNotEmpty() && times.all { it.days.isNotEmpty() }
}

/** The rest the page needs, read once when it opens. */
data class ClassContext(
    val timetable: Timetable,
    val others: List<Pair<String, ClassSlot>>,
    val saved: ClassForm?,
    val hasMet: Boolean,
    val usualColour: CalColour,
    val canWrite: Boolean,
    val now: LocalDateTime,
)

class ClassPageViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    val editing = id != 0L
    var form by mutableStateOf(ClassForm())
        private set
    var context by mutableStateOf<ClassContext?>(null)
        private set
    /** True once it's saved, or when the class is already gone: the page closes. */
    var done by mutableStateOf(false)
        private set
    private var course = CourseEntity(semesterId = 0, code = "")
    private var busy = false

    init {
        viewModelScope.launch {
            val tt = c.timetable.current.first()
            val subject = if (editing) c.timetable.subject(id) else null
            if (editing && subject == null) { done = true; return@launch }
            val saved = subject?.let { ClassForm(it.title, it.times, CalColour.ofKey(it.course.colorKey)) }
            subject?.let { course = it.course }
            // Classes in one timetable tend to be equally long, so start from the usual length.
            val usual = tt.slots.groupingBy { it.minutes }.eachCount().maxByOrNull { it.value }?.key ?: 60
            form = saved?.takeIf { it.times.isNotEmpty() } ?: ClassForm(saved?.title.orEmpty(), listOf(ClassTime(emptySet(), 9 * 60, usual)), saved?.colour)
            context = ClassContext(
                timetable = tt,
                others = tt.subjects.filter { it.course.id != id }.flatMap { s -> s.slots.map { s.title to it } },
                saved = saved,
                hasMet = editing && c.timetable.hasMet(id),
                usualColour = ColourPicker.colourFor(ColorKind.CLASS, c.settings.current().colourMap),
                canWrite = c.calendarService.state.first().canWrite,
                now = c.clock.now(),
            )
        }
    }

    fun change(f: ClassForm) { form = f }

    /** Saves in the app's scope, so leaving the page can't cut it short. A second tap does nothing. */
    fun save() {
        val f = form
        if (busy || !f.complete) return
        val title = f.title.trim()
        val named = if (title == course.title) course else course.copy(code = "", name = title)
        run(if (editing) R.string.class_snack_saved else R.string.class_snack_added) { c.timetable.save(named.copy(colorKey = f.colour?.key), f.times) }
    }

    fun drop(wholeTerm: Boolean) = run(R.string.class_snack_dropped) { c.timetable.drop(id, wholeTerm) }

    private fun run(message: Int, block: suspend () -> ClassResult?) {
        if (busy) return
        busy = true
        c.scope.launch {
            val canWrite = context?.canWrite == true
            block()?.let { r ->
                val text = when { r.onCalendar && canWrite -> message; canWrite -> R.string.class_snack_trouble; message == R.string.class_snack_dropped -> message; else -> R.string.class_snack_local }
                ClassSnack.state.value = ClassSnack.Msg(text, r.undo)
            }
            done = true
        }
    }
}

private val LENGTHS = listOf(50, 60, 90, 120, 180)

/** K2 · A class: name it, tap the days, set the time, add it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassPage(vm: ClassPageViewModel, onClose: () -> Unit) {
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(vm.done) { if (vm.done) onClose() }
    val x = vm.context ?: return
    val form = vm.form
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val ctx = LocalContext.current
    /** Which time is being picked: index × 2, plus 1 for the end. */
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    var askDrop by rememberSaveable { mutableStateOf(false) }
    fun edit(i: Int, t: ClassTime) = vm.change(form.copy(times = form.times.toMutableList().also { it[i] = t }))

    OrbitScreen(
        showMenu = false,
        bottom = {
            Text(sentence(x, form), style = OrbitTheme.type.caption, color = c.textSecondary)
            Spacer(Modifier.height(sp.xs))
            OrbitButton(
                stringResource(if (!x.canWrite) R.string.class_save_local else if (vm.editing) R.string.class_save_edit else R.string.class_save_new),
                { focus.clearFocus(); haptics.performHapticFeedback(HapticFeedbackType.Confirm); vm.save() },
                Modifier.fillMaxWidth(), enabled = form.complete && form != x.saved && !vm.done,
            )
        },
    ) {
        item(key = "title") { BackTitle(stringResource(R.string.class_new_kicker), stringResource(if (vm.editing) R.string.class_edit_title else R.string.class_new_title), onClose) }
        item(key = "name") {
            Column {
                SectionHeader(stringResource(R.string.class_name_label))
                Spacer(Modifier.height(sp.xs))
                OrbitTextField(
                    form.title, { vm.change(form.copy(title = it.take(60))) }, stringResource(R.string.class_name_hint),
                    style = OrbitTheme.type.bodyLg, fill = c.bgCard, focusBorder = true, onDone = { focus.clearFocus() },
                )
            }
        }
        form.times.forEachIndexed { i, t ->
            item(key = "time-$i") {
                Column {
                    SectionHeader(
                        if (form.times.size == 1) stringResource(R.string.class_when) else stringResource(R.string.class_when_n, i + 1),
                        action = if (form.times.size > 1) stringResource(R.string.class_time_remove) else null,
                        onAction = { vm.change(form.copy(times = form.times.filterIndexed { n, _ -> n != i })) },
                    )
                    Spacer(Modifier.height(sp.xs))
                    OrbitCard(Modifier.fillMaxWidth()) {
                        DayToggles(t.days, { focus.clearFocus(); edit(i, t.copy(days = it.toSortedSet())) })
                        Spacer(Modifier.height(sp.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(sp.xs)) {
                            TimeTile(stringResource(R.string.class_start), t.startMin, { focus.clearFocus(); picking = i * 2 }, Modifier.weight(1f))
                            TimeTile(stringResource(R.string.class_end), t.startMin + t.minutes, { focus.clearFocus(); picking = i * 2 + 1 }, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(sp.sm))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                            LENGTHS.forEach { m -> OrbitChip(ctx.longDuration(m.toLong()), t.minutes == m, { edit(i, t.copy(minutes = m)) }) }
                        }
                        Spacer(Modifier.height(sp.sm))
                        OrbitTextField(t.room, { edit(i, t.copy(room = it.take(40))) }, stringResource(R.string.class_room_hint), focusBorder = true, onDone = { focus.clearFocus() })
                    }
                }
            }
        }
        item(key = "another") {
            Box(
                Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.lg)
                    .dashedBorder(c.accentPowder, OrbitTheme.sizes.hairline, sp.md, OrbitTheme.sizes.dashOn, OrbitTheme.sizes.dashOff)
                    .clickable(role = Role.Button) {
                        focus.clearFocus()
                        vm.change(form.copy(times = form.times + form.times.last().copy(days = emptySet(), room = "")))
                    }
                    .padding(sp.sm),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.class_another), style = OrbitTheme.type.bodyStrong, color = c.textPowder) }
        }
        ClassRules.clash(form.times, x.others)?.let { (title, s) ->
            item(key = "clash") {
                GentleNote(stringResource(R.string.class_clash_title, title, dayShort(s.day), hm(s.startMin), hm(s.startMin + s.minutes)), stringResource(R.string.class_clash_body), null, {})
            }
        }
        item(key = "colour") {
            Column {
                SectionHeader(stringResource(R.string.class_colour))
                Spacer(Modifier.height(sp.xs))
                val names = CalColour.entries.associateWith { colourName(it) }
                val colour = form.colour ?: x.usualColour
                OrbitCard(Modifier.fillMaxWidth()) {
                    // Picking the usual colour goes back to following Settings.
                    ColourSwatchRow(colour, { vm.change(form.copy(colour = it.takeIf { p -> p != x.usualColour })) }, { names.getValue(it) })
                    Spacer(Modifier.height(sp.xs))
                    Text(stringResource(if (form.colour == null) R.string.class_colour_default else R.string.class_colour_picked, names.getValue(colour)), style = OrbitTheme.type.caption, color = c.textSecondary)
                }
            }
        }
        if (vm.editing) item(key = "drop") {
            CalmLink(stringResource(R.string.class_drop), { if (x.hasMet) askDrop = true else vm.drop(wholeTerm = true) }, Modifier.fillMaxWidth())
        }
    }

    picking?.let { p ->
        val i = p / 2
        val t = form.times.getOrNull(i) ?: return@let
        val end = p % 2 == 1
        TimeGridSheet(
            stringResource(if (end) R.string.class_end else R.string.class_start), if (end) (t.startMin + t.minutes) % 1440 else t.startMin,
            onDismiss = { picking = null },
            onSave = { m -> edit(i, if (end) ClassRules.withEnd(t, m) else t.copy(startMin = m)); picking = null },
        )
    }
    if (askDrop) OrbitSheet(onDismiss = { askDrop = false }) {
        Text(stringResource(R.string.class_drop_title), style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Spacer(Modifier.height(sp.xs))
        Text(stringResource(R.string.class_drop_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
        Spacer(Modifier.height(sp.lg))
        OrbitButton(stringResource(R.string.class_drop_today), { askDrop = false; vm.drop(wholeTerm = false) }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        Spacer(Modifier.height(sp.xs))
        OrbitButton(stringResource(R.string.class_drop_term), { askDrop = false; vm.drop(wholeTerm = true) }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        CalmLink(stringResource(R.string.class_drop_keep), { askDrop = false }, Modifier.fillMaxWidth())
    }
}

/** What the button will do, in words: "Every Mon, Wed and Fri, from 4 Jan until 30 Apr." */
@Composable
private fun sentence(x: ClassContext, form: ClassForm): String {
    if (!form.named) return stringResource(R.string.class_need_name)
    if (form.times.any { it.days.isEmpty() }) return stringResource(R.string.class_need_days)
    val term = x.timetable.semester.term
    val today = x.now.toLocalDate()
    val days = form.times.flatMap { it.days }.distinct().sorted()
    val from = maxOf(term.start, today)
    if (days.none { ClassSlot(0, it, LocalTime.NOON, 60, from = from).meets(term) }) return stringResource(R.string.class_sentence_none)
    val names = days.map { dayShort(it) }
    val list = if (names.size == 1) names[0] else stringResource(R.string.class_and, names.dropLast(1).joinToString(", "), names.last())
    val line = stringResource(R.string.class_sentence, list, if (term.start.isAfter(today)) shortDay(term.start) else stringResource(R.string.class_sentence_today), shortDay(term.end))
    return if (x.hasMet && form.times != x.saved?.times) line + " " + stringResource(R.string.class_past_kept) else line
}
