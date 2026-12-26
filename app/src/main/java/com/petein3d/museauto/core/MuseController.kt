package com.petein3d.museauto.core

import android.content.Context
import android.content.Intent
import com.petein3d.museauto.accessibility.MuseAccessibilityService

/**
 * Central multi-AI orchestrator invoked by:
 * - Android Auto Media Controller (steering wheel Skip/Play/Pause/Mic buttons)
 * - Android Auto Car App Library Dashboard (1-tap tiles for Muse, Antigravity, Claude, Gemini)
 * - Phone companion test panel & media notification
 */
object MuseController {

    fun selectAgent(context: Context, agent: AiAgent): String {
        val appContext = context.applicationContext
        MuseConfig.setSelectedAgent(appContext, agent)
        MuseState.update { it.copy(selectedAgent = agent) }
        val msg = "Selected ${agent.displayName}"
        MuseState.setStatus(msg)
        return msg
    }

    fun cycleAgent(context: Context, forward: Boolean = true): AiAgent {
        val appContext = context.applicationContext
        MuseState.refreshPackageStatus(appContext)
        val snap = MuseState.snapshot.value
        val candidates = AiAgent.entries.filter { snap.isInstalled(it) }.ifEmpty { AiAgent.entries }
        val currentIdx = candidates.indexOf(snap.selectedAgent).takeIf { it >= 0 } ?: 0
        val nextIdx = if (forward) {
            (currentIdx + 1) % candidates.size
        } else {
            (currentIdx - 1 + candidates.size) % candidates.size
        }
        val next = candidates[nextIdx]
        selectAgent(appContext, next)
        return next
    }

    fun toggleVoiceMode(context: Context, agent: AiAgent = MuseState.snapshot.value.selectedAgent): String {
        val appContext = context.applicationContext
        MuseState.refreshPackageStatus(appContext)
        MuseConfig.setSelectedAgent(appContext, agent)
        MuseState.update { it.copy(selectedAgent = agent) }

        val snap = MuseState.snapshot.value
        if (!snap.isInstalled(agent)) {
            val msg = "${agent.displayName} (${agent.packageName}) is not installed"
            MuseState.setStatus(msg)
            return msg
        }

        if (!MuseAccessibilityService.isConnected()) {
            launchAgentApp(appContext, agent)
            val msg = "Opened ${agent.displayName} — enable Accessibility for 1-tap voice"
            MuseState.setStatus(msg)
            return msg
        }

        val isThisAgentActive = snap.activeVoiceAgent == agent
        launchAgentApp(appContext, agent)
        val ok = if (isThisAgentActive) {
            MuseAccessibilityService.requestEndVoice(agent)
        } else {
            MuseAccessibilityService.requestToggleVoice(agent)
        }
        val msg = if (ok) {
            if (isThisAgentActive) "Ending ${agent.displayName} voice…" else "Starting ${agent.displayName} voice…"
        } else {
            "Accessibility controller unavailable"
        }
        MuseState.setStatus(msg)
        return msg
    }

    fun startVoiceMode(context: Context, agent: AiAgent = MuseState.snapshot.value.selectedAgent): String {
        val appContext = context.applicationContext
        MuseState.refreshPackageStatus(appContext)
        MuseConfig.setSelectedAgent(appContext, agent)
        MuseState.update { it.copy(selectedAgent = agent) }

        if (!MuseState.snapshot.value.isInstalled(agent)) {
            val msg = "${agent.displayName} (${agent.packageName}) is not installed"
            MuseState.setStatus(msg)
            return msg
        }

        launchAgentApp(appContext, agent)
        return if (MuseAccessibilityService.requestStartVoice(agent)) {
            val msg = "Starting ${agent.displayName} voice…"
            MuseState.setStatus(msg)
            msg
        } else {
            val msg = "Opened ${agent.displayName} — enable Accessibility for auto Voice tap"
            MuseState.setStatus(msg)
            msg
        }
    }

    fun endVoiceMode(context: Context, agent: AiAgent? = null): String {
        val appContext = context.applicationContext
        val target = agent
            ?: MuseState.snapshot.value.activeVoiceAgent
            ?: MuseState.snapshot.value.selectedAgent

        if (MuseAccessibilityService.requestEndVoice(target)) {
            launchAgentApp(appContext, target)
            val msg = "Hanging up ${target.displayName}…"
            MuseState.setStatus(msg)
            return msg
        }
        AudioRouter.setMicMuted(appContext, false)
        AudioRouter.resetCommunicationDevice(appContext)
        MuseState.update { it.copy(activeVoiceAgent = null) }
        val msg = "Reset audio state (enable Accessibility to tap End in ${target.shortName})"
        MuseState.setStatus(msg)
        return msg
    }

    fun setMicMuted(context: Context, muted: Boolean): Boolean =
        AudioRouter.setMicMuted(context.applicationContext, muted)

    fun toggleMicMute(context: Context): Boolean =
        AudioRouter.toggleMicMute(context.applicationContext)

    fun refreshCarAudioRoute(context: Context): String =
        AudioRouter.routeToCarCommunicationDevice(context.applicationContext)

    fun openAgentOnly(context: Context, agent: AiAgent = MuseState.snapshot.value.selectedAgent): Boolean {
        val appContext = context.applicationContext
        MuseConfig.setSelectedAgent(appContext, agent)
        MuseState.update { it.copy(selectedAgent = agent) }
        val launched = launchAgentApp(appContext, agent)
        MuseState.setStatus(
            if (launched) "Launched ${agent.displayName}" else "${agent.displayName} is not installed"
        )
        return launched
    }

    private fun launchAgentApp(context: Context, agent: AiAgent): Boolean {
        if (agent.preferAssistIntent) {
            val assistIntent = Intent(Intent.ACTION_ASSIST).apply {
                setPackage(agent.packageName)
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
                    MuseState.log("Fired ACTION_ASSIST → ${agent.displayName} (${agent.packageName})")
                    return true
                }
            }
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(agent.packageName)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return runCatching {
            context.startActivity(launchIntent)
            MuseState.log("Launched ${agent.displayName} (${agent.packageName})")
            true
        }.getOrDefault(false)
    }
}
