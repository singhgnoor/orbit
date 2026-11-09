package com.gurnoor.orbit.ui.calendar

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.LocalAnimationsOn
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.launch

/**
 * CALENDAR_SPEC 6.1: the first time a calendar feature is needed (opening Plan or Today after
 * this update), one calm screen explains it. Allow asks for READ + WRITE; Not now never nags.
 */
@Composable
fun CalendarGate(container: AppContainer, active: Boolean) {
    val settings by container.settings.settings.collectAsState(initial = null)
    val access by container.calendarService.access.collectAsState()
    val requested by container.calendarService.explainerRequested.collectAsState()
    val s = settings ?: return
    val show = (active || requested) && s.onboardingDone && !s.calendarFeatureExplained && !(access.read && access.write)
    val scope = remember { container.scope }
    fun done() = scope.launch {
        container.calendarService.explainerRequested.value = false
        container.settings.update { it.copy(calendarFeatureExplained = true, calendarExplained = true) }
        container.calendarService.refreshAccess()
        container.calendar.refreshPermission()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { done() }
    AnimatedVisibility(
        visible = show,
        enter = fadeIn(tween(if (LocalAnimationsOn.current) 220 else 0)),
        exit = fadeOut(tween(if (LocalAnimationsOn.current) 180 else 0)),
    ) {
        BackHandler { done() }
        CalendarExplainer(
            onAllow = { ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) },
            onLater = { done() },
        )
    }
}

@Composable
fun CalendarExplainer(onAllow: () -> Unit, onLater: () -> Unit) {
    val c = OrbitTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(c.bgBase)
            // Swallow taps so nothing underneath reacts.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = OrbitTheme.spacing.screen),
        ) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = OrbitTheme.spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.section),
            ) {
                Box(
                    Modifier.size(OrbitTheme.sizes.iconTile).background(c.accentPowderWash, OrbitTheme.shapes.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OrbitIcons.Calendar, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                }
                Column {
                    Kicker(stringResource(R.string.cal_explain_kicker))
                    Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                    Text(stringResource(R.string.cal_explain_title), style = OrbitTheme.type.titleLg, color = c.textPrimary)
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    Text(stringResource(R.string.cal_explain_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
                }
                OrbitCard(Modifier.fillMaxWidth()) {
                    Point(OrbitIcons.Calendar, stringResource(R.string.cal_explain_point_read))
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    Point(OrbitIcons.Plus, stringResource(R.string.cal_explain_point_write))
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    Point(OrbitIcons.Bell, stringResource(R.string.cal_explain_point_quiet))
                }
            }
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitButton(stringResource(R.string.cal_explain_allow), onClick = onAllow, modifier = Modifier.fillMaxWidth())
            CalmLink(stringResource(R.string.cal_explain_later), onLater, Modifier.fillMaxWidth())
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
        }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = OrbitTheme.colors.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconSm).padding(top = OrbitTheme.spacing.xxs / 2))
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        Text(text, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textPrimary)
    }
}

@Preview(widthDp = 412, heightDp = 917)
@Composable
private fun ExplainerPreview() = OrbitTheme { CalendarExplainer({}, {}) }
