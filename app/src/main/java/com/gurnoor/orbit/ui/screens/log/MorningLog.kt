package com.gurnoor.orbit.ui.screens.log

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.DialMath
import com.gurnoor.orbit.domain.LogMode
import com.gurnoor.orbit.domain.Night
import com.gurnoor.orbit.domain.SleepScore
import com.gurnoor.orbit.domain.SleepSource
import com.gurnoor.orbit.domain.TonightTip
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.DialLabels
import com.gurnoor.orbit.ui.components.Factor
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.MiniAnchorTile
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.SleepBar
import com.gurnoor.orbit.ui.components.SleepDial
import com.gurnoor.orbit.ui.components.SleepScoreHero
import com.gurnoor.orbit.ui.components.TimePill
import com.gurnoor.orbit.ui.components.TipCard
import com.gurnoor.orbit.ui.components.WeekSleepChart
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.roundToInt

private val NightSaver = listSaver<DialMath.Night?, Long>(
    save = { n -> if (n == null) emptyList() else listOf(n.bed.toEpochSecond(ZoneOffset.UTC), n.wake.toEpochSecond(ZoneOffset.UTC)) },
    restore = { l -> if (l.size < 2) null else DialMath.Night(LocalDateTime.ofEpochSecond(l[0], 0, ZoneOffset.UTC), LocalDateTime.ofEpochSecond(l[1], 0, ZoneOffset.UTC)) },
)

/** Points shown per factor: rounds, with halves going down so the rows match the Figma sample. */
private fun pts(x: Double) = (x - 0.001).roundToInt().coerceAtLeast(0)

private fun durationText(minutes: Long, fmt: String) = fmt.format(minutes / 60, minutes % 60)

/** L2 · Good morning, sleep (`34:554`). */
@Composable
fun MorningLog(
    ui: MorningUi,
    onConfirm: (DialMath.Night) -> Unit,
    onRevealed: () -> Unit,
    onToggleAnchor: (AnchorUi) -> Unit,
    onMode: (LogMode) -> Unit,
    onWeek: () -> Unit,
    onEditAnchors: () -> Unit,
) {
    val c = OrbitTheme.colors
    var local by rememberSaveable(stateSaver = NightSaver) { mutableStateOf<DialMath.Night?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var dialBounds by remember { mutableStateOf(Rect.Zero) }
    var screenTop by remember { mutableStateOf(0f) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf(false) }
    val reveal = remember(ui.loaded) { ui.loaded && ui.reveal }
    LaunchedEffect(reveal) { if (reveal) onRevealed() }
    LaunchedEffect(ui.tonight) {
        val t = ui.tonight ?: return@LaunchedEffect
        if (!dragging) local = DialMath.Night(t.bed, t.wake)
    }
    val confirmed = ui.tonight?.confirmed == true
    val n = local
    val durFmt = stringResource(R.string.sleep_duration)

    OrbitScreen(
        modifier = Modifier
            .onGloballyPositioned { screenTop = it.positionInRoot().y }
            .pointerInput(confirmed, n) {
                // A tap anywhere outside the dial confirms the guess (scrolling doesn't).
                if (confirmed || n == null) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                    val moved = (up.position - down.position).getDistance() > viewConfiguration.touchSlop
                    val p = down.position.copy(y = down.position.y + screenTop)
                    if (!moved && !dialBounds.contains(p)) onConfirm(n)
                }
            },
    ) {
        item(key = "header") {
            Column(Modifier.padding(top = OrbitTheme.spacing.xs)) {
                Kicker(stringResource(R.string.morning_kicker, Format.weekday(ui.today)))
                Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                Text(
                    when {
                        !confirmed -> stringResource(R.string.morning_title)
                        ui.name.isNotBlank() -> stringResource(R.string.morning_title_done, ui.name.trim())
                        else -> stringResource(R.string.morning_title_done_plain)
                    },
                    style = OrbitTheme.type.titleLg, color = c.textPrimary,
                )
            }
        }
        modeChips(LogMode.MORNING, false, onMode, onWeek)
        if (n == null) return@OrbitScreen

        val result = SleepScore.score(Night(n.bed, n.wake), ui.history.takeLast(7).map { it.bed.toLocalTime() }, ui.targetMinutes, ui.targetMidpoint)
        val prevScores = SleepScore.history(ui.history.map { it.night }, ui.targetMinutes, ui.targetMidpoint)

        item(key = "dial") {
            OrbitCard(Modifier.fillMaxWidth()) {
                val mins = n.minutes
                val bedT = Format.time(n.bed)
                val wakeT = Format.time(n.wake)
                Box(Modifier.fillMaxWidth().padding(vertical = OrbitTheme.spacing.xs), contentAlignment = Alignment.Center) {
                    SleepDial(
                        night = n,
                        targetStart = ((ui.targetMidpoint - ui.targetMinutes / 2) % 1440 + 1440) % 1440,
                        targetEnd = (ui.targetMidpoint + ui.targetMinutes / 2) % 1440,
                        labels = DialLabels(
                            asleep = stringResource(R.string.sleep_asleep),
                            duration = durationText(mins, durFmt),
                            plus5 = stringResource(R.string.sleep_plus5),
                            minus5 = stringResource(R.string.sleep_minus5),
                            bed = stringResource(R.string.sleep_bed_handle, bedT),
                            wake = stringResource(R.string.sleep_wake_handle, wakeT),
                            description = stringResource(R.string.sleep_dial_desc, bedT, wakeT, (mins / 60).toInt(), (mins % 60).toInt()),
                        ),
                        onChange = { dragging = true; local = it },
                        onDragEnd = { dragging = false; local?.let(onConfirm) },
                        modifier = Modifier.onGloballyPositioned { dialBounds = it.boundsInRoot() },
                    )
                }
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                    TimePill(OrbitIcons.Moon, stringResource(R.string.sleep_bed), bedT, onClick = { picking = "bed" }, modifier = Modifier.weight(1f))
                    TimePill(OrbitIcons.Sun, stringResource(R.string.sleep_woke), wakeT, onClick = { picking = "wake" }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(
                    stringResource(
                        when {
                            confirmed -> R.string.sleep_caption_saved
                            ui.tonight?.fallback == true -> R.string.sleep_caption_fallback
                            ui.tonight?.source == SleepSource.HEALTH_CONNECT -> R.string.sleep_caption_health
                            else -> R.string.sleep_caption_screen
                        },
                    ),
                    style = OrbitTheme.type.caption, color = c.textMuted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item(key = "score") {
            val delta = when {
                result.baselineNightsLeft == 1 -> stringResource(R.string.score_baseline_one)
                result.baselineNightsLeft > 1 -> stringResource(R.string.score_baseline, result.baselineNightsLeft)
                else -> when (val d = SleepScore.delta(result.score, prevScores)) {
                    is SleepScore.Delta.Up -> stringResource(R.string.score_delta_up, d.points)
                    SleepScore.Delta.Lighter -> stringResource(R.string.score_delta_lighter)
                    SleepScore.Delta.None -> null
                }
            }
            SleepScoreHero(
                score = result.score,
                kicker = stringResource(R.string.score_kicker),
                label = stringResource(
                    when (result.label) {
                        SleepScore.Label.GREAT -> R.string.score_great
                        SleepScore.Label.SOLID -> R.string.score_solid
                        SleepScore.Label.OKAY -> R.string.score_okay
                        SleepScore.Label.LIGHT -> R.string.score_light
                    },
                ),
                delta = delta,
                factors = listOf(
                    Factor(
                        stringResource(R.string.factor_duration),
                        stringResource(R.string.factor_duration_value, durationText(result.asleepMinutes.toLong(), durFmt), durationText(ui.targetMinutes.toLong(), durFmt), pts(result.duration)),
                        (result.duration / 45).toFloat(),
                    ),
                    Factor(
                        stringResource(R.string.factor_consistency),
                        result.bedOffsetMinutes?.let { stringResource(R.string.factor_consistency_value, it.roundToInt(), pts(result.consistency)) }
                            ?: stringResource(R.string.factor_consistency_building, pts(result.consistency)),
                        (result.consistency / 30).toFloat(),
                    ),
                    Factor(
                        stringResource(R.string.factor_timing),
                        stringResource(R.string.factor_timing_value, Format.time(Night(n.bed, n.wake).midpoint), pts(result.timing)),
                        (result.timing / 25).toFloat(),
                    ),
                ),
                reveal = reveal,
            )
        }

        item(key = "tip") {
            val nights = (ui.history.map { it.night } + Night(n.bed, n.wake)).takeLast(7)
            val quiet = Format.minutes(ui.quietStart)
            when (val tip = TonightTip.suggest(nights, result.score, ui.targetMinutes, ui.targetMidpoint)) {
                is TonightTip.Tip.LightsOut -> TipCard(
                    stringResource(R.string.tip_lights_out, Format.time(tip.at)),
                    stringResource(
                        R.string.tip_lights_out_body, tip.minutesEarlier, tip.projectedScore,
                        stringResource(
                            when (tip.factor) {
                                TonightTip.Factor.DURATION -> R.string.tip_factor_duration
                                TonightTip.Factor.CONSISTENCY -> R.string.tip_factor_consistency
                                TonightTip.Factor.TIMING -> R.string.tip_factor_timing
                            },
                        ),
                        quiet,
                    ),
                )
                TonightTip.Tip.SameBedtime -> TipCard(stringResource(R.string.tip_same), stringResource(R.string.tip_quiet, quiet))
                TonightTip.Tip.KeepIt -> TipCard(stringResource(R.string.tip_keep), null)
            }
        }

        item(key = "week-header") {
            SectionHeader(stringResource(R.string.week_header), action = stringResource(R.string.week_details), onAction = { details = true })
        }
        item(key = "week") {
            OrbitCard(Modifier.fillMaxWidth()) {
                WeekSleepChart(
                    bars = bars(ui, 7, n),
                    bandStart = ((ui.targetMidpoint - ui.targetMinutes / 2) % 1440 + 1440) % 1440,
                    bandEnd = (ui.targetMidpoint + ui.targetMinutes / 2) % 1440,
                    axisLabels = stringResource(R.string.week_axis).split(","),
                )
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.week_caption), style = OrbitTheme.type.caption, color = c.textSecondary)
            }
        }

        if (ui.morningAnchors.isNotEmpty()) {
            item(key = "anchors-header") {
                SectionHeader(stringResource(R.string.morning_anchors_header), action = stringResource(R.string.action_edit), onAction = onEditAnchors)
            }
            item(key = "anchors") {
                Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                    ui.morningAnchors.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                            row.forEach { a ->
                                MiniAnchorTile(
                                    a.habit.name,
                                    if (a.day.done) stringResource(R.string.log_done) else stringResource(R.string.morning_anchor_tap),
                                    a.habit.icon, a.day.done, onClick = { onToggleAnchor(a) },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    picking?.let { which ->
        val base = local ?: return@let
        TimeSheet(
            initial = if (which == "bed") base.bed else base.wake,
            onDismiss = { picking = null },
            onSave = { h, m ->
                val handle = if (which == "bed") DialMath.Handle.BED else DialMath.Handle.WAKE
                val next = DialMath.drag(base, handle, h * 60 + m)
                local = next
                onConfirm(next)
                picking = null
            },
        )
    }
    if (details && n != null) {
        OrbitSheet(onDismiss = { details = false }) {
            Text(stringResource(R.string.weeks_title), style = OrbitTheme.type.titleSm, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            val scores = SleepScore.history(ui.history.map { it.night }, ui.targetMinutes, ui.targetMidpoint).takeLast(28)
            Text(
                if (scores.isEmpty()) stringResource(R.string.weeks_average_none) else stringResource(R.string.weeks_average, scores.average().roundToInt()),
                style = OrbitTheme.type.caption, color = c.textSecondary,
            )
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            WeekSleepChart(
                bars = bars(ui, 28, n).mapIndexed { i, b -> b.copy(label = if (i % 7 == 6) b.label else "") },
                bandStart = ((ui.targetMidpoint - ui.targetMinutes / 2) % 1440 + 1440) % 1440,
                bandEnd = (ui.targetMidpoint + ui.targetMinutes / 2) % 1440,
                axisLabels = stringResource(R.string.week_axis).split(","),
                barWidth = OrbitTheme.sizes.factorBar,
            )
        }
    }
}

/** The last [days] days ending today; today's bar follows the dial live. */
private fun bars(ui: MorningUi, days: Int, live: DialMath.Night): List<SleepBar> {
    val byDate = ui.recent.associateBy { it.date }
    return (days - 1 downTo 0).map { back ->
        val d: LocalDate = ui.today.minusDays(back.toLong())
        val row = byDate[d]
        val isToday = d == ui.today
        SleepBar(
            date = d,
            bed = if (isToday) live.bed else row?.bed,
            wake = if (isToday) live.wake else row?.wake,
            confirmed = row?.confirmed ?: false,
            isToday = isToday,
            label = Format.weekdayLetter(d),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeSheet(initial: LocalDateTime, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    val c = OrbitTheme.colors
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    OrbitSheet(onDismiss) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = c.bgCardRaised,
                    selectorColor = c.textPowder,
                    containerColor = c.bgCard,
                    clockDialSelectedContentColor = c.bgCard,
                    clockDialUnselectedContentColor = c.textSecondary,
                    timeSelectorSelectedContainerColor = c.accentPowderWash,
                    timeSelectorUnselectedContainerColor = c.bgCardRaised,
                    timeSelectorSelectedContentColor = c.textPowder,
                    timeSelectorUnselectedContentColor = c.textPrimary,
                ),
            )
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitButton(stringResource(R.string.time_pick_save), onClick = { onSave(state.hour, state.minute - state.minute % 5) }, modifier = Modifier.fillMaxWidth())
    }
}
