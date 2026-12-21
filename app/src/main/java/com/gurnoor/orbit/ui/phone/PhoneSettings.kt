package com.gurnoor.orbit.ui.phone

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.screens.settings.GroupDivider
import com.gurnoor.orbit.ui.screens.settings.OrbitToggle
import com.gurnoor.orbit.ui.screens.settings.SettingsGroup
import com.gurnoor.orbit.ui.screens.settings.SettingsRow
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.wellbeing.CheckIns
import com.gurnoor.orbit.wellbeing.UsageAppEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Phone (ORBIT_3_SPEC §8.5, §8.7): usage access, the check-in and its apps and minutes,
 * and one calm note about exact alarms and battery. Nothing here nags.
 */
@Composable
fun PhoneSettings(c: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.settings.collectAsState(initial = null)
    val s = settings ?: return
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumed++; onPauseOrDispose { } }
    val access = remember(resumed) { c.wellbeing.hasAccess() }
    val exact = remember(resumed) { CheckIns.canExact(context) }
    val unrestricted = remember(resumed) { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
    var refresh by remember { mutableIntStateOf(0) }
    val apps by produceState<List<Pair<UsageAppEntity, Long>>>(emptyList(), access, refresh) {
        value = if (!access) emptyList() else withContext(Dispatchers.IO) {
            val today = c.clock.today()
            val week = c.wellbeing.dao.appDays(today.minusDays(7).toEpochDay(), today.toEpochDay()).groupBy { it.appId }.mapValues { (_, l) -> l.sumOf { it.ms } }
            val all = c.wellbeing.dao.apps()
            // The most-used apps this week, plus any already switched on.
            all.filter { it.checkIn || (week[it.id] ?: 0L) > 0 }.map { it to (week[it.id] ?: 0L) }
                .sortedWith(compareByDescending<Pair<UsageAppEntity, Long>> { it.first.checkIn }.thenByDescending { it.second }).take(12)
        }
    }

    SectionHeader(stringResource(R.string.settings_phone))
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    SettingsGroup {
        SettingsRow(
            stringResource(R.string.settings_phone_access), stringResource(if (access) R.string.settings_on else R.string.settings_off),
            onClick = { runCatching { context.startActivity(Intent(SystemSettings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
            caption = stringResource(R.string.settings_phone_access_caption), mono = false,
        )
        if (access) {
            GroupDivider()
            SettingsRow(stringResource(R.string.settings_checkins), caption = stringResource(R.string.settings_checkins_caption), trailing = {
                OrbitToggle(s.checkInsOn, { on -> scope.launch { c.settings.update { it.copy(checkInsOn = on) }; if (on) CheckIns.arm(context) else CheckIns.disarm(context) } }, context.getString(R.string.settings_checkins))
            })
            if (s.checkInsOn) {
                GroupDivider()
                Column(Modifier.padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm)) {
                    Text(stringResource(R.string.settings_checkin_after), style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary)
                    Spacer(Modifier.height(OrbitTheme.spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                        listOf(10, 15, 20, 30, 45, 60).forEach { m ->
                            OrbitChip(stringResource(R.string.settings_n_min, m), s.checkInMinutes == m, { scope.launch { c.settings.update { it.copy(checkInMinutes = m) } } })
                        }
                    }
                }
                apps.forEach { (app, ms) ->
                    GroupDivider()
                    SettingsRow(app.label, caption = if (ms > 0) stringResource(R.string.labels_week, dur(ms)) else null, trailing = {
                        OrbitToggle(app.checkIn, { on -> scope.launch { withContext(Dispatchers.IO) { c.wellbeing.dao.setCheckIn(app.id, on) }; CheckIns.arm(context); refresh++ } }, app.label)
                    })
                }
                if (!exact || !unrestricted) {
                    GroupDivider()
                    Column(Modifier.padding(OrbitTheme.spacing.md)) {
                        Text(stringResource(R.string.settings_checkin_timing), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                        if (!exact && Build.VERSION.SDK_INT >= 31) TextAction(stringResource(R.string.settings_checkin_exact), {
                            runCatching { context.startActivity(Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        })
                        if (!unrestricted) TextAction(stringResource(R.string.settings_checkin_battery), {
                            runCatching {
                                context.startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        })
                    }
                }
            }
        }
    }
}
