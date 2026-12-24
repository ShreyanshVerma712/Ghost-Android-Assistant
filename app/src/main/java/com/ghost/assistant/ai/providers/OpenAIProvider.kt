package com.ghost.assistant.ai.providers

import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiResult

class OpenAIProvider : AiProvider {

    override val type: ProviderType = ProviderType.OPENAI

    override suspend fun decideNextAction(
        config: ProviderConfig,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> {
        return OpenAiChatWireClient.decideNextAction(
            providerLabel = "OpenAI",
            baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
            modelId = config.activeModelId,
            apiKey = apiKey,
            userPrompt = userPrompt,
            screenshotBase64 = screenshotBase64,
            screenshotMimeType = screenshotMimeType,
            includeResponseFormat = true
        )
    }

    override suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<String> {
        return OpenAiChatWireClient.testConnection(
            providerLabel = "OpenAI",
            baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
            modelId = config.activeModelId,
            apiKey = apiKey
        )
    }

    override suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<List<String>> {
        return OpenAiChatWireClient.listModels(
            providerLabel = "OpenAI",
            baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
            apiKey = apiKey,
            filterPredicate = { id ->
                val lower = id.lowercase()
                (lower.startsWith("gpt-") || lower.startsWith("o1") || lower.startsWith("o3") || lower.startsWith("o4")) &&
                    !lower.contains("audio") && !lower.contains("realtime") && !lower.contains("tts") &&
                    !lower.contains("transcribe") && !lower.contains("whisper") && !lower.contains("embedding")
            }
        )
    }
}
