package com.gurnoor.orbit.ui.screens.settings

import android.content.Intent
import com.gurnoor.orbit.capture.quickCaptureSettings
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.gurnoor.orbit.BuildConfig
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.Settings
import com.gurnoor.orbit.data.TreatEntity
import com.gurnoor.orbit.domain.NudgeKind
import com.gurnoor.orbit.domain.XpRules
import com.gurnoor.orbit.notify.Notifications
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.MonoChip
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.theme.OrbitTheme

private enum class TimeField { EVENING, FOLLOW_UP, MORNING, QUIET_START, QUIET_END, DAY_START }

@Composable
fun SettingsScreen(
    ui: SettingsUi,
    message: String?,
    onBack: () -> Unit,
    onUpdate: ((Settings) -> Settings) -> Unit,
    onSaveTreat: (TreatEntity) -> Unit,
    onArchiveTreat: (TreatEntity) -> Unit,
    onFire: (NudgeKind) -> Unit,
    onShiftDay: (Int) -> Unit,
    onSeed: () -> Unit,
    onClear: () -> Unit,
    integrations: LazyListScope.() -> Unit = {},
    debugExtra: @Composable () -> Unit = {},
) {
    val s = ui.settings
    val context = LocalContext.current
    var editingTime by remember { mutableStateOf<TimeField?>(null) }
    var editingTreat by remember { mutableStateOf<TreatEntity?>(null) }
    var name by rememberSaveable(s.name) { mutableStateOf(s.name) }

    OrbitScreen {
        item(key = "title") {
            ScreenTitle(
                stringResource(R.string.settings_kicker, XpRules.level(ui.lifetimeXp), Format.number(ui.lifetimeXp)),
                stringResource(R.string.settings_title),
            )
        }

        item(key = "you") {
            SectionHeader(stringResource(R.string.settings_you))
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            SettingsGroup {
                Row(Modifier.padding(OrbitTheme.spacing.md)) {
                    OrbitTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = stringResource(R.string.settings_name),
                        onDone = { onUpdate { it.copy(name = name.trim()) } },
                        modifier = Modifier.weight(1f),
                    )
                    if (name.trim() != s.name) {
                        Spacer(Modifier.width(OrbitTheme.spacing.xs))
                        TextAction(stringResource(R.string.action_save), { onUpdate { it.copy(name = name.trim()) } })
                    }
                }
            }
        }

        item(key = "nudges") {
            SectionHeader(stringResource(R.string.settings_nudges))
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            SettingsGroup {
                SettingsRow(stringResource(R.string.settings_evening), Format.minutes(s.eveningMinutes), { editingTime = TimeField.EVENING })
                GroupDivider()
                SettingsRow(stringResource(R.string.settings_followup), trailing = {
                    OrbitToggle(s.followUpEnabled, { on -> onUpdate { it.copy(followUpEnabled = on) } }, context.getString(R.string.settings_followup))
                })
                if (s.followUpEnabled) {
                    GroupDivider()
                    SettingsRow(stringResource(R.string.settings_followup_time), Format.minutes(s.followUpMinutes), { editingTime = TimeField.FOLLOW_UP })
                }
                GroupDivider()
                SettingsRow(stringResource(R.string.settings_morning), Format.minutes(s.morningMinutes), { editingTime = TimeField.MORNING })
            }
            if (!Notifications.canPost(context)) {
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.settings_notifications_off), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                TextAction(stringResource(R.string.settings_notifications_open), {
                    context.startActivity(
                        Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                })
            }
        }

        item(key = "quiet") {
            SectionHeader(stringResource(R.string.settings_quiet))
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            SettingsGroup {
                SettingsRow(stringResource(R.string.settings_quiet_from), Format.minutes(s.quietStartMinutes), { editingTime = TimeField.QUIET_START })
                GroupDivider()
                SettingsRow(stringResource(R.string.settings_quiet_until), Format.minutes(s.quietEndMinutes), { editingTime = TimeField.QUIET_END })
            }
        }

        item(key = "day") {
            SectionHeader(stringResource(R.string.settings_day))
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            SettingsGroup {
                SettingsRow(
                    stringResource(R.string.settings_day_start), Format.minutes(s.dayStartMinutes), { editingTime = TimeField.DAY_START },
                    caption = stringResource(R.string.settings_day_start_caption),
                )
            }
        }

        integrations()

        item(key = "home") {
            SectionHeader(stringResource(R.string.settings_home))
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            SettingsGroup {
                SettingsRow(
                    stringResource(R.string.settings_add_widget),
                    caption = stringResource(R.string.settings_add_widget_caption),
                    icon = OrbitIcons.Plus,
                    onClick = {
                        // Asks the launcher to pin the widget; the system shows its own confirm dialog.
                        val awm = android.appwidget.AppWidgetManager.getInstance(context)
                        if (awm.isRequestPinAppWidgetSupported) {
                            awm.requestPinAppWidget(android.content.ComponentName(context, com.gurnoor.orbit.widget.OrbitWidgetReceiver::class.java), null, null)
                        }
                    },
                )
            }
        }

        quickCaptureSettings(s, onUpdate)

        item(key = "treats") {
            SectionHeader(stringResource(R.string.settings_treats), action = stringResource(R.string.settings_treat_add), onAction = {
                editingTreat = TreatEntity(name = "", cost = 500)
            })
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            if (ui.treats.isNotEmpty()) {
                SettingsGroup {
                    ui.treats.forEachIndexed { i, t ->
                        if (i > 0) GroupDivider()
                        SettingsRow(
                            t.name, icon = OrbitIcons.treat(t.icon), onClick = { editingTreat = t },
                            trailing = { MonoChip(stringResource(R.string.xp_amount, Format.number(t.cost))) },
                        )
                    }
                }
            } else {
                Text(stringResource(R.string.treats_empty), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
        }

        if (BuildConfig.DEBUG) {
            item(key = "debug") {
                SectionHeader(stringResource(R.string.settings_debug), action = stringResource(R.string.debug_offset, s.debugDayOffset).takeIf { s.debugDayOffset != 0 })
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                SettingsGroup {
                    SettingsRow(stringResource(R.string.debug_fire_evening), onClick = { onFire(NudgeKind.EVENING) }, icon = OrbitIcons.Bell)
                    GroupDivider()
                    SettingsRow(stringResource(R.string.debug_fire_followup), onClick = { onFire(NudgeKind.FOLLOW_UP) }, icon = OrbitIcons.Bell)
                    GroupDivider()
                    SettingsRow(stringResource(R.string.debug_fire_morning), onClick = { onFire(NudgeKind.MORNING) }, icon = OrbitIcons.Sun)
                    GroupDivider()
                    SettingsRow(stringResource(R.string.debug_next_day), onClick = { onShiftDay(1) }, icon = OrbitIcons.ArrowRight)
                    if (s.debugDayOffset != 0) {
                        GroupDivider()
                        SettingsRow(stringResource(R.string.debug_reset_day), onClick = { onShiftDay(0) }, icon = OrbitIcons.ArrowLeft)
                    }
                    GroupDivider()
                    SettingsRow(stringResource(R.string.debug_seed), onClick = onSeed, icon = OrbitIcons.Sparkle)
                    GroupDivider()
                    SettingsRow(stringResource(R.string.debug_clear), onClick = onClear, icon = OrbitIcons.Trash)
                }
                debugExtra()
                com.gurnoor.orbit.capture.QuickCaptureDebug(s, onUpdate)
                if (message != null) {
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    Text(message, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textPowder)
                }
            }
        }
        item { Spacer(Modifier.height(OrbitTheme.spacing.xxl)) }
    }

    editingTime?.let { field ->
        val (title, value) = when (field) {
            TimeField.EVENING -> stringResource(R.string.settings_evening) to s.eveningMinutes
            TimeField.FOLLOW_UP -> stringResource(R.string.settings_followup_time) to s.followUpMinutes
            TimeField.MORNING -> stringResource(R.string.settings_morning) to s.morningMinutes
            TimeField.QUIET_START -> stringResource(R.string.settings_quiet_from) to s.quietStartMinutes
            TimeField.QUIET_END -> stringResource(R.string.settings_quiet_until) to s.quietEndMinutes
            TimeField.DAY_START -> stringResource(R.string.settings_day_start) to s.dayStartMinutes
        }
        TimeSheet(title, value, onDismiss = { editingTime = null }, onSave = { m ->
            onUpdate {
                when (field) {
                    TimeField.EVENING -> it.copy(eveningMinutes = m)
                    TimeField.FOLLOW_UP -> it.copy(followUpMinutes = m)
                    TimeField.MORNING -> it.copy(morningMinutes = m)
                    TimeField.QUIET_START -> it.copy(quietStartMinutes = m)
                    TimeField.QUIET_END -> it.copy(quietEndMinutes = m)
                    TimeField.DAY_START -> it.copy(dayStartMinutes = m.coerceIn(0, 8 * 60))
                }
            }
        })
    }

    editingTreat?.let { treat ->
        TreatSheet(treat, onDismiss = { editingTreat = null }, onSave = onSaveTreat, onArchive = onArchiveTreat)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreatSheet(treat: TreatEntity, onDismiss: () -> Unit, onSave: (TreatEntity) -> Unit, onArchive: (TreatEntity) -> Unit) {
    var name by rememberSaveable { mutableStateOf(treat.name) }
    var cost by rememberSaveable { mutableStateOf(treat.cost.toString()) }
    var icon by rememberSaveable { mutableStateOf(treat.icon) }
    OrbitSheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.settings_treat_name), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(name, { name = it }, stringResource(R.string.settings_treat_name), focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        androidx.compose.foundation.text.BasicTextField(
            value = cost, onValueChange = { v -> cost = v.filter(Char::isDigit).take(6) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = OrbitTheme.type.monoNum.copy(color = OrbitTheme.colors.textPrimary),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = OrbitTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_treat_cost), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary, modifier = Modifier.weight(1f))
                    androidx.compose.foundation.layout.Box(
                        Modifier.width(OrbitTheme.spacing.xxxl * 2)
                            .then(Modifier.clip(OrbitTheme.shapes.sm))
                            .background(OrbitTheme.colors.bgCardRaised)
                            .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xs),
                    ) { inner() }
                }
            },
        )
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            OrbitIcons.treatIcons.forEach { (key, vec) ->
                OrbitChip("", icon == key, { icon = key }, leading = {
                    Icon(vec, key, tint = if (icon == key) OrbitTheme.colors.textPowder else OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
                })
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(stringResource(R.string.action_save), onClick = {
            val c = cost.toIntOrNull() ?: 0
            if (name.isNotBlank() && c > 0) onSave(treat.copy(name = name.trim(), cost = c, icon = icon))
            onDismiss()
        }, modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
        if (treat.id != 0L) {
            com.gurnoor.orbit.ui.components.CalmLink(stringResource(R.string.action_delete), { onArchive(treat); onDismiss() }, Modifier.fillMaxWidth())
        }
    }
}
