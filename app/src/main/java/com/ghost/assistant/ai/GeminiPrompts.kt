package com.ghost.assistant.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object GeminiPrompts {

    const val SYSTEM_INSTRUCTION = """
You are GHOST, an ultra-fast Android tablet automation agent.
Inspect the screen and output EXACTLY ONE minimal JSON action immediately — NO reasoning text, NO extra fields.

Rules:
- Use OPEN_APP (appQuery) to launch installed apps directly.
- Use CLICK_ELEMENT (elementId like "e12") whenever listed; use TAP/LONG_PRESS/SWIPE (0..1000 normalized) only if missing.
- Use TYPE_TEXT (elementId, text, submit=true for searches).
- Adapt if last step didn't change the screen (scroll, back, CAPTURE_SCREENSHOT). Never repeat a failing action twice.
- Safety: NEVER bypass lock screens, PINs, passwords, CAPTCHAs, or biometrics (return ASK_USER/FAIL). Set riskLevel="SENSITIVE" with sensitiveReason for sending messages, purchases, deletes, uninstalls, calls, or publishing.
- Return DONE with short spokenReply once the goal is visibly complete.
"""

    fun buildUserPrompt(
        memorySummary: String,
        screenDescription: String,
        installedAppsSummary: String,
        stepNumber: Int,
        maxSteps: Int
    ): String = buildString {
        appendLine("STEP $stepNumber/$maxSteps")
        appendLine(memorySummary)
        appendLine("---")
        appendLine(screenDescription)
        if (installedAppsSummary.isNotBlank()) {
            appendLine("---")
            appendLine("APPS:\n$installedAppsSummary")
        }
        appendLine("Return next JSON action only.")
    }

    fun buildDecisionSchema(): JsonObject = buildJsonObject {
        put("type", "OBJECT")
        put("properties", buildJsonObject {
            put("spokenReply", buildJsonObject {
                put("type", "STRING")
                put("description", "Short reply only for DONE/ASK_USER/FAIL.")
            })
            put("action", buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    put("type", buildJsonObject {
                        put("type", "STRING")
                        put("enum", buildJsonArray {
                            AgentActionType.entries.forEach { add(JsonPrimitive(it.name)) }
                        })
                    })
                    put("elementId", buildJsonObject { put("type", "STRING") })
                    put("appQuery", buildJsonObject { put("type", "STRING") })
                    put("text", buildJsonObject { put("type", "STRING") })
                    put("submit", buildJsonObject { put("type", "BOOLEAN") })
                    put("x", buildJsonObject { put("type", "INTEGER") })
                    put("y", buildJsonObject { put("type", "INTEGER") })
                    put("endX", buildJsonObject { put("type", "INTEGER") })
                    put("endY", buildJsonObject { put("type", "INTEGER") })
                    put("direction", buildJsonObject {
                        put("type", "STRING")
                        put("enum", JsonArray(listOf("UP", "DOWN", "LEFT", "RIGHT").map(::JsonPrimitive)))
                    })
                    put("durationMs", buildJsonObject { put("type", "INTEGER") })
                    put("description", buildJsonObject { put("type", "STRING") })
                    put("riskLevel", buildJsonObject {
                        put("type", "STRING")
                        put("enum", JsonArray(ActionRiskLevel.entries.map { JsonPrimitive(it.name) }))
                    })
                    put("sensitiveReason", buildJsonObject { put("type", "STRING") })
                })
                put("required", JsonArray(listOf("type", "description", "riskLevel").map(::JsonPrimitive)))
            })
        })
        put("required", JsonArray(listOf("action").map(::JsonPrimitive)))
    }
}
