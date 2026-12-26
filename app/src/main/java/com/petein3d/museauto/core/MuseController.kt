package com.petein3d.museauto.core

import android.content.Context
import android.content.Intent
import com.petein3d.museauto.accessibility.MuseAccessibilityService

/**
 * Central command orchestrator invoked by:
 * - Android Auto Media Controller (steering wheel & Now Playing bar)
 * - Android Auto Car App Library Dashboard (GridTemplate tiles)
 * - Phone companion test panel & media notification
 */
object MuseController {

    fun toggleVoiceMode(context: Context): String {
        val appContext = context.applicationContext
        MuseState.refreshPackageStatus(appContext)
        if (!MuseState.snapshot.value.museInstalled) {
            val msg = "Meta Muse (${MuseConfig.MUSE_PACKAGE}) is not installed"
            MuseState.setStatus(msg)
            return msg
        }

        if (!MuseAccessibilityService.isConnected()) {
            launchMuseApp(appContext)
            val msg = "Opened Meta Muse — enable Accessibility service for 1-tap Voice Mode"
            MuseState.setStatus(msg)
            return msg
        }

        // If already active, try ending immediately; otherwise launch Muse & tap Voice
        val isActive = MuseState.snapshot.value.voiceActive
        launchMuseApp(appContext)
        val ok = if (isActive) {
            MuseAccessibilityService.requestEndVoice()
        } else {
            MuseAccessibilityService.requestToggleVoice()
        }
        val msg = if (ok) {
            if (isActive) "Ending Muse Voice Mode…" else "Toggling Muse Voice Mode…"
        } else {
            "Accessibility controller unavailable"
        }
        MuseState.setStatus(msg)
        return msg
    }

    fun startVoiceMode(context: Context): String {
        val appContext = context.applicationContext
        MuseState.refreshPackageStatus(appContext)
        if (!MuseState.snapshot.value.museInstalled) {
            val msg = "Meta Muse (${MuseConfig.MUSE_PACKAGE}) is not installed"
            MuseState.setStatus(msg)
            return msg
        }

        launchMuseApp(appContext)
        return if (MuseAccessibilityService.requestStartVoice()) {
            val msg = "Starting Muse Voice Mode…"
            MuseState.setStatus(msg)
            msg
        } else {
            val msg = "Opened Meta Muse — enable Accessibility for auto Voice tap"
            MuseState.setStatus(msg)
            msg
        }
    }

    fun endVoiceMode(context: Context): String {
        val appContext = context.applicationContext
        if (MuseAccessibilityService.requestEndVoice()) {
            launchMuseApp(appContext)
            val msg = "Hanging up Muse Voice Mode…"
            MuseState.setStatus(msg)
            return msg
        }
        AudioRouter.setMicMuted(appContext, false)
        AudioRouter.resetCommunicationDevice(appContext)
        MuseState.update { it.copy(voiceActive = false) }
        val msg = "Reset audio state (enable Accessibility to tap End Call in Muse)"
        MuseState.setStatus(msg)
        return msg
    }

    fun setMicMuted(context: Context, muted: Boolean): Boolean =
        AudioRouter.setMicMuted(context.applicationContext, muted)

    fun toggleMicMute(context: Context): Boolean =
        AudioRouter.toggleMicMute(context.applicationContext)

    fun refreshCarAudioRoute(context: Context): String =
        AudioRouter.routeToCarCommunicationDevice(context.applicationContext)

    fun openMuseOnly(context: Context): Boolean {
        val launched = launchMuseApp(context.applicationContext)
        MuseState.setStatus(
            if (launched) "Launched Meta Muse" else "Could not launch Meta Muse — check installation"
        )
        return launched
    }

    /**
     * Launches Meta Muse using the ungated ACTION_ASSIST intent first (proven fast path
     * for com.facebook.aura), falling back to the standard launcher intent.
     */
    private fun launchMuseApp(context: Context): Boolean {
        val assistIntent = Intent(Intent.ACTION_ASSIST).apply {
            setPackage(MuseConfig.MUSE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val assistResolved = runCatching {
            context.packageManager.resolveActivity(assistIntent, 0) != null
        }.getOrDefault(false)

        if (assistResolved) {
            val ok = runCatching {
                context.startActivity(assistIntent)
                true
            }.getOrDefault(false)
            if (ok) {
                MuseState.log("Fired ACTION_ASSIST → ${MuseConfig.MUSE_PACKAGE}")
                return true
            }
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(MuseConfig.MUSE_PACKAGE)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return runCatching {
            context.startActivity(launchIntent)
            MuseState.log("Fired launch intent → ${MuseConfig.MUSE_PACKAGE}")
            true
        }.getOrDefault(false)
    }
}
