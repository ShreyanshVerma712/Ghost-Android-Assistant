package com.ghost.assistant

import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.ai.GeminiResult
import com.ghost.assistant.ai.providers.ProviderHttpSupport
import com.ghost.assistant.ai.providers.ProviderType
import com.ghost.assistant.overlay.MascotMenuAction
import com.ghost.assistant.overlay.MascotMenuManager
import com.ghost.assistant.ui.overlay.DynamicUIManager
import com.ghost.assistant.ui.overlay.OverlayUiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2ProvidersAndMenuTest {

    @Test
    fun providerErrorClassificationCoversKeyCreditsRateLimitAndModel() {
        val err401 = ProviderHttpSupport.classifyHttpError("OpenAI", 401, "{}")
        val err402 = ProviderHttpSupport.classifyHttpError("OpenRouter", 402, "{}")
        val err404 = ProviderHttpSupport.classifyHttpError("Anthropic Claude", 404, "{}")
        val err429 = ProviderHttpSupport.classifyHttpError("OpenAI", 429, "{}")

        assertTrue(err401.message.contains("API key", ignoreCase = true))
        assertTrue(err402.message.contains("credit", ignoreCase = true))
        assertTrue(err404.message.contains("not found", ignoreCase = true))
        assertTrue(err429.isRetryable)
        assertFalse(err401.isRetryable)
    }

    @Test
    fun providerUrlValidationAndDecisionParsing() {
        assertTrue(ProviderHttpSupport.validateUrl("https://openrouter.ai/api/v1"))
        assertFalse(ProviderHttpSupport.validateUrl("ftp://invalid"))
        assertEquals("https://openrouter.ai/api/v1", ProviderType.OPENROUTER.defaultBaseUrl)

        val json = """
            Here is the action:
            {"thought":"Scroll down to see more.","action":{"type":"SCROLL","direction":"DOWN","description":"Scrolling down","riskLevel":"LOW"}}
        """.trimIndent()
        val parsed = ProviderHttpSupport.parseAgentDecision(json, "OpenAI")
        assertTrue(parsed is GeminiResult.Success)
        assertEquals(AgentActionType.SCROLL, (parsed as GeminiResult.Success).data.action.type)
    }

    @Test
    fun mascotMenuHasAllSevenItemsAndSmartPlacement() {
        val menu = MascotMenuManager()
        val items = menu.getMenuItems(agentPaused = false)
        assertEquals(7, items.size)
        assertEquals("Pause Agent", menu.labelFor(MascotMenuAction.PAUSE_AGENT, agentPaused = false))
        assertEquals("Resume Agent", menu.labelFor(MascotMenuAction.PAUSE_AGENT, agentPaused = true))

        val rightSide = menu.computeMenuPlacement(
            droneX = 1150, droneY = 300, droneSizePx = 100,
            menuWidthPx = 240, menuHeightPx = 320,
            screenWidthPx = 1280, screenHeightPx = 800,
            topInsetPx = 40, bottomInsetPx = 60, gapPx = 12
        )
        assertTrue(rightSide.opensOnLeft)
        assertTrue(rightSide.xPx >= 12)

        val leftSide = menu.computeMenuPlacement(
            droneX = 24, droneY = 300, droneSizePx = 100,
            menuWidthPx = 240, menuHeightPx = 320,
            screenWidthPx = 1280, screenHeightPx = 800,
            topInsetPx = 40, bottomInsetPx = 60, gapPx = 12
        )
        assertFalse(leftSide.opensOnLeft)
        assertTrue(leftSide.xPx > 124)
    }

    @Test
    fun dynamicUiManagerSwitchesModesCleanly() {
        val ui = DynamicUIManager()
        assertEquals(OverlayUiMode.HIDDEN, ui.mode.value)
        ui.toggleCompactAssistant()
        assertEquals(OverlayUiMode.COMPACT_ASSISTANT, ui.mode.value)
        ui.toggleMenu()
        assertEquals(OverlayUiMode.RADIAL_MENU, ui.mode.value)
        ui.showMode(OverlayUiMode.AI_PROVIDERS_DIALOG)
        assertEquals(OverlayUiMode.AI_PROVIDERS_DIALOG, ui.mode.value)
        ui.closeAll()
        assertEquals(OverlayUiMode.HIDDEN, ui.mode.value)
    }
}
