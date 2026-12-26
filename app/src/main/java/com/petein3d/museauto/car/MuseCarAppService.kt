package com.petein3d.museauto.car

import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Android Auto Car App Library entry point (IOT category).
 * Provides a driving-safe one-tap GridTemplate dashboard for Meta Muse Voice Mode,
 * car audio routing, and extensible Phase 2 Hue Bridge quick actions.
 */
class MuseCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        // Sideloaded personal Android Auto & Desktop Head Unit builds require allowing
        // the connected car projection host without Play Store signature allowlisting.
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session = MuseCarSession()
}
