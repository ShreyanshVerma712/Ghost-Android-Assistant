package com.ghost.assistant.ai

import kotlinx.serialization.Serializable

@Serializable
enum class AgentActionType {
    OPEN_APP,
    CLICK_ELEMENT,
    TAP,
    LONG_PRESS,
    SCROLL,
    SWIPE,
    TYPE_TEXT,
    SELECT_FIELD,
    PRESS_BACK,
    PRESS_HOME,
    SWITCH_APP,
    WAIT,
    READ_SCREEN,
    CAPTURE_SCREENSHOT,
    ASK_USER,
    DONE,
    FAIL
}

@Serializable
enum class ActionRiskLevel {
    LOW,
    SENSITIVE
}

@Serializable
data class AgentAction(
    val type: AgentActionType,
    val elementId: String? = null,
    val appQuery: String? = null,
    val text: String? = null,
    val submit: Boolean = false,
    val x: Int? = null,
    val y: Int? = null,
    val endX: Int? = null,
    val endY: Int? = null,
    val direction: String? = null,
    val durationMs: Long? = null,
    val description: String = "",
    val riskLevel: ActionRiskLevel = ActionRiskLevel.LOW,
    val sensitiveReason: String? = null
) {
    fun signature(): String = buildString {
        append(type.name)
        if (!elementId.isNullOrBlank()) append(":id=$elementId")
        if (!appQuery.isNullOrBlank()) append(":app=${appQuery.lowercase()}")
        if (!text.isNullOrBlank()) append(":txt=${text.take(24).lowercase()}")
        if (x != null && y != null) append(":pt=${x / 20},${y / 20}")
        if (!direction.isNullOrBlank()) append(":dir=${direction.uppercase()}")
    }
}

@Serializable
data class AgentDecision(
    val thought: String = "",
    val goalSummary: String = "",
    val remainingPlan: List<String> = emptyList(),
    val verificationOfLastStep: String = "",
    val action: AgentAction,
    val spokenReply: String? = null
)

sealed class GeminiResult<out T> {
    data class Success<T>(val data: T) : GeminiResult<T>()
    data class Error(
        val message: String,
        val httpCode: Int? = null,
        val isRetryable: Boolean = false
    ) : GeminiResult<Nothing>()
}
