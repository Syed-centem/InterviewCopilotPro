package com.interviewcopilot.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApiKeyVault @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val _hasGeminiKey = MutableStateFlow(false)
    val hasGeminiKey: StateFlow<Boolean> = _hasGeminiKey.asStateFlow()

    private val _hasDeepgramKey = MutableStateFlow(false)
    val hasDeepgramKey: StateFlow<Boolean> = _hasDeepgramKey.asStateFlow()

    init {
        refreshFlags()
    }

    fun getGeminiApiKey(): String? = prefs.getString(KEY_GEMINI, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setGeminiApiKey(apiKey: String) {
        prefs.edit().putString(KEY_GEMINI, apiKey.trim()).apply()
        refreshFlags()
    }

    fun getDeepgramApiKey(): String? = prefs.getString(KEY_DEEPGRAM, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setDeepgramApiKey(apiKey: String) {
        prefs.edit().putString(KEY_DEEPGRAM, apiKey.trim()).apply()
        refreshFlags()
    }

    fun clearKeys() {
        prefs.edit().clear().apply()
        refreshFlags()
    }

    private fun refreshFlags() {
        _hasGeminiKey.value = getGeminiApiKey() != null
        _hasDeepgramKey.value = getDeepgramApiKey() != null
    }

    companion object {
        private const val PREFS_FILE = "interview_copilot_byok_vault"
        private const val KEY_GEMINI = "gemini_api_key"
        private const val KEY_DEEPGRAM = "deepgram_api_key"
    }
}
