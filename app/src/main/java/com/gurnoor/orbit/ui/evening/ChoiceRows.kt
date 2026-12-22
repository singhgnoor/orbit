package com.gurnoor.orbit.ui.evening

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.commitments.commitmentMeta
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitChip
import com.gurnoor.orbit.ui.theme.OrbitTheme
import java.time.LocalDate

/** "Still want to say yes to Weekend tutoring?" (ORBIT_3_1_SPEC §3.3). One an evening. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleptOnRow(row: SleepRow, today: LocalDate, onAnswer: (SleepRow, Boolean?) -> Unit) {
    val c = OrbitTheme.colors
    val sp = OrbitTheme.spacing
    OrbitCard(Modifier.fillMaxWidth()) {
        AnimatedContent(row.ack, label = "slept") { ack ->
            if (ack != null) {
                Text(stringResource(ack, row.commitment.title), style = OrbitTheme.type.bodyMd, color = c.textSecondary)
            } else Column {
                Text(stringResource(R.string.sleep_row, row.commitment.title), style = OrbitTheme.type.titleSm, color = c.textPrimary)
                Text(commitmentMeta(row.commitment, today), style = OrbitTheme.type.caption, color = c.textSecondary)
                Spacer(Modifier.height(sp.sm))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xs), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
                    OrbitChip(stringResource(R.string.sleep_yes), false, { onAnswer(row, true) })
                    OrbitChip(stringResource(R.string.gate_not_this_time), false, { onAnswer(row, false) })
                    OrbitChip(stringResource(R.string.sleep_ask_tomorrow), false, { onAnswer(row, null) })
                }
            }
        }
    }
}
