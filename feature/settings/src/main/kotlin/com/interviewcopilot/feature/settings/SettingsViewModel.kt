package com.interviewcopilot.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.LatencyDiagnostics
import com.interviewcopilot.core.model.UserPreferences
import com.interviewcopilot.core.network.diagnostics.ConnectionDiagnosticsClient
import com.interviewcopilot.core.security.ApiKeyVault
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val geminiKeyInput: String = "",
    val deepgramKeyInput: String = "",
    val preferences: UserPreferences = UserPreferences(),
    val isTesting: Boolean = false,
    val diagnostics: LatencyDiagnostics? = null,
    val savedBanner: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val apiKeyVault: ApiKeyVault,
    private val prefsRepository: UserPreferencesRepository,
    private val diagnosticsClient: ConnectionDiagnosticsClient
) : ViewModel() {

    private val geminiInput = MutableStateFlow(apiKeyVault.getGeminiApiKey().orEmpty())
    private val deepgramInput = MutableStateFlow(apiKeyVault.getDeepgramApiKey().orEmpty())
    private val isTesting = MutableStateFlow(false)
    private val diagnostics = MutableStateFlow<LatencyDiagnostics?>(null)
    private val savedBanner = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        geminiInput,
        deepgramInput,
        prefsRepository.preferences,
        isTesting,
        diagnostics,
        savedBanner
    ) { values ->
        SettingsUiState(
            geminiKeyInput = values[0] as String,
            deepgramKeyInput = values[1] as String,
            preferences = values[2] as UserPreferences,
            isTesting = values[3] as Boolean,
            diagnostics = values[4] as LatencyDiagnostics?,
            savedBanner = values[5] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun updateGeminiInput(value: String) {
        geminiInput.value = value
    }

    fun updateDeepgramInput(value: String) {
        deepgramInput.value = value
    }

    fun saveKeys() {
        apiKeyVault.setGeminiApiKey(geminiInput.value)
        apiKeyVault.setDeepgramApiKey(deepgramInput.value)
        savedBanner.value = "Keys encrypted & stored in Android Keystore vault."
    }

    fun setEngineMode(mode: AudioEngineMode) {
        viewModelScope.launch { prefsRepository.setAudioEngineMode(mode) }
    }

    fun setVolumeKeyTrigger(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setVolumeKeyTrigger(enabled) }
    }

    fun runLatencyDiagnostics() {
        apiKeyVault.setGeminiApiKey(geminiInput.value)
        apiKeyVault.setDeepgramApiKey(deepgramInput.value)
        viewModelScope.launch {
            isTesting.value = true
            diagnostics.value = diagnosticsClient.testConnections(
                geminiApiKey = apiKeyVault.getGeminiApiKey(),
                deepgramApiKey = apiKeyVault.getDeepgramApiKey()
            )
            isTesting.value = false
        }
    }

    fun clearKeys() {
        apiKeyVault.clearKeys()
        geminiInput.value = ""
        deepgramInput.value = ""
        diagnostics.value = null
        savedBanner.value = "API keys cleared from vault."
    }

    fun clearBanner() {
        savedBanner.value = null
    }
}
