package com.gurnoor.orbit.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import com.gurnoor.orbit.ui.theme.OrbitMotion
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlin.math.cos
import kotlin.math.sin

/**
 * Today's progress ring: mist track, orange progress from 12 o'clock, and a small umber
 * planet riding the end of the arc. Centre shows "1/3" in Fraunces with a caption.
 */
@Composable
fun OrbitRing(
    done: Int,
    total: Int,
    caption: String,
    modifier: Modifier = Modifier,
    size: Dp = OrbitTheme.sizes.heroRing,
    stroke: Dp = OrbitTheme.sizes.heroRingStroke,
    planet: Dp = OrbitTheme.sizes.planetDot,
    track: Color = OrbitTheme.colors.ringTrack,
    progressColor: Color = OrbitTheme.colors.accentRacing,
    planetColor: Color = OrbitTheme.colors.textPrimary,
    countStyle: TextStyle = OrbitTheme.type.ringCount,
    textColor: Color = OrbitTheme.colors.textOnPowder,
    showPlanet: Boolean = true,
) {
    val target = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    val progress by animateFloatAsState(target, tween(OrbitMotion.RING, easing = OrbitMotion.Standard), label = "ring")
    Box(
        modifier.size(size).semantics { contentDescription = "$done of $total $caption" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val inset = sw / 2f
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
            if (progress > 0f) {
                drawArc(
                    progressColor, -90f, 360f * progress, false, Offset(inset, inset), arcSize,
                    style = Stroke(sw, cap = StrokeCap.Butt),
                )
                if (showPlanet) {
                    val angle = Math.toRadians((-90.0 + 360.0 * progress))
                    val r = (this.size.width - sw) / 2f
                    val center = Offset(this.size.width / 2f + r * cos(angle).toFloat(), this.size.height / 2f + r * sin(angle).toFloat())
                    drawCircle(planetColor, planet.toPx() / 2f, center)
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$done/$total", style = countStyle, color = textColor)
            Text(caption, style = OrbitTheme.type.caption, color = textColor)
        }
    }
}
