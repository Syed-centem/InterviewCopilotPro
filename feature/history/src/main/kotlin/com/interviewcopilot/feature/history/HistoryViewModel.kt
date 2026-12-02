package com.interviewcopilot.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.interviewcopilot.core.ai.ScorecardGeneratorUseCase
import com.interviewcopilot.core.database.repository.SessionHistoryRepository
import com.interviewcopilot.core.model.AiSuggestionRecord
import com.interviewcopilot.core.model.InterviewSession
import com.interviewcopilot.core.model.SessionScorecard
import com.interviewcopilot.core.model.TranscriptTurn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val sessions: List<InterviewSession> = emptyList(),
    val selectedSession: InterviewSession? = null,
    val turns: List<TranscriptTurn> = emptyList(),
    val suggestions: List<AiSuggestionRecord> = emptyList(),
    val scorecard: SessionScorecard? = null,
    val isGeneratingScorecard: Boolean = false,
    val errorBanner: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val sessionRepository: SessionHistoryRepository,
    private val scorecardGenerator: ScorecardGeneratorUseCase
) : ViewModel() {

    private val selectedSessionId = MutableStateFlow<Long?>(null)
    private val isGenerating = MutableStateFlow(false)
    private val errorBanner = MutableStateFlow<String?>(null)

    private val turnsFlow = selectedSessionId.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else sessionRepository.observeTranscriptTurns(sid)
    }

    private val suggestionsFlow = selectedSessionId.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else sessionRepository.observeAiSuggestions(sid)
    }

    private val scorecardFlow = selectedSessionId.flatMapLatest { sid ->
        if (sid == null) flowOf(null) else sessionRepository.observeScorecard(sid)
    }

    val uiState: StateFlow<HistoryUiState> = combine(
        sessionRepository.observeSessions(),
        selectedSessionId,
        turnsFlow,
        suggestionsFlow,
        scorecardFlow,
        isGenerating,
        errorBanner
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sessions = values[0] as List<InterviewSession>
        val selId = values[1] as Long?
        @Suppress("UNCHECKED_CAST")
        val turns = values[2] as List<TranscriptTurn>
        @Suppress("UNCHECKED_CAST")
        val suggestions = values[3] as List<AiSuggestionRecord>
        val scorecard = values[4] as SessionScorecard?
        val generating = values[5] as Boolean
        val error = values[6] as String?

        HistoryUiState(
            sessions = sessions,
            selectedSession = sessions.firstOrNull { it.id == selId },
            turns = turns,
            suggestions = suggestions,
            scorecard = scorecard,
            isGeneratingScorecard = generating,
            errorBanner = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HistoryUiState()
    )

    fun selectSession(sessionId: Long?) {
        selectedSessionId.value = sessionId
        errorBanner.value = null
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (selectedSessionId.value == sessionId) {
                selectedSessionId.value = null
            }
            sessionRepository.deleteSession(sessionId)
        }
    }

    fun generateScorecard(sessionId: Long) {
        viewModelScope.launch {
            isGenerating.value = true
            errorBanner.value = null
            val res = scorecardGenerator.generateScorecard(sessionId)
            isGenerating.value = false
            res.onFailure {
                errorBanner.value = it.localizedMessage ?: "Failed to generate scorecard"
            }
        }
    }
}
