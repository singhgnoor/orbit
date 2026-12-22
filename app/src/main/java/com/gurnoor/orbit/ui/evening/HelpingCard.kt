package com.gurnoor.orbit.ui.evening

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.domain.HelpingCheck
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.ui.commitments.WorthItCard
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** §7.2 in the Week view: only when due and when the counts are big enough. */
/** One item for both cards, so an empty one leaves no gap (3.1 adds "Still worth it?"). */
fun LazyListScope.weekCards(c: AppContainer) {
    item(key = "helping") {
        Column(verticalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.md)) {
            WorthItCard(c)
            HelpingCard(c)
        }
    }
}

suspend fun helpingResult(c: AppContainer): HelpingCheck.Result? = withContext(Dispatchers.IO) {
    val today = c.clock.today()
    val since = c.settings.current().v3Since?.let { LocalDate.ofEpochDay(it) } ?: return@withContext null
    if (!HelpingCheck.due(since, today)) return@withContext null
    val dc = c.clock.dayClock()
    val items = c.db.tasks().all().filter { it.plannedFor != null && it.status != TaskStatus.LET_GO }.map { t ->
        val day = t.plannedFor!!
        val doneOn = t.completedAt?.let { dc.today(it) }
        HelpingCheck.Item(day, t.scheduledStart != null, t.status == TaskStatus.DONE && doneOn == day)
    }
    HelpingCheck.check(items, since, today)
}

@Composable
private fun HelpingCard(c: AppContainer) {
    val r by produceState<HelpingCheck.Result?>(null) { value = runCatching { helpingResult(c) }.getOrNull() }
    val res = r ?: return
    val col = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    Column(Modifier.fillMaxWidth().clip(OrbitTheme.shapes.xl).background(col.bgCard).padding(sp.md)) {
        Kicker(stringResource(R.string.helping_kicker))
        Spacer(Modifier.height(sp.xs))
        val n = res.now
        Text(stringResource(R.string.helping_counts, n.placedDone, n.placedN, n.unplacedDone, n.unplacedN), style = OrbitTheme.type.bodyMd, color = col.textPrimary)
        if (n.noDifference) Text(stringResource(R.string.helping_same), style = OrbitTheme.type.bodyMd, color = col.textPrimary)
        res.before?.let { b ->
            Spacer(Modifier.height(sp.xs))
            Text(stringResource(R.string.helping_before, b.placedDone, b.placedN, b.unplacedDone, b.unplacedN), style = OrbitTheme.type.caption, color = col.textSecondary)
        }
        Spacer(Modifier.height(sp.xs))
        Text(stringResource(R.string.helping_caption), style = OrbitTheme.type.caption, color = col.textSecondary)
    }
}
