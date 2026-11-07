package com.gurnoor.orbit.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.domain.NudgeKind
import com.gurnoor.orbit.domain.NudgePolicy
import com.gurnoor.orbit.domain.TaskStatus
import java.time.ZoneId

/**
 * Glue between [NudgePolicy] (pure decisions) and Android (alarms + notifications).
 * See docs/notes/a-nudge-scheduling.md.
 */
object NudgeEngine {
    private const val TAG = "Orbit"
    const val EXTRA_KIND = "kind"

    /** Builds the policy's view of the world from Room + DataStore. */
    suspend fun state(c: AppContainer): NudgePolicy.State {
        c.clock.refresh()
        val s = c.settings.current()
        val now = c.clock.now()
        val planDate = NudgePolicy.eveningPlanDate(now, s.nudgeConfig)
        val today = c.clock.today()
        val tomorrowPlan = c.db.plans().planOnce(planDate)
        val todayPlan = c.db.plans().planOnce(today)
        val log = c.settings.nudgeLogFor(planDate)
        return NudgePolicy.State(
            tomorrowPlanned = tomorrowPlan?.setAt != null,
            tomorrowSkipped = tomorrowPlan?.skippedAt != null,
            eveningSentCount = log.eveningCount,
            eveningPosted = log.eveningPosted,
            eveningDismissed = log.eveningDismissed,
            todayPlanned = todayPlan?.setAt != null,
            morningSent = log.morningSentFor == today,
        )
    }

    /**
     * Evaluates and (maybe) posts [kind]. With [debug] = true quiet hours and the slot time are
     * ignored, and evening/morning always post so they can be inspected; the follow-up still
     * obeys "Not tonight", dismissal and the two-per-evening cap so that rule can be tested.
     * Returns whether something was posted.
     */
    suspend fun fire(context: Context, c: AppContainer, kind: NudgeKind, debug: Boolean = false): Boolean {
        c.rollover()
        val s = c.settings.current()
        val now = c.clock.now()
        val cfg = s.nudgeConfig
        val st = state(c)
        val planDate = NudgePolicy.eveningPlanDate(now, cfg)
        val allowed = if (debug) {
            when (kind) {
                NudgeKind.FOLLOW_UP -> NudgePolicy.decide(kind, now.withHour(21).withMinute(30), cfg.copy(followUpEnabled = true), st)
                else -> true
            }
        } else {
            NudgePolicy.decide(kind, now, cfg, st)
        }
        Log.d(TAG, "nudge $kind allowed=$allowed debug=$debug state=$st")
        if (!allowed) return false
        when (kind) {
            NudgeKind.EVENING -> {
                Notifications.postEvening(context)
                c.settings.recordEveningPosted(planDate, first = true)
            }
            NudgeKind.FOLLOW_UP -> {
                Notifications.postFollowUp(context)
                c.settings.recordEveningPosted(planDate, first = false)
            }
            NudgeKind.MORNING -> {
                val today = c.clock.today()
                val titles = c.db.tasks().plannedForOnce(today).filter { it.status == TaskStatus.OPEN && it.slot != null }.map { it.title }
                    .ifEmpty { c.db.tasks().plannedForOnce(today).filter { it.slot != null }.map { it.title } }
                Notifications.postMorning(context, titles)
                c.settings.recordMorningSent(today)
            }
        }
        return true
    }

    /** Replaces the single pending alarm with the next slot. Safe to call any time. */
    suspend fun reschedule(context: Context, c: AppContainer) {
        c.clock.refresh()
        val s = c.settings.current()
        val am = context.getSystemService(AlarmManager::class.java)
        val next = NudgePolicy.nextAlarm(c.clock.now(), s.nudgeConfig) ?: return
        // The debug day offset shifts app time, so convert back to real wall-clock for the alarm.
        val realAt = next.at.minusDays(s.debugDayOffset.toLong())
        val triggerMs = realAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, NudgeReceiver::class.java).putExtra(EXTRA_KIND, next.kind.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Inexact window: needs no exact-alarm permission and is battery friendly.
        am.setWindow(AlarmManager.RTC_WAKEUP, triggerMs, next.windowLength.toMillis(), pi)
        Log.d(TAG, "next nudge ${next.kind} at ${next.at} (+${next.windowLength.toMinutes()}m window)")
    }

    /** "Not tonight" from the notification or the Plan screen. */
    suspend fun notTonight(context: Context, c: AppContainer) {
        c.clock.refresh()
        val planDate = NudgePolicy.eveningPlanDate(c.clock.now(), c.settings.current().nudgeConfig)
        c.plans.skip(planDate)
        Notifications.cancelEvening(context)
        reschedule(context, c)
    }

    /** After "Set tomorrow": clear the evening notification; the follow-up will see the plan. */
    suspend fun planned(context: Context, c: AppContainer) {
        Notifications.cancelEvening(context)
        reschedule(context, c)
    }
}
