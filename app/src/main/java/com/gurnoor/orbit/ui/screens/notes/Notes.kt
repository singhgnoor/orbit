package com.gurnoor.orbit.ui.screens.notes

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.NoteEntity
import com.gurnoor.orbit.domain.NoteTag
import com.gurnoor.orbit.ui.Format
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.ScreenTitle
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalDateTime

class NotesViewModel(c: AppContainer) : ViewModel() {
    val notes: StateFlow<List<NoteEntity>?> = c.notes.all.map { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val today: LocalDate = c.clock.today()
}

private enum class NoteFilter(val tag: NoteTag?, val label: Int) {
    ALL(null, R.string.filter_all), IDEAS(NoteTag.IDEA, R.string.filter_ideas),
    PROJECTS(NoteTag.PROJECT, R.string.filter_projects), JOURNAL(NoteTag.JOURNAL, R.string.filter_journal),
}

@Composable
fun tagLabel(tag: NoteTag): String = when (tag) {
    NoteTag.IDEA -> stringResource(R.string.tag_hash_idea)
    NoteTag.PROJECT -> stringResource(R.string.tag_hash_project)
    NoteTag.JOURNAL -> stringResource(R.string.tag_hash_journal)
    NoteTag.NONE -> stringResource(R.string.tag_none)
}

@Composable
fun NotesScreen(notes: List<NoteEntity>?, today: LocalDate, onOpen: (Long) -> Unit, onNew: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(NoteFilter.ALL) }
    var byTitle by rememberSaveable { mutableStateOf(false) }
    val all = notes.orEmpty()
    val shown = all
        .filter { filter.tag == null || it.tag == filter.tag }
        .filter { query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true) }
    val pinned = shown.filter { it.pinned }
    val recent = shown.filter { !it.pinned }.let { if (byTitle) it.sortedBy { n -> n.title.lowercase() } else it.sortedByDescending { n -> n.updatedAt } }

    OrbitScreen(
        overlay = {
            Box(Modifier.fillMaxSize().padding(OrbitTheme.spacing.screen), contentAlignment = Alignment.BottomEnd) {
                Fab(onNew, Modifier.align(Alignment.BottomEnd))
            }
        },
    ) {
        item(key = "title") {
            ScreenTitle(stringResource(R.string.notes_kicker, all.size), stringResource(R.string.notes_title), Modifier.padding(top = OrbitTheme.spacing.xs))
        }
        item(key = "search") {
            OrbitTextField(
                query, { query = it }, stringResource(R.string.notes_search),
                fill = OrbitTheme.colors.bgCard, leadingIcon = OrbitIcons.Search, focusBorder = true,
            )
        }
        item(key = "filters") {
            Row(horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs)) {
                NoteFilter.entries.forEach { f -> OrbitChip(stringResource(f.label), filter == f, { filter = f }) }
            }
        }
        if (notes != null && shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(if (all.isEmpty()) R.string.empty_notes else R.string.empty_search),
                    style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary,
                )
            }
        }
        if (pinned.isNotEmpty()) {
            item(key = "pinned-header") { SectionHeader(stringResource(R.string.section_pinned)) }
            item(key = "pinned") { NoteList(pinned, today, onOpen) }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent-header") {
                SectionHeader(
                    stringResource(R.string.section_recent),
                    action = stringResource(if (byTitle) R.string.sort_title else R.string.sort_newest),
                    onAction = { byTitle = !byTitle },
                )
            }
            item(key = "recent") { NoteList(recent, today, onOpen) }
        }
        // Room for the floating + so the last card is never hidden.
        item(key = "fab-space") { Spacer(Modifier.height(OrbitTheme.sizes.fab)) }
    }
}

@Composable
private fun NoteList(notes: List<NoteEntity>, today: LocalDate, onOpen: (Long) -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.stack)) {
        notes.forEach { n ->
            key(n.id) {
                OrbitCard(Modifier.fillMaxWidth(), onClick = { onOpen(n.id) }) {
                    Text(n.title.ifBlank { n.body.lineSequence().firstOrNull().orEmpty() }, style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (n.body.isNotBlank()) {
                        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
                        Text(n.body, style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(OrbitTheme.spacing.xs))
                    val meta = listOfNotNull(
                        tagLabel(n.tag),
                        if (n.pinned) stringResource(R.string.meta_pinned) else null,
                        if (n.fromDump && !n.pinned) stringResource(R.string.meta_from_dump) else null,
                        if (!n.pinned) Format.noteAge(ctx, n.updatedAt, today) else null,
                    ).joinToString(" · ")
                    Text(meta, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                }
            }
        }
    }
}

/** The one orange element on Notes: a 56dp + floating above the nav bar. */
@Composable
private fun Fab(onClick: () -> Unit, modifier: Modifier) {
    val cd = stringResource(R.string.cd_new_note)
    Box(
        modifier
            .size(OrbitTheme.sizes.fab)
            .shadow(OrbitTheme.spacing.xs, CircleShape, ambientColor = OrbitTheme.colors.accentRacing, spotColor = OrbitTheme.colors.accentRacing)
            .clip(CircleShape)
            .background(OrbitTheme.colors.accentRacing)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Plus, null, tint = OrbitTheme.colors.textOnRacing, modifier = Modifier.size(OrbitTheme.sizes.iconLg))
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun NotesPreview() = OrbitTheme {
    val now = LocalDateTime.of(2026, 11, 8, 9, 41)
    NotesScreen(
        listOf(
            NoteEntity(1, "Orbit — what it's for", "A space that takes care of the rest. Reminders, thoughts, plans.", NoteTag.IDEA, true, false, now, now),
            NoteEntity(2, "Home widget idea", "Show the ring and today's three. Tap opens Today.", NoteTag.IDEA, false, true, now.minusDays(2), now.minusDays(2)),
            NoteEntity(3, "Trading bot — hedge notes", "Inventory skew is the real risk in round 4.", NoteTag.PROJECT, false, false, now.minusDays(3), now.minusDays(3)),
        ),
        now.toLocalDate(), {}, {},
    )
}
