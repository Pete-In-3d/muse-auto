package com.petein3d.museauto.core

import androidx.annotation.DrawableRes
import com.petein3d.museauto.R

/**
 * Supported AI voice assistants that Muse Auto can launch and control hands-free
 * from Android Auto (steering-wheel Media controller + Car App Library dashboard).
 */
enum class AiAgent(
    val id: String,
    val displayName: String,
    val shortName: String,
    val packageName: String,
    val preferAssistIntent: Boolean,
    @DrawableRes val iconRes: Int,
    val defaultVoiceLabels: List<String>,
    val defaultHangupLabels: List<String>
) {
    MUSE(
        id = "muse",
        displayName = "Meta Muse",
        shortName = "Muse",
        packageName = "com.facebook.aura",
        preferAssistIntent = true,
        iconRes = R.drawable.ic_muse_spark,
        defaultVoiceLabels = listOf(
            "voice", "talk", "call", "avatar", "live",
            "speak", "start voice", "voice mode", "microphone", "mic"
        ),
        defaultHangupLabels = listOf(
            "end", "hang up", "hangup", "disconnect", "leave",
            "stop call", "end call", "end voice", "close voice", "finish"
        )
    ),
    ANTIGRAVITY(
        id = "antigravity",
        displayName = "Antigravity",
        shortName = "Antigravity",
        packageName = "com.google.android.apps.antigravity",
        preferAssistIntent = false,
        iconRes = R.drawable.ic_antigravity,
        defaultVoiceLabels = listOf(
            "voice", "talk", "live", "speak", "microphone",
            "mic", "dictate", "record", "voice input", "start voice"
        ),
        defaultHangupLabels = listOf(
            "end", "stop", "hang up", "hangup", "close voice",
            "stop recording", "stop listening", "end call", "end voice", "leave"
        )
    ),
    CLAUDE(
        id = "claude",
        displayName = "Claude",
        shortName = "Claude",
        packageName = "com.anthropic.claude",
        preferAssistIntent = false,
        iconRes = R.drawable.ic_claude,
        defaultVoiceLabels = listOf(
            "voice", "voice mode", "start voice", "talk", "speak",
            "audio", "waveform", "microphone", "mic", "use voice"
        ),
        defaultHangupLabels = listOf(
            "end", "end voice", "hang up", "hangup", "stop voice",
            "end call", "close voice", "leave", "disconnect", "exit voice"
        )
    ),
    GEMINI(
        id = "gemini",
        displayName = "Gemini Live",
        shortName = "Gemini",
        packageName = "com.google.android.apps.bard",
        preferAssistIntent = true,
        iconRes = R.drawable.ic_gemini,
        defaultVoiceLabels = listOf(
            "live", "gemini live", "talk live", "start live",
            "voice", "microphone", "mic", "speak"
        ),
        defaultHangupLabels = listOf(
            "end", "end live", "hang up", "hangup", "stop live",
            "close live", "end call", "leave", "disconnect"
        )
    );

    fun next(): AiAgent {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    fun previous(): AiAgent {
        val all = entries
        return all[(ordinal - 1 + all.size) % all.size]
    }

    companion object {
        val ALL_PACKAGES: Set<String> = entries.map { it.packageName }.toSet()

        fun fromId(id: String?): AiAgent =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MUSE

        fun fromPackage(pkg: String?): AiAgent? =
            entries.firstOrNull { it.packageName == pkg }
    }
}
