package com.ghost.assistant.ai.providers

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderType(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val fallbackModels: List<String>,
    val supportsVision: Boolean = true
) {
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash",
        fallbackModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-flash",
        fallbackModels = listOf(
            "google/gemini-2.5-flash",
            "openai/gpt-4o-mini",
            "anthropic/claude-3.5-sonnet",
            "meta-llama/llama-3.2-11b-vision-instruct"
        )
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        fallbackModels = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1")
    ),
    ANTHROPIC(
        id = "anthropic",
        displayName = "Anthropic Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-3-5-sonnet-latest",
        fallbackModels = listOf(
            "claude-3-5-sonnet-latest",
            "claude-3-5-haiku-latest",
            "claude-3-7-sonnet-latest"
        )
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom API",
        defaultBaseUrl = "",
        defaultModel = "",
        fallbackModels = emptyList()
    )
}

@Serializable
enum class CustomApiFormat(val label: String) {
    OPENAI_COMPATIBLE("OpenAI Compatible (/chat/completions)"),
    ANTHROPIC_MESSAGES("Anthropic Messages (/messages)"),
    GEMINI_GENERATE_CONTENT("Gemini generateContent")
}

@Serializable
enum class ConnectionState {
    UNKNOWN,
    TESTING,
    CONNECTED,
    ERROR
}

@Serializable
data class ProviderConfig(
    val providerId: String,
    val type: ProviderType,
    val displayName: String = type.displayName,
    val baseUrl: String = type.defaultBaseUrl,
    val selectedModel: String = type.defaultModel,
    val customModelId: String = "",
    val apiFormat: CustomApiFormat = CustomApiFormat.OPENAI_COMPATIBLE,
    val cachedModels: List<String> = type.fallbackModels,
    val connectionState: ConnectionState = ConnectionState.UNKNOWN,
    val lastStatusMessage: String = "Not tested yet",
    val lastCheckedAtMs: Long = 0L
) {
    val activeModelId: String
        get() = customModelId.trim().ifEmpty { selectedModel.trim().ifEmpty { type.defaultModel } }

    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')
}
