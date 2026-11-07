package com.gurnoor.orbit

import android.content.Context
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.notify.Notifications
import com.gurnoor.orbit.notify.NudgeEngine
import kotlinx.coroutines.launch

/** Work done once per process start, all off the main thread. */
object AppStartup {
    fun run(context: Context, container: AppContainer) {
        container.scope.launch {
            Notifications.createChannels(context)
            container.rollover()
            // Re-arm the next nudge in case the process was killed or an alarm was missed.
            NudgeEngine.reschedule(context, container)
        }
    }
}
