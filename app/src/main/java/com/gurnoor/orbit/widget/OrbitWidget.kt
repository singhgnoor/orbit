package com.gurnoor.orbit.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gurnoor.orbit.DeepLink
import com.gurnoor.orbit.MainActivity
import com.gurnoor.orbit.R
import com.gurnoor.orbit.container
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.domain.TaskStatus
import com.gurnoor.orbit.ui.theme.OrbitColors
import com.gurnoor.orbit.ui.todayEventsOnce
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin

/** What the widget shows, loaded once per refresh. */
data class WidgetState(
    val done: Int,
    val total: Int,
    val plannedDays: Int,
    val next: String?,
    val nextTime: String?,
    val eveningLine: Boolean,
)

/** 4×2 home-screen widget (frame 05): ring, planned days, what's next, and a calm evening line. */
class OrbitWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = load(context.container)
        val ring = ringBitmap(context, state.done, state.total)
        val headline = textBitmap(context, context.resources.getQuantityString(R.plurals.planned_days, state.plannedDays, state.plannedDays))
        provideContent { Content(context, state, ring, headline) }
    }

    @Composable
    private fun Content(context: Context, s: WidgetState, ring: Bitmap, headline: Bitmap) {
        val c = OrbitColors()
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(ColorProvider(c.bgCard)).padding(16.dp)
                .clickable(actionStartActivity(MainActivity.intent(context, DeepLink.TODAY))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(ring), contentDescription = "${s.done} of ${s.total} done", modifier = GlanceModifier.size(76.dp))
            Spacer(GlanceModifier.width(16.dp))
            Column(GlanceModifier.defaultWeight()) {
                val h = 24
                Image(
                    ImageProvider(headline),
                    contentDescription = context.resources.getQuantityString(R.plurals.planned_days, s.plannedDays, s.plannedDays),
                    modifier = GlanceModifier.height(h.dp).width((h * headline.width / headline.height.toFloat()).dp),
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    when {
                        s.next != null && s.nextTime != null -> context.getString(R.string.widget_next_time, s.next, s.nextTime)
                        s.next != null -> context.getString(R.string.widget_next, s.next)
                        else -> context.getString(R.string.widget_nothing_next)
                    },
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(c.textPrimary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                )
                if (s.eveningLine) {
                    Spacer(GlanceModifier.height(4.dp))
                    Text(
                        context.getString(R.string.widget_evening_line),
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(c.textSecondary), fontSize = 12.sp),
                        modifier = GlanceModifier.clickable(actionStartActivity(MainActivity.intent(context, DeepLink.PLAN))),
                    )
                }
            }
        }
    }

    companion object {
        suspend fun load(c: AppContainer): WidgetState {
            c.rollover()
            val today = c.clock.today()
            val now = c.clock.now()
            val s = c.settings.current()
            val tasks = c.db.tasks().plannedForOnce(today).filter { it.slot != null }
            val nextTask = tasks.firstOrNull { it.status == TaskStatus.OPEN }
            val event = c.todayEventsOnce().firstOrNull()
            val tomorrowPlanned = c.db.plans().planOnce(c.clock.tomorrow())?.setAt != null
            return WidgetState(
                done = tasks.count { it.status == TaskStatus.DONE },
                total = tasks.size,
                plannedDays = c.plans.plannedDays.first(),
                next = event?.title ?: nextTask?.title,
                nextTime = event?.time,
                eveningLine = now.hour >= 18 && !tomorrowPlanned && s.onboardingDone,
            )
        }

        /** The ring drawn natively (Glance has no Canvas): paper track, powder arc, orange moon, Fraunces count. */
        fun ringBitmap(context: Context, done: Int, total: Int): Bitmap {
            val c = OrbitColors()
            val px = (76 * context.resources.displayMetrics.density).toInt()
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val stroke = px * 0.11f
            val inset = stroke / 2 + px * 0.04f
            val rect = RectF(inset, inset, px - inset, px - inset)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke }
            p.color = c.bgCardRaised.toArgb(); canvas.drawArc(rect, 0f, 360f, false, p)
            val frac = if (total == 0) 0f else done / total.toFloat()
            if (frac > 0f) {
                p.color = c.accentPowder.toArgb(); canvas.drawArc(rect, -90f, 360f * frac, false, p)
            }
            val angle = Math.toRadians(-90.0 + 360.0 * frac)
            val r = rect.width() / 2
            p.style = Paint.Style.FILL; p.color = c.accentRacing.toArgb()
            canvas.drawCircle(rect.centerX() + r * cos(angle).toFloat(), rect.centerY() + r * sin(angle).toFloat(), stroke * 0.75f, p)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = ResourcesCompat.getFont(context, R.font.fraunces_regular)
                textSize = px * 0.26f
                color = c.textPrimary.toArgb()
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("$done/$total", px / 2f, px / 2f - (text.descent() + text.ascent()) / 2, text)
            return bmp
        }

        /** Fraunces headline as a bitmap, since widgets can't use bundled fonts. */
        fun textBitmap(context: Context, label: String): Bitmap {
            val c = OrbitColors()
            val d = context.resources.displayMetrics.density
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = ResourcesCompat.getFont(context, R.font.fraunces_regular)
                textSize = 20 * d
                color = c.textPrimary.toArgb()
            }
            val h = (24 * d).toInt()
            val w = paint.measureText(label).toInt().coerceAtLeast(1) + (2 * d).toInt()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawText(label, 0f, h / 2f - (paint.descent() + paint.ascent()) / 2, paint)
            return bmp
        }
    }
}

class OrbitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OrbitWidget()
}

/** Refreshes the home-screen widget after data changes, and every 30 minutes via WorkManager. */
object OrbitWidgetUpdater {
    private const val WORK = "orbit-widget-refresh"

    suspend fun update(context: Context) {
        runCatching { OrbitWidget().updateAll(context.applicationContext) }
    }

    fun schedulePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        OrbitWidgetUpdater.update(applicationContext)
        return Result.success()
    }
}

