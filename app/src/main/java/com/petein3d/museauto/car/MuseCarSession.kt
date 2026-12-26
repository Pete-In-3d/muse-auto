package com.petein3d.museauto.car

import android.content.Intent
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.petein3d.museauto.core.MuseState
import com.petein3d.museauto.media.MuseMediaService

class MuseCarSession : Session() {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                MuseState.update { it.copy(carConnected = true) }
                MuseState.log("Android Auto dashboard session connected")
                MuseMediaService.ensureStarted(carContext)
            }

            override fun onStop(owner: LifecycleOwner) {
                MuseState.update { it.copy(carConnected = false) }
                MuseState.log("Android Auto dashboard session disconnected")
            }
        })
    }

    override fun onCreateScreen(intent: Intent): Screen = MuseDashboardScreen(carContext)
}
