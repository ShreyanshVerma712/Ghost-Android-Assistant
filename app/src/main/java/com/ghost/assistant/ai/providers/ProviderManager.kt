package com.ghost.assistant.ai.providers

import android.content.Context
import android.content.SharedPreferences
import com.ghost.assistant.ai.AgentDecision
import com.ghost.assistant.ai.GeminiApiClient
import com.ghost.assistant.ai.GeminiResult
import com.ghost.assistant.settings.SecureCredentialManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Central coordinator for multi-provider AI configuration, live switching,
 * persistence (non-secret metadata only), credential lookup, and routing.
 */
class ProviderManager(
    context: Context,
    private val credentialManager: SecureCredentialManager,
    geminiApiClient: GeminiApiClient = GeminiApiClient()
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val adapters: Map<ProviderType, AiProvider> = mapOf(
        ProviderType.GEMINI to GeminiProvider(geminiApiClient),
        ProviderType.OPENROUTER to OpenRouterProvider(),
        ProviderType.OPENAI to OpenAIProvider(),
        ProviderType.ANTHROPIC to AnthropicProvider(),
        ProviderType.CUSTOM to CustomProvider()
    )

    private val _configs = MutableStateFlow(loadConfigs())
    val configs: StateFlow<List<ProviderConfig>> = _configs.asStateFlow()

    private val _activeProviderId = MutableStateFlow(
        prefs.getString(KEY_ACTIVE_PROVIDER_ID, ProviderType.GEMINI.id)
            ?.takeIf { id -> _configs.value.any { it.providerId == id } }
            ?: ProviderType.GEMINI.id
    )
    val activeProviderId: StateFlow<String> = _activeProviderId.asStateFlow()

    val configuredCredentialIds: StateFlow<Set<String>> = credentialManager.configuredProviderIds
    val encryptedStorageAvailable: StateFlow<Boolean> = credentialManager.encryptedAvailable

    fun getActiveConfig(): ProviderConfig {
        val currentId = _activeProviderId.value
        return _configs.value.firstOrNull { it.providerId == currentId }
            ?: _configs.value.first()
    }

    fun getConfig(providerId: String): ProviderConfig? {
        return _configs.value.firstOrNull { it.providerId == providerId }
    }

    fun setActiveProvider(providerId: String) {
        if (_configs.value.none { it.providerId == providerId }) return
        _activeProviderId.value = providerId
        prefs.edit().putString(KEY_ACTIVE_PROVIDER_ID, providerId).apply()
    }

    fun hasApiKey(providerId: String): Boolean = credentialManager.hasApiKey(providerId)

    fun hasActiveApiKey(): Boolean = credentialManager.hasApiKey(_activeProviderId.value)

    fun getMaskedKeyHint(providerId: String): String = credentialManager.getMaskedHint(providerId)

    fun saveProviderConfig(config: ProviderConfig, newApiKey: String? = null): GeminiResult<Unit> {
        if (config.type == ProviderType.CUSTOM) {
            if (!ProviderHttpSupport.validateUrl(config.normalizedBaseUrl)) {
                return GeminiResult.Error("Custom endpoint must start with https:// or http://")
            }
            if (config.activeModelId.isBlank()) {
                return GeminiResult.Error("Please enter a model identifier for your custom provider.")
            }
        }
        val keyInput = newApiKey?.trim().orEmpty()
        if (keyInput.isNotEmpty()) {
            if (!credentialManager.saveApiKey(config.providerId, keyInput)) {
                return GeminiResult.Error("Encrypted Keystore storage is unavailable on this device.")
            }
        } else if (!credentialManager.hasApiKey(config.providerId)) {
            return GeminiResult.Error("Please paste an API key before saving.")
        }

        upsertConfig(config)
        return GeminiResult.Success(Unit)
    }

    fun updateConfigMetadata(providerId: String, transform: (ProviderConfig) -> ProviderConfig) {
        val existing = getConfig(providerId) ?: return
        upsertConfig(transform(existing))
    }

    fun removeApiKey(providerId: String) {
        credentialManager.removeApiKey(providerId)
        updateConfigMetadata(providerId) {
            it.copy(
                connectionState = ConnectionState.UNKNOWN,
                lastStatusMessage = "API key removed"
            )
        }
    }

    fun deleteProviderConfiguration(providerId: String) {
        credentialManager.removeApiKey(providerId)
        val existing = getConfig(providerId) ?: return
        val reset = ProviderConfig(
            providerId = existing.providerId,
            type = existing.type
        )
        upsertConfig(reset)
    }

    suspend fun testConnection(
        config: ProviderConfig,
        overrideApiKey: String? = null
    ): GeminiResult<String> {
        val apiKey = overrideApiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: credentialManager.getApiKey(config.providerId)
        if (apiKey.isBlank()) {
            return GeminiResult.Error("Paste an API key for ${config.displayName} first.")
        }

        val adapter = adapters[config.type]
            ?: return GeminiResult.Error("Unsupported provider type.")

        updateConfigMetadata(config.providerId) {
            it.copy(connectionState = ConnectionState.TESTING, lastStatusMessage = "Testing...")
        }

        val result = adapter.testConnection(config, apiKey)
        val now = System.currentTimeMillis()
        when (result) {
            is GeminiResult.Success -> updateConfigMetadata(config.providerId) {
                it.copy(
                    connectionState = ConnectionState.CONNECTED,
                    lastStatusMessage = "Connected (${config.activeModelId})",
                    lastCheckedAtMs = now
                )
            }

            is GeminiResult.Error -> updateConfigMetadata(config.providerId) {
                it.copy(
                    connectionState = ConnectionState.ERROR,
                    lastStatusMessage = result.message,
                    lastCheckedAtMs = now
                )
            }
        }
        return result
    }

    suspend fun fetchModels(
        config: ProviderConfig,
        overrideApiKey: String? = null
    ): GeminiResult<List<String>> {
        val apiKey = overrideApiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: credentialManager.getApiKey(config.providerId)
        if (apiKey.isBlank()) {
            return GeminiResult.Error("Paste an API key for ${config.displayName} first.")
        }
        val adapter = adapters[config.type]
            ?: return GeminiResult.Error("Unsupported provider type.")

        val result = adapter.listModels(config, apiKey)
        if (result is GeminiResult.Success) {
            updateConfigMetadata(config.providerId) { prev ->
                val nextSelected = if (prev.selectedModel in result.data) {
                    prev.selectedModel
                } else {
                    result.data.first()
                }
                prev.copy(cachedModels = result.data, selectedModel = nextSelected)
            }
        }
        return result
    }

    suspend fun decideNextAction(
        userPrompt: String,
        screenshotBase64: String? = null,
        screenshotMimeType: String = "image/jpeg"
    ): GeminiResult<AgentDecision> {
        val config = getActiveConfig()
        val apiKey = credentialManager.getApiKey(config.providerId)
        if (apiKey.isBlank()) {
            return GeminiResult.Error("Add your ${config.displayName} API key in AI Providers first.")
        }
        val adapter = adapters[config.type]
            ?: return GeminiResult.Error("No adapter available for ${config.displayName}.")

        return adapter.decideNextAction(
            config = config,
            apiKey = apiKey,
            userPrompt = userPrompt,
            screenshotBase64 = screenshotBase64,
            screenshotMimeType = screenshotMimeType
        )
    }

    fun wipeAll() {
        credentialManager.wipeAllCredentials()
        prefs.edit().clear().apply()
        val defaults = defaultConfigs()
        _configs.value = defaults
        _activeProviderId.value = ProviderType.GEMINI.id
    }

    private fun upsertConfig(updated: ProviderConfig) {
        val list = _configs.value.toMutableList()
        val idx = list.indexOfFirst { it.providerId == updated.providerId }
        if (idx >= 0) {
            list[idx] = updated
        } else {
            list.add(updated)
        }
        _configs.value = list
        prefs.edit().putString(KEY_PROVIDER_CONFIGS, json.encodeToString(list)).apply()
    }

    private fun loadConfigs(): List<ProviderConfig> {
        val defaults = defaultConfigs()
        val raw = prefs.getString(KEY_PROVIDER_CONFIGS, null) ?: return defaults
        val parsed = runCatching {
            json.decodeFromString<List<ProviderConfig>>(raw)
        }.getOrDefault(emptyList())
        if (parsed.isEmpty()) return defaults
        val byId = parsed.associateBy { it.providerId }
        return defaults.map { def -> byId[def.providerId] ?: def }
    }

    private fun defaultConfigs(): List<ProviderConfig> = ProviderType.entries.map { type ->
        ProviderConfig(providerId = type.id, type = type)
    }

    companion object {
        private const val PREFS_NAME = "ghost_providers_prefs"
        private const val KEY_PROVIDER_CONFIGS = "provider_configs_json"
        private const val KEY_ACTIVE_PROVIDER_ID = "active_provider_id"
    }
}
