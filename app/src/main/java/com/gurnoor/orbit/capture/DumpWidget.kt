package com.gurnoor.orbit.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.gurnoor.orbit.R
import com.gurnoor.orbit.domain.CaptureMode
import com.gurnoor.orbit.domain.CaptureVia
import com.gurnoor.orbit.ui.theme.OrbitColors

/**
 * Q1 · Dump widget (2×1, QUICK_CAPTURE_SPEC 6.5). No data at all: one tap anywhere starts
 * listening, the "Aa" pill opens the keyboard. Never counts, never the last thought.
 */
class DumpWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val title = serifTitle(context, context.getString(R.string.qc_widget_title))
        provideContent { Content(context, title) }
    }

    @Composable
    private fun Content(context: Context, title: Bitmap) {
        val c = OrbitColors()
        val voice = actionStartActivity(QuickCaptureActivity.intent(context, CaptureMode.VOICE, CaptureVia.WIDGET))
        val type = actionStartActivity(QuickCaptureActivity.intent(context, CaptureMode.TYPE, CaptureVia.WIDGET))
        Row(
            GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(20.dp).background(ColorProvider(c.bgCard))
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp).clickable(voice),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                GlanceModifier.size(40.dp).cornerRadius(20.dp).background(ColorProvider(c.accentPowder)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    ImageProvider(R.drawable.ic_qc_mic), contentDescription = context.getString(R.string.qc_widget_tap),
                    colorFilter = ColorFilter.tint(ColorProvider(c.textOnPowder)), modifier = GlanceModifier.size(20.dp),
                )
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                val h = 22
                Image(
                    ImageProvider(title), contentDescription = context.getString(R.string.qc_widget_title),
                    modifier = GlanceModifier.height(h.dp).width((h * title.width / title.height.toFloat()).dp),
                )
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        context.getString(R.string.qc_widget_tap), maxLines = 1,
                        style = TextStyle(color = ColorProvider(c.textMuted), fontSize = 12.sp),
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    // Its own target, padded out to a 48dp hit area around the pill.
                    Box(GlanceModifier.height(36.dp).padding(horizontal = 8.dp).clickable(type), contentAlignment = Alignment.Center) {
                        Box(
                            GlanceModifier.cornerRadius(12.dp).background(ColorProvider(c.bgCardRaised)).padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                context.getString(R.string.qc_widget_aa),
                                style = TextStyle(color = ColorProvider(c.textSecondary), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        /** Fraunces 17 as a bitmap: launchers can't load bundled fonts. Falls back to the system serif. */
        fun serifTitle(context: Context, label: String): Bitmap {
            val d = context.resources.displayMetrics.density
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = runCatching { ResourcesCompat.getFont(context, R.font.fraunces_regular) }.getOrNull() ?: Typeface.SERIF
                textSize = 17 * d
                color = OrbitColors().textPrimary.toArgb()
            }
            val h = (22 * d).toInt()
            val w = paint.measureText(label).toInt().coerceAtLeast(1) + (2 * d).toInt()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawText(label, 0f, h / 2f - (paint.descent() + paint.ascent()) / 2, paint)
            return bmp
        }
    }
}

class DumpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DumpWidget()
}
