package com.petein3d.museauto.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.petein3d.museauto.core.AiAgent
import com.petein3d.museauto.core.AudioRouter
import com.petein3d.museauto.core.MuseConfig
import com.petein3d.museauto.core.MuseState

/**
 * Narrowly scoped AccessibilityService restricted both in XML and at runtime strictly to
 * the 4 allowlisted AI apps: Meta Muse, Google Antigravity, Claude, and Gemini.
 */
class MuseAccessibilityService : AccessibilityService() {

    enum class PendingAction {
        NONE,
        TOGGLE_VOICE,
        START_VOICE,
        END_VOICE
    }

    private val handler = Handler(Looper.getMainLooper())
    private var pendingAction: PendingAction = PendingAction.NONE
    private var pendingAgent: AiAgent = AiAgent.MUSE
    private var pendingDeadlineMs: Long = 0L

    private val retryRunnable = object : Runnable {
        override fun run() {
            if (pendingAction == PendingAction.NONE) return
            if (System.currentTimeMillis() > pendingDeadlineMs) {
                val expiredAction = pendingAction
                val agent = pendingAgent
                pendingAction = PendingAction.NONE
                MuseState.setStatus(
                    "Timed out finding ${agent.shortName} ${if (expiredAction == PendingAction.END_VOICE) "hang-up" else "voice"} button — use Capture UI in app"
                )
                return
            }
            if (!tryExecutePendingAction()) {
                handler.postDelayed(this, RETRY_INTERVAL_MS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        MuseState.update { it.copy(accessibilityConnected = true) }
        MuseState.log("AI Accessibility controller connected (scoped to Muse, Antigravity, Claude, Gemini)")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        // Defense-in-depth: never inspect or act on any package outside the 4 AI apps.
        val agent = AiAgent.fromPackage(pkg) ?: return

        val root = findAgentRootNode(agent) ?: return
        val collected = collectNodes(root)
        val snapshots = collected.map { it.first }

        // Update live voice-active indicator for this AI window
        val customHangup = MuseConfig.getCustomHangupLabels(this, agent)
        val activeNow = MuseNodeMatcher.isVoiceSessionActive(agent, snapshots, customHangup)
        val currentActive = MuseState.snapshot.value.activeVoiceAgent
        if (activeNow && currentActive != agent) {
            MuseState.update { it.copy(activeVoiceAgent = agent) }
            MuseState.log("Detected active ${agent.displayName} voice session")
        } else if (!activeNow && currentActive == agent) {
            MuseState.update { it.copy(activeVoiceAgent = null) }
            MuseState.log("${agent.displayName} voice session idle")
        }

        // Optional one-shot UI node capture for troubleshooting label changes
        val captureTarget = MuseState.snapshot.value.captureTargetAgent
        if (captureTarget == agent) {
            val dump = MuseNodeMatcher.formatNodeDump(agent, snapshots)
            MuseState.update {
                it.copy(
                    captureTargetAgent = null,
                    lastNodeDump = dump
                )
            }
            MuseState.setStatus("Captured ${snapshots.size} UI nodes from ${agent.displayName}")
        }

        if (pendingAction != PendingAction.NONE && pendingAgent == agent) {
            executeAgainstNodes(agent, collected)
        }
    }

    override fun onInterrupt() {
        MuseState.log("Accessibility service interrupted")
    }

    override fun onDestroy() {
        handler.removeCallbacks(retryRunnable)
        if (instance === this) instance = null
        MuseState.update { it.copy(accessibilityConnected = false) }
        MuseState.log("Accessibility controller disconnected")
        super.onDestroy()
    }

    fun queueAction(agent: AiAgent, action: PendingAction) {
        handler.post {
            pendingAgent = agent
            pendingAction = action
            pendingDeadlineMs = System.currentTimeMillis() + ACTION_TIMEOUT_MS
            handler.removeCallbacks(retryRunnable)
            if (!tryExecutePendingAction()) {
                handler.postDelayed(retryRunnable, RETRY_INTERVAL_MS)
            }
        }
    }

    private fun tryExecutePendingAction(): Boolean {
        val root = findAgentRootNode(pendingAgent) ?: return false
        val collected = collectNodes(root)
        return executeAgainstNodes(pendingAgent, collected)
    }

    private fun executeAgainstNodes(
        agent: AiAgent,
        collected: List<Pair<NodeSnapshot, AccessibilityNodeInfo>>
    ): Boolean {
        val action = pendingAction
        if (action == PendingAction.NONE) return true

        val snapshots = collected.map { it.first }
        val customVoice = MuseConfig.getCustomVoiceLabels(this, agent)
        val customHangup = MuseConfig.getCustomHangupLabels(this, agent)

        val resolvedAction = when (action) {
            PendingAction.TOGGLE_VOICE -> {
                if (MuseNodeMatcher.isVoiceSessionActive(agent, snapshots, customHangup)) {
                    PendingAction.END_VOICE
                } else {
                    PendingAction.START_VOICE
                }
            }
            else -> action
        }

        val targetSnapshot = when (resolvedAction) {
            PendingAction.START_VOICE -> MuseNodeMatcher.findStartVoiceTarget(agent, snapshots, customVoice)
            PendingAction.END_VOICE -> MuseNodeMatcher.findHangupTarget(agent, snapshots, customHangup)
            else -> null
        } ?: return false

        val targetNode = collected.getOrNull(targetSnapshot.index)?.second ?: return false
        val tapped = clickNodeOrAncestor(targetNode)

        if (tapped) {
            pendingAction = PendingAction.NONE
            handler.removeCallbacks(retryRunnable)
            when (resolvedAction) {
                PendingAction.START_VOICE -> {
                    MuseState.update { it.copy(activeVoiceAgent = agent, selectedAgent = agent) }
                    MuseState.setStatus("${agent.displayName} voice started (tapped: ${targetSnapshot.combinedLabel})")
                    if (MuseConfig.isAutoRouteScoEnabled(this)) {
                        handler.postDelayed({ AudioRouter.routeToCarCommunicationDevice(this) }, 650L)
                    }
                }
                PendingAction.END_VOICE -> {
                    MuseState.update { it.copy(activeVoiceAgent = null) }
                    AudioRouter.setMicMuted(this, false)
                    AudioRouter.resetCommunicationDevice(this)
                    MuseState.setStatus("${agent.displayName} voice ended (tapped: ${targetSnapshot.combinedLabel})")
                }
                else -> Unit
            }
            return true
        }
        return false
    }

    private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun findAgentRootNode(agent: AiAgent): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == agent.packageName) {
            return active
        }
        for (window in windows) {
            val root = window.root ?: continue
            if (root.packageName?.toString() == agent.packageName) {
                return root
            }
        }
        return null
    }

    private fun collectNodes(root: AccessibilityNodeInfo): List<Pair<NodeSnapshot, AccessibilityNodeInfo>> {
        val results = mutableListOf<Pair<NodeSnapshot, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty() && results.size < MAX_NODES) {
            val node = queue.removeFirst()
            val idx = results.size
            val snapshot = NodeSnapshot(
                index = idx,
                text = node.text?.toString().orEmpty(),
                contentDescription = node.contentDescription?.toString().orEmpty(),
                viewId = node.viewIdResourceName.orEmpty(),
                className = node.className?.toString().orEmpty(),
                clickable = node.isClickable,
                enabled = node.isEnabled
            )
            results.add(snapshot to node)

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return results
    }

    companion object {
        private const val RETRY_INTERVAL_MS = 250L
        private const val ACTION_TIMEOUT_MS = 5000L
        private const val MAX_NODES = 250

        @Volatile
        private var instance: MuseAccessibilityService? = null

        fun isConnected(): Boolean = instance != null

        fun requestToggleVoice(agent: AiAgent): Boolean {
            val svc = instance ?: return false
            svc.queueAction(agent, PendingAction.TOGGLE_VOICE)
            return true
        }

        fun requestStartVoice(agent: AiAgent): Boolean {
            val svc = instance ?: return false
            svc.queueAction(agent, PendingAction.START_VOICE)
            return true
        }

        fun requestEndVoice(agent: AiAgent): Boolean {
            val svc = instance ?: return false
            svc.queueAction(agent, PendingAction.END_VOICE)
            return true
        }
    }
}
