package com.gurnoor.orbit.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CalendarEvent
import com.gurnoor.orbit.data.CalendarInfo
import com.gurnoor.orbit.data.CalendarRepository
import com.gurnoor.orbit.data.NotionClient
import com.gurnoor.orbit.data.NotionSync
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.screens.plan.PlanCalendar
import com.gurnoor.orbit.ui.screens.settings.GroupDivider
import com.gurnoor.orbit.ui.screens.settings.OrbitToggle
import com.gurnoor.orbit.ui.screens.settings.SettingsGroup
import com.gurnoor.orbit.ui.screens.settings.SettingsRow
import com.gurnoor.orbit.ui.screens.today.EventLine
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// ---------- Calendar → screens ----------

private fun CalendarEvent.toLine() = EventLine(
    time = Format.time(begin),
    title = title,
    meta = listOfNotNull(location, CalendarRepository.duration(this)).joinToString(" · "),
)

/** Today's remaining timed events (null = no calendar access, so the section hides). */
fun AppContainer.todayEvents(): Flow<List<EventLine>?> =
    calendar.eventsFlow { clock.now() to clock.dayClock().endOf(clock.today()) }
        .map { list -> list?.filter { !it.allDay && it.end.isAfter(clock.now()) }?.map { it.toLine() } }

/** Same, once, for the widget. */
suspend fun AppContainer.todayEventsOnce(): List<EventLine> =
    calendar.events(clock.now(), clock.dayClock().endOf(clock.today()), calendarService.visibleIds().map { it.toString() }.toSet())
        .filter { !it.allDay && it.end.isAfter(clock.now()) }.map { it.toLine() }

/** Plan screen line: how many events on the plan date and when the first one starts. */
fun AppContainer.calendarSummary(forToday: Boolean): Flow<PlanCalendar?> =
    calendar.eventsFlow {
        if (forToday) clock.now() to clock.dayClock().endOf(clock.today())
        else clock.dayClock().startOf(clock.tomorrow()) to clock.dayClock().endOf(clock.tomorrow())
    }.map { list ->
        list?.filter { !it.allDay }?.let { timed -> PlanCalendar(timed.size, timed.firstOrNull()?.let { Format.time(it.begin) }) }
    }

// ---------- Settings sections ----------

fun settingsIntegrations(container: AppContainer, onCalendar: () -> Unit = {}): LazyListScope.() -> Unit = {
    // Calendar addendum: one row into Settings → Calendar (C5), or one calm line when it's off.
    item(key = "calendar") { com.gurnoor.orbit.ui.calendar.CalendarSettingsEntry(container, onCalendar) }
    item(key = "notion") { NotionSettings(container) }
    item(key = "phone") { com.gurnoor.orbit.ui.phone.PhoneSettings(container) }
    item(key = "backup") { com.gurnoor.orbit.backup.BackupSettings(container) }
}

@Composable
private fun CalendarSettings(c: AppContainer) {
    val granted by c.calendar.permission.collectAsState()
    val settings by c.settings.settings.collectAsState(initial = null)
    var calendars by remember { mutableStateOf<List<CalendarInfo>>(emptyList()) }
    val scope = rememberCoroutineScope()
    // A calm caption sits right above the button, so the system prompt never comes out of nowhere.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { c.calendar.refreshPermission() }
    LaunchedEffect(granted) { if (granted) calendars = c.calendar.calendars() }

    SectionHeader(stringResource(R.string.settings_calendar))
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    SettingsGroup {
        if (!granted) {
            SettingsRow(
                stringResource(R.string.settings_calendar_grant), icon = OrbitIcons.Calendar,
                caption = stringResource(R.string.settings_calendar_caption),
                onClick = { ask.launch(Manifest.permission.READ_CALENDAR) },
            )
        } else if (calendars.isEmpty()) {
            SettingsRow(stringResource(R.string.settings_calendar_none), mono = false)
        } else {
            val chosen = settings?.calendarIds.orEmpty()
            calendars.forEachIndexed { i, cal ->
                if (i > 0) GroupDivider()
                val on = chosen.isEmpty() || cal.id in chosen
                SettingsRow(cal.name, caption = cal.account.takeIf { it.isNotBlank() && it != cal.name }, trailing = {
                    OrbitToggle(on, { now ->
                        scope.launch {
                            c.settings.update { s ->
                                val base = s.calendarIds.ifEmpty { calendars.map { it.id }.toSet() }
                                val next = if (now) base + cal.id else base - cal.id
                                // Everything on again = "all" (also picks up calendars added later).
                                s.copy(calendarIds = if (next.size == calendars.size) emptySet() else next)
                            }
                        }
                    }, cal.name)
                })
            }
        }
    }
}

@Composable
private fun NotionSettings(c: AppContainer) {
    val settings by c.settings.settings.collectAsState(initial = null)
    val s = settings ?: return
    var token by rememberSaveable(s.notionToken) { mutableStateOf(s.notionToken) }
    var db by rememberSaveable(s.notionDatabaseId) { mutableStateOf(s.notionDatabaseId) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val testing = stringResource(R.string.settings_notion_testing)
    val okFmt = stringResource(R.string.settings_notion_ok)

    SectionHeader(stringResource(R.string.settings_notion))
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    SettingsGroup {
        androidx.compose.foundation.layout.Column(Modifier.padding(OrbitTheme.spacing.md)) {
            OrbitTextField(
                token, { token = it }, stringResource(R.string.settings_notion_token),
                visualTransformation = PasswordVisualTransformation(),
                onDone = { scope.launch { c.settings.update { it.copy(notionToken = token.trim()) } } },
            )
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            OrbitTextField(
                db, { db = it }, stringResource(R.string.settings_notion_db),
                onDone = { scope.launch { c.settings.update { it.copy(notionDatabaseId = NotionClient.normaliseId(db)) } } },
            )
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(stringResource(R.string.settings_notion_caption), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitButton(
                stringResource(R.string.settings_notion_test),
                onClick = {
                    status = testing
                    scope.launch {
                        c.settings.update { it.copy(notionToken = token.trim(), notionDatabaseId = NotionClient.normaliseId(db)) }
                        val r = NotionSync.run(c, explicit = true)
                        status = r.fold({ n -> okFmt.format(n) }, { null })
                        NotionSync.schedule(c.appContext)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                style = ButtonStyle.Secondary,
            )
            val line = status ?: s.notionHint.ifBlank { null }?.takeIf { s.notionToken.isNotBlank() || s.notionDatabaseId.isNotBlank() }
            if (line != null) {
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Row { Text(line, style = OrbitTheme.type.caption, color = if (status != null) OrbitTheme.colors.textPowder else OrbitTheme.colors.textSecondary) }
            }
        }
    }
}
