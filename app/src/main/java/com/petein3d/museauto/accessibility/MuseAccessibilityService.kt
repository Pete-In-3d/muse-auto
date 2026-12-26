package com.petein3d.museauto.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.petein3d.museauto.core.AudioRouter
import com.petein3d.museauto.core.MuseConfig
import com.petein3d.museauto.core.MuseState

/**
 * Narrowly scoped AccessibilityService restricted both in XML and at runtime to
 * Meta Muse (com.facebook.aura). Taps the Muse Voice Mode or Hang-Up button when
 * explicitly requested by Android Auto or the Muse Auto control panel.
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
    private var pendingDeadlineMs: Long = 0L

    private val retryRunnable = object : Runnable {
        override fun run() {
            if (pendingAction == PendingAction.NONE) return
            if (System.currentTimeMillis() > pendingDeadlineMs) {
                val expired = pendingAction
                pendingAction = PendingAction.NONE
                MuseState.setStatus(
                    "Timed out finding Muse ${if (expired == PendingAction.END_VOICE) "hang-up" else "voice"} button — use Capture UI Nodes in app"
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
        MuseState.log("Accessibility controller connected (scoped strictly to ${MuseConfig.MUSE_PACKAGE})")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        // Defense-in-depth: never inspect or act on any package other than Meta Muse.
        if (pkg != MuseConfig.MUSE_PACKAGE) return

        val root = findMuseRootNode() ?: return
        try {
            val collected = collectNodes(root)
            val snapshots = collected.map { it.first }

            // Update live voice-active indicator whenever Meta Muse is visible
            val customHangup = MuseConfig.getCustomHangupLabels(this)
            val activeNow = MuseNodeMatcher.isVoiceSessionActive(snapshots, customHangup)
            if (MuseState.snapshot.value.voiceActive != activeNow) {
                MuseState.update { it.copy(voiceActive = activeNow) }
                MuseState.log(if (activeNow) "Detected active Muse Voice session" else "Muse Voice session idle")
            }

            // Optional one-shot UI node capture for troubleshooting label changes
            if (MuseState.snapshot.value.captureNextMuseDump) {
                val dump = MuseNodeMatcher.formatNodeDump(snapshots)
                MuseState.update {
                    it.copy(
                        captureNextMuseDump = false,
                        lastNodeDump = dump
                    )
                }
                MuseState.setStatus("Captured ${snapshots.size} UI nodes from Meta Muse")
            }

            if (pendingAction != PendingAction.NONE) {
                executeAgainstNodes(collected)
            }
        } finally {
            // Do not recycle root on API 34+ (no-op / deprecated), keep clean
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

    fun queueAction(action: PendingAction) {
        handler.post {
            pendingAction = action
            pendingDeadlineMs = System.currentTimeMillis() + ACTION_TIMEOUT_MS
            handler.removeCallbacks(retryRunnable)
            if (!tryExecutePendingAction()) {
                handler.postDelayed(retryRunnable, RETRY_INTERVAL_MS)
            }
        }
    }

    private fun tryExecutePendingAction(): Boolean {
        val root = findMuseRootNode() ?: return false
        val collected = collectNodes(root)
        return executeAgainstNodes(collected)
    }

    private fun executeAgainstNodes(collected: List<Pair<NodeSnapshot, AccessibilityNodeInfo>>): Boolean {
        val action = pendingAction
        if (action == PendingAction.NONE) return true

        val snapshots = collected.map { it.first }
        val customVoice = MuseConfig.getCustomVoiceLabels(this)
        val customHangup = MuseConfig.getCustomHangupLabels(this)

        val resolvedAction = when (action) {
            PendingAction.TOGGLE_VOICE -> {
                if (MuseNodeMatcher.isVoiceSessionActive(snapshots, customHangup)) {
                    PendingAction.END_VOICE
                } else {
                    PendingAction.START_VOICE
                }
            }
            else -> action
        }

        val targetSnapshot = when (resolvedAction) {
            PendingAction.START_VOICE -> MuseNodeMatcher.findStartVoiceTarget(snapshots, customVoice)
            PendingAction.END_VOICE -> MuseNodeMatcher.findHangupTarget(snapshots, customHangup)
            else -> null
        } ?: return false

        val targetNode = collected.getOrNull(targetSnapshot.index)?.second ?: return false
        val tapped = clickNodeOrAncestor(targetNode)

        if (tapped) {
            pendingAction = PendingAction.NONE
            handler.removeCallbacks(retryRunnable)
            when (resolvedAction) {
                PendingAction.START_VOICE -> {
                    MuseState.update { it.copy(voiceActive = true) }
                    MuseState.setStatus("Muse Voice Mode started (tapped: ${targetSnapshot.combinedLabel})")
                    if (MuseConfig.isAutoRouteScoEnabled(this)) {
                        handler.postDelayed({ AudioRouter.routeToCarCommunicationDevice(this) }, 650L)
                    }
                }
                PendingAction.END_VOICE -> {
                    MuseState.update { it.copy(voiceActive = false) }
                    AudioRouter.setMicMuted(this, false)
                    AudioRouter.resetCommunicationDevice(this)
                    MuseState.setStatus("Muse Voice Mode ended (tapped: ${targetSnapshot.combinedLabel})")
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

    private fun findMuseRootNode(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == MuseConfig.MUSE_PACKAGE) {
            return active
        }
        for (window in windows) {
            val root = window.root ?: continue
            if (root.packageName?.toString() == MuseConfig.MUSE_PACKAGE) {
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

        fun requestToggleVoice(): Boolean {
            val svc = instance ?: return false
            svc.queueAction(PendingAction.TOGGLE_VOICE)
            return true
        }

        fun requestStartVoice(): Boolean {
            val svc = instance ?: return false
            svc.queueAction(PendingAction.START_VOICE)
            return true
        }

        fun requestEndVoice(): Boolean {
            val svc = instance ?: return false
            svc.queueAction(PendingAction.END_VOICE)
            return true
        }
    }
}
