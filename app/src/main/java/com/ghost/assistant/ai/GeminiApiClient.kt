package com.ghost.assistant.ai

import com.ghost.assistant.ai.providers.ProviderHttpSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
 * Official Google Gemini REST API client (v1beta).
 * Uses the x-goog-api-key header rather than query parameters, supports dynamic
 * model discovery, multimodal screenshot input, and strict structured JSON output.
 */
class GeminiApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun listAvailableModels(apiKey: String): GeminiResult<List<String>> =
        withContext(Dispatchers.IO) {
            val cleanedKey = apiKey.trim()
            if (cleanedKey.isEmpty()) {
                return@withContext GeminiResult.Error("Please enter a Gemini API key first.")
            }
            val request = Request.Builder()
                .url("$BASE_URL/models")
                .addHeader("x-goog-api-key", cleanedKey)
                .get()
                .build()

            try {
                val (code, body) = executeCall(request)
                if (code !in 200..299) {
                    return@withContext parseHttpError(code, body)
                }
                val root = json.parseToJsonElement(body).jsonObject
                val modelsArr = root["models"]?.jsonArray.orEmpty()
                val usable = modelsArr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        .orEmpty()
                    if ("generateContent" !in methods) return@mapNotNull null
                    val rawName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val shortId = rawName.removePrefix("models/").trim()
                    if (!shortId.contains("gemini", ignoreCase = true)) return@mapNotNull null
                    if (shortId.contains("embedding", ignoreCase = true) ||
                        shortId.contains("tts", ignoreCase = true)
                    ) {
                        return@mapNotNull null
                    }
                    shortId
                }.distinct().sortedByDescending { scoreModelPriority(it) }

                if (usable.isEmpty()) {
                    GeminiResult.Error("No compatible Gemini generateContent models found for this key.")
                } else {
                    GeminiResult.Success(usable)
                }
            } catch (e: IOException) {
                GeminiResult.Error("Network error while listing models: ${e.message}", isRetryable = true)
            } catch (e: Exception) {
                GeminiResult.Error("Failed to parse model list: ${e.message}")
            }
        }

    suspend fun testConnection(apiKey: String, modelId: String): GeminiResult<String> =
        withContext(Dispatchers.IO) {
            val cleanedKey = apiKey.trim()
            val cleanedModel = modelId.trim().removePrefix("models/")
            if (cleanedKey.isEmpty()) {
                return@withContext GeminiResult.Error("API key is empty.")
            }
            if (cleanedModel.isEmpty()) {
                return@withContext GeminiResult.Error("Model ID is empty.")
            }
            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", "Reply with OK if you can read this.")
                            })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.0)
                    put("maxOutputTokens", 16)
                    if (supportsThinkingBudget(cleanedModel)) {
                        put("thinkingConfig", buildJsonObject {
                            put("thinkingBudget", 0)
                        })
                    }
                })
            }
            val request = Request.Builder()
                .url("$BASE_URL/models/$cleanedModel:generateContent")
                .addHeader("x-goog-api-key", cleanedKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            try {
                val (code, body) = executeCall(request)
                if (code !in 200..299) {
                    return@withContext parseHttpError(code, body)
                }
                val text = extractCandidateText(body).orEmpty().trim()
                GeminiResult.Success(text.ifEmpty { "Connected successfully to $cleanedModel" })
            } catch (e: IOException) {
                GeminiResult.Error("Network error: ${e.message}", isRetryable = true)
            } catch (e: Exception) {
                GeminiResult.Error("Connection test failed: ${e.message}")
            }
        }

    suspend fun decideNextAction(
        apiKey: String,
        modelId: String,
        userPrompt: String,
        screenshotBase64: String? = null,
        screenshotMimeType: String = "image/jpeg"
    ): GeminiResult<AgentDecision> = withContext(Dispatchers.IO) {
        val cleanedKey = apiKey.trim()
        val cleanedModel = modelId.trim().removePrefix("models/")
        if (cleanedKey.isEmpty()) {
            return@withContext GeminiResult.Error("Gemini API key is not configured.")
        }

        var useThinkingBudget = supportsThinkingBudget(cleanedModel)
        var lastError: GeminiResult.Error = GeminiResult.Error("Unknown Gemini API failure.")
        for (attempt in 0 until MAX_RETRIES) {
            val payload = buildGenerateRequestBody(
                userPrompt = userPrompt,
                screenshotBase64 = screenshotBase64,
                screenshotMimeType = screenshotMimeType,
                disableThinking = useThinkingBudget
            )
            val request = Request.Builder()
                .url("$BASE_URL/models/$cleanedModel:generateContent")
                .addHeader("x-goog-api-key", cleanedKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            try {
                val (code, body) = executeCall(request)
                if (code in 200..299) {
                    val candidateText = extractCandidateText(body)
                    if (candidateText.isNullOrBlank()) {
                        return@withContext GeminiResult.Error(
                            "Gemini returned an empty response (possibly filtered by safety settings)."
                        )
                    }
                    return@withContext parseAgentDecision(candidateText)
                }
                if (code == 400 && useThinkingBudget && body.contains("thinking", ignoreCase = true)) {
                    // Remember this model variant does not support thinkingBudget=0 so we never retry twice.
                    unsupportedThinkingModels.add(cleanedModel.lowercase())
                    useThinkingBudget = false
                    continue
                }
                lastError = parseHttpError(code, body)
                if (!lastError.isRetryable || attempt == MAX_RETRIES - 1) {
                    return@withContext lastError
                }
                delay(RETRY_BASE_DELAY_MS * (attempt + 1))
            } catch (e: IOException) {
                lastError = GeminiResult.Error(
                    "Network error contacting Gemini: ${e.message}",
                    isRetryable = true
                )
                if (attempt == MAX_RETRIES - 1) return@withContext lastError
                delay(RETRY_BASE_DELAY_MS * (attempt + 1))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext GeminiResult.Error("Gemini request error: ${e.message}")
            }
        }
        lastError
    }

    private val unsupportedThinkingModels = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun supportsThinkingBudget(modelId: String): Boolean {
        val lower = modelId.lowercase()
        if (lower in unsupportedThinkingModels) return false
        return lower.contains("2.5") || lower.contains("3.") || lower.contains("flash")
    }

    private fun buildGenerateRequestBody(
        userPrompt: String,
        screenshotBase64: String?,
        screenshotMimeType: String,
        disableThinking: Boolean
    ): JsonObject = buildJsonObject {
        put("systemInstruction", buildJsonObject {
            put("parts", buildJsonArray {
                add(buildJsonObject {
                    put("text", GeminiPrompts.SYSTEM_INSTRUCTION)
                })
            })
        })
        put("contents", buildJsonArray {
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put("text", userPrompt)
                    })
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
            put("temperature", 0.1)
            put("topP", 0.9)
            put("maxOutputTokens", 300)
            if (disableThinking) {
                put("thinkingConfig", buildJsonObject {
                    put("thinkingBudget", 0)
                })
            }
            put("responseMimeType", "application/json")
            put("responseSchema", GeminiPrompts.buildDecisionSchema())
        })
    }

    internal fun parseAgentDecision(rawText: String): GeminiResult<AgentDecision> {
        val cleaned = extractJsonObject(rawText)
        return try {
            val decision = json.decodeFromString<AgentDecision>(cleaned)
            GeminiResult.Success(decision)
        } catch (e: Exception) {
            GeminiResult.Error("Could not parse Gemini action JSON: ${e.message}")
        }
    }

    private fun extractJsonObject(text: String): String {
        val trimmed = text.trim()
        val fenceStripped = if (trimmed.startsWith("```")) {
            trimmed.removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
        val firstBrace = fenceStripped.indexOf('{')
        val lastBrace = fenceStripped.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            fenceStripped.substring(firstBrace, lastBrace + 1)
        } else {
            fenceStripped
        }
    }

    private fun extractCandidateText(body: String): String? {
        val root = json.parseToJsonElement(body).jsonObject
        val candidates = root["candidates"]?.jsonArray ?: return null
        val first = candidates.firstOrNull()?.jsonObject ?: return null
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray ?: return null
        return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
    }

    private fun parseHttpError(code: Int, body: String): GeminiResult.Error {
        val detail = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]
                ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        val friendly = when (code) {
            400 -> detail ?: "Invalid request to Gemini API (check model ID)."
            401, 403 -> detail ?: "Invalid or unauthorized Gemini API key."
            404 -> detail ?: "Selected Gemini model was not found. Fetch models in Settings."
            429 -> "Rate limit reached (HTTP 429). Wait a moment or switch model."
            500, 503 -> "Gemini service temporarily unavailable (HTTP $code)."
            else -> detail ?: "Gemini API error (HTTP $code)."
        }
        return GeminiResult.Error(
            message = friendly,
            httpCode = code,
            isRetryable = code == 429 || code == 500 || code == 503
        )
    }

    private fun scoreModelPriority(modelId: String): Int {
        val lower = modelId.lowercase()
        var score = 0
        if (lower.contains("2.5")) score += 40
        else if (lower.contains("2.0")) score += 30
        else if (lower.contains("3.")) score += 50
        if (lower.contains("flash")) score += 20
        if (lower.contains("pro")) score += 10
        if (lower.contains("preview") || lower.contains("exp")) score -= 5
        if (lower.contains("lite")) score -= 3
        return score
    }

    private suspend fun executeCall(request: Request): Pair<Int, String> =
        ProviderHttpSupport.executeCall(request)

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val MAX_RETRIES = 2
        private const val RETRY_BASE_DELAY_MS = 600L
    }
}
