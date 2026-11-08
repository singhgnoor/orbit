package com.gurnoor.orbit.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gurnoor.orbit.DeepLink
import com.gurnoor.orbit.MainActivity
import com.gurnoor.orbit.R

/** Channels and the three notifications. Android draws them; we only set copy, actions, channel. */
object Notifications {
    const val CHANNEL_EVENING = "evening_plan"
    const val CHANNEL_MORNING = "morning_brief"
    const val ID_EVENING = 2000
    const val ID_MORNING = 2001

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_EVENING, context.getString(R.string.channel_evening), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_evening_desc) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MORNING, context.getString(R.string.channel_morning), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = context.getString(R.string.channel_morning_desc)
                    setSound(null, null) // the brief is silent
                    enableVibration(false)
                },
        )
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (android.os.Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun openApp(context: Context, link: DeepLink, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context, requestCode, MainActivity.intent(context, link),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, NudgeActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun base(context: Context, channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_orbit)
        .setColor(ContextCompat.getColor(context, R.color.powder_700))
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)

    /** 20:00 — "Ready to set up tomorrow?" with Plan now · Not tonight. */
    fun postEvening(context: Context) {
        if (!canPost(context)) return
        val n = base(context, CHANNEL_EVENING)
            .setContentTitle(context.getString(R.string.notif_evening_title))
            .setContentText(context.getString(R.string.notif_evening_body))
            .setContentIntent(openApp(context, DeepLink.PLAN, 10))
            // Swiping it away means "not now": the follow-up stays quiet.
            .setDeleteIntent(action(context, NudgeActionReceiver.ACTION_DISMISSED, 11))
            .addAction(0, context.getString(R.string.notif_plan_now), openApp(context, DeepLink.PLAN, 12))
            .addAction(0, context.getString(R.string.notif_not_tonight), action(context, NudgeActionReceiver.ACTION_NOT_TONIGHT, 13))
            .build()
        notify(context, ID_EVENING, n)
    }

    /** 21:30, once — "Still want to plan?" with Plan now. Replaces the first one in place. */
    fun postFollowUp(context: Context) {
        if (!canPost(context)) return
        val body = context.getString(R.string.notif_followup_body)
        val n = base(context, CHANNEL_EVENING)
            .setContentTitle(context.getString(R.string.notif_followup_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp(context, DeepLink.PLAN, 14))
            .addAction(0, context.getString(R.string.notif_plan_now), openApp(context, DeepLink.PLAN, 15))
            .build()
        notify(context, ID_EVENING, n)
    }

    /** 07:30 — "Today's three are ready", silent. Tap opens Today. */
    fun postMorning(context: Context, titles: List<String>) {
        if (!canPost(context) || titles.isEmpty()) return
        val title = when (titles.size) {
            1 -> context.getString(R.string.notif_morning_title_1)
            2 -> context.getString(R.string.notif_morning_title_2)
            else -> context.getString(R.string.notif_morning_title)
        }
        val body = context.getString(R.string.notif_morning_body, titles.joinToString(" · "))
        val n = base(context, CHANNEL_MORNING)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp(context, DeepLink.TODAY, 16))
            // Daily log: one more door into the morning sleep log — no new notification.
            .addAction(0, context.getString(R.string.notif_log_sleep), openApp(context, DeepLink.LOG_MORNING, 17))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        notify(context, ID_MORNING, n)
    }

    fun cancelEvening(context: Context) = NotificationManagerCompat.from(context).cancel(ID_EVENING)

    @android.annotation.SuppressLint("MissingPermission") // checked in canPost()
    private fun notify(context: Context, id: Int, n: android.app.Notification) {
        NotificationManagerCompat.from(context).notify(id, n)
    }
}
