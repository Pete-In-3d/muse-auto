package com.petein3d.museauto.accessibility

import com.petein3d.museauto.core.AiAgent

data class NodeSnapshot(
    val index: Int,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val clickable: Boolean,
    val enabled: Boolean
) {
    val combinedLabel: String
        get() = listOf(contentDescription, text, viewId.substringAfterLast('/'))
            .filter { it.isNotBlank() }
            .joinToString(" | ")
            .lowercase()
}

/**
 * Pure Kotlin matching engine for locating Voice Mode start and hang-up controls across
 * Meta Muse, Google Antigravity, Claude, and Gemini Live.
 */
object MuseNodeMatcher {

    private val EXCLUDED_FOR_START = listOf(
        "mute", "unmute", "end", "hang", "disconnect", "leave", "settings", "history", "delete", "clear"
    )

    private val EXCLUDED_FOR_HANGUP = listOf(
        "mute", "unmute", "speaker", "bluetooth", "audio", "camera", "video", "caption", "share"
    )

    fun isVoiceSessionActive(
        agent: AiAgent,
        nodes: List<NodeSnapshot>,
        customHangupLabels: List<String> = emptyList()
    ): Boolean = findHangupTarget(agent, nodes, customHangupLabels) != null

    fun findStartVoiceTarget(
        agent: AiAgent,
        nodes: List<NodeSnapshot>,
        customVoiceLabels: List<String> = emptyList()
    ): NodeSnapshot? {
        return findBestMatch(
            nodes = nodes,
            customTerms = customVoiceLabels,
            defaultTerms = agent.defaultVoiceLabels,
            excludedTerms = EXCLUDED_FOR_START
        )
    }

    fun findHangupTarget(
        agent: AiAgent,
        nodes: List<NodeSnapshot>,
        customHangupLabels: List<String> = emptyList()
    ): NodeSnapshot? {
        return findBestMatch(
            nodes = nodes,
            customTerms = customHangupLabels,
            defaultTerms = agent.defaultHangupLabels,
            excludedTerms = EXCLUDED_FOR_HANGUP
        )
    }

    private fun findBestMatch(
        nodes: List<NodeSnapshot>,
        customTerms: List<String>,
        defaultTerms: List<String>,
        excludedTerms: List<String>
    ): NodeSnapshot? {
        var bestNode: NodeSnapshot? = null
        var bestScore = 0

        for (node in nodes) {
            if (!node.enabled) continue
            val desc = node.contentDescription.trim().lowercase()
            val text = node.text.trim().lowercase()
            val id = node.viewId.substringAfterLast('/').trim().lowercase()
            if (desc.isEmpty() && text.isEmpty() && id.isEmpty()) continue

            val combined = "$desc $text $id"
            if (excludedTerms.any { term -> containsWordOrPhrase(combined, term) }) {
                continue
            }

            var score = 0
            // Custom user overrides always beat built-in heuristics
            for (term in customTerms) {
                val t = term.trim().lowercase()
                if (t.isEmpty()) continue
                score = maxOf(score, scoreTerm(desc, text, id, t, baseBoost = 200))
            }

            for ((rank, term) in defaultTerms.withIndex()) {
                val rankBoost = (defaultTerms.size - rank) * 2
                score = maxOf(score, scoreTerm(desc, text, id, term, baseBoost = 50 + rankBoost))
            }

            if (score > 0 && node.clickable) {
                score += 25
            }

            if (score > bestScore) {
                bestScore = score
                bestNode = node
            }
        }
        return bestNode
    }

    private fun scoreTerm(
        desc: String,
        text: String,
        id: String,
        term: String,
        baseBoost: Int
    ): Int {
        return when {
            desc == term || text == term -> baseBoost + 40
            containsWordOrPhrase(desc, term) -> baseBoost + 28
            containsWordOrPhrase(text, term) -> baseBoost + 24
            id.contains(term.replace(" ", "_")) || id.contains(term.replace(" ", "")) -> baseBoost + 18
            else -> 0
        }
    }

    private fun containsWordOrPhrase(haystack: String, needle: String): Boolean {
        if (haystack.isEmpty() || needle.isEmpty()) return false
        val escaped = Regex.escape(needle)
        return Regex("(^|[^a-z0-9])$escaped($|[^a-z0-9])").containsMatchIn(haystack)
    }

    fun formatNodeDump(agent: AiAgent, nodes: List<NodeSnapshot>): String {
        val interesting = nodes.filter {
            it.clickable || it.contentDescription.isNotBlank() || it.text.isNotBlank()
        }
        if (interesting.isEmpty()) return "No labeled or clickable nodes found in ${agent.displayName}."
        val header = "=== ${agent.displayName} (${agent.packageName}) ===\n"
        return header + interesting.take(45).joinToString("\n") { node ->
            val clickTag = if (node.clickable) "[CLICK]" else "[VIEW]"
            val desc = node.contentDescription.ifBlank { "-" }
            val text = node.text.ifBlank { "-" }
            val id = node.viewId.substringAfterLast('/').ifBlank { "-" }
            "$clickTag desc=\"$desc\" text=\"$text\" id=\"$id\""
        }
    }
}
