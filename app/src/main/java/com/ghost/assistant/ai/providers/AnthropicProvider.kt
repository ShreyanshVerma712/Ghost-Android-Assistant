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
 * Anthropic Claude Messages API adapter (/v1/messages) with image content blocks,
 * x-api-key header, anthropic-version header, and model listing.
 */
class AnthropicProvider : AiProvider {

    override val type: ProviderType = ProviderType.ANTHROPIC
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun decideNextAction(
        config: ProviderConfig,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> = decideWithEndpoint(
        providerLabel = "Anthropic Claude",
        baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
        modelId = config.activeModelId,
        apiKey = apiKey,
        userPrompt = userPrompt,
        screenshotBase64 = screenshotBase64,
        screenshotMimeType = screenshotMimeType
    )

    override suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<String> = testWithEndpoint(
        providerLabel = "Anthropic Claude",
        baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
        modelId = config.activeModelId,
        apiKey = apiKey
    )

    override suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): GeminiResult<List<String>> = listWithEndpoint(
        providerLabel = "Anthropic Claude",
        baseUrl = config.normalizedBaseUrl.ifBlank { type.defaultBaseUrl },
        apiKey = apiKey
    )

    internal suspend fun decideWithEndpoint(
        providerLabel: String,
        baseUrl: String,
        modelId: String,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String
    ): GeminiResult<AgentDecision> = withContext(Dispatchers.IO) {
        val cleanedUrl = baseUrl.trim().trimEnd('/')
        if (!ProviderHttpSupport.validateUrl(cleanedUrl)) {
            return@withContext GeminiResult.Error("Invalid $providerLabel base URL. Use https://...")
        }
        if (apiKey.isBlank()) {
            return@withContext GeminiResult.Error("$providerLabel API key is empty.")
        }
        if (modelId.isBlank()) {
            return@withContext GeminiResult.Error("Select or enter a model ID for $providerLabel.")
        }

        val endpoint = if (cleanedUrl.endsWith("/messages")) cleanedUrl else "$cleanedUrl/messages"
        val payload = buildJsonObject {
            put("model", modelId)
            put("max_tokens", 1024)
            put("temperature", 0.2)
            put("system", GeminiPrompts.SYSTEM_INSTRUCTION + ProviderHttpSupport.JSON_SCHEMA_SUFFIX)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        if (!screenshotBase64.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("type", "image")
                                put("source", buildJsonObject {
                                    put("type", "base64")
                                    put("media_type", screenshotMimeType)
                                    put("data", screenshotBase64)
                                })
                            })
                        }
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", userPrompt)
                        })
                    })
                })
            })
        }

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-api-key", apiKey.trim())
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .addHeader("content-type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            val (code, body) = ProviderHttpSupport.executeCall(request)
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(providerLabel, code, body)
            }
            val text = extractTextContent(body)
                ?: return@withContext GeminiResult.Error("$providerLabel returned an empty message.")
            ProviderHttpSupport.parseAgentDecision(text, providerLabel)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error contacting $providerLabel: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("$providerLabel request failed: ${e.message}")
        }
    }

    internal suspend fun testWithEndpoint(
        providerLabel: String,
        baseUrl: String,
        modelId: String,
        apiKey: String
    ): GeminiResult<String> = withContext(Dispatchers.IO) {
        val cleanedUrl = baseUrl.trim().trimEnd('/')
        if (!ProviderHttpSupport.validateUrl(cleanedUrl)) {
            return@withContext GeminiResult.Error("Invalid base URL. Must start with https:// or http://")
        }
        if (apiKey.isBlank()) {
            return@withContext GeminiResult.Error("API key is empty.")
        }
        if (modelId.isBlank()) {
            return@withContext GeminiResult.Error("Please select or enter a Claude model ID first.")
        }

        val endpoint = if (cleanedUrl.endsWith("/messages")) cleanedUrl else "$cleanedUrl/messages"
        val payload = buildJsonObject {
            put("model", modelId)
            put("max_tokens", 16)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "Reply with OK.")
                })
            })
        }

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-api-key", apiKey.trim())
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .addHeader("content-type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            val (code, body) = ProviderHttpSupport.executeCall(request)
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(providerLabel, code, body)
            }
            val reply = extractTextContent(body).orEmpty().trim()
            GeminiResult.Success(reply.ifEmpty { "Connected to $modelId" })
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("Connection test failed: ${e.message}")
        }
    }

    internal suspend fun listWithEndpoint(
        providerLabel: String,
        baseUrl: String,
        apiKey: String
    ): GeminiResult<List<String>> = withContext(Dispatchers.IO) {
        val cleanedUrl = baseUrl.trim().trimEnd('/').removeSuffix("/messages")
        if (!ProviderHttpSupport.validateUrl(cleanedUrl)) {
            return@withContext GeminiResult.Error("Invalid base URL.")
        }
        val request = Request.Builder()
            .url("$cleanedUrl/models")
            .addHeader("x-api-key", apiKey.trim())
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .get()
            .build()

        try {
            val (code, body) = ProviderHttpSupport.executeCall(request)
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(providerLabel, code, body)
            }
            val arr = ProviderHttpSupport.json.parseToJsonElement(body).jsonObject["data"]?.jsonArray.orEmpty()
            val models = arr.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (models.isEmpty()) {
                GeminiResult.Error("No Claude models returned.")
            } else {
                GeminiResult.Success(models)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error listing models: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("Failed to parse $providerLabel models: ${e.message}")
        }
    }

    private fun extractTextContent(body: String): String? {
        val root = ProviderHttpSupport.json.parseToJsonElement(body).jsonObject
        val contentArr = root["content"]?.jsonArray ?: return null
        return contentArr.mapNotNull { block ->
            val obj = block.jsonObject
            if (obj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                obj["text"]?.jsonPrimitive?.contentOrNull
            } else {
                null
            }
        }.joinToString("\n").takeIf { it.isNotBlank() }
    }

    companion object {
        private const val ANTHROPIC_VERSION = "2023-06-01"
    }
}
