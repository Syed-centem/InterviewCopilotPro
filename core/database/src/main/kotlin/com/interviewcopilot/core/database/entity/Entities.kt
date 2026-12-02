package com.interviewcopilot.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "persona_profiles")
data class PersonaProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val roleTitle: String,
    val resumeText: String,
    val jobDescription: String,
    val companyNotes: String,
    val updatedAtMs: Long
)

@Entity(
    tableName = "star_stories",
    foreignKeys = [
        ForeignKey(
            entity = PersonaProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["personaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("personaId")]
)
data class StarStoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val personaId: Long,
    val title: String,
    val tags: String,
    val situation: String,
    val task: String,
    val action: String,
    val result: String,
    val metrics: String
)

@Entity(
    tableName = "predicted_questions",
    foreignKeys = [
        ForeignKey(
            entity = PersonaProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["personaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("personaId")]
)
data class PredictedQuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val personaId: Long,
    val category: String,
    val question: String,
    val suggestedAnchorsJson: String,
    val suggestedAnswer: String,
    val createdAtMs: Long
)

@Entity(tableName = "interview_sessions")
data class InterviewSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val personaId: Long,
    val personaName: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val engineUsed: String
)

@Entity(
    tableName = "transcript_turns",
    foreignKeys = [
        ForeignKey(
            entity = InterviewSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class TranscriptTurnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val speaker: String,
    val text: String,
    val timestampMs: Long
)

@Entity(
    tableName = "ai_suggestions",
    foreignKeys = [
        ForeignKey(
            entity = InterviewSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class AiSuggestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val questionText: String,
    val category: String,
    val anchorsJson: String,
    val fullAnswer: String,
    val latencyMs: Long,
    val timestampMs: Long
)

@Entity(
    tableName = "session_scorecards",
    foreignKeys = [
        ForeignKey(
            entity = InterviewSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SessionScorecardEntity(
    @PrimaryKey val sessionId: Long,
    val overallScore: Int,
    val strongestAnswersJson: String,
    val missedPointsJson: String,
    val fillerWordsJson: String,
    val coachingAdvice: String,
    val generatedAtMs: Long
)
