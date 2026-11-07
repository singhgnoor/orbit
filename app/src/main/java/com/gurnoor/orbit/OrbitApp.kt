package com.gurnoor.orbit

import android.app.Application
import android.content.Context
import com.gurnoor.orbit.data.AppContainer

/** Holds the [AppContainer]. Registered in the manifest via android:name. */
class OrbitApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppStartup.run(this, container)
    }
}

val Context.container: AppContainer get() = (applicationContext as OrbitApp).container
