package com.ghost.assistant.ai.providers

import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiPrompts
import com.ghost.assistant.ai.GeminiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Flexible adapter supporting user-defined endpoints using OpenAI-compatible,
 * Anthropic Messages, or Gemini generateContent wire formats.
 */
class CustomProvider(
    private val anthropicProvider: AnthropicProvider = AnthropicProvider()
) : AiProvider {

    override val type: ProviderType = ProviderType.CUSTOM
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun decideNextAction(
        config: ProviderConfig,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> {
        val label = config.displayName.ifBlank { "Custom API" }
        val baseUrl = config.normalizedBaseUrl
        val modelId = config.activeModelId

        if (!ProviderHttpSupport.validateUrl(baseUrl)) {
            return GeminiResult.Error("Enter a valid endpoint URL starting with https:// or http://")
        }
        if (modelId.isBlank()) {
            return GeminiResult.Error("Enter a model identifier for $label.")
        }

        return when (config.apiFormat) {
            CustomApiFormat.OPENAI_COMPATIBLE -> OpenAiChatWireClient.decideNextAction(
                providerLabel = label,
                baseUrl = baseUrl,
                modelId = modelId,
                apiKey = apiKey,
                userPrompt = userPrompt,
                screenshotBase64 = screenshotBase64,
                screenshotMimeType = screenshotMimeType,
                includeResponseFormat = false
            )

            CustomApiFormat.ANTHROPIC_MESSAGES -> anthropicProvider.decideWithEndpoint(
                providerLabel = label,
                baseUrl = baseUrl,
                modelId = modelId,
                apiKey = apiKey,
                userPrompt = userPrompt,
                screenshotBase64 = screenshotBase64,
                screenshotMimeType = screenshotMimeType
            )

            CustomApiFormat.GEMINI_GENERATE_CONTENT -> decideGeminiCompatible(
                label, baseUrl, modelId, apiKey, userPrompt, screenshotBase64, screenshotMimeType
            )
        }
    }

    override suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<String> {
        val label = config.displayName.ifBlank { "Custom API" }
        val baseUrl = config.normalizedBaseUrl
        val modelId = config.activeModelId
        if (!ProviderHttpSupport.validateUrl(baseUrl)) {
            return GeminiResult.Error("Enter a valid endpoint URL starting with https:// or http://")
        }
        if (modelId.isBlank()) {
            return GeminiResult.Error("Enter a model identifier for $label.")
        }

        return when (config.apiFormat) {
            CustomApiFormat.OPENAI_COMPATIBLE -> OpenAiChatWireClient.testConnection(
                providerLabel = label,
                baseUrl = baseUrl,
                modelId = modelId,
                apiKey = apiKey
            )

            CustomApiFormat.ANTHROPIC_MESSAGES -> anthropicProvider.testWithEndpoint(
                providerLabel = label,
                baseUrl = baseUrl,
                modelId = modelId,
                apiKey = apiKey
            )

            CustomApiFormat.GEMINI_GENERATE_CONTENT -> testGeminiCompatible(
                label, baseUrl, modelId, apiKey
            )
        }
    }

    override suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<List<String>> {
        val label = config.displayName.ifBlank { "Custom API" }
        return when (config.apiFormat) {
            CustomApiFormat.OPENAI_COMPATIBLE -> OpenAiChatWireClient.listModels(
                providerLabel = label,
                baseUrl = config.normalizedBaseUrl,
                apiKey = apiKey
            )

            CustomApiFormat.ANTHROPIC_MESSAGES -> anthropicProvider.listWithEndpoint(
                providerLabel = label,
                baseUrl = config.normalizedBaseUrl,
                apiKey = apiKey
            )

            CustomApiFormat.GEMINI_GENERATE_CONTENT -> GeminiResult.Error(
                "Enter your custom Gemini-compatible model ID manually."
            )
        }
    }

    private suspend fun decideGeminiCompatible(
        label: String,
        baseUrl: String,
        modelId: String,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> = withContext(Dispatchers.IO) {
        val endpoint = if (baseUrl.contains(":generateContent")) baseUrl
        else "$baseUrl/models/$modelId:generateContent"
        val payload = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", GeminiPrompts.SYSTEM_INSTRUCTION) })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", userPrompt) })
                        if (!screenshotBase64.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", screenshotMimeType)
                                    put("data", screenshotBase64)
                                })
                            })
                        }
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.2)
                put("maxOutputTokens", 1024)
                put("responseMimeType", "application/json")
                put("responseSchema", GeminiPrompts.buildDecisionSchema())
            })
        }
        val req = Request.Builder()
            .url(endpoint)
            .addHeader("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        try {
            val (code, body) = ProviderHttpSupport.executeCall(req)
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(label, code, body)
            }
            val text = ProviderHttpSupport.json.parseToJsonElement(body).jsonObject["candidates"]
                ?.jsonArray?.firstOrNull()?.jsonObject?.get("content")
                ?.jsonObject?.get("parts")?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
                ?: return@withContext GeminiResult.Error("$label returned an empty response.")
            ProviderHttpSupport.parseAgentDecision(text, label)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("$label request failed: ${e.message}")
        }
    }

    private suspend fun testGeminiCompatible(
        label: String,
        baseUrl: String,
        modelId: String,
        apiKey: String
    ): GeminiResult<String> = withContext(Dispatchers.IO) {
        val endpoint = if (baseUrl.contains(":generateContent")) baseUrl
        else "$baseUrl/models/$modelId:generateContent"
        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", "Reply OK.") })
                    })
                })
            })
            put("generationConfig", buildJsonObject { put("maxOutputTokens", 16) })
        }
        val req = Request.Builder()
            .url(endpoint)
            .addHeader("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        try {
            val (code, body) = ProviderHttpSupport.executeCall(req)
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(label, code, body)
            }
            GeminiResult.Success("Connected to $modelId")
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("Connection test failed: ${e.message}")
        }
    }
}
