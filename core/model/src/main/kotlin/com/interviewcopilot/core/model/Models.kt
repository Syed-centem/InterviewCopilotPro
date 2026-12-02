package com.interviewcopilot.core.model

import kotlinx.serialization.Serializable

enum class AudioEngineMode {
    ON_DEVICE,
    DEEPGRAM_NOVA3
}

enum class SpeakerRole {
    INTERVIEWER,
    CANDIDATE,
    UNKNOWN
}

enum class QuestionCategory {
    BEHAVIORAL,
    TECHNICAL,
    CODING,
    SMALL_TALK,
    GENERAL
}

enum class AnswerTriggerMode {
    AUTO_TURN,
    FORCE_ANSWER,
    FOLLOW_UP,
    MULTIMODAL_SNAP
}

enum class AnswerToneMode(val label: String) {
    CONCISE_30S("30s Crisp"),
    BALANCED_60S("60s Balanced"),
    DEEP_ARCHITECT("Deep Architect"),
    EXECUTIVE("Executive")
}

data class TranscriptTurn(
    val id: String,
    val speaker: SpeakerRole,
    val text: String,
    val isFinal: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
    val speakerIndex: Int? = null
)

sealed interface AiAnswerState {
    data object Idle : AiAnswerState
    data object Listening : AiAnswerState
    data class Streaming(
        val questionText: String,
        val category: QuestionCategory,
        val anchors: List<String>,
        val body: String,
        val latencyMs: Long? = null
    ) : AiAnswerState

    data class Complete(
        val questionText: String,
        val category: QuestionCategory,
        val anchors: List<String>,
        val body: String,
        val latencyMs: Long
    ) : AiAnswerState

    data class Suppressed(
        val reason: String,
        val timestampMs: Long = System.currentTimeMillis()
    ) : AiAnswerState

    data class Error(
        val message: String,
        val timestampMs: Long = System.currentTimeMillis()
    ) : AiAnswerState
}

data class PersonaProfile(
    val id: Long = 0L,
    val name: String,
    val roleTitle: String,
    val resumeText: String,
    val jobDescription: String,
    val companyNotes: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class StarStory(
    val id: Long = 0L,
    val personaId: Long,
    val title: String,
    val tags: String,
    val situation: String,
    val task: String,
    val action: String,
    val result: String,
    val metrics: String
)

data class PredictedQuestion(
    val id: Long = 0L,
    val personaId: Long,
    val category: QuestionCategory,
    val question: String,
    val suggestedAnchors: List<String>,
    val suggestedAnswer: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class InterviewSession(
    val id: Long = 0L,
    val personaId: Long,
    val personaName: String,
    val startedAtMs: Long,
    val endedAtMs: Long? = null,
    val engineUsed: AudioEngineMode
)

data class AiSuggestionRecord(
    val id: Long = 0L,
    val sessionId: Long,
    val questionText: String,
    val category: QuestionCategory,
    val anchors: List<String>,
    val fullAnswer: String,
    val latencyMs: Long,
    val timestampMs: Long
)

@Serializable
data class FillerWordStat(
    val word: String,
    val count: Int
)

data class SessionScorecard(
    val sessionId: Long,
    val overallScore: Int,
    val strongestAnswers: List<String>,
    val missedTalkingPoints: List<String>,
    val fillerWords: List<FillerWordStat>,
    val coachingAdvice: String,
    val generatedAtMs: Long = System.currentTimeMillis()
)

data class UserPreferences(
    val activePersonaId: Long = 1L,
    val audioEngineMode: AudioEngineMode = AudioEngineMode.ON_DEVICE,
    val captureSystemAudio: Boolean = false,
    val teleprompterFontSizeSp: Float = 20f,
    val teleprompterScrollSpeed: Float = 1.0f,
    val overlayOpacity: Float = 0.88f,
    val swapSpeakers: Boolean = false,
    val answerToneMode: AnswerToneMode = AnswerToneMode.BALANCED_60S,
    val volumeKeyTrigger: Boolean = false
)

data class CaptureSessionState(
    val isCapturing: Boolean = false,
    val isPaused: Boolean = false,
    val engineMode: AudioEngineMode = AudioEngineMode.ON_DEVICE,
    val systemAudioActive: Boolean = false,
    val audioLevelRms: Float = 0f,
    val speakerSwapped: Boolean = false,
    val sttStatusText: String = "Standby",
    val sttLatencyMs: Long? = null,
    val activeSessionId: Long? = null
)

data class LatencyDiagnostics(
    val geminiSuccess: Boolean,
    val geminiLatencyMs: Long?,
    val geminiMessage: String,
    val deepgramSuccess: Boolean,
    val deepgramLatencyMs: Long?,
    val deepgramMessage: String
)
