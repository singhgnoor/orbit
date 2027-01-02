package com.gurnoor.orbit.ui.screens.dump

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.DumpItemEntity
import com.gurnoor.orbit.domain.DumpTag
import com.gurnoor.orbit.domain.Triage
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.rows
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import com.gurnoor.orbit.ui.calendar.OfferActions
import com.gurnoor.orbit.ui.calendar.OfferUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** "On calendar · Tue 10:00" + its colour dot (CALENDAR_SPEC 6.2). */
data class OnCalendar(val colorKey: String?, val label: String)

data class DumpUi(
    val inbox: List<DumpItemEntity> = emptyList(),
    val notesCount: Int = 0,
    val today: LocalDate = LocalDate.now(),
    val onCalendar: Map<Long, OnCalendar> = emptyMap(),
    /** Quick capture: the explainer hasn't been answered yet (shown once, the first time the tab opens). */
    val explainQuickCapture: Boolean = false,
    /** False only until the first read from the database. */
    val loaded: Boolean = true,
)

/** One calm undo line. */
data class Snack(val message: Int, val undo: suspend () -> Unit)

/** Everything the Dump page shows, from the database. */
fun dumpUi(c: AppContainer): Flow<DumpUi> = combine(c.dump.inboxWithCalendar, c.notes.all, c.db.calendar().events(), c.settings.settings) { inbox, notes, ledger, s ->
    val zone = c.clock.zone()
    val todayStart = c.clock.dayClock().startOf(c.clock.today()).atZone(zone).toInstant()
    val byDump = ledger.mapNotNull { row -> row.sourceRef?.removePrefix("dump:")?.toLongOrNull()?.let { it to row } }.toMap()
    // Calendar items stay in the inbox (with their meta) until their event has passed.
    val shown = inbox.filter { it.triagedTo == Triage.NONE || byDump[it.id]?.let { r -> r.end > todayStart } == true }
    val meta = shown.mapNotNull { item ->
        val row = byDump[item.id] ?: return@mapNotNull null
        val start = row.start.atZone(zone)
        val label = if (row.allDay) com.gurnoor.orbit.ui.calendar.weekday(row.start.atZone(java.time.ZoneOffset.UTC).toLocalDate())
        else "${com.gurnoor.orbit.ui.calendar.weekday(start.toLocalDate())} ${com.gurnoor.orbit.ui.calendar.hm(start.hour * 60 + start.minute)}"
        item.id to OnCalendar(row.colorKey, label)
    }.toMap()
    DumpUi(shown, notes.size, c.clock.today(), meta, explainQuickCapture = !s.quickCaptureExplained)
}.flowOn(Dispatchers.Default)

class DumpViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<DumpUi> = dumpUi(c)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.gurnoor.orbit.ui.WarmPages.takeDump(c.clock.today()) ?: DumpUi(loaded = false))

    private val _offer = MutableStateFlow<OfferUi?>(null)
    val offer: StateFlow<OfferUi?> = _offer
    private val _snack = MutableStateFlow<Snack?>(null)
    val snack: StateFlow<Snack?> = _snack
    private var noteJob: Job? = null
    /** A dump with a date that arrived before calendar access was decided (offered once it is). */
    private var pendingOfferId: Long? = null

    /** The pending quick-capture offer that's open now (its flag clears when the sheet closes). */
    private var pendingShownId: Long? = null

    init {
        // QUICK_CAPTURE_SPEC 6.8: a time heard while locked gets C1 the next time this tab opens, newest only.
        viewModelScope.launch {
            val p = c.db.dump().pendingOffers().firstOrNull() ?: return@launch
            if (!c.dumpCalendar.canOffer(p)) { c.dump.setOfferPending(p.id, false); return@launch }
            delay(300)
            pendingShownId = p.id
            offerFor(p)
        }
        viewModelScope.launch {
            c.calendarService.access.collect { a ->
                val id = pendingOfferId ?: return@collect
                if (a.read && a.write) { pendingOfferId = null; c.db.dump().byId(id)?.let { offerFor(it) } }
            }
        }
    }

    /** Saving always saves the item first; then, if it has a date or time, the sheet slides up (~300 ms). */
    fun capture(text: String, tag: DumpTag) = viewModelScope.launch {
        val id = c.dump.capture(text, tag) ?: return@launch
        val item = c.db.dump().byId(id) ?: return@launch
        val parsed = c.dumpCalendar.parse(item) ?: return@launch
        val s = c.settings.current()
        if (!c.dumpCalendar.canOffer(item)) {
            // First calendar moment and nothing decided yet: the calm explainer comes first.
            if (!s.useFakeCalendar && !s.calendarFeatureExplained && !(c.calendarService.access.value.read && c.calendarService.access.value.write)) {
                pendingOfferId = id
                c.calendarService.requestExplainer()
            }
            return@launch
        }
        delay(300)
        offerFor(c.db.dump().byId(id) ?: return@launch, parsed)
    }

    private suspend fun offerFor(item: DumpItemEntity, parsed: com.gurnoor.orbit.domain.ParsedDump? = null) {
        if (!c.dumpCalendar.canOffer(item)) return
        val p = parsed ?: com.gurnoor.orbit.domain.ParsedDump.fromJson(item.parsedJson) ?: c.dumpCalendar.parse(item) ?: return
        val edit = c.dumpCalendar.initialEdit(p)
        _offer.value = OfferUi(item.id, item.text, edit, fallbackReminder = c.settings.current().fallbackReminderMinutes, today = c.clock.today())
        refreshNote()
    }

    /** Debug + tests: open the offer for an existing item (e.g. the seeded "deep work 90 min today at 2"). */
    fun offerExisting(itemId: Long, editing: Boolean = false) = viewModelScope.launch {
        val item = c.db.dump().byId(itemId) ?: return@launch
        offerFor(item)
        if (editing) _offer.update { it?.copy(editing = true) }
    }

    private fun refreshNote() {
        noteJob?.cancel()
        val o = _offer.value ?: return
        noteJob = viewModelScope.launch {
            val note = c.dumpCalendar.note(o.edit)
            _offer.update { it?.copy(note = note) }
        }
    }

    val offerActions = OfferActions(
        onEdit = { _offer.update { it?.copy(editing = true) } },
        onChange = { e -> _offer.update { it?.copy(edit = e) }; refreshNote() },
        onAdd = { add() },
        onNotNow = { _offer.value?.let { o -> c.scope.launch { c.dumpCalendar.dismiss(o.itemId) } } },
        onKeepThought = { _offer.value?.let { o -> c.scope.launch { c.dumpCalendar.dismiss(o.itemId) } } },
        onClosed = {
            _offer.value?.let { o -> c.scope.launch { c.dump.setOfferPending(o.itemId, false) } }
            pendingShownId = null
            _offer.value = null
        },
    )

    /** Double taps are ignored while writing; the service's sourceRef dedupe is the second guard. */
    private fun add() {
        val o = _offer.value ?: return
        if (o.writing || o.added) return
        _offer.value = o.copy(writing = true)
        c.scope.launch {
            val item = c.db.dump().byId(o.itemId)
            if (item == null) { _offer.update { it?.copy(writing = false) }; return@launch }
            if (o.edit.kind == com.gurnoor.orbit.domain.EventKind.DEADLINE) {
                val taskId = c.dumpCalendar.makeTask(item, o.edit)
                _offer.value = null
                _snack.value = Snack(com.gurnoor.orbit.R.string.cal_snack_task) { c.dumpCalendar.undoTask(o.itemId, taskId) }
                return@launch
            }
            val ledgerId = c.dumpCalendar.add(item, o.edit)
            if (ledgerId == null) {
                // Nothing written (e.g. the Orbit calendar went away): the thought simply stays in the dump.
                _offer.value = null
                return@launch
            }
            _offer.update { it?.copy(writing = false, added = true) }
            _snack.value = Snack(com.gurnoor.orbit.R.string.cal_snack_added) { c.dumpCalendar.undoAdd(o.itemId, ledgerId) }
        }
    }

    fun undo() {
        val s = _snack.value ?: return
        _snack.value = null
        c.scope.launch { s.undo() }
    }

    fun snackGone() { _snack.value = null }

    fun triage(item: DumpItemEntity, to: Triage, size: com.gurnoor.orbit.domain.TaskSize? = null) = viewModelScope.launch { c.dump.triage(item, to, size) }

    /** "✓ Done" on a #todo: done today (+10 XP), with Undo. */
    fun done(item: DumpItemEntity) = viewModelScope.launch {
        val taskId = c.tasks.completeDumpItem(item)
        com.gurnoor.orbit.widget.OrbitWidgetUpdater.update(c.appContext)
        _snack.value = Snack(R.string.cand_snack_done) { c.tasks.undoCompleteDumpItem(item, taskId) }
    }

    /** "Looks like a time · Add?" on an older pending item. */
    fun openPending(itemId: Long) = offerExisting(itemId)

    fun quickCaptureExplained() = viewModelScope.launch { c.settings.update { it.copy(quickCaptureExplained = true, tileAddPromptShown = true) } }
}

@Composable
fun DumpScreen(
    ui: DumpUi,
    onCapture: (String, DumpTag) -> Unit,
    onTriage: (DumpItemEntity, Triage, com.gurnoor.orbit.domain.TaskSize?) -> Unit,
    onNotes: () -> Unit,
    overlay: (@Composable () -> Unit)? = null,
    onPending: (Long) -> Unit = {},
    onDone: (DumpItemEntity) -> Unit = {},
    /** 3.1: opens the gate with this thought. The thought stays here until it is answered. */
    onCommitment: ((Long) -> Unit)? = null,
    onDecision: ((Long) -> Unit)? = null,
) {
    var sorting by rememberSaveable { mutableStateOf(false) }
    val chosenSizes = remember { androidx.compose.runtime.mutableStateMapOf<Long, com.gurnoor.orbit.domain.TaskSize>() }
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    val firstId = ui.inbox.firstOrNull()?.id
    // While a card opens or closes, the rows below just follow it.
    var resizing by remember { mutableStateOf(false) }
    LaunchedEffect(expanded, sorting) { kotlinx.coroutines.delay(OrbitMotion.LONG + 100L); resizing = false }

    OrbitScreen(overlay = overlay) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(top = OrbitTheme.spacing.xs), verticalAlignment = Alignment.Bottom) {
                ScreenTitle(stringResource(R.string.dump_kicker), stringResource(R.string.dump_title), Modifier.weight(1f))
                TextAction(pluralStringResource(R.plurals.kept_notes_link, ui.notesCount, ui.notesCount), onNotes, color = OrbitTheme.colors.textSecondary)
            }
        }
        item(key = "capture") { CaptureCard(onCapture) }
        item(key = "sort-later") {
            Row(
                Modifier.fillMaxWidth().clip(OrbitTheme.shapes.lg).background(OrbitTheme.colors.accentPowderWash)
                    .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OrbitIcons.Inbox, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.iconSm + OrbitTheme.spacing.xxs / 2))
                Spacer(Modifier.width(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.dump_sort_later), style = OrbitTheme.type.label, color = OrbitTheme.colors.textPowder)
            }
        }
        if (!ui.loaded) return@OrbitScreen
        item(key = "inbox-header") {
            SectionHeader(
                if (ui.inbox.isEmpty()) stringResource(R.string.inbox_header_zero) else pluralStringResource(R.plurals.inbox_header, ui.inbox.size, ui.inbox.size),
                action = if (ui.inbox.isEmpty()) null else stringResource(if (sorting) R.string.sort_done else R.string.sort_now),
                onAction = { resizing = true; sorting = !sorting },
            )
        }
        if (ui.inbox.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.empty_inbox), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary) }
        } else {
            rows(ui.inbox, "inbox", { it.id }, glide = !resizing) { item ->
                val current = expanded ?: firstId
                val onCal = ui.onCalendar[item.id]
                // Items on the calendar are already sorted: no triage row.
                val open = onCal == null && (sorting || current == item.id)
                InboxItem(
                    item, ui.today, open, onCal, onPending = { onPending(item.id) },
                    onClick = { resizing = true; expanded = if (current == item.id) -1L else item.id },
                    // The chips were on screen, so the size shown is the user's choice.
                    onTriage = { onTriage(item, it, chosenSizes[item.id] ?: com.gurnoor.orbit.domain.TaskSizer.guess(item.text).size) },
                    onSize = { chosenSizes[item.id] = it },
                    onDone = { onDone(item) },
                    onCommitment = onCommitment?.let { go -> { go(item.id) } },
                    onDecision = onDecision?.let { go -> { go(item.id) } },
                )
            }
        }
    }
}

@Composable
private fun CaptureCard(onCapture: (String, DumpTag) -> Unit) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var text by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf(DumpTag.NONE) }
    var focused by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var prefix by remember { mutableStateOf("") }
    val speech = remember {
        Speech(context, onText = { heard, _ -> text = (prefix + " " + heard).trim() }, onEnd = { listening = false })
    }
    DisposableEffect(Unit) { onDispose { speech.stop() } }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun save() {
        if (text.isNotBlank()) {
            onCapture(text, tag)
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            text = ""; tag = DumpTag.NONE
        }
    }

    val shape = OrbitTheme.shapes.xl
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.bgCard)
            .border(BorderStroke(OrbitTheme.sizes.selectedBorder, if (focused || listening) c.accentPowder else Color.Transparent), shape)
            .padding(OrbitTheme.spacing.md),
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = OrbitTheme.sizes.touchTarget + OrbitTheme.spacing.xs).onFocusChanged { focused = it.isFocused },
            textStyle = OrbitTheme.type.bodyLg.copy(color = c.textPrimary),
            cursorBrush = SolidColor(c.textPowder),
            maxLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            // Enter saves — a thought, caught.
            keyboardActions = KeyboardActions(onDone = { save() }),
            decorationBox = { inner ->
                Box {
                    if (text.isEmpty()) {
                        Text(
                            stringResource(if (listening) R.string.dump_listening else R.string.dump_hint),
                            style = OrbitTheme.type.bodyLg, color = c.textMuted,
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                listOf(DumpTag.TODO to R.string.tag_hash_todo, DumpTag.IDEA to R.string.tag_hash_idea, DumpTag.WORRY to R.string.tag_hash_worry).forEach { (t, label) ->
                    OrbitChip(stringResource(label), tag == t, { tag = if (tag == t) DumpTag.NONE else t })
                }
            }
            val micCd = stringResource(R.string.cd_mic)
            Box(
                Modifier
                    .size(OrbitTheme.sizes.micButton + OrbitTheme.spacing.xxs)
                    .clip(CircleShape)
                    .background(if (listening) c.textPowder else c.accentPowder)
                    .semantics { contentDescription = micCd; role = Role.Button }
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                return@detectTapGestures
                            }
                            prefix = text
                            listening = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            speech.start()
                            // Hold to talk: release asks the recogniser for its final text.
                            tryAwaitRelease()
                            speech.finish()
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(OrbitIcons.Mic, null, tint = if (listening) c.bgCard else c.textOnPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
            }
        }
    }
}

@Composable
private fun InboxItem(item: DumpItemEntity, today: LocalDate, open: Boolean, onCal: OnCalendar?, onPending: () -> Unit = {}, onClick: () -> Unit, onTriage: (Triage) -> Unit, onDone: () -> Unit = {}, onSize: (com.gurnoor.orbit.domain.TaskSize) -> Unit = {}, onCommitment: (() -> Unit)? = null, onDecision: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var size by rememberSaveable(item.id) { mutableStateOf(com.gurnoor.orbit.domain.TaskSizer.guess(item.text).size) }
    val tag = when (item.tag) {
        DumpTag.TODO -> stringResource(R.string.tag_hash_todo)
        DumpTag.IDEA -> stringResource(R.string.tag_hash_idea)
        DumpTag.WORRY -> stringResource(R.string.tag_hash_worry)
        DumpTag.NONE -> null
    }
    OrbitCard(Modifier.fillMaxWidth(), selected = open, onClick = onClick) {
        Text(item.text, style = OrbitTheme.type.bodyEmphasis.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        if (onCal != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(OrbitTheme.sizes.colourDot).clip(CircleShape).background(com.gurnoor.orbit.ui.calendar.calendarDot(onCal.colorKey)))
                Spacer(Modifier.width(OrbitTheme.spacing.xs - OrbitTheme.spacing.xxs / 2))
                Text(
                    listOfNotNull(stringResource(R.string.cal_on_calendar, onCal.label), tag).joinToString(" · "),
                    style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                )
            }
        } else {
            // Quick capture: "Just now · voice", "14:02 · from widget" (QUICK_CAPTURE_SPEC §4).
            val source = when (item.capturedVia) {
                com.gurnoor.orbit.domain.CaptureVia.WIDGET -> stringResource(R.string.qc_meta_from_widget)
                com.gurnoor.orbit.domain.CaptureVia.TILE -> stringResource(R.string.qc_meta_from_tile)
                com.gurnoor.orbit.domain.CaptureVia.SHORTCUT -> stringResource(R.string.qc_meta_from_shortcut)
                com.gurnoor.orbit.domain.CaptureVia.APP -> if (item.byVoice) stringResource(R.string.qc_meta_voice_short) else null
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(Format.relative(ctx, item.createdAt, today), source, tag).joinToString(" · "),
                    style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.calendarOfferPending) {
                    Spacer(Modifier.width(OrbitTheme.spacing.xs))
                    TextAction(stringResource(R.string.qc_pending_add), onPending)
                }
            }
            // 3.1: a quiet way on when the words sound like a commitment or a choice.
            val hints = remember(item.text) { com.gurnoor.orbit.domain.DumpChips.of(item.text) }
            val toCommitment = onCommitment.takeIf { hints.commitment }
            val toDecision = onDecision.takeIf { hints.decision }
            if (toCommitment != null || toDecision != null) {
                Row(Modifier.padding(top = OrbitTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                    if (toCommitment != null) OrbitChip(stringResource(R.string.chip_to_commitment), false, toCommitment)
                    if (toDecision != null) OrbitChip(stringResource(R.string.chip_to_decision), false, toDecision)
                }
            }
        }
        AnimatedVisibility(
            open,
            enter = fadeIn(tween(OrbitMotion.MEDIUM)) + expandVertically(tween(OrbitMotion.MEDIUM, easing = OrbitMotion.Standard)),
            exit = fadeOut(tween(OrbitMotion.SHORT / 2)) + shrinkVertically(tween(OrbitMotion.SHORT, easing = OrbitMotion.Standard)),
        ) {
          Column {
            // Orbit 3 §4.3: the size, guessed and preselected; used if it becomes a task.
            com.gurnoor.orbit.ui.components.SizeChips(
                selected = size, onSelect = { size = it; onSize(it) },
                modifier = Modifier.padding(top = OrbitTheme.spacing.md),
            )
            Row(Modifier.padding(top = OrbitTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                TriageButton(stringResource(R.string.triage_tomorrow), primary = true, Modifier.weight(1f)) { onTriage(Triage.TOMORROW) }
                TriageButton(stringResource(R.string.triage_task), primary = false, Modifier.weight(1f)) { onTriage(Triage.TASK) }
                TriageButton(stringResource(R.string.triage_note), primary = false, Modifier.weight(1f)) { onTriage(Triage.NOTE) }
                // A to-do that's already done: tick it off here too.
                if (item.tag == DumpTag.TODO) {
                    TriageButton(stringResource(R.string.triage_done), primary = false, Modifier.weight(1f)) { onDone() }
                }
            }
            // ORBIT_4_SPEC §6: no day yet, but that week. On Sunday it means the coming one.
            Row(Modifier.padding(top = OrbitTheme.spacing.xs)) {
                val next = com.gurnoor.orbit.domain.Weeks.toPlan(today).isAfter(today)
                TriageButton(stringResource(if (next) R.string.triage_week_next else R.string.triage_week), primary = false, Modifier.fillMaxWidth()) { onTriage(Triage.WEEK) }
            }
          }
        }
    }
}

@Composable
private fun TriageButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = OrbitTheme.sizes.touchTarget - OrbitTheme.spacing.xxs).clip(OrbitTheme.shapes.md)
            .background(if (primary) OrbitTheme.colors.accentPowderWash else OrbitTheme.colors.bgCardRaised)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OrbitTheme.type.label, color = if (primary) OrbitTheme.colors.textPowder else OrbitTheme.colors.textSecondary)
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun DumpPreview() = OrbitTheme {
    val now = LocalDateTime.of(2026, 11, 8, 16, 18)
    DumpScreen(
        DumpUi(
            listOf(
                DumpItemEntity(1, "Ask the library about booking a group study room for Thursday", DumpTag.TODO, now.withHour(14).withMinute(2)),
                DumpItemEntity(2, "Idea: Orbit home widget shows the ring + Big 3", DumpTag.IDEA, now.withHour(11).withMinute(40)),
                DumpItemEntity(3, "Order a desk lamp for the study table", DumpTag.TODO, now.minusDays(1)),
            ),
            24, now.toLocalDate(),
        ),
        { _, _ -> }, { _, _, _ -> }, {},
    )
}
