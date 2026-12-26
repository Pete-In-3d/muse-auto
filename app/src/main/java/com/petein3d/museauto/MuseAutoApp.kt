package com.petein3d.museauto

import android.app.Application
import com.petein3d.museauto.core.MuseState

class MuseAutoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                MuseState.log("UNCAUGHT [${thread.name}]: ${throwable.javaClass.simpleName}: ${throwable.message}")
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
        MuseState.refreshPackageStatus(this)
        MuseState.log("Muse Auto initialized")
    }
}
