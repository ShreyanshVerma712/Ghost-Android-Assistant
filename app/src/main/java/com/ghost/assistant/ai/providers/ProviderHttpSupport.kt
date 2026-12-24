package com.ghost.assistant.ai.providers

import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Shared HTTP client, strict JSON decision parser, and HTTP error classifier
 * reused across all AI provider adapters.
 */
object ProviderHttpSupport {

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(50, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    const val JSON_SCHEMA_SUFFIX = """

Respond ONLY with a single valid JSON object (no markdown prose outside JSON) matching this exact structure:
{
  "thought": "Brief reasoning for the next step",
  "goalSummary": "Concise goal summary",
  "remainingPlan": ["next step 1", "next step 2"],
  "verificationOfLastStep": "Did the previous action succeed?",
  "spokenReply": "Short friendly message for DONE/ASK_USER/FAIL",
  "action": {
    "type": "OPEN_APP|CLICK_ELEMENT|TAP|LONG_PRESS|SCROLL|SWIPE|TYPE_TEXT|SELECT_FIELD|PRESS_BACK|PRESS_HOME|SWITCH_APP|WAIT|READ_SCREEN|CAPTURE_SCREENSHOT|ASK_USER|DONE|FAIL",
    "elementId": "e12 or null",
    "appQuery": "app name or null",
    "text": "text to type or null",
    "submit": false,
    "x": 500,
    "y": 500,
    "endX": null,
    "endY": null,
    "direction": "DOWN",
    "durationMs": null,
    "description": "Short human-readable description",
    "riskLevel": "LOW|SENSITIVE",
    "sensitiveReason": null
  }
}
"""

    suspend fun executeCall(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val body = res.body?.string().orEmpty()
                        if (cont.isActive) cont.resume(res.code to body)
                    }
                }
            })
        }

    fun parseAgentDecision(rawText: String, providerLabel: String): GeminiResult<AgentDecision> {
        val cleaned = extractJsonObject(rawText)
        return try {
            val decision = json.decodeFromString<AgentDecision>(cleaned)
            GeminiResult.Success(decision)
        } catch (e: Exception) {
            GeminiResult.Error("$providerLabel returned unexpected JSON: ${e.message}")
        }
    }

    fun extractJsonObject(text: String): String {
        val trimmed = text.trim()
        val fenceStripped = if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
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

    fun validateUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    fun classifyHttpError(providerLabel: String, code: Int, body: String): GeminiResult.Error {
        val serverMsg = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                ?: root["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()

        val message = when (code) {
            400 -> serverMsg ?: "$providerLabel rejected the request (HTTP 400). Check model ID and endpoint."
            401 -> "Invalid or unauthorized $providerLabel API key (HTTP 401)."
            402 -> "$providerLabel reports insufficient credits or billing required (HTTP 402)."
            403 -> serverMsg ?: "Access denied by $providerLabel (HTTP 403). Check key permissions or credits."
            404 -> serverMsg ?: "Model or endpoint not found on $providerLabel (HTTP 404). Verify URL & model ID."
            429 -> "Rate limit or quota reached on $providerLabel (HTTP 429). Wait or switch model/provider."
            in 500..599 -> "$providerLabel service temporarily unavailable (HTTP $code)."
            else -> serverMsg ?: "$providerLabel error (HTTP $code)."
        }
        return GeminiResult.Error(
            message = message,
            httpCode = code,
            isRetryable = code == 429 || code in 500..599
        )
    }
}
