package com.interviewcopilot.core.database.repository

import com.interviewcopilot.core.database.dao.SessionDao
import com.interviewcopilot.core.database.entity.AiSuggestionEntity
import com.interviewcopilot.core.database.entity.InterviewSessionEntity
import com.interviewcopilot.core.database.entity.SessionScorecardEntity
import com.interviewcopilot.core.database.entity.TranscriptTurnEntity
import com.interviewcopilot.core.model.AiSuggestionRecord
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.FillerWordStat
import com.interviewcopilot.core.model.InterviewSession
import com.interviewcopilot.core.model.QuestionCategory
import com.interviewcopilot.core.model.SessionScorecard
import com.interviewcopilot.core.model.SpeakerRole
import com.interviewcopilot.core.model.TranscriptTurn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionHistoryRepository @Inject constructor(
    private val sessionDao: SessionDao,
    private val json: Json
) {
    fun observeSessions(): Flow<List<InterviewSession>> =
        sessionDao.observeAllSessions().map { list -> list.map { it.toDomain() } }

    suspend fun getSession(sessionId: Long): InterviewSession? =
        sessionDao.getSession(sessionId)?.toDomain()

    suspend fun startSession(
        personaId: Long,
        personaName: String,
        engineMode: AudioEngineMode
    ): Long = sessionDao.insertSession(
        InterviewSessionEntity(
            personaId = personaId,
            personaName = personaName,
            startedAtMs = System.currentTimeMillis(),
            endedAtMs = null,
            engineUsed = engineMode.name
        )
    )

    suspend fun endSession(sessionId: Long) {
        sessionDao.markSessionEnded(sessionId, System.currentTimeMillis())
    }

    suspend fun deleteSession(sessionId: Long) {
        sessionDao.deleteSession(sessionId)
    }

    suspend fun recordTranscriptTurn(sessionId: Long, turn: TranscriptTurn) {
        sessionDao.insertTranscriptTurn(
            TranscriptTurnEntity(
                sessionId = sessionId,
                speaker = turn.speaker.name,
                text = turn.text,
                timestampMs = turn.timestampMs
            )
        )
    }

    suspend fun recordAiSuggestion(
        sessionId: Long,
        questionText: String,
        category: QuestionCategory,
        anchors: List<String>,
        fullAnswer: String,
        latencyMs: Long
    ) {
        sessionDao.insertAiSuggestion(
            AiSuggestionEntity(
                sessionId = sessionId,
                questionText = questionText,
                category = category.name,
                anchorsJson = json.encodeToString(anchors),
                fullAnswer = fullAnswer,
                latencyMs = latencyMs,
                timestampMs = System.currentTimeMillis()
            )
        )
    }

    fun observeTranscriptTurns(sessionId: Long): Flow<List<TranscriptTurn>> =
        sessionDao.observeTranscriptTurns(sessionId).map { list ->
            list.map {
                TranscriptTurn(
                    id = it.id.toString(),
                    speaker = runCatching { SpeakerRole.valueOf(it.speaker) }.getOrDefault(SpeakerRole.UNKNOWN),
                    text = it.text,
                    isFinal = true,
                    timestampMs = it.timestampMs
                )
            }
        }

    suspend fun getTranscriptTurns(sessionId: Long): List<TranscriptTurn> =
        sessionDao.getTranscriptTurns(sessionId).map {
            TranscriptTurn(
                id = it.id.toString(),
                speaker = runCatching { SpeakerRole.valueOf(it.speaker) }.getOrDefault(SpeakerRole.UNKNOWN),
                text = it.text,
                isFinal = true,
                timestampMs = it.timestampMs
            )
        }

    fun observeAiSuggestions(sessionId: Long): Flow<List<AiSuggestionRecord>> =
        sessionDao.observeAiSuggestions(sessionId).map { list -> list.map { it.toDomain(json) } }

    suspend fun getAiSuggestions(sessionId: Long): List<AiSuggestionRecord> =
        sessionDao.getAiSuggestions(sessionId).map { it.toDomain(json) }

    fun observeScorecard(sessionId: Long): Flow<SessionScorecard?> =
        sessionDao.observeScorecard(sessionId).map { it?.toDomain(json) }

    suspend fun saveScorecard(scorecard: SessionScorecard) {
        sessionDao.upsertScorecard(
            SessionScorecardEntity(
                sessionId = scorecard.sessionId,
                overallScore = scorecard.overallScore,
                strongestAnswersJson = json.encodeToString(scorecard.strongestAnswers),
                missedPointsJson = json.encodeToString(scorecard.missedTalkingPoints),
                fillerWordsJson = json.encodeToString(scorecard.fillerWords),
                coachingAdvice = scorecard.coachingAdvice,
                generatedAtMs = scorecard.generatedAtMs
            )
        )
    }

    private fun InterviewSessionEntity.toDomain() = InterviewSession(
        id = id,
        personaId = personaId,
        personaName = personaName,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        engineUsed = runCatching { AudioEngineMode.valueOf(engineUsed) }.getOrDefault(AudioEngineMode.ON_DEVICE)
    )

    private fun AiSuggestionEntity.toDomain(json: Json) = AiSuggestionRecord(
        id = id,
        sessionId = sessionId,
        questionText = questionText,
        category = runCatching { QuestionCategory.valueOf(category) }.getOrDefault(QuestionCategory.GENERAL),
        anchors = runCatching { json.decodeFromString<List<String>>(anchorsJson) }.getOrDefault(emptyList()),
        fullAnswer = fullAnswer,
        latencyMs = latencyMs,
        timestampMs = timestampMs
    )

    private fun SessionScorecardEntity.toDomain(json: Json) = SessionScorecard(
        sessionId = sessionId,
        overallScore = overallScore,
        strongestAnswers = runCatching { json.decodeFromString<List<String>>(strongestAnswersJson) }.getOrDefault(emptyList()),
        missedTalkingPoints = runCatching { json.decodeFromString<List<String>>(missedPointsJson) }.getOrDefault(emptyList()),
        fillerWords = runCatching { json.decodeFromString<List<FillerWordStat>>(fillerWordsJson) }.getOrDefault(emptyList()),
        coachingAdvice = coachingAdvice,
        generatedAtMs = generatedAtMs
    )
}
