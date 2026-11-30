package com.openjarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalCommandInterpreterTest {
    @Test fun parsesOpenSettingsWithoutProvider() {
        assertEquals(listOf(Action(Action.OPEN_APP, label = "Settings")), LocalCommandInterpreter.parse("Open Settings"))
    }

    @Test fun parsesGenericAppLaunch() {
        assertEquals(listOf(Action(Action.OPEN_APP, label = "YouTube")), LocalCommandInterpreter.parse("Open YouTube"))
        assertEquals(listOf(Action(Action.OPEN_APP, label = "Chrome")), LocalCommandInterpreter.parse("launch Chrome"))
    }

    @Test fun parsesBackHomeAndRecents() {
        assertEquals(Action.PRESS_BACK, LocalCommandInterpreter.parse("Go back")?.single()?.action)
        assertEquals(Action.PRESS_HOME, LocalCommandInterpreter.parse("Go to home screen")?.single()?.action)
        assertEquals(Action.PRESS_RECENTS, LocalCommandInterpreter.parse("Show recent apps")?.single()?.action)
    }

    @Test fun ignoresUnsupportedOrAmbiguousCommands() {
        assertNull(LocalCommandInterpreter.parse("What is the capital of India?"))
        assertNull(LocalCommandInterpreter.parse("Send a WhatsApp message"))
        assertNull(LocalCommandInterpreter.parse("Open"))
    }

    @Test fun handlesWhitespaceAndTerminalPunctuation() {
        assertEquals(Action.PRESS_BACK, LocalCommandInterpreter.parse("  Go   back! ")?.single()?.action)
    }
}
