package com.ghost.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Stores non-secret preferences in standard SharedPreferences and the Gemini API key
 * strictly in Android Keystore-backed EncryptedSharedPreferences.
 */
class SecureSettingsRepository(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences? = createEncryptedPrefs(context)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<GhostSettings> = _settings.asStateFlow()

    private val _hasApiKey = MutableStateFlow(getApiKey().isNotBlank())
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private val _cachedModels = MutableStateFlow(loadCachedModels())
    val cachedModels: StateFlow<List<String>> = _cachedModels.asStateFlow()

    private val _encryptedStorageAvailable = MutableStateFlow(securePrefs != null)
    val encryptedStorageAvailable: StateFlow<Boolean> = _encryptedStorageAvailable.asStateFlow()

    private fun createEncryptedPrefs(context: Context): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (t: Throwable) {
            Log.e(TAG, "EncryptedSharedPreferences unavailable", t)
            null
        }
    }

    private fun loadSettings(): GhostSettings {
        val raw = prefs.getString(KEY_SETTINGS_JSON, null) ?: return GhostSettings()
        return runCatching { json.decodeFromString<GhostSettings>(raw) }
            .getOrDefault(GhostSettings())
    }

    fun updateSettings(transform: (GhostSettings) -> GhostSettings) {
        val updated = transform(_settings.value)
        val clamped = updated.copy(
            maxSteps = updated.maxSteps.coerceIn(3, 40),
            roamingSpeedMultiplier = updated.roamingSpeedMultiplier.coerceIn(0.3f, 2.5f)
        )
        prefs.edit().putString(KEY_SETTINGS_JSON, json.encodeToString(clamped)).apply()
        _settings.value = clamped
    }

    fun getApiKey(): String {
        return securePrefs?.getString(KEY_GEMINI_API_KEY, "")?.trim().orEmpty()
    }

    fun saveApiKey(apiKey: String): Boolean {
        val sp = securePrefs ?: return false
        val trimmed = apiKey.trim()
        sp.edit().putString(KEY_GEMINI_API_KEY, trimmed).apply()
        _hasApiKey.value = trimmed.isNotBlank()
        return true
    }

    fun clearApiKey() {
        securePrefs?.edit()?.remove(KEY_GEMINI_API_KEY)?.apply()
        _hasApiKey.value = false
    }

    fun saveCachedModels(models: List<String>) {
        val cleaned = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        prefs.edit().putString(KEY_CACHED_MODELS, json.encodeToString(cleaned)).apply()
        _cachedModels.value = cleaned
    }

    private fun loadCachedModels(): List<String> {
        val raw = prefs.getString(KEY_CACHED_MODELS, null) ?: return GhostSettings.FALLBACK_MODELS
        return runCatching { json.decodeFromString<List<String>>(raw) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: GhostSettings.FALLBACK_MODELS
    }

    fun wipeAllData() {
        clearApiKey()
        prefs.edit().clear().apply()
        _settings.value = GhostSettings()
        _cachedModels.value = GhostSettings.FALLBACK_MODELS
    }

    companion object {
        private const val TAG = "SecureSettingsRepo"
        private const val PREFS_NAME = "ghost_settings_prefs"
        private const val SECURE_PREFS_NAME = "ghost_secure_prefs"
        private const val KEY_SETTINGS_JSON = "settings_json"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_CACHED_MODELS = "cached_models_json"
    }
}
