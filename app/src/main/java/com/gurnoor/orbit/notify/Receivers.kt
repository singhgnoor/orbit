package com.gurnoor.orbit.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gurnoor.orbit.container
import com.gurnoor.orbit.domain.NudgeKind
import com.gurnoor.orbit.domain.NudgePolicy
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Runs [block] off the main thread while keeping the receiver alive (goAsync). */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try { block() } finally { pending.finish() }
    }
}

/** Fired by the single AlarmManager window: decide, maybe post, schedule the next slot. */
class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async {
        val c = context.container
        val kind = intent.getStringExtra(NudgeEngine.EXTRA_KIND)?.let { runCatching { NudgeKind.valueOf(it) }.getOrNull() }
        if (kind != null) NudgeEngine.fire(context, c, kind)
        NudgeEngine.reschedule(context, c)
        OrbitWidgetUpdater.update(context)
    }
}

/** Notification buttons that don't open the app: "Not tonight", and swipe-to-dismiss. */
class NudgeActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async {
        val c = context.container
        when (intent.action) {
            ACTION_NOT_TONIGHT -> NudgeEngine.notTonight(context, c)
            ACTION_DISMISSED -> {
                c.clock.refresh()
                c.settings.recordEveningDismissed(NudgePolicy.eveningPlanDate(c.clock.now(), c.settings.current().nudgeConfig))
            }
        }
    }

    companion object {
        const val ACTION_NOT_TONIGHT = "com.gurnoor.orbit.NOT_TONIGHT"
        const val ACTION_DISMISSED = "com.gurnoor.orbit.DISMISSED"
    }
}

/**
 * Alarms are cleared on reboot and are wall-clock based, so after boot, a clock/time-zone change,
 * or an app update we simply recompute the next slot.
 */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async {
        val c = context.container
        c.rollover()
        NudgeEngine.reschedule(context, c)
        OrbitWidgetUpdater.update(context)
        // Boot, time change and update clear or shift alarms: tick the check-in now (§8.5).
        com.gurnoor.orbit.wellbeing.CheckIns.tick(context)
    }
}
