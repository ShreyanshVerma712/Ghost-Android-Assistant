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
 * Shared OpenAI Chat Completions wire adapter used by OpenAI, OpenRouter,
 * and OpenAI-compatible Custom endpoints.
 */
internal object OpenAiChatWireClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun decideNextAction(
        providerLabel: String,
        baseUrl: String,
        modelId: String,
        apiKey: String,
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String,
        extraHeaders: Map<String, String> = emptyMap(),
        includeResponseFormat: Boolean = true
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

        val endpoint = if (cleanedUrl.endsWith("/chat/completions")) cleanedUrl else "$cleanedUrl/chat/completions"
        val payload = buildJsonObject {
            put("model", modelId)
            put("temperature", 0.2)
            put("max_tokens", 1024)
            if (includeResponseFormat) {
                put("response_format", buildJsonObject {
                    put("type", "json_object")
                })
            }
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", GeminiPrompts.SYSTEM_INSTRUCTION + ProviderHttpSupport.JSON_SCHEMA_SUFFIX)
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", userPrompt)
                        })
                        if (!screenshotBase64.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject {
                                    put("url", "data:$screenshotMimeType;base64,$screenshotBase64")
                                })
                            })
                        }
                    })
                })
            })
        }

        val builder = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
        extraHeaders.forEach { (k, v) -> builder.addHeader(k, v) }

        try {
            val (code, body) = ProviderHttpSupport.executeCall(builder.build())
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(providerLabel, code, body)
            }
            val content = extractAssistantContent(body)
                ?: return@withContext GeminiResult.Error("$providerLabel returned an empty completion.")
            ProviderHttpSupport.parseAgentDecision(content, providerLabel)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error contacting $providerLabel: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("$providerLabel request failed: ${e.message}")
        }
    }

    suspend fun testConnection(
        providerLabel: String,
        baseUrl: String,
        modelId: String,
        apiKey: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): GeminiResult<String> = withContext(Dispatchers.IO) {
        val cleanedUrl = baseUrl.trim().trimEnd('/')
        if (!ProviderHttpSupport.validateUrl(cleanedUrl)) {
            return@withContext GeminiResult.Error("Invalid base URL. Must start with https:// or http://")
        }
        if (apiKey.isBlank()) {
            return@withContext GeminiResult.Error("API key is empty.")
        }
        if (modelId.isBlank()) {
            return@withContext GeminiResult.Error("Please select or enter a model ID first.")
        }

        val endpoint = if (cleanedUrl.endsWith("/chat/completions")) cleanedUrl else "$cleanedUrl/chat/completions"
        val payload = buildJsonObject {
            put("model", modelId)
            put("temperature", 0.0)
            put("max_tokens", 16)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "Reply with OK.")
                })
            })
        }

        val builder = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
        extraHeaders.forEach { (k, v) -> builder.addHeader(k, v) }

        try {
            val (code, body) = ProviderHttpSupport.executeCall(builder.build())
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(providerLabel, code, body)
            }
            val reply = extractAssistantContent(body).orEmpty().trim()
            GeminiResult.Success(reply.ifEmpty { "Connected to $modelId" })
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("Connection test failed: ${e.message}")
        }
    }

    suspend fun listModels(
        providerLabel: String,
        baseUrl: String,
        apiKey: String,
        extraHeaders: Map<String, String> = emptyMap(),
        filterPredicate: (String) -> Boolean = { true }
    ): GeminiResult<List<String>> = withContext(Dispatchers.IO) {
        val cleanedUrl = baseUrl.trim().trimEnd('/')
        if (!ProviderHttpSupport.validateUrl(cleanedUrl)) {
            return@withContext GeminiResult.Error("Invalid base URL. Must start with https:// or http://")
        }
        val endpoint = cleanedUrl.removeSuffix("/chat/completions") + "/models"
        val builder = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
        extraHeaders.forEach { (k, v) -> builder.addHeader(k, v) }

        try {
            val (code, body) = ProviderHttpSupport.executeCall(builder.build())
            if (code !in 200..299) {
                return@withContext ProviderHttpSupport.classifyHttpError(providerLabel, code, body)
            }
            val root = ProviderHttpSupport.json.parseToJsonElement(body).jsonObject
            val arr = root["data"]?.jsonArray.orEmpty()
            val models = arr.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() && filterPredicate(it) }
                .distinct()
                .sorted()
            if (models.isEmpty()) {
                GeminiResult.Error("No compatible models returned by $providerLabel.")
            } else {
                GeminiResult.Success(models.take(80))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            GeminiResult.Error("Network error listing models: ${e.message}", isRetryable = true)
        } catch (e: Exception) {
            GeminiResult.Error("Failed to parse $providerLabel models: ${e.message}")
        }
    }

    private fun extractAssistantContent(body: String): String? {
        val root = ProviderHttpSupport.json.parseToJsonElement(body).jsonObject
        val choices = root["choices"]?.jsonArray ?: return null
        val msg = choices.firstOrNull()?.jsonObject?.get("message")?.jsonObject ?: return null
        val contentElem = msg["content"] ?: return null
        return runCatching {
            contentElem.jsonPrimitive.contentOrNull
        }.getOrElse {
            // Some compatible APIs return content arrays of {type, text} blocks.
            runCatching {
                contentElem.jsonArray.mapNotNull {
                    it.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                }.joinToString("\n")
            }.getOrNull()
        }?.takeIf { it.isNotBlank() }
    }
}
