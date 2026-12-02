package com.interviewcopilot.core.audio

import android.graphics.Bitmap
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.CaptureSessionState
import com.interviewcopilot.core.model.TranscriptTurn
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

sealed interface CopilotCommand {
    data object ForceAnswer : CopilotCommand
    data object FollowUpElaborate : CopilotCommand
    data class RefineAnswer(val directive: String) : CopilotCommand
    data class SimulateQuestion(val question: String) : CopilotCommand
    data class SolveSnapBitmap(val bitmap: Bitmap) : CopilotCommand
    data object SwapSpeakers : CopilotCommand
    data object TogglePause : CopilotCommand
    data object StopSession : CopilotCommand
    data object RequestScreenSnap : CopilotCommand
}

@Singleton
class SessionBus @Inject constructor() {

    private val _captureState = MutableStateFlow(CaptureSessionState())
    val captureState: StateFlow<CaptureSessionState> = _captureState.asStateFlow()

    private val _livePartialTurn = MutableStateFlow<TranscriptTurn?>(null)
    val livePartialTurn: StateFlow<TranscriptTurn?> = _livePartialTurn.asStateFlow()

    private val _transcriptTurns = MutableStateFlow<List<TranscriptTurn>>(emptyList())
    val transcriptTurns: StateFlow<List<TranscriptTurn>> = _transcriptTurns.asStateFlow()

    private val _aiAnswerState = MutableStateFlow<AiAnswerState>(AiAnswerState.Idle)
    val aiAnswerState: StateFlow<AiAnswerState> = _aiAnswerState.asStateFlow()

    private val _answerHistory = MutableStateFlow<List<AiAnswerState.Complete>>(emptyList())
    val answerHistory: StateFlow<List<AiAnswerState.Complete>> = _answerHistory.asStateFlow()

    private val _selectedHistoryIndex = MutableStateFlow<Int?>(null)
    val selectedHistoryIndex: StateFlow<Int?> = _selectedHistoryIndex.asStateFlow()

    private val _overlayVisible = MutableStateFlow(false)
    val overlayVisible: StateFlow<Boolean> = _overlayVisible.asStateFlow()

    private val _overlayPanicHidden = MutableStateFlow(false)
    val overlayPanicHidden: StateFlow<Boolean> = _overlayPanicHidden.asStateFlow()

    private val _pendingPracticeQuestion = MutableStateFlow<String?>(null)
    val pendingPracticeQuestion: StateFlow<String?> = _pendingPracticeQuestion.asStateFlow()

    private val _commands = MutableSharedFlow<CopilotCommand>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val commands: SharedFlow<CopilotCommand> = _commands.asSharedFlow()

    fun updateCaptureState(transform: (CaptureSessionState) -> CaptureSessionState) {
        _captureState.update(transform)
    }

    fun setLivePartial(turn: TranscriptTurn?) {
        _livePartialTurn.value = turn
    }

    fun appendFinalTurn(turn: TranscriptTurn) {
        _livePartialTurn.value = null
        _transcriptTurns.update { current ->
            (current + turn).takeLast(120)
        }
    }

    fun clearTranscripts() {
        _livePartialTurn.value = null
        _transcriptTurns.value = emptyList()
        _answerHistory.value = emptyList()
        _selectedHistoryIndex.value = null
    }

    fun setAiAnswerState(state: AiAnswerState) {
        _aiAnswerState.value = state
        if (state is AiAnswerState.Streaming) {
            _selectedHistoryIndex.value = null
        } else if (state is AiAnswerState.Complete) {
            _answerHistory.update { list ->
                (list + state).takeLast(25)
            }
            _selectedHistoryIndex.value = null
        }
    }

    fun selectAnswerHistoryIndex(index: Int?) {
        val list = _answerHistory.value
        _selectedHistoryIndex.value = if (index != null && index in list.indices) index else null
    }

    fun setOverlayVisible(visible: Boolean) {
        _overlayVisible.value = visible
        if (visible) _overlayPanicHidden.value = false
    }

    fun setOverlayPanicHidden(hidden: Boolean) {
        _overlayPanicHidden.value = hidden
    }

    fun sendCommand(command: CopilotCommand) {
        _commands.tryEmit(command)
    }

    fun setPendingPracticeQuestion(question: String) {
        _pendingPracticeQuestion.value = question
    }

    fun consumePendingPracticeQuestion(): String? {
        val q = _pendingPracticeQuestion.value
        _pendingPracticeQuestion.value = null
        return q
    }
}
