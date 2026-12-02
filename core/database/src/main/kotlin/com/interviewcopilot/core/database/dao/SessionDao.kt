package com.interviewcopilot.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.interviewcopilot.core.database.entity.AiSuggestionEntity
import com.interviewcopilot.core.database.entity.InterviewSessionEntity
import com.interviewcopilot.core.database.entity.SessionScorecardEntity
import com.interviewcopilot.core.database.entity.TranscriptTurnEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Query("SELECT * FROM interview_sessions ORDER BY startedAtMs DESC")
    fun observeAllSessions(): Flow<List<InterviewSessionEntity>>

    @Query("SELECT * FROM interview_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: Long): InterviewSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(entity: InterviewSessionEntity): Long

    @Query("UPDATE interview_sessions SET endedAtMs = :endedAtMs WHERE id = :sessionId")
    suspend fun markSessionEnded(sessionId: Long, endedAtMs: Long)

    @Query("DELETE FROM interview_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("SELECT * FROM transcript_turns WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeTranscriptTurns(sessionId: Long): Flow<List<TranscriptTurnEntity>>

    @Query("SELECT * FROM transcript_turns WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getTranscriptTurns(sessionId: Long): List<TranscriptTurnEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTranscriptTurn(entity: TranscriptTurnEntity): Long

    @Query("SELECT * FROM ai_suggestions WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeAiSuggestions(sessionId: Long): Flow<List<AiSuggestionEntity>>

    @Query("SELECT * FROM ai_suggestions WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getAiSuggestions(sessionId: Long): List<AiSuggestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAiSuggestion(entity: AiSuggestionEntity): Long

    @Query("SELECT * FROM session_scorecards WHERE sessionId = :sessionId LIMIT 1")
    fun observeScorecard(sessionId: Long): Flow<SessionScorecardEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScorecard(entity: SessionScorecardEntity)
}
