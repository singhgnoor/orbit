package com.gurnoor.orbit.ui.screens.log

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.zIndex
import androidx.health.connect.client.PermissionController
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.HabitEntity
import com.gurnoor.orbit.domain.HabitKind
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.combinedClickableCompat
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.ui.week.RhythmSheet
import com.gurnoor.orbit.ui.week.WeekSnackbar
import com.gurnoor.orbit.ui.week.rhythmCaption

/** L4 · Choose your anchors (`35:742`). */
@Composable
fun AnchorsScreen(vm: AnchorsViewModel, ui: AnchorsUi) {
    val c = OrbitTheme.colors
    val ctx = LocalContext.current
    var explain by rememberSaveable { mutableStateOf<Needs?>(null) }
    var askHandle by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }

    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { vm.refreshPermissions() }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshPermissions() }

    fun granted(n: Needs) = when (n) {
        Needs.NONE -> true
        Needs.USAGE -> ui.hasUsage
        Needs.HEALTH -> ui.hasHealth
        Needs.CALENDAR -> ui.hasCalendar
    }
    fun explained(n: Needs) = when (n) {
        Needs.NONE -> true
        Needs.USAGE -> ui.usageExplained
        Needs.HEALTH -> ui.healthExplained
        Needs.CALENDAR -> ui.calendarExplained
    }
    fun onAdd(idea: AnchorIdea) {
        vm.add(idea)
        if (idea.template.kind == HabitKind.AUTO_CODEFORCES && ui.handle.isBlank()) askHandle = true
        if (!granted(idea.needs) && !explained(idea.needs)) explain = idea.needs
    }

    OrbitScreen(overlay = { WeekSnackbar { vm.undo(it) } }) {
        item(key = "header") {
            Column(Modifier.padding(top = OrbitTheme.spacing.xs)) {
                Kicker(stringResource(R.string.anchors_kicker, ui.active.size))
                Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                Text(stringResource(R.string.anchors_title), style = OrbitTheme.type.titleLg, color = c.textPrimary)
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                Text(stringResource(R.string.anchors_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            }
        }
        item(key = "active-header") { SectionHeader(stringResource(R.string.anchors_active_header)) }
        item(key = "active") {
            ActiveList(ui, onReorder = vm::reorder, onArchive = vm::archive, onTap = { h -> if (h.kind == HabitKind.AUTO_CODEFORCES) askHandle = true else editing = h.id })
        }
        if (ui.active.size >= 6) {
            item(key = "many") { Text(stringResource(R.string.anchors_many), style = OrbitTheme.type.caption, color = c.textSecondary) }
        }
        item(key = "always") {
            OrbitCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(dp0())) {
                AlwaysRow(OrbitIcons.Loader, stringResource(R.string.anchors_mood), stringResource(R.string.anchors_mood_detail))
                HorizontalDivider(color = c.lineHairline, thickness = OrbitTheme.sizes.hairline)
                AlwaysRow(OrbitIcons.Moon, stringResource(R.string.anchors_sleep), stringResource(R.string.anchors_sleep_detail))
            }
        }
        item(key = "ideas-header") { SectionHeader(stringResource(R.string.anchors_ideas_header)) }
        val activeNames = ui.active.map { it.name.lowercase() }.toSet()
        val missingDefaults = AnchorIdeas.defaults.filter { it.template.name.lowercase() !in activeNames }
        listOf(
            R.string.anchors_group_body to AnchorIdeas.BODY,
            R.string.anchors_group_mind to AnchorIdeas.MIND,
            R.string.anchors_group_work to AnchorIdeas.WORK,
            R.string.anchors_group_people to AnchorIdeas.PEOPLE,
        ).forEach { (label, group) ->
            val ideas = AnchorIdeas.all.filter { it.group == group } + if (group == AnchorIdeas.WORK) missingDefaults else emptyList()
            item(key = "group-$group") {
                Column {
                    Text(stringResource(label), style = OrbitTheme.type.label, color = c.textSecondary)
                    Spacer(Modifier.height(OrbitTheme.spacing.sm))
                    Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                        ideas.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.sm)) {
                                pair.forEach { idea ->
                                    IdeaTile(idea, idea.template.name.lowercase() in activeNames, onAdd = { onAdd(idea) }, onRemove = { vm.remove(idea) }, modifier = Modifier.weight(1f).fillMaxHeight())
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        item(key = "footer") {
            Text(stringResource(R.string.anchors_footer), style = OrbitTheme.type.caption, color = c.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }

    ui.active.firstOrNull { it.id == editing }?.let { h ->
        RhythmSheet(h, ui.everyday, onDismiss = { editing = null }, onSave = { vm.save(it) }, onPutAway = { vm.archive(it) }, onHandOver = { vm.handOver(it) })
    }
    explain?.let { n ->
        val (title, body) = when (n) {
            Needs.USAGE -> R.string.explain_usage_title to R.string.explain_usage_body
            Needs.HEALTH -> R.string.explain_health_title to R.string.explain_health_body
            Needs.CALENDAR -> R.string.explain_calendar_title to R.string.explain_calendar_body
            Needs.NONE -> return@let
        }
        OrbitSheet(onDismiss = { vm.markExplained(n); explain = null }) {
            Text(stringResource(title), style = OrbitTheme.type.titleSm, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(stringResource(body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            OrbitButton(
                stringResource(if (n == Needs.HEALTH) R.string.explain_allow_health else R.string.explain_allow),
                onClick = {
                    vm.markExplained(n)
                    explain = null
                    when (n) {
                        Needs.USAGE -> runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                        }.recoverCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                        Needs.HEALTH -> if (ui.healthAvailable) runCatching { healthLauncher.launch(vm.healthPermissions) }
                        Needs.CALENDAR -> calendarLauncher.launch(Manifest.permission.READ_CALENDAR)
                        Needs.NONE -> Unit
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            CalmLink(stringResource(R.string.explain_later), { vm.markExplained(n); explain = null }, Modifier.fillMaxWidth())
        }
    }
    if (askHandle) {
        var text by rememberSaveable { mutableStateOf(ui.handle) }
        OrbitSheet(onDismiss = { askHandle = false }) {
            Text(stringResource(R.string.handle_title), style = OrbitTheme.type.titleSm, color = c.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.xs))
            Text(stringResource(R.string.handle_body), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitTextField(text, { text = it.trim().take(32) }, placeholder = stringResource(R.string.handle_hint), onDone = { vm.setHandle(text); askHandle = false }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitButton(stringResource(R.string.handle_save), onClick = { vm.setHandle(text); askHandle = false }, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun dp0() = androidx.compose.ui.unit.Dp(0f)

@Composable
private fun tagFor(h: HabitEntity, ui: AnchorsUi): Pair<String, Boolean> {
    val needs = AnchorIdeas.needsFor(h.kind)
    val allowed = when (needs) {
        Needs.NONE -> true
        Needs.USAGE -> ui.hasUsage
        Needs.HEALTH -> ui.hasHealth
        Needs.CALENDAR -> ui.hasCalendar
    } && !(h.kind == HabitKind.AUTO_CODEFORCES && ui.handle.isBlank())
    if (h.kind == HabitKind.AUTO_CODEFORCES && ui.handle.isBlank()) return stringResource(R.string.anchors_tag_cf_handle) to false
    if (h.kind.isAuto && !allowed) return stringResource(R.string.anchors_tag_waiting) to false
    return when (h.kind) {
        HabitKind.MANUAL -> stringResource(R.string.anchors_tag_tap) to false
        HabitKind.AUTO_CODEFORCES -> stringResource(R.string.anchors_tag_auto_codeforces) to true
        HabitKind.AUTO_PLAN, HabitKind.AUTO_DUMP_CLEARED -> stringResource(R.string.anchors_tag_auto_orbit) to true
        HabitKind.AUTO_STEPS -> stringResource(R.string.anchors_tag_auto_health) to true
        HabitKind.AUTO_NO_PHONE_MORNING, HabitKind.AUTO_SCREEN_OFF -> stringResource(R.string.anchors_tag_auto_screen) to true
        HabitKind.AUTO_FOCUS_BLOCK -> stringResource(R.string.anchors_tag_auto_calendar) to true
        HabitKind.AUTO_MOOD_NOTE -> stringResource(R.string.anchors_tag_auto_mood) to true
    }
}

/** One white card of rows. Grip drags to reorder; swipe left archives (history stays). */
@Composable
private fun ActiveList(ui: AnchorsUi, onReorder: (List<HabitEntity>) -> Unit, onArchive: (HabitEntity) -> Unit, onTap: (HabitEntity) -> Unit) {
    val c = OrbitTheme.colors
    val items = remember(ui.active) { ui.active.toMutableStateList() }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var rowH by remember { mutableIntStateOf(1) }
    val moveUp = stringResource(R.string.anchors_move_up)
    val moveDown = stringResource(R.string.anchors_move_down)

    fun move(from: Int, to: Int) {
        if (to !in items.indices || from == to) return
        items.add(to, items.removeAt(from))
    }

    OrbitCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(dp0())) {
        items.forEachIndexed { index, h ->
            key(h.id) {
                val isDragged = dragging == h.id
                val state = rememberSwipeToDismissBoxState()
                LaunchedEffect(state.currentValue) {
                    if (state.currentValue == SwipeToDismissBoxValue.EndToStart) onArchive(h)
                }
                Box(
                    Modifier
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragged) dragY else 0f }
                        .onSizeChanged { rowH = it.height.coerceAtLeast(1) },
                ) {
                    SwipeToDismissBox(
                        state = state,
                        enableDismissFromStartToEnd = false,
                        backgroundContent = {
                            Box(Modifier.fillMaxSize().background(c.bgCardRaised).padding(horizontal = OrbitTheme.spacing.lg), contentAlignment = Alignment.CenterEnd) {
                                Text(stringResource(R.string.anchors_archive), style = OrbitTheme.type.label, color = c.textSecondary)
                            }
                        },
                    ) {
                        val (tag, auto) = tagFor(h, ui)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(c.bgCard)
                                .combinedClickableCompat(onClick = { onTap(h) })
                                .semantics {
                                    customActions = listOf(
                                        CustomAccessibilityAction(moveUp) { move(index, index - 1); onReorder(items.toList()); true },
                                        CustomAccessibilityAction(moveDown) { move(index, index + 1); onReorder(items.toList()); true },
                                    )
                                }
                                .heightIn(min = OrbitTheme.sizes.touchTarget + OrbitTheme.spacing.sm)
                                .padding(end = OrbitTheme.spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val dragCd = stringResource(R.string.anchors_drag_cd, h.name)
                            Box(
                                Modifier
                                    .size(OrbitTheme.sizes.touchTarget)
                                    .semantics { contentDescription = dragCd }
                                    .pointerInput(h.id) {
                                        detectDragGestures(
                                            onDragStart = { dragging = h.id; dragY = 0f },
                                            onDrag = { ch, d ->
                                                ch.consume()
                                                dragY += d.y
                                                val i = items.indexOfFirst { it.id == h.id }
                                                if (dragY > rowH / 2f && i < items.lastIndex) { move(i, i + 1); dragY -= rowH }
                                                else if (dragY < -rowH / 2f && i > 0) { move(i, i - 1); dragY += rowH }
                                            },
                                            onDragEnd = { dragging = null; dragY = 0f; onReorder(items.toList()) },
                                            onDragCancel = { dragging = null; dragY = 0f },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(OrbitIcons.Grip, null, tint = c.textMuted, modifier = Modifier.size(OrbitTheme.sizes.icon))
                            }
                            Box(Modifier.size(OrbitTheme.sizes.anchorIconChip).clip(OrbitTheme.shapes.md).background(c.accentPowderWash), contentAlignment = Alignment.Center) {
                                Icon(OrbitIcons.logIcon(h.icon), null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                            }
                            Spacer(Modifier.width(OrbitTheme.spacing.md))
                            Column(Modifier.weight(1f).padding(vertical = OrbitTheme.spacing.sm)) {
                                Text(h.name, style = OrbitTheme.type.bodyStrong, color = c.textPrimary)
                                Text(rhythmCaption(h), style = OrbitTheme.type.caption, color = c.textSecondary)
                            }
                            Spacer(Modifier.width(OrbitTheme.spacing.xs))
                            Box(
                                Modifier.widthIn(max = OrbitTheme.sizes.anchorTagMax).clip(OrbitTheme.shapes.pill).background(if (auto) c.accentPowderWash else c.bgCardRaised)
                                    .padding(horizontal = OrbitTheme.spacing.sm, vertical = OrbitTheme.spacing.xxs),
                            ) {
                                Text(tag, style = OrbitTheme.type.caption, color = if (auto) c.textPowder else c.textSecondary)
                            }
                        }
                    }
                }
                if (index < items.lastIndex) HorizontalDivider(color = c.lineHairline, thickness = OrbitTheme.sizes.hairline)
            }
        }
    }
    // Keep the local order in sync with the database after archive/add.
    LaunchedEffect(ui.active.map { it.id }) { if (dragging == null && items.map { it.id } != ui.active.map { it.id }) { items.clear(); items.addAll(ui.active) } }
}

@Composable
private fun AlwaysRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(OrbitTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(OrbitTheme.sizes.anchorIconChip).clip(OrbitTheme.shapes.md).background(c.bgCardRaised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
        }
        Spacer(Modifier.width(OrbitTheme.spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = OrbitTheme.type.bodyStrong, color = c.textPrimary)
            Text(detail, style = OrbitTheme.type.caption, color = c.textSecondary)
        }
        Text(stringResource(R.string.anchors_always_on), style = OrbitTheme.type.caption, color = c.textMuted)
    }
}

@Composable
private fun IdeaTile(idea: AnchorIdea, active: Boolean, onAdd: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val h = idea.template
    val source = when (h.kind) {
        HabitKind.MANUAL -> stringResource(R.string.anchors_tag_tap)
        HabitKind.AUTO_CODEFORCES -> stringResource(R.string.anchors_tag_auto_codeforces)
        HabitKind.AUTO_PLAN, HabitKind.AUTO_DUMP_CLEARED -> stringResource(R.string.anchors_tag_auto_orbit)
        HabitKind.AUTO_STEPS -> stringResource(R.string.anchors_tag_auto_health)
        HabitKind.AUTO_NO_PHONE_MORNING, HabitKind.AUTO_SCREEN_OFF -> stringResource(R.string.anchors_tag_auto_screen)
        HabitKind.AUTO_FOCUS_BLOCK -> stringResource(R.string.anchors_tag_auto_calendar)
        HabitKind.AUTO_MOOD_NOTE -> stringResource(R.string.anchors_tag_auto_mood)
    }
    val addCd = stringResource(if (active) R.string.anchors_added_cd else R.string.anchors_add_cd, h.name)
    OrbitCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(OrbitTheme.sizes.anchorIconChip).clip(OrbitTheme.shapes.md).background(c.bgCardRaised), contentAlignment = Alignment.Center) {
                Icon(OrbitIcons.logIcon(h.icon), null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(OrbitTheme.sizes.touchTarget)
                    .clip(CircleShape)
                    .combinedClickableCompat(onClick = { if (active) onRemove() else onAdd() }, role = Role.Button)
                    .semantics { contentDescription = addCd },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(OrbitTheme.sizes.anchorMark + OrbitTheme.spacing.xs).clip(CircleShape).background(c.accentPowderWash), contentAlignment = Alignment.Center) {
                    Icon(if (active) OrbitIcons.Check else OrbitIcons.Plus, null, tint = c.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm))
                }
            }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(h.name, style = OrbitTheme.type.bodyStrong, color = c.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(h.scheduleCaption, style = OrbitTheme.type.caption, color = c.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(source, style = OrbitTheme.type.caption, color = if (h.kind.isAuto) c.textPowder else c.textMuted)
    }
}
