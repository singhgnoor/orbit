package com.gurnoor.orbit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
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
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.LocalSize
import androidx.compose.ui.unit.DpSize
import androidx.glance.layout.fillMaxWidth
import com.gurnoor.orbit.data.effectiveSize
import com.gurnoor.orbit.data.sizeIsGuess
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
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin

/** One of today's three on the widget. */
data class WidgetTask(val id: Long, val title: String, val done: Boolean, val size: com.gurnoor.orbit.domain.TaskSize, val guess: Boolean)

/** A timed thing still ahead today: "Read chapter 4 · 14:00". */
data class WidgetNext(val title: String, val time: String)

/** What the widget shows, loaded once per refresh. Never phone usage (ORBIT_3_SPEC §6). */
data class WidgetState(
    val tasks: List<WidgetTask>,
    val plannedDays: Int,
    val next: List<WidgetNext>,
    val eveningLine: Boolean,
) {
    val done: Int get() = tasks.count { it.done }
    val total: Int get() = tasks.size
}

/**
 * The 4×2 widget, extended (ORBIT_3_SPEC §6): today's three with a checkbox and size mark, a small
 * ring, and "Next · Read chapter 4 · 14:00". At 4×3 and up, the two blocks after that too.
 */
class OrbitWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = load(context.container)
        val ring = ringBitmap(context, state.done, state.total, 56)
        val marks = com.gurnoor.orbit.domain.TaskSize.entries.associateWith { sizeBitmap(context, it, false, false) }
        val marksDone = com.gurnoor.orbit.domain.TaskSize.entries.associateWith { sizeBitmap(context, it, true, false) }
        val marksGuess = com.gurnoor.orbit.domain.TaskSize.entries.associateWith { sizeBitmap(context, it, false, true) }
        val boxOn = checkBitmap(context, true)
        val boxOff = checkBitmap(context, false)
        provideContent {
            Content(context, state, ring) { t -> Triple(if (t.done) marksDone[t.size]!! else if (t.guess) marksGuess[t.size]!! else marks[t.size]!!, if (t.done) boxOn else boxOff, Unit) }
        }
    }

    @Composable
    private fun Content(context: Context, s: WidgetState, ring: Bitmap, art: (WidgetTask) -> Triple<Bitmap, Bitmap, Unit>) {
        val c = OrbitColors()
        val large = LocalSize.current.height >= LARGE.height
        val openToday = actionStartActivity(MainActivity.intent(context, DeepLink.TODAY))
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(ColorProvider(c.bgCard)).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (s.tasks.isEmpty()) {
                // Nothing planned, and that's okay.
                Column(GlanceModifier.defaultWeight().fillMaxWidth().clickable(openToday)) {
                    Text(context.getString(R.string.widget_nothing_planned), maxLines = 2, style = TextStyle(color = ColorProvider(c.textPrimary), fontSize = 15.sp, fontWeight = FontWeight.Medium))
                    Spacer(GlanceModifier.height(8.dp))
                    Text(
                        context.getString(R.string.fresh_pick_one), maxLines = 1,
                        style = TextStyle(color = ColorProvider(c.textPowder), fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        modifier = GlanceModifier.cornerRadius(16.dp).background(ColorProvider(c.accentPowderWash)).padding(horizontal = 12.dp, vertical = 6.dp)
                            .clickable(actionStartActivity(MainActivity.intent(context, DeepLink.PICK_ONE))),
                    )
                }
            } else {
                Row(GlanceModifier.defaultWeight().fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(GlanceModifier.defaultWeight()) {
                        s.tasks.forEach { t ->
                            val (mark, box, _) = art(t)
                            Row(GlanceModifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                                // The checkbox completes through TaskRepository: same XP and surprise as in the app. Tap again to undo.
                                Image(
                                    ImageProvider(box),
                                    contentDescription = context.getString(if (t.done) R.string.widget_untick else R.string.widget_tick, t.title),
                                    modifier = GlanceModifier.size(30.dp).padding(5.dp)
                                        .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(ToggleTaskAction.TASK to t.id))),
                                )
                                Spacer(GlanceModifier.width(4.dp))
                                Image(ImageProvider(mark), contentDescription = null, modifier = GlanceModifier.size(16.dp))
                                Spacer(GlanceModifier.width(6.dp))
                                Text(
                                    t.title, maxLines = 1,
                                    style = TextStyle(color = ColorProvider(if (t.done) c.textDone else c.textPrimary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                    modifier = GlanceModifier.defaultWeight().clickable(openToday),
                                )
                            }
                        }
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Image(ImageProvider(ring), contentDescription = context.getString(R.string.widget_ring_cd, s.done, s.total), modifier = GlanceModifier.size(56.dp).clickable(openToday))
                }
            }
            if (large) s.next.drop(1).take(2).forEach { n ->
                Text(
                    context.getString(R.string.widget_block_line, n.time, n.title), maxLines = 1,
                    style = TextStyle(color = ColorProvider(c.textSecondary), fontSize = 12.sp),
                    modifier = GlanceModifier.padding(top = 2.dp).clickable(openToday),
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            val bottom = when {
                s.eveningLine -> context.getString(R.string.widget_evening_line)
                s.next.isNotEmpty() -> context.getString(R.string.widget_next_line, s.next[0].title, s.next[0].time)
                s.tasks.any { !it.done } -> context.getString(R.string.widget_next_untimed, s.tasks.first { !it.done }.title)
                else -> context.getString(R.string.widget_nothing_next)
            }
            Text(
                bottom, maxLines = 1,
                style = TextStyle(color = ColorProvider(c.textSecondary), fontSize = 12.sp),
                modifier = GlanceModifier.clickable(actionStartActivity(MainActivity.intent(context, if (s.eveningLine) DeepLink.PLAN else DeepLink.TODAY))),
            )
        }
    }

    companion object {
        val SMALL = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 180.dp)

        suspend fun load(c: AppContainer): WidgetState {
            c.rollover()
            // DayClock: after "Set tomorrow" it's still today's three until 04:00.
            val today = c.clock.today()
            val now = c.clock.now()
            val nowI = c.clock.instant()
            val s = c.settings.current()
            val three = c.db.tasks().plannedForOnce(today).filter { it.slot != null && it.status != TaskStatus.LET_GO }.sortedBy { it.slot }
            val events = runCatching { c.todayEventsOnce() }.getOrDefault(emptyList()).map { WidgetNext(it.title, it.time) }
            // Orbit blocks kept only in Orbit (no calendar) still count as "next".
            val local = c.db.tasks().plannedForOnce(today)
                .filter { it.status == TaskStatus.OPEN && it.calendarEventId == null && it.scheduledStart?.isAfter(nowI) == true }
                .map { t -> WidgetNext(t.title, com.gurnoor.orbit.ui.Format.time(t.scheduledStart!!.atZone(c.clock.zone()).toLocalTime())) }
            // "HH:mm" sorts in time order within the day.
            val merged = (events + local).sortedBy { it.time }
            val tomorrowPlanned = c.db.plans().planOnce(c.clock.tomorrow())?.setAt != null
            return WidgetState(
                tasks = three.map { WidgetTask(it.id, it.title, it.status == TaskStatus.DONE, it.effectiveSize, it.sizeIsGuess) },
                plannedDays = c.plans.plannedDays.first(),
                next = merged,
                eveningLine = now.hour >= 18 && !tomorrowPlanned && s.onboardingDone,
            )
        }

        /** A size mark as a bitmap (§4.1): text/secondary, text/powder once done, faded while a guess. */
        fun sizeBitmap(context: Context, size: com.gurnoor.orbit.domain.TaskSize, done: Boolean, guess: Boolean): Bitmap {
            val c = OrbitColors()
            val d = context.resources.displayMetrics.density
            val px = (20 * d).toInt()
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val col = (if (done) c.textPowder else c.textSecondary).let { if (guess) it.copy(alpha = 0.4f) else it }.toArgb()
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
            val cx = px / 2f
            when (size) {
                com.gurnoor.orbit.domain.TaskSize.QUICK -> canvas.drawCircle(cx, cx, 4 * d, p)
                com.gurnoor.orbit.domain.TaskSize.MEDIUM -> canvas.drawCircle(cx, cx, 7 * d, p)
                com.gurnoor.orbit.domain.TaskSize.DEEP -> {
                    canvas.drawCircle(cx, cx, 7 * d, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
                    canvas.save(); canvas.rotate(-20f, cx, cx)
                    canvas.drawOval(RectF(cx - 10 * d + d, cx - 3.6f * d, cx + 10 * d - d, cx + 3.6f * d), p)
                    canvas.restore()
                }
            }
            return bmp
        }

        /** The app's checkbox (22dp, radius 6): powder when ticked. */
        fun checkBitmap(context: Context, checked: Boolean): Bitmap {
            val c = OrbitColors()
            val d = context.resources.displayMetrics.density
            val px = (22 * d).toInt()
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val r = RectF(1.5f * d, 1.5f * d, px - 1.5f * d, px - 1.5f * d)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (checked) {
                p.color = c.textPowder.toArgb(); canvas.drawRoundRect(r, 6 * d, 6 * d, p)
                p.color = c.bgCard.toArgb(); p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.strokeCap = Paint.Cap.ROUND
                val path = android.graphics.Path().apply { moveTo(6.5f * d, 11.5f * d); lineTo(9.5f * d, 14.5f * d); lineTo(15.5f * d, 8f * d) }
                canvas.drawPath(path, p)
            } else {
                p.color = c.textMuted.toArgb(); p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
                canvas.drawRoundRect(r, 6 * d, 6 * d, p)
            }
            return bmp
        }

        /** The ring drawn natively (Glance has no Canvas): paper track, powder arc, orange moon, Fraunces count. */
        fun ringBitmap(context: Context, done: Int, total: Int, sizeDp: Int = 76): Bitmap {
            val c = OrbitColors()
            val px = (sizeDp * context.resources.displayMetrics.density).toInt()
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

/** Ticks or unticks one of today's three from the home screen. */
class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TASK] ?: return
        val c = context.container
        c.db.tasks().byId(id)?.let { c.tasks.toggle(it) }
        OrbitWidgetUpdater.update(context)
    }

    companion object { val TASK = ActionParameters.Key<Long>("task") }
}

class OrbitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OrbitWidget()

    /** The first widget was placed / the last one removed: the half-hourly refresh runs only in between. */
    override fun onEnabled(context: Context) { super.onEnabled(context); OrbitWidgetUpdater.schedulePeriodic(context, placed = true) }
    override fun onDisabled(context: Context) { super.onDisabled(context); OrbitWidgetUpdater.schedulePeriodic(context, placed = false) }
}

/** Refreshes the home-screen widget after data changes, and every 30 minutes via WorkManager. */
object OrbitWidgetUpdater {
    private const val WORK = "orbit-widget-refresh"

    suspend fun update(context: Context) {
        runCatching { OrbitWidget().updateAll(context.applicationContext) }
    }

    private fun isPlaced(context: Context): Boolean = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, OrbitWidgetReceiver::class.java)).isNotEmpty()
    }.getOrDefault(true)

    fun schedulePeriodic(context: Context, placed: Boolean = isPlaced(context)) {
        if (!placed) { WorkManager.getInstance(context).cancelUniqueWork(WORK); return }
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

