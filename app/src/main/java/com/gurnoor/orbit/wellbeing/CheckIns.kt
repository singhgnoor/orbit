package com.gurnoor.orbit.wellbeing

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gurnoor.orbit.BuildConfig
import com.gurnoor.orbit.DeepLink
import com.gurnoor.orbit.MainActivity
import com.gurnoor.orbit.R
import com.gurnoor.orbit.container
import com.gurnoor.orbit.notify.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * The 15-minute check-in (ORBIT_3_SPEC §8.5, docs/notes/o-check-in-timing.md): one non-waking
 * ELAPSED_REALTIME alarm that ticks every 10 minutes, or exactly at the moment a check-in app's
 * stretch reaches the limit. No foreground service.
 */
object CheckIns {
    const val CHANNEL = "phone_check_ins"
    const val NOTIF_ID = 3000
    const val IDLE_TICK_MS = 10 * 60_000L
    private const val REQ_TICK = 300
    const val EXTRA_CHECKIN_ID = "check_in_id"
    const val EXTRA_REPLY = "reply"
    const val ACTION_REPLY = "com.gurnoor.orbit.CHECK_IN_REPLY"
    const val ACTION_TICK = "com.gurnoor.orbit.CHECK_IN_TICK"

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, ctx.getString(R.string.channel_checkins), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ctx.getString(R.string.channel_checkins_desc)
                // The app's name never shows on the lock screen.
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                enableVibration(false)
            },
        )
    }

    fun canExact(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun tickIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, REQ_TICK, Intent(ctx, CheckInReceiver::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Arms the single alarm [delayMs] from now. ELAPSED_REALTIME: never wakes a sleeping phone. */
    fun armIn(ctx: Context, delayMs: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1_000L)
        val pi = tickIntent(ctx)
        if (canExact(ctx)) {
            runCatching { am.setExact(AlarmManager.ELAPSED_REALTIME, at, pi) }.onFailure { am.setWindow(AlarmManager.ELAPSED_REALTIME, at, 60_000L, pi) }
        } else {
            am.setWindow(AlarmManager.ELAPSED_REALTIME, at, 60_000L, pi)
        }
    }

    fun disarm(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).cancel(tickIntent(ctx))

    /** Re-arm on boot, time change, update and app open: a first tick soon. */
    fun arm(ctx: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { tick(ctx) }
    }

    /** One tick: collect, decide, maybe ask, then set the next alarm. */
    suspend fun tick(ctx: Context) {
        val c = ctx.container
        val w = c.wellbeing
        val s = c.settings.current()
        if (!w.hasAccess()) { disarm(ctx); return }
        val now = System.currentTimeMillis()
        runCatching { w.collect(now) }
        val anyOn = w.dao.apps().any { it.checkIn }
        if (!s.checkInsOn || !anyOn) { disarm(ctx); return }

        val stretch = w.currentStretch(now)
        val app = stretch?.let { w.app(it.pkg) }
        val current = stretch?.let { CheckInPolicy.Current(it.pkg, app?.checkIn == true, it.start, it.activeMs, it.open) }
        val past = w.checkInsSince(now - 2 * 24 * 3_600_000L).map { CheckInPolicy.Past(it.askedAt, it.sessionStart) }
        val testLimit = if (BuildConfig.BUILD_TYPE == "dev") s.debugCheckInSeconds?.let { it * 1000L } else null
        val cfg = CheckInPolicy.Config(s.checkInMinutes, s.quietStartMinutes, s.quietEndMinutes, s.dayStartMinutes, testLimit)
        // The idle tick must stay shorter than the limit (10 of 15 minutes); the dev spike keeps the same ratio.
        val idle = testLimit?.let { maxOf(20_000L, it * 2 / 3) } ?: IDLE_TICK_MS
        when (val d = CheckInPolicy.decide(now, current, past, cfg, ZoneId.systemDefault())) {
            is CheckInPolicy.Decision.Post -> {
                val appRow = app!!
                val id = w.dao.insertCheckIn(CheckInEntity(appId = appRow.id, sessionStart = stretch.start, askedAt = now))
                if (id > 0) post(ctx, id, appRow.label, (stretch.activeMs / 60_000L).toInt(), d.silent)
                armIn(ctx, idle)
            }
            is CheckInPolicy.Decision.WaitUntil -> armIn(ctx, minOf(d.at - now, idle))
            CheckInPolicy.Decision.Nothing -> armIn(ctx, idle)
        }
    }

    private fun replyIntent(ctx: Context, id: Long, reply: String, req: Int) = PendingIntent.getBroadcast(
        ctx, req, Intent(ctx, CheckInReplyReceiver::class.java).setAction(ACTION_REPLY)
            .putExtra(EXTRA_CHECKIN_ID, id).putExtra(EXTRA_REPLY, reply),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @android.annotation.SuppressLint("MissingPermission") // Notifications.canPost checks it
    private fun post(ctx: Context, id: Long, label: String, minutes: Int, silent: Boolean) {
        if (!Notifications.canPost(ctx)) return
        val public = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_orbit)
            .setContentTitle(ctx.getString(R.string.checkin_public_title))
            .build()
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_orbit)
            .setColor(ContextCompat.getColor(ctx, R.color.powder_700))
            .setContentTitle(ctx.getString(R.string.checkin_title, minutes, label))
            .setContentText(ctx.getString(R.string.checkin_body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(silent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, ctx.getString(R.string.checkin_chatting), replyIntent(ctx, id, "CHATTING", 301))
            .addAction(0, ctx.getString(R.string.checkin_scrolling), replyIntent(ctx, id, "SCROLLING", 302))
            .addAction(0, ctx.getString(R.string.checkin_looking_up), replyIntent(ctx, id, "LOOKING_UP", 303))
            .build()
        NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
    }

    /** "Scrolling" leaves one line that goes away by itself after 10 seconds. */
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun reply(ctx: Context, id: Long, reply: String) {
        val c = ctx.container
        c.wellbeing.dao.reply(id, reply, System.currentTimeMillis())
        val nm = NotificationManagerCompat.from(ctx)
        if (reply != "SCROLLING") { nm.cancel(NOTIF_ID); return }
        val next = c.nextBlockLine()
        val text = if (next != null) ctx.getString(R.string.checkin_noted_next, next.first, next.second) else ctx.getString(R.string.checkin_noted)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_orbit)
            .setColor(ContextCompat.getColor(ctx, R.color.powder_700))
            .setContentTitle(text)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(10_000L)
            .setContentIntent(PendingIntent.getActivity(ctx, 304, MainActivity.intent(ctx, DeepLink.TODAY), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Notifications.canPost(ctx)) nm.notify(NOTIF_ID, n)
    }
}

private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { try { block() } finally { pending.finish() } }
}

class CheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async { CheckIns.tick(context) }
}

class CheckInReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async {
        val id = intent.getLongExtra(CheckIns.EXTRA_CHECKIN_ID, -1L)
        val reply = intent.getStringExtra(CheckIns.EXTRA_REPLY) ?: return@async
        if (id > 0 && reply in setOf("CHATTING", "SCROLLING", "LOOKING_UP")) CheckIns.reply(context, id, reply)
    }
}
