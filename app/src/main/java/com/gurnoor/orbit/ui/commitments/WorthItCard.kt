package com.gurnoor.orbit.ui.commitments

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.CommitmentRepository
import com.gurnoor.orbit.domain.CommitmentReview
import com.gurnoor.orbit.domain.CommitmentStatus
import com.gurnoor.orbit.ui.calendar.DateSheet
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.launch

/** "Still worth its 5 h a week?" in the Week view (§3.6). One a week; ignoring it is fine. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorthItCard(c: AppContainer) {
    val card by produceState<CommitmentRepository.WeekCard?>(null) { value = runCatching { c.commitments.weekCard() }.getOrNull() }
    val x = card ?: return
    val col = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    var ack by remember { mutableStateOf<Int?>(null) }
    var extending by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val ended = x.kind == CommitmentReview.Kind.END_PASSED
    val today = c.clock.today()
    fun answer(line: Int, save: suspend () -> Unit) { if (ack == null) { ack = line; c.scope.launch { save() } } }

    OrbitCard(Modifier.fillMaxWidth()) {
        Text(x.commitment.title, style = OrbitTheme.type.titleSm, color = col.textPrimary)
        Spacer(Modifier.height(sp.xxs))
        AnimatedContent(ack, label = "worthIt") { line ->
            if (line != null) {
                Text(stringResource(line), style = OrbitTheme.type.bodyMd, color = col.textSecondary)
            } else Column {
                Text(
                    if (ended) stringResource(R.string.worth_ended) else stringResource(R.string.worth_question, hoursText(x.commitment.hoursPerWeek)),
                    style = OrbitTheme.type.bodyMd, color = col.textPrimary,
                )
                if (x.placedMinutes > 0) Text(stringResource(R.string.commit_placed, aboutHours(x.placedMinutes)), style = OrbitTheme.type.caption, color = col.textSecondary)
                Spacer(Modifier.height(sp.sm))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                    val id = x.commitment.id
                    val finish = { answer(R.string.worth_ack_finish) { c.commitments.review(id, CommitmentStatus.FINISHED) } }
                    when {
                        // Keep going asks for a new date, or none.
                        extending -> {
                            OrbitChip(stringResource(R.string.week_open_ended_chip), false, { answer(R.string.worth_ack_keep) { c.commitments.keepGoing(id, null) } })
                            OrbitChip(stringResource(R.string.week_pick_date), false, { picking = true })
                        }
                        ended -> {
                            OrbitChip(stringResource(R.string.commit_finish), false, finish)
                            OrbitChip(stringResource(R.string.worth_keep_going), false, { extending = true })
                        }
                        else -> {
                            OrbitChip(stringResource(R.string.worth_keep), false, { answer(R.string.worth_ack_keep) { c.commitments.review(id, CommitmentStatus.ACTIVE) } })
                            OrbitChip(stringResource(R.string.commit_pause), false, { answer(R.string.worth_ack_pause) { c.commitments.review(id, CommitmentStatus.PAUSED) } })
                            OrbitChip(stringResource(R.string.commit_finish), false, finish)
                        }
                    }
                }
            }
        }
    }
    if (picking) DateSheet(stringResource(R.string.week_until_title), today.plusMonths(2), onDismiss = { picking = false }, onPick = { d ->
        picking = false
        answer(R.string.worth_ack_keep) { c.commitments.keepGoing(x.commitment.id, if (d.isBefore(today)) today else d) }
    })
}
