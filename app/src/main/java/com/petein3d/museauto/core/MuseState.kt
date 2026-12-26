package com.petein3d.museauto.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MuseSnapshot(
    val selectedAgent: AiAgent = AiAgent.MUSE,
    val activeVoiceAgent: AiAgent? = null,
    val installedAgents: Set<AiAgent> = emptySet(),
    val accessibilityConnected: Boolean = false,
    val mediaServiceRunning: Boolean = false,
    val carConnected: Boolean = false,
    val micMuted: Boolean = false,
    val audioRouteLabel: String = "Default",
    val statusLine: String = "Ready — Pick Muse, Antigravity, Claude, or Gemini",
    val captureTargetAgent: AiAgent? = null,
    val lastNodeDump: String = "",
    val eventLog: List<String> = emptyList()
) {
    val voiceActive: Boolean get() = activeVoiceAgent != null
    fun isInstalled(agent: AiAgent): Boolean = installedAgents.contains(agent)
}

object MuseState {
    private const val MAX_LOG_ENTRIES = 60

    private val _snapshot = MutableStateFlow(MuseSnapshot())
    val snapshot: StateFlow<MuseSnapshot> = _snapshot.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun update(transform: (MuseSnapshot) -> MuseSnapshot) {
        _snapshot.update(transform)
    }

    fun setStatus(message: String) {
        log(message)
        _snapshot.update { it.copy(statusLine = message) }
    }

    fun log(message: String) {
        val stamped = "${timeFmt.format(Date())}  $message"
        _snapshot.update { current ->
            val updated = (current.eventLog + stamped).takeLast(MAX_LOG_ENTRIES)
            current.copy(eventLog = updated)
        }
    }

    fun clearLog() {
        _snapshot.update { it.copy(eventLog = emptyList()) }
    }

    fun refreshPackageStatus(context: Context) {
        val installed = AiAgent.entries.filter { isPackageInstalled(context, it.packageName) }.toSet()
        val persisted = MuseConfig.getSelectedAgent(context)
        _snapshot.update { current ->
            current.copy(
                selectedAgent = persisted,
                installedAgents = installed
            )
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    internal fun resetForTest() {
        _snapshot.value = MuseSnapshot()
    }
}
