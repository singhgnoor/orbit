package com.gurnoor.orbit.ui.screens.dump

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

data class DumpUi(val inbox: List<DumpItemEntity> = emptyList(), val notesCount: Int = 0, val today: LocalDate = LocalDate.now())

class DumpViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<DumpUi> = combine(c.dump.inbox, c.notes.all) { inbox, notes -> DumpUi(inbox, notes.size, c.clock.today()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DumpUi())

    fun capture(text: String, tag: DumpTag) = viewModelScope.launch { c.dump.capture(text, tag) }
    fun triage(item: DumpItemEntity, to: Triage) = viewModelScope.launch { c.dump.triage(item, to) }
}

@Composable
fun DumpScreen(
    ui: DumpUi,
    onCapture: (String, DumpTag) -> Unit,
    onTriage: (DumpItemEntity, Triage) -> Unit,
    onNotes: () -> Unit,
) {
    var sorting by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    val firstId = ui.inbox.firstOrNull()?.id

    OrbitScreen {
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
        item(key = "inbox-header") {
            SectionHeader(
                if (ui.inbox.isEmpty()) stringResource(R.string.inbox_header_zero) else pluralStringResource(R.plurals.inbox_header, ui.inbox.size, ui.inbox.size),
                action = if (ui.inbox.isEmpty()) null else stringResource(if (sorting) R.string.sort_done else R.string.sort_now),
                onAction = { sorting = !sorting },
            )
        }
        if (ui.inbox.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.empty_inbox), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary) }
        } else {
            item(key = "inbox") {
                Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
                    ui.inbox.forEach { item ->
                        key(item.id) {
                            val current = expanded ?: firstId
                            val open = sorting || current == item.id
                            InboxItem(
                                item, ui.today, open,
                                onClick = { expanded = if (current == item.id) -1L else item.id },
                                onTriage = { onTriage(item, it) },
                            )
                        }
                    }
                }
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
private fun InboxItem(item: DumpItemEntity, today: LocalDate, open: Boolean, onClick: () -> Unit, onTriage: (Triage) -> Unit) {
    val ctx = LocalContext.current
    val tag = when (item.tag) {
        DumpTag.TODO -> stringResource(R.string.tag_hash_todo)
        DumpTag.IDEA -> stringResource(R.string.tag_hash_idea)
        DumpTag.WORRY -> stringResource(R.string.tag_hash_worry)
        DumpTag.NONE -> null
    }
    OrbitCard(Modifier.fillMaxWidth(), selected = open, onClick = onClick) {
        Text(item.text, style = OrbitTheme.type.bodyEmphasis.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(
            listOfNotNull(Format.relative(ctx, item.createdAt, today), tag).joinToString(" · "),
            style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary,
        )
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Row(Modifier.padding(top = OrbitTheme.spacing.md), horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                TriageButton(stringResource(R.string.triage_tomorrow), primary = true, Modifier.weight(1f)) { onTriage(Triage.TOMORROW) }
                TriageButton(stringResource(R.string.triage_task), primary = false, Modifier.weight(1f)) { onTriage(Triage.TASK) }
                TriageButton(stringResource(R.string.triage_note), primary = false, Modifier.weight(1f)) { onTriage(Triage.NOTE) }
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
                DumpItemEntity(1, "Ask bhaiya about the approval chain for the reimbursement portal", DumpTag.TODO, now.withHour(14).withMinute(2)),
                DumpItemEntity(2, "Idea: Orbit home widget shows the ring + Big 3", DumpTag.IDEA, now.withHour(11).withMinute(40)),
                DumpItemEntity(3, "Order ESP32 + HX711 for the pet feeder", DumpTag.TODO, now.minusDays(1)),
            ),
            24, now.toLocalDate(),
        ),
        { _, _ -> }, { _, _ -> }, {},
    )
}
