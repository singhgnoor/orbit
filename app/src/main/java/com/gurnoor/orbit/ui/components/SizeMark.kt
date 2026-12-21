package com.gurnoor.orbit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.TaskSize
import com.gurnoor.orbit.ui.theme.OrbitTheme

/** The words for a size ("Quick"). */
@Composable
fun sizeName(size: TaskSize): String = stringResource(
    when (size) {
        TaskSize.QUICK -> R.string.size_quick
        TaskSize.MEDIUM -> R.string.size_medium
        TaskSize.DEEP -> R.string.size_deep
    },
)

/** TalkBack text: "Deep, 90 minutes" (", a guess" while unconfirmed). */
@Composable
fun sizeDescription(size: TaskSize, minutes: Int, guess: Boolean = false): String =
    stringResource(if (guess) R.string.size_a11y_guess else R.string.size_a11y, sizeName(size), minutes)

/**
 * §4.1 size marks: Quick a small moon (8dp), Medium a planet (14dp), Deep a large planet with a
 * ring (20dp). text/secondary; text/powder once done; faded while it's only a guess.
 * Always drawn in a 20dp box so titles line up.
 */
@Composable
fun SizeMark(size: TaskSize, modifier: Modifier = Modifier, done: Boolean = false, guess: Boolean = false, description: String? = null) {
    val s = OrbitTheme.sizes
    val colour = (if (done) OrbitTheme.colors.textPowder else OrbitTheme.colors.textSecondary).let { if (guess) it.copy(alpha = 0.4f) else it }
    val sem = if (description != null) Modifier.semantics { contentDescription = description } else Modifier
    Box(modifier.size(s.sizeMarkDeep).then(sem), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(s.sizeMarkDeep)) {
            val c = center
            when (size) {
                TaskSize.QUICK -> drawCircle(colour, radius = s.sizeMarkQuick.toPx() / 2, center = c)
                TaskSize.MEDIUM -> drawCircle(colour, radius = s.sizeMarkMedium.toPx() / 2, center = c)
                TaskSize.DEEP -> {
                    val body = s.sizeMarkMedium.toPx() / 2
                    drawCircle(colour, radius = body, center = c)
                    val w = s.sizeMarkDeep.toPx()
                    val h = w * 0.36f
                    rotate(-20f, c) {
                        drawOval(colour, topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h), style = Stroke(s.sizeMarkRing.toPx()))
                    }
                }
            }
        }
    }
}

/**
 * Quick · Medium · Deep. The guess arrives preselected; one tap changes it (the caller then
 * treats the size as confirmed and never guesses over it again).
 */
@Composable
fun SizeChips(selected: TaskSize, onSelect: (TaskSize) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(OrbitTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        TaskSize.entries.forEach { size ->
            OrbitChip(
                text = sizeName(size),
                selected = size == selected,
                onClick = { onSelect(size) },
                leading = { SizeMark(size, done = size == selected) },
            )
        }
    }
}
