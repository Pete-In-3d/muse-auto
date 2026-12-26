package com.petein3d.museauto

import com.petein3d.museauto.core.AiAgent
import com.petein3d.museauto.core.MuseConfig
import com.petein3d.museauto.core.MuseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MuseStateTest {

    @Before
    fun setup() {
        MuseState.resetForTest()
    }

    @Test
    fun logBufferCapsAtSixtyEntries() {
        repeat(75) { i ->
            MuseState.log("Event #$i")
        }
        val logs = MuseState.snapshot.value.eventLog
        assertEquals(60, logs.size)
        assertTrue(logs.first().endsWith("Event #15"))
        assertTrue(logs.last().endsWith("Event #74"))
    }

    @Test
    fun parseCsvTrimsAndLowercasesLabels() {
        val parsed = MuseConfig.parseCsv(" Orb Voice ,  , Talk Now,CALL ")
        assertEquals(listOf("orb voice", "talk now", "call"), parsed)
    }

    @Test
    fun agentCyclingAndPackageLookupWork() {
        assertEquals(AiAgent.ANTIGRAVITY, AiAgent.MUSE.next())
        assertEquals(AiAgent.CLAUDE, AiAgent.ANTIGRAVITY.next())
        assertEquals(AiAgent.GEMINI, AiAgent.CLAUDE.next())
        assertEquals(AiAgent.MUSE, AiAgent.GEMINI.next())
        assertEquals(AiAgent.GEMINI, AiAgent.MUSE.previous())

        assertEquals(AiAgent.CLAUDE, AiAgent.fromPackage("com.anthropic.claude"))
        assertEquals(AiAgent.ANTIGRAVITY, AiAgent.fromPackage("com.google.android.apps.antigravity"))
        assertNull(AiAgent.fromPackage("com.example.banking"))
    }
}
