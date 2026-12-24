package com.ghost.assistant

import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.ai.GeminiApiClient
import com.ghost.assistant.ai.GeminiResult
import com.ghost.assistant.mascot.MascotPhysics
import com.ghost.assistant.mascot.MascotState
import com.ghost.assistant.memory.StepOutcome
import com.ghost.assistant.memory.TaskMemory
import com.ghost.assistant.memory.TaskStepRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskMemoryAndParsingTest {

    @Test
    fun detectsStagnantLoopInMemory() {
        val memory = TaskMemory("t1", "Open search")
        repeat(4) { idx ->
            memory.recordStep(
                TaskStepRecord(
                    stepNumber = idx + 1,
                    timestampMs = idx * 1000L,
                    actionType = "CLICK_ELEMENT",
                    description = "Tap icon",
                    actionSignature = "CLICK_ELEMENT:id=e3",
                    outcome = StepOutcome.SUCCESS,
                    detail = "Clicked",
                    screenHash = "abc123",
                    activePackage = "com.example"
                )
            )
        }
        assertTrue(memory.isLikelyStuck())
        assertTrue(memory.buildPromptSummary().contains("WARNING"))
    }

    @Test
    fun parsesStructuredGeminiJsonWithCodeFences() {
        val client = GeminiApiClient()
        val raw = """
            ```json
            {
              "thought": "Need to launch YouTube first.",
              "goalSummary": "Open YouTube and search AI videos",
              "remainingPlan": ["Open YouTube", "Tap search"],
              "action": {
                "type": "OPEN_APP",
                "appQuery": "YouTube",
                "description": "Opening YouTube",
                "riskLevel": "LOW"
              }
            }
            ```
        """.trimIndent()
        val parsed = client.parseAgentDecision(raw)
        assertTrue(parsed is GeminiResult.Success)
        val decision = (parsed as GeminiResult.Success).data
        assertEquals(AgentActionType.OPEN_APP, decision.action.type)
        assertEquals("YouTube", decision.action.appQuery)
    }

    @Test
    fun mascotPhysicsClampsInsideKeyboardSafeArea() {
        val physics = MascotPhysics()
        physics.updateBounds(
            width = 1280,
            height = 800,
            droneSizePx = 120,
            topInset = 40,
            bottomInset = 60,
            avoidKeyboard = true
        )
        physics.setUserPosition(2000f, 900f)
        assertTrue(physics.x <= 1280f - 120f)
        assertTrue(physics.y <= (800f * 0.45f) - 120f + 1f)
        physics.step(0.05f, roamingEnabled = true, speedMultiplier = 1f, state = MascotState.IDLE)
    }
}
