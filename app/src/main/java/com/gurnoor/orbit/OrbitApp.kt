package com.gurnoor.orbit

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import com.gurnoor.orbit.data.AppContainer

/** Holds the [AppContainer]. Registered in the manifest via android:name. */
class OrbitApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    /** WorkManager starts when first used (in the background), not on the main thread at every launch. */
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // A restore stages its databases; swap them in before anything opens them.
        com.gurnoor.orbit.backup.BackupManager.applyPendingRestore(this)
        container = AppContainer(this)
        AppStartup.run(this, container)
    }
}

val Context.container: AppContainer get() = (applicationContext as OrbitApp).container
