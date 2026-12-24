package com.ghost.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android Keystore-backed credential vault storing per-provider API keys in
 * EncryptedSharedPreferences. Never exposes full saved keys to UI state or logs.
 */
class SecureCredentialManager(context: Context) {

    private val securePrefs: SharedPreferences? = createEncryptedPrefs(context)

    private val _encryptedAvailable = MutableStateFlow(securePrefs != null)
    val encryptedAvailable: StateFlow<Boolean> = _encryptedAvailable.asStateFlow()

    private val _configuredProviderIds = MutableStateFlow<Set<String>>(emptySet())
    val configuredProviderIds: StateFlow<Set<String>> = _configuredProviderIds.asStateFlow()

    init {
        migrateLegacyGeminiKeyIfNeeded()
        refreshConfiguredIds()
    }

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

    private fun migrateLegacyGeminiKeyIfNeeded() {
        val sp = securePrefs ?: return
        val legacyKey = sp.getString(LEGACY_GEMINI_KEY, null)?.trim().orEmpty()
        val newSlot = providerPrefKey(GEMINI_PROVIDER_ID)
        if (legacyKey.isNotEmpty() && sp.getString(newSlot, null).isNullOrBlank()) {
            sp.edit().putString(newSlot, legacyKey).apply()
        }
    }

    fun saveApiKey(providerId: String, apiKey: String): Boolean {
        val sp = securePrefs ?: return false
        val cleaned = apiKey.trim()
        if (cleaned.isEmpty()) return false
        val editor = sp.edit().putString(providerPrefKey(providerId), cleaned)
        if (providerId == GEMINI_PROVIDER_ID) {
            editor.putString(LEGACY_GEMINI_KEY, cleaned)
        }
        editor.apply()
        refreshConfiguredIds()
        return true
    }

    fun getApiKey(providerId: String): String {
        return securePrefs?.getString(providerPrefKey(providerId), "")?.trim().orEmpty()
    }

    fun hasApiKey(providerId: String): Boolean {
        return getApiKey(providerId).isNotBlank()
    }

    /**
     * Returns only a redacted hint (e.g. "••••••••abcd") so full keys are never
     * displayed after saving.
     */
    fun getMaskedHint(providerId: String): String {
        val key = getApiKey(providerId)
        if (key.isBlank()) return ""
        val suffix = if (key.length > 4) key.takeLast(4) else "****"
        return "••••••••$suffix"
    }

    fun removeApiKey(providerId: String) {
        val sp = securePrefs ?: return
        val editor = sp.edit().remove(providerPrefKey(providerId))
        if (providerId == GEMINI_PROVIDER_ID) {
            editor.remove(LEGACY_GEMINI_KEY)
        }
        editor.apply()
        refreshConfiguredIds()
    }

    fun wipeAllCredentials() {
        securePrefs?.edit()?.clear()?.apply()
        refreshConfiguredIds()
    }

    private fun refreshConfiguredIds() {
        val sp = securePrefs ?: run {
            _configuredProviderIds.value = emptySet()
            return
        }
        val ids = sp.all.keys
            .filter { it.startsWith(KEY_PREFIX) && !sp.getString(it, "").isNullOrBlank() }
            .map { it.removePrefix(KEY_PREFIX) }
            .toSet()
        _configuredProviderIds.value = ids
    }

    private fun providerPrefKey(providerId: String): String = "$KEY_PREFIX${providerId.trim()}"

    companion object {
        private const val TAG = "SecureCredentialMgr"
        private const val SECURE_PREFS_NAME = "ghost_secure_prefs"
        private const val LEGACY_GEMINI_KEY = "gemini_api_key"
        private const val KEY_PREFIX = "provider_key_"
        const val GEMINI_PROVIDER_ID = "gemini"
    }
}
