package com.petein3d.museauto

import com.petein3d.museauto.accessibility.MuseNodeMatcher
import com.petein3d.museauto.accessibility.NodeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseNodeMatcherTest {

    @Test
    fun findsStandardVoiceButtonAndIgnoresMuteAndSettings() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Settings", "com.facebook.aura:id/settings_btn", "ImageButton", true, true),
            NodeSnapshot(1, "", "Mute microphone", "com.facebook.aura:id/mute_btn", "ImageButton", true, true),
            NodeSnapshot(2, "", "Start Voice Mode", "com.facebook.aura:id/voice_mode_btn", "ImageButton", true, true)
        )

        val match = MuseNodeMatcher.findStartVoiceTarget(nodes)
        assertNotNull(match)
        assertEquals(2, match?.index)
        assertFalse(MuseNodeMatcher.isVoiceSessionActive(nodes))
    }

    @Test
    fun detectsActiveSessionWhenHangupButtonPresent() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Mute", "com.facebook.aura:id/mute_button", "ImageButton", true, true),
            NodeSnapshot(1, "", "End call", "com.facebook.aura:id/end_call_button", "ImageButton", true, true),
            NodeSnapshot(2, "Speaker", "", "com.facebook.aura:id/speaker_btn", "Button", true, true)
        )

        assertTrue(MuseNodeMatcher.isVoiceSessionActive(nodes))
        val hangup = MuseNodeMatcher.findHangupTarget(nodes)
        assertNotNull(hangup)
        assertEquals(1, hangup?.index)
    }

    @Test
    fun customLabelsOverrideBuiltInDefaults() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Voice", "com.facebook.aura:id/generic_voice", "ImageButton", true, true),
            NodeSnapshot(1, "", "Orb Live Chat", "com.facebook.aura:id/orb_btn", "ImageButton", true, true)
        )

        val match = MuseNodeMatcher.findStartVoiceTarget(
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

        assertNull(MuseNodeMatcher.findStartVoiceTarget(nodes))
        assertNull(MuseNodeMatcher.findHangupTarget(nodes))
    }

    @Test
    fun formatsReadableNodeDump() {
        val nodes = listOf(
            NodeSnapshot(0, "", "Voice Mode", "com.facebook.aura:id/btn_voice", "ImageButton", true, true),
            NodeSnapshot(1, "", "", "", "LinearLayout", false, true)
        )
        val dump = MuseNodeMatcher.formatNodeDump(nodes)
        assertTrue(dump.contains("[CLICK]"))
        assertTrue(dump.contains("Voice Mode"))
        assertTrue(dump.contains("btn_voice"))
    }
}
