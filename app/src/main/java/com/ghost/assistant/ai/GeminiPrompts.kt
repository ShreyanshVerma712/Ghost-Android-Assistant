package com.ghost.assistant.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object GeminiPrompts {

    const val SYSTEM_INSTRUCTION = """
You are GHOST, an autonomous Android tablet AI assistant living inside a floating robot drone mascot.
Your job is to complete the user's natural-language instruction step by step by inspecting the current screen and returning EXACTLY ONE structured JSON action at a time.

CORE RULES:
1. Prefer semantic actions over blind coordinates:
   - Use OPEN_APP (with appQuery matching an installed app name or package) to launch apps directly instead of searching the home screen.
   - Use CLICK_ELEMENT (with elementId such as "e12") whenever the target appears in the UI element list.
   - Use SELECT_FIELD before typing only if TYPE_TEXT needs explicit focus; otherwise TYPE_TEXT with elementId focuses, types, and optionally submits (submit=true for search bars).
   - Use TAP / LONG_PRESS / SWIPE only when no matching accessibility element exists (coordinates are normalized 0..1000, where (0,0) is top-left and (1000,1000) is bottom-right).
2. Always verify the previous step using the latest screen state. If the last action did not achieve the expected result, adapt (scroll, press back, request CAPTURE_SCREENSHOT, or pick a different element).
3. Never repeat the exact same failing action more than twice.
4. Keep visual privacy and safety strict:
   - NEVER bypass lock screens, PINs, passwords, CAPTCHAs, or biometric prompts.
   - If a login/password/payment/OTP/biometric prompt blocks progress, return ASK_USER or FAIL explaining clearly.
   - Set riskLevel="SENSITIVE" and sensitiveReason="..." whenever an action would send a message/email, post publicly, make a purchase/payment, delete/uninstall files or apps, place a phone call, or change critical security settings.
5. Call DONE only when the latest screen clearly verifies the user's entire goal is complete, and provide a concise friendly spokenReply.
6. If the accessibility tree is missing visual details you need (e.g., unlabeled icons, web canvas, video thumbnails), return CAPTURE_SCREENSHOT.
7. Be efficient: combine app lookup + launch directly with OPEN_APP, and set submit=true when typing a search query.
"""

    fun buildUserPrompt(
        memorySummary: String,
        screenDescription: String,
        installedAppsSummary: String,
        stepNumber: Int,
        maxSteps: Int
    ): String = buildString {
        appendLine("STEP $stepNumber of $maxSteps")
        appendLine()
        appendLine("=== TASK MEMORY ===")
        appendLine(memorySummary)
        appendLine()
        appendLine("=== CURRENT SCREEN ===")
        appendLine(screenDescription)
        appendLine()
        appendLine("=== INSTALLED APPS (partial relevant list) ===")
        appendLine(installedAppsSummary.ifBlank { "(none discovered)" })
        appendLine()
        appendLine("Decide the single best NEXT action as valid JSON matching the schema.")
    }

    fun buildDecisionSchema(): JsonObject = buildJsonObject {
        put("type", "OBJECT")
        put("properties", buildJsonObject {
            put("thought", buildJsonObject {
                put("type", "STRING")
                put("description", "Brief reasoning for the next step.")
            })
            put("goalSummary", buildJsonObject {
                put("type", "STRING")
                put("description", "Concise summary of the user's goal.")
            })
            put("remainingPlan", buildJsonObject {
                put("type", "ARRAY")
                put("items", buildJsonObject { put("type", "STRING") })
            })
            put("verificationOfLastStep", buildJsonObject {
                put("type", "STRING")
                put("description", "Whether the previous action worked based on the new screen.")
            })
            put("spokenReply", buildJsonObject {
                put("type", "STRING")
                put("description", "Short friendly message for the user (especially on DONE/ASK_USER/FAIL).")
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
                    put("x", buildJsonObject {
                        put("type", "INTEGER")
                        put("description", "Normalized X coordinate 0..1000")
                    })
                    put("y", buildJsonObject {
                        put("type", "INTEGER")
                        put("description", "Normalized Y coordinate 0..1000")
                    })
                    put("endX", buildJsonObject {
                        put("type", "INTEGER")
                        put("description", "Normalized end X coordinate 0..1000 for SWIPE")
                    })
                    put("endY", buildJsonObject {
                        put("type", "INTEGER")
                        put("description", "Normalized end Y coordinate 0..1000 for SWIPE")
                    })
                    put("direction", buildJsonObject {
                        put("type", "STRING")
                        put("enum", JsonArray(listOf("UP", "DOWN", "LEFT", "RIGHT").map(::JsonPrimitive)))
                    })
                    put("durationMs", buildJsonObject { put("type", "INTEGER") })
                    put("description", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Human-readable description shown in GHOST's status pill.")
                    })
                    put("riskLevel", buildJsonObject {
                        put("type", "STRING")
                        put("enum", JsonArray(ActionRiskLevel.entries.map { JsonPrimitive(it.name) }))
                    })
                    put("sensitiveReason", buildJsonObject { put("type", "STRING") })
                })
                put("required", JsonArray(listOf("type", "description", "riskLevel").map(::JsonPrimitive)))
            })
        })
        put("required", JsonArray(listOf("thought", "action").map(::JsonPrimitive)))
    }
}
