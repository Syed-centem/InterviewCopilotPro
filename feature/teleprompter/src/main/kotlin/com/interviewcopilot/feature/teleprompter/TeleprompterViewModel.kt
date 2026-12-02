package com.interviewcopilot.feature.teleprompter

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.interviewcopilot.core.ai.GeminiReasoningEngine
import com.interviewcopilot.core.audio.CopilotCommand
import com.interviewcopilot.core.audio.SessionBus
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
import com.interviewcopilot.core.database.repository.VaultRepository
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.AnswerToneMode
import com.interviewcopilot.core.model.AnswerTriggerMode
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.CaptureSessionState
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.SpeakerRole
import com.interviewcopilot.core.model.StarStory
import com.interviewcopilot.core.model.TranscriptTurn
import com.interviewcopilot.core.model.UserPreferences
import com.interviewcopilot.core.security.ApiKeyVault
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class TeleprompterUiState(
    val captureState: CaptureSessionState = CaptureSessionState(),
    val livePartialTurn: TranscriptTurn? = null,
    val transcriptTurns: List<TranscriptTurn> = emptyList(),
    val aiAnswerState: AiAnswerState = AiAnswerState.Idle,
    val answerHistory: List<AiAnswerState.Complete> = emptyList(),
    val selectedHistoryIndex: Int? = null,
    val preferences: UserPreferences = UserPreferences(),
    val activePersona: PersonaProfile? = null,
    val overlayVisible: Boolean = false,
    val hasGeminiKey: Boolean = false,
    val bookmarkedToast: String? = null
) {
    val displayedAnswerState: AiAnswerState
        get() {
            val idx = selectedHistoryIndex
            return if (idx != null && idx in answerHistory.indices) {
                answerHistory[idx]
            } else {
                aiAnswerState
            }
        }
}

@HiltViewModel
class TeleprompterViewModel @Inject constructor(
    private val sessionBus: SessionBus,
    private val prefsRepository: UserPreferencesRepository,
    private val vaultRepository: VaultRepository,
    private val reasoningEngine: GeminiReasoningEngine,
    private val apiKeyVault: ApiKeyVault
) : ViewModel() {

    private val personasFlow = vaultRepository.observeAllPersonas()
    private val bookmarkedToast = MutableStateFlow<String?>(null)
    private var localAiJob: Job? = null

    val uiState: StateFlow<TeleprompterUiState> = combine(
        sessionBus.captureState,
        sessionBus.livePartialTurn,
        sessionBus.transcriptTurns,
        sessionBus.aiAnswerState,
        sessionBus.answerHistory,
        sessionBus.selectedHistoryIndex,
        prefsRepository.preferences,
        personasFlow,
        sessionBus.overlayVisible,
        apiKeyVault.hasGeminiKey,
        bookmarkedToast
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val capture = values[0] as CaptureSessionState
        val partial = values[1] as TranscriptTurn?
        @Suppress("UNCHECKED_CAST")
        val turns = values[2] as List<TranscriptTurn>
        val answer = values[3] as AiAnswerState
        @Suppress("UNCHECKED_CAST")
        val history = values[4] as List<AiAnswerState.Complete>
        val historyIdx = values[5] as Int?
        val prefs = values[6] as UserPreferences
        @Suppress("UNCHECKED_CAST")
        val personas = values[7] as List<PersonaProfile>
        val overlayVis = values[8] as Boolean
        val hasKey = values[9] as Boolean
        val toast = values[10] as String?

        val activePersona = personas.firstOrNull { it.id == prefs.activePersonaId } ?: personas.firstOrNull()
        TeleprompterUiState(
            captureState = capture,
            livePartialTurn = partial,
            transcriptTurns = turns,
            aiAnswerState = answer,
            answerHistory = history,
            selectedHistoryIndex = historyIdx,
            preferences = prefs,
            activePersona = activePersona,
            overlayVisible = overlayVis,
            hasGeminiKey = hasKey,
            bookmarkedToast = toast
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
        viewModelScope.launch {
            sessionBus.pendingPracticeQuestion.collect { q ->
                if (!q.isNullOrBlank()) {
                    sessionBus.consumePendingPracticeQuestion()
                    simulateQuestion(q)
                }
            }
        }
    }

    fun onForceAnswer() {
        sessionBus.sendCommand(CopilotCommand.ForceAnswer)
    }

    fun onFollowUp() {
        refineWithDirective("Elaborate with deeper technical/architectural specifics and concrete edge cases.")
    }

    fun refineWithDirective(directive: String) {
        if (uiState.value.captureState.isCapturing) {
            sessionBus.sendCommand(CopilotCommand.RefineAnswer(directive))
        } else {
            val current = uiState.value.displayedAnswerState
            val q = when (current) {
                is AiAnswerState.Complete -> current.questionText
                is AiAnswerState.Streaming -> current.questionText
                else -> return
            }
            val prev = (current as? AiAnswerState.Complete)?.body
            runStandaloneAi(
                question = q,
                mode = AnswerTriggerMode.FOLLOW_UP,
                previousAnswer = prev,
                customDirective = directive
            )
        }
    }

    fun setAnswerToneMode(tone: AnswerToneMode) {
        viewModelScope.launch {
            prefsRepository.setAnswerToneMode(tone)
        }
    }

    fun bookmarkCurrentAnswerToVault() {
        val current = uiState.value.displayedAnswerState as? AiAnswerState.Complete ?: return
        val personaId = uiState.value.activePersona?.id ?: return
        viewModelScope.launch {
            vaultRepository.saveStarStory(
                StarStory(
                    personaId = personaId,
                    title = current.questionText.take(64),
                    tags = current.category.name.lowercase() + ", saved",
                    situation = current.anchors.getOrElse(0) { current.questionText },
                    task = current.anchors.getOrElse(1) { "Key talking point" },
                    action = current.body.take(400),
                    result = current.anchors.getOrElse(2) { "Saved from Copilot" },
                    metrics = "TTFB ${current.latencyMs}ms"
                )
            )
            bookmarkedToast.value = "Saved to Vault STAR Bank ✓"
        }
    }

    fun clearBookmarkToast() {
        bookmarkedToast.value = null
    }

    fun simulateQuestion(question: String) {
        val clean = question.trim()
        if (clean.isEmpty()) return
        if (uiState.value.captureState.isCapturing) {
            sessionBus.sendCommand(CopilotCommand.SimulateQuestion(clean))
        } else {
            sessionBus.appendFinalTurn(
                TranscriptTurn(
                    id = UUID.randomUUID().toString(),
                    speaker = SpeakerRole.INTERVIEWER,
                    text = clean,
                    isFinal = true
                )
            )
            runStandaloneAi(question = clean, mode = AnswerTriggerMode.FORCE_ANSWER)
        }
    }

    private fun runStandaloneAi(
        question: String,
        mode: AnswerTriggerMode,
        previousAnswer: String? = null,
        customDirective: String? = null
    ) {
        localAiJob?.cancel()
        localAiJob = viewModelScope.launch {
            val prefs = prefsRepository.preferences.first()
            val persona = vaultRepository.getPersona(prefs.activePersonaId)
            val stories = persona?.let { vaultRepository.getStarStories(it.id) }.orEmpty()
            reasoningEngine.streamAnswer(
                question = question,
                recentTurns = sessionBus.transcriptTurns.value,
                persona = persona,
                starStories = stories,
                triggerMode = mode,
                toneMode = prefs.answerToneMode,
                previousAnswer = previousAnswer,
                customDirective = customDirective
            ).collect { state ->
                sessionBus.setAiAnswerState(state)
            }
        }
    }

    fun showPreviousAnswer() {
        val history = uiState.value.answerHistory
        if (history.isEmpty()) return
        val currentIdx = uiState.value.selectedHistoryIndex ?: history.lastIndex
        val prev = (currentIdx - 1).coerceAtLeast(0)
        sessionBus.selectAnswerHistoryIndex(prev)
    }

    fun showNextAnswer() {
        val history = uiState.value.answerHistory
        val currentIdx = uiState.value.selectedHistoryIndex ?: return
        if (currentIdx + 1 >= history.size) {
            sessionBus.selectAnswerHistoryIndex(null)
        } else {
            sessionBus.selectAnswerHistoryIndex(currentIdx + 1)
        }
    }

    fun onSwapSpeakers() {
        sessionBus.sendCommand(CopilotCommand.SwapSpeakers)
    }

    fun onTogglePause() {
        sessionBus.sendCommand(CopilotCommand.TogglePause)
    }

    fun onSolveSnapBitmap(bitmap: Bitmap) {
        if (uiState.value.captureState.isCapturing) {
            sessionBus.sendCommand(CopilotCommand.SolveSnapBitmap(bitmap))
        } else {
            localAiJob?.cancel()
            localAiJob = viewModelScope.launch {
                val prefs = prefsRepository.preferences.first()
                val persona = vaultRepository.getPersona(prefs.activePersonaId)
                val stories = persona?.let { vaultRepository.getStarStories(it.id) }.orEmpty()
                reasoningEngine.streamMultimodalSnap(
                    bitmap = bitmap,
                    recentTurns = sessionBus.transcriptTurns.value,
                    persona = persona,
                    starStories = stories
                ).collect { state ->
                    sessionBus.setAiAnswerState(state)
                }
            }
        }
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
