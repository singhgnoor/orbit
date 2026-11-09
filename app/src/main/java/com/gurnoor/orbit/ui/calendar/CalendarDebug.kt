package com.gurnoor.orbit.ui.calendar

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.EventDraft
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.EventSource
import com.gurnoor.orbit.domain.OrbitEventKind
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.screens.settings.GroupDivider
import com.gurnoor.orbit.ui.screens.settings.OrbitToggle
import com.gurnoor.orbit.ui.screens.settings.SettingsGroup
import com.gurnoor.orbit.ui.screens.settings.SettingsRow
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Debug-only calendar tools (CM2): the fake-calendar toggle, and one real test event written
 * to the Orbit calendar (and undone) to check colour, sync and the default reminder.
 */
@Composable
fun CalendarDebug(container: AppContainer) {
    val settings by container.settings.settings.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var ledgerId by rememberSaveable { mutableStateOf<Long?>(null) }
    var eventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val svc = container.calendarService

    Spacer(Modifier.height(OrbitTheme.spacing.sm))
    SettingsGroup {
        SettingsRow(
            stringResource(R.string.debug_fake_calendar),
            caption = stringResource(R.string.debug_fake_calendar_caption),
            trailing = {
                OrbitToggle(settings?.useFakeCalendar == true, { on -> scope.launch { container.settings.update { it.copy(useFakeCalendar = on) } } }, ctx.getString(R.string.debug_fake_calendar))
            },
        )
        GroupDivider()
        val t = settings?.debugTimeOfDay
        SettingsRow(
            stringResource(R.string.debug_time_of_day),
            if (t == null) stringResource(R.string.debug_time_real) else "%02d:%02d".format(t / 60, t % 60),
            onClick = {
                // Cycles: real → 07:42 (Today, C4) → 20:04 (Plan, C3) → 16:18 (Dump, C1/C2) → real.
                val next = when (t) { null -> 7 * 60 + 42; 7 * 60 + 42 -> 20 * 60 + 4; 20 * 60 + 4 -> 16 * 60 + 18; else -> null }
                scope.launch { container.settings.update { it.copy(debugTimeOfDay = next) }; container.clock.refresh() }
            },
        )
        GroupDivider()
        SettingsRow(stringResource(R.string.debug_open_c2), icon = OrbitIcons.Pen, onClick = { DebugOffer.request.value = "deep work" to true })
        GroupDivider()
        SettingsRow(stringResource(R.string.debug_cal_test_add), icon = OrbitIcons.Calendar, onClick = {
            scope.launch {
                val start = Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.MINUTES)
                val row = svc.add(
                    EventDraft("Orbit test · safe to ignore", start, start.plus(Duration.ofMinutes(30)), colour = CalColour.GRAPE),
                    OrbitEventKind.BLOCK, EventSource.DUMP, "debug:test",
                )
                if (row == null) message = ctx.getString(R.string.debug_cal_test_none) else {
                    ledgerId = row.id; eventId = row.calendarEventId
                    message = ctx.getString(R.string.debug_cal_test_added, row.calendarEventId, svc.provider.reminders(row.calendarEventId).toString())
                }
            }
        })
        if (eventId != null) {
            GroupDivider()
            SettingsRow(stringResource(R.string.debug_cal_check_reminders), icon = OrbitIcons.Bell, onClick = {
                eventId?.let { id -> message = ctx.getString(R.string.debug_cal_reminders, id, svc.provider.reminders(id).toString()) }
            })
            GroupDivider()
            SettingsRow(stringResource(R.string.debug_cal_test_undo), icon = OrbitIcons.Trash, onClick = {
                scope.launch {
                    ledgerId?.let { svc.remove(it) }
                    ledgerId = null; eventId = null
                    message = ctx.getString(R.string.debug_cal_test_undone)
                }
            })
        }
    }
    message?.let {
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(it, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textPowder)
    }
}
