package com.gurnoor.orbit.ui.screens.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.DayPlanEntity
import com.gurnoor.orbit.data.DropEventEntity
import com.gurnoor.orbit.data.DumpItemEntity
import com.gurnoor.orbit.data.PlannedDay
import com.gurnoor.orbit.data.SessionOffer
import com.gurnoor.orbit.data.TaskEntity
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.data.minutes
import com.gurnoor.orbit.data.sizeIsGuess
import com.gurnoor.orbit.domain.ContestFeed
import com.gurnoor.orbit.domain.DropKind
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Energy
import com.gurnoor.orbit.domain.TaskSource
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.domain.XpRules
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.calendar.DayMode
import com.gurnoor.orbit.ui.calendar.YourDayCard
import com.gurnoor.orbit.ui.calendar.YourDayHeader
import com.gurnoor.orbit.ui.calendar.longDuration
import com.gurnoor.orbit.ui.calendar.openCalendarAt
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalendarLine
import com.gurnoor.orbit.ui.components.HeroCard
import com.gurnoor.orbit.ui.components.IconTile
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.LevelBadge
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitRing
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ProgressBar
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TaskRow
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.rows
import com.gurnoor.orbit.ui.shape.hhmm
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate
import java.time.LocalDateTime

data class TodayActions(
    val onSettings: () -> Unit = {},
    val onToggle: (TaskEntity) -> Unit = {},
    val onOpenTask: (TaskEntity) -> Unit = {},
    val onEditPlan: () -> Unit = {},
    val onReveal: () -> Unit = {},
    val onPickOne: () -> Unit = {},
    val onTakeAsItComes: () -> Unit = {},
    val onCompleteThought: (DumpItemEntity) -> Unit = {},
    val onSeeDump: () -> Unit = {},
    val onAdd: (String, com.gurnoor.orbit.domain.TaskSize?) -> Unit = { _, _ -> },
    val onMoveQuick: (TaskEntity) -> Unit = {},
    val onShape: (shift: Boolean) -> Unit = {},
    val onKeepBig3: (TaskEntity) -> Unit = {},
    val onCloseDay: () -> Unit = {},
    val onAddContest: (ContestFeed.Contest) -> Unit = {},
    val onContestMenu: (ContestFeed.Contest) -> Unit = {},
    val onSession: (TodaySession) -> Unit = {},
    val onMoveSession: (SessionOffer) -> Unit = {},
    val onLetSessionGo: (SessionOffer) -> Unit = {},
    val onWeek: (current: Boolean) -> Unit = {},
)

@Composable
fun TodayScreen(ui: TodayUi, a: TodayActions, day: PlannedDay? = null, overlay: (@Composable () -> Unit)? = null) {
    OrbitScreen(overlay = overlay) {
        item(key = "header") { Header(ui, a.onSettings) }
        if (!ui.loaded) return@OrbitScreen
        if (ui.planned) planned(ui, a, day) else fresh(ui, a, day)
        if (ui.showCloseDay) {
            item(key = "close-day") {
                Text(
                    stringResource(R.string.today_close_day),
                    style = OrbitTheme.type.caption,
                    color = OrbitTheme.colors.textPowder,
                    modifier = Modifier
                        .clip(OrbitTheme.shapes.sm)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = a.onCloseDay)
                        .padding(vertical = OrbitTheme.spacing.sm),
                )
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(OrbitTheme.spacing.xs)) }
    }
}

@Composable
private fun Header(ui: TodayUi, onSettings: () -> Unit) {
    val hour = ui.now.hour
    val name = ui.name.trim()
    val greeting = when {
        hour in 4..11 -> if (name.isEmpty()) stringResource(R.string.greeting_morning_plain) else stringResource(R.string.greeting_morning, name)
        hour in 12..16 -> if (name.isEmpty()) stringResource(R.string.greeting_afternoon_plain) else stringResource(R.string.greeting_afternoon, name)
        else -> if (name.isEmpty()) stringResource(R.string.greeting_evening_plain) else stringResource(R.string.greeting_evening, name)
    }
    Row(Modifier.fillMaxWidth().padding(top = OrbitTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Kicker(Format.kickerDate(ui.today))
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            Text(greeting, style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
        }
        Spacer(Modifier.width(OrbitTheme.spacing.sm))
        LevelBadge(ui.level.level, onSettings, stringResource(R.string.cd_settings, ui.level.level))
    }
}

// ---------- 01 · planned ----------

private fun LazyListScope.planned(ui: TodayUi, a: TodayActions, day: PlannedDay?) {
    item(key = "hero") { OrbitHero(ui) }
    item(key = "drop") {
        // Once opened it's gone for the day.
        AnimatedVisibility(ui.drop?.openedAt == null, exit = fadeOut() + shrinkVertically()) {
            LittleSomething(ready = ui.drop != null || ui.anyDoneToday, onOpen = a.onReveal)
        }
    }
    item(key = "three-header") {
        val n = ui.bigThree.size
        val title = when {
            ui.pickedToday -> stringResource(R.string.section_todays_picked)
            n <= 1 -> stringResource(R.string.section_todays_1)
            n == 2 -> stringResource(R.string.section_todays_2)
            else -> stringResource(R.string.section_todays_3)
        }
        SectionHeader(title, action = stringResource(R.string.action_edit), onAction = a.onEditPlan)
    }
    if (ui.tasks.isEmpty()) {
        item(key = "quiet") { Text(stringResource(R.string.empty_today), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary) }
    }
    if (ui.tasks.isNotEmpty()) {
        rows(ui.tasks, "task", { it.id }) { t ->
            TaskRow(
                title = t.title,
                meta = taskMeta(t),
                done = t.status == TaskStatus.DONE,
                onToggle = { a.onToggle(t) },
                onClick = { a.onOpenTask(t) },
                tag = stringResource(R.string.tag_priority, t.priority),
                size = t.effectiveSize, sizeGuess = t.sizeIsGuess, sizeMinutes = t.minutes,
            )
        }
        // §4.3: a Quick task in the Big 3 gets one gentle question, once per task. Never blocks.
        ui.bigThree.firstOrNull { it.status == TaskStatus.OPEN && it.size == com.gurnoor.orbit.domain.TaskSize.QUICK && !it.bigThreeNoteDismissed }?.let { t ->
            item(key = "small-note-${t.id}") { SmallTaskNote({ a.onMoveQuick(t) }, { a.onKeepBig3(t) }) }
        }
    }
    item(key = "add") { QuickAdd(a.onAdd) }
    item(key = "behind") {
        Text(stringResource(R.string.running_behind), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
    }
    rhythms(ui, a)
    todos(ui, a)
    day?.let { yourDay(it, a) }
    item(key = "shape-links") {
        // §5.1 / §5.7: Shape opens from the day; "Shift the rest →" only once an open block's end has passed. Never a notification.
        val nowI = java.time.Instant.now()
        val slipped = ui.tasks.any { it.status == TaskStatus.OPEN && it.scheduledEnd?.isBefore(nowI) == true }
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.md)) {
            com.gurnoor.orbit.ui.components.TextAction(stringResource(R.string.shape_title), { a.onShape(false) })
            com.gurnoor.orbit.ui.components.TextAction(stringResource(R.string.week_open), { a.onWeek(false) })
            if (slipped) com.gurnoor.orbit.ui.components.TextAction(stringResource(R.string.shift_link), { a.onShape(true) }, color = OrbitTheme.colors.textSecondary)
        }
    }
}

/** Today's sessions with their normal check-in, and at most one offer for a day that went by (ORBIT_4_SPEC §2.4). */
private fun LazyListScope.rhythms(ui: TodayUi, a: TodayActions) {
    if (ui.sessions.isNotEmpty()) {
        item(key = "rhythms-header") { SectionHeader(stringResource(R.string.week_today_header)) }
        rows(ui.sessions, "session", { it.session.id }) { s ->
            val ctx = LocalContext.current
            TaskRow(
                s.habit.name, stringResource(R.string.week_session_line, hhmm(s.session.start), ctx.longDuration(s.session.minutes.toLong())),
                s.done, { a.onSession(s) }, onClick = { a.onWeek(true) },
            )
        }
    }
    ui.offer?.let { o ->
        item(key = "offer-${o.old.id}") {
            ChoiceNote(
                stringResource(R.string.week_offer_title, o.name, Format.weekday(o.new.date), hhmm(o.new.span.start)), stringResource(R.string.week_offer_body),
                stringResource(R.string.week_offer_move) to { a.onMoveSession(o) }, stringResource(R.string.week_offer_let_go) to { a.onLetSessionGo(o) },
            )
        }
    }
}

/**
 * #todo thoughts as their own checklist. Ticking one makes it a done task for today, so it moves
 * up into today's list struck through (and unticking it there undoes it). Hidden when there are none.
 */
private fun LazyListScope.todos(ui: TodayUi, a: TodayActions) {
    val todos = ui.inbox.filter { it.tag == DumpTag.TODO }
    if (todos.isEmpty()) return
    item(key = "todo-header") {
        Column {
            SectionHeader(
                stringResource(R.string.todos_header),
                action = pluralStringResource(R.plurals.todos_open, todos.size, todos.size),
                onAction = a.onSeeDump,
            )
            Text(stringResource(R.string.todos_caption_today), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        }
    }
    rows(todos, "todo", { it.id }) { d ->
        val ctx = LocalContext.current
        TaskRow(
            d.text,
            Format.relative(ctx, d.createdAt, ui.today),
            false, { a.onCompleteThought(d) },
            toggleLabel = stringResource(R.string.todo_done_cd, d.text),
        )
    }
}

/** "Your day · today" (CALENDAR_SPEC 6.5): replaces Up next. Hidden without calendar access. */
private fun LazyListScope.yourDay(day: PlannedDay, a: TodayActions) {
    item(key = "day-header") {
        val ctx = LocalContext.current
        YourDayHeader(DayMode.TODAY, day.view.date) { ctx.openCalendarAt(System.currentTimeMillis()) }
    }
    item(key = "day") {
        val cal = OrbitTheme.colors.calendar
        val haptics = LocalHapticFeedback.current
        YourDayCard(
            day = day,
            mode = DayMode.TODAY,
            slots = emptyList(),
            big3Colour = cal.sage,
            contestColour = cal.grape,
            onAcceptBig3 = {},
            onAddContest = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); a.onAddContest(it) },
            onContestMenu = a.onContestMenu,
        )
    }
}

@Composable
private fun OrbitHero(ui: TodayUi) {
    val c = OrbitTheme.colors
    val total = ui.bigThree.size
    val lp = ui.level
    HeroCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(OrbitTheme.spacing.md + OrbitTheme.spacing.xxs / 2)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OrbitRing(done = ui.doneCount, total = total, caption = stringResource(R.string.ring_done))
            Spacer(Modifier.width(OrbitTheme.spacing.md + OrbitTheme.spacing.xxs / 2))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(OrbitIcons.Flame, null, tint = c.textOnPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                    Spacer(Modifier.width(OrbitTheme.spacing.xs))
                    Text(pluralStringResource(R.plurals.planned_days, ui.plannedDays, ui.plannedDays), style = OrbitTheme.type.titleSm, color = c.textOnPowder)
                }
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                Text(
                    when {
                        total > 0 && ui.doneCount == total -> stringResource(R.string.hero_all_done)
                        ui.pickedToday -> stringResource(R.string.hero_picked_this_morning)
                        total <= 1 -> stringResource(R.string.hero_planned_last_night_1)
                        total == 2 -> stringResource(R.string.hero_planned_last_night_2)
                        else -> stringResource(R.string.hero_planned_last_night_3)
                    },
                    style = OrbitTheme.type.caption, color = c.textOnPowder,
                )
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.xp_amount, Format.number(ui.lifetimeXp)), style = OrbitTheme.type.monoNum, color = c.textOnPowder, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.level_at, lp.nextLevel, Format.number(lp.nextThreshold)), style = OrbitTheme.type.caption, color = c.textOnPowder)
                }
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                ProgressBar(lp.fraction, track = c.accentPowderWash, fill = c.textOnPowder)
            }
        }
    }
}

@Composable
private fun LittleSomething(ready: Boolean, onOpen: () -> Unit) {
    OrbitCard(
        Modifier.fillMaxWidth(),
        onClick = if (ready) onOpen else null,
        padding = androidx.compose.foundation.layout.PaddingValues(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(if (ready) OrbitIcons.Gift else OrbitIcons.Lock)
            Spacer(Modifier.width(OrbitTheme.spacing.md))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.drop_title), style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
                Spacer(Modifier.height(OrbitTheme.spacing.xxs / 2))
                Text(
                    stringResource(if (ready) R.string.drop_ready else R.string.drop_locked),
                    style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                )
            }
            if (ready) {
                Spacer(Modifier.width(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.action_open), style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPowder)
            }
        }
    }
}

@Composable
private fun taskMeta(t: TaskEntity): String {
    if (t.status == TaskStatus.DONE && t.completedAt != null) {
        return stringResource(R.string.task_meta_done, Format.time(t.completedAt), XpRules.taskAward(t.effectiveSize))
    }
    val parts = buildList {
        t.context?.let(::add)
        if (t.source == TaskSource.NOTION) add(stringResource(R.string.task_meta_notion))
        if (t.source == TaskSource.DUMP && t.context == null) add(stringResource(R.string.task_meta_dump))
        if (t.note.isNotBlank()) add(t.note.lineSequence().first())
    }
    return parts.joinToString(" · ")
}

@Composable
private fun QuickAdd(onAdd: (String, com.gurnoor.orbit.domain.TaskSize?) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    // The chip follows the words until it's tapped; then it's the user's choice.
    var picked by rememberSaveable { mutableStateOf<com.gurnoor.orbit.domain.TaskSize?>(null) }
    val shown = picked ?: com.gurnoor.orbit.domain.TaskSizer.guess(text).size
    Column {
        OrbitTextField(
            value = text, onValueChange = { text = it },
            placeholder = stringResource(R.string.add_task_hint),
            fill = OrbitTheme.colors.bgBase.copy(alpha = 0f),
            leadingIcon = OrbitIcons.Plus,
            onDone = { onAdd(text, shown); text = ""; picked = null },
            focusBorder = true,
        )
        androidx.compose.animation.AnimatedVisibility(text.isNotBlank()) {
            com.gurnoor.orbit.ui.components.SizeChips(shown, { picked = it }, Modifier.padding(top = OrbitTheme.spacing.xs))
        }
    }
}

/** §4.3 GentleNote: "This one's small. Keep it with your quick ones?" Move it · Keep it here. */
@Composable
private fun SmallTaskNote(onMove: () -> Unit, onKeep: () -> Unit) = ChoiceNote(
    stringResource(R.string.small_note_title), stringResource(R.string.small_note_body),
    stringResource(R.string.small_note_move) to onMove, stringResource(R.string.small_note_keep) to onKeep,
)

/** One gentle question on powder wash, with two answers. */
@Composable
private fun ChoiceNote(title: String, body: String, yes: Pair<String, () -> Unit>, no: Pair<String, () -> Unit>) {
    Column(
        Modifier.fillMaxWidth().clip(OrbitTheme.shapes.note).background(OrbitTheme.colors.accentPowderWash)
            .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
    ) {
        Text(title, style = OrbitTheme.type.label, color = OrbitTheme.colors.textPrimary)
        Text(body, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
            com.gurnoor.orbit.ui.components.TextAction(yes.first, yes.second)
            com.gurnoor.orbit.ui.components.TextAction(no.first, no.second, color = OrbitTheme.colors.textSecondary)
        }
    }
}

// ---------- 06 · fresh start ----------

private fun LazyListScope.fresh(ui: TodayUi, a: TodayActions, day: PlannedDay?) {
    if (!ui.freshDismissed) {
        item(key = "fresh-hero") {
            HeroCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(OrbitTheme.spacing.xl)) {
                Kicker(stringResource(R.string.fresh_kicker), color = OrbitTheme.colors.textOnPowder)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.fresh_headline), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textOnPowder)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.fresh_body), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textOnPowder)
                Spacer(Modifier.height(OrbitTheme.spacing.lg))
                OrbitButton(stringResource(R.string.fresh_pick_one), a.onPickOne, Modifier.fillMaxWidth())
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                OrbitButton(stringResource(R.string.fresh_as_it_comes), a.onTakeAsItComes, Modifier.fillMaxWidth(), style = ButtonStyle.Calm)
            }
        }
    } else {
        item(key = "open-header") { SectionHeader(stringResource(R.string.section_open_tasks)) }
        val open = (ui.tasks + ui.openTasks).distinctBy { it.id }
        if (open.isEmpty()) {
            item(key = "open-empty") { Text(stringResource(R.string.empty_today), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary) }
        }
        if (open.isNotEmpty()) {
            rows(open, "task", { it.id }) { t ->
                TaskRow(t.title, null, t.status == TaskStatus.DONE, { a.onToggle(t) }, onClick = { a.onOpenTask(t) },
                    size = t.effectiveSize, sizeGuess = t.sizeIsGuess, sizeMinutes = t.minutes,
                    tag = stringResource(R.string.tag_priority, t.priority))
            }
        }
        item(key = "add") { QuickAdd(a.onAdd) }
    }
    rhythms(ui, a)
    day?.let { yourDay(it, a) }
    item(key = "week-link") { com.gurnoor.orbit.ui.components.TextAction(stringResource(R.string.week_open), { a.onWeek(false) }) }
    if (ui.inbox.isNotEmpty()) {
        item(key = "head-header") {
            SectionHeader(
                pluralStringResource(R.plurals.section_from_head, ui.inbox.size, ui.inbox.size),
                action = stringResource(R.string.action_see_all), onAction = a.onSeeDump,
            )
        }
        val thoughts = ui.inbox.take(3)
        rows(thoughts, "thought", { it.id }) { d ->
            val ctx = LocalContext.current
            TaskRow(
                d.text,
                stringResource(R.string.task_meta_dump) + " · " + Format.relative(ctx, d.createdAt, ui.today).lowercase(),
                false, { a.onCompleteThought(d) },
                tag = when (d.tag) {
                    DumpTag.IDEA -> stringResource(R.string.tag_idea)
                    DumpTag.WORRY -> stringResource(R.string.tag_worry)
                    else -> stringResource(R.string.tag_todo)
                },
            )
        }
    }
    item(key = "nothing-resets") {
        Text(
            if (ui.plannedDays > 0) stringResource(R.string.fresh_nothing_resets, ui.plannedDays) else stringResource(R.string.fresh_nothing_resets_zero),
            style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
        )
    }
}

// ---------- Previews ----------

private val previewNow = LocalDateTime.of(2026, 11, 8, 7, 42)

private fun sampleTasks() = listOf(
    TaskEntity(1, "Read chapter 4", priority = 1, slot = 1, source = TaskSource.NOTION, context = "Due 5 PM", plannedFor = previewNow.toLocalDate(), createdAt = previewNow),
    TaskEntity(2, "Fix login page", priority = 2, slot = 2, context = "Block 2–4 PM", plannedFor = previewNow.toLocalDate(), createdAt = previewNow),
    TaskEntity(3, "Codeforces — 2 Div2 C problems", priority = 3, slot = 3, status = TaskStatus.DONE, completedAt = previewNow.withHour(7).withMinute(10), plannedFor = previewNow.toLocalDate(), createdAt = previewNow),
)

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun TodayPreview() = OrbitTheme {
    TodayScreen(
        TodayUi(
            loaded = true, today = previewNow.toLocalDate(), now = previewNow, name = "Singh", lifetimeXp = 1240, plannedDays = 23,
            plan = DayPlanEntity(previewNow.toLocalDate(), Energy.FULL, setAt = previewNow.minusHours(10)),
            tasks = sampleTasks(),
            drop = DropEventEntity(previewNow.toLocalDate(), DropKind.XP, xp = 40),
            events = listOf(EventLine("10:00", "MA101 lecture", "L3 · 1h"), EventLine("14:00", "Deep work: login page", "Focus block · 2h")),
        ),
        TodayActions(),
    )
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun FreshPreview() = OrbitTheme {
    TodayScreen(
        TodayUi(
            loaded = true, today = LocalDate.of(2026, 11, 9), now = previewNow.plusDays(1).withHour(9), name = "Singh", lifetimeXp = 1240, plannedDays = 23,
            inbox = listOf(
                DumpItemEntity(1, "Ask the library about a study room", DumpTag.TODO, previewNow),
                DumpItemEntity(2, "Check when the summer lab opens", DumpTag.TODO, previewNow.minusDays(1)),
            ),
            events = listOf(EventLine("10:00", "MA101 lecture", "L3 · 1h"), EventLine("14:00", "Deep work: login page", "Focus block · 2h")),
        ),
        TodayActions(),
    )
}

