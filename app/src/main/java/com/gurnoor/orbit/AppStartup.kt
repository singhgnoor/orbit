package com.gurnoor.orbit

import android.content.Context
import com.gurnoor.orbit.data.AppContainer
import kotlinx.coroutines.launch

/** Work done once per process start, all off the main thread. */
object AppStartup {
    fun run(context: Context, container: AppContainer) {
        container.scope.launch {
            container.rollover()
        }
    }
}
