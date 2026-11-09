package com.gurnoor.orbit.ui.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CourseEntity
import com.gurnoor.orbit.data.CourseSlotEntity
import com.gurnoor.orbit.data.Timetable
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.dashedBorder
import com.gurnoor.orbit.ui.screens.settings.TimeSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

class SetUpWeekViewModel(private val c: AppContainer) : ViewModel() {
    val timetable: StateFlow<Timetable?> = c.timetable.current.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init { viewModelScope.launch { c.timetable.ensureSemester() } }

    fun setDates(start: LocalDate, end: LocalDate) = viewModelScope.launch { c.timetable.setDates(start, end) }
    fun saveCourse(course: CourseEntity) = viewModelScope.launch { c.timetable.saveCourse(course) }
    fun deleteCourse(id: Long) = viewModelScope.launch { c.timetable.deleteCourse(id) }
    fun saveSlot(slot: CourseSlotEntity) = viewModelScope.launch { c.timetable.saveSlot(slot) }
    fun deleteSlot(id: Long) = viewModelScope.launch { c.timetable.deleteSlot(id) }

    /** Writes the weekly events; [onDone] gets the ledger ids for Undo. */
    fun write(onDone: (List<Long>) -> Unit) = viewModelScope.launch { onDone(c.timetable.write()) }
    fun undo(ids: List<Long>) = c.scope.launch { c.timetable.undoWrite(ids) }
}

private fun dayShort(d: Int) = DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
private fun hoursLabel(min: Int): String = if (min % 60 == 0) "${min / 60}h" else "${min / 60}h ${min % 60}m"

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SetUpWeekScreen(tt: Timetable?, vm: SetUpWeekViewModel, onBack: () -> Unit, onWritten: (List<Long>) -> Unit) {
    val c = OrbitTheme.colors
    val classColour = c.calendar.forKey(ColourPicker.colourFor(ColorKind.CLASS).key)!!
    var editCourse by remember { mutableStateOf<CourseEntity?>(null) }
    var editSlot by remember { mutableStateOf<CourseSlotEntity?>(null) }
    var pickDate by remember { mutableStateOf<Boolean?>(null) } // true = start, false = end
    var writing by remember { mutableStateOf(false) }
    val sem = tt?.semester
    val slots = tt?.slots.orEmpty()
    val courses = tt?.courses.orEmpty()

    OrbitScreen(
        bottom = {
            val n = slots.size
            OrbitButton(
                if (tt?.isWritten == true) stringResource(R.string.cal_week_primary_save) else stringResource(R.string.cal_week_primary, n),
                onClick = { if (!writing && n > 0) { writing = true; vm.write { ids -> writing = false; onWritten(ids) } } },
                modifier = Modifier.fillMaxWidth(),
                enabled = n > 0 && !writing && (tt?.isWritten != true || tt.pending),
            )
            if (sem != null) {
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(
                    stringResource(R.string.cal_week_caption, "${sem.endDate.dayOfMonth} ${sem.endDate.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"),
                    style = OrbitTheme.type.caption, color = c.textSecondary,
                )
            }
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
        },
    ) {
        item(key = "title") { BackTitle(stringResource(R.string.cal_week_kicker), stringResource(R.string.cal_week_title), onBack) }
        if (sem != null) item(key = "dates") {
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                DateCard(stringResource(R.string.cal_week_starts), sem.startDate, Modifier.weight(1f)) { pickDate = true }
                DateCard(stringResource(R.string.cal_week_ends), sem.endDate, Modifier.weight(1f)) { pickDate = false }
            }
        }
        item(key = "hero") { WeekHero(slots, courses, tt?.totalMinutes ?: 0, classColour) }
        item(key = "courses-header") {
            SectionHeader(stringResource(R.string.cal_week_courses, courses.size), action = stringResource(R.string.cal_week_add_course), onAction = {
                editCourse = CourseEntity(semesterId = sem?.id ?: 0, code = "")
            })
        }
        if (courses.isEmpty()) item(key = "empty") {
            Text(stringResource(R.string.cal_week_empty), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
        }
        courses.forEach { course ->
            item(key = "course-${course.id}") {
                OrbitCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.clickable(role = Role.Button) { editCourse = course }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(OrbitTheme.sizes.calendarBar).height(OrbitTheme.spacing.xxxl - OrbitTheme.spacing.xs).background(classColour))
                        Spacer(Modifier.width(OrbitTheme.spacing.sm))
                        Column {
                            Text(listOf(course.code, course.name).filter { it.isNotBlank() }.joinToString(" · "), style = OrbitTheme.type.bodyLg, color = c.textPrimary)
                            course.room?.takeIf { it.isNotBlank() }?.let { Text(it, style = OrbitTheme.type.caption, color = c.textSecondary) }
                        }
                    }
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                        slots.filter { it.courseId == course.id }.forEach { slot ->
                            val label = "${dayShort(slot.dayOfWeek)} ${hm(slot.start.hour * 60 + slot.start.minute)}" +
                                if (slot.durationMin != 60) " · ${hoursLabel(slot.durationMin)}" else ""
                            Text(
                                label, style = OrbitTheme.type.mono11.copy(fontSize = OrbitTheme.type.monoNum.fontSize), color = c.textPrimary,
                                modifier = Modifier.clip(OrbitTheme.shapes.pill).background(c.bgCardRaised)
                                    .combinedClickable(role = Role.Button, onClick = { editSlot = slot }, onLongClick = { vm.deleteSlot(slot.id) })
                                    .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xs),
                            )
                        }
                        Text(
                            stringResource(R.string.cal_week_add_slot), style = OrbitTheme.type.label11, color = c.textPowder,
                            modifier = Modifier.clip(OrbitTheme.shapes.pill)
                                .dashedBorder(c.accentPowder, OrbitTheme.sizes.hairline, OrbitTheme.spacing.md, OrbitTheme.sizes.dashOn, OrbitTheme.sizes.dashOff)
                                .clickable(role = Role.Button) { editSlot = CourseSlotEntity(courseId = course.id, dayOfWeek = 1, start = LocalTime.of(9, 0), durationMin = 60) }
                                .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xs),
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(OrbitTheme.spacing.md)) }
    }

    editCourse?.let { course -> CourseSheet(course, onDismiss = { editCourse = null }, onSave = { vm.saveCourse(it); editCourse = null }, onDelete = { vm.deleteCourse(course.id); editCourse = null }) }
    editSlot?.let { slot -> SlotSheet(slot, onDismiss = { editSlot = null }, onSave = { vm.saveSlot(it); editSlot = null }, onDelete = { vm.deleteSlot(slot.id); editSlot = null }) }
    pickDate?.let { start ->
        val current = if (start) sem?.startDate else sem?.endDate
        DateSheet(
            title = stringResource(if (start) R.string.cal_week_starts else R.string.cal_week_ends),
            selected = current ?: LocalDate.now(),
            onDismiss = { pickDate = null },
            onPick = { d ->
                sem?.let { if (start) vm.setDates(d, it.endDate) else vm.setDates(it.startDate, d) }
                pickDate = null
            },
        )
    }
}

@Composable
private fun DateCard(label: String, date: LocalDate, modifier: Modifier, onClick: () -> Unit) {
    OrbitCard(modifier, onClick = onClick) {
        Text(label, style = OrbitTheme.type.labelCaps, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(
            "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}",
            style = OrbitTheme.type.bodyLg, color = OrbitTheme.colors.textPrimary,
        )
    }
}

/** The one powder hero (C6): "YOUR WEEK", the totals, and a Mon–Sat 09–18 grid of mini blocks. */
@Composable
private fun WeekHero(slots: List<CourseSlotEntity>, courses: List<CourseEntity>, totalMinutes: Int, classColour: androidx.compose.ui.graphics.Color) {
    val c = OrbitTheme.colors
    val hours = (totalMinutes + 30) / 60
    HeroCard(Modifier.fillMaxWidth()) {
        Kicker(stringResource(R.string.cal_week_hero_kicker), color = c.textOnPowder)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(stringResource(R.string.cal_week_hero_title, slots.size, stringResource(R.string.cal_dur_h, hours)), style = OrbitTheme.type.titleMd, color = c.textOnPowder)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(stringResource(R.string.cal_week_hero_body), style = OrbitTheme.type.caption, color = c.textOnPowder)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        val codes = courses.associate { it.id to it.code }
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs - OrbitTheme.spacing.xxs / 2)) {
            (1..6).forEach { day ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(DayOfWeek.of(day).getDisplayName(TextStyle.NARROW, Locale.ENGLISH), style = OrbitTheme.type.label11, color = c.textOnPowder)
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().height(OrbitTheme.sizes.weekGridHeight).clip(OrbitTheme.shapes.sm)
                            .background(c.bgCard.copy(alpha = 0.35f)),
                    ) {
                        val perMin = maxHeight / (9 * 60f)
                        slots.filter { it.dayOfWeek == day }.forEach { s ->
                            val startMin = (s.start.hour * 60 + s.start.minute - 9 * 60).coerceIn(0, 9 * 60)
                            val len = s.durationMin.coerceAtMost(9 * 60 - startMin)
                            Row(
                                Modifier.offset(y = perMin * startMin).fillMaxWidth().height(maxOf(perMin * len, OrbitTheme.spacing.md))
                                    .padding(horizontal = OrbitTheme.spacing.xxs / 2, vertical = OrbitTheme.sizes.hairline)
                                    .clip(OrbitTheme.shapes.xs).background(c.bgCard)
                                    .semantics { contentDescription = "${codes[s.courseId]} ${dayShort(day)} ${s.start}" },
                            ) {
                                Box(Modifier.width(OrbitTheme.sizes.weekMiniBar).fillMaxHeight().background(classColour))
                                Text(
                                    codes[s.courseId].orEmpty(), style = OrbitTheme.type.label9, color = c.textPrimary, maxLines = 1,
                                    overflow = TextOverflow.Clip, modifier = Modifier.padding(start = OrbitTheme.spacing.xxs / 2, top = OrbitTheme.sizes.hairline),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseSheet(course: CourseEntity, onDismiss: () -> Unit, onSave: (CourseEntity) -> Unit, onDelete: () -> Unit) {
    var code by rememberSaveable { mutableStateOf(course.code) }
    var name by rememberSaveable { mutableStateOf(course.name) }
    var room by rememberSaveable { mutableStateOf(course.room.orEmpty()) }
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.cal_week_course_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(code, { code = it.take(12) }, stringResource(R.string.cal_week_course_code), focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        OrbitTextField(name, { name = it.take(48) }, stringResource(R.string.cal_week_course_name), focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        OrbitTextField(room, { room = it.take(24) }, stringResource(R.string.cal_week_course_room), focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(stringResource(R.string.cal_week_course_save), {
            if (code.isNotBlank()) onSave(course.copy(code = code.trim().uppercase(), name = name.trim(), room = room.trim().ifBlank { null }))
        }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised, enabled = code.isNotBlank())
        if (course.id != 0L) CalmLink(stringResource(R.string.cal_week_course_delete), onDelete, Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotSheet(slot: CourseSlotEntity, onDismiss: () -> Unit, onSave: (CourseSlotEntity) -> Unit, onDelete: () -> Unit) {
    var day by rememberSaveable { mutableStateOf(slot.dayOfWeek) }
    var start by rememberSaveable { mutableStateOf(slot.start.hour * 60 + slot.start.minute) }
    var len by rememberSaveable { mutableStateOf(slot.durationMin) }
    var pickTime by remember { mutableStateOf(false) }
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.cal_week_slot_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            (1..7).forEach { d -> OrbitChip(dayShort(d), day == d, { day = d }) }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                hm(start), style = OrbitTheme.type.monoMd, color = OrbitTheme.colors.textPrimary,
                modifier = Modifier.clip(OrbitTheme.shapes.md).background(OrbitTheme.colors.bgCardRaised).clickable(role = Role.Button) { pickTime = true }
                    .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
            )
            Spacer(Modifier.width(OrbitTheme.spacing.md))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                listOf(60, 90, 120, 180).forEach { m -> OrbitChip(hoursLabel(m), len == m, { len = m }) }
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(stringResource(R.string.cal_week_slot_save), {
            onSave(slot.copy(dayOfWeek = day, start = LocalTime.of(start / 60 % 24, start % 60), durationMin = len))
        }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
        if (slot.id != 0L) CalmLink(stringResource(R.string.cal_week_slot_delete), onDelete, Modifier.fillMaxWidth())
    }
    if (pickTime) TimeSheet(stringResource(R.string.cal_pick_time), start, onDismiss = { pickTime = false }, onSave = { start = it; pickTime = false }, stepMinutes = 15)
}

/** An OrbitTheme month picker for semester dates: ‹ Month › and a calm 7-column grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DateSheet(title: String, selected: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    val c = OrbitTheme.colors
    OrbitSheet(onDismiss = onDismiss) {
        Text(title, style = OrbitTheme.type.titleMd, color = c.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(OrbitIcons.ArrowLeft, null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable(role = Role.Button) { month = month.minusMonths(1) }.padding(OrbitTheme.spacing.sm))
            Text(
                "${month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${month.year}",
                style = OrbitTheme.type.bodyEmphasis, color = c.textPrimary, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Icon(OrbitIcons.ArrowRight, null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.pill).clickable(role = Role.Button) { month = month.plusMonths(1) }.padding(OrbitTheme.spacing.sm))
        }
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).height(OrbitTheme.sizes.touchTarget), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val sel = d == selected
                            Text(
                                "${d.dayOfMonth}", style = OrbitTheme.type.bodyMd, color = if (sel) c.textPowder else c.textPrimary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.size(OrbitTheme.sizes.touchTarget - OrbitTheme.spacing.xs).clip(OrbitTheme.shapes.pill)
                                    .background(if (sel) c.accentPowderWash else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable(role = Role.Button) { onPick(d) }
                                    .padding(top = OrbitTheme.spacing.sm),
                            )
                        }
                    }
                }
            }
        }
    }
}
