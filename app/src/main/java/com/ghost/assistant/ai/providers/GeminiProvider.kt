package com.ghost.assistant.ai.providers

import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiApiClient
import com.ghost.assistant.ai.GeminiResult

/**
 * Adapter wrapping the Phase 1 GeminiApiClient so existing Gemini structured
 * schema + vision functionality remains completely intact.
 */
class GeminiProvider(
    private val geminiApiClient: GeminiApiClient = GeminiApiClient()
) : AiProvider {

    override val type: ProviderType = ProviderType.GEMINI

    override suspend fun decideNextAction(
        config: ProviderConfig,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> {
        return geminiApiClient.decideNextAction(
            apiKey = apiKey,
            modelId = config.activeModelId,
            userPrompt = userPrompt,
            screenshotBase64 = screenshotBase64,
            screenshotMimeType = screenshotMimeType
        )
    }

    override suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<String> {
        return geminiApiClient.testConnection(
            apiKey = apiKey,
            modelId = config.activeModelId
        )
    }

    override suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<List<String>> {
        return geminiApiClient.listAvailableModels(apiKey)
    }
}
