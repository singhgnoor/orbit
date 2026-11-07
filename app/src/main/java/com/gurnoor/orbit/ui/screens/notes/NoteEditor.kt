package com.gurnoor.orbit.ui.screens.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.TextAction
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NoteDraft(val id: Long = 0, val title: String = "", val body: String = "", val tag: NoteTag = NoteTag.NONE, val pinned: Boolean = false, val loaded: Boolean = false)

class NoteEditorViewModel(private val c: AppContainer, initialId: Long) : ViewModel() {
    val draft = MutableStateFlow(NoteDraft(id = initialId))

    init {
        viewModelScope.launch {
            val n = if (initialId > 0) c.notes.get(initialId) else null
            draft.value = n?.let { NoteDraft(it.id, it.title, it.body, it.tag, it.pinned, true) } ?: NoteDraft(loaded = true)
        }
    }

    private val lock = Mutex()
    @Volatile private var deleted = false

    /**
     * Autosave: writes on every pause in typing and when the screen closes. Saves run one at a
     * time so a brand-new note gets its id before the next save (no duplicates).
     */
    fun save() {
        c.scope.launch {
            lock.withLock {
                val d = draft.value
                if (!d.loaded || deleted) return@withLock
                val id = c.notes.save(d.id, d.title.trim(), d.body.trimEnd(), d.tag, d.pinned)
                if (d.id == 0L && id > 0) draft.update { it.copy(id = id) }
            }
        }
    }

    /** Merge edits from the screen while keeping the id the database assigned. */
    fun edit(d: NoteDraft) = draft.update { d.copy(id = it.id, loaded = it.loaded) }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        deleted = true
        lock.withLock { draft.value.id.takeIf { it > 0 }?.let { c.notes.delete(it) } }
        onDone()
    }
}

@OptIn(FlowPreview::class)
@Composable
fun NoteEditorScreen(vm: NoteEditorViewModel, draftState: NoteDraft, onBack: () -> Unit) {
    var d by remember(draftState.loaded) { mutableStateOf(draftState) }
    val latest by rememberUpdatedState(d)
    LaunchedEffect(Unit) {
        snapshotFlow { latest }.drop(1).debounce(500).collect { vm.edit(it); vm.save() }
    }
    DisposableEffect(Unit) { onDispose { vm.edit(latest); vm.save() } }

    val c = OrbitTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.bgBase).statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(horizontal = OrbitTheme.spacing.screen),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = OrbitTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            TextAction(stringResource(R.string.action_back), onBack, color = c.textSecondary)
            Spacer(Modifier.weight(1f))
            OrbitChip(
                stringResource(if (d.pinned) R.string.note_unpin else R.string.note_pin), d.pinned, { d = d.copy(pinned = !d.pinned) },
                leading = { Icon(OrbitIcons.Pin, null, tint = if (d.pinned) c.textPowder else c.textSecondary, modifier = Modifier.size(OrbitTheme.sizes.iconSm)) },
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            PlainField(d.title, { d = d.copy(title = it) }, stringResource(R.string.note_title_hint), OrbitTheme.type.titleMd)
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                listOf(NoteTag.IDEA, NoteTag.PROJECT, NoteTag.JOURNAL).forEach { t ->
                    OrbitChip(tagLabel(t), d.tag == t, { d = d.copy(tag = if (d.tag == t) NoteTag.NONE else t) })
                }
            }
            Spacer(Modifier.height(OrbitTheme.spacing.lg))
            PlainField(d.body, { d = d.copy(body = it) }, stringResource(R.string.note_body_hint), OrbitTheme.type.bodyLg, singleLine = false)
            Spacer(Modifier.height(OrbitTheme.spacing.xxl))
        }
        if (d.id > 0) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextAction(stringResource(R.string.action_delete), { vm.delete(onBack) }, color = c.textSecondary)
            }
        }
    }
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, hint: String, style: TextStyle, singleLine: Boolean = true) {
    BasicTextField(
        value = value, onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        textStyle = style.copy(color = OrbitTheme.colors.textPrimary),
        cursorBrush = SolidColor(OrbitTheme.colors.textPowder),
        singleLine = false,
        maxLines = if (singleLine) 3 else Int.MAX_VALUE,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(hint, style = style, color = OrbitTheme.colors.textMuted)
                inner()
            }
        },
    )
}
