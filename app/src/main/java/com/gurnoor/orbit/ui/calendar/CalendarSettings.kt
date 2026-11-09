package com.gurnoor.orbit.ui.calendar

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CalendarAccess
import com.gurnoor.orbit.data.CalendarSource
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.data.Timetable
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ColorKind
import com.gurnoor.orbit.domain.ColourPicker
import com.gurnoor.orbit.domain.Division
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.IconTile
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.screens.settings.GroupDivider
import com.gurnoor.orbit.ui.screens.settings.OrbitSwitch
import com.gurnoor.orbit.ui.screens.settings.SettingsGroup
import com.gurnoor.orbit.ui.screens.settings.SettingsRow
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.format.TextStyle
import java.util.Locale

data class CalendarSettingsUi(
    val access: CalendarAccess = CalendarAccess(false, false),
    val settings: Settings = Settings(),
    val calendars: List<CalendarSource> = emptyList(),
    val visible: Set<Long> = emptySet(),
    val orbit: CalendarSource? = null,
    val timetable: Timetable? = null,
    val loaded: Boolean = false,
) {
    val granted: Boolean get() = settings.useFakeCalendar || (access.read && access.write)
}

class CalendarSettingsViewModel(private val c: AppContainer) : ViewModel() {
    private val cals = MutableStateFlow<Triple<List<CalendarSource>, Set<Long>, CalendarSource?>>(Triple(emptyList(), emptySet(), null))
    private val loaded = MutableStateFlow(false)

    val ui: StateFlow<CalendarSettingsUi> = combine(c.calendarService.access, c.settings.settings, cals, c.timetable.current, loaded) { a, s, cl, tt, l ->
        CalendarSettingsUi(a, s, cl.first, cl.second, cl.third, tt, l)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarSettingsUi())

    init {
        viewModelScope.launch {
            combine(c.calendarService.access, c.settings.settings) { a, s -> Triple(a, s.orbitCalendarId, s.visibleCalendarIds to s.useFakeCalendar) }
                .collect { refresh() }
        }
    }

    private suspend fun refresh() {
        val list = c.calendarService.calendars()
        cals.value = Triple(list, c.calendarService.visibleIds(list), c.calendarService.orbitCalendar())
        loaded.value = true
    }

    fun refreshAccess() = c.calendarService.refreshAccess()

    fun pickOrbit(cal: CalendarSource) = viewModelScope.launch { c.settings.update { it.copy(orbitCalendarId = cal.id, orbitCalendarNoticeShown = true) } }

    fun noticeSeen() = viewModelScope.launch { c.settings.update { it.copy(orbitCalendarNoticeShown = true) } }

    fun toggleVisible(cal: CalendarSource, on: Boolean) = viewModelScope.launch {
        val current = cals.value.second
        c.settings.update { it.copy(visibleCalendarIds = if (on) current + cal.id else current - cal.id) }
    }

    fun setColour(kind: ColorKind, colour: CalColour) = viewModelScope.launch { c.settings.update { it.copy(colourMap = it.colourMap + (kind to colour.key)) } }
    fun resetColours() = viewModelScope.launch { c.settings.update { it.copy(colourMap = emptyMap()) } }
    fun setSuggestContests(on: Boolean) = viewModelScope.launch {
        c.settings.update { it.copy(suggestContests = on) }
        if (on) runCatching { c.contests.refresh(force = true) }
    }
    fun toggleDivision(d: Division) = viewModelScope.launch {
        c.settings.update { s -> s.copy(contestDivisions = if (d in s.contestDivisions) s.contestDivisions - d else s.contestDivisions + d) }
    }

    /** The only confirmation in the feature (CALENDAR_SPEC 6.7). */
    fun removeAll(onDone: (Int) -> Unit) = viewModelScope.launch { onDone(c.timetable.removeAll()) }
}

/** The Settings entry row: "Calendar" → C5, or the one calm line when it's off (CALENDAR_SPEC 6.1). */
@Composable
fun CalendarSettingsEntry(c: AppContainer, onOpen: () -> Unit) {
    val access by c.calendarService.access.collectAsState()
    val settings by c.settings.settings.collectAsState(initial = null)
    val fake = settings?.useFakeCalendar == true
    SectionHeader(stringResource(R.string.settings_calendar))
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    SettingsGroup {
        if (!fake && !(access.read && access.write)) {
            CalendarOffRow(c)
        } else {
            SettingsRow(stringResource(R.string.cal_settings_row), icon = OrbitIcons.Calendar, caption = stringResource(R.string.cal_settings_row_caption), onClick = onOpen)
        }
    }
}

@Composable
private fun CalendarOffRow(c: AppContainer) {
    val ctx = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        c.calendarService.refreshAccess(); c.calendar.refreshPermission()
        // Permanently declined: the system won't ask again, so open Orbit's settings page instead.
        if (res.values.any { !it } && asked) {
            runCatching { ctx.startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        asked = true
    }
    SettingsRow(stringResource(R.string.cal_settings_off), icon = OrbitIcons.Calendar, onClick = {
        ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarSettingsScreen(
    ui: CalendarSettingsUi,
    vm: CalendarSettingsViewModel,
    onBack: () -> Unit,
    onSetUpWeek: () -> Unit,
    snack: String?,
    onSnackGone: () -> Unit,
    onRemoved: (Int) -> Unit,
    onUndo: () -> Unit = {},
    hasUndo: Boolean = false,
) {
    val c = OrbitTheme.colors
    val cal = c.calendar
    var pickCalendar by remember { mutableStateOf(false) }
    var colourFor by remember { mutableStateOf<ColorKind?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val s = ui.settings

    OrbitScreen(overlay = { BottomSnack(snack, onSnackGone, if (hasUndo) onUndo else null) }) {
        item(key = "title") { BackTitle(stringResource(R.string.cal_settings_kicker), stringResource(R.string.cal_settings_title), onBack) }

        if (!ui.granted) {
            item(key = "off") {
                SettingsGroup { SettingsRow(stringResource(R.string.cal_settings_off), icon = OrbitIcons.Calendar, onClick = { vm.refreshAccess() }) }
            }
            return@OrbitScreen
        }

        // Orbit writes to.
        item(key = "writes") {
            Column {
                SectionHeader(stringResource(R.string.cal_settings_writes_to))
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                SettingsGroup {
                    val o = ui.orbit
                    if (o != null) {
                        DotRow(Color(o.color), o.name, stringResource(R.string.cal_settings_google, o.account)) {
                            TextAction(stringResource(R.string.cal_settings_change), { pickCalendar = true })
                        }
                    } else if (ui.loaded) {
                        SettingsRow(
                            stringResource(R.string.cal_settings_no_orbit_title), caption = stringResource(R.string.cal_settings_no_orbit),
                            trailing = { TextAction(stringResource(R.string.cal_settings_pick), { pickCalendar = true }) },
                        )
                    }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                // Shown once: decided when the screen first has its data, then remembered as seen.
                var notice by remember { mutableStateOf<Boolean?>(null) }
                LaunchedEffect(ui.loaded) {
                    if (ui.loaded && notice == null) {
                        notice = ui.orbit != null && !s.orbitCalendarNoticeShown
                        if (notice == true) vm.noticeSeen()
                    }
                }
                if (notice == true) {
                    Text(stringResource(R.string.cal_settings_auto_picked), style = OrbitTheme.type.caption, color = c.textPowder)
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                }
                Text(stringResource(R.string.cal_settings_writes_caption, s.fallbackReminderMinutes), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }

        // Show on your day.
        item(key = "show") {
            Column {
                SectionHeader(stringResource(R.string.cal_settings_show))
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                SettingsGroup {
                    ui.calendars.forEachIndexed { i, src ->
                        if (i > 0) GroupDivider()
                        val isOrbit = src.id == ui.orbit?.id
                        DotRow(
                            dot = Color(src.color), title = src.name,
                            caption = if (isOrbit) stringResource(R.string.cal_settings_orbit_caption) else src.account.takeIf { it.isNotBlank() && it != src.name },
                        ) {
                            OrbitSwitch(src.id in ui.visible || isOrbit, { on -> if (!isOrbit) vm.toggleVisible(src, on) }, src.name)
                        }
                    }
                }
            }
        }

        // Event colours.
        item(key = "colours") {
            Column {
                SectionHeader(stringResource(R.string.cal_settings_colours), action = stringResource(R.string.cal_settings_reset), onAction = { vm.resetColours() })
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                SettingsGroup {
                    ColorKind.entries.forEachIndexed { i, kind ->
                        if (i > 0) GroupDivider()
                        val colour = ColourPicker.colourFor(kind, s.colourMap)
                        DotRow(cal.forKey(colour.key)!!, kindLabel(kind), null, onClick = { colourFor = kind }) {
                            Text(colourName(colour), style = OrbitTheme.type.caption, color = c.textSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.cal_settings_colours_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }

        // Contests.
        item(key = "contests") {
            Column {
                SectionHeader(stringResource(R.string.cal_settings_contests))
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                SettingsGroup {
                    DotRow(cal.forKey(ColourPicker.colourFor(ColorKind.CONTEST, s.colourMap).key)!!, stringResource(R.string.cal_settings_suggest_cf), stringResource(R.string.cal_settings_suggest_cf_caption)) {
                        OrbitSwitch(s.suggestContests, { vm.setSuggestContests(it) }, stringResource(R.string.cal_settings_suggest_cf))
                    }
                    if (s.suggestContests) {
                        FlowRow(
                            Modifier.padding(start = OrbitTheme.spacing.md, end = OrbitTheme.spacing.md, bottom = OrbitTheme.spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs),
                        ) {
                            listOf(Division.DIV1 to R.string.cal_div1, Division.DIV2 to R.string.cal_div2, Division.DIV3 to R.string.cal_div3, Division.DIV4 to R.string.cal_div4, Division.EDU to R.string.cal_edu)
                                .forEach { (d, label) -> OrbitChip(stringResource(label), d in s.contestDivisions, { vm.toggleDivision(d) }) }
                        }
                    }
                }
            }
        }

        // Timetable.
        item(key = "timetable") {
            Column {
                SectionHeader(stringResource(R.string.cal_settings_timetable))
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                if (s.pendingRemovals.isNotEmpty()) {
                    Text(stringResource(R.string.cal_settings_removing, s.pendingRemovals.size), style = OrbitTheme.type.caption, color = c.textSecondary)
                    Spacer(Modifier.height(OrbitTheme.spacing.xs))
                }
                SettingsGroup {
                    val tt = ui.timetable
                    if (tt != null && tt.isWritten) {
                        DotRow(cal.forKey(ColourPicker.colourFor(ColorKind.CLASS, s.colourMap).key)!!, stringResource(R.string.cal_settings_timetable_row, semesterLabel(tt), tt.written.size), null) {}
                        Row(Modifier.padding(start = OrbitTheme.spacing.xxl, bottom = OrbitTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.md)) {
                            TextAction(stringResource(R.string.cal_settings_timetable_edit), onSetUpWeek)
                            TextAction(stringResource(R.string.cal_settings_remove_all), { confirmRemove = true }, color = c.textSecondary)
                        }
                    } else {
                        DotRow(cal.forKey(ColourPicker.colourFor(ColorKind.CLASS, s.colourMap).key)!!, stringResource(R.string.cal_settings_setup_week), stringResource(R.string.cal_settings_setup_caption), onClick = onSetUpWeek) {
                            Icon(OrbitIcons.ArrowRight, null, tint = c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.icon))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(OrbitTheme.spacing.xxl)) }
    }

    if (pickCalendar) {
        OrbitSheet(onDismiss = { pickCalendar = false }) {
            Text(stringResource(R.string.cal_pick_calendar_title), style = OrbitTheme.type.titleMd, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            Text(stringResource(R.string.cal_pick_calendar_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            val writable = ui.calendars.filter { it.isGoogle && it.writable }
            if (writable.isEmpty()) Text(stringResource(R.string.cal_pick_calendar_none), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            SettingsGroup {
                writable.forEachIndexed { i, src ->
                    if (i > 0) GroupDivider()
                    DotRow(Color(src.color), src.name, src.account, onClick = { vm.pickOrbit(src); pickCalendar = false }) {
                        if (src.id == ui.orbit?.id) Icon(OrbitIcons.Check, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                    }
                }
            }
        }
    }
    colourFor?.let { kind ->
        OrbitSheet(onDismiss = { colourFor = null }) {
            Text(stringResource(R.string.cal_colour_sheet_title, kindLabel(kind)), style = OrbitTheme.type.titleMd, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            val names = CalColour.entries.associateWith { colourName(it) }
            ColourSwatchRow(ColourPicker.colourFor(kind, s.colourMap), { vm.setColour(kind, it); colourFor = null }, { names.getValue(it) })
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(stringResource(R.string.cal_settings_colours_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
        }
    }
    if (confirmRemove) {
        OrbitSheet(onDismiss = { confirmRemove = false }) {
            Text(stringResource(R.string.cal_remove_all_title), style = OrbitTheme.type.titleMd, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            Text(stringResource(R.string.cal_remove_all_body, ui.timetable?.written?.size ?: 0), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(stringResource(R.string.cal_remove_all_yes), { confirmRemove = false; vm.removeAll(onRemoved) }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
            CalmLink(stringResource(R.string.cal_remove_all_keep), { confirmRemove = false }, Modifier.fillMaxWidth())
        }
    }
}

/** A snackbar pinned to the bottom of a screen's overlay; Undo only when there's something to undo. */
@Composable
fun BottomSnack(message: String?, onGone: () -> Unit, onUndo: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        UndoSnackbar(message, onUndo = { onUndo?.invoke(); onGone() }, onTimeout = onGone, showUndo = onUndo != null)
    }
}

/** A back tile + kicker + title, as on C5/C6. */
@Composable
fun BackTitle(kicker: String, title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = OrbitTheme.spacing.xs)) {
        Box(
            Modifier.size(OrbitTheme.sizes.iconTile + OrbitTheme.spacing.xs).clip(OrbitTheme.shapes.lg).background(OrbitTheme.colors.bgCard)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OrbitIcons.ArrowLeft, stringResource(R.string.cal_back_cd), tint = OrbitTheme.colors.textPrimary, modifier = Modifier.size(OrbitTheme.sizes.icon))
        }
        Spacer(Modifier.width(OrbitTheme.spacing.md))
        Column {
            Kicker(kicker)
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            Text(title, style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary)
        }
    }
}

/** A settings row with a leading colour dot (8–14dp; colour is information, never a fill). */
@Composable
fun DotRow(dot: Color, title: String, caption: String?, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    var m = Modifier.fillMaxWidth()
    if (onClick != null) m = m.clickable(role = Role.Button, onClick = onClick)
    Row(m.padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm + OrbitTheme.spacing.xxs / 2), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(OrbitTheme.sizes.colourDotLg).clip(CircleShape).background(dot))
        Spacer(Modifier.width(OrbitTheme.spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary)
            if (caption != null) Text(caption, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        trailing()
    }
}

@Composable
fun kindLabel(k: ColorKind): String = stringResource(
    when (k) {
        ColorKind.FOCUS -> R.string.cal_settings_kind_focus
        ColorKind.EXAM -> R.string.cal_settings_kind_exam
        ColorKind.CONTEST -> R.string.cal_settings_kind_contest
        ColorKind.CLASS -> R.string.cal_settings_kind_class
        ColorKind.PEOPLE -> R.string.cal_settings_kind_people
        ColorKind.PERSONAL -> R.string.cal_settings_kind_personal
        ColorKind.DEADLINE -> R.string.cal_settings_kind_deadline
    },
)

fun semesterLabel(tt: Timetable): String {
    val s = tt.semester.startDate; val e = tt.semester.endDate
    val m = { d: java.time.LocalDate -> d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
    return if (s.year == e.year) "${m(s)} – ${m(e)} ${e.year}" else "${m(s)} ${s.year} – ${m(e)} ${e.year}"
}

/** One-line snackbar carried from C6 back to C5 ("Timetable added · Undo"). */
object CalendarSnack {
    data class Msg(val message: Int, val undo: (() -> Unit)?)
    val state = MutableStateFlow<Msg?>(null)
}
