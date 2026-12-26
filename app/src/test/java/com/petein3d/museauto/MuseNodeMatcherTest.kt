package com.petein3d.museauto

import com.petein3d.museauto.accessibility.MuseNodeMatcher
import com.petein3d.museauto.accessibility.NodeSnapshot
import com.petein3d.museauto.core.AiAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseNodeMatcherTest {

    @Test
    fun findsMuseVoiceButtonAndIgnoresMuteAndSettings() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Settings", "com.facebook.aura:id/settings_btn", "ImageButton", true, true),
            NodeSnapshot(1, "", "Mute microphone", "com.facebook.aura:id/mute_btn", "ImageButton", true, true),
            NodeSnapshot(2, "", "Start Voice Mode", "com.facebook.aura:id/voice_mode_btn", "ImageButton", true, true)
        )

        val match = MuseNodeMatcher.findStartVoiceTarget(AiAgent.MUSE, nodes)
        assertNotNull(match)
        assertEquals(2, match?.index)
        assertFalse(MuseNodeMatcher.isVoiceSessionActive(AiAgent.MUSE, nodes))
    }

    @Test
    fun findsClaudeVoiceAndEndVoiceControls() {
        val idleNodes = listOf(
            NodeSnapshot(0, "", "Attach file", "com.anthropic.claude:id/attach", "ImageButton", true, true),
            NodeSnapshot(1, "", "Use voice mode", "com.anthropic.claude:id/voice_button", "ImageButton", true, true)
        )
        val startMatch = MuseNodeMatcher.findStartVoiceTarget(AiAgent.CLAUDE, idleNodes)
        assertEquals(1, startMatch?.index)

        val liveNodes = listOf(
            NodeSnapshot(0, "", "Mute", "com.anthropic.claude:id/mute", "ImageButton", true, true),
            NodeSnapshot(1, "", "End voice", "com.anthropic.claude:id/end_voice", "ImageButton", true, true)
        )
        assertTrue(MuseNodeMatcher.isVoiceSessionActive(AiAgent.CLAUDE, liveNodes))
        assertEquals(1, MuseNodeMatcher.findHangupTarget(AiAgent.CLAUDE, liveNodes)?.index)
    }

    @Test
    fun findsAntigravityAndGeminiVoiceControls() {
        val agyNodes = listOf(
            NodeSnapshot(0, "", "New task", "com.google.android.apps.antigravity:id/new_task", "Button", true, true),
            NodeSnapshot(1, "", "Voice input", "com.google.android.apps.antigravity:id/mic_btn", "ImageButton", true, true)
        )
        assertEquals(1, MuseNodeMatcher.findStartVoiceTarget(AiAgent.ANTIGRAVITY, agyNodes)?.index)

        val geminiNodes = listOf(
            NodeSnapshot(0, "", "Add image", "com.google.android.apps.bard:id/add_img", "ImageButton", true, true),
            NodeSnapshot(1, "", "Gemini Live", "com.google.android.apps.bard:id/live_btn", "ImageButton", true, true)
        )
        assertEquals(1, MuseNodeMatcher.findStartVoiceTarget(AiAgent.GEMINI, geminiNodes)?.index)
    }

    @Test
    fun customLabelsOverrideBuiltInDefaults() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Voice", "com.anthropic.claude:id/generic_voice", "ImageButton", true, true),
            NodeSnapshot(1, "", "Orb Live Chat", "com.anthropic.claude:id/orb_btn", "ImageButton", true, true)
        )

        val match = MuseNodeMatcher.findStartVoiceTarget(
            agent = AiAgent.CLAUDE,
            nodes = nodes,
            customVoiceLabels = listOf("orb live chat")
        )
        assertNotNull(match)
        assertEquals(1, match?.index)
    }

    @Test
    fun skipsDisabledNodesAndReturnsNullWhenNothingMatches() {
        val nodes = listOf(
            NodeSnapshot(0, "Voice", "", "com.facebook.aura:id/voice", "Button", true, false),
            NodeSnapshot(1, "Messages", "", "com.facebook.aura:id/messages", "Button", true, true)
        )

        assertNull(MuseNodeMatcher.findStartVoiceTarget(AiAgent.MUSE, nodes))
        assertNull(MuseNodeMatcher.findHangupTarget(AiAgent.MUSE, nodes))
    }

    @Test
    fun formatsReadableNodeDumpWithAgentHeader() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Voice Mode", "com.anthropic.claude:id/btn_voice", "ImageButton", true, true),
            NodeSnapshot(1, "", "", "", "LinearLayout", false, true)
        )
        val dump = MuseNodeMatcher.formatNodeDump(AiAgent.CLAUDE, nodes)
        assertTrue(dump.contains("Claude"))
        assertTrue(dump.contains("[CLICK]"))
        assertTrue(dump.contains("Voice Mode"))
    }
}
