package com.gurnoor.orbit

import android.content.Context
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.notify.Notifications
import com.gurnoor.orbit.notify.NudgeEngine
import com.gurnoor.orbit.widget.OrbitWidgetUpdater
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Work done once per process start, all off the main thread. What matters now (the day, the next
 * nudge) comes first; the rest waits until the first screen has settled, so it never competes with it.
 */
object AppStartup {
    /** Long enough for the first screen to load and draw on a slow phone. */
    private const val SETTLE_MS = 2_500L

    @OptIn(FlowPreview::class)
    fun run(context: Context, container: AppContainer) {
        container.scope.launch {
            Notifications.createChannels(context)
            container.rollover()
            container.habits.ensureDefaults()
            // Re-arm the next nudge in case the process was killed or an alarm was missed.
            NudgeEngine.reschedule(context, container)
            delay(SETTLE_MS)
            com.gurnoor.orbit.data.AutoAnchorSync.schedule(context)
            OrbitWidgetUpdater.schedulePeriodic(context)
            com.gurnoor.orbit.backup.BackupWorker.schedule(context)
            com.gurnoor.orbit.wellbeing.CheckIns.createChannel(context)
            com.gurnoor.orbit.wellbeing.UsageWorker.schedule(context)
            // §7.2: remember when 3.0 started, once.
            if (container.settings.current().v3Since == null) {
                val today = container.clock.today().toEpochDay()
                container.settings.update { if (it.v3Since == null) it.copy(v3Since = today) else it }
            }
            if (container.settings.current().notionToken.isNotBlank()) com.gurnoor.orbit.data.NotionSync.schedule(context)
        }
        // While the app is alive, any change to plans, tasks or XP refreshes the widget (debounced).
        container.scope.launch {
            delay(SETTLE_MS)
            val db = container.db
            combine(db.plans().plannedDays(), db.xp().lifetime(), db.tasks().unscheduledOpen(), db.tasks().plannedFor(container.clock.today())) { a, b, c, d -> listOf(a, b, c.size, d.hashCode()) }
                .drop(1)
                .debounce(1_000)
                .collect { OrbitWidgetUpdater.update(context) }
        }
    }
}
