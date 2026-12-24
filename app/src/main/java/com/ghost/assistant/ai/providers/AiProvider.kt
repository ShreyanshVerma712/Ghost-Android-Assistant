package com.ghost.assistant.ai.providers

import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiResult

/**
 * Common adapter interface implemented by all GHOST AI provider clients.
 * Keeps TaskPlanner and Android automation completely decoupled from any vendor API.
 */
interface AiProvider {
    val type: ProviderType

    suspend fun decideNextAction(
        config: ProviderConfig,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String? = null,
        screenshotMimeType: String = "image/jpeg"
    ): GeminiResult<AgentDecision>

    suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<String>

    suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<List<String>>
}
