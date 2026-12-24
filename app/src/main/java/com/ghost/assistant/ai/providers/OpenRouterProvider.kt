package com.ghost.assistant.ai.providers

import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiResult

class OpenRouterProvider : AiProvider {

    override val type: ProviderType = ProviderType.OPENROUTER

    private val openRouterHeaders = mapOf(
        "HTTP-Referer" to "https://ghost.assistant.local",
        "X-Title" to "GHOST Android Tablet Assistant"
    )

    override suspend fun decideNextAction(
        config: ProviderConfig,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> {
        return OpenAiChatWireClient.decideNextAction(
            providerLabel = "OpenRouter",
            baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
            modelId = config.activeModelId,
            apiKey = apiKey,
            userPrompt = userPrompt,
            screenshotBase64 = screenshotBase64,
            screenshotMimeType = screenshotMimeType,
            extraHeaders = openRouterHeaders,
            includeResponseFormat = false
        )
    }

    override suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<String> {
        return OpenAiChatWireClient.testConnection(
            providerLabel = "OpenRouter",
            baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
            modelId = config.activeModelId,
            apiKey = apiKey,
            extraHeaders = openRouterHeaders
        )
    }

    override suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<List<String>> {
        return OpenAiChatWireClient.listModels(
            providerLabel = "OpenRouter",
            baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
            apiKey = apiKey,
            extraHeaders = openRouterHeaders
        )
    }
}
