package com.ghost.assistant

import com.ghost.assistant.ai.ActionRiskLevel
import com.ghost.assistant.ai.AgentAction
import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.executor.SafetyGuard
import com.ghost.assistant.screen.ElementBounds
import com.ghost.assistant.screen.ScreenSnapshot
import com.ghost.assistant.screen.UiElement
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGuardTest {

    private val guard = SafetyGuard()

    private fun sampleElement(
        id: String = "e1",
        text: String = "",
        isPassword: Boolean = false
    ) = UiElement(
        id = id,
        className = "android.widget.Button",
        text = text,
        contentDescription = "",
        viewId = "",
        hintText = "",
        bounds = ElementBounds(10, 10, 200, 80),
        clickable = true,
        longClickable = false,
        editable = isPassword,
        scrollable = false,
        checkable = false,
        checked = false,
        focused = false,
        selected = false,
        enabled = true,
        isPassword = isPassword,
        packageName = "com.example.app",
        depth = 1
    )

    private fun sampleSnapshot(elements: List<UiElement>) = ScreenSnapshot(
        timestampMs = 0L,
        packageName = "com.example.app",
        activityClassName = ".Main",
        screenWidth = 1280,
        screenHeight = 800,
        elements = elements
    )

    @Test
    fun blocksPasswordTyping() {
        val pw = sampleElement(text = "Password", isPassword = true)
        val result = guard.evaluate(
            action = AgentAction(type = AgentActionType.TYPE_TEXT, elementId = "e1", text = "secret"),
            targetElement = pw,
            snapshot = sampleSnapshot(listOf(pw)),
            requireConfirmation = true
        )
        assertTrue(result.blocked)
    }

    @Test
    fun confirmsSensitiveActions() {
        val sendBtn = sampleElement(text = "Send message")
        val result = guard.evaluate(
            action = AgentAction(type = AgentActionType.CLICK_ELEMENT, elementId = "e1", description = "Tap send"),
            targetElement = sendBtn,
            snapshot = sampleSnapshot(listOf(sendBtn)),
            requireConfirmation = true
        )
        assertTrue(result.requiresConfirmation)
        assertFalse(result.blocked)
    }

    @Test
    fun confirmsModelFlaggedSensitiveRisk() {
        val btn = sampleElement(text = "Continue")
        val result = guard.evaluate(
            action = AgentAction(
                type = AgentActionType.CLICK_ELEMENT,
                elementId = "e1",
                description = "Confirm checkout",
                riskLevel = ActionRiskLevel.SENSITIVE,
                sensitiveReason = "Completes a purchase"
            ),
            targetElement = btn,
            snapshot = sampleSnapshot(listOf(btn)),
            requireConfirmation = true
        )
        assertTrue(result.requiresConfirmation)
    }

    @Test
    fun allowsNormalNavigation() {
        val searchBtn = sampleElement(text = "Search")
        val result = guard.evaluate(
            action = AgentAction(type = AgentActionType.CLICK_ELEMENT, elementId = "e1", description = "Open search"),
            targetElement = searchBtn,
            snapshot = sampleSnapshot(listOf(searchBtn)),
            requireConfirmation = true
        )
        assertFalse(result.requiresConfirmation)
        assertFalse(result.blocked)
    }
}
