package com.interviewcopilot.feature.teleprompter

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.interviewcopilot.core.audio.CopilotCommand
import com.interviewcopilot.core.audio.SessionBus
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
import com.interviewcopilot.core.database.repository.VaultRepository
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.CaptureSessionState
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.TranscriptTurn
import com.interviewcopilot.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TeleprompterUiState(
    val captureState: CaptureSessionState = CaptureSessionState(),
    val livePartialTurn: TranscriptTurn? = null,
    val transcriptTurns: List<TranscriptTurn> = emptyList(),
    val aiAnswerState: AiAnswerState = AiAnswerState.Idle,
    val preferences: UserPreferences = UserPreferences(),
    val activePersona: PersonaProfile? = null,
    val overlayVisible: Boolean = false
)

@HiltViewModel
class TeleprompterViewModel @Inject constructor(
    private val sessionBus: SessionBus,
    private val prefsRepository: UserPreferencesRepository,
    private val vaultRepository: VaultRepository
) : ViewModel() {

    private val personasFlow = vaultRepository.observeAllPersonas()

    val uiState: StateFlow<TeleprompterUiState> = combine(
        sessionBus.captureState,
        sessionBus.livePartialTurn,
        sessionBus.transcriptTurns,
        sessionBus.aiAnswerState,
        prefsRepository.preferences,
        personasFlow,
        sessionBus.overlayVisible
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val capture = values[0] as CaptureSessionState
        val partial = values[1] as TranscriptTurn?
        @Suppress("UNCHECKED_CAST")
        val turns = values[2] as List<TranscriptTurn>
        val answer = values[3] as AiAnswerState
        val prefs = values[4] as UserPreferences
        @Suppress("UNCHECKED_CAST")
        val personas = values[5] as List<PersonaProfile>
        val overlayVis = values[6] as Boolean

        val activePersona = personas.firstOrNull { it.id == prefs.activePersonaId } ?: personas.firstOrNull()
        TeleprompterUiState(
            captureState = capture,
            livePartialTurn = partial,
            transcriptTurns = turns,
            aiAnswerState = answer,
            preferences = prefs,
            activePersona = activePersona,
            overlayVisible = overlayVis
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TeleprompterUiState()
    )

    init {
        viewModelScope.launch {
            vaultRepository.ensureSeededDefaultPersona()
        }
    }

    fun onForceAnswer() {
        sessionBus.sendCommand(CopilotCommand.ForceAnswer)
    }

    fun onFollowUp() {
        sessionBus.sendCommand(CopilotCommand.FollowUpElaborate)
    }

    fun onSwapSpeakers() {
        sessionBus.sendCommand(CopilotCommand.SwapSpeakers)
    }

    fun onTogglePause() {
        sessionBus.sendCommand(CopilotCommand.TogglePause)
    }

    fun onSolveSnapBitmap(bitmap: Bitmap) {
        sessionBus.sendCommand(CopilotCommand.SolveSnapBitmap(bitmap))
    }

    fun onScreenSnap() {
        sessionBus.sendCommand(CopilotCommand.RequestScreenSnap)
    }

    fun updateFontSize(sp: Float) {
        viewModelScope.launch { prefsRepository.setTeleprompterFontSize(sp) }
    }

    fun updateScrollSpeed(speed: Float) {
        viewModelScope.launch { prefsRepository.setTeleprompterScrollSpeed(speed) }
    }

    fun toggleAudioEngine() {
        viewModelScope.launch {
            val next = if (uiState.value.preferences.audioEngineMode == AudioEngineMode.ON_DEVICE) {
                AudioEngineMode.DEEPGRAM_NOVA3
            } else {
                AudioEngineMode.ON_DEVICE
            }
            prefsRepository.setAudioEngineMode(next)
        }
    }
}
