package com.ghost.assistant

import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.planner.FastCommand
import com.ghost.assistant.planner.FastCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun parsesInstantSearchUrlClickAndTypeCommands() {
        val ytSearch = FastCommandRouter.tryParseCommand("Open YouTube and search for AI tutorials")
        assertTrue(ytSearch is FastCommand.OpenUrl)
        assertTrue((ytSearch as FastCommand.OpenUrl).url.contains("youtube.com/results"))

        val chromeVisit = FastCommandRouter.tryParseCommand("Open Chrome and visit Google")
        assertTrue(chromeVisit is FastCommand.OpenUrl)
        assertEquals("https://www.google.com", (chromeVisit as FastCommand.OpenUrl).url)

        val click = FastCommandRouter.tryParseCommand("click the search icon")
        assertTrue(click is FastCommand.ClickByLabel)
        assertEquals("search", (click as FastCommand.ClickByLabel).label)

        val type = FastCommandRouter.tryParseCommand("type hello world")
        assertTrue(type is FastCommand.TypeText)
        assertEquals("hello world", (type as FastCommand.TypeText).text)
    }

    @Test
    fun skipsComplexCommandsForAiPlanner() {
        assertNull(FastCommandRouter.tryParseCommand("Go to settings, enable dark mode"))
        assertNull(FastCommandRouter.tryParseCommand("Find my downloads"))
        assertNull(FastCommandRouter.tryParseCommand("Open WhatsApp and message Alex"))
    }
}
