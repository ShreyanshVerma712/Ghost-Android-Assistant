package com.ghost.assistant

import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.planner.FastCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FastCommandRouterTest {

    @Test
    fun parsesInstantSingleStepCommands() {
        val openYt = FastCommandRouter.tryParse("Open YouTube.")
        assertEquals(AgentActionType.OPEN_APP, openYt?.type)
        assertEquals("youtube", openYt?.appQuery)

        val politeOpen = FastCommandRouter.tryParse("please launch the Chrome app")
        assertEquals(AgentActionType.OPEN_APP, politeOpen?.type)
        assertEquals("chrome", politeOpen?.appQuery)

        assertEquals(AgentActionType.PRESS_BACK, FastCommandRouter.tryParse("go back")?.type)
        assertEquals(AgentActionType.PRESS_HOME, FastCommandRouter.tryParse("Home screen")?.type)
        assertEquals(AgentActionType.SWITCH_APP, FastCommandRouter.tryParse("recent apps")?.type)
        assertEquals("DOWN", FastCommandRouter.tryParse("scroll down")?.direction)
        assertEquals("UP", FastCommandRouter.tryParse("swipe up")?.direction)
    }

    @Test
    fun skipsMultiStepOrComplexCommands() {
        assertNull(FastCommandRouter.tryParse("Open YouTube and search for AI tutorials"))
        assertNull(FastCommandRouter.tryParse("Go to settings, enable dark mode"))
        assertNull(FastCommandRouter.tryParse("Find my downloads"))
        assertNull(FastCommandRouter.tryParse("Open WhatsApp and message Alex"))
    }
}
