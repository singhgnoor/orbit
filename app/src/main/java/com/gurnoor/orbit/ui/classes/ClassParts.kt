package com.gurnoor.orbit.ui.classes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.CourseEntity
import com.gurnoor.orbit.data.Subject
import com.gurnoor.orbit.domain.CalColour
import com.gurnoor.orbit.domain.ClassRules
import com.gurnoor.orbit.domain.ClassSlot
import com.gurnoor.orbit.ui.calendar.hm
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

fun dayShort(d: Int): String = DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
private fun dayFull(d: Int): String = DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
private fun dayNarrow(d: Int): String = DayOfWeek.of(d).getDisplayName(TextStyle.NARROW, Locale.ENGLISH)
fun shortDay(d: LocalDate): String = "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"

/** The one powder hero (K1): the week as a grid. Days and hours stretch to hold every class. */
@Composable
fun WeekHero(subjects: List<Subject>, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    val sz = OrbitTheme.sizes
    val ctx = LocalContext.current
    val all = subjects.flatMap { s -> s.slots.map { s to it } }
    val lastDay = maxOf(5, all.maxOfOrNull { it.second.day } ?: 5)
    val from = minOf(9 * 60, (all.minOfOrNull { it.second.startMin } ?: (9 * 60)) / 60 * 60)
    val to = maxOf(17 * 60, minOf(1440, ((all.maxOfOrNull { it.second.startMin + it.second.minutes } ?: 0) + 59) / 60 * 60))
    HeroCard(modifier.fillMaxWidth()) {
        Kicker(stringResource(R.string.class_hero_kicker), color = c.textOnPowder)
        Spacer(Modifier.height(sp.sm))
        Text(
            if (all.isEmpty()) stringResource(R.string.class_hero_empty)
            else pluralStringResource(R.plurals.class_hero_title, all.size, all.size, ctx.longDuration(all.sumOf { it.second.minutes }.toLong())),
            style = OrbitTheme.type.titleMd, color = c.textOnPowder,
        )
        Spacer(Modifier.height(sp.xs))
        Text(stringResource(if (all.isEmpty()) R.string.class_hero_empty_body else R.string.class_hero_body), style = OrbitTheme.type.caption, color = c.textOnPowder)
        Spacer(Modifier.height(sp.md))
        Row(horizontalArrangement = Arrangement.spacedBy(sz.nudge)) {
            // The hours, every third one, so an early or late class reads as such.
            Column(Modifier.clearAndSetSemantics { }) {
                Text("", style = OrbitTheme.type.label11)
                Spacer(Modifier.height(sp.xxs))
                BoxWithConstraints(Modifier.width(sp.md).height(sz.weekGridHeight)) {
                    val perMin = maxHeight / (to - from).toFloat()
                    (from until to step 180).forEach { m ->
                        Text("%02d".format(m / 60), style = OrbitTheme.type.label9, color = c.textOnPowder, modifier = Modifier.offset(y = perMin * (m - from)))
                    }
                }
            }
            (1..lastDay).forEach { day ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(dayNarrow(day), style = OrbitTheme.type.label11, color = c.textOnPowder, modifier = Modifier.clearAndSetSemantics { })
                    Spacer(Modifier.height(sp.xxs))
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().height(sz.weekGridHeight).clip(OrbitTheme.shapes.sm).background(c.bgCard.copy(alpha = 0.35f)),
                    ) {
                        val perMin = maxHeight / (to - from).toFloat()
                        lanes(all.filter { it.second.day == day }).forEach { (item, lane, count) ->
                            val (subject, slot) = item
                            val w = maxWidth / count
                            val len = minOf(slot.minutes, to - slot.startMin)
                            Row(
                                Modifier.offset(x = w * lane, y = perMin * (slot.startMin - from)).width(w).height(maxOf(perMin * len, sp.sm))
                                    .padding(horizontal = sz.hairline, vertical = sz.hairline)
                                    .clip(OrbitTheme.shapes.xs).background(c.bgCard)
                                    .clearAndSetSemantics { contentDescription = "${subject.title}, ${dayFull(day)} ${hm(slot.startMin)}" },
                            ) {
                                Box(Modifier.width(sz.weekMiniBar).fillMaxHeight().background(c.calendar.forKey(subject.colour.key)!!))
                                Text(
                                    subject.label, style = OrbitTheme.type.label9, color = c.textPrimary, maxLines = 1, softWrap = false,
                                    overflow = TextOverflow.Clip, modifier = Modifier.padding(start = sz.nudge),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Overlapping classes share the width: (item, its lane, how many lanes its cluster needs). */
internal fun <T> lanes(items: List<Pair<T, ClassSlot>>): List<Triple<Pair<T, ClassSlot>, Int, Int>> {
    val out = mutableListOf<Triple<Pair<T, ClassSlot>, Int, Int>>()
    val cluster = mutableListOf<Pair<Pair<T, ClassSlot>, Int>>()
    val ends = mutableListOf<Int>()
    fun flush() { cluster.forEach { out += Triple(it.first, it.second, ends.size) }; cluster.clear(); ends.clear() }
    for (item in items.sortedBy { it.second.startMin }) {
        val s = item.second
        if (ends.isNotEmpty() && ends.all { it <= s.startMin }) flush()
        val free = ends.indexOfFirst { it <= s.startMin }
        val lane = if (free >= 0) free.also { ends[it] = s.startMin + s.minutes } else ends.size.also { ends += s.startMin + s.minutes }
        cluster += item to lane
    }
    flush()
    return out
}

/** M T W T F S S: tap as many as you like. */
@Composable
fun DayToggles(days: Set<Int>, onChange: (Set<Int>) -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xxs)) {
        (1..7).forEach { d ->
            val on = d in days
            Box(
                Modifier.weight(1f).height(OrbitTheme.sizes.touchTarget).clip(OrbitTheme.shapes.md)
                    .background(if (on) c.accentPowderWash else c.bgCardRaised)
                    .border(OrbitTheme.sizes.selectedBorder, if (on) c.accentPowder else Color.Transparent, OrbitTheme.shapes.md)
                    .toggleable(value = on, role = Role.Checkbox) { onChange(if (it) days + d else days - d) }
                    .semantics { contentDescription = dayFull(d) },
                contentAlignment = Alignment.Center,
            ) {
                Text(dayNarrow(d), style = OrbitTheme.type.bodyStrong, color = if (on) c.textPowder else c.textSecondary, modifier = Modifier.clearAndSetSemantics { })
            }
        }
    }
}

/** "Starts 10:00": label over a mono time; tap to change. */
@Composable
fun TimeTile(label: String, minutes: Int, onClick: () -> Unit, modifier: Modifier = Modifier) = LabelTile(label, hm(minutes), onClick, modifier)

@Composable
fun LabelTile(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(OrbitTheme.shapes.md).background(OrbitTheme.colors.bgCardRaised).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
    ) {
        Text(label, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        Text(value, style = OrbitTheme.type.monoMd, color = OrbitTheme.colors.textPrimary, maxLines = 1)
    }
}

/** Every hour and every five minutes as a grid, so any time is two taps. */
@Composable
fun TimeGridSheet(title: String, minutes: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var hour by rememberSaveable { mutableIntStateOf(minutes / 60 % 24) }
    var minute by rememberSaveable { mutableIntStateOf(minutes % 60) }
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    OrbitSheet(onDismiss = onDismiss) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = OrbitTheme.type.titleMd, color = c.textPrimary, modifier = Modifier.weight(1f))
                Text(hm(hour * 60 + minute), style = OrbitTheme.type.titleLg, color = c.textPrimary)
            }
            Spacer(Modifier.height(sp.md))
            Kicker(stringResource(R.string.class_hour))
            Spacer(Modifier.height(sp.xs))
            // Mornings first: the small hours sit at the end, out of the way.
            Cells((0 until 24).map { (it + 6) % 24 }, hour, R.string.class_hour_cd) { hour = it }
            Spacer(Modifier.height(sp.md))
            Kicker(stringResource(R.string.class_minute))
            Spacer(Modifier.height(sp.xs))
            Cells((0 until 60 step 5).toList(), minute, R.string.class_minute_cd) { minute = it }
        }
        Spacer(Modifier.height(sp.lg))
        OrbitButton(stringResource(R.string.action_save), { onSave(hour * 60 + minute) }, Modifier.fillMaxWidth(), style = ButtonStyle.Raised)
    }
}

@Composable
private fun Cells(values: List<Int>, picked: Int, cd: Int, onPick: (Int) -> Unit) {
    val c = OrbitTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xxs)) {
        values.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xxs)) {
                row.forEach { v ->
                    val on = v == picked
                    val label = stringResource(cd, v)
                    Box(
                        Modifier.weight(1f).heightIn(min = OrbitTheme.sizes.chipLarge).clip(OrbitTheme.shapes.md)
                            .background(if (on) c.accentPowderWash else c.bgCardRaised)
                            .border(OrbitTheme.sizes.selectedBorder, if (on) c.accentPowder else Color.Transparent, OrbitTheme.shapes.md)
                            .clickable(role = Role.RadioButton) { onPick(v) }
                            .semantics { contentDescription = label; selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("%02d".format(v), style = OrbitTheme.type.monoNum, color = if (on) c.textPowder else c.textPrimary, modifier = Modifier.clearAndSetSemantics { })
                    }
                }
            }
        }
    }
}

@Preview(widthDp = 412, showBackground = true)
@Composable
private fun PartsPreview() = OrbitTheme {
    fun slot(d: Int, h: Int, m: Int = 60) = ClassSlot(0, d, LocalTime.of(h, 0), m)
    Column(Modifier.background(OrbitTheme.colors.bgBase).padding(OrbitTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.md)) {
        WeekHero(
            listOf(
                Subject(CourseEntity(1, 1, "", "CS301 Algorithms"), listOf(slot(1, 10), slot(3, 10), slot(5, 10)), CalColour.BLUEBERRY),
                Subject(CourseEntity(2, 1, "", "Linear Algebra"), listOf(slot(2, 8), slot(3, 10, 90), slot(7, 18)), CalColour.SAGE),
            ),
        )
        DayToggles(setOf(1, 3, 5), {})
        TimeTile("Starts", 600, {})
    }
}
